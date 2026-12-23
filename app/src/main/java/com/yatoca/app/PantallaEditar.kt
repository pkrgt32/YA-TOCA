package com.yatoca.app

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.text.format.DateFormat
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.LocalDate

private const val MAX_TITULO = 80
private val INTERVALO_VALIDO = 5..23 * 60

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
    original: Recordatorio?, ahora: Long, motor: Motor,
    alGuardar: (Recordatorio) -> Unit, alBorrar: () -> Unit, alCerrar: () -> Unit,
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
                Formulario(actual, original, ahora, motor, { r = it }, alGuardar)
                if (original != null) TextButton({ confirmarBorrar = true }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text("Borrar recordatorio", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
    if (confirmarBorrar) AlertDialog(
        onDismissRequest = { confirmarBorrar = false },
        title = { Text("¿Borrar «${original?.titulo}»?") },
        text = { Text("Ya no te avisará. Esto no se puede deshacer.") },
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
    r: Recordatorio, original: Recordatorio?, ahora: Long, motor: Motor,
    alCambiar: (Recordatorio) -> Unit, alGuardar: (Recordatorio) -> Unit,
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
        Repeticion.entries.forEach { op ->
            Opcion(op.nombre, r.repeticion == op) {
                val fecha = if (op == Repeticion.UNA_VEZ) r.fecha?.takeIf { it >= hoy } ?: hoy else null
                if (op != r.repeticion) cambiar(r.copy(repeticion = op, fecha = fecha))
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
        Repeticion.CADA_RATO -> {
            val exactas = r.horas.isNotEmpty()
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Opcion("Cada cierto tiempo", !exactas) { cambiar(r.copy(horas = emptyList())) }
                Opcion("A horas exactas", exactas) { if (!exactas) cambiar(r.copy(horas = listOf(8 * 60, 14 * 60, 20 * 60))) }
            }
            if (exactas) HorasExactas(r.horas) { cambiar(r.copy(horas = it)) }
            else CadaCiertoTiempo(r, ::cambiar)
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

    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge) }
    Button(
        {
            val sinCambioDeHora = original != null && original.mismoHorario(r)
            error = when {
                r.titulo.isBlank() -> "Escribe qué te recuerdo."
                r.repeticion == Repeticion.DIAS && r.dias.isEmpty() -> "Elige al menos un día."
                r.repeticion == Repeticion.CADA_RATO && r.horas.isEmpty() && r.cadaMinutos !in INTERVALO_VALIDO ->
                    "Escribe cada cuánto: de 5 minutos a 23 horas."
                r.repeticion == Repeticion.CADA_RATO && r.horas.isEmpty() && r.horaFin <= r.hora -> "«Hasta» debe ser más tarde que la primera vez."
                r.repeticion == Repeticion.UNA_VEZ && !sinCambioDeHora &&
                    motor.instante(r.fecha ?: hoy, r.hora) <= ahora -> "Esa hora ya pasó. Elige otra."
                else -> null
            }
            if (error == null) alGuardar(
                r.copy(titulo = r.titulo.trim(), cadaMinutos = r.cadaMinutos.takeIf { it in INTERVALO_VALIDO } ?: 120),
            )
        },
        Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 60.dp), shape = RoundedCornerShape(16.dp),
    ) { Text("Guardar", style = MaterialTheme.typography.titleMedium) }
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
    val enHoras = r.cadaMinutos % 60 == 0
    var unidad by remember { mutableIntStateOf(if (enHoras) 60 else 1) }
    var numero by remember { mutableStateOf("${if (enHoras) r.cadaMinutos / 60 else r.cadaMinutos}") }
    // Vacío o fuera de rango se acepta mientras se escribe; se revisa al guardar.
    fun poner(n: String, u: Int) {
        numero = n
        unidad = u
        cambiar(r.copy(cadaMinutos = (n.toIntOrNull() ?: 0) * u))
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(15, 30, 60, 120).forEach { m ->
            Opcion("Cada ${cadaCuanto(m)}", r.cadaMinutos == m) {
                if (m % 60 == 0) poner("${m / 60}", 60) else poner("$m", 1)
            }
        }
    }
    Text("O escribe el tuyo:", style = MaterialTheme.typography.bodyLarge)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            numero, { poner(it.filter(Char::isDigit).take(3), unidad) }, Modifier.weight(1f),
            label = { Text("Cada") }, singleLine = true, shape = RoundedCornerShape(16.dp),
            textStyle = MaterialTheme.typography.titleLarge,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        Opcion("minutos", unidad == 1) { poner(numero, 1) }
        Opcion("horas", unidad == 60) { poner(numero, 60) }
    }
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
