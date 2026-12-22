package io.github.javtolt.systauto.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import systauto.nucleo.EstadoAviso
import systauto.nucleo.IconoVehiculo
import systauto.nucleo.Pieza
import systauto.nucleo.Resto
import systauto.nucleo.ResumenConsumo
import systauto.nucleo.Vehiculo
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

/*
 * Los dibujos del garaje: la aguja del consumo, la pieza de cada mantenimiento y el icono de cada tipo de vehículo.
 * Van siempre sobre el cuadro oscuro, también en modo claro. Cada uno se dibuja en su lienzo (100×100, 64×40…) y se
 * escala al tamaño que toque. Reglas en docs/diseno-apps.md.
 */

private fun trazado(svg: String) = PathParser().parsePathString(svg).toPath()

/** Dibuja en un lienzo de `ancho` unidades, sea cual sea el tamaño real. */
private fun DrawScope.enLienzo(ancho: Float, dibujar: DrawScope.() -> Unit) {
    val k = size.width / ancho
    withTransform({ scale(k, k, Offset.Zero) }) { dibujar() }
}

private fun polar(cx: Float, cy: Float, radio: Float, grados: Float): Offset {
    val a = grados * PI.toFloat() / 180
    return Offset(cx + radio * cos(a), cy + radio * sin(a))
}

private fun DrawScope.arco(color: Color, cx: Float, cy: Float, radio: Float, desde: Float, hasta: Float, grosor: Float, redondo: Boolean = false) =
    drawArc(
        color, desde, hasta - desde, useCenter = false,
        topLeft = Offset(cx - radio, cy - radio), size = Size(radio * 2, radio * 2),
        style = Stroke(grosor, cap = if (redondo) StrokeCap.Round else StrokeCap.Butt),
    )

// ---- La aguja del consumo ----

/** Aguja de 0 a la escala del resumen: el último depósito, con un punto blanco en la media. Sin datos, apagada. */
@Composable
fun AgujaConsumo(consumo: ResumenConsumo?, modifier: Modifier = Modifier) {
    val parte = consumo?.let { (it.ultimo / it.escala).toFloat().coerceIn(0f, 1f) }
    val aguja by animateFloatAsState(parte ?: 0f, tween(700), label = "aguja")
    Canvas(modifier.fillMaxWidth().aspectRatio(200f / 122f)) {
        enLienzo(200f) {
            fun punto(f: Float, r: Float) = polar(100f, 106f, r, 180 + 180 * f)
            fun linea(f: Float, a: Float, b: Float, color: Color, grosor: Float) =
                drawLine(color, punto(f, a), punto(f, b), grosor, StrokeCap.Round)
            for (k in 0..20) {
                val mayor = k % 5 == 0
                val color = if (parte == null) Color(0xFF50535B) else if (mayor) Color.White else Color(0xFF7C7F87)
                linea(k / 20f, if (mayor) 70f else 77f, 86f, color, if (mayor) 4f else 2.5f)
            }
            if (parte != null) linea(aguja, -12f, 60f, Cuadro.ambar, 6f)
            drawCircle(Color(0xFF2E3138), 10f, Offset(100f, 106f))
            drawCircle(if (parte == null) Color(0xFF7C7F87) else Color.White, 10f, Offset(100f, 106f), style = Stroke(3f))
            consumo?.media?.let { drawCircle(Color.White, 4.5f, punto((it / consumo.escala).toFloat().coerceIn(0f, 1f), 93f)) }
        }
    }
}

// ---- Las piezas ----

private val gota = trazado("M50 6C66 27 80 43 80 62A30 30 0 0 1 20 62C20 43 34 27 50 6z")
private val brilloGota = trazado("M31 60a19 19 0 0 0 7 15")
private val escudo = trazado("M50 6l36 13v27c0 23-15 39-36 48-21-9-36-25-36-48V19z")
private val tic = trazado("M34 50l12 12 21-24")
private val grieta = trazado("M55 12L43 37l15 10-13 20 6 20")

private val hueco = Color(0xFF2B2E35)
private val borde = Color(0xFFE9EAED)

/** El color de la parte que avisa: el de la pieza si va bien, ámbar si está cerca y rojo si ha vencido. */
private fun segun(estado: EstadoAviso, normal: Color) = when (estado) {
    EstadoAviso.VENCIDO -> Cuadro.rojo
    EstadoAviso.PRONTO -> Cuadro.ambar
    EstadoAviso.AL_DIA -> normal
}

/**
 * La pieza de un aviso, tan gastada como lo que le queda. Es decorativa: el nombre y el plazo van siempre al lado. Si
 * no se sabe cuánto queda, entera y apagada.
 */
@Composable
fun DibujoPieza(resto: Resto, tam: Dp, modifier: Modifier = Modifier) {
    DibujoPieza(resto.pieza, resto.queda, resto.estado, resto.aviso.proximaFecha, tam, modifier)
}

@Composable
fun DibujoPieza(pieza: Pieza, queda: Double?, estado: EstadoAviso, fecha: LocalDate?, tam: Dp, modifier: Modifier = Modifier) {
    val q by animateFloatAsState((queda ?: 1.0).toFloat(), tween(700), label = "queda")
    val texto = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER } }
    Canvas(modifier.size(tam).alpha(if (queda == null) 0.45f else 1f)) {
        enLienzo(100f) {
            when (pieza) {
                Pieza.ACEITE -> aceite(q, estado)
                Pieza.RUEDAS -> rueda(q, estado)
                Pieza.FRENOS -> freno(q, estado)
                Pieza.ITV -> itv(estado, fecha, texto)
                Pieza.SEGURO -> seguro(q, estado)
                Pieza.BATERIA -> bateria(q, estado)
                Pieza.AGUJA -> agujaPieza(q, estado, hayDato = queda != null)
            }
        }
    }
}

private fun DrawScope.aceite(q: Float, estado: EstadoAviso) {
    drawPath(gota, hueco)
    if (q > 0) {
        val y = 90 - q * 72
        clipPath(gota) {
            val nivel = Path().apply {
                moveTo(0f, y + 4)
                quadraticTo(25f, y - 4, 50f, y + 3)
                quadraticTo(75f, y + 10, 100f, y + 2)
                lineTo(100f, 100f)
                lineTo(0f, 100f)
                close()
            }
            drawPath(nivel, Brush.verticalGradient(listOf(Color(0xFFF7C65B), Color(0xFFA8650F)), y, 100f))
        }
    }
    drawPath(gota, segun(estado, borde), style = Stroke(4.5f))
    drawPath(brilloGota, Color.White.copy(alpha = .55f), style = Stroke(4f, cap = StrokeCap.Round))
    for (y in listOf(34f, 80f)) drawLine(Color(0xFF8E9199), Offset(86f, y), Offset(94f, y), 3.5f, StrokeCap.Round)
}

private fun DrawScope.rueda(q: Float, estado: EstadoAviso) {
    val alto = 2 + q * 12
    val color = segun(estado, Color(0xFFD5D7DC))
    val centro = Offset(50f, 50f)
    repeat(22) { k ->
        rotate(k * 360f / 22, centro) {
            drawRoundRect(color, Offset(45.8f, 16 - alto), Size(8.4f, alto + 3), CornerRadius(2f))
        }
    }
    drawCircle(Color(0xFF17191D), 34f, centro)
    drawCircle(Color(0xFF3E424B), 34f, centro, style = Stroke(2f))
    drawCircle(Color(0xFF30343C), 22f, centro)
    drawCircle(Color(0xFFC9CCD3), 22f, centro, style = Stroke(3.5f))
    for (a in -90 until 270 step 72) {
        val radio = Path().apply {
            moveTo(50f, 50f)
            polar(50f, 50f, 21f, a - 9f).let { lineTo(it.x, it.y) }
            polar(50f, 50f, 21f, a + 9f).let { lineTo(it.x, it.y) }
            close()
        }
        drawPath(radio, Color(0xFFC9CCD3))
    }
    drawCircle(Color(0xFF17191D), 5.5f, centro)
}

private fun DrawScope.freno(q: Float, estado: EstadoAviso) {
    val centro = Offset(44f, 50f)
    drawCircle(Color(0xFFB9BDC6), 39f, centro)
    drawCircle(Color(0xFFE4E6EA), 39f, centro, style = Stroke(2.5f))
    for (a in 75 until 300 step 25) drawCircle(Color(0xFF4A4E57), 2.2f, polar(44f, 50f, 29f, a.toFloat()))
    drawCircle(Color(0xFF30343C), 17f, centro)
    drawCircle(Color(0xFF7D818A), 17f, centro, style = Stroke(2f))
    drawCircle(Color(0xFFB9BDC6), 5f, centro)
    arco(Color(0xFF22252B), 44f, 50f, 34f, -46f, 46f, 19f)
    if (q > 0) arco(Color(0xFFF7C65B), 44f, 50f, 27 + q * 7.5f, -42f, 42f, q * 15)
    arco(segun(estado, Color(0xFF4C7DF0)), 44f, 50f, 46f, -46f, 46f, 10f, redondo = true)
}

private fun DrawScope.itv(estado: EstadoAviso, fecha: LocalDate?, letra: Paint) {
    val color = when (estado) {
        EstadoAviso.VENCIDO -> Color(0xFFC8372D)
        EstadoAviso.PRONTO -> Color(0xFFC77C0A)
        EstadoAviso.AL_DIA -> Color(0xFF1F8A5B)
    }
    drawRoundRect(color, Offset(4f, 4f), Size(92f, 92f), CornerRadius(15f))
    drawRoundRect(Color.White.copy(alpha = .35f), Offset(4f, 4f), Size(92f, 92f), CornerRadius(15f), style = Stroke(2f))
    fun escribir(t: String, x: Float, y: Float, tam: Float, alfa: Float = 1f) = drawIntoCanvas {
        letra.typeface = Typeface.DEFAULT_BOLD
        letra.color = Color.White.copy(alpha = alfa).toArgb()
        letra.textSize = tam
        it.nativeCanvas.drawText(t, x, y, letra)
    }
    for (m in 1..12) {
        val x = if (m <= 6) 15f else 85f
        val y = 17 + ((m - 1) % 6) * 13.2f
        if (m == fecha?.monthValue) {
            drawCircle(Color(0xFF0F1013), 7.5f, Offset(x, y))
            drawCircle(Color.White, 7.5f, Offset(x, y), style = Stroke(2f))
        } else {
            escribir("$m", x, y + 3.2f, 9f, .85f)
        }
    }
    escribir("ITV", 50f, 33f, 18f)
    if (fecha != null) escribir("%02d".format(fecha.year % 100), 50f, 72f, 37f)
}

private fun DrawScope.seguro(q: Float, estado: EstadoAviso) {
    drawPath(escudo, hueco)
    if (q > 0) {
        val y = 94 - q * 88
        clipPath(escudo) {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF6C9BFF), Color(0xFF2B50D8)), y, 100f), Offset(0f, y), Size(100f, 100 - y))
        }
    }
    drawPath(escudo, segun(estado, borde), style = Stroke(4.5f, join = StrokeJoin.Round))
    if (estado == EstadoAviso.VENCIDO) {
        drawPath(grieta, Cuadro.rojo, style = Stroke(5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    } else {
        drawPath(tic, Color.White, style = Stroke(7f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

private fun DrawScope.bateria(q: Float, estado: EstadoAviso) {
    for (x in listOf(23f, 63f)) drawLine(Color(0xFFC9CCD3), Offset(x, 12f), Offset(x + 14, 12f), 8f, StrokeCap.Round)
    drawRoundRect(Color(0xFF1B1D22), Offset(8f, 16f), Size(84f, 78f), CornerRadius(10f))
    drawRoundRect(segun(estado, borde), Offset(8f, 16f), Size(84f, 78f), CornerRadius(10f), style = Stroke(4.5f))
    val encendidas = ceil(q * 5).toInt()
    repeat(5) { k ->
        drawRoundRect(
            if (k < encendidas) Color(0xFF3FB56F) else Color(0xFF30343C),
            Offset(17f, 77 - k * 13.5f), Size(66f, 10f), CornerRadius(3f),
        )
    }
}

/** Para lo que no tiene pieza propia: a la izquierda, recién hecho; a la derecha, toca. */
private fun DrawScope.agujaPieza(q: Float, estado: EstadoAviso, hayDato: Boolean) {
    val color = segun(estado, borde)
    arco(Color(0xFF3A3E47), 50f, 68f, 38f, 180f, 360f, 10f, redondo = true)
    if (!hayDato) return
    val grados = 180 + 180 * (1 - q)
    if (grados > 181) arco(color, 50f, 68f, 38f, 180f, grados, 10f, redondo = true)
    drawLine(Color.White, Offset(50f, 68f), polar(50f, 68f, 25f, grados), 6f, StrokeCap.Round)
    drawCircle(Color.White, 7f, Offset(50f, 68f))
}

// ---- Los vehículos ----

private class IconoTrazado(i: IconoVehiculo) {
    val relleno = i.relleno.takeIf { it.isNotEmpty() }?.let { trazado(it).apply { fillType = PathFillType.EvenOdd } }
    val trazo = i.trazo.takeIf { it.isNotEmpty() }?.let(::trazado)
    val ruedas = i.ruedas
}

@Composable
fun DibujoVehiculo(icono: IconoVehiculo, ancho: Dp, color: Color, modifier: Modifier = Modifier) {
    val t = remember(icono) { IconoTrazado(icono) }
    Canvas(modifier.size(ancho, ancho * (IconoVehiculo.ALTO / IconoVehiculo.ANCHO))) {
        enLienzo(IconoVehiculo.ANCHO) {
            val linea = Stroke(IconoVehiculo.GROSOR, cap = StrokeCap.Round, join = StrokeJoin.Round)
            t.relleno?.let { drawPath(it, color) }
            t.trazo?.let { drawPath(it, color, style = linea) }
            for (r in t.ruedas) {
                if (r.llena) drawCircle(color, r.radio, Offset(r.x, r.y)) else drawCircle(color, r.radio, Offset(r.x, r.y), style = linea)
            }
        }
    }
}

/** El vehículo en pequeño, para las filas: su foto; si no, el icono de su tipo; y si no se sabe, su inicial. */
@Composable
fun MiniVehiculo(v: Vehiculo, foto: ImageBitmap?, modifier: Modifier = Modifier) {
    Box(
        modifier.size(52.dp, 40.dp).clip(RoundedCornerShape(12.dp)).background(colorVehiculo(v.id)),
        contentAlignment = Alignment.Center,
    ) {
        val icono = IconoVehiculo.de(v.tipo)
        when {
            foto != null -> Image(foto, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            icono != null -> DibujoVehiculo(icono, 38.dp, Color.White)
            else -> Text(
                v.nombre.trim().take(1).uppercase(),
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
            )
        }
    }
}

// ---- Iconos de línea que no trae Material ----

/** Iconos de 24×24 dibujados con línea. */
enum class IconoLinea(svg: String) {
    LLAVE("M14.5 6.5a4 4 0 0 1 5-1l-2.8 2.8 1.5 1.5L21 7a4.2 4.2 0 0 1-5.8 5L8 19.2a2 2 0 0 1-3-3L12.2 9a4 4 0 0 1 2.3-2.5z"),
    AVERIA("M12 4l9 15.5H3zM12 10v4M12 16.8v.2"),
    SURTIDOR("M5 20V5h8v15M3.5 20h11M5 11h8M13 9h2.5v7a1.7 1.7 0 0 0 3.5 0V9l-3-3"),
    EURO("M17 6.5A7 7 0 1 0 17 17.5M4 10.5h8M4 13.5h8");

    val path = trazado(svg)
}

@Composable
fun Linea(icono: IconoLinea, tam: Dp, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(tam)) {
        enLienzo(24f) { drawPath(icono.path, color, style = Stroke(1.9f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
    }
}
