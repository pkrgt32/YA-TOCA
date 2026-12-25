package com.yatoca.app

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId

/** Prueba la app completa sobre un Android simulado: alarma real del sistema, notificación, botones y pantallas. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "es-w400dp-h860dp-xhdpi")
class AppTest {
    @get:Rule val pantalla = createAndroidComposeRule<MainActivity>()

    private val app: Context = ApplicationProvider.getApplicationContext()
    private val centro get() = app.centro
    private val gestor = app.getSystemService(NotificationManager::class.java)
    private val alarmas = shadowOf(app.getSystemService(AlarmManager::class.java))
    private var ahora = hoyA(7, 0)

    private fun hoyA(h: Int, m: Int) = LocalDateTime.of(2026, 1, 5, h, m).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Before fun preparar() {
        centro.reloj = { ahora }
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(true)
        refrescar()
    }

    /** Pausa y reanuda la app, como al salir y volver. */
    private fun refrescar() {
        pantalla.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.STARTED)
        pantalla.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        pantalla.waitForIdle()
    }

    private fun medicina() = centro.guardarRecordatorio(
        Recordatorio(0, "Pastilla de la presión", Categoria.MEDICAMENTO, Repeticion.DIAS, 8 * 60),
    )

    private fun suenaLaAlarma() {
        ahora = alarmas.peekNextScheduledAlarm()!!.triggerAtMs
        Receptor().onReceive(app, Intent(Receptor.TOCA))
    }

    private fun aviso(id: Int): Notification? = shadowOf(gestor).getNotification(id)

    private fun tocar(n: Notification, boton: String) {
        val i = shadowOf(n.actions.first { it.title == boton }.actionIntent).savedIntent
        Receptor().onReceive(app, i)
    }

    private fun foto(nombre: String) = pantalla.onRoot().captureRoboImage("build/fotos/$nombre.png")

    @Test fun alarmaAvisaInsisteYSeCalla() {
        medicina()
        assertEquals(hoyA(8, 0), alarmas.peekNextScheduledAlarm()!!.triggerAtMs)
        assertNotNull("debe ser alarma de reloj, la única puntual", alarmas.peekNextScheduledAlarm()!!.alarmClockInfo)
        suenaLaAlarma()
        assertEquals(listOf("Ya lo hice", "En 10 min", "Hoy no"), aviso(1)!!.actions.map { it.title })
        suenaLaAlarma()
        assertEquals(hoyA(8, 5), ahora)
        tocar(aviso(1)!!, "En 10 min")
        assertNull(aviso(1))
        assertEquals(hoyA(8, 15), alarmas.peekNextScheduledAlarm()!!.triggerAtMs)
        suenaLaAlarma()
        tocar(aviso(1)!!, "Ya lo hice")
        assertNull(aviso(1))
        assertEquals(hoyA(8, 0) + Motor.DIA, alarmas.peekNextScheduledAlarm()!!.triggerAtMs)
        assertEquals(1, centro.estado.value.historial.size)
    }

    @Test fun botonViejoNoContestaLaVezNueva() {
        medicina()
        suenaLaAlarma()
        val viejo = shadowOf(aviso(1)!!.actions[0].actionIntent).savedIntent.clone() as Intent
        ahora = hoyA(8, 0) + Motor.DIA
        centro.revisar()
        Receptor().onReceive(app, viejo)
        assertNotNull(centro.estado.value.recordatorios[0].pendienteDesde)
    }

    @Test fun sobreviveAReinicio() {
        medicina()
        val leido = Centro(app) { hoyA(8, 30) }
        assertEquals(centro.estado.value, leido.estado.value)
        leido.revisar()
        assertNotNull(aviso(1))
    }

    @Test fun archivoDanadoSeApartaSinRomperLaApp() {
        medicina()
        File(app.filesDir, "ya_toca.json").writeText("{roto")
        assertTrue(Centro(app).estado.value.recordatorios.isEmpty())
        assertTrue(app.filesDir.list()!!.any { it.startsWith("ya_toca_danado_") })
    }

    @Test fun canalSuenaComoAlarmaYPasaNoMolestar() {
        assertFalse(gestor.getNotificationChannel(Avisos.CANAL).canBypassDnd())
        assertTrue(Avisos.Problema.NO_MOLESTAR in Avisos.problemas(app, Ajustes()))
        shadowOf(gestor).setNotificationPolicyAccessGranted(true)
        // El Android simulado no actualiza canales ya creados, así que se revisa lo que la app le pide.
        val canal = Avisos.canal(app)
        assertNull("el sonido lo pone la app", canal.sound)
        assertTrue(canal.canBypassDnd())
        assertFalse(Avisos.Problema.NO_MOLESTAR in Avisos.problemas(app, Ajustes()))
        gestor.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_NONE)
        assertTrue(Avisos.Problema.SILENCIO_TOTAL in Avisos.problemas(app, Ajustes()))
    }

    @Test fun crearDesdeLaPantalla() {
        foto("1-vacio")
        pantalla.onNodeWithContentDescription("Agregar").performClick()
        foto("2-elegir")
        pantalla.onNodeWithText("Pago").performClick()
        pantalla.onNodeWithText("Guardar").performScrollTo().performClick()
        pantalla.onNodeWithText("Escribe qué te recuerdo.").assertExists()
        pantalla.onNode(hasSetTextAction()).performTextInput("Pagar la luz " + "x".repeat(200))
        pantalla.onNodeWithText("Guardar").performScrollTo().performClick()
        val r = centro.estado.value.recordatorios.single()
        assertEquals(80, r.titulo.length)
        assertEquals(Repeticion.MENSUAL, r.repeticion)
        assertEquals(hoyA(10, 0), r.proxima)
    }

    @Test fun validaDiasYHorario() {
        pantalla.onNodeWithContentDescription("Agregar").performClick()
        pantalla.onNodeWithText("Medicamento").performClick()
        pantalla.onNode(hasSetTextAction()).performTextInput("Vitamina")
        foto("3-formulario")
        NOMBRES_DIAS.forEach { pantalla.onNodeWithContentDescription(it).performClick() }
        pantalla.onNodeWithText("Guardar").performScrollTo().performClick()
        pantalla.onNodeWithText("Elige al menos un día.").assertExists()
        assertTrue(centro.estado.value.recordatorios.isEmpty())
    }

    private fun variosDatos() {
        medicina()
        centro.guardarRecordatorio(Recordatorio(0, "Tomar agua", Categoria.AGUA, Repeticion.CADA_RATO, 7 * 60 + 30))
        centro.guardarRecordatorio(Recordatorio(0, "Pagar la luz", Categoria.PAGO, Repeticion.MENSUAL, 10 * 60, diaDelMes = 5))
        centro.guardarRecordatorio(Recordatorio(0, "Comprar leche", Categoria.COMPRA, Repeticion.UNA_VEZ, 18 * 60, java.time.LocalDate.of(2026, 1, 5)))
        ahora = hoyA(7, 30); centro.revisar()
        ahora = hoyA(7, 41); centro.hecho(2)
        ahora = hoyA(8, 0); centro.revisar()
        ahora = hoyA(8, 12); refrescar()
    }

    @Test fun hoyYDeshacer() {
        shadowOf(app as android.app.Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        shadowOf(gestor).setNotificationPolicyAccessGranted(true)
        variosDatos()
        foto("4-hoy")
        pantalla.onAllNodesWithText("Ya lo hice")[0].performClick()
        pantalla.waitForIdle()
        assertNull(centro.estado.value.recordatorios.first { it.id == 1 }.pendienteDesde)
        pantalla.onNodeWithText("Deshacer").performClick()
        pantalla.waitForIdle()
        assertNotNull(centro.estado.value.recordatorios.first { it.id == 1 }.pendienteDesde)
        assertEquals(1, centro.estado.value.historial.size)
    }

    @Test fun todosPausarYBorrar() {
        variosDatos()
        pantalla.onNodeWithText("Todos").performClick()
        foto("5-todos")
        pantalla.onNodeWithContentDescription("Activar Pagar la luz").performClick()
        assertFalse(centro.estado.value.recordatorios.first { it.id == 3 }.activo)
        pantalla.onNodeWithText("Comprar leche").performClick()
        pantalla.onNodeWithText("Borrar recordatorio").performScrollTo().performClick()
        pantalla.onNodeWithText("Borrar").performClick()
        assertEquals(3, centro.estado.value.recordatorios.size)
    }

    @Test fun pantallaCompletaCubreYSeCierraAlContestar() {
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
        val sombra = shadowOf(app as android.app.Application)
        medicina()
        while (sombra.nextStartedActivity != null) { /* vaciar */ }
        suenaLaAlarma()
        assertEquals(AlarmaActivity::class.java.name, sombra.nextStartedActivity.component!!.className)
        assertNotNull(aviso(1)!!.fullScreenIntent)

        androidx.test.core.app.ActivityScenario.launch(AlarmaActivity::class.java).use { alarma ->
            // La pantalla principal sigue detrás: se busca el botón de la que tiene el título "Ya toca".
            fun boton(texto: String) = pantalla.onNode(hasText(texto) and hasAnyAncestor(hasAnyDescendant(hasText("Ya toca"))))
            pantalla.waitForIdle()
            alarma.onActivity { assertFalse(it.isFinishing); it.window.decorView.captureRoboImage("build/fotos/7-pantalla-completa.png") }
            pantalla.mainClock.advanceTimeBy(2_000)
            boton("Ya lo hice").performClick()
            pantalla.waitForIdle()
            assertNull(centro.estado.value.recordatorios[0].pendienteDesde)
            alarma.onActivity { assertTrue(it.isFinishing) }
        }
    }

    @Test fun enModoSilenciosoSuenaComoAlarmaYSeCallaAlContestar() {
        val sombras = mutableListOf<org.robolectric.shadows.ShadowMediaPlayer>()
        org.robolectric.shadows.ShadowMediaPlayer.setMediaInfoProvider { org.robolectric.shadows.ShadowMediaPlayer.MediaInfo(4_600, 0) }
        org.robolectric.shadows.ShadowMediaPlayer.setCreateListener { _: MediaPlayer, s -> sombras += s }
        app.getSystemService(AudioManager::class.java).ringerMode = AudioManager.RINGER_MODE_SILENT
        medicina()
        suenaLaAlarma()
        assertEquals(1, sombras.size)
        assertEquals(org.robolectric.shadows.ShadowMediaPlayer.State.STARTED, sombras[0].state)
        assertEquals(AudioAttributes.USAGE_ALARM, Sonido.atributos.usage)
        tocar(aviso(1)!!, "Ya lo hice")
        assertEquals(org.robolectric.shadows.ShadowMediaPlayer.State.END, sombras[0].state)
    }

    @Test fun elegirSonido() {
        org.robolectric.shadows.ShadowMediaPlayer.setMediaInfoProvider { org.robolectric.shadows.ShadowMediaPlayer.MediaInfo(4_600, 0) }
        pantalla.onNodeWithText("Ajustes").performClick()
        val lista = pantalla.onNode(hasScrollAction())
        lista.performScrollToNode(hasText("Probar un aviso"))
        foto("13-sonido")
        pantalla.onNodeWithText("Gotas").performClick()
        assertEquals(Tono.GOTAS, centro.estado.value.ajustes.tono)
        centro.cambiarAjustes(centro.estado.value.ajustes.copy(sonidoPropio = "Mi canción"))
        assertEquals(centro.estado.value, Estado.deJson(centro.estado.value.aJson()))
        pantalla.waitForIdle()
        pantalla.onNodeWithText("Mío: Mi canción").assertExists()
        pantalla.onNodeWithText("Suave").performClick()
        assertNull(centro.estado.value.ajustes.sonidoPropio)
    }

    @Test fun audioPropioSeCopiaYSiFallaSuenaElDeLaApp() {
        val propio = File(app.filesDir, "sonido_propio")
        org.robolectric.shadows.ShadowMediaPlayer.setMediaInfoProvider { org.robolectric.shadows.ShadowMediaPlayer.MediaInfo(4_600, 0) }
        fun uri(n: String, datos: ByteArray) = android.net.Uri.parse("content://audios/$n").also {
            shadowOf(app.contentResolver).registerInputStream(it, datos.inputStream())
        }
        assertTrue(Sonido.guardarPropio(app, uri("a", ByteArray(100) { 7 })))
        assertEquals(100L, propio.length())
        // Demasiado grande: se rechaza y se conserva el anterior
        assertFalse(Sonido.guardarPropio(app, uri("b", ByteArray(31 * 1024 * 1024))))
        assertEquals(100L, propio.length())
        assertFalse(File(app.filesDir, "sonido_nuevo").exists())

        // El archivo propio no se puede abrir: debe sonar el de la app
        org.robolectric.shadows.ShadowMediaPlayer.addException(
            org.robolectric.shadows.util.DataSource.toDataSource(propio.path), java.io.IOException("dañado"),
        )
        val sombras = mutableListOf<org.robolectric.shadows.ShadowMediaPlayer>()
        org.robolectric.shadows.ShadowMediaPlayer.setCreateListener { _: MediaPlayer, s -> sombras += s }
        Sonido.tocar(app, Ajustes(sonidoPropio = "x"))
        assertEquals(1, sombras.count { it.state == org.robolectric.shadows.ShadowMediaPlayer.State.STARTED })
        assertNotEquals(propio.path, sombras.first { it.state == org.robolectric.shadows.ShadowMediaPlayer.State.STARTED }.dataSource.toString())
        Sonido.callar()
    }

    @Test fun botonEmpezarDesdeAhora() {
        variosDatos()
        pantalla.onNodeWithText("Todos").performClick()
        // Solo el agua cuenta tiempo; los de hora fija no llevan el botón
        pantalla.onAllNodesWithText("Empezar desde ahora").assertCountEquals(1)
        val antes = centro.estado.value.recordatorios.first { it.id == 2 }.proxima
        pantalla.onNodeWithText("Empezar desde ahora").performClick()
        pantalla.waitForIdle()
        foto("14-empezar")
        assertEquals(hoyA(10, 12), centro.estado.value.recordatorios.first { it.id == 2 }.proxima)
        assertEquals(centro.estado.value, Estado.deJson(centro.estado.value.aJson()))
        pantalla.onNodeWithText("Próximo aviso: Hoy, 10:12").assertExists()
        pantalla.onNodeWithText("Deshacer").performClick()
        pantalla.waitForIdle()
        assertEquals(antes, centro.estado.value.recordatorios.first { it.id == 2 }.proxima)
    }

    @Test fun guardarYEmpezarDesdeAhora() {
        pantalla.onNodeWithContentDescription("Agregar").performClick()
        pantalla.onNodeWithText("Tomar agua").performClick()
        pantalla.onNodeWithText("Guardar y empezar desde ahora").performScrollTo().performClick()
        assertEquals(hoyA(9, 0), centro.estado.value.recordatorios.single().proxima)
        assertEquals(ahora, centro.estado.value.recordatorios.single().desdeEsteMomento)
        assertEquals(hoyA(9, 0), alarmas.peekNextScheduledAlarm()!!.triggerAtMs)
    }

    @Test fun colorElegidoPorLaPersona() {
        shadowOf(app as android.app.Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        variosDatos()
        pantalla.onNodeWithText("Todos").performClick()
        pantalla.onNodeWithText("Pastilla de la presión").performClick()
        pantalla.onNodeWithContentDescription("Morado").performScrollTo().performClick()
        foto("15-elegir-color")
        pantalla.onNodeWithText("Guardar").performScrollTo().performClick()
        val r = centro.estado.value.recordatorios.first { it.id == 1 }
        assertEquals(ColorRecordatorio.MORADO, r.color)
        assertNotNull("cambiar el color no borra lo pendiente", r.pendienteDesde)
        listOf(2 to ColorRecordatorio.AZUL, 3 to ColorRecordatorio.VERDE).forEach { (id, c) ->
            centro.guardarRecordatorio(centro.estado.value.recordatorios.first { it.id == id }.copy(color = c))
        }
        assertEquals(centro.estado.value, Estado.deJson(centro.estado.value.aJson()))
        pantalla.waitForIdle()
        foto("16-todos-color")
        pantalla.onNodeWithText("Hoy").performClick()
        foto("17-hoy-color")
    }

    @Test @Config(qualifiers = "+night") fun coloresDeNoche() {
        variosDatos()
        centro.estado.value.recordatorios.zip(ColorRecordatorio.entries).forEach { (r, c) -> centro.guardarRecordatorio(r.copy(color = c)) }
        pantalla.onNodeWithText("Todos").performClick()
        foto("18-noche-color")
    }

    @Test fun toqueAccidentalAlAparecerNoCuenta() {
        medicina()
        suenaLaAlarma()
        pantalla.mainClock.autoAdvance = false
        androidx.test.core.app.ActivityScenario.launch(AlarmaActivity::class.java).use {
            pantalla.mainClock.advanceTimeBy(300)
            pantalla.onNode(hasText("Ya lo hice") and hasAnyAncestor(hasAnyDescendant(hasText("Ya toca")))).performClick()
            pantalla.mainClock.advanceTimeBy(100)
            assertNotNull(centro.estado.value.recordatorios[0].pendienteDesde)
        }
    }

    @Test fun loPospuestoNoReapareceCuandoSuenaOtraCosa() {
        medicina()
        suenaLaAlarma()
        centro.posponer(1)
        assertTrue(centro.estado.value.recordatorios[0].pospuesto)
        androidx.test.core.app.ActivityScenario.launch(AlarmaActivity::class.java).use {
            pantalla.waitForIdle()
            it.onActivity { a -> assertTrue(a.isFinishing) }
        }
        suenaLaAlarma()
        assertFalse(centro.estado.value.recordatorios[0].pospuesto)
    }

    @Test fun pantallaCompletaSePuedeApagar() {
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
        pantalla.onNodeWithText("Ajustes").performClick()
        pantalla.onNode(hasScrollAction()).performScrollToNode(hasContentDescription("Aviso a pantalla completa"))
        pantalla.onNodeWithContentDescription("Aviso a pantalla completa").performClick()
        assertFalse(centro.estado.value.ajustes.pantallaCompleta)
        val sombra = shadowOf(app as android.app.Application)
        medicina()
        while (sombra.nextStartedActivity != null) { /* vaciar */ }
        suenaLaAlarma()
        assertNull(sombra.nextStartedActivity)
        assertNull(aviso(1)!!.fullScreenIntent)
        assertFalse(Avisos.Problema.SIN_PONER_ENCIMA in Avisos.problemas(app, centro.estado.value.ajustes))
    }

    @Test fun leeDatosDeLaVersionAnterior() {
        medicina()
        val viejo = org.json.JSONObject(centro.estado.value.aJson())
        viejo.getJSONObject("ajustes").run { remove("pantallaCompleta"); remove("tono") }
        for (campo in listOf("horas", "espera", "trasId", "pospuesto")) viejo.getJSONArray("recordatorios").getJSONObject(0).remove(campo)
        assertEquals(centro.estado.value, Estado.deJson(viejo.toString()))
    }

    @Test fun horasExactasDesdeLaPantalla() {
        pantalla.onNodeWithContentDescription("Agregar").performClick()
        pantalla.onNodeWithText("Medicamento").performClick()
        pantalla.onNode(hasSetTextAction()).performTextInput("Antibiótico")
        pantalla.onNodeWithText("Varias veces al día").performClick()
        pantalla.onNodeWithText("A horas exactas").performScrollTo().performClick()
        foto("8-horas-exactas")
        pantalla.onAllNodesWithContentDescription("Quitar", substring = true)[1].performScrollTo().performClick()
        pantalla.onNodeWithText("Guardar").performScrollTo().performClick()
        assertEquals(listOf(8 * 60, 20 * 60), centro.estado.value.recordatorios.single().horas)
    }

    @Test fun intervaloEscritoPorLaPersona() {
        pantalla.onNodeWithContentDescription("Agregar").performClick()
        pantalla.onNodeWithText("Tomar agua").performClick()
        fun escribir(campo: String, n: String) =
            pantalla.onNode(hasSetTextAction() and hasText(campo)).performScrollTo().performTextReplacement(n)
        // Vacío, muy corto o muy largo no se guarda ni rompe la pantalla
        for ((h, m) in listOf("" to "", "0" to "0", "0" to "4", "99" to "0")) {
            escribir("Horas", h)
            escribir("Minutos", m)
            pantalla.onNodeWithText("Guardar").performScrollTo().performClick()
            pantalla.onNodeWithText("Escribe cada cuánto", substring = true).assertExists()
        }
        pantalla.onNodeWithText("Cada hora").performScrollTo().performClick()
        pantalla.onNode(hasSetTextAction() and hasText("Horas")).assertTextContains("1")
        escribir("Horas", "0")
        escribir("Minutos", "45")
        foto("10-cada")
        pantalla.onNodeWithText("Guardar").performScrollTo().performClick()
        val r = centro.estado.value.recordatorios.single()
        assertEquals(45, r.cadaMinutos)
        assertEquals(listOf(540, 585, 630), r.horasDelDia.take(3))
        assertEquals("1 h 30 min", cadaCuanto(90))
    }

    @Test fun pastillaBQuinceMinutosDespuesDeLaA() {
        medicina()
        refrescar()
        pantalla.onNodeWithContentDescription("Agregar").performClick()
        pantalla.onNodeWithText("Medicamento").performClick()
        pantalla.onNode(hasSetTextAction()).performTextInput("Pastilla B")
        pantalla.onNodeWithText("Después de otro").performClick()
        pantalla.onNodeWithText("Guardar").performScrollTo().performClick()
        pantalla.onNodeWithText("Elige después de cuál.").assertExists()
        pantalla.onNodeWithText("Elegir").performScrollTo().performClick()
        pantalla.onNodeWithText("Pastilla de la presión").performClick()
        foto("11-despues-de-otro")
        pantalla.onNodeWithText("Guardar").performScrollTo().performClick()
        assertEquals(1, centro.estado.value.recordatorios[1].trasId)

        suenaLaAlarma()
        ahora = hoyA(8, 3)
        val deshacer = centro.hecho(1)!!
        assertEquals(hoyA(8, 18), alarmas.peekNextScheduledAlarm()!!.triggerAtMs)
        deshacer()
        assertNull("deshacer también cancela la espera", centro.estado.value.recordatorios.first { it.id == 2 }.proxima)
        centro.hecho(1)
        assertEquals(centro.estado.value, Estado.deJson(centro.estado.value.aJson()))
        suenaLaAlarma()
        assertEquals("Pastilla B", aviso(2)!!.extras.getString(Notification.EXTRA_TITLE))
        pantalla.onNodeWithText("Todos").performClick()
        pantalla.onNodeWithText("15 min después de «Pastilla de la presión»").assertExists()
    }

    @Test fun cambiarLaEsperaMientrasCuentaNoPierdeElAviso() {
        medicina()
        centro.guardarRecordatorio(Recordatorio(0, "B", Categoria.MEDICAMENTO, Repeticion.TRAS_OTRO, 0, trasId = 1, espera = 15))
        centro.hecho(1)
        fun b() = centro.estado.value.recordatorios.first { it.id == 2 }
        centro.guardarRecordatorio(b().copy(espera = 20))
        assertEquals(hoyA(7, 15), b().proxima)
        // De "después de otro" a diario y de vuelta no arrastra la hora vieja
        centro.guardarRecordatorio(b().copy(repeticion = Repeticion.DIAS, hora = 9 * 60))
        assertEquals(hoyA(9, 0), b().proxima)
        centro.guardarRecordatorio(b().copy(repeticion = Repeticion.TRAS_OTRO))
        assertNull(b().siguienteAviso)
    }

    @Test fun laMismaPastillaDesdeQueLaTomo() {
        pantalla.onNodeWithContentDescription("Agregar").performClick()
        pantalla.onNodeWithText("Medicamento").performClick()
        pantalla.onNode(hasSetTextAction()).performTextInput("Antibiótico")
        pantalla.onNodeWithText("Varias veces al día").performClick()
        pantalla.onNodeWithText("Desde que lo tomo").performScrollTo().performClick()
        pantalla.onNode(hasSetTextAction() and hasText("Horas")).performScrollTo().performTextReplacement("6")
        pantalla.onNode(hasSetTextAction() and hasText("Minutos")).performScrollTo().performTextReplacement("30")
        foto("12-desde-que-lo-tomo")
        pantalla.onNodeWithText("Guardar").performScrollTo().performClick()
        suenaLaAlarma()
        assertEquals(hoyA(8, 0), ahora)
        ahora = hoyA(8, 20)
        centro.hecho(1)
        assertEquals(hoyA(14, 50), alarmas.peekNextScheduledAlarm()!!.triggerAtMs)
    }

    @Test fun cambiarSoloElNombreNoPierdeLoPendiente() {
        medicina()
        suenaLaAlarma()
        val r = centro.estado.value.recordatorios[0]
        centro.guardarRecordatorio(r.copy(titulo = "Otra"))
        assertEquals(r.pendienteDesde, centro.estado.value.recordatorios[0].pendienteDesde)
    }

    @Test @Config(qualifiers = "+night") fun ajustes() {
        pantalla.onNodeWithText("Ajustes").performClick()
        foto("6-ajustes-noche")
        pantalla.onNode(hasScrollAction()).performScrollToNode(hasText("Cada 3 min"))
        foto("9-ajustes-abajo")
        pantalla.onNodeWithText("Cada 3 min").performClick()
        assertEquals(3, centro.estado.value.ajustes.insistirCada)
    }
}
