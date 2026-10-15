package com.rafaggt.safehome

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration

/** Hogar que otra cuenta compartió contigo. */
data class HogarCompartido(val uid: String, val nombre: String, val email: String)

/**
 * Mantiene la conexión MQTT viva aunque la app esté cerrada, para que las
 * alertas sigan llegando. Es lo único que se conecta a MQTT: la UI solo lee
 * el estado desde EstadoSafeHome (así no hay conexiones ni avisos duplicados
 * dentro del mismo celular).
 *
 * Además escucha en Firestore (colección "shares") qué cuentas compartieron
 * su hogar contigo y fueron aceptadas, y se suscribe también a esos tópicos.
 */
class MonitorService : Service() {

    private var mqtt: MqttManager? = null
    private var uidActual: String? = null
    private var listenerCompartidos: ListenerRegistration? = null
    private val nivelPorHogar = mutableMapOf<String, NivelAlarma>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        NotificationHelper.crearCanales(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Siempre hay que llamar a startForeground primero cuando nos inician con startForegroundService.
        try {
            ServiceCompat.startForeground(
                this,
                NotificationHelper.ID_SERVICIO,
                NotificationHelper.notificacionServicio(this),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } catch (e: Exception) {
            Log.e(TAG, "No se pudo iniciar en primer plano", e)
            stopSelf()
            return START_NOT_STICKY
        }

        val uid = FirebaseAuth.getInstance().currentUser?.uid
        if (uid == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        // Si cambió la cuenta, se vuelve a armar todo desde cero.
        if (uid != uidActual) {
            uidActual = uid
            escucharCompartidos(uid)
        }

        return START_STICKY
    }

    /**
     * Escucha en tiempo real los hogares que otras cuentas compartieron
     * contigo y que ya aceptaste (shares con granteeUid == uidPropio y
     * estado == "activo"). Cada vez que cambia la lista, reconecta el MQTT
     * con el set de tópicos actualizado.
     */
    private fun escucharCompartidos(uidPropio: String) {
        listenerCompartidos?.remove()
        val db = FirebaseFirestore.getInstance()
        listenerCompartidos = db.collection("shares")
            .whereEqualTo("granteeUid", uidPropio)
            .whereEqualTo("estado", "activo")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.e(TAG, "No se pudo leer hogares compartidos", error)
                    return@addSnapshotListener
                }
                val compartidos = snapshot?.documents?.mapNotNull { doc ->
                    val ownerUid = doc.getString("ownerUid") ?: return@mapNotNull null
                    HogarCompartido(
                        uid = ownerUid,
                        nombre = doc.getString("ownerNombre") ?: "",
                        email = doc.getString("ownerEmail") ?: ""
                    )
                } ?: emptyList()
                iniciarMqtt(uidPropio, compartidos)
            }
    }

    private fun iniciarMqtt(uidPropio: String, compartidos: List<HogarCompartido>) {
        mqtt?.desconectar()
        nivelPorHogar.clear()
        EstadoSafeHome.reiniciar()

        val usuario = FirebaseAuth.getInstance().currentUser
        EstadoSafeHome.hogares[uidPropio] = HogarEstado(
            uid = uidPropio,
            esPropio = true,
            nombrePersona = usuario?.displayName ?: "",
            email = usuario?.email ?: ""
        )
        compartidos.forEach { c ->
            EstadoSafeHome.hogares[c.uid] = HogarEstado(c.uid, esPropio = false, nombrePersona = c.nombre, email = c.email)
            // Comparticiones antiguas pueden no traer el nombre: se completa desde su perfil.
            if (c.nombre.isBlank() || c.email.isBlank()) {
                Perfiles.obtener(c.uid) { perfil ->
                    val hogar = EstadoSafeHome.hogares[c.uid]
                    if (perfil != null && hogar != null) {
                        if (hogar.nombrePersona.isBlank()) hogar.nombrePersona = perfil.nombre
                        if (hogar.email.isBlank()) hogar.email = perfil.email
                    }
                }
            }
        }

        val manager = MqttManager(
            uidPropio = uidPropio,
            uidsCompartidos = compartidos.map { it.uid },
            onMensaje = { uidOrigen, topico, mensaje, esSincronizacion ->
                procesarMensaje(uidOrigen, topico, mensaje, esSincronizacion)
            },
            onEstadoConexion = { conectado ->
                EstadoSafeHome.hogares.values.forEach { it.conectado = conectado }
            }
        )
        mqtt = manager
        EstadoSafeHome.mqtt = manager
        manager.conectar()
    }

    private fun procesarMensaje(uidOrigen: String, topico: String, mensaje: String, esSincronizacion: Boolean) {
        val hogar = EstadoSafeHome.hogares[uidOrigen] ?: return
        when {
            topico.endsWith("/heartbeat") -> hogar.portatilFueraDeRango = mensaje != "PRESENTE"
            topico.endsWith("/puerta") -> hogar.puertaAbierta = mensaje == "ABIERTA"
            else -> return
        }

        val nuevo = hogar.nivel()
        val previo = nivelPorHogar[uidOrigen] ?: NivelAlarma.NORMAL
        if (nuevo == previo) return
        nivelPorHogar[uidOrigen] = nuevo

        // Estado guardado que llega al conectarse (celular nuevo, servicio reiniciado):
        // solo se muestra, no se alerta ni se registra otra vez.
        if (esSincronizacion) return

        // Cada cuenta guarda en SU historial las alarmas de su hogar y de los
        // hogares que le compartieron, indicando de quién es cada una.
        registrarCambio(hogar, nuevo)

        if (nuevo != NivelAlarma.NORMAL) {
            NotificationHelper.mostrarAlarma(this, nuevo, hogar.nombre)
        }
    }

    /**
     * Guarda el evento en el historial de la cuenta logueada UNA sola vez, aunque haya varios
     * celulares con la misma cuenta. Cada celular intenta la transacción, pero solo
     * el primero ve un nivel distinto en Firestore y escribe; los demás la descartan.
     *
     * [hogar] es el hogar que generó el evento (propio o compartido): se guarda su dueño
     * en el evento para mostrar "Tú" o "Nombre - Correo" en el historial.
     */
    private fun registrarCambio(hogar: HogarEstado, nivel: NivelAlarma) {
        val uid = uidActual ?: return
        val db = FirebaseFirestore.getInstance()
        val usuario = db.collection("usuarios").document(uid)
        // El hogar propio conserva el documento "actual"; cada hogar compartido tiene el suyo.
        val estadoRef = usuario.collection("estado").document(if (hogar.esPropio) "actual" else hogar.uid)
        val historialRef = usuario.collection("historial").document()
        val ownerUid = hogar.uid
        val ownerNombre = hogar.nombrePersona
        val ownerEmail = hogar.email

        db.runTransaction { tx ->
            val previo = tx.get(estadoRef).getString("nivel")
            if (previo != nivel.name) {
                tx.set(estadoRef, mapOf("nivel" to nivel.name))
                if (nivel != NivelAlarma.NORMAL) {
                    tx.set(
                        historialRef,
                        mapOf(
                            "tipo" to if (nivel == NivelAlarma.CRITICA) "Alerta crítica" else "Advertencia",
                            "timestamp" to System.currentTimeMillis(),
                            "reconocida" to false,
                            "ownerUid" to ownerUid,
                            "ownerNombre" to ownerNombre,
                            "ownerEmail" to ownerEmail
                        )
                    )
                }
            }
            null
        }.addOnFailureListener { Log.e(TAG, "No se pudo registrar en el historial", it) }
    }

    override fun onDestroy() {
        listenerCompartidos?.remove()
        mqtt?.desconectar()
        mqtt = null
        uidActual = null
        EstadoSafeHome.mqtt = null
        EstadoSafeHome.reiniciar()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "MonitorService"

        fun iniciar(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, MonitorService::class.java))
        }

        fun detener(context: Context) {
            context.stopService(Intent(context, MonitorService::class.java))
        }
    }
}