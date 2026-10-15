package com.rafaggt.safehome

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import java.text.SimpleDateFormat
import java.util.*

data class EventoAlarma(
    val id: String = "",
    val tipo: String = "",
    val timestamp: Long = 0L,
    val reconocida: Boolean = false,
    // Dueño del hogar que generó la alarma. Vacío en eventos antiguos (= hogar propio).
    val ownerUid: String = "",
    val ownerNombre: String = "",
    val ownerEmail: String = ""
)

class HistorialActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ModoTema.cargar(this)
        setContent {
            SafeHomeApp {
                Surface(modifier = Modifier.fillMaxSize()) {
                    HistorialScreen(onVolver = { finish() })
                }
            }
        }
    }
}

/** Historial del usuario logueado: usuarios/{uid}/historial (cada cuenta ve solo lo suyo). */
private fun coleccionHistorial(): CollectionReference? {
    val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return null
    return FirebaseFirestore.getInstance()
        .collection("usuarios")
        .document(uid)
        .collection("historial")
}

@Composable
fun HistorialScreen(onVolver: () -> Unit) {
    var eventos by remember { mutableStateOf<List<EventoAlarma>>(emptyList()) }
    var cargando by remember { mutableStateOf(true) }
    val context = LocalContext.current
    val miUid = remember { FirebaseAuth.getInstance().currentUser?.uid ?: "" }
    val perfiles = remember { mutableStateMapOf<String, Perfil>() }

    // Completa nombre/correo de otras cuentas cuando el evento no los trae guardados.
    LaunchedEffect(eventos) {
        eventos
            .filter { it.ownerUid.isNotBlank() && it.ownerUid != miUid && (it.ownerNombre.isBlank() || it.ownerEmail.isBlank()) }
            .map { it.ownerUid }
            .distinct()
            .filter { !perfiles.containsKey(it) }
            .forEach { uid -> Perfiles.obtener(uid) { p -> if (p != null) perfiles[uid] = p } }
    }

    fun propietario(evento: EventoAlarma): String {
        if (evento.ownerUid.isBlank() || evento.ownerUid == miUid) return "Tú"
        val perfil = perfiles[evento.ownerUid]
        val nombre = evento.ownerNombre.ifBlank { perfil?.nombre ?: "" }
        val email = evento.ownerEmail.ifBlank { perfil?.email ?: "" }
        return etiquetaPersona(nombre, email, "Otro usuario")
    }

    fun borrarEvento(evento: EventoAlarma) {
        val coleccion = coleccionHistorial() ?: return
        coleccion
            .document(evento.id)
            .delete()
            .addOnSuccessListener { eventos = eventos.filter { it.id != evento.id } }
            .addOnFailureListener {
                Toast.makeText(context, "No se pudo borrar", Toast.LENGTH_SHORT).show()
            }
    }

    LaunchedEffect(Unit) {
        val coleccion = coleccionHistorial()
        if (coleccion == null) {
            cargando = false
            return@LaunchedEffect
        }
        coleccion
            .orderBy("timestamp", Query.Direction.DESCENDING)
            .limit(50)
            .get()
            .addOnSuccessListener { result ->
                eventos = result.documents.mapNotNull { doc ->
                    doc.toObject(EventoAlarma::class.java)?.copy(id = doc.id)
                }
                cargando = false

                // Se marcan como vistas apenas se abre la pantalla, para que
                // el círculo rojo del Dashboard desaparezca en todos los celulares.
                val sinVer = eventos.filter { !it.reconocida }
                if (sinVer.isNotEmpty()) {
                    val batch = FirebaseFirestore.getInstance().batch()
                    sinVer.forEach { batch.update(coleccion.document(it.id), "reconocida", true) }
                    batch.commit()
                    eventos = eventos.map { it.copy(reconocida = true) }
                }
            }
            .addOnFailureListener {
                cargando = false
            }
    }

    Column(modifier = Modifier.fillMaxSize().padding(24.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Historial de alarmas", style = MaterialTheme.typography.headlineSmall)
            TextButton(onClick = onVolver) { Text("Volver") }
        }

        Spacer(modifier = Modifier.height(16.dp))

        when {
            cargando -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            eventos.isEmpty() -> {
                Text("Sin eventos registrados todavía.")
            }
            else -> {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(eventos, key = { it.id }) { evento ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IndicadorGravedad(evento.tipo)
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(evento.tipo, style = MaterialTheme.typography.titleMedium)
                                    Text(formatearFecha(evento.timestamp), style = MaterialTheme.typography.bodySmall)
                                    Text("Propietario: ${propietario(evento)}", style = MaterialTheme.typography.bodySmall)
                                }
                                IconButton(onClick = { borrarEvento(evento) }) {
                                    Text("✕", style = MaterialTheme.typography.titleMedium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun IndicadorGravedad(tipo: String) {
    val color = when (tipo) {
        "Alerta crítica" -> Color(0xFFC62828)
        "Advertencia" -> Color(0xFFF9A825)
        else -> Color(0xFF9E9E9E)
    }
    Canvas(modifier = Modifier.size(16.dp)) {
        drawCircle(color = color)
    }
}

fun formatearFecha(timestamp: Long): String {
    val sdf = SimpleDateFormat("dd/MM/yyyy  HH:mm:ss", Locale.getDefault())
    return sdf.format(Date(timestamp))
}