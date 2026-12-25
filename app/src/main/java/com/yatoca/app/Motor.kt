package com.yatoca.app

import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** Todas las reglas de cuándo toca y cuándo insistir. No depende de Android para poder probarse a fondo. */
class Motor(private val zona: ZoneId) {

    /** Resultado de un cambio: el recordatorio nuevo (null = ya terminó) y lo que se anota en el historial. */
    data class Cambio(val recordatorio: Recordatorio?, val registro: Registro? = null, val avisar: Boolean = false)

    fun dia(instante: Long): LocalDate = Instant.ofEpochMilli(instante).atZone(zona).toLocalDate()

    fun minutoDelDia(instante: Long): Int =
        Instant.ofEpochMilli(instante).atZone(zona).let { it.hour * 60 + it.minute }

    fun instante(dia: LocalDate, minuto: Int): Long =
        dia.atTime(minuto / 60, minuto % 60).atZone(zona).toInstant().toEpochMilli()

    /** Primera vez que toca después de [ahora]. */
    fun siguiente(r: Recordatorio, ahora: Long): Long? {
        // Si el reloj estuvo mal puesto, un "saltar" muy lejano no debe apagar el recordatorio.
        val desde = if (r.saltarHasta <= ahora + 2 * DIA) maxOf(ahora, r.saltarHasta) else ahora
        val hoy = dia(desde)
        val opciones: Sequence<Long> = when (r.repeticion) {
            Repeticion.DESDE_LA_ULTIMA, Repeticion.TRAS_OTRO -> emptySequence() // la fija la respuesta
            Repeticion.UNA_VEZ -> sequenceOf(instante(requireNotNull(r.fecha), r.hora))
            Repeticion.DIAS -> (0L..7L).asSequence().map(hoy::plusDays)
                .filter { it.dayOfWeek.value in r.dias }.map { instante(it, r.hora) }
            Repeticion.CADA_RATO -> (0L..1L).asSequence().map(hoy::plusDays)
                .flatMap { d -> vecesDelDia(r, d) }
            Repeticion.MENSUAL -> (0L..1L).asSequence().map { YearMonth.from(hoy).plusMonths(it) }
                .map { instante(it.atDay(minOf(r.diaDelMes, it.lengthOfMonth())), r.hora) }
                .plus(listOfNotNull(r.fecha).map { instante(it, r.hora) })
        }
        return opciones.filter { it > desde }.minOrNull()
    }

    private fun vecesDelDia(r: Recordatorio, d: LocalDate): Sequence<Long> {
        val inicio = r.desdeEsteMomento
        if (inicio == null || r.horas.isNotEmpty() || dia(inicio) != d) return r.horasDelDia.asSequence().map { instante(d, it) }
        val fin = instante(d, r.horaFin)
        return generateSequence(inicio + r.cadaMinutos * MINUTO) { it + r.cadaMinutos * MINUTO }.takeWhile { it <= fin }
    }

    /** "Empezar desde ahora": el primer aviso llega cuando pase la espera. Los demás días siguen su horario normal. */
    fun desdeAhora(r: Recordatorio, ahora: Long): Cambio {
        if (!r.puedeEmpezarAhora) return Cambio(r)
        val limpio = sinPendiente(r).copy(activo = true, saltarHasta = 0)
        val nuevo = when (r.repeticion) {
            Repeticion.DESDE_LA_ULTIMA -> esperar(limpio, ahora)
            Repeticion.TRAS_OTRO -> limpio.copy(proxima = ahora + r.espera * MINUTO)
            else -> limpio.copy(desdeEsteMomento = ahora).let { it.copy(proxima = siguiente(it, ahora)) }
        }
        return Cambio(nuevo, r.pendienteDesde?.let { registro(r, it, Respuesta.SIN_RESPUESTA, ahora) })
    }

    /** Deja listo un recordatorio nuevo, editado o reactivado. */
    fun programar(r: Recordatorio, ahora: Long): Recordatorio {
        val limpio = r.copy(activo = true, pendienteDesde = null, insistirEn = null, pospuesto = false, saltarHasta = 0, desdeEsteMomento = null)
        // Si ya pasó, se pregunta de inmediato en vez de perderse.
        val conFecha = r.repeticion == Repeticion.UNA_VEZ || r.repeticion == Repeticion.DESDE_LA_ULTIMA
        val proxima = if (r.repeticion == Repeticion.TRAS_OTRO) null else if (conFecha) instante(requireNotNull(r.fecha), r.hora) else siguiente(limpio, ahora)
        return limpio.copy(proxima = proxima)
    }

    fun pausar(r: Recordatorio) = sinPendiente(r).copy(activo = false, proxima = null)

    /** Se llama cuando llega la hora de avisar. Si todavía no toca nada, no cambia nada. */
    fun alLlegarLaHora(r: Recordatorio, ahora: Long, ajustes: Ajustes): Cambio {
        if (!r.activo) return Cambio(r)
        val proxima = r.proxima
        if (proxima != null && proxima <= ahora) {
            // Si el teléfono estuvo apagado y pasaron varias, solo se pregunta por la última.
            var ultima: Long = proxima
            if (r.repeticion != Repeticion.UNA_VEZ) {
                while (true) ultima = siguiente(r, ultima)?.takeIf { it <= ahora } ?: break
            }
            val nuevo = r.copy(
                pendienteDesde = ultima,
                proxima = if (r.repeticion == Repeticion.UNA_VEZ) null else siguiente(r, ahora),
            )
            if (caduco(nuevo, ahora)) {
                return Cambio(sinPendiente(nuevo), registro(r, ultima, Respuesta.SIN_RESPUESTA, ahora))
            }
            val perdida = r.pendienteDesde?.let { registro(r, it, Respuesta.SIN_RESPUESTA, ahora) }
            return Cambio(nuevo.copy(insistirEn = cuandoInsistir(nuevo, ahora, ajustes), pospuesto = false), perdida, avisar = true)
        }
        val insistir = r.insistirEn
        if (r.pendienteDesde != null && insistir != null && insistir <= ahora) {
            if (caduco(r, ahora)) {
                return Cambio(sinPendiente(r), registro(r, r.pendienteDesde, Respuesta.SIN_RESPUESTA, ahora))
            }
            return Cambio(r.copy(insistirEn = cuandoInsistir(r, ahora, ajustes), pospuesto = false), avisar = true)
        }
        return Cambio(r)
    }

    /** "Ya lo hice". Sirve también antes de la hora, para lo que toca hoy. */
    fun hecho(r: Recordatorio, ahora: Long): Cambio {
        val tocaba = r.pendienteDesde ?: r.proxima ?: return Cambio(r)
        val registro = registro(r, tocaba, Respuesta.HECHO, ahora)
        if (r.repeticion == Repeticion.UNA_VEZ) return Cambio(null, registro)
        if (r.repeticion == Repeticion.DESDE_LA_ULTIMA) return Cambio(esperar(r, ahora), registro)
        if (r.pendienteDesde != null) {
            // En el pago mensual, el día extra pedido con "Hoy no" ya no hace falta.
            val limpio = sinPendiente(r).copy(fecha = null)
            return Cambio(limpio.copy(proxima = siguiente(limpio, ahora)), registro)
        }
        val adelantado = r.copy(saltarHasta = tocaba, fecha = null)
        return Cambio(adelantado.copy(proxima = siguiente(adelantado, ahora)), registro)
    }

    /** Vuelve a tocar cuando pase la espera, contada desde [ahora]. */
    private fun esperar(r: Recordatorio, ahora: Long): Recordatorio {
        val proxima = ahora + r.espera * MINUTO
        return sinPendiente(r).copy(proxima = proxima, fecha = dia(proxima), hora = minutoDelDia(proxima))
    }

    /** Se hizo [hecho]: los que van después de ese empiezan su espera. */
    fun alHacerOtro(r: Recordatorio, hecho: Int, ahora: Long): Recordatorio =
        if (r.activo && r.repeticion == Repeticion.TRAS_OTRO && r.trasId == hecho) r.copy(proxima = ahora + r.espera * MINUTO) else r

    fun posponer(r: Recordatorio, ahora: Long): Cambio =
        if (r.pendienteDesde == null) Cambio(r) else Cambio(r.copy(insistirEn = ahora + POSPONER_MIN * MINUTO, pospuesto = true))

    /**
     * "Hoy no". Lo que no se repite pronto (una sola vez, pago mensual) se vuelve a preguntar mañana para que
     * no se olvide; un medicamento de varias tomas solo salta esta; lo demás sigue en su próximo día.
     */
    fun hoyNo(r: Recordatorio, ahora: Long): Cambio {
        val tocaba = r.pendienteDesde ?: return Cambio(r)
        val registro = registro(r, tocaba, Respuesta.HOY_NO, ahora)
        val manana = dia(ahora).plusDays(1)
        val base = sinPendiente(r)
        val nuevo = when (r.repeticion) {
            Repeticion.DESDE_LA_ULTIMA -> esperar(r, ahora)
            Repeticion.TRAS_OTRO -> base
            Repeticion.UNA_VEZ -> base.copy(fecha = manana)
            Repeticion.MENSUAL -> base.copy(fecha = manana)
            Repeticion.CADA_RATO if r.saltaSoloEstaVez -> base
            Repeticion.DIAS, Repeticion.CADA_RATO -> base.copy(saltarHasta = instante(manana, 0) - 1)
        }
        return Cambio(if (r.porEspera) nuevo else nuevo.copy(proxima = siguiente(nuevo, ahora)), registro)
    }

    /** Cambió la hora o la zona horaria del teléfono. */
    fun relojCambiado(r: Recordatorio, ahora: Long, ajustes: Ajustes): Recordatorio {
        if (!r.activo) return r
        val proxima = when {
            // Una espera es tiempo transcurrido: no cambia con la zona horaria.
            r.proxima == null || r.proxima <= ahora || r.porEspera -> r.proxima
            r.repeticion == Repeticion.UNA_VEZ -> instante(requireNotNull(r.fecha), r.hora)
            else -> siguiente(r, ahora)
        }
        val insistir = r.insistirEn?.let { cuandoInsistir(r, ahora, ajustes) }
        return r.copy(proxima = proxima, insistirEn = insistir)
    }

    private fun sinPendiente(r: Recordatorio) = r.copy(pendienteDesde = null, insistirEn = null, pospuesto = false)

    /** El agua de las 9 de la noche ya no se pregunta a medianoche. */
    private fun caduco(r: Recordatorio, ahora: Long): Boolean {
        val desde = r.pendienteDesde ?: return false
        return r.repeticion == Repeticion.CADA_RATO && r.categoria == Categoria.AGUA &&
            ahora > maxOf(instante(dia(desde), r.horasDelDia.last()), desde) + GRACIA_MIN * MINUTO
    }

    private fun cuandoInsistir(r: Recordatorio, ahora: Long, a: Ajustes): Long {
        val primeraHora = ahora - (r.pendienteDesde ?: ahora) < 60 * MINUTO
        val cada = if (primeraHora) a.insistirCada else maxOf(a.insistirCada, 15)
        val cuando = ahora + cada * MINUTO
        // La primera hora se insiste siempre; después se respeta el sueño y se retoma al despertar.
        if (primeraHora || !a.pausaNoche || !duerme(minutoDelDia(cuando), a)) return cuando
        val despierta = instante(dia(cuando), a.duermeA)
        return if (despierta > cuando) despierta else instante(dia(cuando).plusDays(1), a.duermeA)
    }

    private fun duerme(minuto: Int, a: Ajustes) =
        if (a.duermeDe <= a.duermeA) minuto in a.duermeDe until a.duermeA else minuto >= a.duermeDe || minuto < a.duermeA

    private fun registro(r: Recordatorio, tocaba: Long, respuesta: Respuesta, ahora: Long) =
        Registro(r.id, r.titulo, r.categoria, tocaba, respuesta, ahora)

    companion object {
        const val MINUTO = 60_000L
        const val DIA = 24 * 60 * MINUTO
        const val POSPONER_MIN = 10
        const val GRACIA_MIN = 30
    }
}
