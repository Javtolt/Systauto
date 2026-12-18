import Foundation

/// Números que escribe o lee el usuario, pasados a enteros exactos: importes en céntimos y cantidades en
/// milésimas. Nunca coma flotante para dinero.
public enum Numeros {
    /// «45,30», «45.30», «45,3 €» o «1.234,56» → 4530 céntimos. Más de dos decimales no es un importe.
    public static func centimos(_ texto: String) -> Int? {
        entero(texto, decimales: 2)
    }

    /// «38,52» litros → 38520 milésimas. Hasta tres decimales.
    public static func milesimas(_ texto: String) -> Int? {
        entero(texto, decimales: 3)
    }

    /// Kilómetros enteros: «123.456», «123 456» o «123456» → 123456.
    public static func kilometros(_ texto: String) -> Int? {
        let limpio = texto.filter { !$0.isWhitespace && $0 != "." && $0 != "," && $0 != "\u{202F}" }
        guard !limpio.isEmpty, limpio.allSatisfy(\.isASCIIDigit), limpio.count <= 8 else { return nil }
        return Int(limpio)
    }

    /// Pasa un número escrito a entero con `decimales` cifras fijas. Admite coma o punto decimal y puntos o espacios
    /// de miles («1.234,56»). Un solo separador seguido de tres cifras («1.234») se toma como miles si `decimales`
    /// es 2, y como decimal si es 3 (litros).
    static func entero(_ texto: String, decimales: Int) -> Int? {
        var t = texto.trimmingCharacters(in: .whitespacesAndNewlines)
        for quitar in ["€", "EUR", "eur", "$", "£", "L", "l"] where t.hasSuffix(quitar) {
            t = String(t.dropLast(quitar.count)).trimmingCharacters(in: .whitespaces)
        }
        t = t.filter { !$0.isWhitespace && $0 != "\u{202F}" }
        guard !t.isEmpty, t.allSatisfy({ $0.isASCIIDigit || $0 == "," || $0 == "." }) else { return nil }

        let separadores = t.filter { $0 == "," || $0 == "." }
        var parteEntera = t
        var parteDecimal = ""
        if let ultimo = t.lastIndex(where: { $0 == "," || $0 == "." }) {
            let despues = t[t.index(after: ultimo)...]
            let esMiles = separadores.count == 1 && despues.count == 3 && decimales < 3
                || separadores.count > 1 && Set(separadores).count == 1
            if !esMiles {
                parteEntera = String(t[..<ultimo])
                parteDecimal = String(despues)
            }
        }
        parteEntera.removeAll { $0 == "," || $0 == "." }
        guard parteDecimal.count <= decimales, parteEntera.count <= 12 else { return nil }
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
