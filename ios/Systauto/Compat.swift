import SwiftUI

// Piezas para iOS 16: lo equivalente a `Button(_:systemImage:)`, `Menu(_:systemImage:)` y `ContentUnavailableView`,
// que solo existen desde iOS 17.

extension Button where Label == SwiftUI.Label<Text, Image> {
    init(_ titulo: String, icono: String, role: ButtonRole? = nil, action: @escaping () -> Void) {
        self.init(role: role, action: action) { SwiftUI.Label(titulo, systemImage: icono) }
    }
}

extension Menu where Label == SwiftUI.Label<Text, Image> {
    init(_ titulo: String, icono: String, @ViewBuilder content: () -> Content) {
        self.init(content: content) { SwiftUI.Label(titulo, systemImage: icono) }
    }
}

/// Pantalla vacía: icono, título, explicación y, si hace falta, una acción.
struct Vacio<Accion: View>: View {
    let titulo: String
    let icono: String
    var texto: String?
    @ViewBuilder var accion: Accion

    var body: some View {
        VStack(spacing: 12) {
            Image(systemName: icono).font(.system(size: 44)).foregroundStyle(.secondary)
            Text(titulo).font(.title2.bold())
            if let texto {
                Text(texto).font(.callout).foregroundStyle(.secondary).multilineTextAlignment(.center)
            }
            accion
        }
        .padding(32)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}

extension Vacio where Accion == EmptyView {
    init(titulo: String, icono: String, texto: String? = nil) {
        self.init(titulo: titulo, icono: icono, texto: texto) { EmptyView() }
    }
}
