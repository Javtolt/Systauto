import Foundation

/// Índice del color de un vehículo en la paleta de las apps (docs/diseno-apps.md). Sale del id para que sea el mismo
/// en todos los dispositivos y en iPhone y Android: los 8 primeros caracteres hexadecimales sin guiones, en minúsculas,
/// como número sin signo, módulo el tamaño de la paleta; el 0 si no se pueden leer.
public enum ColorVehiculo {
    public static let tamanoPaleta = 6

    public static func indice(_ id: UUID) -> Int {
        indice(texto: id.uuidString)
    }

    static func indice(texto: String) -> Int {
        let hex = texto.replacingOccurrences(of: "-", with: "").lowercased().prefix(8)
        guard hex.count == 8, let n = UInt32(hex, radix: 16) else { return 0 }
        return Int(n % UInt32(tamanoPaleta))
    }
}
