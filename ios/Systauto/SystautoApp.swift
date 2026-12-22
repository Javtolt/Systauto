import SwiftUI
import SystautoKit

@main
struct SystautoApp: App {
    @StateObject private var libreta = Libreta()
    @Environment(\.scenePhase) private var fase

    var body: some Scene {
        WindowGroup {
            Raiz()
                .environmentObject(libreta)
        }
        .onChange(of: fase) { nueva in
            // Al volver a la app (por ejemplo, al llegar a casa) se sincroniza sola.
            if nueva == .active { Task { await libreta.sincronizar() } }
        }
    }
}

struct Raiz: View {
    @EnvironmentObject private var libreta: Libreta

    var body: some View {
        if libreta.servidor == nil {
            Entrar()
        } else {
            TabView {
                Garaje()
                    .tabItem { Label("Garaje", systemImage: "car") }
                ListaAvisos()
                    .tabItem { Label("Avisos", systemImage: "bell") }
                    .badge(libreta.copia.avisos.filter { $0.estado == .vencido }.count)
                Ajustes()
                    .tabItem { Label("Ajustes", systemImage: "gearshape") }
            }
            .sheet(isPresented: .constant(libreta.hayQueEntrar)) {
                Entrar(soloContrasena: true)
                    .interactiveDismissDisabled()
            }
        }
    }
}

/// Primera pantalla: dirección del servidor, correo y contraseña. Con `soloContrasena`, para volver a entrar
/// cuando caduca la sesión sin perder lo apuntado.
struct Entrar: View {
    @EnvironmentObject private var libreta: Libreta
    var soloContrasena = false

    @State private var direccion = ""
    @State private var email = ""
    @State private var contrasena = ""
    @State private var entrando = false
    @State private var escaneando = false
    @State private var error: String?

    var body: some View {
        NavigationStack {
            Form {
                if !soloContrasena {
                    Section {
                        TextField("casa.tu-red.ts.net", text: $direccion)
                            .textContentType(.URL)
                            .keyboardType(.URL)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                    } header: {
                        Text("Servidor")
                    } footer: {
                        Text("La dirección de tu Systauto (en casa, en Home Assistant o en tu servidor).")
                    }
                }
                Section {
                    if !soloContrasena {
                        TextField("Correo", text: $email)
                            .textContentType(.username)
                            .keyboardType(.emailAddress)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                    }
                    SecureField("Contraseña", text: $contrasena)
                        .textContentType(.password)
                        .onSubmit(entrar)
                } footer: {
                    if let error { Text(error).foregroundStyle(.red) }
                }
                Section {
                    Button(action: entrar) {
                        HStack {
                            Text("Entrar")
                            if entrando { Spacer(); ProgressView() }
                        }
                    }
                    .disabled(entrando || contrasena.isEmpty || (!soloContrasena && (direccion.isEmpty || email.isEmpty)))
                }
                Section {
                    Button("Entrar con un QR", icono: "qrcode.viewfinder") { escaneando = true }
                        .disabled(entrando)
                } footer: {
                    Text("En el ordenador, abre Systauto y pulsa «Conectar un móvil».")
                }
                if soloContrasena {
                    Section {
                        Button("Salir de esta cuenta", role: .destructive) {
                            Task { await libreta.salir() }
                        }
                    } footer: {
                        Text("Borra los datos de este iPhone, también lo que aún no se ha subido.")
                    }
                }
            }
            .navigationTitle(soloContrasena ? "Vuelve a entrar" : "Systauto")
            .sheet(isPresented: $escaneando) {
                EscanerQr { qr in
                    intentar { try await libreta.entrar(qr: qr, soloMismaCuenta: soloContrasena) }
                }
            }
            .onAppear {
                if soloContrasena {
                    direccion = libreta.servidor?.absoluteString ?? ""
                    email = libreta.email ?? ""
                }
            }
        }
    }

    private func entrar() {
        intentar { try await libreta.entrar(direccion: direccion, email: email, contrasena: contrasena) }
    }

    private func intentar(_ pasos: @escaping () async throws -> Void) {
        guard !entrando else { return }
        entrando = true
        error = nil
        Task {
            defer { entrando = false }
            do {
                try await pasos()
                contrasena = ""
            } catch {
                self.error = error.localizedDescription
            }
        }
    }
}
