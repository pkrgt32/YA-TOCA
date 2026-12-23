package com.yatoca.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.util.Log

/**
 * La app reproduce su propio sonido como un despertador, por el volumen de ALARMA.
 * No se deja en manos de la notificación porque algunas marcas la callan en modo silencioso.
 */
object Sonido {
    private const val MAXIMO_MS = 8_000L

    val atributos: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()

    private val principal = Handler(Looper.getMainLooper())
    private var parar: (() -> Unit)? = null
    private var alTerminar: (() -> Unit)? = null

    @Synchronized
    fun tocar(c: Context) {
        callar()
        val audio = c.getSystemService(AudioManager::class.java)
        try {
            val musica = MediaPlayer.create(c, R.raw.ya_toca, atributos, audio.generateAudioSessionId())
                ?: error("El teléfono no pudo abrir el sonido")
            // Baja la música que esté sonando mientras dura el aviso.
            val foco = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(atributos).build()
            parar = {
                musica.release()
                audio.abandonAudioFocusRequest(foco)
            }
            audio.requestAudioFocus(foco)
            musica.setOnCompletionListener { callar() }
            musica.start()
            principal.postDelayed(::callar, MAXIMO_MS)
        } catch (e: Exception) {
            Log.e("YaToca", "No se pudo reproducir el sonido", e)
            callar()
        }
    }

    @Synchronized
    fun callar() {
        principal.removeCallbacksAndMessages(null)
        parar?.invoke()
        parar = null
        alTerminar?.invoke()
        alTerminar = null
    }

    /** Ejecuta [accion] cuando deje de sonar, o de inmediato si no está sonando. */
    @Synchronized
    fun cuandoTermine(accion: () -> Unit) {
        if (parar == null) accion() else alTerminar = accion
    }
}
