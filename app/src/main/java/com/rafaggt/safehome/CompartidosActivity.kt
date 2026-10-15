package com.rafaggt.safehome

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

/**
 * Documento de la colección "shares":
 * ownerUid comparte su hogar con granteeUid. No es recíproco: que A comparta
 * con B no significa que B vea compartido su hogar con A.
 * estado: "pendiente" (B aún no responde) | "activo" (B aceptó) | "rechazado".
 */
data class SolicitudCompartida(
    val id: String = "",
    val ownerUid: String = "",
    val ownerEmail: String = "",
    val ownerNombre: String = "",
    val granteeUid: String = "",
    val estado: String = ""
)

class CompartidosActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ModoTema.cargar(this)
        setContent {
            SafeHomeApp {
                Surface(modifier = Modifier.fillMaxSize()) {
                    CompartidosScreen(onVolver = { finish() })
                }
            }
        }
    }
}

@Composable
fun CompartidosScreen(onVolver: () -> Unit) {
    val context = LocalContext.current
    val db = remember { FirebaseFirestore.getInstance() }
    val miUid = remember { FirebaseAuth.getInstance().currentUser?.uid ?: "" }
    val miEmail = remember { FirebaseAuth.getInstance().currentUser?.email ?: "" }
    val miNombre = remember { FirebaseAuth.getInstance().currentUser?.displayName ?: "" }
    // Nombre y correo de las otras cuentas, buscados por uid.
    val perfiles = remember { mutableStateMapOf<String, Perfil>() }

    var codigoIngresado by remember { mutableStateOf("") }
    var enviando by remember { mutableStateOf(false) }
    var mensaje by remember { mutableStateOf<String?>(null) }

    var solicitudesRecibidas by remember { mutableStateOf<List<SolicitudCompartida>>(emptyList()) }
    var misCompartidos by remember { mutableStateOf<List<SolicitudCompartida>>(emptyList()) }

    // Solicitudes que me mandaron (soy grantee) y aún no respondo.
    DisposableEffect(miUid) {
        if (miUid.isEmpty()) return@DisposableEffect onDispose {}
        val l1 = db.collection("shares")
            .whereEqualTo("granteeUid", miUid)
            .whereEqualTo("estado", "pendiente")
            .addSnapshotListener { snap, _ ->
                solicitudesRecibidas = snap?.documents?.mapNotNull {
                    it.toObject(SolicitudCompartida::class.java)?.copy(id = it.id)
                } ?: emptyList()
            }
        // Todo lo que yo compartí (soy owner), sea cual sea su estado.
        val l2 = db.collection("shares")
            .whereEqualTo("ownerUid", miUid)
            .addSnapshotListener { snap, _ ->
                misCompartidos = snap?.documents?.mapNotNull {
                    it.toObject(SolicitudCompartida::class.java)?.copy(id = it.id)
                } ?: emptyList()
            }
        onDispose {
            l1.remove()
            l2.remove()
        }
    }

    LaunchedEffect(misCompartidos, solicitudesRecibidas) {
        val uids = misCompartidos.map { it.granteeUid } +
                solicitudesRecibidas.filter { it.ownerNombre.isBlank() }.map { it.ownerUid }
        uids.distinct().filter { it.isNotBlank() && !perfiles.containsKey(it) }.forEach { uid ->
            Perfiles.obtener(uid) { p -> if (p != null) perfiles[uid] = p }
        }
    }

    fun enviarSolicitud() {
        val codigo = codigoIngresado.trim()
        mensaje = null
        if (codigo.isEmpty()) {
            mensaje = "Ingresa un código"
            return
        }
        if (codigo == miUid) {
            mensaje = "No puedes compartir contigo mismo"
            return
        }

        enviando = true
        db.collection("shares")
            .whereEqualTo("ownerUid", miUid)
            .whereEqualTo("granteeUid", codigo)
            .get()
            .addOnSuccessListener { existentes ->
                val yaExiste = existentes.documents.any { it.getString("estado") != "rechazado" }
                if (yaExiste) {
                    mensaje = "Ya existe una solicitud con ese código"
                    enviando = false
                    return@addOnSuccessListener
                }
                db.collection("shares").add(
                    mapOf(
                        "ownerUid" to miUid,
                        "ownerEmail" to miEmail,
                        "ownerNombre" to miNombre,
                        "granteeUid" to codigo,
                        "estado" to "pendiente",
                        "creadoEn" to System.currentTimeMillis()
                    )
                ).addOnSuccessListener {
                    mensaje = "Solicitud enviada"
                    codigoIngresado = ""
                    enviando = false
                }.addOnFailureListener {
                    mensaje = "No se pudo enviar: ${it.localizedMessage}"
                    enviando = false
                }
            }
            .addOnFailureListener {
                mensaje = "Error al verificar: ${it.localizedMessage}"
                enviando = false
            }
    }

    fun responder(solicitud: SolicitudCompartida, aceptar: Boolean) {
        db.collection("shares").document(solicitud.id)
            .update("estado", if (aceptar) "activo" else "rechazado")
    }

    fun revocar(solicitud: SolicitudCompartida) {
        db.collection("shares").document(solicitud.id).delete()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Compartir hogar", style = MaterialTheme.typography.headlineSmall)
            TextButton(onClick = onVolver) { Text("Volver") }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            "Tu código (pásaselo a quien quieras que TE COMPARTA su propio hogar):",
            style = MaterialTheme.typography.bodyMedium
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(miUid, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            TextButton(onClick = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("codigo", miUid))
                Toast.makeText(context, "Código copiado", Toast.LENGTH_SHORT).show()
            }) { Text("Copiar") }
        }

        Spacer(modifier = Modifier.height(24.dp))

        Text("Compartir TU hogar con otra cuenta:", style = MaterialTheme.typography.bodyMedium)
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = codigoIngresado,
                onValueChange = { codigoIngresado = it },
                label = { Text("Código de la otra cuenta") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Button(onClick = { enviarSolicitud() }, enabled = !enviando) { Text("Enviar") }
        }
        mensaje?.let { Text(it, style = MaterialTheme.typography.bodySmall) }

        Spacer(modifier = Modifier.height(24.dp))

        Text("Solicitudes recibidas:", style = MaterialTheme.typography.titleMedium)
        if (solicitudesRecibidas.isEmpty()) {
            Text("Sin solicitudes pendientes.", style = MaterialTheme.typography.bodySmall)
        } else {
            solicitudesRecibidas.forEach { s ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val perfilOwner = perfiles[s.ownerUid]
                        Text(
                            etiquetaPersona(
                                s.ownerNombre.ifBlank { perfilOwner?.nombre ?: "" },
                                s.ownerEmail.ifBlank { perfilOwner?.email ?: "" },
                                s.ownerUid
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { responder(s, true) }) { Text("Aceptar") }
                        TextButton(onClick = { responder(s, false) }) { Text("Rechazar") }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        Text("Cuentas con las que compartiste tu hogar:", style = MaterialTheme.typography.titleMedium)
        if (misCompartidos.isEmpty()) {
            Text("No has compartido tu hogar con nadie.", style = MaterialTheme.typography.bodySmall)
        } else {
            LazyColumn(modifier = Modifier.weight(1f, fill = false)) {
                items(misCompartidos, key = { it.id }) { s ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                val perfil = perfiles[s.granteeUid]
                                Text(
                                    etiquetaPersona(perfil?.nombre ?: "", perfil?.email ?: "", s.granteeUid),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(s.estado, style = MaterialTheme.typography.labelSmall)
                            }
                            TextButton(onClick = { revocar(s) }) { Text("Quitar") }
                        }
                    }
                }
            }
        }
    }
}