package com.yatoca.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.io.File

/**
 * La app reproduce su propio sonido como un despertador, por el volumen de ALARMA.
 * No se deja en manos de la notificación porque algunas marcas la callan en modo silencioso.
 */
object Sonido {
    private const val MAXIMO_MS = 15_000L
    private const val MAXIMO_BYTES = 30L * 1024 * 1024

    val atributos: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()

    private val principal = Handler(Looper.getMainLooper())
    private var parar: (() -> Unit)? = null
    private var alTerminar: (() -> Unit)? = null

    @Synchronized
    fun tocar(c: Context, ajustes: Ajustes) {
        callar()
        val audio = c.getSystemService(AudioManager::class.java)
        try {
            // Si el sonido propio falla, suena el de la app: nunca debe quedarse callada.
            val propio = if (ajustes.sonidoPropio == null) null else abrir(archivoPropio(c))
            val musica = propio
                ?: MediaPlayer.create(c, ajustes.tono.recurso, atributos, audio.generateAudioSessionId())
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

    private fun archivoPropio(c: Context) = File(c.filesDir, "sonido_propio")

    private fun abrir(archivo: File): MediaPlayer? {
        val musica = MediaPlayer()
        return try {
            musica.setAudioAttributes(atributos)
            musica.setDataSource(archivo.path)
            musica.prepare()
            musica
        } catch (e: Exception) {
            Log.w("YaToca", "No se pudo abrir el sonido propio", e)
            musica.release()
            null
        }
    }

    /**
     * Copia el audio elegido dentro de la app, para que siga sonando aunque se borre el original.
     * Devuelve false si no se puede leer, pesa demasiado o el teléfono no sabe reproducirlo; el anterior se conserva.
     */
    fun guardarPropio(c: Context, uri: Uri): Boolean {
        val nuevo = File(c.filesDir, "sonido_nuevo")
        try {
            val entrada = c.contentResolver.openInputStream(uri) ?: return false
            entrada.use { de ->
                nuevo.outputStream().use { a ->
                    val parte = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val n = de.read(parte)
                        if (n < 0) break
                        total += n
                        if (total > MAXIMO_BYTES) return false
                        a.write(parte, 0, n)
                    }
                }
            }
            (abrir(nuevo) ?: return false).release()
            return nuevo.renameTo(archivoPropio(c))
        } catch (e: Exception) {
            Log.w("YaToca", "No se pudo copiar el sonido", e)
            return false
        } finally {
            nuevo.delete()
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
