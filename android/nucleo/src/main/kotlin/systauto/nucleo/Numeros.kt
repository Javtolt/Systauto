package systauto.nucleo

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

/**
 * Números escritos por el usuario o leídos de una foto, pasados a enteros exactos (céntimos, milésimas, km).
 * Nunca coma flotante para el dinero: todo pasa por `BigDecimal`.
 */
object Numeros {
    /**
     * Lee un decimal escrito a la española o a la inglesa: «1.234,56», «1234,56», «1,234.56», «45.5», «45». Un
     * separador que sale una sola vez es el decimal; repetido («1.234.567»), de miles. Devuelve `null` si no es un
     * número.
     */
    fun decimal(texto: String): BigDecimal? {
        val t = texto.trim().replace(" ", "").replace("\u00A0", "").replace("'", "")
        if (t.isEmpty() || t.length > 20 || !t.matches(Regex("""[0-9.,]+"""))) return null
        val ultimaComa = t.lastIndexOf(',')
        val ultimoPunto = t.lastIndexOf('.')
        val normal = when {
            ultimaComa >= 0 && ultimoPunto >= 0 -> {
                // El que va último es el decimal; el otro, de miles.
                if (ultimaComa > ultimoPunto) t.replace(".", "").replace(',', '.') else t.replace(",", "")
            }
            ultimaComa >= 0 || ultimoPunto >= 0 -> {
                val sep = if (ultimaComa >= 0) ',' else '.'
                // Un separador una sola vez es el decimal («45.670» litros son 45,67); repetido, de miles.
                if (t.count { it == sep } > 1) t.replace(sep.toString(), "") else t.replace(sep, '.')
            }
            else -> t
        }
        if (normal.count { it == '.' } > 1 || normal == ".") return null
        return normal.toBigDecimalOrNull()
    }

    /** Importe en céntimos («12,34» → 1234). Redondea al céntimo más cercano. `null` si no es válido o es negativo. */
    fun centimos(texto: String): Long? =
        decimal(texto)?.let { d -> runCatching { d.movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact() }.getOrNull() }

    /** Cantidad en milésimas («45,67» litros → 45670). */
    fun milesimas(texto: String): Long? =
        decimal(texto)?.let { d -> runCatching { d.movePointRight(3).setScale(0, RoundingMode.HALF_UP).longValueExact() }.getOrNull() }

    /** Cuentakilómetros entero («123.456» → 123456). Los decimales no cuentan. */
    fun entero(texto: String): Long? {
        val limpio = texto.trim().replace(" ", "").replace(".", "").replace(",", "").replace("\u00A0", "")
        if (limpio.isEmpty() || !limpio.all(Char::isDigit) || limpio.length > 12) return null
        return limpio.toLongOrNull()
    }

    /** Céntimos para mostrar en un campo de texto: 1234 → «12,34». */
    fun textoCentimos(c: Long): String = BigDecimal(c).movePointLeft(2).setScale(2).toPlainString().replace('.', ',')

    /** Milésimas para un campo de texto, sin ceros de sobra: 45670 → «45,67». */
    fun textoMilesimas(m: Long): String {
        val d = BigDecimal(m).movePointLeft(3).stripTrailingZeros()
        return d.setScale(maxOf(d.scale(), 0)).toPlainString().replace('.', ',')
    }

    /** Importe con su moneda, para leer: «12,34 €». */
    fun importe(c: Long, moneda: String, locale: Locale = Locale.getDefault()): String {
        val f = NumberFormat.getCurrencyInstance(locale)
        // Un código de moneda desconocido se queda con la del idioma del móvil.
        Currency.getAvailableCurrencies().firstOrNull { it.currencyCode == moneda }?.let { f.currency = it }
        return f.format(BigDecimal(c).movePointLeft(2))
    }

    /** Número entero con separador de miles: 123456 → «123.456». */
    fun miles(n: Long, locale: Locale = Locale.getDefault()): String = NumberFormat.getIntegerInstance(locale).format(n)
}

/** Nombres de unidades para la pantalla. */
object Unidades {
    fun distancia(u: String) = if (u == "mi") "mi" else "km"

    fun cantidad(u: String?) = when (u) {
        "l" -> "l"
        "gal_us" -> "gal (EE. UU.)"
        "gal_uk" -> "gal (R. U.)"
        "kwh" -> "kWh"
        else -> ""
    }

    /** Unidad de cantidad según el combustible del vehículo: kWh si es eléctrico, litros si no. */
    fun cantidadPara(combustible: String?) = if (combustible == "electrico") "kwh" else "l"
}
