import SwiftUI
import SystautoKit

// Los dibujos del garaje: la aguja del consumo, la pieza de cada mantenimiento y el icono de cada tipo de vehículo.
// Van siempre sobre el cuadro oscuro, también en modo claro. Cada uno se dibuja en su lienzo (100×100, 64×40…) y se
// escala al tamaño que toque. Son los mismos que en Android (`Dibujos.kt`). Reglas en docs/diseno-apps.md.

private func polar(_ cx: Double, _ cy: Double, _ radio: Double, _ grados: Double) -> CGPoint {
    let a = grados * .pi / 180
    return CGPoint(x: cx + radio * cos(a), y: cy + radio * sin(a))
}

private func circulo(_ cx: Double, _ cy: Double, _ r: Double) -> Path {
    Path(ellipseIn: CGRect(x: cx - r, y: cy - r, width: r * 2, height: r * 2))
}

private func arco(_ cx: Double, _ cy: Double, _ r: Double, _ desde: Double, _ hasta: Double) -> Path {
    // Con la «y» hacia abajo, `clockwise: false` es el sentido en que crecen los grados.
    Path { $0.addArc(center: CGPoint(x: cx, y: cy), radius: r, startAngle: .degrees(desde), endAngle: .degrees(hasta),
                     clockwise: false) }
}

private func linea(_ puntos: CGPoint...) -> Path {
    Path { $0.addLines(puntos) }
}

private func caja(_ x: Double, _ y: Double, _ ancho: Double, _ alto: Double, _ radio: Double) -> Path {
    Path(roundedRect: CGRect(x: x, y: y, width: ancho, height: alto), cornerRadius: radio)
}

private func redondo(_ grosor: Double) -> StrokeStyle {
    StrokeStyle(lineWidth: grosor, lineCap: .round, lineJoin: .round)
}

// MARK: - La aguja del consumo

/// Aguja de 0 a la escala del resumen: el último depósito, con un punto blanco en la media. Sin datos, apagada.
struct AgujaConsumo: View {
    let consumo: ResumenConsumo?

    var body: some View {
        let parte = consumo.map { min(max($0.ultimo / Double($0.escala), 0), 1) }
        let media = consumo.flatMap { c in c.media.map { min(max($0 / Double(c.escala), 0), 1) } }
        Esfera(aguja: parte ?? 0, encendida: parte != nil, media: media)
            .animation(.spring(response: 0.6, dampingFraction: 0.85), value: parte)
            .aspectRatio(200 / 122, contentMode: .fit)
            .accessibilityHidden(true)
    }

    private struct Esfera: View, Animatable {
        var aguja: Double
        let encendida: Bool
        let media: Double?

        var animatableData: Double {
            get { aguja }
            set { aguja = newValue }
        }

        var body: some View {
            Canvas { g, tam in
                g.scaleBy(x: tam.width / 200, y: tam.width / 200)
                func punto(_ f: Double, _ r: Double) -> CGPoint { polar(100, 106, r, 180 + 180 * f) }
                for k in 0...20 {
                    let mayor = k % 5 == 0
                    let f = Double(k) / 20
                    let color = !encendida ? Color(hex: 0x50535B) : mayor ? .white : Color(hex: 0x7C7F87)
                    g.stroke(linea(punto(f, mayor ? 70 : 77), punto(f, 86)), with: .color(color),
                             style: redondo(mayor ? 4 : 2.5))
                }
                if encendida {
                    g.stroke(linea(punto(aguja, -12), punto(aguja, 60)), with: .color(Cuadro.ambar), style: redondo(6))
                }
                g.fill(circulo(100, 106, 10), with: .color(Color(hex: 0x2E3138)))
                g.stroke(circulo(100, 106, 10), with: .color(encendida ? .white : Color(hex: 0x7C7F87)), lineWidth: 3)
                if let media {
                    let p = punto(media, 93)
                    g.fill(circulo(p.x, p.y, 4.5), with: .color(.white))
                }
            }
        }
    }
}

// MARK: - Las piezas

/// La pieza de un aviso, tan gastada como lo que le queda. Es decorativa: el nombre y el plazo van siempre al lado. Si
/// no se sabe cuánto queda, entera y apagada.
struct DibujoPieza: View {
    let resto: Resto
    let tamano: CGFloat

    var body: some View {
        Lienzo(q: resto.queda ?? 1, hayDato: resto.queda != nil, pieza: resto.pieza, estado: resto.estado,
               fecha: resto.aviso.proximaFecha)
            .animation(.spring(response: 0.6, dampingFraction: 0.85), value: resto.queda)
            .frame(width: tamano, height: tamano)
            .opacity(resto.queda == nil ? 0.45 : 1)
            .accessibilityHidden(true)
    }

    private struct Lienzo: View, Animatable {
        var q: Double
        let hayDato: Bool
        let pieza: Pieza
        let estado: EstadoAviso
        let fecha: FechaDia?

        var animatableData: Double {
            get { q }
            set { q = newValue }
        }

        var body: some View {
            Canvas { g, tam in
                g.scaleBy(x: tam.width / 100, y: tam.width / 100)
                switch pieza {
                case .aceite: aceite(g)
                case .ruedas: rueda(g)
                case .frenos: freno(g)
                case .itv: itv(g)
                case .seguro: seguro(g)
                case .bateria: bateria(g)
                case .aguja: aguja(g)
                }
            }
        }

        private static let hueco = Color(hex: 0x2B2E35)
        private static let borde = Color(hex: 0xE9EAED)
        private static let metal = Color(hex: 0xC9CCD3)

        /// El color de la parte que avisa: el de la pieza si va bien, ámbar si está cerca y rojo si ha vencido.
        private func segun(_ normal: Color) -> Color {
            switch estado {
            case .vencido: Cuadro.rojo
            case .pronto: Cuadro.ambar
            case .alDia: normal
            }
        }

        private func aceite(_ g: GraphicsContext) {
            let gota = Path { p in
                p.move(to: CGPoint(x: 50, y: 6))
                p.addCurve(to: CGPoint(x: 80, y: 62), control1: CGPoint(x: 66, y: 27), control2: CGPoint(x: 80, y: 43))
                p.addArc(center: CGPoint(x: 50, y: 62), radius: 30, startAngle: .zero, endAngle: .degrees(180),
                         clockwise: false)
                p.addCurve(to: CGPoint(x: 50, y: 6), control1: CGPoint(x: 20, y: 43), control2: CGPoint(x: 34, y: 27))
                p.closeSubpath()
            }
            g.fill(gota, with: .color(Self.hueco))
            if q > 0 {
                let y = 90 - q * 72
                let nivel = Path { p in
                    p.move(to: CGPoint(x: 0, y: y + 4))
                    p.addQuadCurve(to: CGPoint(x: 50, y: y + 3), control: CGPoint(x: 25, y: y - 4))
                    p.addQuadCurve(to: CGPoint(x: 100, y: y + 2), control: CGPoint(x: 75, y: y + 10))
                    p.addLine(to: CGPoint(x: 100, y: 100))
                    p.addLine(to: CGPoint(x: 0, y: 100))
                    p.closeSubpath()
                }
                var dentro = g
                dentro.clip(to: gota)
                dentro.fill(nivel, with: .linearGradient(Gradient(colors: [Color(hex: 0xF7C65B), Color(hex: 0xA8650F)]),
                                                         startPoint: CGPoint(x: 0, y: y), endPoint: CGPoint(x: 0, y: 100)))
            }
            g.stroke(gota, with: .color(segun(Self.borde)), lineWidth: 4.5)
            let brillo = Path { p in
                p.move(to: CGPoint(x: 31, y: 60))
                p.addQuadCurve(to: CGPoint(x: 38, y: 75), control: CGPoint(x: 31.5, y: 69))
            }
            g.stroke(brillo, with: .color(.white.opacity(0.55)), style: redondo(4))
            for y in [34.0, 80.0] {
                g.stroke(linea(CGPoint(x: 86, y: y), CGPoint(x: 94, y: y)), with: .color(Color(hex: 0x8E9199)),
                         style: redondo(3.5))
            }
        }

        private func rueda(_ g: GraphicsContext) {
            let alto = 2 + q * 12
            let color = segun(Color(hex: 0xD5D7DC))
            for k in 0..<22 {
                var taco = g
                taco.translateBy(x: 50, y: 50)
                taco.rotate(by: .degrees(Double(k) * 360 / 22))
                taco.fill(caja(-4.2, -34 - alto, 8.4, alto + 3, 2), with: .color(color))
            }
            g.fill(circulo(50, 50, 34), with: .color(Color(hex: 0x17191D)))
            g.stroke(circulo(50, 50, 34), with: .color(Color(hex: 0x3E424B)), lineWidth: 2)
            g.fill(circulo(50, 50, 22), with: .color(Color(hex: 0x30343C)))
            g.stroke(circulo(50, 50, 22), with: .color(Self.metal), lineWidth: 3.5)
            for a in stride(from: -90.0, to: 270, by: 72) {
                var radio = linea(CGPoint(x: 50, y: 50), polar(50, 50, 21, a - 9), polar(50, 50, 21, a + 9))
                radio.closeSubpath()
                g.fill(radio, with: .color(Self.metal))
            }
            g.fill(circulo(50, 50, 5.5), with: .color(Color(hex: 0x17191D)))
        }

        private func freno(_ g: GraphicsContext) {
            g.fill(circulo(44, 50, 39), with: .color(Color(hex: 0xB9BDC6)))
            g.stroke(circulo(44, 50, 39), with: .color(Color(hex: 0xE4E6EA)), lineWidth: 2.5)
            for a in stride(from: 75.0, to: 300, by: 25) {
                let p = polar(44, 50, 29, a)
                g.fill(circulo(p.x, p.y, 2.2), with: .color(Color(hex: 0x4A4E57)))
            }
            g.fill(circulo(44, 50, 17), with: .color(Color(hex: 0x30343C)))
            g.stroke(circulo(44, 50, 17), with: .color(Color(hex: 0x7D818A)), lineWidth: 2)
            g.fill(circulo(44, 50, 5), with: .color(Color(hex: 0xB9BDC6)))
            g.stroke(arco(44, 50, 34, -46, 46), with: .color(Color(hex: 0x22252B)), lineWidth: 19)
            if q > 0 {
                g.stroke(arco(44, 50, 27 + q * 7.5, -42, 42), with: .color(Color(hex: 0xF7C65B)), lineWidth: q * 15)
            }
            g.stroke(arco(44, 50, 46, -46, 46), with: .color(segun(Color(hex: 0x4C7DF0))), style: redondo(10))
        }

        private func itv(_ g: GraphicsContext) {
            let color: UInt32 = switch estado {
            case .vencido: 0xC8372D
            case .pronto: 0xC77C0A
            case .alDia: 0x1F8A5B
            }
            let placa = caja(4, 4, 92, 92, 15)
            g.fill(placa, with: .color(Color(hex: color)))
            g.stroke(placa, with: .color(.white.opacity(0.35)), lineWidth: 2)
            func escribir(_ t: String, _ x: Double, _ y: Double, _ tam: CGFloat, _ alfa: Double = 1) {
                g.draw(Text(verbatim: t).font(.system(size: tam, weight: .bold)).foregroundColor(.white.opacity(alfa)),
                       at: CGPoint(x: x, y: y))
            }
            for m in 1...12 {
                let x = m <= 6 ? 15.0 : 85.0
                let y = 17 + Double((m - 1) % 6) * 13.2
                if m == fecha?.mes {
                    g.fill(circulo(x, y, 7.5), with: .color(Color(hex: 0x0F1013)))
                    g.stroke(circulo(x, y, 7.5), with: .color(.white), lineWidth: 2)
                } else {
                    escribir(String(m), x, y, 9, 0.85)
                }
            }
            escribir("ITV", 50, 27, 18)
            if let fecha { escribir(String(format: "%02d", fecha.anio % 100), 50, 59, 37) }
        }

        private func seguro(_ g: GraphicsContext) {
            let escudo = Path { p in
                p.move(to: CGPoint(x: 50, y: 6))
                p.addLine(to: CGPoint(x: 86, y: 19))
                p.addLine(to: CGPoint(x: 86, y: 46))
                p.addCurve(to: CGPoint(x: 50, y: 94), control1: CGPoint(x: 86, y: 69), control2: CGPoint(x: 71, y: 85))
                p.addCurve(to: CGPoint(x: 14, y: 46), control1: CGPoint(x: 29, y: 85), control2: CGPoint(x: 14, y: 69))
                p.addLine(to: CGPoint(x: 14, y: 19))
                p.closeSubpath()
            }
            g.fill(escudo, with: .color(Self.hueco))
            if q > 0 {
                let y = 94 - q * 88
                var dentro = g
                dentro.clip(to: escudo)
                dentro.fill(Path(CGRect(x: 0, y: y, width: 100, height: 100 - y)),
                            with: .linearGradient(Gradient(colors: [Color(hex: 0x6C9BFF), Color(hex: 0x2B50D8)]),
                                                  startPoint: CGPoint(x: 0, y: y), endPoint: CGPoint(x: 0, y: 100)))
            }
            g.stroke(escudo, with: .color(segun(Self.borde)), style: redondo(4.5))
            if estado == .vencido {
                let grieta = linea(CGPoint(x: 55, y: 12), CGPoint(x: 43, y: 37), CGPoint(x: 58, y: 47),
                                   CGPoint(x: 45, y: 67), CGPoint(x: 51, y: 87))
                g.stroke(grieta, with: .color(Cuadro.rojo), style: redondo(5))
            } else {
                let tic = linea(CGPoint(x: 34, y: 50), CGPoint(x: 46, y: 62), CGPoint(x: 67, y: 38))
                g.stroke(tic, with: .color(.white), style: redondo(7))
            }
        }

        private func bateria(_ g: GraphicsContext) {
            for x in [23.0, 63.0] {
                g.stroke(linea(CGPoint(x: x, y: 12), CGPoint(x: x + 14, y: 12)), with: .color(Self.metal), style: redondo(8))
            }
            let cuerpo = caja(8, 16, 84, 78, 10)
            g.fill(cuerpo, with: .color(Color(hex: 0x1B1D22)))
            g.stroke(cuerpo, with: .color(segun(Self.borde)), lineWidth: 4.5)
            let encendidas = Int((q * 5).rounded(.up))
            for k in 0..<5 {
                g.fill(caja(17, 77 - Double(k) * 13.5, 66, 10, 3),
                       with: .color(Color(hex: k < encendidas ? 0x3FB56F : 0x30343C)))
            }
        }

        /// Para lo que no tiene pieza propia: a la izquierda, recién hecho; a la derecha, toca.
        private func aguja(_ g: GraphicsContext) {
            g.stroke(arco(50, 68, 38, 180, 360), with: .color(Color(hex: 0x3A3E47)), style: redondo(10))
            guard hayDato else { return }
            let grados = 180 + 180 * (1 - q)
            if grados > 181 {
                g.stroke(arco(50, 68, 38, 180, grados), with: .color(segun(Self.borde)), style: redondo(10))
            }
            g.stroke(linea(CGPoint(x: 50, y: 68), polar(50, 68, 25, grados)), with: .color(.white), style: redondo(6))
            g.fill(circulo(50, 68, 7), with: .color(.white))
        }
    }
}

// MARK: - Los vehículos

struct DibujoVehiculo: View {
    let tipo: TipoVehiculo
    let ancho: CGFloat
    var color: Color = .white

    var body: some View {
        let icono = IconoVehiculo.de(tipo)
        Canvas { g, tam in
            g.scaleBy(x: tam.width / IconoVehiculo.ancho, y: tam.width / IconoVehiculo.ancho)
            let trazo = redondo(IconoVehiculo.grosor)
            g.fill(Self.trazado(icono.relleno), with: .color(color), style: FillStyle(eoFill: true))
            g.stroke(Self.trazado(icono.trazo), with: .color(color), style: trazo)
            for r in icono.ruedas {
                let c = circulo(r.x, r.y, r.radio)
                if r.llena { g.fill(c, with: .color(color)) } else { g.stroke(c, with: .color(color), style: trazo) }
            }
        }
        .frame(width: ancho, height: ancho * IconoVehiculo.alto / IconoVehiculo.ancho)
        .accessibilityHidden(true)
    }

    private static func trazado(_ svg: String) -> Path {
        Path { p in
            for paso in PasoTrazado.leer(svg) {
                switch paso {
                case let .mover(x, y): p.move(to: CGPoint(x: x, y: y))
                case let .linea(x, y): p.addLine(to: CGPoint(x: x, y: y))
                case let .curva(x1, y1, x2, y2, x, y):
                    p.addCurve(to: CGPoint(x: x, y: y), control1: CGPoint(x: x1, y: y1), control2: CGPoint(x: x2, y: y2))
                case .cerrar: p.closeSubpath()
                }
            }
        }
    }
}

/// El vehículo en pequeño, para las filas: su foto; si no, el icono de su tipo; y si no se sabe, su inicial.
struct MiniVehiculo: View {
    let vehiculo: Vehiculo
    @State private var imagen: UIImage?

    var body: some View {
        ZStack {
            Estilo.color(de: vehiculo.id)
            if let imagen {
                Image(uiImage: imagen).resizable().scaledToFill()
            } else if let tipo = vehiculo.tipo {
                DibujoVehiculo(tipo: tipo, ancho: 38)
            } else {
                Text(vehiculo.nombre.prefix(1).uppercased()).font(.system(size: 18, weight: .heavy)).foregroundStyle(.white)
            }
        }
        .frame(width: 52, height: 40)
        .clipShape(RoundedRectangle(cornerRadius: 12))
        .cargarFoto(de: vehiculo, en: $imagen)
        .accessibilityHidden(true)
    }
}
