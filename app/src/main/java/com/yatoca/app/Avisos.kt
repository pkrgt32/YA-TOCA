package com.yatoca.app

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat

object Avisos {
    const val CANAL = "recordatorios"
    private const val ID_PRUEBA = -1

    /**
     * Suena por el volumen de ALARMA: se oye con el teléfono en silencio y pasa el "No molestar" normal.
     * Con el permiso especial, además se marca como prioritario. Se repite al volver a la app
     * porque Android solo acepta esa marca después de dar el permiso.
     */
    fun crearCanal(c: Context) {
        val gestor = gestor(c)
        val canal = NotificationChannel(CANAL, "Recordatorios", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Preguntas de «¿Ya lo hiciste?»"
            setSound(
                Uri.parse("${ContentResolver.SCHEME_ANDROID_RESOURCE}://${c.packageName}/raw/ya_toca"),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
            )
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 400, 200, 400, 200, 600)
            if (gestor.isNotificationPolicyAccessGranted) setBypassDnd(true)
        }
        gestor.createNotificationChannel(canal)
    }

    fun mostrar(c: Context, r: Recordatorio) {
        val vez = r.pendienteDesde ?: return
        val aviso = base(c)
            .setSmallIcon(r.categoria.icono)
            .setContentTitle(r.titulo)
            .setContentText(r.categoria.pregunta)
            .setOngoing(true)
            // En pantalla bloqueada con contenido privado oculto no se ve qué medicamento o pago es.
            .setPublicVersion(base(c).setContentTitle("Ya toca").setContentText("Tienes un recordatorio").build())
            .addAction(R.drawable.ic_hecho, "Ya lo hice", boton(c, Receptor.HECHO, r.id, vez))
            .addAction(R.drawable.ic_campana, "En 10 min", boton(c, Receptor.POSPONER, r.id, vez))
            .addAction(R.drawable.ic_campana, "Hoy no", boton(c, Receptor.HOY_NO, r.id, vez))
            .build()
        publicar(c, r.id, aviso)
    }

    fun probar(c: Context) = publicar(
        c, ID_PRUEBA,
        base(c).setContentTitle("Así sonará").setContentText("Si lo oíste, todo está listo.").setAutoCancel(true).build(),
    )

    fun quitar(c: Context, id: Int) = gestor(c).cancel(id)

    fun abrirApp(c: Context): PendingIntent = PendingIntent.getActivity(
        c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun base(c: Context) = NotificationCompat.Builder(c, CANAL)
        .setSmallIcon(R.drawable.ic_campana)
        .setColor(0xFF1F3A5F.toInt())
        .setCategory(NotificationCompat.CATEGORY_ALARM)
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        .setContentIntent(abrirApp(c))

    private fun boton(c: Context, accion: String, id: Int, vez: Long) = PendingIntent.getBroadcast(
        c, id,
        Intent(c, Receptor::class.java).setAction(accion).putExtra(Receptor.ID, id).putExtra(Receptor.VEZ, vez),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** Si faltan permisos Android lo descarta sin error; la pantalla principal lo advierte. */
    private fun publicar(c: Context, id: Int, n: Notification) = gestor(c).notify(id, n)

    private fun gestor(c: Context) = c.getSystemService(NotificationManager::class.java)

    enum class Problema { SIN_NOTIFICACIONES, SIN_ALARMA_EXACTA, NO_MOLESTAR, SILENCIO_TOTAL, SIN_VOLUMEN }

    /** Todo lo que haría que un recordatorio no se oyera, de lo más grave a lo menos. */
    fun problemas(c: Context): List<Problema> = buildList {
        val g = gestor(c)
        val permiso = Build.VERSION.SDK_INT < 33 ||
            c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        val importancia = g.getNotificationChannel(CANAL)?.importance ?: NotificationManager.IMPORTANCE_HIGH
        if (!permiso || !g.areNotificationsEnabled() || importancia < NotificationManager.IMPORTANCE_DEFAULT) {
            add(Problema.SIN_NOTIFICACIONES)
        }
        if (Build.VERSION.SDK_INT >= 31 && !c.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()) {
            add(Problema.SIN_ALARMA_EXACTA)
        }
        if (!g.isNotificationPolicyAccessGranted) add(Problema.NO_MOLESTAR)
        val filtro = g.currentInterruptionFilter
        val alarmasCalladas = Build.VERSION.SDK_INT >= 28 && g.isNotificationPolicyAccessGranted &&
            filtro == NotificationManager.INTERRUPTION_FILTER_PRIORITY &&
            g.notificationPolicy.priorityCategories and NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS == 0
        if (filtro == NotificationManager.INTERRUPTION_FILTER_NONE || alarmasCalladas) add(Problema.SILENCIO_TOTAL)
        if (c.getSystemService(AudioManager::class.java).getStreamVolume(AudioManager.STREAM_ALARM) == 0) {
            add(Problema.SIN_VOLUMEN)
        }
    }
}
