import Foundation

/// Fecha de calendario sin hora ni zona horaria (`AAAA-MM-DD`), como la guarda el servidor.
///
/// Un repostaje del 3 de marzo es del 3 de marzo esté donde esté el usuario: por eso no se usa `Date`, que es un
/// instante y cambiaría de día al pasar de una zona horaria a otra.
public struct FechaDia: Hashable, Comparable, Sendable, Codable, CustomStringConvertible {
    public let anio: Int
    public let mes: Int
    public let dia: Int

    public init?(anio: Int, mes: Int, dia: Int) {
        guard (1...9999).contains(anio), (1...12).contains(mes),
              (1...FechaDia.diasDelMes(anio: anio, mes: mes)).contains(dia)
        else { return nil }
        self.anio = anio
        self.mes = mes
        self.dia = dia
    }

    /// Lee `AAAA-MM-DD`.
    public init?(texto: String) {
        let partes = texto.split(separator: "-", omittingEmptySubsequences: false)
        guard partes.count == 3, partes[0].count == 4, partes[1].count == 2, partes[2].count == 2,
              let a = Int(partes[0]), let m = Int(partes[1]), let d = Int(partes[2])
        else { return nil }
        self.init(anio: a, mes: m, dia: d)
    }

    /// El día de `instante` en la zona horaria de `calendario`, siempre contado en el calendario gregoriano: con el
    /// calendario hebreo o el japonés del iPhone, «mes 13» o «año 8» no son fechas para el servidor.
    public init(_ instante: Date, calendario: Calendar = .current) {
        let c = FechaDia.gregoriano(calendario).dateComponents([.year, .month, .day], from: instante)
        anio = c.year ?? 1970
        mes = c.month ?? 1
        dia = c.day ?? 1
    }

    public static func hoy(calendario: Calendar = .current) -> FechaDia {
        FechaDia(Date(), calendario: calendario)
    }

    /// Mediodía de ese día en `calendario`, para enseñarlo en un `DatePicker` sin que cambie de día.
    public func instante(calendario: Calendar = .current) -> Date {
        FechaDia.gregoriano(calendario).date(from: DateComponents(year: anio, month: mes, day: dia, hour: 12)) ?? Date()
    }

    static func gregoriano(_ calendario: Calendar) -> Calendar {
        var g = Calendar(identifier: .gregorian)
        g.timeZone = calendario.timeZone
        return g
    }

    public var texto: String {
        String(format: "%04d-%02d-%02d", anio, mes, dia)
    }

    public var description: String { texto }

    /// Suma meses y, si el día no existe en el mes de llegada, se queda en el último (31-ene + 1 mes = 28-feb),
    /// igual que Postgres al calcular el siguiente aviso.
    public func sumandoMeses(_ meses: Int) -> FechaDia {
        let total = anio * 12 + (mes - 1) + meses
        let a = total / 12
        let m = total % 12 + 1
        let d = min(dia, FechaDia.diasDelMes(anio: a, mes: m))
        return FechaDia(anio: a, mes: m, dia: d) ?? self
    }

    /// Resta días (para la antelación de un aviso).
    public func restandoDias(_ dias: Int) -> FechaDia {
        var gregoriano = Calendar(identifier: .gregorian)
        gregoriano.timeZone = TimeZone(identifier: "UTC") ?? .current
        guard let inicio = gregoriano.date(from: DateComponents(year: anio, month: mes, day: dia, hour: 12)),
              let fin = gregoriano.date(byAdding: .day, value: -dias, to: inicio)
        else { return self }
        return FechaDia(fin, calendario: gregoriano)
    }

    /// Días de calendario de esta fecha a `otra` (negativo si `otra` es anterior).
    public func dias(hasta otra: FechaDia) -> Int {
        otra.numeroDeDia - numeroDeDia
    }

    /// Días desde el 1 de marzo del año 0 (gregoriano). Con enteros: ni husos ni cambios de hora.
    private var numeroDeDia: Int {
        let a = mes > 2 ? anio : anio - 1
        let m = mes > 2 ? mes - 3 : mes + 9
        return a * 365 + a / 4 - a / 100 + a / 400 + (m * 306 + 5) / 10 + dia
    }

    public static func < (a: FechaDia, b: FechaDia) -> Bool {
        (a.anio, a.mes, a.dia) < (b.anio, b.mes, b.dia)
    }

    static func diasDelMes(anio: Int, mes: Int) -> Int {
        switch mes {
        case 2:
            let bisiesto = (anio % 4 == 0 && anio % 100 != 0) || anio % 400 == 0
            return bisiesto ? 29 : 28
        case 4, 6, 9, 11: return 30
        default: return 31
        }
    }

    public init(from decoder: Decoder) throws {
        let texto = try decoder.singleValueContainer().decode(String.self)
        guard let fecha = FechaDia(texto: texto) else {
            throw DecodingError.dataCorrupted(.init(codingPath: decoder.codingPath, debugDescription: "fecha no válida"))
        }
        self = fecha
    }

    public func encode(to encoder: Encoder) throws {
        var c = encoder.singleValueContainer()
        try c.encode(texto)
    }
}
