package io.github.javtolt.systauto.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import systauto.nucleo.ColorVehiculo

/*
 * Diseño del garaje (docs/diseno-apps.md): base casi en blanco y negro, letra del sistema y un cuadro de instrumentos.
 * El modo oscuro sigue al del teléfono. Sin colores dinámicos del sistema: la app se ve igual en todos los móviles.
 */

private val Claro = lightColorScheme(
    primary = Color(0xFF111111),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE5E5EA),
    onPrimaryContainer = Color(0xFF111111),
    secondary = Color(0xFF111111),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE5E5EA),
    onSecondaryContainer = Color(0xFF111111),
    tertiary = Color(0xFF0E7C6B),
    onTertiary = Color.White,
    background = Color(0xFFF2F2F7),
    onBackground = Color(0xFF111111),
    surface = Color.White,
    onSurface = Color(0xFF111111),
    surfaceVariant = Color(0xFFE5E5EA),
    onSurfaceVariant = Color(0xFF6E6E73),
    surfaceTint = Color.Transparent,
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFE5E5EA),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFE5E5EA),
    outline = Color(0xFFC6C6C8),
    outlineVariant = Color(0xFFE5E5EA),
    error = Color(0xFFD70015),
    onError = Color.White,
)

private val Oscuro = darkColorScheme(
    primary = Color(0xFFF2F2F3),
    onPrimary = Color.Black,
    primaryContainer = Color(0xFF2C2C2E),
    onPrimaryContainer = Color(0xFFF2F2F3),
    secondary = Color(0xFFF2F2F3),
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFF2C2C2E),
    onSecondaryContainer = Color(0xFFF2F2F3),
    tertiary = Color(0xFFF5A524),
    onTertiary = Color.Black,
    background = Color.Black,
    onBackground = Color(0xFFF2F2F3),
    surface = Color(0xFF1C1C1E),
    onSurface = Color(0xFFF2F2F3),
    surfaceVariant = Color(0xFF2C2C2E),
    onSurfaceVariant = Color(0xFF98989F),
    surfaceTint = Color.Transparent,
    surfaceBright = Color(0xFF2C2C2E),
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF1C1C1E),
    surfaceContainer = Color(0xFF1C1C1E),
    surfaceContainerHigh = Color(0xFF1C1C1E),
    surfaceContainerHighest = Color(0xFF2C2C2E),
    outline = Color(0xFF38383A),
    outlineVariant = Color(0xFF2C2C2E),
    error = Color(0xFFFF453A),
    onError = Color.Black,
)

/** Lo que Material no trae: el acento de lo medido, el ámbar y el rojo de los avisos y la paleta de vehículos. */
@Immutable
data class Estilo(val acento: Color, val aviso: Color, val vencido: Color, val vehiculos: List<Color>)

/** El cuadro de instrumentos es oscuro siempre, también en modo claro: sus colores no cambian con el tema. */
object Cuadro {
    val fondo = Brush.verticalGradient(listOf(Color(0xF026292F), Color(0xF50E0F12)))
    val borde = Color(0x1AFFFFFF)
    val boton = Color(0xFF3A3E47)
    val texto = Color.White
    val gris = Color(0xFFB4B5BB)
    val barra = Color(0xFF565A63)
    val ambar = Color(0xFFF5A524)
    val rojo = Color(0xFFFF6961)
}

/** Seis colores, en el mismo orden que en iPhone (ver `ColorVehiculo`); valen en claro y en oscuro. */
private val PaletaVehiculos = listOf(
    Color(0xFF2B50D8), // cobalto
    Color(0xFFB8432F), // teja
    Color(0xFF2F6B4F), // verde botella
    Color(0xFF6B4FD8), // violeta
    Color(0xFFB7791F), // mostaza
    Color(0xFF1F6F8B), // petróleo
)

private val EstiloClaro = Estilo(
    acento = Color(0xFF0E7C6B),
    aviso = Color(0xFFA34A06),
    vencido = Color(0xFFC8372D),
    vehiculos = PaletaVehiculos,
)

private val EstiloOscuro = Estilo(
    acento = Color(0xFFF5A524),
    aviso = Color(0xFFF5A524),
    vencido = Color(0xFFFF6961),
    vehiculos = PaletaVehiculos,
)

private val LocalEstilo = staticCompositionLocalOf { EstiloClaro }

object Systauto {
    val estilo: Estilo
        @Composable @ReadOnlyComposable
        get() = LocalEstilo.current
}

private val base = Typography()

/** Letra del sistema; títulos en negrita gruesa y cifras en negrita con números de ancho fijo. */
private val Letra = base.copy(
    displaySmall = base.displaySmall.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
    headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.ExtraBold),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.Bold),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
)

/** Estilo para una cifra suelta (km, importe…): negrita y números de ancho fijo. */
fun TextStyle.cifra() = copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")

/** El color de un vehículo. */
@Composable
@ReadOnlyComposable
fun colorVehiculo(id: String): Color = Systauto.estilo.vehiculos[ColorVehiculo.indice(id)]

@Composable
fun TemaSystauto(contenido: @Composable () -> Unit) {
    val oscuro = isSystemInDarkTheme()
    CompositionLocalProvider(LocalEstilo provides if (oscuro) EstiloOscuro else EstiloClaro) {
        MaterialTheme(colorScheme = if (oscuro) Oscuro else Claro, typography = Letra, content = contenido)
    }
}
