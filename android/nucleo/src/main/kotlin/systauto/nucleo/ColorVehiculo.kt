package systauto.nucleo

/**
 * Qué color de la paleta de seis le toca a un vehículo, igual en iPhone y Android: sin guiones, los 8 primeros
 * caracteres hexadecimales como número sin signo, módulo 6. Si el id no se puede leer así, el primero.
 */
object ColorVehiculo {
    const val COLORES = 6

    fun indice(id: String): Int {
        val hex = id.replace("-", "").lowercase().take(8)
        if (hex.isEmpty() || hex.any { it !in '0'..'9' && it !in 'a'..'f' }) return 0
        return (hex.toLong(16) % COLORES).toInt()
    }
}
