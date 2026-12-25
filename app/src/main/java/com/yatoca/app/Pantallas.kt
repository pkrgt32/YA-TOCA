package com.yatoca.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class Pestana(val nombre: String, val icono: Int) {
    HOY("Hoy", R.drawable.ic_hecho), TODOS("Todos", R.drawable.ic_lista), AJUSTES("Ajustes", R.drawable.ic_ajustes)
}

private const val CERRADO = -1
private const val NUEVO = 0

@Composable
fun AppYaToca(centro: Centro) {
    val contexto = LocalContext.current
    val estado by centro.estado.collectAsStateWithLifecycle()
    var pestana by rememberSaveable { mutableStateOf(Pestana.HOY) }
    var editando by rememberSaveable { mutableIntStateOf(CERRADO) }
    var ahora by remember { mutableLongStateOf(centro.reloj()) }
    var problemas by remember { mutableStateOf(emptyList<Avisos.Problema>()) }
    val mensajes = remember { SnackbarHostState() }
    val alcance = rememberCoroutineScope()

    fun actualizar() {
        ahora = centro.reloj()
        problemas = Avisos.problemas(contexto, centro.estado.value.ajustes)
    }
    LifecycleResumeEffect(Unit) {
        Avisos.crearCanal(contexto)
        centro.revisar()
        actualizar()
        val reloj = alcance.launch { while (true) { delay(15_000); actualizar() } }
        onPauseOrDispose { reloj.cancel() }
    }

    fun responder(mensaje: String, accion: () -> (() -> Unit)?) {
        val deshacer = accion()
        actualizar()
        if (deshacer == null) return
        alcance.launch {
            mensajes.currentSnackbarData?.dismiss()
            if (mensajes.showSnackbar(mensaje, "Deshacer", duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) {
                deshacer()
            }
        }
    }

    if (editando != CERRADO) {
        val original = estado.recordatorios.find { it.id == editando }
        BackHandler { editando = CERRADO }
        PantallaEditar(
            original, estado, ahora, centro.motor,
            alGuardar = { r, desdeAhora ->
                centro.guardarRecordatorio(r, desdeAhora)
                actualizar()
                editando = CERRADO
            },
            alBorrar = { centro.borrar(editando); editando = CERRADO },
            alCerrar = { editando = CERRADO },
        )
        return
    }

    BackHandler(pestana != Pestana.HOY) { pestana = Pestana.HOY }
    Scaffold(
        snackbarHost = { SnackbarHost(mensajes) },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                Pestana.entries.forEach { p ->
                    NavigationBarItem(
                        selected = pestana == p, onClick = { pestana = p },
                        icon = { Icon(painterResource(p.icono), null) }, label = { Text(p.nombre) },
                    )
                }
            }
        },
        floatingActionButton = {
            if (pestana != Pestana.AJUSTES) ExtendedFloatingActionButton(
                onClick = { editando = NUEVO },
                containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary,
                // El texto del botón no lo leen los lectores de pantalla; el del ícono sí.
                icon = { Icon(painterResource(R.drawable.ic_mas), "Agregar") }, text = { Text("Agregar") },
            )
        },
    ) { margen ->
        Box(Modifier.padding(margen).fillMaxSize()) {
            when (pestana) {
                Pestana.HOY -> PantallaHoy(
                    estado, ahora, centro.motor, problemas,
                    alHecho = { r -> 
                        val luego = estado.seguidores(r.id)
                            .joinToString("") { ". En ${duracion(it.espera)}: ${it.titulo}" }
                        responder("Listo: ${r.titulo}$luego") { centro.hecho(r.id) } },
                    alPosponer = { r -> responder("Te pregunto en 10 minutos") { centro.posponer(r.id) } },
                    alHoyNo = { r ->
                        val manana = r.repeticion == Repeticion.UNA_VEZ || r.repeticion == Repeticion.MENSUAL
                        val mensaje = when {
                            manana -> "Te pregunto mañana"
                            r.saltaSoloEstaVez -> "Te pregunto la próxima vez"
                            else -> "Hoy ya no te pregunto"
                        }
                        responder(mensaje) { centro.hoyNo(r.id) }
                    },
                    alArreglado = ::actualizar,
                )
                Pestana.TODOS -> PantallaTodos(
                    estado, ahora, centro.motor, { editando = it.id }, centro::activar,
                    alEmpezar = { r ->
                        val deshacer = centro.desdeAhora(r.id)
                        val proxima = centro.estado.value.recordatorios.find { it.id == r.id }?.proxima
                        val cuando = proxima?.let { contexto.cuando(it, centro.reloj(), centro.motor) }
                        responder("Próximo aviso: $cuando") { deshacer }
                    },
                )
                Pestana.AJUSTES -> PantallaAjustes(estado.ajustes, problemas, { centro.cambiarAjustes(it); actualizar() }, ::actualizar)
            }
        }
    }
}

@Composable
private fun PantallaHoy(
    estado: Estado, ahora: Long, motor: Motor, problemas: List<Avisos.Problema>,
    alHecho: (Recordatorio) -> Unit, alPosponer: (Recordatorio) -> Unit, alHoyNo: (Recordatorio) -> Unit,
    alArreglado: () -> Unit,
) {
    val contexto = LocalContext.current
    val hoy = motor.dia(ahora)
    val pendientes = estado.recordatorios.filter { it.pendienteDesde != null }.sortedBy { it.pendienteDesde }
    val luego = estado.recordatorios
        .filter { it.pendienteDesde == null && it.proxima != null && motor.dia(it.proxima) == hoy }.sortedBy { it.proxima }
    val hechos = estado.historial.filter { it.respuesta == Respuesta.HECHO && motor.dia(it.cuando) == hoy }
        .groupBy { it.recordatorioId }.values.sortedByDescending { it.last().cuando }

    LazyColumn(contentPadding = MARGEN_LISTA, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Titulo(nombreDiaLargo(hoy)) }
        items(pendientes, key = { "r${it.id}" }) { r ->
            TarjetaPendiente(r, ahora, { alHecho(r) }, { alPosponer(r) }, { alHoyNo(r) })
        }
        // Uno a la vez, el más grave, para no abrumar. En Ajustes se ven todos.
        items(problemas.take(1), key = { "p$it" }) { TarjetaProblema(it, alArreglado) }
        if (pendientes.isEmpty()) item {
            Tarjeta {
                Column(Modifier.padding(20.dp)) {
                    if (estado.recordatorios.isEmpty() && hechos.isEmpty()) {
                        Text("Aún no hay recordatorios", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Toca «Agregar» y elige qué no quieres olvidar.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text("Nada pendiente ahora", style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (luego.isEmpty()) "Por hoy no toca nada más." else "Te aviso cuando toque lo siguiente.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        if (luego.isNotEmpty()) {
            item { Seccion("Más tarde") }
            items(luego, key = { "r${it.id}" }) { r ->
                Fila(r.categoria, r.color, r.titulo, contexto.hora(motor.minutoDelDia(r.proxima!!))) {
                    TextButton(onClick = { alHecho(r) }) { Text("Ya lo hice") }
                }
            }
        }
        if (hechos.isNotEmpty()) {
            item { Seccion("Ya hiciste hoy") }
            items(hechos, key = { "h${it.last().recordatorioId}" }) { veces ->
                val ultima = veces.last()
                val hora = contexto.hora(motor.minutoDelDia(ultima.cuando))
                val color = estado.recordatorios.find { it.id == ultima.recordatorioId }?.color
                Fila(ultima.categoria, color, ultima.titulo, if (veces.size == 1) "Hecho, $hora" else "${veces.size} veces, la última $hora") {
                    Icon(
                        painterResource(R.drawable.ic_hecho), null,
                        Modifier.padding(end = 12.dp), tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

private fun nombreDiaLargo(hoy: java.time.LocalDate) = nombreDia(hoy, hoy.minusDays(10))

@Composable
fun TarjetaPendiente(
    r: Recordatorio, ahora: Long, alHecho: () -> Unit, alPosponer: () -> Unit, alHoyNo: () -> Unit,
    activa: Boolean = true,
) {
    val fondo = r.color?.fuerte ?: MaterialTheme.colorScheme.tertiaryContainer
    val texto = if (r.color == null) MaterialTheme.colorScheme.onTertiaryContainer else TEXTO_SOBRE_COLOR
    Surface(color = fondo, contentColor = texto, shape = RoundedCornerShape(24.dp)) {
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(r.categoria.icono), null, Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text("Tocaba ${haceCuanto(r.pendienteDesde ?: ahora, ahora)}")
            }
            Spacer(Modifier.height(8.dp))
            Text(r.titulo, style = MaterialTheme.typography.headlineMedium)
            Text(r.categoria.pregunta, style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(16.dp))
            Button(
                { if (activa) alHecho() }, Modifier.fillMaxWidth().heightIn(min = 60.dp), shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(texto, fondo),
            ) { Text("Ya lo hice", style = MaterialTheme.typography.titleMedium) }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val color = ButtonDefaults.outlinedButtonColors(contentColor = texto)
                val borde = androidx.compose.foundation.BorderStroke(1.dp, texto)
                val mod = Modifier.weight(1f).heightIn(min = 52.dp)
                OutlinedButton({ if (activa) alPosponer() }, mod, shape = RoundedCornerShape(16.dp), colors = color, border = borde) { Text("En 10 min") }
                OutlinedButton({ if (activa) alHoyNo() }, mod, shape = RoundedCornerShape(16.dp), colors = color, border = borde) { Text(r.textoNo) }
            }
        }
    }
}

@Composable
private fun PantallaTodos(
    estado: Estado, ahora: Long, motor: Motor, alAbrir: (Recordatorio) -> Unit, alActivar: (Int, Boolean) -> Unit,
    alEmpezar: (Recordatorio) -> Unit,
) {
    val contexto = LocalContext.current
    val hoy = motor.dia(ahora)
    LazyColumn(contentPadding = MARGEN_LISTA, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Titulo("Todos los recordatorios") }
        if (estado.recordatorios.isEmpty()) item { Text("Aquí aparecerán los que agregues.") }
        Categoria.entries.forEach { c ->
            val grupo = estado.recordatorios.filter { it.categoria == c }.sortedBy { it.titulo.lowercase() }
            items(grupo, key = { it.id }) { r ->
                val detalle = contexto.describir(r, hoy, estado.recordatorios)
                val proximo = if (r.puedeEmpezarAhora && r.proxima != null) "\nPróximo: ${contexto.cuando(r.proxima, ahora, motor)}" else ""
                Fila(
                    c, r.color, r.titulo, if (r.activo) detalle + proximo else "En pausa. $detalle", { alAbrir(r) },
                    abajo = if (!r.puedeEmpezarAhora) null else {
                        {
                            OutlinedButton(
                                { alEmpezar(r) }, Modifier.padding(top = 8.dp).heightIn(min = 48.dp), shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface),
                            ) { Text("Empezar desde ahora") }
                        }
                    },
                ) {
                    Switch(
                        r.activo, { alActivar(r.id, it) },
                        Modifier.padding(end = 12.dp).semantics { contentDescription = "Activar ${r.titulo}" },
                    )
                }
            }
        }
    }
}

// Piezas compartidas

val MARGEN_LISTA = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp)

@Composable
fun Titulo(texto: String) = Text(
    texto, Modifier.padding(vertical = 8.dp).semantics { heading() }, style = MaterialTheme.typography.headlineMedium,
)

@Composable
fun Seccion(texto: String) = Text(
    texto, Modifier.padding(top = 12.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium,
)

@Composable
fun Tarjeta(modifier: Modifier = Modifier, color: ColorRecordatorio? = null, contenido: @Composable () -> Unit) =
    Surface(modifier.fillMaxWidth(), RoundedCornerShape(20.dp), fondoTarjeta(color), MaterialTheme.colorScheme.onSurface, content = contenido)

@Composable
fun IconoCategoria(c: Categoria, color: ColorRecordatorio? = null) = Box(
    Modifier.size(44.dp).clip(CircleShape).background(color?.fuerte ?: MaterialTheme.colorScheme.primaryContainer), Alignment.Center,
) { Icon(painterResource(c.icono), null, tint = if (color == null) MaterialTheme.colorScheme.onPrimaryContainer else TEXTO_SOBRE_COLOR) }

@Composable
private fun Fila(
    c: Categoria, color: ColorRecordatorio?, titulo: String, detalle: String, alTocar: (() -> Unit)? = null,
    abajo: (@Composable () -> Unit)? = null, final: @Composable () -> Unit,
) = Tarjeta(color = color) {
    Row(
        (if (alTocar != null) Modifier.clickable(onClickLabel = "Editar", onClick = alTocar) else Modifier)
            .heightIn(min = 72.dp).padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconoCategoria(c, color)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(titulo, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(detalle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            abajo?.invoke()
        }
        final()
    }
}
