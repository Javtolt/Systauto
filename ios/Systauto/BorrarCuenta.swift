import SwiftUI
import SystautoKit

/// Borrar la cuenta (lo exigen App Store y Google Play): explica qué se pierde, pide la contraseña y lo confirma una
/// vez más antes de mandarlo al servidor. Si el servidor lo confirma, se borra también todo lo de este iPhone.
struct BorrarCuenta: View {
    @EnvironmentObject private var libreta: Libreta
    @Environment(\.dismiss) private var cerrar
    @State private var contrasena = ""
    @State private var confirmar = false
    @State private var borrando = false
    @State private var error: String?

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Text("Se borrarán para siempre tu cuenta, tus vehículos con todos sus registros, avisos y gastos, y la copia de este iPhone. No se puede deshacer.")
                    Text("Los vehículos que compartes con otras personas también desaparecerán para ellas. Los que otros comparten contigo siguen siendo suyos.")
                        .foregroundStyle(.secondary)
                    if libreta.copia.pendientes.count > 0 {
                        Text("Hay \(libreta.copia.pendientes.count) cambio(s) sin subir que también se perderán.")
                            .foregroundStyle(.secondary)
                    }
                }
                Section {
                    SecureField("Contraseña", text: $contrasena)
                        .textContentType(.password)
                } header: {
                    Text("Escribe tu contraseña")
                } footer: {
                    if let error { Text(error).foregroundStyle(.red) }
                }
                Section {
                    Button(role: .destructive) {
                        confirmar = true
                    } label: {
                        HStack {
                            Text("Borrar cuenta")
                            if borrando { Spacer(); ProgressView() }
                        }
                    }
                    .disabled(contrasena.isEmpty || borrando)
                }
            }
            .navigationTitle("Borrar cuenta")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancelar") { cerrar() }.disabled(borrando)
                }
            }
            .confirmationDialog("¿Borrar la cuenta y todos sus datos? No se puede deshacer.",
                                isPresented: $confirmar, titleVisibility: .visible) {
                Button("Borrar cuenta", role: .destructive, action: borrar)
            }
            .interactiveDismissDisabled(borrando)
        }
    }

    private func borrar() {
        guard !borrando else { return }
        borrando = true
        error = nil
        Task {
            defer { borrando = false }
            do {
                try await libreta.borrarCuenta(contrasena: contrasena)
                contrasena = ""
                cerrar()
            } catch {
                self.error = error.localizedDescription
            }
        }
    }
}
