package com.rafaggt.safehome

import android.content.Context
import android.content.res.Configuration
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.rafaggt.safehome.ui.theme.SafeHomeTheme

/** Estado del tema compartido por todas las pantallas; se guarda en SharedPreferences. */
object ModoTema {
    private const val PREFS = "safehome_prefs"
    private const val CLAVE = "modo_oscuro"

    var oscuro by mutableStateOf(false)
        private set

    private var cargado = false

    fun cargar(context: Context) {
        if (cargado) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val sistemaOscuro =
            (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                    Configuration.UI_MODE_NIGHT_YES
        oscuro = prefs.getBoolean(CLAVE, sistemaOscuro)
        cargado = true
    }

    fun alternar(context: Context) {
        oscuro = !oscuro
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(CLAVE, oscuro)
            .apply()
    }
}

@Composable
fun SafeHomeApp(content: @Composable () -> Unit) {
    SafeHomeTheme(darkTheme = ModoTema.oscuro, dynamicColor = false, content = content)
}

@Composable
fun BotonTema(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    IconButton(onClick = { ModoTema.alternar(context) }, modifier = modifier) {
        Text(if (ModoTema.oscuro) "☀️" else "🌙", style = MaterialTheme.typography.titleLarge)
    }
}