package com.yatoca.app

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PantallaAjustes(a: Ajustes, problemas: List<Avisos.Problema>, alCambiar: (Ajustes) -> Unit, alArreglado: () -> Unit) {
    val contexto = LocalContext.current
    LazyColumn(contentPadding = MARGEN_LISTA, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Titulo("Ajustes") }
        items(problemas, key = { it }) { TarjetaProblema(it, alArreglado) }
        item { ElegirSonido(a, alCambiar) }
        item {
            OutlinedButton(
                { Avisos.probar(contexto, a) }, Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = RoundedCornerShape(16.dp),
            ) { Text("Probar un aviso") }
        }
        item {
            Seccion("Pantalla completa")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "El aviso cubre la pantalla estés haciendo lo que estés haciendo, también con el teléfono bloqueado.",
                    Modifier.weight(1f).padding(end = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Switch(
                    a.pantallaCompleta, { alCambiar(a.copy(pantallaCompleta = it)) },
                    Modifier.semantics { contentDescription = "Aviso a pantalla completa" },
                )
            }
        }
        item {
            Seccion("Si no contesto, vuelve a preguntar")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(3, 5, 10, 15).forEach { m ->
                    Opcion("Cada $m min", a.insistirCada == m) { alCambiar(a.copy(insistirCada = m)) }
                }
            }
            Text(
                "Después de una hora baja a cada 15 minutos, y no para hasta que contestes.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item {
            Seccion("Al dormir")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Lo que siga sin respuesta después de una hora descansa de noche y vuelve al despertar.",
                    Modifier.weight(1f).padding(end = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Switch(
                    a.pausaNoche, { alCambiar(a.copy(pausaNoche = it)) },
                    Modifier.semantics { contentDescription = "Pausar la insistencia al dormir" },
                )
            }
        }
        if (a.pausaNoche) {
            item { BotonHora("Me duermo", a.duermeDe) { alCambiar(a.copy(duermeDe = it)) } }
            item { BotonHora("Me despierto", a.duermeA) { alCambiar(a.copy(duermeA = it)) } }
        }
        item {
            Text(
                "Tus recordatorios se guardan solo en este teléfono. Si desinstalas la app, se borran. " +
                    "Ya Toca es una ayuda para recordar y no sustituye las indicaciones de tu médico.",
                Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ElegirSonido(a: Ajustes, alCambiar: (Ajustes) -> Unit) {
    val contexto = LocalContext.current
    val alcance = rememberCoroutineScope()
    val actuales by rememberUpdatedState(a)
    var error by remember { mutableStateOf(false) }

    fun usar(nuevo: Ajustes) {
        error = false
        alCambiar(nuevo)
        Sonido.tocar(contexto, nuevo)
    }
    fun ponerPropio(uri: Uri, nombre: () -> String?) {
        alcance.launch {
            val titulo = withContext(Dispatchers.IO) {
                if (Sonido.guardarPropio(contexto, uri)) runCatching(nombre).getOrNull() ?: "Mi sonido" else null
            }
            if (titulo != null) usar(actuales.copy(sonidoPropio = titulo)) else error = true
        }
    }
    val archivo = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) ponerPropio(uri) {
            contexto.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0)?.substringBeforeLast('.') else null
            }
        }
    }
    val delTelefono = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val uri = r.data?.let { IntentCompat.getParcelableExtra(it, RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java) }
        if (uri != null) ponerPropio(uri) { RingtoneManager.getRingtone(contexto, uri)?.getTitle(contexto) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Seccion("Sonido")
        Text("Toca uno para oírlo y usarlo.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Tono.entries.forEach { t ->
                Opcion(t.nombre, a.sonidoPropio == null && a.tono == t) { usar(a.copy(tono = t, sonidoPropio = null)) }
            }
            a.sonidoPropio?.let { Opcion("Mío: $it", true) { usar(a) } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val mod = Modifier.weight(1f).heightIn(min = 56.dp)
            OutlinedButton({
                contexto.siExiste {
                    delTelefono.launch(
                        Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                            .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALL)
                            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false),
                    )
                }
            }, mod, shape = RoundedCornerShape(16.dp)) { Text("Tonos del teléfono", textAlign = TextAlign.Center) }
            OutlinedButton({ contexto.siExiste { archivo.launch("audio/*") } }, mod, shape = RoundedCornerShape(16.dp)) {
                Text("Poner mi audio", textAlign = TextAlign.Center)
            }
        }
        if (error) Text("No pude usar ese audio. Prueba con otro, de menos de 30 MB.", color = MaterialTheme.colorScheme.error)
        Text("Un audio largo suena solo los primeros 15 segundos.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun Context.siExiste(accion: () -> Unit) = try {
    accion()
} catch (e: ActivityNotFoundException) {
    Toast.makeText(this, "Tu teléfono no tiene una app para elegir audios", Toast.LENGTH_LONG).show()
}

@Composable
fun TarjetaProblema(p: Avisos.Problema, alArreglado: () -> Unit) {
    val contexto = LocalContext.current
    val ajustesApp = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, contexto.packageName)
    val pedir = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { concedido ->
        // Si Android ya no deja preguntar, se abre la pantalla donde se activa a mano.
        val actividad = contexto.actividad()
        if (!concedido && actividad?.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) == false) {
            contexto.abrir(ajustesApp)
        }
        alArreglado()
    }
    val (texto, detalle, boton) = when (p) {
        Avisos.Problema.SIN_NOTIFICACIONES ->
            Triple("Los avisos están apagados", "Sin este permiso no puedo recordarte nada.", "Activar avisos")
        Avisos.Problema.SIN_ALARMA_EXACTA ->
            Triple("Los avisos pueden llegar tarde", "Falta el permiso de alarmas y recordatorios.", "Dar permiso")
        Avisos.Problema.SIN_PONER_ENCIMA ->
            Triple("Que cubra toda la pantalla", "Busca Ya Toca y permite «Mostrar sobre otras apps». Se puede apagar en Ajustes.", "Dar permiso")
        Avisos.Problema.SIN_PANTALLA_BLOQUEADA ->
            Triple("Que cubra la pantalla bloqueada", "Permite las notificaciones de pantalla completa.", "Dar permiso")
        Avisos.Problema.NO_MOLESTAR ->
            Triple("Que suene en No molestar", "En la lista que se abre, busca Ya Toca y actívala.", "Dar permiso")
        Avisos.Problema.SILENCIO_TOTAL ->
            Triple("El teléfono está en silencio total", "Así Android no deja sonar ninguna alarma. Permite las alarmas en No molestar.", "Abrir ajustes")
        Avisos.Problema.SIN_VOLUMEN ->
            Triple("El volumen de alarma está en cero", "Ya Toca suena con ese volumen.", "Subir volumen")
    }
    Tarjeta {
        Column(Modifier.padding(16.dp)) {
            Text(texto, style = MaterialTheme.typography.titleMedium)
            Text(detalle, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button({
                when (p) {
                    Avisos.Problema.SIN_NOTIFICACIONES ->
                        if (Build.VERSION.SDK_INT >= 33 &&
                            !contexto.tiene(Manifest.permission.POST_NOTIFICATIONS)
                        ) pedir.launch(Manifest.permission.POST_NOTIFICATIONS) else contexto.abrir(ajustesApp)
                    Avisos.Problema.SIN_ALARMA_EXACTA -> if (Build.VERSION.SDK_INT >= 31) contexto.abrir(
                        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${contexto.packageName}")),
                    )
                    Avisos.Problema.SIN_PONER_ENCIMA -> contexto.abrir(
                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${contexto.packageName}")),
                    )
                    Avisos.Problema.SIN_PANTALLA_BLOQUEADA -> if (Build.VERSION.SDK_INT >= 34) contexto.abrir(
                        Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${contexto.packageName}")),
                    )
                    Avisos.Problema.NO_MOLESTAR -> contexto.abrir(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                    Avisos.Problema.SILENCIO_TOTAL -> contexto.abrir(Intent("android.settings.ZEN_MODE_SETTINGS"))
                    Avisos.Problema.SIN_VOLUMEN -> contexto.abrir(Intent(Settings.ACTION_SOUND_SETTINGS))
                }
            }, Modifier.padding(top = 12.dp).heightIn(min = 48.dp), shape = RoundedCornerShape(14.dp)) { Text(boton) }
        }
    }
}

private fun Context.tiene(permiso: String) = checkSelfPermission(permiso) == android.content.pm.PackageManager.PERMISSION_GRANTED

/** Algunas marcas no incluyen todas las pantallas de ajustes; en ese caso se abren los ajustes generales. */
private fun Context.abrir(intento: Intent) = try {
    startActivity(intento)
} catch (e: ActivityNotFoundException) {
    startActivity(Intent(Settings.ACTION_SETTINGS))
}

private tailrec fun Context.actividad(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.actividad()
    else -> null
}
