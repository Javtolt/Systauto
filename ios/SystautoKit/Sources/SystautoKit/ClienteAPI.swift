import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

/// Error de la API, con el texto corto que manda el servidor (`{"error": "..."}`).
public enum ErrorAPI: Error, Equatable, Sendable {
    /// No se llega al servidor (sin red, fuera de casa sin Tailscale, servidor apagado).
    case sinConexion
    /// 401: sesión caducada o cerrada, o credenciales incorrectas.
    case noAutenticado(String)
    /// 400
    case noValida(String)
    /// 403
    case prohibido(String)
    /// 404: no existe o no es tuyo.
    case noEncontrado
    /// 409
    case conflicto(String)
    /// 429: demasiados intentos fallidos con la contraseña; hay que esperar.
    case demasiadosIntentos
    /// 5xx u otra respuesta inesperada.
    case servidor(Int)
    /// La respuesta no se entiende (otra versión del servidor, o no es un servidor de Systauto).
    case respuestaRara
    /// La sesión es de otra cuenta que la de la copia guardada: no se sube nada de esa copia.
    case otraCuenta

    /// Si el cambio que la provocó no se arreglará repitiéndolo: el servidor lo ha rechazado por su contenido.
    public var esDefinitivo: Bool {
        switch self {
        case .noValida, .prohibido, .noEncontrado, .conflicto: true
        default: false
        }
    }

    public var mensaje: String {
        switch self {
        case .sinConexion: "No se puede conectar con el servidor."
        case .noAutenticado(let t), .noValida(let t), .prohibido(let t), .conflicto(let t): t.prefix(1).uppercased() + t.dropFirst()
        case .noEncontrado: "Ya no existe o no tienes acceso."
        case .demasiadosIntentos: "Demasiados intentos fallidos. Prueba dentro de un rato."
        case .servidor(let codigo): "El servidor ha fallado (\(codigo))."
        case .respuestaRara: "El servidor ha respondido algo que la app no entiende."
        case .otraCuenta: "La sesión es de otra cuenta. Vuelve a entrar."
        }
    }
}

/// Quien hace las peticiones HTTP. En la app es `URLSession`; en las pruebas, uno falso.
public protocol Transporte: Sendable {
    func enviar(_ peticion: URLRequest) async throws -> (Data, HTTPURLResponse)
}

public struct TransporteURLSession: Transporte {
    let sesion: URLSession

    public init(sesion: URLSession? = nil) {
        self.sesion = sesion ?? Self.compartida
    }

    /// Una sola sesión para toda la app. Una `URLSession` con delegado vive (y retiene al delegado) hasta que se
    /// invalida: crear una por cliente, como antes, dejaba una suelta en cada petición.
    static let compartida: URLSession = {
        let config = URLSessionConfiguration.ephemeral
        // Tiempos cortos: fuera de casa, mejor saberlo pronto y seguir con la copia local.
        config.timeoutIntervalForRequest = 15
        config.timeoutIntervalForResource = 60
        #if !canImport(FoundationNetworking)
        config.waitsForConnectivity = false
        #endif
        config.urlCache = nil
        config.httpCookieStorage = nil
        return URLSession(configuration: config, delegate: SinRedirecciones(), delegateQueue: nil)
    }()

    public func enviar(_ peticion: URLRequest) async throws -> (Data, HTTPURLResponse) {
        try await withCheckedThrowingContinuation { continuacion in
            sesion.dataTask(with: peticion) { datos, respuesta, error in
                if let error {
                    continuacion.resume(throwing: error)
                } else if let http = respuesta as? HTTPURLResponse {
                    continuacion.resume(returning: (datos ?? Data(), http))
                } else {
                    continuacion.resume(throwing: ErrorAPI.respuestaRara)
                }
            }.resume()
        }
    }
}

/// La API nunca redirige. Seguir una redirección podría mandar la sesión o los datos a otro sitio (o por HTTP), así
/// que no se sigue ninguna: la respuesta 3xx llega tal cual y cuenta como fallo del servidor.
final class SinRedirecciones: NSObject, URLSessionTaskDelegate, Sendable {
    func urlSession(_ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
                    newRequest request: URLRequest, completionHandler: @escaping @Sendable (URLRequest?) -> Void) {
        completionHandler(nil)
    }
}

/// Cliente de la API de Systauto. Cada método es una ruta de `servidor/src/lib.rs`.
public struct ClienteAPI: Sendable {
    public let servidor: URL
    public var token: String?
    let transporte: Transporte

    public init(servidor: URL, token: String? = nil, transporte: Transporte = TransporteURLSession()) {
        self.servidor = servidor
        self.token = token
        self.transporte = transporte
    }

    // MARK: Cuenta

    /// Comprueba que la dirección es un servidor de Systauto que responde.
    public func salud() async throws {
        let _: Vacio = try await pedir("GET", "health", sinApi: true)
    }

    public func iniciarSesion(email: String, contrasena: String) async throws -> NuevaSesion {
        struct Credenciales: Encodable { let email: String; let contrasena: String }
        return try await pedir("POST", "sesiones", cuerpo: Credenciales(email: email, contrasena: contrasena))
    }

    /// Cambia el código del QR de la web por una sesión. Gastado o caducado responde `noValida`.
    public func canjear(codigo: String) async throws -> NuevaSesion {
        struct Canje: Encodable { let codigo: String }
        return try await pedir("POST", "vinculos/canjear", cuerpo: Canje(codigo: codigo))
    }

    public func cerrarSesion() async throws {
        let _: Vacio = try await pedir("DELETE", "sesiones/actual")
    }

    public func yo() async throws -> Cuenta {
        try await pedir("GET", "yo")
    }

    /// Borra la cuenta en el servidor, con todos sus vehículos y lo que cuelga de ellos. Pide la contraseña otra vez:
    /// si no es la buena responde `prohibido`, y tras varios fallos, `demasiadosIntentos`. No se puede deshacer.
    public func borrarCuenta(contrasena: String) async throws {
        struct Confirmacion: Encodable { let contrasena: String }
        let _: Vacio = try await pedir("DELETE", "yo", cuerpo: Confirmacion(contrasena: contrasena))
    }

    // MARK: Vehículos

    public func vehiculos() async throws -> [Vehiculo] {
        try await pedir("GET", "vehiculos")
    }

    /// Con `datos.id` puesto, repetir la petición no duplica (el servidor responde con el que ya existe).
    public func crearVehiculo(_ datos: DatosVehiculo) async throws -> Vehiculo {
        try await pedir("POST", "vehiculos", cuerpo: datos)
    }

    public func cambiarVehiculo(_ id: UUID, _ datos: DatosVehiculo) async throws -> Vehiculo {
        try await pedir("PUT", "vehiculos/\(id.uuidString.lowercased())", cuerpo: datos)
    }

    public func borrarVehiculo(_ id: UUID) async throws {
        let _: Vacio = try await pedir("DELETE", "vehiculos/\(id.uuidString.lowercased())")
    }

    // MARK: Registros

    public func registros(vehiculo: UUID) async throws -> [Registro] {
        try await pedir("GET", "vehiculos/\(vehiculo.uuidString.lowercased())/registros")
    }

    public func crearRegistro(vehiculo: UUID, _ datos: DatosRegistro) async throws -> Registro {
        try await pedir("POST", "vehiculos/\(vehiculo.uuidString.lowercased())/registros", cuerpo: datos)
    }

    public func cambiarRegistro(_ id: UUID, _ datos: DatosRegistro) async throws -> Registro {
        try await pedir("PUT", "registros/\(id.uuidString.lowercased())", cuerpo: datos)
    }

    public func borrarRegistro(_ id: UUID) async throws {
        let _: Vacio = try await pedir("DELETE", "registros/\(id.uuidString.lowercased())")
    }

    public func consumo(vehiculo: UUID) async throws -> Consumo {
        try await pedir("GET", "vehiculos/\(vehiculo.uuidString.lowercased())/consumo")
    }

    // MARK: Avisos (siempre con la fecha local del usuario, para que el estado sea el de su día)

    public func avisos(hoy: FechaDia) async throws -> [Aviso] {
        try await pedir("GET", "avisos", hoy: hoy)
    }

    public func crearAviso(vehiculo: UUID, _ datos: DatosAviso, hoy: FechaDia) async throws -> Aviso {
        try await pedir("POST", "vehiculos/\(vehiculo.uuidString.lowercased())/avisos", hoy: hoy, cuerpo: datos)
    }

    public func cambiarAviso(_ id: UUID, _ datos: DatosAviso, hoy: FechaDia) async throws -> Aviso {
        try await pedir("PUT", "avisos/\(id.uuidString.lowercased())", hoy: hoy, cuerpo: datos)
    }

    public func borrarAviso(_ id: UUID) async throws {
        let _: Vacio = try await pedir("DELETE", "avisos/\(id.uuidString.lowercased())")
    }

    public func avisoHecho(_ id: UUID, _ hecho: Hecho, hoy: FechaDia) async throws -> Aviso {
        try await pedir("POST", "avisos/\(id.uuidString.lowercased())/hecho", hoy: hoy, cuerpo: hecho)
    }

    // MARK: Foto del vehículo

    /// `PUT /api/vehiculos/{id}/foto` con la imagen en JPEG. Devuelve el vehículo con su `fotoUrl` nueva.
    public func ponerFoto(_ id: UUID, jpeg: Data) async throws -> Vehiculo {
        try await pedir("PUT", "vehiculos/\(id.uuidString.lowercased())/foto", datos: jpeg, tipo: "image/jpeg")
    }

    /// `DELETE /api/vehiculos/{id}/foto`. Quitarla dos veces no es un error.
    public func quitarFoto(_ id: UUID) async throws {
        let _: Vacio = try await pedir("DELETE", "vehiculos/\(id.uuidString.lowercased())/foto")
    }

    /// Dirección completa de una ruta de archivo que da el servidor (`fotoUrl`). Solo admite `api/archivos/...` del
    /// propio servidor: una ruta con esquema, `..` o que apunte a otro sitio da `nil`.
    public func urlArchivo(_ ruta: String) -> URL? {
        guard ruta.hasPrefix("api/archivos/"), !ruta.contains(".."), !ruta.contains("://"), !ruta.contains("#"),
              !ruta.contains("\\") else { return nil }
        let base = servidor.absoluteString.hasSuffix("/") ? servidor.absoluteString : servidor.absoluteString + "/"
        guard let url = URL(string: base + ruta), url.host == servidor.host, url.scheme == servidor.scheme,
              url.port == servidor.port else { return nil }
        return url
    }

    /// Descarga un archivo con su ruta firmada. No manda la sesión: la firma es el permiso.
    public func descargarArchivo(_ ruta: String) async throws -> Data {
        guard let url = urlArchivo(ruta) else { throw ErrorAPI.respuestaRara }
        let datos: Data
        let respuesta: HTTPURLResponse
        do {
            (datos, respuesta) = try await transporte.enviar(URLRequest(url: url))
        } catch {
            throw ErrorAPI.sinConexion
        }
        switch respuesta.statusCode {
        case 200..<300: return datos
        case 403: throw ErrorAPI.prohibido(Self.texto(datos))
        case 404: throw ErrorAPI.noEncontrado
        default: throw ErrorAPI.servidor(respuesta.statusCode)
        }
    }

    // MARK: Petición

    struct Vacio: Decodable {}
    private struct SinCuerpo: Encodable {}

    private func pedir<R: Decodable>(_ metodo: String, _ ruta: String, hoy: FechaDia? = nil,
                                     sinApi: Bool = false) async throws -> R {
        try await pedir(metodo, ruta, hoy: hoy, sinApi: sinApi, cuerpo: Optional<SinCuerpo>.none)
    }

    private func pedir<C: Encodable, R: Decodable>(_ metodo: String, _ ruta: String, hoy: FechaDia? = nil,
                                                   sinApi: Bool = false, cuerpo: C?) async throws -> R {
        let json = try cuerpo.map { try JSON.codificador.encode($0) }
        return try await pedir(metodo, ruta, hoy: hoy, sinApi: sinApi, datos: json, tipo: "application/json")
    }

    private func pedir<R: Decodable>(_ metodo: String, _ ruta: String, hoy: FechaDia? = nil, sinApi: Bool = false,
                                     datos cuerpo: Data?, tipo: String) async throws -> R {
        var url = servidor.appendingPathComponent(sinApi ? ruta : "api/" + ruta)
        if let hoy, var partes = URLComponents(url: url, resolvingAgainstBaseURL: false) {
            partes.queryItems = [URLQueryItem(name: "hoy", value: hoy.texto)]
            url = partes.url ?? url
        }
        var peticion = URLRequest(url: url)
        peticion.httpMethod = metodo
        peticion.setValue("application/json", forHTTPHeaderField: "Accept")
        if let token {
            peticion.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        if let cuerpo {
            peticion.setValue(tipo, forHTTPHeaderField: "Content-Type")
            peticion.httpBody = cuerpo
        }

        let datos: Data
        let respuesta: HTTPURLResponse
        do {
            (datos, respuesta) = try await transporte.enviar(peticion)
        } catch let error as ErrorAPI {
            throw error
        } catch {
            throw ErrorAPI.sinConexion
        }

        switch respuesta.statusCode {
        case 200..<300:
            if R.self == Vacio.self { return Vacio() as! R }
            do {
                return try JSON.decodificador.decode(R.self, from: datos)
            } catch {
                throw ErrorAPI.respuestaRara
            }
        case 400: throw ErrorAPI.noValida(Self.texto(datos))
        case 401: throw ErrorAPI.noAutenticado(Self.texto(datos))
        case 403: throw ErrorAPI.prohibido(Self.texto(datos))
        case 404: throw ErrorAPI.noEncontrado
        case 409: throw ErrorAPI.conflicto(Self.texto(datos))
        case 429: throw ErrorAPI.demasiadosIntentos
        // 422: el servidor (Axum) no ha podido leer el cuerpo. Es definitivo, igual que un 400.
        case 422: throw ErrorAPI.noValida(Self.texto(datos))
        default: throw ErrorAPI.servidor(respuesta.statusCode)
        }
    }

    private static func texto(_ datos: Data) -> String {
        struct Cuerpo: Decodable { let error: String }
        return (try? JSONDecoder().decode(Cuerpo.self, from: datos))?.error ?? "error"
    }
}

/// Dirección del servidor que escribe el usuario: siempre HTTPS (iPhone bloquea HTTP), sin usuario ni contraseña
/// en la dirección y sin parámetros. Admite una ruta (servidor detrás de un proxy en `/systauto`).
public enum DireccionServidor {
    public enum Problema: Error, Equatable {
        case vacia, noValida, sinHTTPS
    }

    public static func normalizar(_ texto: String) throws(Problema) -> URL {
        var t = texto.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !t.isEmpty else { throw .vacia }
        if !t.contains("://") { t = "https://" + t }
        while t.hasSuffix("/") { t.removeLast() }
        guard let partes = URLComponents(string: t), let esquema = partes.scheme?.lowercased(),
              let host = partes.host, !host.isEmpty,
              partes.user == nil, partes.password == nil, partes.query == nil, partes.fragment == nil
        else { throw .noValida }
        guard esquema == "https" else { throw .sinHTTPS }
        guard let url = partes.url else { throw .noValida }
        return url
    }
}
