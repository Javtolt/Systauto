import Foundation

/// Lo que lleva el QR de «Conectar un móvil» de la web: `systauto://conectar?servidor=…&codigo=…`. El código es una
/// llave de la cuenta, de un solo uso y pocos minutos: ni se guarda ni se escribe en ningún sitio.
public struct CodigoQr: Equatable, Sendable {
    public let servidor: String
    public let codigo: String

    /// `nil` si no es un QR de Systauto. La dirección la comprueba después `DireccionServidor`, como la escrita a mano.
    public init?(texto: String) {
        guard texto.hasPrefix("systauto://conectar?"), let partes = URLComponents(string: texto) else { return nil }
        func unico(_ nombre: String) -> String? {
            let valores = (partes.queryItems ?? []).filter { $0.name == nombre }
            return valores.count == 1 ? valores[0].value : nil
        }
        guard let servidor = unico("servidor"), !servidor.isEmpty, let codigo = unico("codigo"),
              codigo.utf8.count == 64, codigo.utf8.allSatisfy({ (48...57).contains($0) || (97...102).contains($0) })
        else { return nil }
        self.servidor = servidor
        self.codigo = codigo
    }
}
