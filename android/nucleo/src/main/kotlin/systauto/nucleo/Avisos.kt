package systauto.nucleo

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

/**
 * Estado de los avisos calculado en el propio móvil, con la misma regla que el servidor (`calcular_estado` en
 * `servidor/src/avisos.rs`), para que sin conexión se vea lo mismo y cuente lo apuntado desde la última vez.
 */
object EstadoAvisos {
    private val KM_POR_MILLA = BigDecimal("1.609344")

    /**
     * Por fecha: vencido al día siguiente de `proximaFecha` (vale hasta ese día incluido) y pronto desde
     * `antelacionDias` antes. Por distancia: vencido al llegar a `proximoOdometro` y pronto desde
     * `antelacionDistancia` antes. Con las dos, manda lo que llegue antes.
     */
    fun calcular(
        hoy: LocalDate,
        proximaFecha: LocalDate?,
        antelacionDias: Int,
        proximoOdometro: Long?,
        antelacionDistancia: Long,
        odometroActual: Long?,
    ): EstadoAviso {
        val porFecha = proximaFecha?.let { f ->
            val desde = f.minusDays(antelacionDias.coerceAtLeast(0).toLong())
            when {
                hoy.isAfter(f) -> EstadoAviso.VENCIDO
                !hoy.isBefore(desde) -> EstadoAviso.PRONTO
                else -> EstadoAviso.AL_DIA
            }
        }
        val porDistancia = if (proximoOdometro != null && odometroActual != null) {
            when {
                odometroActual >= proximoOdometro -> EstadoAviso.VENCIDO
                odometroActual >= proximoOdometro - antelacionDistancia -> EstadoAviso.PRONTO
                else -> null
            }
        } else {
            null
        }
        // El orden del enum es de peor a mejor: el menor es el que manda.
        return listOfNotNull(porFecha, porDistancia).minOrNull() ?: EstadoAviso.AL_DIA
    }

    /** Cuentakilómetros más alto de los registros del vehículo, pasado a `unidad` y sin decimales (como el servidor). */
    fun odometroActual(registros: List<Registro>, unidad: String): Long? =
        registros.mapNotNull { r -> r.odometro?.let { convertir(it, r.unidadDistancia, unidad) } }.maxOrNull()

    fun convertir(valor: Long, de: String, a: String): Long = when {
        de == a -> valor
        de == "mi" && a == "km" -> BigDecimal(valor).multiply(KM_POR_MILLA).setScale(0, RoundingMode.FLOOR).toLong()
        de == "km" && a == "mi" ->
            BigDecimal(valor).divide(KM_POR_MILLA, 0, RoundingMode.FLOOR).toLong()
        else -> valor
    }

    fun estado(aviso: Aviso, registrosDelVehiculo: List<Registro>, hoy: LocalDate): EstadoAviso = calcular(
        hoy,
        aviso.proximaFecha,
        aviso.antelacionDias,
        aviso.proximoOdometro,
        aviso.antelacionDistancia,
        // Como el servidor: la lectura más alta, o los km de la última vez que se hizo si son más.
        listOfNotNull(odometroActual(registrosDelVehiculo, aviso.unidadDistancia), aviso.ultimoOdometro).maxOrNull(),
    )
}
