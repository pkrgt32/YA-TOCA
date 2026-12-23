package com.yatoca.app

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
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
        assertTrue(Avisos.Problema.NO_MOLESTAR in Avisos.problemas(app))
        shadowOf(gestor).setNotificationPolicyAccessGranted(true)
        // El Android simulado no actualiza canales ya creados, así que se revisa lo que la app le pide.
        val canal = Avisos.canal(app)
        assertEquals(AudioAttributes.USAGE_ALARM, canal.audioAttributes.usage)
        assertTrue(canal.canBypassDnd())
        assertFalse(Avisos.Problema.NO_MOLESTAR in Avisos.problemas(app))
        gestor.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_NONE)
        assertTrue(Avisos.Problema.SILENCIO_TOTAL in Avisos.problemas(app))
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
        pantalla.onNodeWithText("Cada 3 min").performScrollTo().performClick()
        assertEquals(3, centro.estado.value.ajustes.insistirCada)
    }
}
