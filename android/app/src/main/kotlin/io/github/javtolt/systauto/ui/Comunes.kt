package io.github.javtolt.systauto.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import systauto.nucleo.EstadoAviso
import systauto.nucleo.TiposVehiculo
import systauto.nucleo.Vista
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val formatoFecha = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
fun textoFecha(f: LocalDate): String = f.format(formatoFecha)

fun nombreTipoRegistro(t: String) = when (t) {
    "repostaje" -> "Repostaje"
    "mantenimiento" -> "Mantenimiento"
    "reparacion" -> "Reparación"
    "gasto" -> "Gasto"
    "lectura" -> "Lectura de km"
    else -> t
}

fun nombreTipoAviso(t: String) = when (t) {
    "mantenimiento" -> "Mantenimiento"
    "itv" -> "ITV"
    "seguro" -> "Seguro"
    "impuesto" -> "Impuesto"
    else -> "Otro"
}

val combustibles = listOf(
    "gasolina" to "Gasolina",
    "diesel" to "Diésel",
    "hibrido" to "Híbrido",
    "hibrido_enchufable" to "Enchufable",
    "electrico" to "Eléctrico",
    "glp" to "GLP",
    "gnc" to "GNC",
    "otro" to "Otro",
)

/** Lo vencido, en rojo; lo que está cerca, en ámbar; el resto, en gris. */
@Composable
fun colorEstado(e: EstadoAviso): Color = when (e) {
    EstadoAviso.VENCIDO -> Systauto.estilo.vencido
    EstadoAviso.PRONTO -> Systauto.estilo.aviso
    EstadoAviso.AL_DIA -> MaterialTheme.colorScheme.onSurfaceVariant
}

val nombresTipoVehiculo = listOf(
    TiposVehiculo.COCHE to "Coche",
    TiposVehiculo.MOTO to "Moto",
    TiposVehiculo.FURGONETA to "Furgoneta",
    TiposVehiculo.CAMION to "Camión",
    TiposVehiculo.BICICLETA to "Bici",
    TiposVehiculo.PATINETE to "Patinete",
)

/** La matrícula en una placa pequeña con borde. */
@Composable
fun Placa(matricula: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurface) {
    Text(
        matricula.uppercase(),
        style = MaterialTheme.typography.labelMedium.cifra(),
        color = color,
        maxLines = 1,
        modifier = modifier
            .border(1.dp, color.copy(alpha = .6f), RoundedCornerShape(5.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/** Tarjeta blanca (gris oscuro de noche) sobre el fondo agrupado, sin sombra. */
@Composable
fun Tarjeta(
    modifier: Modifier = Modifier,
    margen: Dp = 16.dp,
    alPulsar: (() -> Unit)? = null,
    contenido: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = margen, vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface)
            .then(if (alPulsar != null) Modifier.clickable(onClick = alPulsar) else Modifier),
        content = contenido,
    )
}

/** Título de sección, en negrita y pegado a su contenido. */
@Composable
fun Seccion(titulo: String, modifier: Modifier = Modifier, accion: @Composable RowScope.() -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 20.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(titulo, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        accion()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Barra(titulo: String, atras: (() -> Unit)? = null, subtitulo: String? = null, acciones: @Composable RowScope.() -> Unit = {}) {
    TopAppBar(
        title = {
            Column {
                Text(titulo, maxLines = 1, style = MaterialTheme.typography.titleLarge)
                if (subtitulo != null) {
                    Text(
                        subtitulo,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
            scrolledContainerColor = MaterialTheme.colorScheme.background,
        ),
        navigationIcon = {
            if (atras != null) {
                IconButton(onClick = atras) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Atrás")
                }
            }
        },
        actions = acciones,
    )
}

@Composable
fun Campo(
    valor: String,
    alCambiar: (String) -> Unit,
    etiqueta: String,
    modifier: Modifier = Modifier,
    teclado: KeyboardType = KeyboardType.Text,
    sufijo: String? = null,
    error: String? = null,
    unaLinea: Boolean = true,
    activo: Boolean = true,
) {
    OutlinedTextField(
        value = valor,
        onValueChange = alCambiar,
        label = { Text(etiqueta) },
        modifier = modifier.fillMaxWidth(),
        singleLine = unaLinea,
        minLines = if (unaLinea) 1 else 3,
        enabled = activo,
        keyboardOptions = KeyboardOptions(keyboardType = teclado),
        suffix = if (sufijo != null) { { Text(sufijo) } } else null,
        isError = error != null,
        supportingText = if (error != null) { { Text(error) } } else null,
    )
}

/** Fecha con el calendario del sistema. Con `opcional`, se puede dejar sin fecha. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CampoFecha(
    fecha: LocalDate?,
    alCambiar: (LocalDate?) -> Unit,
    etiqueta: String,
    modifier: Modifier = Modifier,
    opcional: Boolean = false,
) {
    var abierto by rememberSaveable { mutableStateOf(false) }
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = { abierto = true }) {
            Text("$etiqueta: " + (fecha?.let(::textoFecha) ?: "sin fecha"))
        }
        if (opcional && fecha != null) {
            TextButton(onClick = { alCambiar(null) }) { Text("Quitar") }
        }
    }
    if (abierto) {
        val estado = rememberDatePickerState(
            initialSelectedDateMillis = (fecha ?: LocalDate.now()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { abierto = false },
            confirmButton = {
                TextButton(onClick = {
                    estado.selectedDateMillis?.let {
                        alCambiar(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate())
                    }
                    abierto = false
                }) { Text("Aceptar") }
            },
            dismissButton = { TextButton(onClick = { abierto = false }) { Text("Cancelar") } },
        ) {
            DatePicker(state = estado)
        }
    }
}

/** Una opción de una lista corta, con chips que se deslizan si no caben. */
@Composable
fun Opciones(opciones: List<Pair<String, String>>, elegida: String?, alElegir: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        opciones.forEach { (valor, nombre) ->
            FilterChip(selected = valor == elegida, onClick = { alElegir(valor) }, label = { Text(nombre) })
        }
    }
}

/** Interruptor segmentado de dos o tres opciones, al estilo del sistema. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Segmentos(opciones: List<String>, elegida: Int?, alElegir: (Int) -> Unit, modifier: Modifier = Modifier) {
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        opciones.forEachIndexed { i, nombre ->
            SegmentedButton(
                selected = i == elegida,
                onClick = { alElegir(i) },
                shape = SegmentedButtonDefaults.itemShape(i, opciones.size),
            ) { Text(nombre) }
        }
    }
}

@Composable
fun ConfirmarBorrado(texto: String, alConfirmar: () -> Unit, alCancelar: () -> Unit) {
    AlertDialog(
        onDismissRequest = alCancelar,
        title = { Text("¿Borrar?") },
        text = { Text(texto) },
        confirmButton = {
            TextButton(onClick = alConfirmar) { Text("Borrar", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = alCancelar) { Text("Cancelar") } },
    )
}

/** Una línea discreta con el estado de la sincronización, solo si hay algo que contar. */
@Composable
fun LineaSincronizacion(vista: Vista, modifier: Modifier = Modifier) {
    val texto = when {
        vista.rechazados.isNotEmpty() -> "Hay cambios que el servidor no aceptó. Míralos en Ajustes."
        vista.pendientes > 0 && vista.sinConexion ->
            "Sin conexión con tu servidor. ${vista.pendientes} cambio(s) se mandarán al volver."
        vista.pendientes > 0 -> "Mandando ${vista.pendientes} cambio(s)…"
        vista.sinConexion -> "Sin conexión con tu servidor. " + (vista.sincronizadoEn?.let { "Datos de " + hace(it) + "." } ?: "")
        else -> null
    } ?: return
    Text(
        texto,
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

fun hace(instante: Instant): String {
    val d = Duration.between(instante, Instant.now())
    return when {
        d.toMinutes() < 1 -> "ahora mismo"
        d.toMinutes() < 60 -> "hace ${d.toMinutes()} min"
        d.toHours() < 24 -> "hace ${d.toHours()} h"
        else -> "hace ${d.toDays()} días"
    }
}

fun unidadConsumo(u: String) = if (u == "kwh") "kWh/100" else "l/100"

/** Un consumo con un decimal y coma: es una medida, no dinero. */
fun textoConsumo(x: Double): String =
    java.math.BigDecimal(x).setScale(1, java.math.RoundingMode.HALF_UP).toPlainString().replace('.', ',')

/**
 * Lo que se estaba editando ya no existe (se borró, quizá en otro dispositivo, y llegó al sincronizar). No se ofrece
 * guardar: sería crearlo otra vez con otro id.
 */
@Composable
fun NoDisponible(titulo: String, texto: String, atras: () -> Unit) {
    androidx.compose.material3.Scaffold(topBar = { Barra(titulo, atras = atras) }) { relleno ->
        Column(Modifier.padding(relleno).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(texto)
            TextButton(onClick = atras) { Text("Volver") }
        }
    }
}
