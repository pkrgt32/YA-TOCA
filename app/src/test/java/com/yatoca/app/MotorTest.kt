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

    @Test fun desdeLaUltimaCuentaDesdeLaTomaReal() {
        var r = rec(Repeticion.DESDE_LA_ULTIMA).copy(fecha = LocalDate.parse("2026-01-05"), espera = 8 * 60)
        r = m.programar(r, t("2026-01-05T07:00"))
        r = m.alLlegarLaHora(r, t("2026-01-05T08:00"), a).recordatorio!!
        assertNull(r.proxima)
        r = m.hecho(r, t("2026-01-05T08:40")).recordatorio!!
        assertEquals("2026-01-05T16:40", f(r.siguienteAviso))
        // Tomada antes de tiempo: vuelve a contar desde ese momento
        assertEquals("2026-01-06T00:00", f(m.hecho(r, t("2026-01-05T16:00")).recordatorio!!.siguienteAviso))
        // Saltada: espera otra vez, sin quedarse callada para siempre
        r = m.alLlegarLaHora(r, t("2026-01-05T16:40"), a).recordatorio!!
        assertEquals("2026-01-06T00:41", f(m.hoyNo(r, t("2026-01-05T16:41")).recordatorio!!.siguienteAviso))
        // Viajar no cambia la espera
        assertEquals(r.proxima, Motor(ZoneId.of("Europe/Madrid")).relojCambiado(r, t("2026-01-05T17:00"), a).proxima)
    }

    @Test fun trasOtroSoloSuenaCuandoSeHaceElAnterior() {
        var b = m.programar(rec(Repeticion.TRAS_OTRO).copy(id = 2, trasId = 1, espera = 15), t("2026-01-05T07:00"))
        assertNull(b.siguienteAviso)
        assertNull(m.alHacerOtro(b, 9, t("2026-01-05T08:00")).siguienteAviso)
        b = m.alHacerOtro(b, 1, t("2026-01-05T08:07"))
        assertEquals("2026-01-05T08:22", f(b.siguienteAviso))
        b = m.alLlegarLaHora(b, t("2026-01-05T08:22"), a).recordatorio!!
        assertEquals("2026-01-05T08:27", f(b.siguienteAviso))
        assertNull(m.hecho(b, t("2026-01-05T08:23")).recordatorio!!.siguienteAviso)
        assertNull(m.hoyNo(b, t("2026-01-05T08:23")).recordatorio!!.siguienteAviso)
        assertNull(m.alHacerOtro(m.pausar(b), 1, t("2026-01-05T09:00")).siguienteAviso)
    }

    @Test fun noSePuedenEncadenarEnCirculo() {
        val a1 = rec(Repeticion.DIAS)
        val b = rec(Repeticion.TRAS_OTRO).copy(id = 2, trasId = 1)
        val c = rec(Repeticion.TRAS_OTRO).copy(id = 3, trasId = 2)
        val una = rec(Repeticion.UNA_VEZ).copy(id = 4)
        val e = Estado(listOf(a1, b, c, una))
        assertEquals(emptyList<Int>(), e.puedenIrAntesDe(1).map { it.id })
        assertEquals(listOf(1), e.puedenIrAntesDe(2).map { it.id })
        assertEquals(listOf(1, 2, 3), e.puedenIrAntesDe(0).map { it.id })
    }

    @Test fun empezarDesdeAhoraSoloCambiaHoy() {
        val agua = m.programar(rec(Repeticion.CADA_RATO, 9 * 60).copy(categoria = Categoria.AGUA), t("2026-01-05T09:30"))
        var r = m.desdeAhora(agua, t("2026-01-05T15:20")).recordatorio!!
        val veces = mutableListOf<String?>()
        repeat(4) {
            val x = r.proxima!!
            veces += f(x)
            r = m.hecho(m.alLlegarLaHora(r, x, a).recordatorio!!, x).recordatorio!!
        }
        assertEquals(listOf("2026-01-05T17:20", "2026-01-05T19:20", "2026-01-06T09:00", "2026-01-06T11:00"), veces)
        // Muy tarde: ya no cabe hoy, sigue mañana
        assertEquals("2026-01-06T09:00", f(m.desdeAhora(agua, t("2026-01-05T20:30")).recordatorio!!.proxima))
        // En pausa: se reactiva
        assertEquals("2026-01-05T17:20", f(m.desdeAhora(m.pausar(agua), t("2026-01-05T15:20")).recordatorio!!.siguienteAviso))
    }

    @Test fun empezarDesdeAhoraEnEsperas() {
        val tras = rec(Repeticion.TRAS_OTRO).copy(trasId = 9, espera = 15, pendienteDesde = t("2026-01-05T10:00"), insistirEn = t("2026-01-05T10:05"))
        val c = m.desdeAhora(tras, t("2026-01-05T10:02"))
        assertEquals("2026-01-05T10:17", f(c.recordatorio!!.siguienteAviso))
        assertEquals(Respuesta.SIN_RESPUESTA, c.registro!!.respuesta)
        val misma = rec(Repeticion.DESDE_LA_ULTIMA).copy(fecha = LocalDate.parse("2026-01-04"), espera = 480)
        assertEquals("2026-01-05T18:00", f(m.desdeAhora(misma, t("2026-01-05T10:00")).recordatorio!!.siguienteAviso))
        val diario = m.programar(rec(Repeticion.DIAS), t("2026-01-05T07:00"))
        assertEquals(diario, m.desdeAhora(diario, t("2026-01-05T07:00")).recordatorio)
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
