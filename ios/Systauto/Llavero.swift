import Foundation
import Security

/// El token de sesión, en el llavero del iPhone: solo este dispositivo, y solo tras el primer desbloqueo. Nunca en
/// UserDefaults ni en la copia local.
enum Llavero {
    private static var consulta: [String: Any] {
        [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: "io.github.javtolt.systauto.sesion",
            kSecAttrAccount as String: "token",
        ]
    }

    static func guardar(_ token: String) {
        borrar()
        var nuevo = consulta
        nuevo[kSecValueData as String] = Data(token.utf8)
        nuevo[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        SecItemAdd(nuevo as CFDictionary, nil)
    }

    static func leer() -> String? {
        var q = consulta
        q[kSecReturnData as String] = true
        q[kSecMatchLimit as String] = kSecMatchLimitOne
        var resultado: AnyObject?
        guard SecItemCopyMatching(q as CFDictionary, &resultado) == errSecSuccess,
              let datos = resultado as? Data
        else { return nil }
        return String(data: datos, encoding: .utf8)
    }

    static func borrar() {
        SecItemDelete(consulta as CFDictionary)
    }
}
