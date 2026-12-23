package com.yatoca.app

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class MotorTest {
    private val zona = ZoneId.of("America/Mexico_City")
    private val m = Motor(zona)
    private val a = Ajustes()

    private fun t(texto: String) = LocalDateTime.parse(texto).atZone(zona).toInstant().toEpochMilli()
    private fun f(ms: Long?) = ms?.let { java.time.Instant.ofEpochMilli(it).atZone(zona).toLocalDateTime().toString() }
    private fun rec(rep: Repeticion, hora: Int = 8 * 60) = Recordatorio(1, "x", Categoria.TAREA, rep, hora)

    @Test fun diarioSaltaAlDiaSiguiente() {
        val r = rec(Repeticion.DIAS)
        assertEquals("2026-01-05T08:00", f(m.siguiente(r, t("2026-01-05T07:59"))))
        assertEquals("2026-01-06T08:00", f(m.siguiente(r, t("2026-01-05T08:00"))))
    }

    @Test fun unSoloDiaDeLaSemana() {
        val r = rec(Repeticion.DIAS).copy(dias = setOf(1)) // 5 de enero de 2026 es lunes
        assertEquals("2026-01-12T08:00", f(m.siguiente(r, t("2026-01-05T09:00"))))
    }

    @Test fun mensualDia31UsaElUltimoDia() {
        val r = rec(Repeticion.MENSUAL).copy(diaDelMes = 31)
        assertEquals("2026-02-28T08:00", f(m.siguiente(r, t("2026-01-31T09:00"))))
        assertEquals("2028-02-29T08:00", f(m.siguiente(r, t("2028-01-31T09:00"))))
    }

    @Test fun cadaRatoDentroDelHorario() {
        val r = rec(Repeticion.CADA_RATO, 9 * 60).copy(categoria = Categoria.AGUA)
        assertEquals("2026-01-05T11:00", f(m.siguiente(r, t("2026-01-05T09:00"))))
        assertEquals("2026-01-06T09:00", f(m.siguiente(r, t("2026-01-05T21:00"))))
    }

    @Test fun insisteHastaQueContesten() {
        var r = m.programar(rec(Repeticion.DIAS), t("2026-01-05T07:00"))
        var avisos = 0
        while (r.siguienteAviso!! < t("2026-01-05T20:00")) {
            val c = m.alLlegarLaHora(r, r.siguienteAviso!!, a)
            assertTrue(c.avisar)
            r = c.recordatorio!!
            avisos++
        }
        assertEquals("2026-01-05T08:00", f(r.pendienteDesde))
        // 12 en la primera hora (cada 5) + 9:00 a 19:45 (cada 15)
        assertEquals(12 + 44, avisos)
        val c = m.hecho(r, t("2026-01-05T20:01"))
        assertEquals(Respuesta.HECHO, c.registro!!.respuesta)
        assertNull(c.recordatorio!!.insistirEn)
        assertEquals("2026-01-06T08:00", f(c.recordatorio!!.siguienteAviso))
    }

    @Test fun deNocheDescansaTrasLaPrimeraHora() {
        var r = m.programar(rec(Repeticion.DIAS, 22 * 60 + 30), t("2026-01-05T07:00"))
        val avisos = mutableListOf<String?>()
        while (r.siguienteAviso!! < t("2026-01-06T08:00")) {
            val x = r.siguienteAviso!!
            avisos += f(x)
            r = m.alLlegarLaHora(r, x, a).recordatorio!!
        }
        assertTrue("2026-01-05T23:25" in avisos)
        assertTrue("2026-01-06T07:00" in avisos)
        assertTrue(avisos.none { it!! > "2026-01-05T23:31" && it < "2026-01-06T07:00" })
    }

    @Test fun sinPausaDeNocheNoDescansa() {
        val r = m.programar(rec(Repeticion.DIAS, 22 * 60), t("2026-01-05T07:00")).copy(pendienteDesde = t("2026-01-05T22:00"), insistirEn = t("2026-01-06T02:00"))
        val c = m.alLlegarLaHora(r, t("2026-01-06T02:00"), a.copy(pausaNoche = false))
        assertEquals("2026-01-06T02:15", f(c.recordatorio!!.insistirEn))
    }

    @Test fun telefonoApagadoVariosDiasPreguntaSoloLaUltima() {
        val r = m.programar(rec(Repeticion.DIAS), t("2026-01-05T07:00"))
        val c = m.alLlegarLaHora(r, t("2026-01-08T12:00"), a)
        assertTrue(c.avisar)
        assertEquals("2026-01-08T08:00", f(c.recordatorio!!.pendienteDesde))
        assertEquals("2026-01-09T08:00", f(c.recordatorio!!.proxima))
    }

    @Test fun siLlegaOtraVezLaAnteriorQuedaSinRespuesta() {
        var r = m.programar(rec(Repeticion.DIAS), t("2026-01-05T07:00"))
        r = m.alLlegarLaHora(r, t("2026-01-05T08:00"), a).recordatorio!!
        val c = m.alLlegarLaHora(r, t("2026-01-06T08:00"), a)
        assertEquals(Respuesta.SIN_RESPUESTA, c.registro!!.respuesta)
        assertEquals("2026-01-06T08:00", f(c.recordatorio!!.pendienteDesde))
    }

    @Test fun elAguaNoSePreguntaDeMadrugada() {
        val r = m.programar(rec(Repeticion.CADA_RATO, 9 * 60).copy(categoria = Categoria.AGUA), t("2026-01-05T20:00"))
        var x = m.alLlegarLaHora(r, t("2026-01-05T21:00"), a)
        assertTrue(x.avisar)
        x = m.alLlegarLaHora(x.recordatorio!!, t("2026-01-05T21:35"), a)
        assertFalse(x.avisar)
        assertEquals("2026-01-06T09:00", f(x.recordatorio!!.siguienteAviso))
        // Teléfono apagado desde antes y encendido a medianoche
        val tarde = m.alLlegarLaHora(r, t("2026-01-06T00:10"), a)
        assertFalse(tarde.avisar)
        assertEquals("2026-01-06T09:00", f(tarde.recordatorio!!.siguienteAviso))
    }

    @Test fun hoyNoVuelveMananaEnPagosYCosasDeUnaVez() {
        val una = rec(Repeticion.UNA_VEZ).copy(fecha = LocalDate.parse("2026-01-05"))
        var r = m.alLlegarLaHora(m.programar(una, t("2026-01-05T07:00")), t("2026-01-05T08:00"), a).recordatorio!!
        assertEquals("2026-01-06T08:00", f(m.hoyNo(r, t("2026-01-05T08:10")).recordatorio!!.siguienteAviso))

        r = m.programar(rec(Repeticion.MENSUAL).copy(diaDelMes = 5), t("2026-01-05T07:00"))
        r = m.alLlegarLaHora(r, t("2026-01-05T08:00"), a).recordatorio!!
        r = m.hoyNo(r, t("2026-01-05T08:10")).recordatorio!!
        assertEquals("2026-01-06T08:00", f(r.siguienteAviso))
        r = m.alLlegarLaHora(r, t("2026-01-06T08:00"), a).recordatorio!!
        assertEquals("2026-02-05T08:00", f(m.hecho(r, t("2026-01-06T08:05")).recordatorio!!.siguienteAviso))
    }

    @Test fun hoyNoEnAguaCallaElRestoDelDia() {
        var r = m.programar(rec(Repeticion.CADA_RATO, 9 * 60).copy(categoria = Categoria.AGUA), t("2026-01-05T08:00"))
        r = m.alLlegarLaHora(r, t("2026-01-05T09:00"), a).recordatorio!!
        assertEquals("2026-01-06T09:00", f(m.hoyNo(r, t("2026-01-05T09:01")).recordatorio!!.siguienteAviso))
    }

    @Test fun horasExactasDeMedicamento() {
        var r = rec(Repeticion.CADA_RATO).copy(categoria = Categoria.MEDICAMENTO, horas = listOf(8 * 60, 14 * 60 + 30, 21 * 60))
        r = m.programar(r, t("2026-01-05T08:00"))
        assertEquals("2026-01-05T14:30", f(r.siguienteAviso))
        r = m.alLlegarLaHora(r, t("2026-01-05T14:30"), a).recordatorio!!
        // Saltar una toma no cancela las demás
        r = m.hoyNo(r, t("2026-01-05T14:31")).recordatorio!!
        assertEquals("2026-01-05T21:00", f(r.siguienteAviso))
        r = m.alLlegarLaHora(r, t("2026-01-05T21:00"), a).recordatorio!!
        // La última toma del día no caduca como el agua
        assertTrue(m.alLlegarLaHora(r, t("2026-01-05T21:40"), a).avisar)
        assertEquals("2026-01-06T08:00", f(m.hecho(r, t("2026-01-05T21:45")).recordatorio!!.siguienteAviso))
    }

    @Test fun hechoPorAdelantadoNoVuelveASonarHoy() {
        val r = m.programar(rec(Repeticion.DIAS), t("2026-01-05T07:00"))
        val h = m.hecho(r, t("2026-01-05T07:30")).recordatorio!!
        assertEquals("2026-01-06T08:00", f(h.siguienteAviso))
        assertEquals("2026-01-06T08:00", f(m.relojCambiado(h, t("2026-01-05T07:40"), a).siguienteAviso))
    }

    @Test fun unaVezHechoTermina() {
        val una = m.programar(rec(Repeticion.UNA_VEZ).copy(fecha = LocalDate.parse("2026-01-05")), t("2026-01-05T07:00"))
        assertNull(m.hecho(una, t("2026-01-05T07:30")).recordatorio)
    }

    @Test fun posponerDiezMinutos() {
        val r = m.alLlegarLaHora(m.programar(rec(Repeticion.DIAS), t("2026-01-05T07:00")), t("2026-01-05T08:00"), a).recordatorio!!
        assertEquals("2026-01-05T08:12", f(m.posponer(r, t("2026-01-05T08:02")).recordatorio!!.siguienteAviso))
    }

    @Test fun viajeAOtraZonaMantieneLaHoraLocal() {
        val r = m.programar(rec(Repeticion.DIAS), t("2026-01-05T07:00"))
        val madrid = Motor(ZoneId.of("Europe/Madrid"))
        val n = madrid.relojCambiado(r, t("2026-01-05T07:00"), a)
        assertEquals(8 * 60, madrid.minutoDelDia(n.siguienteAviso!!))
    }

    @Test fun relojMalPuestoEnElFuturoSeRecupera() {
        var r = m.programar(rec(Repeticion.DIAS), t("2030-01-05T07:00"))
        r = m.alLlegarLaHora(r, t("2030-01-05T08:00"), a).recordatorio!!
        r = m.hoyNo(r, t("2030-01-05T08:01")).recordatorio!!
        assertEquals("2026-01-05T08:00", f(m.relojCambiado(r, t("2026-01-05T07:00"), a).siguienteAviso))
    }

    @Test fun enPausaNoAvisa() {
        val r = m.pausar(m.programar(rec(Repeticion.DIAS), t("2026-01-05T07:00")))
        assertNull(r.siguienteAviso)
        assertFalse(m.alLlegarLaHora(r, t("2026-01-09T08:00"), a).avisar)
    }
}
