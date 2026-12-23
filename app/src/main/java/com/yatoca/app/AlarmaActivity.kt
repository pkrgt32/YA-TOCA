package com.yatoca.app

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay

/** El aviso que cubre toda la pantalla. Se cierra solo cuando ya no queda nada por contestar. */
class AlarmaActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT < 27) {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        setContent { TemaYaToca { PantallaAlarma(centro, ::finish) } }
    }
}

/** Tiempo en que se ignoran los toques: si la persona estaba escribiendo, no debe marcar algo como hecho sin querer. */
private const val PROTECCION_MS = 1_000L

@Composable
private fun PantallaAlarma(centro: Centro, alCerrar: () -> Unit) {
    val estado by centro.estado.collectAsStateWithLifecycle()
    val pendientes = estado.recordatorios
        .filter { it.pendienteDesde != null && !it.pospuesto }
        .sortedBy { it.pendienteDesde }
    val r = pendientes.firstOrNull()
    LaunchedEffect(r == null) { if (r == null) alCerrar() }
    if (r == null) return

    var activa by remember { mutableStateOf(false) }
    LaunchedEffect(r.id, r.pendienteDesde) {
        activa = false
        delay(PROTECCION_MS)
        activa = true
    }
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
            Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally,
        ) {
            Titulo("Ya toca")
            TarjetaPendiente(
                r, centro.reloj(),
                alHecho = { centro.hecho(r.id, r.pendienteDesde) },
                alPosponer = { centro.posponer(r.id, r.pendienteDesde) },
                alHoyNo = { centro.hoyNo(r.id, r.pendienteDesde) },
                activa = activa,
            )
            if (pendientes.size > 1) Text("Y ${pendientes.size - 1} más por contestar")
            TextButton(alCerrar, Modifier.heightIn(min = 52.dp)) { Text("Cerrar y preguntarme luego") }
        }
    }
}
