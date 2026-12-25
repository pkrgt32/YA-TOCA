package com.yatoca.app

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

enum class Categoria(val nombre: String, val pregunta: String, val ejemplo: String, val icono: Int) {
    MEDICAMENTO("Medicamento", "¿Ya lo tomaste?", "Pastilla de la presión", R.drawable.ic_medicamento),
    PAGO("Pago", "¿Ya lo pagaste?", "Pagar la luz", R.drawable.ic_pago),
    AGUA("Tomar agua", "¿Ya tomaste agua?", "Tomar agua", R.drawable.ic_agua),
    COMPRA("Compra", "¿Ya lo compraste?", "Comprar leche", R.drawable.ic_compra),
    TAREA("Algo que hacer", "¿Ya lo hiciste?", "Llamar al doctor", R.drawable.ic_tarea),
}

/** Colores que puede elegir la persona. Todos se leen bien con texto oscuro encima. */
enum class ColorRecordatorio(val nombre: String, val argb: Long) {
    ROJO("Rojo", 0xFFF59A93),
    NARANJA("Naranja", 0xFFFFB26B),
    AMARILLO("Amarillo", 0xFFFFD666),
    VERDE("Verde", 0xFF8FD694),
    TURQUESA("Turquesa", 0xFF6FD3CF),
    AZUL("Azul", 0xFF8DBDF5),
    MORADO("Morado", 0xFFC3A6F2),
    ROSA("Rosa", 0xFFF5A3CF),
}

enum class Repeticion(val nombre: String) {
    UNA_VEZ("Una sola vez"),
    CADA_RATO("Varias veces al día"),
    DIAS("Una vez al día"),
    MENSUAL("Cada mes"),
    /** El mismo, contando [Recordatorio.espera] desde que se contestó. [Recordatorio.fecha] y hora son la próxima vez. */
    DESDE_LA_ULTIMA("Desde la última vez"),
    /** Suena [Recordatorio.espera] después de marcar como hecho otro recordatorio. */
    TRAS_OTRO("Después de otro"),
}

enum class Respuesta { HECHO, HOY_NO, SIN_RESPUESTA }

/** Las horas se guardan como minutos desde la medianoche; los instantes, en milisegundos. */
data class Recordatorio(
    val id: Int,
    val titulo: String,
    val categoria: Categoria,
    val repeticion: Repeticion,
    val hora: Int,
    /** UNA_VEZ: el día. MENSUAL: un día extra, cuando se contestó "Hoy no". */
    val fecha: LocalDate? = null,
    /** 1 = lunes … 7 = domingo. */
    val dias: Set<Int> = (1..7).toSet(),
    val diaDelMes: Int = 1,
    /** CADA_RATO: desde [hora] hasta [horaFin], cada [cadaMinutos]. */
    val horaFin: Int = 21 * 60,
    val cadaMinutos: Int = 120,
    /** CADA_RATO: si no está vacía, toca justo a estas horas y se ignora el intervalo. */
    val horas: List<Int> = emptyList(),
    /** DESDE_LA_ULTIMA y TRAS_OTRO: minutos de espera. */
    val espera: Int = 15,
    /** TRAS_OTRO: id del recordatorio que va antes. */
    val trasId: Int = 0,
    /** null = el color normal de la app. */
    val color: ColorRecordatorio? = null,

    val activo: Boolean = true,
    /** Próxima vez que toca. */
    val proxima: Long? = null,
    /** Vez que ya sonó y sigue sin respuesta. */
    val pendienteDesde: Long? = null,
    /** Cuándo se vuelve a preguntar por la vez pendiente. */
    val insistirEn: Long? = null,
    /** CADA_RATO: ese día se cuenta desde este momento ("Empezar desde ahora"), no desde [hora]. */
    val desdeEsteMomento: Long? = null,
    /** Se contestó "En 10 min": sigue pendiente, pero no debe reaparecer hasta entonces. */
    val pospuesto: Boolean = false,
    /** No volver a tocar antes de este momento (se contestó por adelantado o "Hoy no"). */
    val saltarHasta: Long = 0,
) {
    val siguienteAviso: Long? get() = if (!activo) null else listOfNotNull(proxima, insistirEn).minOrNull()

    /** CADA_RATO: todas las horas del día en que toca, en orden. */
    val horasDelDia: List<Int> get() = horas.ifEmpty { (hora..horaFin step cadaMinutos).toList() }

    /** La hora sale de cuándo se contestó, no de un horario fijo. */
    val porEspera get() = repeticion == Repeticion.DESDE_LA_ULTIMA || repeticion == Repeticion.TRAS_OTRO

    /** Los que cuentan tiempo; los de hora fija no pueden "empezar desde ahora". */
    val puedeEmpezarAhora get() = porEspera || (repeticion == Repeticion.CADA_RATO && horas.isEmpty())

    /** Saltar el agua es por hoy; saltar una toma de medicamento no debe cancelar las siguientes. */
    val saltaSoloEstaVez get() = porEspera || (repeticion == Repeticion.CADA_RATO && categoria != Categoria.AGUA)
    val textoNo get() = if (saltaSoloEstaVez) "Esta vez no" else "Hoy no"

    fun mismoHorario(o: Recordatorio) = repeticion == o.repeticion && hora == o.hora && fecha == o.fecha &&
        dias == o.dias && diaDelMes == o.diaDelMes && horaFin == o.horaFin &&
        cadaMinutos == o.cadaMinutos && horas == o.horas &&
        espera == o.espera && trasId == o.trasId
}

data class Registro(
    val recordatorioId: Int,
    val titulo: String,
    val categoria: Categoria,
    val tocaba: Long,
    val respuesta: Respuesta,
    val cuando: Long,
)

enum class Tono(val nombre: String, val recurso: Int) {
    MARIMBA("Marimba", R.raw.tono_marimba),
    CAMPANA("Campana", R.raw.tono_campana),
    CAJA_MUSICAL("Caja musical", R.raw.tono_caja_musical),
    GOTAS("Gotas", R.raw.tono_gotas),
    SUAVE("Suave", R.raw.tono_suave),
    DESPERTADOR("Despertador", R.raw.tono_despertador),
}

data class Ajustes(
    val insistirCada: Int = 5,
    val pausaNoche: Boolean = true,
    val duermeDe: Int = 23 * 60,
    val duermeA: Int = 7 * 60,
    val pantallaCompleta: Boolean = true,
    val tono: Tono = Tono.MARIMBA,
    /** Nombre del sonido que puso la persona; si no es null, se usa en lugar de [tono]. */
    val sonidoPropio: String? = null,
)

data class Estado(
    val recordatorios: List<Recordatorio> = emptyList(),
    val historial: List<Registro> = emptyList(),
    val ajustes: Ajustes = Ajustes(),
    val ultimoId: Int = 0,
) {
    /** Los que suenan después de hacer [id]. */
    fun seguidores(id: Int) = recordatorios.filter { it.activo && it.repeticion == Repeticion.TRAS_OTRO && it.trasId == id }

    /** Los que pueden ir antes de [id]: se repiten y no forman un círculo que nunca empezaría. */
    fun puedenIrAntesDe(id: Int) = recordatorios.filter { r ->
        val cadena = generateSequence(r) { x ->
            if (x.repeticion == Repeticion.TRAS_OTRO) recordatorios.find { it.id == x.trasId } else null
        }.take(recordatorios.size + 1)
        r.repeticion != Repeticion.UNA_VEZ && (id == 0 || cadena.none { it.id == id })
    }

    fun aJson(): String = JSONObject().apply {
        put("version", 1)
        put("ultimoId", ultimoId)
        put("ajustes", JSONObject().apply {
            put("insistirCada", ajustes.insistirCada)
            put("pausaNoche", ajustes.pausaNoche)
            put("duermeDe", ajustes.duermeDe)
            put("duermeA", ajustes.duermeA)
            put("pantallaCompleta", ajustes.pantallaCompleta)
            put("tono", ajustes.tono.name)
            putOpt("sonidoPropio", ajustes.sonidoPropio)
        })
        put("recordatorios", JSONArray(recordatorios.map { r ->
            JSONObject().apply {
                put("id", r.id)
                put("titulo", r.titulo)
                put("categoria", r.categoria.name)
                put("repeticion", r.repeticion.name)
                put("hora", r.hora)
                putOpt("fecha", r.fecha?.toString())
                put("dias", JSONArray(r.dias.sorted()))
                put("diaDelMes", r.diaDelMes)
                put("horaFin", r.horaFin)
                put("cadaMinutos", r.cadaMinutos)
                put("horas", JSONArray(r.horas))
                put("espera", r.espera)
                put("trasId", r.trasId)
                putOpt("color", r.color?.name)
                put("activo", r.activo)
                putOpt("proxima", r.proxima)
                putOpt("pendienteDesde", r.pendienteDesde)
                putOpt("insistirEn", r.insistirEn)
                putOpt("desdeEsteMomento", r.desdeEsteMomento)
                put("pospuesto", r.pospuesto)
                put("saltarHasta", r.saltarHasta)
            }
        }))
        put("historial", JSONArray(historial.map { h ->
            JSONObject().apply {
                put("id", h.recordatorioId)
                put("titulo", h.titulo)
                put("categoria", h.categoria.name)
                put("tocaba", h.tocaba)
                put("respuesta", h.respuesta.name)
                put("cuando", h.cuando)
            }
        }))
    }.toString()

    companion object {
        fun deJson(texto: String): Estado {
            val j = JSONObject(texto)
            val a = j.getJSONObject("ajustes")
            return Estado(
                ultimoId = j.getInt("ultimoId"),
                ajustes = Ajustes(
                    a.getInt("insistirCada"), a.getBoolean("pausaNoche"), a.getInt("duermeDe"), a.getInt("duermeA"),
                    // Los datos de versiones anteriores no traen todos los campos.
                    a.optBoolean("pantallaCompleta", true),
                    Tono.entries.find { it.name == a.optString("tono") } ?: Tono.MARIMBA,
                    if (a.has("sonidoPropio")) a.getString("sonidoPropio") else null,
                ),
                recordatorios = j.getJSONArray("recordatorios").objetos().map { r ->
                    val dias = r.getJSONArray("dias")
                    val horas = r.optJSONArray("horas") ?: JSONArray()
                    Recordatorio(
                        id = r.getInt("id"),
                        titulo = r.getString("titulo"),
                        categoria = Categoria.valueOf(r.getString("categoria")),
                        repeticion = Repeticion.valueOf(r.getString("repeticion")),
                        hora = r.getInt("hora"),
                        fecha = if (r.has("fecha")) LocalDate.parse(r.getString("fecha")) else null,
                        dias = (0 until dias.length()).map(dias::getInt).toSet(),
                        diaDelMes = r.getInt("diaDelMes"),
                        horaFin = r.getInt("horaFin"),
                        cadaMinutos = r.getInt("cadaMinutos"),
                        horas = (0 until horas.length()).map(horas::getInt),
                        espera = r.optInt("espera", 15),
                        trasId = r.optInt("trasId"),
                        color = ColorRecordatorio.entries.find { it.name == r.optString("color") },
                        activo = r.getBoolean("activo"),
                        proxima = r.largo("proxima"),
                        pendienteDesde = r.largo("pendienteDesde"),
                        insistirEn = r.largo("insistirEn"),
                        desdeEsteMomento = r.largo("desdeEsteMomento"),
                        pospuesto = r.optBoolean("pospuesto"),
                        saltarHasta = r.getLong("saltarHasta"),
                    )
                },
                historial = j.getJSONArray("historial").objetos().map { h ->
                    Registro(
                        h.getInt("id"), h.getString("titulo"), Categoria.valueOf(h.getString("categoria")),
                        h.getLong("tocaba"), Respuesta.valueOf(h.getString("respuesta")), h.getLong("cuando"),
                    )
                },
            )
        }

        private fun JSONArray.objetos() = (0 until length()).map(::getJSONObject)
        private fun JSONObject.largo(clave: String) = if (has(clave)) getLong(clave) else null
    }
}
