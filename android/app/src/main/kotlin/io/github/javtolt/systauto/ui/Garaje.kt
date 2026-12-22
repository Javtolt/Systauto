package io.github.javtolt.systauto.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import systauto.nucleo.EstadoAviso
import systauto.nucleo.Pieza
import systauto.nucleo.Resto
import systauto.nucleo.Sugerencia
import systauto.nucleo.TiposRegistro
import systauto.nucleo.TiposVehiculo
import systauto.nucleo.Vehiculo

// Lo que comparten el garaje y el vehículo por dentro.

/** Resplandor del color del vehículo en lo alto de la pantalla. */
@Composable
fun Modifier.fondoVehiculo(color: Color): Modifier {
    val fondo = MaterialTheme.colorScheme.background
    val claro = fondo.luminance() > .5f
    val centro = if (claro) color.copy(alpha = .4f).compositeOver(fondo) else color
    return background(fondo).drawBehind {
        val foco = Offset(size.width / 2, 250.dp.toPx())
        drawRect(Brush.radialGradient(listOf(centro, fondo), foco, maxOf(size.width, 380.dp.toPx())))
    }
}

/** Cuadro de instrumentos: oscuro siempre, con un borde fino. */
@Composable
fun PanelOscuro(modifier: Modifier = Modifier, alPulsar: (() -> Unit)? = null, contenido: @Composable ColumnScope.() -> Unit) {
    val forma = RoundedCornerShape(28.dp)
    Column(
        modifier
            .fillMaxWidth()
            .clip(forma)
            .background(Cuadro.fondo)
            .border(1.dp, Cuadro.borde, forma)
            .then(if (alPulsar != null) Modifier.clickable(onClick = alPulsar) else Modifier),
        content = contenido,
    )
}

/** Nombre corto para los huecos pequeños: el de la pieza o, si no tiene, el título del aviso. */
fun nombreCorto(r: Resto) = when (r.pieza) {
    Pieza.ITV -> "ITV"
    Pieza.SEGURO -> "Seguro"
    Pieza.ACEITE -> "Aceite"
    Pieza.FRENOS -> "Frenos"
    Pieza.RUEDAS -> "Ruedas"
    Pieza.BATERIA -> "Batería"
    Pieza.AGUJA -> if (r.aviso.tipo == "impuesto") "Impuesto" else r.aviso.titulo
}

/** Color del plazo sobre el cuadro oscuro. */
fun colorEnCuadro(e: EstadoAviso) = when (e) {
    EstadoAviso.VENCIDO -> Cuadro.rojo
    EstadoAviso.PRONTO -> Cuadro.ambar
    EstadoAviso.AL_DIA -> Cuadro.gris
}

/** Los km como en el cuentakilómetros del coche. Con más de seis cifras, en texto. */
@Composable
fun Rodillos(km: Long, unidad: String) {
    val cifras = km.toString()
    Row(
        Modifier.clearAndSetSemantics { contentDescription = "$km $unidad" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Medidas fijas: con la letra del sistema muy grande, los rodillos no caben.
        val letra = with(LocalDensity.current) { 22.dp.toSp() }
        if (cifras.length > 6) {
            Text(cifras, color = Cuadro.texto, fontSize = letra, style = MaterialTheme.typography.titleLarge.cifra())
        } else {
            val ceros = 6 - cifras.length
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                cifras.padStart(6, '0').forEachIndexed { i, c ->
                    Box(
                        Modifier
                            .size(25.dp, 36.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                Brush.verticalGradient(
                                    0f to Color(0xFF0A0A0B), .48f to Color(0xFF34363B), .52f to Color(0xFF2A2C30), 1f to Color(0xFF08080A),
                                ),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            c.toString(),
                            color = if (i < ceros) Color(0xFF6A6C72) else Cuadro.texto,
                            fontSize = letra,
                            style = MaterialTheme.typography.titleLarge.cifra(),
                        )
                    }
                }
            }
        }
        Text(unidad, color = Cuadro.gris, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 8.dp))
    }
}

/** Lo que se propone a un vehículo sin avisos. Cada botón abre el aviso ya relleno, a falta de la fecha o los km. */
@Composable
fun BotonesSugerencia(v: Vehiculo, acciones: Acciones, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Sugerencia.para(v.tipo).forEach { s ->
            Box(
                Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(CircleShape)
                    .background(Cuadro.boton)
                    .clickable(role = Role.Button) { acciones.nav.ir(Pantalla.EditarAviso(v.id, null, s)) },
                contentAlignment = Alignment.Center,
            ) {
                Text(s.nombre, color = Cuadro.texto, maxLines = 1, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** Los botones de siempre, abajo y fijos. Dicen en qué vehículo se va a apuntar. */
@Composable
fun BotonesApuntar(v: Vehiculo, acciones: Acciones) {
    val botones = listOfNotNull(
        Triple(IconoLinea.LLAVE, "Mantenimiento", TiposRegistro.MANTENIMIENTO),
        Triple(IconoLinea.AVERIA, "Avería", TiposRegistro.REPARACION),
        Triple(IconoLinea.SURTIDOR, "Repostaje", TiposRegistro.REPOSTAJE).takeIf { TiposVehiculo.reposta(v.tipo) },
        Triple(IconoLinea.EURO, "Otro gasto", TiposRegistro.GASTO),
    )
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Column(Modifier.navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp)) {
            Text(
                buildAnnotatedString {
                    append("Apuntar en ")
                    withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)) { append(v.nombre) }
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                botones.forEachIndexed { i, (icono, nombre, tipo) ->
                    val fondo = if (i == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
                    val color = if (i == 0) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(22.dp))
                            .clickable(role = Role.Button) { acciones.nav.ir(Pantalla.EditarRegistro(v.id, null, tipo)) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier.fillMaxWidth().height(44.dp).clip(CircleShape).background(fondo),
                            contentAlignment = Alignment.Center,
                        ) { Linea(icono, 22.dp, color) }
                        Text(
                            nombre,
                            fontSize = 11.sp,
                            letterSpacing = 0.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                        )
                    }
                }
            }
        }
    }
}
