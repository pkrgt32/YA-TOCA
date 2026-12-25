package com.yatoca.app

import android.app.AlarmManager
import android.app.Application
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.AtomicFile
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.time.ZoneId

class YaTocaApp : Application() {
    val centro by lazy { Centro(this) }

    override fun onCreate() {
        super.onCreate()
        Avisos.crearCanal(this)
    }
}

val Context.centro: Centro get() = (applicationContext as YaTocaApp).centro

/** Único lugar que cambia los datos: guarda, muestra los avisos y programa la siguiente alarma. */
class Centro(private val app: Context, var reloj: () -> Long = System::currentTimeMillis) {

    private val archivo = File(app.filesDir, "ya_toca.json")
    private val _estado = MutableStateFlow(leer())
    val estado: StateFlow<Estado> = _estado

    val motor get() = Motor(ZoneId.systemDefault())

    /** Pregunta por todo lo que ya toca. Es seguro llamarlo en cualquier momento. */
    @Synchronized
    fun revisar() {
        val ahora = reloj()
        val e = _estado.value
        val cambios = e.recordatorios.map { motor.alLlegarLaHora(it, ahora, e.ajustes) }
        guardar(e.conCambios(cambios))
        for (c in cambios) {
            val r = c.recordatorio ?: continue
            if (c.avisar) Avisos.mostrar(app, r, e.ajustes.pantallaCompleta)
            else if (c.registro != null) Avisos.quitar(app, r.id)
        }
        if (cambios.any { it.avisar }) Avisos.sonar(app, e.ajustes)
        programarAlarma()
    }

    @Synchronized
    fun relojCambiado() {
        val e = _estado.value
        guardar(e.copy(recordatorios = e.recordatorios.map { motor.relojCambiado(it, reloj(), e.ajustes) }))
        revisar()
    }

    fun hecho(id: Int, vez: Long? = null) = responder(id, vez, motor::hecho)
    fun posponer(id: Int, vez: Long? = null) = responder(id, vez, motor::posponer)
    fun desdeAhora(id: Int) = responder(id, null, motor::desdeAhora)
    fun hoyNo(id: Int, vez: Long? = null) = responder(id, vez, motor::hoyNo)

    /**
     * [vez] viene de la notificación: si ya se está preguntando por otra vez, el toque llegó tarde y se ignora.
     * Devuelve cómo deshacer la respuesta, o null si no cambió nada.
     */
    @Synchronized
    private fun responder(id: Int, vez: Long?, accion: (Recordatorio, Long) -> Motor.Cambio): (() -> Unit)? {
        val antes = _estado.value.recordatorios.find { it.id == id }
        if (antes == null) {
            Avisos.quitar(app, id)
            return null
        }
        if (vez != null && antes.pendienteDesde != vez) {
            if (antes.pendienteDesde == null) Avisos.quitar(app, id)
            return null
        }
        val ahora = reloj()
        val cambio = accion(antes, ahora)
        if (cambio.recordatorio == antes) return null
        Sonido.callar()
        val e = _estado.value
        val fueHecho = cambio.registro?.respuesta == Respuesta.HECHO
        guardar(
            e.copy(
                recordatorios = e.recordatorios.mapNotNull {
                    if (it.id == id) cambio.recordatorio else if (fueHecho) motor.alHacerOtro(it, id, ahora) else it
                },
                historial = (e.historial + listOfNotNull(cambio.registro)).takeLast(MAX_HISTORIAL),
            ),
        )
        Avisos.quitar(app, id)
        programarAlarma()
        val siguientes = if (fueHecho) e.seguidores(id) else emptyList()
        return { deshacer(siguientes + antes, cambio.registro) }
    }

    @Synchronized
    private fun deshacer(antes: List<Recordatorio>, registro: Registro?) {
        val e = _estado.value
        guardar(
            e.copy(
                recordatorios = e.recordatorios.filter { r -> antes.none { it.id == r.id } } + antes,
                historial = if (registro == null) e.historial else e.historial - registro,
            ),
        )
        revisar()
    }

    /** Crea (id = 0) o modifica un recordatorio; con [desdeAhora], su tiempo empieza a contar ya. */
    @Synchronized
    fun guardarRecordatorio(r: Recordatorio, desdeAhora: Boolean = false) {
        val e = _estado.value
        val anterior = e.recordatorios.find { it.id == r.id }
        when {
            anterior == null -> {
                val id = e.ultimoId + 1
                guardar(e.copy(recordatorios = e.recordatorios + motor.programar(r.copy(id = id), reloj()), ultimoId = id))
            }
            // Solo cambió el nombre o el color: lo pendiente sigue pendiente.
            anterior.mismoHorario(r) -> reemplazar(anterior.copy(titulo = r.titulo, categoria = r.categoria, color = r.color))
            else -> {
                val nuevo = motor.programar(r, reloj())
                // Si ya estaba contando o preguntando tras el mismo recordatorio, no se pierde esta vez.
                val sigueContando = r.repeticion == Repeticion.TRAS_OTRO &&
                    anterior.repeticion == Repeticion.TRAS_OTRO && anterior.trasId == r.trasId
                reemplazar(if (sigueContando) nuevo.copy(proxima = anterior.proxima ?: anterior.pendienteDesde) else nuevo)
                Avisos.quitar(app, r.id)
            }
        }
        if (desdeAhora) this.desdeAhora(if (anterior == null) e.ultimoId + 1 else r.id)
        revisar()
    }

    @Synchronized
    fun activar(id: Int, activo: Boolean) {
        val r = _estado.value.recordatorios.find { it.id == id } ?: return
        reemplazar(if (activo) motor.programar(r, reloj()) else motor.pausar(r))
        if (!activo) Avisos.quitar(app, id)
        revisar()
    }

    @Synchronized
    fun borrar(id: Int) {
        val e = _estado.value
        guardar(e.copy(recordatorios = e.recordatorios.filter { it.id != id }))
        Avisos.quitar(app, id)
        programarAlarma()
    }

    @Synchronized
    fun cambiarAjustes(a: Ajustes) = guardar(_estado.value.copy(ajustes = a))

    private fun reemplazar(r: Recordatorio) {
        val e = _estado.value
        guardar(e.copy(recordatorios = e.recordatorios.map { if (it.id == r.id) r else it }))
    }

    private fun Estado.conCambios(cambios: List<Motor.Cambio>) = copy(
        recordatorios = cambios.mapNotNull { it.recordatorio },
        historial = (historial + cambios.mapNotNull { it.registro }).takeLast(MAX_HISTORIAL),
    )

    /** Una sola alarma: la más próxima. setAlarmClock es la única que suena puntual con el teléfono dormido. */
    private fun programarAlarma() {
        val alarmas = app.getSystemService(AlarmManager::class.java)
        val aviso = PendingIntent.getBroadcast(
            app, 0, Intent(app, Receptor::class.java).setAction(Receptor.TOCA),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val cuando = _estado.value.recordatorios.mapNotNull { it.siguienteAviso }.minOrNull()
        if (cuando == null) {
            alarmas.cancel(aviso)
            return
        }
        try {
            alarmas.setAlarmClock(AlarmManager.AlarmClockInfo(cuando, Avisos.abrirApp(app)), aviso)
        } catch (e: SecurityException) {
            // Android 12: la persona quitó el permiso de alarmas exactas. Sonará, pero puede retrasarse.
            alarmas.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cuando, aviso)
        }
    }

    private fun guardar(nuevo: Estado) {
        if (nuevo == _estado.value) return
        _estado.value = nuevo
        val atomico = AtomicFile(archivo)
        val salida = atomico.startWrite()
        try {
            salida.write(nuevo.aJson().toByteArray())
            atomico.finishWrite(salida)
        } catch (e: Exception) {
            atomico.failWrite(salida)
            throw e
        }
    }

    private fun leer(): Estado {
        val atomico = AtomicFile(archivo)
        if (!archivo.exists() && !File(archivo.path + ".bak").exists()) return Estado()
        return try {
            Estado.deJson(atomico.readFully().decodeToString())
        } catch (e: Exception) {
            // No se borra: se aparta una copia por si se puede recuperar.
            Log.e("YaToca", "No se pudo leer el archivo de recordatorios", e)
            archivo.renameTo(File(app.filesDir, "ya_toca_danado_${System.currentTimeMillis()}.json"))
            Estado()
        }
    }

    private companion object {
        const val MAX_HISTORIAL = 1000
    }
}

/** Recibe la alarma, los botones de la notificación y los avisos del sistema (encendido, cambio de hora). */
class Receptor : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val centro = context.centro
        val id = intent.getIntExtra(ID, 0)
        val vez = intent.getLongExtra(VEZ, 0)
        when (intent.action) {
            HECHO -> centro.hecho(id, vez)
            POSPONER -> centro.posponer(id, vez)
            HOY_NO -> centro.hoyNo(id, vez)
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> centro.relojCambiado()
            else -> centro.revisar()
        }
        // Mantiene despierto el teléfono hasta que termine de sonar.
        val espera = goAsync() ?: return
        Sonido.cuandoTermine { espera.finish() }
    }

    companion object {
        const val TOCA = "com.yatoca.TOCA"
        const val HECHO = "com.yatoca.HECHO"
        const val POSPONER = "com.yatoca.POSPONER"
        const val HOY_NO = "com.yatoca.HOY_NO"
        const val ID = "id"
        const val VEZ = "vez"
    }
}
