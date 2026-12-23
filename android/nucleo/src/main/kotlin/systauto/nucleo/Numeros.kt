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
        // Miles bien agrupados: «1.234.567» sí, «12,3,4» no (antes se leía como 1234).
        fun miles(entero: String, sep: Char) = entero.matches(Regex("""[0-9]{1,3}(\Q$sep\E[0-9]{3})*"""))
        val normal = when {
            ultimaComa >= 0 && ultimoPunto >= 0 -> {
                // El que va último es el decimal; el otro, de miles.
                val (dec, mil) = if (ultimaComa > ultimoPunto) ',' to '.' else '.' to ','
                val corte = t.lastIndexOf(dec)
                val entero = t.substring(0, corte)
                val fraccion = t.substring(corte + 1)
                if (!miles(entero, mil) || fraccion.isEmpty() || !fraccion.all(Char::isDigit)) return null
                entero.replace(mil.toString(), "") + "." + fraccion
            }
            ultimaComa >= 0 || ultimoPunto >= 0 -> {
                val sep = if (ultimaComa >= 0) ',' else '.'
                // Un separador una sola vez es el decimal («45.670» litros son 45,67); repetido, de miles.
                if (t.count { it == sep } > 1) {
                    if (!miles(t, sep)) return null
                    t.replace(sep.toString(), "")
                } else {
                    t.replace(sep, '.')
                }
            }
            else -> t
        }
        if (normal.count { it == '.' } > 1 || normal.startsWith('.') || normal.endsWith('.')) return null
        return normal.toBigDecimalOrNull()
    }

    /**
     * Importe en céntimos («12,34» → 1234). `null` si no es válido, es negativo o lleva más de dos decimales
     * («12,3456» no se redondea en silencio: se pide que se corrija).
     */
    fun centimos(texto: String): Long? = exacto(texto, 2)

    /** Cantidad en milésimas («45,67» litros → 45670). Como mucho tres decimales. */
    fun milesimas(texto: String): Long? = exacto(texto, 3)

    private fun exacto(texto: String, decimales: Int): Long? {
        val d = decimal(texto) ?: return null
        if (d.stripTrailingZeros().scale() > decimales) return null
        return runCatching { d.movePointRight(decimales).setScale(0, RoundingMode.UNNECESSARY).longValueExact() }.getOrNull()
    }

    /**
     * Cuentakilómetros entero («123.456» → 123456). Los separadores solo valen como miles bien agrupados (de tres en
     * tres y siempre el mismo); con decimales («12345,6») devuelve `null`, para no guardar un número diez veces mayor.
     */
    fun entero(texto: String): Long? {
        val t = texto.trim()
        if (!SOLO_CIFRAS.matches(t) && !MILES.matches(t)) return null
        val limpio = t.filter(Char::isDigit)
        if (limpio.length > 12) return null
        return limpio.toLongOrNull()
    }

    private val SOLO_CIFRAS = Regex("""\d+""")
    private val MILES = Regex("""\d{1,3}([., \u00A0])\d{3}(\1\d{3})*""")

    /** Céntimos para mostrar en un campo de texto: 1234 → «12,34». */
    fun textoCentimos(c: Long): String = BigDecimal(c).movePointLeft(2).setScale(2).toPlainString().replace('.', ',')

    /** Milésimas para un campo de texto, sin ceros de sobra: 45670 → «45,67». */
    fun textoMilesimas(m: Long): String {
        val d = BigDecimal(m).movePointLeft(3).stripTrailingZeros()
        return d.setScale(maxOf(d.scale(), 0)).toPlainString().replace('.', ',')
    }

    /**
     * Importe con su moneda, para leer: «12,34 €». Siempre con dos decimales: se guardan centésimas también en monedas
     * que no las usan, como el yen.
     */
    fun importe(c: Long, moneda: String, locale: Locale = Locale.getDefault()): String {
        val f = NumberFormat.getCurrencyInstance(locale)
        // Un código de moneda desconocido se queda con la del idioma del móvil.
        Currency.getAvailableCurrencies().firstOrNull { it.currencyCode == moneda }?.let { f.currency = it }
        f.minimumFractionDigits = 2
        f.maximumFractionDigits = 2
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
