import Foundation

/// Dibujo de cada tipo de vehículo en un lienzo de 64×40, igual en iPhone, Android y la web. Son trazados con órdenes
/// absolutas de SVG (solo M, L, C y Z).
public struct IconoVehiculo: Sendable {
    public struct Rueda: Sendable {
        public let x, y, radio: Double
        public let llena: Bool
    }

    /// Se rellena con la regla par-impar: las ventanas quedan huecas. Puede ir vacío.
    public let relleno: String
    /// Línea de `grosor`, con extremos redondos. Puede ir vacío.
    public let trazo: String
    public let ruedas: [Rueda]

    public static let ancho = 64.0
    public static let alto = 40.0
    public static let grosor = 3.2

    public static func de(_ tipo: TipoVehiculo) -> IconoVehiculo {
        switch tipo {
        case .coche:
            return IconoVehiculo(
                relleno: "M4 25C4 21 7 19.5 12 18.5L19 17L26.5 9.5C28 8 30 7 32.5 7L42 7C45 7 47 8 48.7 10" +
                "L53.5 16.5L57 17.8C59.5 18.8 60.5 20.5 60.5 23L60.5 27C60.5 29 59.5 30 57.5 30L55.5 30" +
                "C55.5 25.86 52.14 22.5 48 22.5C43.86 22.5 40.5 25.86 40.5 30L24.5 30" +
                "C24.5 25.86 21.14 22.5 17 22.5C12.86 22.5 9.5 25.86 9.5 30L6.5 30C4.8 30 4 29 4 27.5Z" +
                "M24 17L29.5 11.5C30.3 10.8 31 10.5 32 10.5L36 10.5L36 17ZM39 10.5L42 10.5" +
                "C43.5 10.5 44.5 11 45.5 12.2L49 17L39 17Z",
                trazo: "",
                ruedas: [Rueda(x: 17, y: 30, radio: 5.5, llena: true),
                         Rueda(x: 48, y: 30, radio: 5.5, llena: true)])
        case .furgoneta:
            return IconoVehiculo(
                relleno: "M4 27L4 22C4 20 5 19 6.5 18.3L11 16.5L17 8C18 6.5 19.5 5.5 22 5.5L56 5.5" +
                "C59 5.5 60.5 7 60.5 10L60.5 27C60.5 29 59.5 30 57.5 30L56.5 30" +
                "C56.5 25.86 53.14 22.5 49 22.5C44.86 22.5 41.5 25.86 41.5 30L24.5 30" +
                "C24.5 25.86 21.14 22.5 17 22.5C12.86 22.5 9.5 25.86 9.5 30L6.5 30C4.8 30 4 29 4 27Z" +
                "M15.4 16.5L20 9.9C20.5 9.2 21 9 22 9L28 9L28 16.5Z",
                trazo: "",
                ruedas: [Rueda(x: 17, y: 30, radio: 5.5, llena: true),
                         Rueda(x: 49, y: 30, radio: 5.5, llena: true)])
        case .camion:
            return IconoVehiculo(
                relleno: "M4 28L4 19C4 17.5 4.4 16.6 5.2 15.6L9 10.4C10 9 11 8.5 12.7 8.5L20.5 8.5L20.5 30" +
                "L19.8 30C19.8 26.24 16.76 23.2 13 23.2C9.24 23.2 6.2 26.24 6.2 30L5.5 30" +
                "C4.5 30 4 29.3 4 28ZM7.8 17.5L11.3 12.6C11.7 12 12.2 11.8 12.9 11.8L17 11.8L17 17.5Z" +
                "M23 5C23 4 23.7 3.5 24.5 3.5L59 3.5C60 3.5 60.5 4 60.5 5L60.5 24L23 24Z",
                trazo: "",
                ruedas: [Rueda(x: 13, y: 31, radio: 4.8, llena: true),
                         Rueda(x: 38, y: 31, radio: 4.8, llena: true),
                         Rueda(x: 51, y: 31, radio: 4.8, llena: true)])
        case .moto:
            return IconoVehiculo(
                relleno: "M22.5 17C26 12.5 33 12 36.5 16L52.5 13.5C54.5 13.3 55 15 53.5 16.3L43.5 22.5L40 29.5" +
                "L28.5 29.5Z",
                trazo: "M12.5 28L21.5 9L27 9M38 27.5L51.5 28",
                ruedas: [Rueda(x: 12.5, y: 28, radio: 8, llena: false),
                         Rueda(x: 51.5, y: 28, radio: 8, llena: false)])
        case .bicicleta:
            return IconoVehiculo(
                relleno: "",
                trazo: "M13 27L21 6.5L16 6.5M19 13L40 13M20 13L32 27L39 9M35.5 8.5L43.5 8.5M32 27L51 27L40 13",
                ruedas: [Rueda(x: 13, y: 27, radio: 9, llena: false),
                         Rueda(x: 51, y: 27, radio: 9, llena: false)])
        case .patinete:
            return IconoVehiculo(
                relleno: "",
                trazo: "M16 4.5L26 4.5M21 4.5L15.5 26.5M13.5 28L20.5 27.5L24 29.5L45 29.5L51 28",
                ruedas: [Rueda(x: 13, y: 32, radio: 4.6, llena: true),
                         Rueda(x: 52, y: 32, radio: 4.6, llena: true)])
        }
    }
}

/// Un paso de un trazado SVG de los de `IconoVehiculo`.
public enum PasoTrazado: Equatable, Sendable {
    case mover(Double, Double)
    case linea(Double, Double)
    case curva(Double, Double, Double, Double, Double, Double)
    case cerrar

    /// Lee órdenes absolutas M, L, C y Z. Lo que no entiende lo salta: los trazados son fijos y tienen su prueba.
    public static func leer(_ svg: String) -> [PasoTrazado] {
        var pasos: [PasoTrazado] = []
        var orden: Character?
        var numeros = ""
        func anotar() {
            guard let orden else { return }
            let n = numeros.split(separator: " ").compactMap { Double($0) }
            switch (orden, n.count) {
            case ("M", 2): pasos.append(.mover(n[0], n[1]))
            case ("L", 2): pasos.append(.linea(n[0], n[1]))
            case ("C", 6): pasos.append(.curva(n[0], n[1], n[2], n[3], n[4], n[5]))
            case ("Z", 0): pasos.append(.cerrar)
            default: break
            }
        }
        for c in svg {
            if "MLCZ".contains(c) {
                anotar()
                orden = c
                numeros = ""
            } else {
                numeros.append(c)
            }
        }
        anotar()
        return pasos
    }
}
