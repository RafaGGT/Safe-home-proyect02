package com.rafaggt.safehome

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

object NotificationHelper {

    const val ID_SERVICIO = 1000
    private const val ID_ALARMA_BASE = 1001
    private const val CANAL_SERVICIO = "canal_servicio"
    private const val CANAL_ADVERTENCIA = "canal_advertencia"
    private const val CANAL_CRITICA = "canal_critica"

    fun crearCanales(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val sonidoUri = Uri.parse("android.resource://${context.packageName}/${R.raw.alarma}")
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val canalAdvertencia = NotificationChannel(
            CANAL_ADVERTENCIA, "Advertencia SafeHome", NotificationManager.IMPORTANCE_HIGH
        ).apply {
            setSound(sonidoUri, audioAttributes)
            enableVibration(true)
        }

        val canalCritica = NotificationChannel(
            CANAL_CRITICA, "Alerta crítica SafeHome", NotificationManager.IMPORTANCE_HIGH
        ).apply {
            setSound(sonidoUri, audioAttributes)
            enableVibration(true)
        }

        val canalServicio = NotificationChannel(
            CANAL_SERVICIO, "Monitoreo SafeHome", NotificationManager.IMPORTANCE_LOW
        )

        manager.createNotificationChannel(canalServicio)
        manager.createNotificationChannel(canalAdvertencia)
        manager.createNotificationChannel(canalCritica)
    }

    /** true si la app puede mostrar notificaciones (en API < 33 siempre es true, no es un permiso en runtime ahí). */
    private fun tienePermisoNotificaciones(context: Context): Boolean {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * nombreHogar identifica de qué hogar viene la alarma ("Mi hogar" o el
     * correo del dueño si es un hogar compartido contigo), y además se usa
     * para que cada hogar tenga su propio id de notificación y no se pisen.
     */
    fun mostrarAlarma(context: Context, nivel: NivelAlarma, nombreHogar: String) {
        // El usuario pudo haber rechazado el permiso al pedirlo en el Dashboard:
        // se valida acá explícitamente en vez de arriesgarse a un SecurityException.
        if (!tienePermisoNotificaciones(context)) return

        val canal = if (nivel == NivelAlarma.CRITICA) CANAL_CRITICA else CANAL_ADVERTENCIA
        val titulo = if (nivel == NivelAlarma.CRITICA) "ALERTA CRÍTICA" else "Advertencia"
        val base = if (nivel == NivelAlarma.CRITICA)
            "Portátil fuera de rango y puerta abierta"
        else
            "Posible pérdida de señal del portátil"
        val texto = "$base — $nombreHogar"

        val notificacion = NotificationCompat.Builder(context, canal)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(titulo)
            .setContentText(texto)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(ID_ALARMA_BASE + nombreHogar.hashCode(), notificacion)
        } catch (e: SecurityException) {
            // Por si el permiso se revoca justo entre el check y el notify.
        }
    }

    /** Notificación fija que exige Android mientras el servicio de monitoreo está activo. */
    fun notificacionServicio(context: Context): Notification {
        val abrirApp = PendingIntent.getActivity(
            context,
            0,
            Intent(context, DashboardActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(context, CANAL_SERVICIO)
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentTitle("SafeHome activo")
            .setContentText("Monitoreando tu hogar")
            .setContentIntent(abrirApp)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    fun limpiarNotificaciones(context: Context) {
        NotificationManagerCompat.from(context).cancel(ID_ALARMA_BASE)
    }
}