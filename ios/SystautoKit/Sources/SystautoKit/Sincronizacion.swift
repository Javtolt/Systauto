import Foundation

/// Lo que ha pasado al sincronizar. No lanza errores: aunque falle a medias, hay que saber qué cambios ya subieron.
public struct ResultadoSincronizacion: Sendable {
    /// Cambios que ya no hay que volver a subir: los aceptados y los que el servidor rechazó por su contenido.
    public var procesados: [Cambio] = []
    /// Los rechazados, para enseñarlos.
    public var problemas: [Problema] = []
    /// Todo lo del servidor, si se pudo descargar después de subir.
    public var descarga: Copia?
    /// Por qué se paró (sin conexión, sesión caducada…), si se paró.
    public var error: ErrorAPI?
}

public enum Sincronizacion {
    /// Sube los cambios pendientes en orden y, si todos han llegado, descarga todo.
    ///
    /// - Un cambio rechazado por su contenido (400, 403, 404, 409) no se reintenta: se apunta como problema y manda
    ///   el servidor. Borrar algo que ya no existe cuenta como hecho.
    /// - Sin conexión, con la sesión caducada o con un fallo del servidor, se para y lo que falta queda para la
    ///   próxima vez, en el mismo orden.
    /// - `cuenta`: la cuenta de la copia, si se conoce. Antes de subir nada se comprueba que la sesión es de esa
    ///   misma cuenta (no basta el correo: una cuenta borrada y creada otra vez con el mismo correo es otra).
    public static func sincronizar(pendientes: [Cambio], cliente: ClienteAPI, hoy: FechaDia,
                                   cuenta: UUID? = nil) async -> ResultadoSincronizacion {
        var resultado = ResultadoSincronizacion()
        if let cuenta {
            do {
                guard try await cliente.yo().id == cuenta else {
                    resultado.error = .otraCuenta
                    return resultado
                }
            } catch {
                resultado.error = (error as? ErrorAPI) ?? .respuestaRara
                return resultado
            }
        }
        for cambio in pendientes {
            do {
                try await subir(cambio, cliente: cliente, hoy: hoy)
                resultado.procesados.append(cambio)
            } catch let error as ErrorAPI where error.esDefinitivo {
                resultado.procesados.append(cambio)
                if error == .noEncontrado, cambio.esBorrar { continue }
                if case .noValida = error {
                    // Un servidor anterior a un campo rechaza el cambio entero: se manda como lo entiende él.
                    do {
                        if let otro = try await paraServidorAntiguo(cambio, cliente: cliente, hoy: hoy) {
                            try await subir(otro, cliente: cliente, hoy: hoy)
                            if case .avisoHecho = cambio { continue }
                            resultado.problemas.append(Problema(
                                descripcion: cambio.descripcion,
                                motivo: "Tu servidor es antiguo y no guarda el tipo de vehículo: actualízalo y vuelve a elegirlo."))
                            continue
                        }
                    } catch let otro as ErrorAPI where otro.esDefinitivo {
                        // Tampoco así: el motivo es el primero.
                    } catch {
                        // Se cortó a medias: el cambio sigue en la cola para la próxima vez.
                        resultado.procesados.removeLast()
                        resultado.error = (error as? ErrorAPI) ?? .respuestaRara
                        return resultado
                    }
                }
                resultado.problemas.append(Problema(descripcion: cambio.descripcion, motivo: error.mensaje))
            } catch {
                resultado.error = (error as? ErrorAPI) ?? .respuestaRara
                return resultado
            }
        }
        do {
            resultado.descarga = try await descargar(cliente: cliente, hoy: hoy)
        } catch {
            resultado.error = (error as? ErrorAPI) ?? .respuestaRara
        }
        return resultado
    }

    /// El mismo cambio sin lo que un servidor antiguo no conoce, o `nil` si no lleva nada de eso.
    private static func paraServidorAntiguo(_ cambio: Cambio, cliente: ClienteAPI,
                                            hoy: FechaDia) async throws -> Cambio? {
        guard case .avisoHecho(let id, var hecho) = cambio else { return cambio.sinTipoDeVehiculo }
        guard let unidad = hecho.unidadDistancia else { return nil }
        // Sin la unidad, el servidor da los km por buenos en la que tenga ahora el aviso, que pudo cambiar desde que se
        // apuntó: hay que preguntársela y pasarlos a ella.
        guard let actual = try await cliente.avisos(hoy: hoy).first(where: { $0.id == id })?.unidadDistancia else {
            throw ErrorAPI.noEncontrado
        }
        hecho.odometro = hecho.odometro.map { Distancia.convertir($0, de: unidad, a: actual) }
        hecho.unidadDistancia = nil
        return .avisoHecho(id, hecho)
    }

    static func subir(_ cambio: Cambio, cliente: ClienteAPI, hoy: FechaDia) async throws {
        switch cambio {
        case .crearVehiculo(let d): _ = try await cliente.crearVehiculo(d)
        case .cambiarVehiculo(let id, let d): _ = try await cliente.cambiarVehiculo(id, d)
        case .borrarVehiculo(let id): try await cliente.borrarVehiculo(id)
        case .crearRegistro(let v, let d): _ = try await cliente.crearRegistro(vehiculo: v, d)
        case .cambiarRegistro(let id, let d): _ = try await cliente.cambiarRegistro(id, d)
        case .borrarRegistro(let id): try await cliente.borrarRegistro(id)
        case .crearAviso(let v, let d): _ = try await cliente.crearAviso(vehiculo: v, d, hoy: hoy)
        case .cambiarAviso(let id, let d): _ = try await cliente.cambiarAviso(id, d, hoy: hoy)
        case .borrarAviso(let id): try await cliente.borrarAviso(id)
        case .avisoHecho(let id, let h): _ = try await cliente.avisoHecho(id, h, hoy: hoy)
        }
    }

    /// Descarga completa. Mientras el servidor no tenga una ruta de «cambios desde» (punto 21 del traspaso), es la
    /// única forma de enterarse también de lo borrado en otro sitio. Para los vehículos de un particular son pocas
    /// peticiones.
    public static func descargar(cliente: ClienteAPI, hoy: FechaDia) async throws -> Copia {
        var copia = Copia()
        copia.cuenta = try await cliente.yo()
        copia.vehiculos = try await cliente.vehiculos()
        for v in copia.vehiculos {
            let registros = try await cliente.registros(vehiculo: v.id)
            copia.registros += registros
            if registros.contains(where: { $0.tipo == .repostaje }) {
                copia.consumos[v.id] = try await cliente.consumo(vehiculo: v.id)
            }
        }
        copia.avisos = try await cliente.avisos(hoy: hoy)
        return copia
    }
}

extension Cambio {
    var esBorrar: Bool {
        switch self {
        case .borrarVehiculo, .borrarRegistro, .borrarAviso: true
        default: false
        }
    }
}

extension Copia {
    /// Junta el resultado de una sincronización con la copia actual, que puede tener cambios hechos mientras tanto.
    public mutating func integrar(_ resultado: ResultadoSincronizacion, hoy: FechaDia, ahora: Date = Date()) {
        var restantes = pendientes
        for c in resultado.procesados {
            if let i = restantes.firstIndex(of: c) { restantes.remove(at: i) }
        }
        problemas += resultado.problemas

        guard let descarga = resultado.descarga else {
            pendientes = restantes
            recalcularAvisos(hoy: hoy)
            return
        }
        cuenta = descarga.cuenta
        vehiculos = descarga.vehiculos
        registros = descarga.registros
        avisos = descarga.avisos
        consumos = descarga.consumos
        ultimaSincronizacion = ahora
        quizaEnServidor = []
        pendientes = []
        for var c in restantes {
            // Si se cambió algo nuevo justo mientras subía, ya existe en el servidor: hay que mandarlo como cambio,
            // porque crear con un id que ya existe no toca los datos.
            switch c {
            case .crearVehiculo(var d) where vehiculo(c.objetivo) != nil:
                d.id = nil
                c = .cambiarVehiculo(c.objetivo, d)
            case .crearRegistro(_, var d) where registros.contains(where: { $0.id == c.objetivo }):
                d.id = nil
                c = .cambiarRegistro(c.objetivo, d)
            case .crearAviso(_, var d) where avisos.contains(where: { $0.id == c.objetivo }):
                d.id = nil
                c = .cambiarAviso(c.objetivo, d)
            default:
                break
            }
            aplicar(c)
            pendientes.append(c)
        }
        recalcularAvisos(hoy: hoy)
    }
}
