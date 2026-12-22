package systauto.nucleo

import java.text.Normalizer
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/** El dibujo que lleva cada mantenimiento. Lo que no se reconoce lleva la aguja. */
enum class Pieza {
    ITV, SEGURO, ACEITE, FRENOS, RUEDAS, BATERIA, AGUJA;

    companion object {
        private val palabras = listOf(
            "aceite" to ACEITE,
            "freno" to FRENOS,
            "pastilla" to FRENOS,
            "rueda" to RUEDAS,
            "neumatico" to RUEDAS,
            "cubierta" to RUEDAS,
            "bateria" to BATERIA,
        )

        /** Por el tipo del aviso y, si es un mantenimiento, por la primera palabra conocida de su título. */
        fun de(tipo: String, titulo: String): Pieza = when (tipo) {
            "itv" -> ITV
            "seguro" -> SEGURO
            "mantenimiento", "otro" ->
                Normalizer.normalize(titulo.lowercase(), Normalizer.Form.NFD)
                    .replace(Regex("\\p{Mn}"), "")
                    .split(Regex("[^a-z0-9]+"))
                    .firstNotNullOfOrNull { p -> palabras.firstOrNull { p.startsWith(it.first) }?.second }
                    ?: AGUJA
            else -> AGUJA
        }
    }
}

/** Lo que falta para que toque, en lo que llegue antes: tiempo o distancia. */
sealed class Plazo {
    data object Vencido : Plazo()
    data class Dias(val dias: Long) : Plazo()
    data class Distancia(val distancia: Long, val unidad: String) : Plazo()

    /** Aviso solo por distancia y sin km apuntados: no se sabe cuánto falta, solo a cuántos toca. */
    data class ALos(val odometro: Long, val unidad: String) : Plazo()

    val texto: String
        get() = when (this) {
            Vencido -> "vencido"
            is Dias -> {
                val meses = (dias / 30.44).roundToInt()
                when {
                    dias <= 0 -> "hoy"
                    dias == 1L -> "mañana"
                    dias <= 60 -> "en $dias días"
                    meses < 24 -> "en $meses meses"
                    else -> "en ${meses / 12} años"
                }
            }
            is Distancia -> "en ${Numeros.miles(distancia)} ${Unidades.distancia(unidad)}"
            is ALos -> "a los ${Numeros.miles(odometro)} ${Unidades.distancia(unidad)}"
        }
}

/**
 * Cuánto le queda a un aviso, para su dibujo. Es tiempo o distancia que falta, no una medida del desgaste real: por
 * eso el texto exacto va siempre al lado. El color sale de `estado`, nunca de `queda`.
 */
data class Resto(
    val aviso: Aviso,
    val pieza: Pieza,
    val estado: EstadoAviso,
    /** De 0 (toca) a 1 (recién hecho); `null` si faltan los km para saberlo. */
    val queda: Double?,
    val plazo: Plazo,
) {
    companion object {
        /** Un dibujo vacío o roto solo significa «vencido»: lo que no lo está enseña al menos esto. */
        const val MINIMO = 0.04
        private const val DIAS_SIN_REPETIR = 365L

        /** Reglas en `docs/diseno-apps.md`. `odometro` va en la unidad del aviso. */
        fun de(aviso: Aviso, odometro: Long?, hoy: LocalDate): Resto {
            val estado = EstadoAvisos.calcular(
                hoy, aviso.proximaFecha, aviso.antelacionDias, aviso.proximoOdometro, aviso.antelacionDistancia, odometro,
            )
            val porFecha = aviso.proximaFecha?.let { f ->
                val total = aviso.cadaMeses?.let { ChronoUnit.DAYS.between(f.minusMonths(it.toLong()), f) } ?: DIAS_SIN_REPETIR
                val faltan = ChronoUnit.DAYS.between(hoy, f)
                parte(faltan, total) to Plazo.Dias(faltan)
            }
            val porDistancia = aviso.proximoOdometro?.let { objetivo ->
                odometro?.let {
                    val total = aviso.cadaDistancia ?: if (aviso.unidadDistancia == "mi") 9_000 else 15_000
                    parte(objetivo - it, total) to Plazo.Distancia(objetivo - it, aviso.unidadDistancia)
                }
            }
            val manda = listOfNotNull(porFecha, porDistancia).minByOrNull { it.first }
            return Resto(
                aviso = aviso,
                pieza = Pieza.de(aviso.tipo, aviso.titulo),
                estado = estado,
                queda = if (estado == EstadoAviso.VENCIDO) 0.0 else manda?.first?.coerceAtLeast(MINIMO),
                plazo = when {
                    estado == EstadoAviso.VENCIDO -> Plazo.Vencido
                    manda != null -> manda.second
                    else -> Plazo.ALos(aviso.proximoOdometro ?: 0, aviso.unidadDistancia)
                },
            )
        }

        private fun parte(faltan: Long, total: Long) = (faltan.toDouble() / total.coerceAtLeast(1)).coerceIn(0.0, 1.0)

        /** Lo más urgente primero; dentro del mismo estado, lo que menos deja; sin datos, al final. */
        val urgencia: Comparator<Resto> =
            compareBy<Resto> { it.estado }.thenBy { it.queda ?: 2.0 }.thenBy { it.aviso.titulo }.thenBy { it.aviso.id }
    }
}

/** Avisos de un vehículo con lo que les queda, del más urgente al menos. */
fun Copia.restosDe(vehiculoId: String, hoy: LocalDate): List<Resto> =
    avisosDe(vehiculoId).map { Resto.de(it, kmDelAviso(it), hoy) }.sortedWith(Resto.urgencia)

/** El vehículo que se enseña en grande si aún no se ha elegido ninguno: el que tenga lo más urgente. */
fun Copia.vehiculoMasUrgente(hoy: LocalDate): Vehiculo? =
    vehiculos.mapNotNull { v -> restosDe(v.id, hoy).firstOrNull()?.let { v to it } }
        .minWithOrNull(compareBy(Resto.urgencia) { it.second })?.first
        ?: vehiculos.firstOrNull()

/** Lo que enseñan la aguja y la gráfica, en la unidad del último depósito (un híbrido enchufable tiene dos). */
data class ResumenConsumo(val unidad: String, val ultimo: Double, val media: Double?, val ultimos: List<Double>) {
    /** Final de la escala de la aguja: el primero de la lista en el que caben el último y la media. */
    val escala: Int
        get() {
            val finales = if (unidad == "kwh") listOf(30, 50, 100) else listOf(12, 20, 30, 50)
            val mayor = maxOf(ultimo, media ?: 0.0)
            return finales.firstOrNull { mayor <= it } ?: finales.last()
        }

    companion object {
        const val DEPOSITOS = 7

        fun de(consumo: Consumo?): ResumenConsumo? {
            // El orden es estable: a igual fecha, manda el que llega después, como en iPhone.
            val orden = consumo?.tramos?.sortedBy { it.hastaFecha } ?: return null
            val ultimo = orden.lastOrNull() ?: return null
            val tramos = orden.filter { it.unidad == ultimo.unidad }
            return ResumenConsumo(
                unidad = ultimo.unidad,
                ultimo = tramos.last().por100km,
                media = consumo.medias.firstOrNull { it.unidad == ultimo.unidad }?.por100km,
                ultimos = tramos.takeLast(DEPOSITOS).map { it.por100km },
            )
        }
    }
}

/** Gasto de un mes en una moneda, en céntimos. Nunca se suman monedas distintas. */
data class GastoMes(val moneda: String, val mantenimiento: Long, val combustible: Long, val otros: Long) {
    val total get() = mantenimiento + combustible + otros
}

/** Gasto del mes de `hoy` en todos los vehículos, un total por moneda: primero la de la cuenta y después por letra. */
fun Copia.gastoDelMes(hoy: LocalDate): List<GastoMes> =
    registros
        .filter { it.importeCentimos != null && it.moneda != null && it.fecha.year == hoy.year && it.fecha.month == hoy.month }
        .groupBy { it.moneda!! }
        .map { (moneda, rs) ->
            fun suma(vararg tipos: String) = rs.filter { it.tipo in tipos }.sumOf { it.importeCentimos!! }
            val mantenimiento = suma(TiposRegistro.MANTENIMIENTO, TiposRegistro.REPARACION)
            val combustible = suma(TiposRegistro.REPOSTAJE)
            GastoMes(moneda, mantenimiento, combustible, rs.sumOf { it.importeCentimos!! } - mantenimiento - combustible)
        }
        .sortedWith(compareBy({ it.moneda != cuenta?.moneda }, { it.moneda }))

/** Avisos que se proponen a un vehículo que aún no tiene ninguno, con lo que rellena el formulario. */
data class Sugerencia(val nombre: String, val tipo: String, val titulo: String) {
    val pieza get() = Pieza.de(tipo, titulo)

    companion object {
        private val itv = Sugerencia("ITV", "itv", "ITV")
        private val seguro = Sugerencia("Seguro", "seguro", "Seguro")
        private val frenos = Sugerencia("Frenos", "mantenimiento", "Revisar los frenos")
        private val ruedas = Sugerencia("Ruedas", "mantenimiento", "Revisar las ruedas")

        fun para(tipoVehiculo: String?) = when (tipoVehiculo) {
            TiposVehiculo.BICICLETA -> listOf(frenos, ruedas, Sugerencia("Cadena", "mantenimiento", "Engrasar la cadena"))
            TiposVehiculo.PATINETE -> listOf(seguro, frenos, ruedas)
            else -> listOf(itv, seguro, Sugerencia("Aceite", "mantenimiento", "Cambio de aceite"))
        }
    }
}
