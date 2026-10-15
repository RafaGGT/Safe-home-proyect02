package com.rafaggt.safehome

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.google.firebase.auth.FirebaseAuth

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ModoTema.cargar(this)

        val usuario = FirebaseAuth.getInstance().currentUser
        if (usuario != null) {
            if (usuario.isEmailVerified) {
                // Firebase guarda la sesión: si ya hay usuario verificado, se entra directo.
                startActivity(Intent(this, DashboardActivity::class.java))
                finish()
                return
            } else {
                // Sesión a medias (correo nunca confirmado): no se deja pasar.
                FirebaseAuth.getInstance().signOut()
            }
        }

        setContent {
            SafeHomeApp {
                Surface(modifier = Modifier.fillMaxSize()) {
                    LoginScreen(
                        onLoginSuccess = {
                            startActivity(Intent(this, DashboardActivity::class.java))
                            finish()
                        },
                        onIrARegistro = {
                            startActivity(Intent(this, RegistroActivity::class.java))
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun LoginScreen(onLoginSuccess: () -> Unit, onIrARegistro: () -> Unit) {
    val auth = FirebaseAuth.getInstance()
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("SafeHome", style = MaterialTheme.typography.headlineMedium)
            Spacer(modifier = Modifier.height(32.dp))

            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text("Correo") },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))

            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("Contraseña") },
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(16.dp))

            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error)
                Spacer(modifier = Modifier.height(8.dp))
            }

            Button(
                onClick = {
                    loading = true
                    error = null
                    auth.signInWithEmailAndPassword(email, password)
                        .addOnSuccessListener { resultado ->
                            val usuario = resultado.user
                            if (usuario != null && !usuario.isEmailVerified) {
                                // Cuenta creada pero nunca confirmó el correo: no entra,
                                // se le reenvía el link por si lo perdió.
                                usuario.sendEmailVerification()
                                auth.signOut()
                                error = "Debes confirmar tu correo antes de ingresar. Te reenviamos el link de confirmación."
                                loading = false
                            } else {
                                onLoginSuccess()
                            }
                        }
                        .addOnFailureListener {
                            error = it.localizedMessage ?: "Error al iniciar sesión"
                            loading = false
                        }
                },
                enabled = !loading && email.isNotBlank() && password.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Ingresar")
            }

            Spacer(modifier = Modifier.height(8.dp))

            TextButton(onClick = onIrARegistro, enabled = !loading) {
                Text("¿No tienes cuenta? Regístrate")
            }
        }
        BotonTema(modifier = Modifier.align(Alignment.TopEnd).padding(8.dp))
    }
}