package systauto.nucleo

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

/** Lo que se ha podido sacar de la foto de un surtidor o de un ticket. Cualquier dato puede faltar. */
data class LecturaRepostaje(
    val importeCentimos: Long? = null,
    val cantidadMilesimas: Long? = null,
    /** Precio por litro (o kWh) en milésimas de la moneda: 1,459 €/l → 1459. */
    val precioMilesimas: Long? = null,
    val fecha: LocalDate? = null,
)

/**
 * Lectura del texto que da el OCR del móvil (ML Kit) en una foto. Aquí no hay OCR: solo se buscan los números en el
 * texto ya reconocido, para poder probarlo sin el móvil. El usuario confirma siempre lo leído antes de guardarlo; el
 * texto de una foto no es de fiar y nunca cambia nada por sí mismo.
 */
object LecturaFoto {
    /** Números con decimales: «45,67», «1.459», «72.50». No coge los que forman parte de otro número mayor. */
    private val DECIMAL = Regex("""(?<![\d.,])(\d{1,4})[.,](\d{1,3})(?![\d.,]*\d)""")
    private val FECHA = Regex("""(?<!\d)(\d{1,2})[/.-](\d{1,2})[/.-](\d{2}|\d{4})(?!\d)""")
    private val PALABRAS_IMPORTE = Regex("""(?i)total|importe|a pagar|eur|€|pagado|tarjeta""")
    private val PALABRAS_CANTIDAD = Regex("""(?i)litros|ltrs?|lts|\bl\b|kwh|volumen|cantidad""")
    private val PALABRAS_PRECIO = Regex("""(?i)€/l|eur/l|/l\b|precio|p\.?\s?u\.?|€/kwh""")

    private data class Numero(val valor: BigDecimal, val linea: String, val posicion: Int)

    private fun numeros(texto: String): List<Numero> {
        val lista = mutableListOf<Numero>()
        texto.lines().forEach { linea ->
            DECIMAL.findAll(linea).forEach { m ->
                val v = BigDecimal("${m.groupValues[1]}.${m.groupValues[2]}")
                lista += Numero(v, linea, lista.size)
            }
        }
        return lista
    }

    /**
     * Importe, cantidad y precio. Primero busca tres números que cuadren (importe ≈ cantidad × precio, con un precio
     * razonable): es lo más fiable, porque el surtidor y el ticket enseñan los tres. Si no cuadran, tira de las
     * palabras de cada línea («total», «litros», «€/l»).
     */
    fun repostaje(texto: String): LecturaRepostaje {
        val nums = numeros(texto)
        val fecha = fecha(texto)
        cuadrar(nums)?.let { (importe, cantidad, precio) ->
            return LecturaRepostaje(
                importeCentimos = importe.movePointRight(2).setScale(0, RoundingMode.HALF_UP).toLong(),
                cantidadMilesimas = cantidad.movePointRight(3).setScale(0, RoundingMode.HALF_UP).toLong(),
                precioMilesimas = precio.movePointRight(3).setScale(0, RoundingMode.HALF_UP).toLong(),
                fecha = fecha,
            )
        }
        val precio = nums.filter { PALABRAS_PRECIO.containsMatchIn(it.linea) && esPrecio(it.valor) }
            .firstOrNull()?.valor
        val cantidad = nums.filter {
            PALABRAS_CANTIDAD.containsMatchIn(it.linea) && !PALABRAS_PRECIO.containsMatchIn(it.linea) &&
                it.valor >= BigDecimal.ONE
        }.maxByOrNull { it.valor }?.valor
        val importe = nums.filter {
            PALABRAS_IMPORTE.containsMatchIn(it.linea) && !PALABRAS_PRECIO.containsMatchIn(it.linea) &&
                it.valor >= BigDecimal.ONE
        }.maxByOrNull { it.valor }?.valor
        return LecturaRepostaje(
            importeCentimos = importe?.movePointRight(2)?.setScale(0, RoundingMode.HALF_UP)?.toLong(),
            cantidadMilesimas = cantidad?.movePointRight(3)?.setScale(0, RoundingMode.HALF_UP)?.toLong(),
            precioMilesimas = precio?.movePointRight(3)?.setScale(0, RoundingMode.HALF_UP)?.toLong(),
            fecha = fecha,
        )
    }

    /** Precio por litro o por kWh creíble, en la moneda que sea: de 0,10 a 4,00. */
    private fun esPrecio(v: BigDecimal) = v >= BigDecimal("0.10") && v <= BigDecimal("4.00")

    /** Busca importe, cantidad y precio que cuadren (con medio céntimo de margen por cada euro, mínimo 2 céntimos). */
    private fun cuadrar(nums: List<Numero>): Triple<BigDecimal, BigDecimal, BigDecimal>? {
        var mejor: Triple<BigDecimal, BigDecimal, BigDecimal>? = null
        for (precio in nums.filter { esPrecio(it.valor) }) {
            for (cantidad in nums) {
                if (cantidad.posicion == precio.posicion || cantidad.valor < BigDecimal.ONE) continue
                for (importe in nums) {
                    if (importe.posicion == precio.posicion || importe.posicion == cantidad.posicion) continue
                    val calculado = cantidad.valor.multiply(precio.valor)
                    val margen = importe.valor.multiply(BigDecimal("0.005")).max(BigDecimal("0.02"))
                    if (calculado.subtract(importe.valor).abs() <= margen &&
                        (mejor == null || importe.valor > mejor.first)
                    ) {
                        mejor = Triple(importe.valor, cantidad.valor, precio.valor)
                    }
                }
            }
        }
        return mejor
    }

    /** Primera fecha del texto (día/mes/año, como en los tickets de aquí). */
    fun fecha(texto: String): LocalDate? = FECHA.findAll(texto).firstNotNullOfOrNull { m ->
        val (d, mes, a) = m.destructured
        val anio = if (a.length == 2) 2000 + a.toInt() else a.toInt()
        runCatching { LocalDate.of(anio, mes.toInt(), d.toInt()) }.getOrNull()
    }

    /**
     * Posibles lecturas del cuentakilómetros en la foto del cuadro, de la más a la menos probable. En el cuadro
     * salen varios números (total, trip, autonomía, temperatura, hora), así que se propone el más cercano por
     * encima del último km conocido; el usuario elige o corrige.
     */
    fun kilometros(texto: String, ultimoKm: Long?): List<Long> {
        val candidatos = Regex("""(?<![\d.,:])\d{1,3}(?:[.\s]\d{3})+(?![\d,:])|(?<![\d.,:])\d{2,7}(?![\d.,:])""")
            .findAll(texto)
            .mapNotNull { Numeros.entero(it.value.replace(" ", "")) }
            .filter { it in 1..9_999_999 }
            .distinct()
            .toList()
        if (ultimoKm == null) return candidatos.sortedDescending()
        // Primero los que no retroceden, del más cercano al más lejano; luego el resto.
        val (adelante, atras) = candidatos.partition { it >= ultimoKm }
        return adelante.sortedBy { it - ultimoKm } + atras.sortedByDescending { it }
    }

    /** Km totales a partir del trip: los del último lleno más lo que marca el trip (si se puso a cero entonces). */
    fun kmDesdeTrip(kmUltimoLleno: Long, trip: Long): Long = kmUltimoLleno + trip
}
