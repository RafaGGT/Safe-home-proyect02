package com.rafaggt.safehome

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

enum class NivelAlarma { NORMAL, ADVERTENCIA, CRITICA }

class DashboardActivity : ComponentActivity() {

    private val pedirPermisoNotificacion = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ModoTema.cargar(this)

        // Sin sesión no hay nada que mostrar: volver al login.
        if (FirebaseAuth.getInstance().currentUser == null) {
            startActivity(Intent(this, MainActivity::class.java))
            finish()
            return
        }

        NotificationHelper.crearCanales(this)

        // Publica nombre y correo para que otras cuentas te vean como "Nombre - Correo".
        Perfiles.publicarPropio()

        if (android.os.Build.VERSION.SDK_INT >= 33) {
            pedirPermisoNotificacion.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }

        // La conexión MQTT y las alertas viven en el servicio, no en esta pantalla.
        MonitorService.iniciar(this)

        setContent {
            SafeHomeApp {
                Surface(modifier = Modifier.fillMaxSize()) {
                    DashboardScreen(
                        onLogout = {
                            MonitorService.detener(this)
                            FirebaseAuth.getInstance().signOut()
                            startActivity(Intent(this, MainActivity::class.java))
                            finish()
                        },
                        onVerHistorial = {
                            startActivity(Intent(this, HistorialActivity::class.java))
                        },
                        onCompartir = {
                            startActivity(Intent(this, CompartidosActivity::class.java))
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun DashboardScreen(onLogout: () -> Unit, onVerHistorial: () -> Unit, onCompartir: () -> Unit) {
    // Hogares que publica el servicio: el propio primero, luego los compartidos.
    val hogares = EstadoSafeHome.hogares.values.sortedByDescending { it.esPropio }

    // Cuenta en tiempo real los eventos del historial propio que aún no se han visto
    // (reconocida == false). Cualquier celular con la misma cuenta ve el mismo número.
    var alarmasSinVer by remember { mutableStateOf(0) }

    DisposableEffect(Unit) {
        val uid = FirebaseAuth.getInstance().currentUser?.uid
        val listener = if (uid != null) {
            FirebaseFirestore.getInstance()
                .collection("usuarios")
                .document(uid)
                .collection("historial")
                .whereEqualTo("reconocida", false)
                .addSnapshotListener { snapshot, _ ->
                    alarmasSinVer = snapshot?.size() ?: 0
                }
        } else null
        onDispose { listener?.remove() }
    }

    Column(modifier = Modifier.fillMaxSize().padding(24.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("SafeHome", style = MaterialTheme.typography.headlineMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                BotonTema()
                TextButton(onClick = onCompartir) { Text("Compartir") }
                TextButton(onClick = onLogout) { Text("Salir") }
            }
        }

        val nombreUsuario = remember { FirebaseAuth.getInstance().currentUser?.displayName }
        if (!nombreUsuario.isNullOrBlank()) {
            Text("Hola, $nombreUsuario", style = MaterialTheme.typography.bodyMedium)
        }

        Spacer(modifier = Modifier.height(16.dp))

        LazyColumn(modifier = Modifier.weight(1f)) {
            items(hogares, key = { it.uid }) { hogar ->
                HogarCard(hogar)
                Spacer(modifier = Modifier.height(12.dp))
            }
        }

        Box(modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = onVerHistorial,
                modifier = Modifier.fillMaxWidth(),
                colors = if (alarmasSinVer > 0) {
                    ButtonDefaults.buttonColors(containerColor = Color(0xFFC62828))
                } else {
                    ButtonDefaults.buttonColors()
                }
            ) {
                Text("Ver historial de alarmas")
            }

            if (alarmasSinVer > 0) {
                Badge(
                    containerColor = Color.White,
                    contentColor = Color(0xFFC62828),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = (-6).dp, y = (-6).dp)
                ) {
                    Text(if (alarmasSinVer > 99) "99+" else alarmasSinVer.toString())
                }
            }
        }
    }
}

/** Tarjeta de un hogar: el propio tiene botones de control, los compartidos son solo lectura. */
@Composable
fun HogarCard(hogar: HogarEstado) {
    val nivelAlarma = hogar.nivel()

    val colorAlarma = when (nivelAlarma) {
        NivelAlarma.NORMAL -> Color(0xFF2E7D32)
        NivelAlarma.ADVERTENCIA -> Color(0xFFF9A825)
        NivelAlarma.CRITICA -> Color(0xFFC62828)
    }

    val textoAlarma = when (nivelAlarma) {
        NivelAlarma.NORMAL -> "Estado normal"
        NivelAlarma.ADVERTENCIA -> "Advertencia: posible pérdida de señal"
        NivelAlarma.CRITICA -> "ALERTA CRÍTICA: fuera de rango y puerta abierta"
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (hogar.esPropio) "${hogar.nombre} (tuyo)" else hogar.nombre,
                    style = MaterialTheme.typography.titleMedium
                )
            }
            Text(
                if (hogar.conectado) "MQTT conectado" else "Conectando a MQTT...",
                style = MaterialTheme.typography.labelSmall,
                color = if (hogar.conectado) Color(0xFF2E7D32) else Color.Gray
            )

            Spacer(modifier = Modifier.height(12.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colorAlarma, RoundedCornerShape(12.dp))
                    .padding(16.dp)
            ) {
                Text(textoAlarma, color = Color.White, style = MaterialTheme.typography.titleMedium)
            }

            Spacer(modifier = Modifier.height(16.dp))

            EstadoRow("Dispositivo portátil", if (hogar.portatilFueraDeRango) "Fuera de rango" else "Dentro de rango")
            Spacer(modifier = Modifier.height(8.dp))
            EstadoRow("Puerta", if (hogar.puertaAbierta) "Abierta" else "Cerrada")

            // Los hogares compartidos son de solo lectura: no puedes controlar
            // los botones de otra cuenta, solo ver su estado.
            if (hogar.esPropio) {
                Spacer(modifier = Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { EstadoSafeHome.mqtt?.publicarPuerta(!hogar.puertaAbierta) },
                        enabled = hogar.conectado
                    ) {
                        Text(if (hogar.puertaAbierta) "Cerrar puerta" else "Abrir puerta")
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            EstadoSafeHome.mqtt?.publicarHeartbeat(if (hogar.portatilFueraDeRango) "PRESENTE" else "AUSENTE")
                        },
                        enabled = hogar.conectado
                    ) {
                        Text(if (hogar.portatilFueraDeRango) "Marcar portátil presente" else "Marcar portátil fuera de rango")
                    }
                }
            }
        }
    }
}

@Composable
fun EstadoRow(etiqueta: String, valor: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(etiqueta, style = MaterialTheme.typography.bodyLarge)
        Text(valor, style = MaterialTheme.typography.bodyLarge)
    }
}