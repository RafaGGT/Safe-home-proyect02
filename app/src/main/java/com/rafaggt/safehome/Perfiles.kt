package com.rafaggt.safehome

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

/** Datos públicos de una cuenta: lo que otras cuentas pueden ver (nombre y correo). */
data class Perfil(
    val nombre: String = "",
    val email: String = ""
)

/** Formato único en toda la app: "Nombre - Correo" (o lo que haya disponible). */
fun etiquetaPersona(nombre: String, email: String, respaldo: String = ""): String = when {
    nombre.isNotBlank() && email.isNotBlank() -> "$nombre - $email"
    email.isNotBlank() -> email
    nombre.isNotBlank() -> nombre
    else -> respaldo
}

/**
 * Colección "perfiles/{uid}" con nombre y correo de cada cuenta. Sirve para poder
 * mostrar "Nombre - Correo" de otra cuenta a partir de su uid (código).
 */
object Perfiles {
    private val cache = mutableMapOf<String, Perfil>()

    private fun coleccion() = FirebaseFirestore.getInstance().collection("perfiles")

    /** Publica nombre y correo de la cuenta logueada. Se llama al entrar al Dashboard. */
    fun publicarPropio() {
        val usuario = FirebaseAuth.getInstance().currentUser ?: return
        coleccion().document(usuario.uid).set(
            mapOf(
                "nombre" to (usuario.displayName ?: ""),
                "email" to (usuario.email ?: "")
            )
        )
    }

    /** Busca el perfil de [uid] (con caché). Entrega null si no existe o no se pudo leer. */
    fun obtener(uid: String, onResultado: (Perfil?) -> Unit) {
        cache[uid]?.let {
            onResultado(it)
            return
        }
        coleccion().document(uid).get()
            .addOnSuccessListener { doc ->
                val perfil = doc.toObject(Perfil::class.java)
                if (perfil != null) cache[uid] = perfil
                onResultado(perfil)
            }
            .addOnFailureListener { onResultado(null) }
    }
}