package com.yatoca.app

import android.content.Context
import android.text.format.DateFormat
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val espanol: Locale = Locale.forLanguageTag("es-MX")
val INICIALES = listOf("L", "M", "M", "J", "V", "S", "D")
val NOMBRES_DIAS = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")

/** Respeta si el teléfono usa 12 o 24 horas. */
fun Context.hora(minuto: Int): String {
    val t = LocalTime.of(minuto / 60, minuto % 60)
    if (DateFormat.is24HourFormat(this)) return t.format(DateTimeFormatter.ofPattern("H:mm"))
    return t.format(DateTimeFormatter.ofPattern("h:mm", Locale.US)) + if (t.hour < 12) " a. m." else " p. m."
}

fun nombreDia(dia: LocalDate, hoy: LocalDate): String = when (dia) {
    hoy -> "Hoy"
    hoy.plusDays(1) -> "Mañana"
    hoy.minusDays(1) -> "Ayer"
    else -> dia.format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", espanol)).replaceFirstChar { it.uppercase() }
}

fun cadaCuanto(minutos: Int) = when {
    minutos < 60 -> "$minutos min"
    minutos == 60 -> "hora"
    minutos % 60 == 0 -> "${minutos / 60} horas"
    else -> "${minutos / 60} h ${minutos % 60} min"
}

fun Context.cuando(instante: Long, ahora: Long, motor: Motor) =
    "${nombreDia(motor.dia(instante), motor.dia(ahora))}, ${hora(motor.minutoDelDia(instante))}"

/** "15 min", "8 h", "1 h 30 min" */
fun duracion(minutos: Int) =
    listOfNotNull("${minutos / 60} h".takeIf { minutos >= 60 }, "${minutos % 60} min".takeIf { minutos % 60 != 0 }).joinToString(" ")

fun Context.describir(r: Recordatorio, hoy: LocalDate, todos: List<Recordatorio>): String = when (r.repeticion) {
    Repeticion.DESDE_LA_ULTIMA -> "${duracion(r.espera)} después de la última vez"
    Repeticion.TRAS_OTRO -> todos.find { it.id == r.trasId }?.let { "${duracion(r.espera)} después de «${it.titulo}»" }
        ?: "No sonará: falta elegir después de cuál"
    Repeticion.UNA_VEZ -> "${nombreDia(r.fecha ?: hoy, hoy)}, ${hora(r.hora)}"
    Repeticion.DIAS -> (if (r.dias.size == 7) "Todos los días" else r.dias.sorted().joinToString { NOMBRES_DIAS[it - 1] }
        .replaceFirstChar { it.uppercase() }) + ", ${hora(r.hora)}"
    Repeticion.CADA_RATO -> if (r.horas.isNotEmpty()) "Todos los días, " + r.horas.joinToString { hora(it) } else "Cada ${cadaCuanto(r.cadaMinutos)}, de ${hora(r.hora)} a ${hora(r.horaFin)}"
    Repeticion.MENSUAL -> "El día ${r.diaDelMes} de cada mes, ${hora(r.hora)}"
}

/** "hace 25 min": con TDAH el tiempo transcurrido dice más que la hora. */
fun haceCuanto(desde: Long, ahora: Long): String {
    val min = ((ahora - desde) / Motor.MINUTO).coerceAtLeast(0)
    return when {
        min < 1 -> "ahora mismo"
        min < 60 -> "hace $min min"
        min < 24 * 60 -> "hace ${min / 60} h"
        min < 48 * 60 -> "hace 1 día"
        else -> "hace ${min / (24 * 60)} días"
    }
}
