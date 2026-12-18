import Foundation
import Combine
import SystautoKit

/// Estado de la app: la sesión, la copia local y la sincronización. Todas las pantallas leen de aquí y todo cambio
/// pasa por `hacer(_:)`, que lo aplica al momento y lo deja pendiente de subir.
@MainActor
final class Libreta: ObservableObject {
    @Published private(set) var copia = Copia()
    @Published private(set) var servidor: URL?
    @Published private(set) var email: String?
    @Published private(set) var sincronizando = false
    /// Último motivo por el que no se pudo sincronizar (sin conexión, sesión caducada…).
    @Published private(set) var aviso: String?
    /// La sesión ha caducado o se cerró en otro sitio: hay que volver a entrar (los datos y los cambios se quedan).
    @Published private(set) var hayQueEntrar = false

    private var token: String?
    private var repetirSincronizacion = false
    private let almacen: AlmacenCopia?
    private let preferencias = UserDefaults.standard

    var conectado: Bool { servidor != nil && token != nil }

    init() {
        almacen = try? AlmacenCopia.predeterminado()
        servidor = preferencias.string(forKey: "servidor").flatMap(URL.init(string:))
        email = preferencias.string(forKey: "email")
        token = Llavero.leer()
        if let servidor, let email, let guardada = almacen?.leer(dueno: Copia.dueno(servidor: servidor, email: email)) {
            copia = guardada
            copia.recalcularAvisos(hoy: .hoy())
        }
        if servidor != nil, token == nil { hayQueEntrar = true }
    }

    private var cliente: ClienteAPI? {
        guard let servidor, let token else { return nil }
        return ClienteAPI(servidor: servidor, token: token)
    }

    // MARK: Sesión

    /// Comprueba el servidor, inicia sesión y descarga todo. Si es otro servidor u otra cuenta, empieza de cero.
    func entrar(direccion: String, email: String, contrasena: String) async throws {
        let url: URL
        do {
            url = try DireccionServidor.normalizar(direccion)
        } catch DireccionServidor.Problema.sinHTTPS {
            throw MensajeError("El iPhone solo se conecta por HTTPS. Con Tailscale, activa HTTPS en tu red privada.")
        } catch {
            throw MensajeError("Esa dirección no es válida.")
        }
        let correo = email.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let anonimo = ClienteAPI(servidor: url)
        do {
            try await anonimo.salud()
        } catch {
            throw MensajeError("No hay un servidor de Systauto en esa dirección, o no se llega a él.")
        }
        let sesion = try await anonimo.iniciarSesion(email: correo, contrasena: contrasena)

        let dueno = Copia.dueno(servidor: url, email: correo)
        if copia.dueno != dueno {
            // Otra cuenta u otro servidor: nada de la copia anterior se enseña ni se sube.
            copia = Copia()
            copia.dueno = dueno
            almacen?.borrar()
        }
        Llavero.guardar(sesion.token)
        token = sesion.token
        servidor = url
        self.email = correo
        preferencias.set(url.absoluteString, forKey: "servidor")
        preferencias.set(correo, forKey: "email")
        hayQueEntrar = false
        aviso = nil
        await sincronizar()
    }

    /// Cierra la sesión en el servidor (si se llega) y borra del iPhone el token y la copia.
    func salir() async {
        if let cliente { try? await cliente.cerrarSesion() }
        Llavero.borrar()
        almacen?.borrar()
        token = nil
        servidor = nil
        copia = Copia()
        hayQueEntrar = false
        aviso = nil
        preferencias.removeObject(forKey: "servidor")
    }

    // MARK: Cambios

    func hacer(_ cambio: Cambio) {
        copia.hacer(cambio, hoy: .hoy())
        guardar()
        Task { await sincronizar() }
    }

    func olvidarProblemas() {
        copia.problemas = []
        guardar()
    }

    /// Sube lo pendiente y descarga todo. Si ya hay una en marcha, se repite al terminar.
    func sincronizar() async {
        guard let cliente, let email, copia.dueno == Copia.dueno(servidor: cliente.servidor, email: email) else {
            return
        }
        if sincronizando {
            repetirSincronizacion = true
            return
        }
        sincronizando = true
        defer { sincronizando = false }
        repeat {
            repetirSincronizacion = false
            let hoy = FechaDia.hoy()
            let enviando = copia.empezarSincronizacion()
            let resultado = await Sincronizacion.sincronizar(pendientes: enviando, cliente: cliente, hoy: hoy)
            guard copia.dueno == Copia.dueno(servidor: cliente.servidor, email: email) else { return }
            copia.integrar(resultado, hoy: hoy)
            guardar()
            switch resultado.error {
            case nil:
                aviso = nil
            case .noAutenticado?:
                Llavero.borrar()
                token = nil
                hayQueEntrar = true
                aviso = "La sesión ha caducado. Vuelve a entrar; lo que has apuntado sigue aquí."
                return
            case .sinConexion?:
                aviso = "Sin conexión con el servidor. Lo que apuntes se subirá al volver."
                return
            case let error?:
                aviso = error.mensaje
                return
            }
        } while repetirSincronizacion
    }

    private func guardar() {
        try? almacen?.guardar(copia)
    }
}

struct MensajeError: LocalizedError {
    let texto: String
    init(_ texto: String) { self.texto = texto }
    var errorDescription: String? { texto }
}

extension ErrorAPI: @retroactive LocalizedError {
    public var errorDescription: String? { mensaje }
}
