import Foundation

/// Números que escribe o lee el usuario, pasados a enteros exactos: importes en céntimos y cantidades en
/// milésimas. Nunca coma flotante para dinero.
public enum Numeros {
    /// Los mismos topes que el servidor (servidor/src/registros.rs): por encima, el número no vale.
    public static let kmMax = 10_000_000
    public static let centimosMax = 10_000_000_000
    public static let milesimasMax = 10_000_000

    /// «45,30», «45.30», «45,3 €» o «1.234,56» → 4530 céntimos. Más de dos decimales no es un importe.
    public static func centimos(_ texto: String) -> Int? {
        entero(texto, decimales: 2).flatMap { $0 <= centimosMax ? $0 : nil }
    }

    /// «38,52» litros → 38520 milésimas. Hasta tres decimales.
    public static func milesimas(_ texto: String) -> Int? {
        entero(texto, decimales: 3).flatMap { $0 <= milesimasMax ? $0 : nil }
    }

    /// Kilómetros enteros: «123.456», «123 456» o «123456» → 123456.
    /// Sin decimales: un separador solo vale si agrupa miles de tres en tres («12.3.4» no es un número).
    public static func kilometros(_ texto: String) -> Int? {
        let t = texto.trimmingCharacters(in: .whitespacesAndNewlines)
        let separadores: Set<Character> = [".", ",", " ", "\u{202F}"]
        guard !t.isEmpty, t.allSatisfy({ $0.isASCIIDigit || separadores.contains($0) }) else { return nil }
        let grupos = t.split(omittingEmptySubsequences: false, whereSeparator: { separadores.contains($0) })
        if grupos.count > 1 {
            guard Set(t.filter { separadores.contains($0) }).count == 1, let primero = grupos.first,
                  (1...3).contains(primero.count), primero.first != "0",
                  grupos.dropFirst().allSatisfy({ $0.count == 3 })
            else { return nil }
        }
        let limpio = grupos.joined()
        guard !limpio.isEmpty, limpio.count <= 8 else { return nil }
        return Int(limpio).flatMap { $0 <= kmMax ? $0 : nil }
    }

    /// Pasa un número escrito a entero con `decimales` cifras fijas. Estricto: ante la duda, `nil` (el campo se pone
    /// en rojo) antes que otro número válido.
    ///
    /// - Coma o punto decimal, con como mucho `decimales` cifras detrás.
    /// - Con los dos signos, el último es el decimal y el otro separa miles («1.234,56», «1,234.56»).
    /// - Un mismo signo repetido solo separa miles («1.234.567»).
    /// - Los miles siempre en grupos de tres, con un primer grupo de 1 a 3 cifras que no empieza por 0.
    /// - Un único signo seguido de tres cifras («1.234») es ambiguo en un importe: `nil`. En litros (tres decimales)
    ///   es decimal.
    static func entero(_ texto: String, decimales: Int) -> Int? {
        var t = texto.trimmingCharacters(in: .whitespacesAndNewlines)
        for quitar in ["€", "EUR", "eur", "$", "£", "L", "l"] where t.hasSuffix(quitar) {
            t = String(t.dropLast(quitar.count)).trimmingCharacters(in: .whitespaces)
        }
        t = t.filter { !$0.isWhitespace && $0 != "\u{202F}" }
        guard !t.isEmpty, t.allSatisfy({ $0.isASCIIDigit || $0 == "," || $0 == "." }),
              t.first?.isASCIIDigit == true || t.first == "," || t.first == "."
        else { return nil }

        let comas = t.filter { $0 == "," }.count
        let puntos = t.filter { $0 == "." }.count
        var parteEntera: String
        var parteDecimal = ""
        var miles: Character?

        switch (comas, puntos) {
        case (0, 0):
            parteEntera = t
        case (_, _) where comas > 0 && puntos > 0:
            // El último signo es el decimal y debe aparecer una sola vez.
            let decimal = t.last(where: { $0 == "," || $0 == "." })!
            guard t.filter({ $0 == decimal }).count == 1, let i = t.lastIndex(of: decimal) else { return nil }
            miles = decimal == "," ? "." : ","
            parteEntera = String(t[..<i])
            parteDecimal = String(t[t.index(after: i)...])
            guard parteEntera.last != miles else { return nil }
        default:
            let signo: Character = comas > 0 ? "," : "."
            if comas + puntos > 1 {
                miles = signo
                parteEntera = t
            } else {
                let i = t.firstIndex(of: signo)!
                let antes = String(t[..<i]), despues = String(t[t.index(after: i)...])
                if despues.count == 3 && decimales < 3 { return nil }  // «1.234»: ¿mil o uno con algo? No se adivina.
                parteEntera = antes
                parteDecimal = despues
            }
        }

        if let miles {
            let grupos = parteEntera.split(separator: miles, omittingEmptySubsequences: false)
            guard grupos.count > 1, let primero = grupos.first, (1...3).contains(primero.count),
                  primero.first != "0", grupos.dropFirst().allSatisfy({ $0.count == 3 })
            else { return nil }
            parteEntera = grupos.joined()
        }
        guard parteEntera.allSatisfy(\.isASCIIDigit), parteDecimal.allSatisfy(\.isASCIIDigit),
              parteDecimal.count <= decimales, parteEntera.count <= 12,
              !(parteEntera.isEmpty && parteDecimal.isEmpty)
        else { return nil }
        if parteEntera.isEmpty { parteEntera = "0" }
        let relleno = parteDecimal + String(repeating: "0", count: decimales - parteDecimal.count)
        guard let e = Int(parteEntera), let d = Int(relleno.isEmpty ? "0" : relleno) else { return nil }
        var factor = 1
        for _ in 0..<decimales { factor *= 10 }
        return e * factor + d
    }

    /// 4530 céntimos y «EUR» → «45,30 €» con el formato del idioma del usuario.
    public static func textoImporte(_ centimos: Int, moneda: String, locale: Locale = .current) -> String {
        let f = NumberFormatter()
        f.numberStyle = .currency
        f.locale = locale
        f.currencyCode = moneda
        f.minimumFractionDigits = 2
        f.maximumFractionDigits = 2
        let valor = NSDecimalNumber(decimal: Decimal(centimos) / 100)
        return f.string(from: valor) ?? "\(centimos / 100),\(String(format: "%02d", abs(centimos % 100))) \(moneda)"
    }

    /// 38520 milésimas → «38,52» (sin ceros de más).
    public static func textoMilesimas(_ milesimas: Int, locale: Locale = .current) -> String {
        let f = NumberFormatter()
        f.numberStyle = .decimal
        f.locale = locale
        f.minimumFractionDigits = 0
        f.maximumFractionDigits = 3
        return f.string(from: NSDecimalNumber(decimal: Decimal(milesimas) / 1000)) ?? "\(milesimas)"
    }

    /// Céntimos para un campo de texto editable: 4530 → «45,30».
    public static func textoEditable(centimos: Int, locale: Locale = .current) -> String {
        let separador = locale.decimalSeparator ?? ","
        return "\(centimos / 100)\(separador)\(String(format: "%02d", centimos % 100))"
    }

    public static func textoEditable(milesimas: Int, locale: Locale = .current) -> String {
        let separador = locale.decimalSeparator ?? ","
        var decimales = String(format: "%03d", milesimas % 1000)
        while decimales.hasSuffix("0") { decimales.removeLast() }
        return decimales.isEmpty ? "\(milesimas / 1000)" : "\(milesimas / 1000)\(separador)\(decimales)"
    }
}

extension Character {
    var isASCIIDigit: Bool { ("0"..."9").contains(self) }
}
