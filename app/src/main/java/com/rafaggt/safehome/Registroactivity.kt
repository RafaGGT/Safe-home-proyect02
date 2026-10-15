package com.rafaggt.safehome

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import android.util.Patterns
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.UserProfileChangeRequest

class RegistroActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ModoTema.cargar(this)
        setContent {
            SafeHomeApp {
                Surface(modifier = Modifier.fillMaxSize()) {
                    RegistroScreen(onVolver = { finish() })
                }
            }
        }
    }
}

@Composable
fun RegistroScreen(onVolver: () -> Unit) {
    val auth = FirebaseAuth.getInstance()
    var nombre by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmar by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    // Cuenta creada y correo de confirmación enviado: ya no se deja entrar directo.
    var registroCompletado by remember { mutableStateOf(false) }

    fun registrar() {
        val nombreLimpio = nombre.trim()
        val correo = email.trim()
        error = when {
            nombreLimpio.isEmpty() -> "Ingresa tu nombre"
            !Patterns.EMAIL_ADDRESS.matcher(correo).matches() -> "El correo no es válido"
            password.length < 8 -> "La contraseña debe tener al menos 8 caracteres"
            password != confirmar -> "Las contraseñas no coinciden"
            else -> null
        }
        if (error != null) return

        loading = true
        auth.createUserWithEmailAndPassword(correo, password)
            .addOnSuccessListener { resultado ->
                val perfil = UserProfileChangeRequest.Builder().setDisplayName(nombreLimpio).build()
                val usuario = resultado.user
                if (usuario != null) {
                    usuario.updateProfile(perfil)
                    usuario.sendEmailVerification()
                        .addOnCompleteListener {
                            // No todos los correos son reales: se exige confirmar
                            // el link antes de poder usar la cuenta.
                            auth.signOut()
                            loading = false
                            registroCompletado = true
                        }
                        .addOnFailureListener {
                            auth.signOut()
                            error = "Cuenta creada, pero no se pudo enviar el correo de confirmación: ${it.localizedMessage}"
                            loading = false
                        }
                } else {
                    loading = false
                }
            }
            .addOnFailureListener { e ->
                error = when (e) {
                    is FirebaseAuthUserCollisionException -> "Ese correo ya está registrado"
                    is FirebaseAuthWeakPasswordException -> "La contraseña es muy débil"
                    is FirebaseAuthInvalidCredentialsException -> "El correo no es válido"
                    else -> e.localizedMessage ?: "Error al crear la cuenta"
                }
                loading = false
            }
    }

    if (registroCompletado) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Cuenta creada", style = MaterialTheme.typography.headlineSmall)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                "Te enviamos un correo de confirmación. Debes abrir el link antes de poder iniciar sesión.",
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(onClick = onVolver) { Text("Ir a iniciar sesión") }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Crear cuenta", style = MaterialTheme.typography.headlineMedium)
            BotonTema()
        }
        Spacer(modifier = Modifier.height(24.dp))

        OutlinedTextField(
            value = nombre,
            onValueChange = { nombre = it },
            label = { Text("Nombre") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(8.dp))

        OutlinedTextField(
            value = email,
            onValueChange = { email = it },
            label = { Text("Correo") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(8.dp))

        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Contraseña") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(8.dp))

        OutlinedTextField(
            value = confirmar,
            onValueChange = { confirmar = it },
            label = { Text("Confirmar contraseña") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(16.dp))

        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error)
            Spacer(modifier = Modifier.height(8.dp))
        }

        Button(
            onClick = { registrar() },
            enabled = !loading,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (loading) "Creando cuenta..." else "Registrarme")
        }

        Spacer(modifier = Modifier.height(8.dp))

        TextButton(onClick = onVolver, enabled = !loading) {
            Text("¿Ya tienes cuenta? Inicia sesión")
        }
    }
}