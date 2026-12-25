package com.yatoca.app

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.LocalDate

private const val MAX_TITULO = 80
private val INTERVALO_VALIDO = 5..23 * 60
private val ESPERA_VALIDA = 1..99 * 60

/** Un punto de partida ya llenado para que casi siempre baste con escribir el nombre y guardar. */
private fun inicial(c: Categoria, ahora: Long, motor: Motor): Recordatorio {
    val hoy = motor.dia(ahora)
    val enUnaHora = (motor.minutoDelDia(ahora) / 60 + 1) * 60
    val pronto = if (enUnaHora < 24 * 60) hoy to enUnaHora else hoy.plusDays(1) to 9 * 60
    val base = Recordatorio(0, "", c, Repeticion.UNA_VEZ, pronto.second, pronto.first, diaDelMes = hoy.dayOfMonth)
    return when (c) {
        Categoria.MEDICAMENTO -> base.copy(repeticion = Repeticion.DIAS, hora = 8 * 60)
        Categoria.PAGO -> base.copy(repeticion = Repeticion.MENSUAL, hora = 10 * 60)
        Categoria.AGUA -> base.copy(titulo = "Tomar agua", repeticion = Repeticion.CADA_RATO, hora = 9 * 60)
        Categoria.COMPRA, Categoria.TAREA -> base
    }
}

@Composable
fun PantallaEditar(
    original: Recordatorio?, estado: Estado, ahora: Long, motor: Motor,
    alGuardar: (Recordatorio, Boolean) -> Unit, alBorrar: () -> Unit, alCerrar: () -> Unit,
) {
    var r by remember { mutableStateOf(original) }
    var confirmarBorrar by remember { mutableStateOf(false) }
    val actual = r

    Scaffold { margen ->
        Column(
            Modifier.padding(margen).imePadding().fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IconButton({ if (original == null && actual != null) r = null else alCerrar() }) {
                Icon(painterResource(R.drawable.ic_atras), "Volver")
            }
            if (actual == null) {
                Titulo("¿Qué no quieres olvidar?")
                Categoria.entries.forEach { c -> OpcionCategoria(c) { r = inicial(c, ahora, motor) } }
            } else {
                Formulario(actual, original, estado, ahora, motor, { r = it }, alGuardar)
                if (original != null) TextButton({ confirmarBorrar = true }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text("Borrar recordatorio", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
    if (confirmarBorrar) AlertDialog(
        onDismissRequest = { confirmarBorrar = false },
        title = { Text("¿Borrar «${original?.titulo}»?") },
        text = {
            val luego = estado.seguidores(original?.id ?: 0).joinToString { "«${it.titulo}»" }
            Text(
                "Ya no te avisará. Esto no se puede deshacer." +
                    if (luego.isEmpty()) "" else " También dejará de sonar lo que va después: $luego.",
            )
        },
        confirmButton = { TextButton(alBorrar) { Text("Borrar", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton({ confirmarBorrar = false }) { Text("Conservar") } },
    )
}

@Composable
private fun OpcionCategoria(c: Categoria, alTocar: () -> Unit) = Surface(
    onClick = alTocar, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
) {
    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        IconoCategoria(c)
        Text(c.nombre, Modifier.padding(start = 16.dp), style = MaterialTheme.typography.titleMedium)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Formulario(
    r: Recordatorio, original: Recordatorio?, estado: Estado, ahora: Long, motor: Motor,
    alCambiar: (Recordatorio) -> Unit, alGuardar: (Recordatorio, Boolean) -> Unit,
) {
    val contexto = LocalContext.current
    val hoy = motor.dia(ahora)
    var error by remember { mutableStateOf<String?>(null) }
    fun cambiar(nuevo: Recordatorio) { error = null; alCambiar(nuevo) }

    Titulo(if (original == null) r.categoria.nombre else "Editar recordatorio")
    OutlinedTextField(
        r.titulo, { cambiar(r.copy(titulo = it.take(MAX_TITULO).replace('\n', ' '))) }, Modifier.fillMaxWidth(),
        label = { Text("¿Qué te recuerdo?") }, placeholder = { Text("Ej.: ${r.categoria.ejemplo}") },
        shape = RoundedCornerShape(16.dp), maxLines = 3,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
    )

    Seccion("¿Cada cuándo?")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // "Desde la última vez" se elige dentro de "Varias veces al día", para no mostrar tantas opciones.
        (Repeticion.entries - Repeticion.DESDE_LA_ULTIMA).forEach { op ->
            val elegida = r.repeticion == op || (op == Repeticion.CADA_RATO && r.repeticion == Repeticion.DESDE_LA_ULTIMA)
            Opcion(op.nombre, elegida) {
                val fecha = if (op == Repeticion.UNA_VEZ) r.fecha?.takeIf { it >= hoy } ?: hoy else null
                if (!elegida) cambiar(r.copy(repeticion = op, fecha = fecha))
            }
        }
    }

    when (r.repeticion) {
        Repeticion.UNA_VEZ -> {
            BotonDato("Día", nombreDia(r.fecha ?: hoy, hoy)) {
                contexto.elegirDia(r.fecha ?: hoy, hoy) { cambiar(r.copy(fecha = it)) }
            }
            BotonHora("Hora", r.hora) { cambiar(r.copy(hora = it)) }
        }
        Repeticion.DIAS -> {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                (1..7).forEach { d ->
                    val puesto = d in r.dias
                    FilledTonalIconToggleButton(
                        puesto, { cambiar(r.copy(dias = if (puesto) r.dias - d else r.dias + d)) },
                        Modifier.weight(1f).height(48.dp).semantics { contentDescription = NOMBRES_DIAS[d - 1] },
                        colors = IconButtonDefaults.filledTonalIconToggleButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            checkedContainerColor = MaterialTheme.colorScheme.primary,
                            checkedContentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) { Text(INICIALES[d - 1], style = MaterialTheme.typography.labelLarge) }
                }
            }
            BotonHora("Hora", r.hora) { cambiar(r.copy(hora = it)) }
        }
        Repeticion.CADA_RATO, Repeticion.DESDE_LA_ULTIMA -> {
            val desdeUltima = r.repeticion == Repeticion.DESDE_LA_ULTIMA
            val exactas = !desdeUltima && r.horas.isNotEmpty()
            val porRato = r.copy(repeticion = Repeticion.CADA_RATO, fecha = null)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Opcion("Cada cierto tiempo", !desdeUltima && !exactas) { cambiar(porRato.copy(horas = emptyList())) }
                Opcion("A horas exactas", exactas) { if (!exactas) cambiar(porRato.copy(horas = listOf(8 * 60, 14 * 60, 20 * 60))) }
                Opcion(if (r.categoria == Categoria.MEDICAMENTO) "Desde que lo tomo" else "Desde que lo hago", desdeUltima) {
                    if (!desdeUltima) {
                        val base = inicial(Categoria.TAREA, ahora, motor)
                        cambiar(
                            r.copy(
                                repeticion = Repeticion.DESDE_LA_ULTIMA, fecha = base.fecha, hora = base.hora,
                                horas = emptyList(), espera = 8 * 60,
                            ),
                        )
                    }
                }
            }
            if (desdeUltima) {
                Text("Cuando toques «Ya lo hice», te vuelvo a avisar después de:", style = MaterialTheme.typography.bodyLarge)
                CampoTiempo(r.espera) { cambiar(r.copy(espera = it)) }
                BotonDato("Próxima vez, día", nombreDia(r.fecha ?: hoy, hoy)) {
                    contexto.elegirDia(r.fecha ?: hoy, hoy) { cambiar(r.copy(fecha = it)) }
                }
                BotonHora("Próxima vez, hora", r.hora) { cambiar(r.copy(hora = it)) }
            } else if (exactas) HorasExactas(r.horas) { cambiar(r.copy(horas = it)) }
            else CadaCiertoTiempo(r, ::cambiar)
        }
        Repeticion.TRAS_OTRO -> {
            val opciones = estado.puedenIrAntesDe(r.id)
            if (opciones.isEmpty()) {
                Text("Primero crea y guarda el recordatorio que va antes. Luego vuelve aquí.", style = MaterialTheme.typography.bodyLarge)
            } else {
                var abierto by remember { mutableStateOf(false) }
                Box {
                    BotonDato("Después de", opciones.find { it.id == r.trasId }?.titulo ?: "Elegir") { abierto = true }
                    DropdownMenu(abierto, { abierto = false }) {
                        opciones.forEach { o ->
                            DropdownMenuItem({ Text(o.titulo) }, { abierto = false; cambiar(r.copy(trasId = o.id)) })
                        }
                    }
                }
                Text("Cuando toques «Ya lo hice» en ese, espero:", style = MaterialTheme.typography.bodyLarge)
                CampoTiempo(r.espera) { cambiar(r.copy(espera = it)) }
            }
        }
        Repeticion.MENSUAL -> {
            var abierto by remember { mutableStateOf(false) }
            Box {
                BotonDato("Día del mes", "${r.diaDelMes}") { abierto = true }
                DropdownMenu(abierto, { abierto = false }) {
                    (1..31).forEach { d ->
                        DropdownMenuItem({ Text("$d") }, { abierto = false; cambiar(r.copy(diaDelMes = d, fecha = null)) })
                    }
                }
            }
            if (r.diaDelMes > 28) Text(
                "En los meses más cortos te aviso el último día.", color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            BotonHora("Hora", r.hora) { cambiar(r.copy(hora = it, fecha = null)) }
        }
    }

    ElegirColor(r.color) { cambiar(r.copy(color = it)) }

    fun guardar(desdeAhora: Boolean) {
        val conFecha = r.repeticion == Repeticion.UNA_VEZ || r.repeticion == Repeticion.DESDE_LA_ULTIMA
        val mismaHora = original != null && original.repeticion == r.repeticion &&
            original.fecha == r.fecha && original.hora == r.hora
        error = when {
            r.titulo.isBlank() -> "Escribe qué te recuerdo."
            r.repeticion == Repeticion.TRAS_OTRO && estado.puedenIrAntesDe(r.id).none { it.id == r.trasId } ->
                "Elige después de cuál."
            r.porEspera && r.espera !in ESPERA_VALIDA -> "Escribe cuánto espero: de 1 minuto a 99 horas."
            r.repeticion == Repeticion.DIAS && r.dias.isEmpty() -> "Elige al menos un día."
            r.repeticion == Repeticion.CADA_RATO && r.horas.isEmpty() && r.cadaMinutos !in INTERVALO_VALIDO ->
                "Escribe cada cuánto: de 5 minutos a 23 horas."
            r.repeticion == Repeticion.CADA_RATO && r.horas.isEmpty() && r.horaFin <= r.hora -> "«Hasta» debe ser más tarde que la primera vez."
            !desdeAhora && conFecha && !mismaHora &&
                motor.instante(r.fecha ?: hoy, r.hora) <= ahora -> "Esa hora ya pasó. Elige otra."
            else -> null
        }
        if (error == null) alGuardar(
            r.copy(titulo = r.titulo.trim(), cadaMinutos = r.cadaMinutos.takeIf { it in INTERVALO_VALIDO } ?: 120, espera = r.espera.takeIf { it in ESPERA_VALIDA } ?: 15),
            desdeAhora,
        )
    }

    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge) }
    Button(
        { guardar(desdeAhora = false) },
        Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 60.dp), shape = RoundedCornerShape(16.dp),
    ) { Text("Guardar", style = MaterialTheme.typography.titleMedium) }
    if (r.puedeEmpezarAhora) OutlinedButton(
        { guardar(desdeAhora = true) }, Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = RoundedCornerShape(16.dp),
    ) { Text("Guardar y empezar desde ahora") }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ElegirColor(elegido: ColorRecordatorio?, alElegir: (ColorRecordatorio?) -> Unit) {
    Seccion("Color")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        (listOf(null) + ColorRecordatorio.entries).forEach { c ->
            val puesto = c == elegido
            Box(
                Modifier.size(48.dp).clip(CircleShape)
                    .background(c?.fuerte ?: MaterialTheme.colorScheme.surfaceContainerLow)
                    .border(
                        if (puesto) 3.dp else 1.dp,
                        if (puesto) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant, CircleShape,
                    )
                    .selectable(puesto, role = Role.RadioButton) { alElegir(c) }
                    .semantics { contentDescription = c?.nombre ?: "Sin color" },
                Alignment.Center,
            ) {
                if (puesto) Icon(
                    painterResource(R.drawable.ic_hecho), null,
                    tint = if (c == null) MaterialTheme.colorScheme.onSurface else TEXTO_SOBRE_COLOR,
                )
            }
        }
    }
}

@Composable
private fun HorasExactas(horas: List<Int>, alCambiar: (List<Int>) -> Unit) {
    val contexto = LocalContext.current
    horas.forEachIndexed { i, h ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                BotonHora("${i + 1}.ª vez", h) { nueva -> alCambiar((horas - h + nueva).distinct().sorted()) }
            }
            if (horas.size > 1) IconButton({ alCambiar(horas - h) }) {
                Icon(painterResource(R.drawable.ic_cerrar), "Quitar ${contexto.hora(h)}")
            }
        }
    }
    OutlinedButton(
        { contexto.elegirHora(minOf(horas.last() + 60, 23 * 60)) { alCambiar((horas + it).distinct().sorted()) } },
        Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(16.dp),
    ) { Text("Agregar otra hora") }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CadaCiertoTiempo(r: Recordatorio, cambiar: (Recordatorio) -> Unit) {
    val contexto = LocalContext.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(15, 30, 60, 120).forEach { m ->
            Opcion("Cada ${cadaCuanto(m)}", r.cadaMinutos == m) {
                cambiar(r.copy(cadaMinutos = m))
            }
        }
    }
    Text("O escribe el tuyo:", style = MaterialTheme.typography.bodyLarge)
    CampoTiempo(r.cadaMinutos) { cambiar(r.copy(cadaMinutos = it)) }
    BotonHora("Primera vez", r.hora) { cambiar(r.copy(hora = it)) }
    BotonHora("Hasta", r.horaFin) { cambiar(r.copy(horaFin = it)) }
    if (r.horaFin > r.hora && r.cadaMinutos in INTERVALO_VALIDO) Text(
        "Sonará a las " + r.horasDelDia.let { veces ->
            if (veces.size <= 8) veces.joinToString { contexto.hora(it) }
            else veces.take(3).joinToString { contexto.hora(it) } + "… (${veces.size} veces al día)"
        },
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Un espacio para las horas y otro para los minutos. Vacío cuenta como cero; el límite se revisa al guardar. */
@Composable
private fun CampoTiempo(minutos: Int, alCambiar: (Int) -> Unit) {
    fun leer(h: String, m: String) = (h.toIntOrNull() ?: 0) * 60 + (m.toIntOrNull() ?: 0)
    var h by remember { mutableStateOf("${minutos / 60}") }
    var m by remember { mutableStateOf("${minutos % 60}") }
    // El valor cambió desde fuera (un botón rápido): se reescriben los dos espacios.
    if (leer(h, m) != minutos) {
        h = "${minutos / 60}"
        m = "${minutos % 60}"
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CampoNumero("Horas", h, Modifier.weight(1f)) { h = it; alCambiar(leer(it, m)) }
        CampoNumero("Minutos", m, Modifier.weight(1f)) { m = it; alCambiar(leer(h, it)) }
    }
}

@Composable
private fun CampoNumero(etiqueta: String, valor: String, modifier: Modifier, alEscribir: (String) -> Unit) = OutlinedTextField(
    valor, { alEscribir(it.filter(Char::isDigit).take(2)) }, modifier,
    label = { Text(etiqueta) }, singleLine = true, shape = RoundedCornerShape(16.dp),
    textStyle = MaterialTheme.typography.titleLarge,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
)

@Composable
fun Opcion(texto: String, elegida: Boolean, alTocar: () -> Unit) = FilterChip(
    elegida, alTocar, { Text(texto, style = MaterialTheme.typography.labelLarge) },
    Modifier.heightIn(min = 48.dp), shape = RoundedCornerShape(14.dp),
    colors = FilterChipDefaults.filterChipColors(
        selectedContainerColor = MaterialTheme.colorScheme.primary, selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
    ),
)

@Composable
fun BotonDato(etiqueta: String, valor: String, alTocar: () -> Unit) = Surface(
    onClick = alTocar, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
) {
    Row(Modifier.heightIn(min = 60.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(etiqueta, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(valor, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
fun BotonHora(etiqueta: String, minuto: Int, alElegir: (Int) -> Unit) {
    val contexto = LocalContext.current
    BotonDato(etiqueta, contexto.hora(minuto)) { contexto.elegirHora(minuto, alElegir) }
}

private fun Context.elegirHora(minuto: Int, alElegir: (Int) -> Unit) = TimePickerDialog(
    this, { _, h, m -> alElegir(h * 60 + m) }, minuto / 60, minuto % 60, DateFormat.is24HourFormat(this),
).show()

private fun Context.elegirDia(dia: LocalDate, hoy: LocalDate, alElegir: (LocalDate) -> Unit) = DatePickerDialog(
    this, { _, a, m, d -> alElegir(LocalDate.of(a, m + 1, d)) }, dia.year, dia.monthValue - 1, dia.dayOfMonth,
).apply {
    datePicker.minDate = hoy.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
}.show()
