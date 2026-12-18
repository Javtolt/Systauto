import SwiftUI
import SystautoKit

struct Ajustes: View {
    @EnvironmentObject private var libreta: Libreta
    @State private var confirmarSalida = false
    @State private var borrarCuenta = false

    var body: some View {
        NavigationStack {
            Form {
                Section("Cuenta") {
                    LabeledContent("Correo", value: libreta.copia.cuenta?.email ?? libreta.email ?? "")
                    LabeledContent("Servidor", value: libreta.servidor?.host() ?? "")
                }

                Section {
                    LabeledContent("Última vez") {
                        if let fecha = libreta.copia.ultimaSincronizacion {
                            Text(fecha, format: .relative(presentation: .named))
                        } else {
                            Text("Nunca")
                        }
                    }
                    LabeledContent("Pendiente de subir", value: "\(libreta.copia.pendientes.count)")
                    Button {
                        Task { await libreta.sincronizar() }
                    } label: {
                        HStack {
                            Text("Sincronizar ahora")
                            if libreta.sincronizando { Spacer(); ProgressView() }
                        }
                    }
                    .disabled(libreta.sincronizando)
                } header: {
                    Text("Sincronización")
                } footer: {
                    Text("El iPhone guarda una copia de todo y funciona sin conexión. Al llegar al servidor, sube lo nuevo y manda lo del servidor.")
                }

                if !libreta.copia.problemas.isEmpty {
                    Section {
                        ForEach(libreta.copia.problemas) { p in
                            VStack(alignment: .leading, spacing: 2) {
                                Text(p.descripcion)
                                Text(p.motivo).font(.subheadline).foregroundStyle(.secondary)
                            }
                        }
                        Button("Entendido") { libreta.olvidarProblemas() }
                    } header: {
                        Text("Cambios que el servidor no aceptó")
                    } footer: {
                        Text("Se ha quedado lo que hay en el servidor.")
                    }
                }

                Section {
                    Button("Cerrar sesión", role: .destructive) { confirmarSalida = true }
                    if libreta.conectado {
                        Button("Borrar cuenta", role: .destructive) { borrarCuenta = true }
                    }
                } footer: {
                    Text("Systauto es software libre (AGPL-3.0).")
                }
            }
            .navigationTitle("Ajustes")
            .confirmationDialog(textoSalida, isPresented: $confirmarSalida, titleVisibility: .visible) {
                Button("Cerrar sesión", role: .destructive) { Task { await libreta.salir() } }
            }
            .sheet(isPresented: $borrarCuenta) { BorrarCuenta().environmentObject(libreta) }
        }
    }

    private var textoSalida: String {
        let n = libreta.copia.pendientes.count
        return n == 0
            ? "Se borrará la copia de este iPhone. Tus datos siguen en el servidor."
            : "Hay \(n) cambio(s) sin subir que se perderán. Se borrará la copia de este iPhone."
    }
}
