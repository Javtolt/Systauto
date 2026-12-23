import UIKit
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

    /// Una sesión ya abierta en el servidor, de la que todavía no se ha guardado nada en el iPhone.
    struct Entrada {
        fileprivate let cliente: ClienteAPI
        fileprivate let token: String
        fileprivate let cuenta: Cuenta
        var email: String { cuenta.email }
        var servidor: String { cliente.servidor.host.map { h in cliente.servidor.port.map { "\(h):\($0)" } ?? h } ?? "" }
    }

    /// La que se abrió con un QR y falta confirmar.
    @Published private(set) var porConfirmar: Entrada?

    private var token: String?
    private var repetirSincronizacion = false
    /// Sube al entrar o salir. Una sincronización que empezó con otra sesión no toca nada al terminar (ni la copia
    /// ni el llavero).
    private var generacion = 0
    private let almacen: AlmacenCopia?
    private let preferencias = UserDefaults.standard

    var conectado: Bool { servidor != nil && token != nil }

    init() {
        almacen = try? AlmacenCopia.predeterminado()
        servidor = preferencias.string(forKey: "servidor").flatMap(URL.init(string:))
        email = preferencias.string(forKey: "email")
        token = Llavero.leer()
        if let servidor, let email {
            let dueno = Copia.dueno(servidor: servidor, email: email)
            if let guardada = almacen?.leer(dueno: dueno) {
                copia = guardada
                copia.recalcularAvisos(hoy: .hoy())
            } else {
                // Sesión guardada pero sin copia (borrada, dañada o de otra cuenta): se empieza una vacía de esta
                // cuenta y la próxima sincronización la rellena.
                copia.dueno = dueno
            }
        }
        if servidor != nil, token == nil { hayQueEntrar = true }
    }

    private var cliente: ClienteAPI? {
        guard let servidor, let token else { return nil }
        return ClienteAPI(servidor: servidor, token: token)
    }

    // MARK: Sesión

    /// Comprueba el servidor, inicia sesión y descarga todo. Si es otro servidor u otra cuenta, empieza de cero; con
    /// `soloMismaCuenta` (volver a entrar tras caducar la sesión) no vale: lo que aún no se ha subido se perdería.
    func entrar(direccion: String, email: String, contrasena: String, soloMismaCuenta: Bool) async throws {
        let correo = email.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let url = try direccionValida(direccion)
        let entrada = try await abrirSesion(en: url, soloMismaCuenta: soloMismaCuenta) {
            try await $0.iniciarSesion(email: correo, contrasena: contrasena)
        }
        await adoptar(entrada)
    }

    /// Entra con el QR de «Conectar un móvil» de la web. Al volver a entrar (`soloMismaCuenta`) solo vale la misma
    /// cuenta; la primera vez, el QR podría ser de otra persona (y lo que se apunte acabaría en su cuenta), así que
    /// antes se enseña de quién es y se espera a `confirmarQr` o `cancelarQr`.
    func entrar(qr: CodigoQr, soloMismaCuenta: Bool) async throws {
        let url = try direccionValida(qr.servidor)
        // Antes de gastar el código: con otro servidor no puede ser la misma cuenta.
        if soloMismaCuenta, url != servidor { throw Self.otraCuenta }
        let entrada = try await abrirSesion(en: url, soloMismaCuenta: soloMismaCuenta) {
            try await $0.canjear(codigo: qr.codigo)
        }
        if soloMismaCuenta { await adoptar(entrada) } else { porConfirmar = entrada }
    }

    func confirmarQr() async {
        guard let entrada = porConfirmar else { return }
        porConfirmar = nil
        await adoptar(entrada)
    }

    /// No se entra: la sesión que abrió el QR se cierra en el servidor (si no se llega a él, caduca sola).
    func cancelarQr() {
        guard let entrada = porConfirmar else { return }
        porConfirmar = nil
        Task { try? await entrada.cliente.cerrarSesion() }
    }

    private static let otraCuenta = MensajeError(
        "Esa no es la cuenta de los datos de este iPhone. Para entrar con otra, pulsa «Salir de esta cuenta».")

    private func direccionValida(_ direccion: String) throws -> URL {
        do {
            return try DireccionServidor.normalizar(direccion)
        } catch DireccionServidor.Problema.sinHTTPS {
            throw MensajeError("El iPhone solo se conecta por HTTPS. Con Tailscale, activa HTTPS en tu red privada.")
        } catch {
            throw MensajeError("Esa dirección no es válida.")
        }
    }

    /// Abre la sesión en el servidor y mira de quién es, sin tocar aún nada del iPhone.
    private func abrirSesion(en url: URL, soloMismaCuenta: Bool,
                             _ pedirSesion: (ClienteAPI) async throws -> NuevaSesion) async throws -> Entrada {
        let anonimo = ClienteAPI(servidor: url)
        do {
            try await anonimo.salud()
        } catch {
            throw MensajeError("No hay un servidor de Systauto en esa dirección, o no se llega a él.")
        }
        let sesion = try await pedirSesion(anonimo)
        let conSesion = ClienteAPI(servidor: url, token: sesion.token)
        let cuenta: Cuenta
        do {
            cuenta = try await conSesion.yo()
        } catch {
            Task { try? await conSesion.cerrarSesion() }
            throw error
        }
        // Si la copia se perdió no se sabe el id de su cuenta: entonces, por servidor y correo.
        let esLaMisma = copia.cuenta.map { $0.id == cuenta.id }
            ?? (copia.dueno == Copia.dueno(servidor: url, email: cuenta.email))
        if soloMismaCuenta, !esLaMisma {
            try? await conSesion.cerrarSesion()
            throw Self.otraCuenta
        }
        return Entrada(cliente: conSesion, token: sesion.token, cuenta: cuenta)
    }

    /// Guarda la sesión en el iPhone, empieza de cero si es de otra cuenta y sincroniza.
    private func adoptar(_ entrada: Entrada) async {
        let (url, cuenta) = (entrada.cliente.servidor, entrada.cuenta)
        let correo = cuenta.email
        generacion += 1
        let dueno = Copia.dueno(servidor: url, email: correo)
        if copia.dueno != dueno || copia.cuenta.map({ $0.id != cuenta.id }) == true {
            // Otra cuenta u otro servidor (o una cuenta nueva con el mismo correo): nada de la copia anterior se
            // enseña ni se sube.
            copia = Copia()
            copia.dueno = dueno
            almacen?.borrar()
            FotosVehiculo.olvidarTodas()
            preferencias.removeObject(forKey: Garaje.claveElegido)
        }
        copia.cuenta = cuenta
        Llavero.guardar(entrada.token)
        token = entrada.token
        servidor = url
        self.email = correo
        preferencias.set(url.absoluteString, forKey: "servidor")
        preferencias.set(correo, forKey: "email")
        hayQueEntrar = false
        aviso = nil
        await sincronizar()
    }

    /// Borra del iPhone el token y la copia al momento y después, si se llega, cierra la sesión en el servidor. En ese
    /// orden: sin conexión, esperar al servidor dejaba unos segundos para apuntar cosas que luego se borraban.
    func salir() async {
        let anterior = cliente
        olvidarTodo()
        if let anterior { try? await anterior.cerrarSesion() }
    }

    /// Borra la cuenta en el servidor y, solo si el servidor lo confirma, todo lo de este iPhone (copia, cambios sin
    /// subir, token, servidor y correo). Si falla (contraseña, sin conexión…), el iPhone no toca nada y lanza el motivo.
    func borrarCuenta(contrasena: String) async throws {
        guard let cliente else { throw MensajeError("Vuelve a entrar antes de borrar la cuenta.") }
        do {
            try await cliente.borrarCuenta(contrasena: contrasena)
        } catch ErrorAPI.sinConexion {
            // Puede que la petición llegara y se perdiera la respuesta: no se afirma que no se haya borrado.
            throw MensajeError("No se llega a tu servidor. Hace falta conexión para borrar la cuenta.")
        } catch ErrorAPI.noAutenticado(_) {
            throw MensajeError("La sesión ya no vale. Vuelve a entrar y repítelo.")
        }
        olvidarTodo()
    }

    private func olvidarTodo() {
        generacion += 1
        FotosVehiculo.olvidarTodas()
        Llavero.borrar()
        almacen?.borrar()
        token = nil
        servidor = nil
        copia = Copia()
        hayQueEntrar = false
        aviso = nil
        email = nil
        preferencias.removeObject(forKey: "servidor")
        preferencias.removeObject(forKey: "email")
        preferencias.removeObject(forKey: Garaje.claveElegido)
    }

    // MARK: Cambios

    /// Aplica el cambio y lo guarda en el iPhone. Devuelve `false` (y deja la copia como estaba) si no se pudo
    /// guardar: el formulario sigue abierto para no dar por apuntado algo que se perdería al cerrar la app.
    @discardableResult
    func hacer(_ cambio: Cambio) -> Bool {
        let antes = copia
        copia.hacer(cambio, hoy: .hoy())
        guard guardar() else {
            copia = antes
            aviso = "No se ha podido guardar en el iPhone. Inténtalo otra vez."
            return false
        }
        if case .borrarVehiculo(let id) = cambio { FotosVehiculo.olvidar(id) }
        Task { await sincronizar() }
        return true
    }

    // MARK: Foto del vehículo

    /// Sube la foto (en JPEG: el servidor no admite HEIC). No va a la cola: hace falta conexión, y el vehículo tiene
    /// que estar ya en el servidor.
    func ponerFoto(_ id: UUID, imagen: UIImage) async throws {
        guard let jpeg = FotosVehiculo.jpeg(imagen) else { throw MensajeError("No se ha podido preparar la foto.") }
        let (cliente, miGeneracion) = try await clienteParaFoto(id)
        let vehiculo: Vehiculo
        do {
            vehiculo = try await cliente.ponerFoto(id, jpeg: jpeg)
        } catch let error as ErrorAPI {
            throw MensajeError(error == .sinConexion ? Self.sinConexionFoto : error.mensaje)
        }
        guard generacion == miGeneracion else { return }
        copia.ponerFoto(de: vehiculo)
        guardar()
    }

    func quitarFoto(_ id: UUID) async throws {
        let (cliente, miGeneracion) = try await clienteParaFoto(id)
        do {
            try await cliente.quitarFoto(id)
        } catch let error as ErrorAPI {
            throw MensajeError(error == .sinConexion ? Self.sinConexionFoto : error.mensaje)
        }
        guard generacion == miGeneracion else { return }
        copia.quitarFoto(de: id)
        guardar()
        FotosVehiculo.olvidar(id)
    }

    /// La foto en JPEG, de la caché del iPhone o descargada con la ruta firmada de la última sincronización.
    func foto(de vehiculo: Vehiculo) async -> UIImage? {
        if let guardada = FotosVehiculo.leer(vehiculo) { return guardada }
        let miGeneracion = generacion
        guard let ruta = vehiculo.fotoUrl, let cliente,
              let datos = try? await cliente.descargarArchivo(ruta),
              // Mientras bajaba se pudo salir o entrar con otra cuenta: la foto no se queda en el iPhone.
              generacion == miGeneracion else { return nil }
        return FotosVehiculo.guardar(datos, de: vehiculo)
    }

    private static let sinConexionFoto = "Hace falta conexión con tu servidor para cambiar la foto."

    private func clienteParaFoto(_ id: UUID) async throws -> (ClienteAPI, Int) {
        guard cliente != nil else { throw MensajeError("Vuelve a entrar para cambiar la foto.") }
        // Un vehículo recién creado sin conexión aún no está en el servidor: primero se sube.
        if copia.vehiculo(id)?.creadoEn == nil { await sincronizar() }
        guard let cliente, copia.vehiculo(id)?.creadoEn != nil else { throw MensajeError(Self.sinConexionFoto) }
        return (cliente, generacion)
    }

    func olvidarProblemas() {
        copia.problemas = []
        guardar()
    }

    /// Sube lo pendiente y descarga todo. Si ya hay una en marcha, se repite al terminar.
    func sincronizar() async {
        guard let cliente, let email, let token = cliente.token,
              copia.dueno == Copia.dueno(servidor: cliente.servidor, email: email) else {
            return
        }
        let miGeneracion = generacion
        if sincronizando {
            repetirSincronizacion = true
            return
        }
        sincronizando = true
        defer { sincronizando = false }
        repeat {
            repetirSincronizacion = false
            let hoy = FechaDia.hoy()
            // Lo que sale ahora puede llegar aunque no llegue la respuesta: eso se guarda antes de mandar nada.
            let antes = copia
            let enviando = copia.empezarSincronizacion()
            guard guardar() else {
                copia = antes
                aviso = "No se ha podido guardar en el iPhone. No se sube nada hasta que se pueda."
                return
            }
            let resultado = await Sincronizacion.sincronizar(pendientes: enviando, cliente: cliente, hoy: hoy,
                                                             cuenta: copia.cuenta?.id)
            guard generacion == miGeneracion,
                  copia.dueno == Copia.dueno(servidor: cliente.servidor, email: email) else {
                // Ha cambiado la sesión mientras tanto. Si la nueva pidió sincronizar (y esperaba a esta), se lanza
                // ahora para ella, cuando esta ya ha terminado.
                if repetirSincronizacion {
                    repetirSincronizacion = false
                    Task { await sincronizar() }
                }
                return
            }
            copia.integrar(resultado, hoy: hoy)
            if !guardar() {
                // Lo subido ya está en el servidor; si no se guarda, al abrir la app se volvería a mandar (sin
                // duplicar: las altas y cambios se repiten igual). Se avisa para que se libere espacio.
                aviso = "No se ha podido guardar en el iPhone. ¿Queda espacio libre?"
                return
            }
            // Las fotos de los vehículos que ya no están no se quedan en el iPhone.
            if resultado.descarga != nil {
                FotosVehiculo.podar(conFoto: Set(copia.vehiculos.filter { $0.fotoUrl != nil }.map(\.id)))
            }
            switch resultado.error {
            case nil:
                aviso = nil
            case .noAutenticado?, .otraCuenta?:
                // Solo si es la sesión con la que se empezó: un 401 viejo no borra una sesión nueva.
                if self.token == token {
                    Llavero.borrar()
                    self.token = nil
                }
                hayQueEntrar = true
                aviso = resultado.error == .otraCuenta
                    ? "La sesión es de otra cuenta. Vuelve a entrar."
                    : "La sesión ha caducado. Vuelve a entrar; lo que has apuntado sigue aquí."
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

    @discardableResult
    private func guardar() -> Bool {
        guard let almacen else { return false }
        do {
            try almacen.guardar(copia)
            return true
        } catch {
            return false
        }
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
