package systauto.nucleo

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Copia de los datos de la cuenta, tal como los dio el servidor la última vez (o con los cambios pendientes encima). */
@Serializable
data class Copia(
    val cuenta: Cuenta? = null,
    val vehiculos: List<Vehiculo> = emptyList(),
    val registros: List<Registro> = emptyList(),
    val avisos: List<Aviso> = emptyList(),
    /** Consumo de cada vehículo (por id), calculado por el servidor en la última sincronización. */
    val consumos: Map<String, Consumo> = emptyMap(),
) {
    fun vehiculo(id: String) = vehiculos.firstOrNull { it.id == id }

    /** Registros de un vehículo, del más nuevo al más viejo (como los ordena el servidor). */
    fun registrosDe(vehiculoId: String) = registros.filter { it.vehiculoId == vehiculoId }
        .sortedWith(
            compareByDescending<Registro> { it.fecha }
                // El mismo día, por km de verdad: 6.300 mi son más que 10.000 km.
                .thenByDescending { r -> r.odometro?.let { EstadoAvisos.convertir(it, r.unidadDistancia, "km") } ?: -1 },
        )

    fun avisosDe(vehiculoId: String) = avisos.filter { it.vehiculoId == vehiculoId }

    /** Último repostaje con el depósito lleno y km apuntados: de ahí parte el trip. */
    fun ultimoLleno(vehiculoId: String) = registrosDe(vehiculoId)
        .firstOrNull { it.tipo == TiposRegistro.REPOSTAJE && it.depositoLleno == true && it.odometro != null }

    /** Km más altos apuntados (en la unidad del vehículo). */
    fun kmActuales(vehiculoId: String): Long? {
        val v = vehiculo(vehiculoId) ?: return null
        return EstadoAvisos.odometroActual(registrosDe(vehiculoId), v.unidadDistancia)
    }

    /** Los km con que se cuenta un aviso, en su unidad: la lectura más alta de los registros o la de la última vez. */
    fun kmDelAviso(aviso: Aviso): Long? =
        listOfNotNull(EstadoAvisos.odometroActual(registrosDe(aviso.vehiculoId), aviso.unidadDistancia), aviso.ultimoOdometro)
            .maxOrNull()
}

/** Método, ruta (relativa a la dirección del servidor) y cuerpo JSON de una petición. */
data class Peticion(val metodo: String, val ruta: String, val cuerpo: String?)

/**
 * Un cambio hecho en el móvil que aún no ha llegado al servidor. Se guarda en una cola, en orden, y se manda al
 * sincronizar; mientras tanto se aplica encima de la copia del servidor para que la pantalla ya lo enseñe.
 *
 * Todos se pueden repetir sin efectos de más, porque la respuesta se puede perder después de que el servidor lo
 * haya guardado: crear lleva el id puesto por el móvil (el servidor no duplica), cambiar manda el registro entero
 * (gana el último cambio), borrar algo que ya no está se da por hecho y «marcar como hecho» calcula el siguiente a
 * partir de la fecha y los km que se mandan (no del aviso anterior), así que repetirlo da lo mismo.
 */
@Serializable
sealed class Cambio {
    abstract val descripcion: String
    abstract fun peticion(): Peticion
    abstract fun aplicar(c: Copia): Copia

    @Serializable
    @SerialName("crear_vehiculo")
    data class CrearVehiculo(val datos: DatosVehiculo) : Cambio() {
        init { require(datos.id != null) { "el móvil pone el id al crear" } }
        override val descripcion get() = "el vehículo «${datos.nombre}»"
        override fun peticion() = Peticion("POST", "api/vehiculos", JsonApi.encodeToString(datos))
        override fun aplicar(c: Copia): Copia {
            if (c.vehiculo(datos.id!!) != null) return c
            val v = vehiculoDe(datos.id, datos, "propietario")
            return c.copy(vehiculos = (c.vehiculos + v).sortedWith(compareBy({ it.nombre }, { it.id })))
        }
    }

    @Serializable
    @SerialName("cambiar_vehiculo")
    data class CambiarVehiculo(val vehiculoId: String, val datos: DatosVehiculo) : Cambio() {
        override val descripcion get() = "el vehículo «${datos.nombre}»"
        override fun peticion() = Peticion("PUT", "api/vehiculos/$vehiculoId", JsonApi.encodeToString(datos))
        override fun aplicar(c: Copia) = c.copy(
            vehiculos = c.vehiculos.map {
                // La foto no va en los datos del vehículo: cambiar el nombre no la quita.
                // Sin tipo se queda el que tenía, como en el servidor.
                if (it.id == vehiculoId) {
                    vehiculoDe(vehiculoId, datos.copy(tipo = datos.tipo ?: it.tipo), it.permiso)
                        .copy(fotoUrl = it.fotoUrl, fotoCambiadaEn = it.fotoCambiadaEn)
                } else {
                    it
                }
            },
        )
    }

    @Serializable
    @SerialName("borrar_vehiculo")
    data class BorrarVehiculo(val vehiculoId: String, val nombre: String) : Cambio() {
        override val descripcion get() = "borrar el vehículo «$nombre»"
        override fun peticion() = Peticion("DELETE", "api/vehiculos/$vehiculoId", null)
        override fun aplicar(c: Copia) = c.copy(
            vehiculos = c.vehiculos.filterNot { it.id == vehiculoId },
            registros = c.registros.filterNot { it.vehiculoId == vehiculoId },
            avisos = c.avisos.filterNot { it.vehiculoId == vehiculoId },
            consumos = c.consumos - vehiculoId,
        )
    }

    @Serializable
    @SerialName("crear_registro")
    data class CrearRegistro(val vehiculoId: String, val datos: DatosRegistro) : Cambio() {
        init { require(datos.id != null) { "el móvil pone el id al crear" } }
        override val descripcion get() = "el registro del ${datos.fecha}"
        override fun peticion() =
            Peticion("POST", "api/vehiculos/$vehiculoId/registros", JsonApi.encodeToString(datos))
        override fun aplicar(c: Copia): Copia {
            val v = c.vehiculo(vehiculoId) ?: return c
            if (c.registros.any { it.id == datos.id }) return c
            return c.copy(registros = c.registros + registroDe(datos.id!!, v, datos, c.cuenta))
        }
    }

    @Serializable
    @SerialName("cambiar_registro")
    data class CambiarRegistro(val registroId: String, val datos: DatosRegistro) : Cambio() {
        override val descripcion get() = "el registro del ${datos.fecha}"
        override fun peticion() = Peticion("PUT", "api/registros/$registroId", JsonApi.encodeToString(datos))
        override fun aplicar(c: Copia) = c.copy(
            registros = c.registros.map { r ->
                val v = c.vehiculo(r.vehiculoId)
                if (r.id == registroId && v != null) registroDe(r.id, v, datos, c.cuenta).copy(creadoEn = r.creadoEn) else r
            },
        )
    }

    @Serializable
    @SerialName("borrar_registro")
    data class BorrarRegistro(val registroId: String, val fecha: Fecha) : Cambio() {
        override val descripcion get() = "borrar el registro del $fecha"
        override fun peticion() = Peticion("DELETE", "api/registros/$registroId", null)
        override fun aplicar(c: Copia) = c.copy(registros = c.registros.filterNot { it.id == registroId })
    }

    @Serializable
    @SerialName("crear_aviso")
    data class CrearAviso(val vehiculoId: String, val datos: DatosAviso) : Cambio() {
        init { require(datos.id != null) { "el móvil pone el id al crear" } }
        override val descripcion get() = "el aviso «${datos.titulo}»"
        override fun peticion() = Peticion("POST", "api/vehiculos/$vehiculoId/avisos", JsonApi.encodeToString(datos))
        override fun aplicar(c: Copia): Copia {
            val v = c.vehiculo(vehiculoId) ?: return c
            if (c.avisos.any { it.id == datos.id }) return c
            return c.copy(avisos = c.avisos + avisoDe(datos.id!!, v, datos, null))
        }
    }

    @Serializable
    @SerialName("cambiar_aviso")
    data class CambiarAviso(val avisoId: String, val datos: DatosAviso) : Cambio() {
        override val descripcion get() = "el aviso «${datos.titulo}»"
        override fun peticion() = Peticion("PUT", "api/avisos/$avisoId", JsonApi.encodeToString(datos))
        override fun aplicar(c: Copia) = c.copy(
            avisos = c.avisos.map { a ->
                val v = c.vehiculo(a.vehiculoId)
                if (a.id == avisoId && v != null) avisoDe(a.id, v, datos, a) else a
            },
        )
    }

    @Serializable
    @SerialName("borrar_aviso")
    data class BorrarAviso(val avisoId: String, val titulo: String) : Cambio() {
        override val descripcion get() = "borrar el aviso «$titulo»"
        override fun peticion() = Peticion("DELETE", "api/avisos/$avisoId", null)
        override fun aplicar(c: Copia) = c.copy(avisos = c.avisos.filterNot { it.id == avisoId })
    }

    @Serializable
    @SerialName("marcar_hecho")
    data class MarcarHecho(val avisoId: String, val titulo: String, val hecho: Hecho) : Cambio() {
        override val descripcion get() = "marcar como hecho «$titulo»"
        override fun peticion() = Peticion("POST", "api/avisos/$avisoId/hecho", JsonApi.encodeToString(hecho))

        /** Lo mismo que hace el servidor: el siguiente cuenta desde esta vez, con la repetición del aviso. */
        override fun aplicar(c: Copia) = c.copy(
            avisos = c.avisos.map { a ->
                if (a.id != avisoId || !a.seRepite || (a.cadaDistancia != null && hecho.odometro == null)) {
                    a
                } else {
                    // En la unidad del aviso, como hace el servidor.
                    val km = hecho.odometro?.let { EstadoAvisos.convertir(it, hecho.unidadDistancia ?: a.unidadDistancia, a.unidadDistancia) }
                    a.copy(
                        ultimaFecha = hecho.fecha,
                        ultimoOdometro = km,
                        proximaFecha = a.cadaMeses?.let { hecho.fecha.plusMonths(it.toLong()) },
                        proximoOdometro = a.cadaDistancia?.let { km!! + it },
                    )
                }
            },
        )
    }

    /**
     * El mismo cambio sin el tipo de vehículo, si lo lleva: un servidor anterior a ese campo rechaza el cambio entero
     * (422) y sin esto se perdería también el nombre, la matrícula…
     */
    fun sinTipoDeVehiculo(): Cambio? = when {
        this is CrearVehiculo && datos.tipo != null -> copy(datos = datos.copy(tipo = null))
        this is CambiarVehiculo && datos.tipo != null -> copy(datos = datos.copy(tipo = null))
        else -> null
    }

    val esBorrado get() = this is BorrarVehiculo || this is BorrarRegistro || this is BorrarAviso
}

// Cómo quedaría cada cosa en el servidor, con los mismos valores por defecto que pone él.

private fun vehiculoDe(id: String, d: DatosVehiculo, permiso: String) = Vehiculo(
    id = id,
    nombre = d.nombre.trim(),
    tipo = d.tipo,
    marca = d.marca,
    modelo = d.modelo,
    anio = d.anio,
    combustible = d.combustible,
    unidadDistancia = d.unidadDistancia ?: "km",
    matricula = d.matricula?.uppercase(),
    bastidor = d.bastidor?.uppercase(),
    permiso = permiso,
)

private fun registroDe(id: String, v: Vehiculo, d: DatosRegistro, cuenta: Cuenta?) = Registro(
    id = id,
    vehiculoId = v.id,
    tipo = d.tipo,
    fecha = d.fecha,
    titulo = d.titulo,
    proveedor = d.proveedor,
    notas = d.notas,
    odometro = d.odometro,
    unidadDistancia = d.unidadDistancia ?: v.unidadDistancia,
    importeCentimos = d.importeCentimos,
    moneda = if (d.importeCentimos != null) d.moneda ?: cuenta?.moneda ?: "EUR" else null,
    cantidadMilesimas = d.cantidadMilesimas,
    unidadCantidad = d.unidadCantidad,
    depositoLleno = d.depositoLleno,
)

private fun avisoDe(id: String, v: Vehiculo, d: DatosAviso, antes: Aviso?) = Aviso(
    id = id,
    vehiculoId = v.id,
    tipo = d.tipo,
    titulo = d.titulo.trim(),
    notas = d.notas,
    proximaFecha = d.proximaFecha,
    proximoOdometro = d.proximoOdometro,
    cadaMeses = d.cadaMeses,
    cadaDistancia = d.cadaDistancia,
    unidadDistancia = d.unidadDistancia ?: v.unidadDistancia,
    antelacionDias = d.antelacionDias ?: 30,
    antelacionDistancia = d.antelacionDistancia ?: 1000,
    ultimaFecha = antes?.ultimaFecha,
    ultimoOdometro = antes?.ultimoOdometro,
)
