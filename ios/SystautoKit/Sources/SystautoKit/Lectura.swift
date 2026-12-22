import Foundation

/// Lo que se ha podido leer en la foto de un ticket de gasolinera o de un surtidor. Todo es una propuesta: el
/// usuario lo ve, lo corrige y lo confirma antes de guardar.
public struct LecturaRepostaje: Equatable, Sendable {
    public var litrosMilesimas: Int?
    public var importeCentimos: Int?
    /// Precio por litro en milésimas de euro (1,459 €/l → 1459).
    public var precioMilesimas: Int?
    public var fecha: FechaDia?

    public init(litrosMilesimas: Int? = nil, importeCentimos: Int? = nil, precioMilesimas: Int? = nil,
                fecha: FechaDia? = nil) {
        self.litrosMilesimas = litrosMilesimas
        self.importeCentimos = importeCentimos
        self.precioMilesimas = precioMilesimas
        self.fecha = fecha
    }
}

/// Reglas sencillas sobre el texto que saca el OCR del móvil (Vision). No hay IA: buscan palabras clave al lado de
/// los números y comprueban que litros × precio ≈ importe. El texto del ticket no es de fiar: solo se sacan números,
/// nunca se ejecuta ni se interpreta nada más.
public enum Lectura {
    /// Números con decimales: «38,52», «1.459», «45.30».
    private static let patronDecimal = try! NSRegularExpression(pattern: #"(?<![\d.,])\d{1,4}[.,]\d{1,3}(?![\d.,])"#)
    private static let patronFecha = try! NSRegularExpression(
        pattern: #"(?<!\d)(\d{1,2})[/.-](\d{1,2})[/.-](\d{2}|\d{4})(?!\d)"#)
    /// Enteros de cuentakilómetros: «123456», «123.456» o «123 456».
    private static let patronKm = try! NSRegularExpression(
        pattern: #"(?<![\d.,:])(\d{1,3}(?:[. \x{202F}]\d{3})+|\d{2,7})(?![\d,:]|\.\d)"#)
    private static let patronTrip = try! NSRegularExpression(pattern: #"(?<![\d.,])(\d{1,4})[.,](\d)(?![\d.,])"#)

    // MARK: Ticket o surtidor

    public static func repostaje(lineas: [String]) -> LecturaRepostaje {
        var lectura = LecturaRepostaje()
        var sueltos: [(texto: String, linea: Int)] = []

        for (n, original) in lineas.enumerated() {
            let linea = original.uppercased()
            let numeros = coincidencias(patronDecimal, en: original)
            if lectura.fecha == nil { lectura.fecha = fecha(en: original) }
            guard let numero = numeros.last else { continue }

            if lectura.precioMilesimas == nil, contiene(linea, ["€/L", "EUR/L", "PRECIO", "P.U", "PVP", "/LITRO", "€/LT"]) {
                lectura.precioMilesimas = Numeros.milesimas(numero)
            } else if lectura.litrosMilesimas == nil, contiene(linea, ["LITROS", "LTS", "LTRS", "VOLUMEN", " L ", "LITRES"])
                        || linea.hasSuffix(" L") || linea.hasSuffix("LT") {
                lectura.litrosMilesimas = Numeros.milesimas(numero)
            } else if contiene(linea, ["TOTAL", "IMPORTE", "A PAGAR", "EUROS"]) || linea.contains("€") {
                // «TOTAL» gana a cualquier otro importe; si no, el primero que aparezca.
                if lectura.importeCentimos == nil || linea.contains("TOTAL") {
                    lectura.importeCentimos = Numeros.centimos(numero) ?? lectura.importeCentimos
                }
            } else {
                sueltos += numeros.map { ($0, n) }
            }
        }
        completar(&lectura, sueltos: sueltos.map(\.texto))
        return lectura
    }

    /// Si faltan datos, los deduce: dos de los tres dan el tercero; y sin palabras clave (pantalla del surtidor),
    /// busca tres números que cuadren entre sí.
    static func completar(_ l: inout LecturaRepostaje, sueltos: [String]) {
        switch (l.litrosMilesimas, l.importeCentimos, l.precioMilesimas) {
        case let (litros?, nil, precio?):
            l.importeCentimos = (litros * precio + 5000) / 10000
        case let (nil, importe?, precio?) where precio > 0:
            l.litrosMilesimas = (importe * 10000 + precio / 2) / precio
        case let (litros?, importe?, nil) where litros > 0:
            l.precioMilesimas = (importe * 10000 + litros / 2) / litros
        case (nil, nil, nil):
            buscarTrio(&l, en: sueltos)
        default:
            break
        }
    }

    /// Pantalla de surtidor sin rótulos legibles: busca importe, litros y precio con litros × precio ≈ importe
    /// (±2 céntimos) y precio entre 0,30 y 4 €/l.
    private static func buscarTrio(_ l: inout LecturaRepostaje, en textos: [String]) {
        let precios = textos.compactMap(Numeros.milesimas).filter { (300...4000).contains($0) }
        let cantidades = textos.compactMap(Numeros.milesimas).filter { $0 > 0 }
        let importes = textos.compactMap { t -> Int? in
            let decimales = t.split(whereSeparator: { $0 == "," || $0 == "." }).last?.count ?? 0
            return decimales == 2 ? Numeros.centimos(t) : nil
        }
        for importe in importes {
            for precio in precios {
                for litros in cantidades where litros != precio {
                    let calculado = (litros * precio + 5000) / 10000
                    if abs(calculado - importe) <= 2 {
                        l.importeCentimos = importe
                        l.precioMilesimas = precio
                        l.litrosMilesimas = litros
                        return
                    }
                }
            }
        }
    }

    // MARK: Cuadro

    /// Lo leído en la foto del cuadro.
    public struct LecturaCuadro: Equatable, Sendable {
        /// Km totales propuestos (el más parecido al último conocido).
        public var total: Int?
        /// Un número con un decimal, que suele ser el trip («345,6»), redondeado hacia abajo.
        public var trip: Int?
        /// Todos los enteros que podrían ser el total, para elegir otro si la propuesta falla.
        public var candidatos: [Int]
    }

    /// Propone los km totales. En la foto salen varios números (total, trip, autonomía, temperatura, hora), así que
    /// se descarta lo que va pegado a «km/h», «°», «:» o «min», y se elige el más cercano por encima del último km
    /// conocido (un coche no hace más de 5.000 km entre dos repostajes, normalmente). Sin último km, el mayor.
    public static func cuadro(lineas: [String], ultimoKm: Int?) -> LecturaCuadro {
        var candidatos: [Int] = []
        var trip: Int?
        for original in lineas {
            let linea = original.uppercased()
            if contiene(linea, ["KM/H", "°", "MIN", "RPM", "L/100", "AUTONOM", "RANGE"]) { continue }
            let esTrip = contiene(linea, ["TRIP", "PARCIAL"])
            if trip == nil, let m = coincidencias(patronTrip, en: original).first,
               let entero = Int(m.split(whereSeparator: { $0 == "," || $0 == "." })[0]) {
                trip = entero
            }
            for texto in coincidencias(patronKm, en: original) {
                guard let km = Numeros.kilometros(texto) else { continue }
                if esTrip { trip = trip ?? km; continue }
                if km >= 10, !candidatos.contains(km) { candidatos.append(km) }
            }
        }
        let total: Int?
        if let ultimo = ultimoKm {
            let plausibles = candidatos.filter { $0 >= ultimo && $0 <= ultimo + 5000 }
            total = plausibles.min() ?? candidatos.min(by: { abs($0 - ultimo) < abs($1 - ultimo) })
        } else {
            total = candidatos.max()
        }
        return LecturaCuadro(total: total, trip: trip, candidatos: candidatos.sorted(by: >))
    }

    /// Km totales a partir del trip (decisión del 18-dic): solo si el usuario dice que lo puso a cero en el último
    /// lleno. Se suman los km de ese lleno; nunca se supone.
    public static func kmDesdeTrip(kmUltimoLleno: Int, trip: Int) -> Int {
        kmUltimoLleno + max(trip, 0)
    }

    // MARK: Ayudas

    static func fecha(en texto: String) -> FechaDia? {
        let rango = NSRange(texto.startIndex..., in: texto)
        guard let m = patronFecha.firstMatch(in: texto, range: rango),
              let d = Int(sub(texto, m.range(at: 1))), let mes = Int(sub(texto, m.range(at: 2))),
              var a = Int(sub(texto, m.range(at: 3)))
        else { return nil }
        if a < 100 { a += 2000 }
        return FechaDia(anio: a, mes: mes, dia: d)
    }

    private static func coincidencias(_ patron: NSRegularExpression, en texto: String) -> [String] {
        let rango = NSRange(texto.startIndex..., in: texto)
        return patron.matches(in: texto, range: rango).map { sub(texto, $0.range) }
    }

    private static func sub(_ texto: String, _ rango: NSRange) -> String {
        guard let r = Range(rango, in: texto) else { return "" }
        return String(texto[r])
    }

    private static func contiene(_ linea: String, _ claves: [String]) -> Bool {
        claves.contains { linea.contains($0) }
    }
}
