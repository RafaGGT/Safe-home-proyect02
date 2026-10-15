package com.rafaggt.safehome

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Estado de un "hogar" monitoreado: el propio, o uno compartido por otra
 * cuenta que te dio permiso (esPropio = false).
 */
class HogarEstado(
    val uid: String,
    val esPropio: Boolean,
    nombrePersona: String = "",
    email: String = ""
) {
    /** Nombre y correo del dueño del hogar (para los compartidos se muestran como "Nombre - Correo"). */
    var nombrePersona by mutableStateOf(nombrePersona)
    var email by mutableStateOf(email)

    val nombre: String
        get() = if (esPropio) "Mi hogar" else etiquetaPersona(nombrePersona, email, uid)

    var conectado by mutableStateOf(false)
    var portatilFueraDeRango by mutableStateOf(false)
    var puertaAbierta by mutableStateOf(false)

    fun nivel(): NivelAlarma = calcularNivel(portatilFueraDeRango, puertaAbierta)
}

/**
 * Estado compartido entre MonitorService (que mantiene la conexión MQTT viva
 * aunque la app esté cerrada) y las pantallas de la app.
 * El servicio escribe aquí; el Dashboard solo lee y publica comandos.
 *
 * Puede haber más de un hogar a la vez: el propio (uid de la cuenta logueada)
 * y uno por cada cuenta que compartió su hogar contigo y aceptaste.
 */
object EstadoSafeHome {
    val hogares = mutableStateMapOf<String, HogarEstado>()

    /** Conexión MQTT activa (la crea y destruye MonitorService). */
    @Volatile
    var mqtt: MqttManager? = null

    fun hogarPropio(): HogarEstado? = hogares.values.firstOrNull { it.esPropio }

    fun reiniciar() {
        hogares.clear()
    }
}

fun calcularNivel(portatilFuera: Boolean, puertaAbierta: Boolean): NivelAlarma = when {
    portatilFuera && puertaAbierta -> NivelAlarma.CRITICA
    portatilFuera -> NivelAlarma.ADVERTENCIA
    else -> NivelAlarma.NORMAL
}