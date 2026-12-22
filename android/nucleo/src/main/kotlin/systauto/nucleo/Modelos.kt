package systauto.nucleo

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate

// Lo que devuelve y recibe la API del servidor (`servidor/src/*.rs`), con los mismos nombres de campo.
// Dinero en céntimos enteros con su moneda, cantidades repostadas en milésimas con su unidad y distancias con su
// unidad al lado: nunca coma flotante para importes.

/** JSON de la API: tolera campos nuevos del servidor y no manda los `null` (el servidor los toma como «sin dato»). */
val JsonApi = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
}

/** Fecha de calendario (`AAAA-MM-DD`), sin hora: la del usuario. */
object FechaSerializer : KSerializer<LocalDate> {
    override val descriptor = PrimitiveSerialDescriptor("Fecha", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: LocalDate) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): LocalDate = LocalDate.parse(decoder.decodeString())
}

/** Marca de tiempo exacta, en UTC (ISO 8601). */
object InstanteSerializer : KSerializer<Instant> {
    override val descriptor = PrimitiveSerialDescriptor("Instante", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: Instant) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): Instant = Instant.parse(decoder.decodeString())
}

typealias Fecha = @Serializable(with = FechaSerializer::class) LocalDate
typealias Instante = @Serializable(with = InstanteSerializer::class) Instant

@Serializable
data class Credenciales(val email: String, val contrasena: String)

@Serializable
data class NuevaSesion(val token: String, @SerialName("caduca_en") val caducaEn: Instante)

@Serializable
data class Cuenta(
    val id: String,
    val email: String,
    @SerialName("es_admin") val esAdmin: Boolean = false,
    val idioma: String = "es",
    val moneda: String = "EUR",
    @SerialName("unidad_distancia") val unidadDistancia: String = "km",
)

@Serializable
data class Vehiculo(
    val id: String,
    val nombre: String,
    /** Uno de `TiposVehiculo`, o `null` si no se ha indicado (o lo guarda un servidor anterior a este campo). */
    val tipo: String? = null,
    val marca: String? = null,
    val modelo: String? = null,
    val anio: Int? = null,
    val combustible: String? = null,
    @SerialName("unidad_distancia") val unidadDistancia: String = "km",
    val matricula: String? = null,
    val bastidor: String? = null,
    val permiso: String = "propietario",
    /**
     * Foto opcional: ruta RELATIVA y firmada («api/archivos/…?caduca=…&firma=…») que caduca a los 15 minutos; se
     * une a la dirección del servidor. `fotoCambiadaEn` cambia con cada foto nueva y sirve para la caché del móvil.
     */
    @SerialName("foto_url") val fotoUrl: String? = null,
    @SerialName("foto_cambiada_en") val fotoCambiadaEn: String? = null,
) {
    val puedeEditar get() = permiso == "propietario" || permiso == "edicion"
    val esPropietario get() = permiso == "propietario"
}

@Serializable
data class DatosVehiculo(
    val id: String? = null,
    val nombre: String,
    /** Uno de `TiposVehiculo`, o `null` si no se ha indicado (o lo guarda un servidor anterior a este campo). */
    val tipo: String? = null,
    val marca: String? = null,
    val modelo: String? = null,
    val anio: Int? = null,
    val combustible: String? = null,
    @SerialName("unidad_distancia") val unidadDistancia: String? = null,
    val matricula: String? = null,
    val bastidor: String? = null,
)

object TiposVehiculo {
    const val COCHE = "coche"
    const val MOTO = "moto"
    const val FURGONETA = "furgoneta"
    const val CAMION = "camion"
    const val BICICLETA = "bicicleta"
    const val PATINETE = "patinete"
    val todos = listOf(COCHE, MOTO, FURGONETA, CAMION, BICICLETA, PATINETE)

    /** Una bici o un patinete no repostan: ni consumo ni botón de repostaje. */
    fun reposta(tipo: String?) = tipo != BICICLETA && tipo != PATINETE
}

object TiposRegistro {
    const val MANTENIMIENTO = "mantenimiento"
    const val REPARACION = "reparacion"
    const val REPOSTAJE = "repostaje"
    const val GASTO = "gasto"
    const val LECTURA = "lectura"
    val todos = listOf(REPOSTAJE, MANTENIMIENTO, REPARACION, GASTO, LECTURA)
}

@Serializable
data class Registro(
    val id: String,
    @SerialName("vehiculo_id") val vehiculoId: String,
    val tipo: String,
    val fecha: Fecha,
    val titulo: String? = null,
    val proveedor: String? = null,
    val notas: String? = null,
    val odometro: Long? = null,
    @SerialName("unidad_distancia") val unidadDistancia: String = "km",
    @SerialName("importe_centimos") val importeCentimos: Long? = null,
    val moneda: String? = null,
    @SerialName("cantidad_milesimas") val cantidadMilesimas: Long? = null,
    @SerialName("unidad_cantidad") val unidadCantidad: String? = null,
    @SerialName("deposito_lleno") val depositoLleno: Boolean? = null,
    @SerialName("creado_en") val creadoEn: Instante? = null,
)

@Serializable
data class DatosRegistro(
    val id: String? = null,
    val tipo: String,
    val fecha: Fecha,
    val titulo: String? = null,
    val proveedor: String? = null,
    val notas: String? = null,
    val odometro: Long? = null,
    @SerialName("unidad_distancia") val unidadDistancia: String? = null,
    @SerialName("importe_centimos") val importeCentimos: Long? = null,
    val moneda: String? = null,
    @SerialName("cantidad_milesimas") val cantidadMilesimas: Long? = null,
    @SerialName("unidad_cantidad") val unidadCantidad: String? = null,
    @SerialName("deposito_lleno") val depositoLleno: Boolean? = null,
)

object TiposAviso {
    val todos = listOf("mantenimiento", "itv", "seguro", "impuesto", "otro")
}

@Serializable
enum class EstadoAviso {
    @SerialName("vencido") VENCIDO,
    @SerialName("pronto") PRONTO,
    @SerialName("al_dia") AL_DIA,
}

@Serializable
data class Aviso(
    val id: String,
    @SerialName("vehiculo_id") val vehiculoId: String,
    val tipo: String,
    val titulo: String,
    val notas: String? = null,
    @SerialName("proxima_fecha") val proximaFecha: Fecha? = null,
    @SerialName("proximo_odometro") val proximoOdometro: Long? = null,
    @SerialName("cada_meses") val cadaMeses: Int? = null,
    @SerialName("cada_distancia") val cadaDistancia: Long? = null,
    @SerialName("unidad_distancia") val unidadDistancia: String = "km",
    @SerialName("antelacion_dias") val antelacionDias: Int = 30,
    @SerialName("antelacion_distancia") val antelacionDistancia: Long = 1000,
    @SerialName("ultima_fecha") val ultimaFecha: Fecha? = null,
    @SerialName("ultimo_odometro") val ultimoOdometro: Long? = null,
) {
    val seRepite get() = cadaMeses != null || cadaDistancia != null
}

@Serializable
data class DatosAviso(
    val id: String? = null,
    val tipo: String,
    val titulo: String,
    val notas: String? = null,
    @SerialName("proxima_fecha") val proximaFecha: Fecha? = null,
    @SerialName("proximo_odometro") val proximoOdometro: Long? = null,
    @SerialName("cada_meses") val cadaMeses: Int? = null,
    @SerialName("cada_distancia") val cadaDistancia: Long? = null,
    @SerialName("unidad_distancia") val unidadDistancia: String? = null,
    @SerialName("antelacion_dias") val antelacionDias: Int? = null,
    @SerialName("antelacion_distancia") val antelacionDistancia: Long? = null,
)

/**
 * «Hecho» de un aviso. `unidadDistancia` es la unidad en que se escribió `odometro`: si alguien cambia la del aviso
 * antes de sincronizar, el servidor la pasa a la nueva en vez de leer km como millas.
 */
@Serializable
data class Hecho(
    val fecha: Fecha,
    val odometro: Long? = null,
    @SerialName("unidad_distancia") val unidadDistancia: String? = null,
)

/** Consumo de lleno a lleno, calculado en el servidor (`servidor/src/consumo.rs`). Son medidas, no dinero. */
@Serializable
data class Consumo(val tramos: List<Tramo> = emptyList(), val medias: List<Media> = emptyList())

@Serializable
data class Tramo(
    @SerialName("desde_fecha") val desdeFecha: Fecha,
    @SerialName("hasta_fecha") val hastaFecha: Fecha,
    @SerialName("distancia_km") val distanciaKm: Double,
    val cantidad: Double,
    val unidad: String,
    @SerialName("por_100km") val por100km: Double,
)

@Serializable
data class Media(
    val unidad: String,
    @SerialName("distancia_km") val distanciaKm: Double,
    val cantidad: Double,
    @SerialName("por_100km") val por100km: Double,
)
