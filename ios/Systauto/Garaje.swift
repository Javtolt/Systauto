import SwiftUI
import SystautoKit

/// El garaje: el vehículo elegido en grande, en un cuadro de instrumentos, y los demás en filas. Tocar una fila lo pone
/// en el cuadro; tocar el cuadro entra en el vehículo. Abajo, los botones de apuntar, siempre del vehículo elegido.
struct Garaje: View {
    @EnvironmentObject private var libreta: Libreta
    @AppStorage(Garaje.claveElegido) private var guardado = ""
    @State private var creando = false

    static let claveElegido = "vehiculoElegido"

    var body: some View {
        let copia = libreta.copia
        let hoy = FechaDia.hoy()
        let elegido = UUID(uuidString: guardado).flatMap(copia.vehiculo) ?? copia.vehiculoMasUrgente(hoy: hoy)
        NavigationStack {
            ScrollView {
                VStack(spacing: 10) {
                    if let elegido {
                        CuadroVehiculo(vehiculo: elegido, copia: copia, hoy: hoy)
                            .id(elegido.id)
                            .transition(.opacity)
                        let otros = copia.vehiculos.filter { $0.id != elegido.id }
                        if !otros.isEmpty { filas(otros, copia, hoy) }
                        GastoDelMes(copia: copia, hoy: hoy)
                    }
                }
                .padding(.horizontal)
                .padding(.top, 4)
                .padding(.bottom, 20)
            }
            .background(FondoVehiculo(color: elegido.map { Estilo.color(de: $0.id) } ?? .clear))
            .overlay {
                if elegido == nil {
                    Vacio(titulo: "Sin vehículos", icono: "car",
                          texto: "Añade tu coche, tu moto o tu bici para empezar a apuntar.") {
                        Button("Añadir vehículo") { creando = true }
                            .buttonStyle(BotonPrincipal())
                            .frame(maxWidth: 240)
                    }
                }
            }
            .navigationTitle("Garaje")
            .navigationDestination(for: UUID.self) { DetalleVehiculo(id: $0) }
            .toolbar {
                Button { creando = true } label: {
                    Image(systemName: "plus")
                        .font(.body.weight(.bold))
                        .foregroundStyle(Color(.systemBackground))
                        .frame(width: 32, height: 32)
                        .background(.primary, in: Circle())
                }
                .accessibilityLabel("Añadir vehículo")
            }
            .refreshable { await libreta.sincronizar() }
            .safeAreaInset(edge: .bottom, spacing: 0) {
                VStack(spacing: 0) {
                    EstadoSincronizacion()
                    if let elegido, elegido.permiso.puedeEditar { BotonesApuntar(vehiculo: elegido) }
                }
            }
            .sheet(isPresented: $creando) { FormVehiculo(vehiculo: nil) }
        }
    }

    private func filas(_ otros: [Vehiculo], _ copia: Copia, _ hoy: FechaDia) -> some View {
        VStack(spacing: 0) {
            ForEach(otros) { v in
                if v.id != otros.first?.id { Divider() }
                Button {
                    withAnimation(.easeInOut(duration: 0.3)) { guardado = v.id.uuidString }
                } label: {
                    FilaVehiculo(vehiculo: v, copia: copia, hoy: hoy)
                }
                .buttonStyle(.plain)
                .accessibilityHint("Ver en grande")
            }
        }
        .tarjetaGaraje()
    }
}

// MARK: - Piezas que comparten el garaje y el vehículo por dentro

/// Resplandor del color del vehículo en lo alto de la pantalla.
struct FondoVehiculo: View {
    @Environment(\.colorScheme) private var modo
    let color: Color

    var body: some View {
        ZStack {
            Color(.systemGroupedBackground)
            RadialGradient(colors: [color.opacity(modo == .dark ? 1 : 0.4), color.opacity(0)],
                           center: UnitPoint(x: 0.5, y: 0.3), startRadius: 0, endRadius: 390)
        }
        .ignoresSafeArea()
    }
}

extension View {
    /// Cuadro de instrumentos: oscuro siempre, también en modo claro.
    func panelOscuro() -> some View {
        let forma = RoundedRectangle(cornerRadius: 28, style: .continuous)
        return frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
            .foregroundStyle(.white)
            .background(Cuadro.fondo, in: forma)
            .overlay(forma.strokeBorder(Cuadro.borde))
            // Los dibujos no crecen con la letra: con la más grande del sistema dejarían de caber.
            .dynamicTypeSize(...DynamicTypeSize.xxLarge)
    }

    /// Tarjeta algo transparente, para que se note el color del fondo.
    func tarjetaGaraje() -> some View {
        background(Estilo.tarjeta.opacity(0.86))
            .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
    }
}

/// Lo que se propone a un vehículo sin avisos. Cada botón abre el aviso ya relleno, a falta de la fecha o los km.
struct BotonesSugerencia: View {
    let vehiculo: Vehiculo
    @State private var elegida: Sugerencia?

    var body: some View {
        HStack(spacing: 8) {
            ForEach(Sugerencia.para(vehiculo.tipo)) { s in
                Button { elegida = s } label: {
                    Text(s.nombre)
                        .font(.subheadline.weight(.semibold))
                        .lineLimit(1)
                        .minimumScaleFactor(0.8)
                        .frame(maxWidth: .infinity, minHeight: 48)
                        .background(Cuadro.boton, in: Capsule())
                }
                .buttonStyle(.plain)
            }
        }
        .sheet(item: $elegida) { s in
            NavigationStack { FormAviso(vehiculo: vehiculo, aviso: nil, sugerencia: s) }
        }
    }
}

/// Los botones de siempre, abajo y fijos. Dicen en qué vehículo se va a apuntar.
struct BotonesApuntar: View {
    let vehiculo: Vehiculo
    @State private var apuntando: TipoRegistro?
    @State private var repostando = false

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Apuntar en \(Text(vehiculo.nombre).fontWeight(.semibold).foregroundColor(.primary))")
                .font(.footnote)
                .foregroundStyle(.secondary)
                .lineLimit(1)
                .padding(.leading, 4)
            HStack(alignment: .top, spacing: 8) {
                boton("Mantenimiento", "wrench.adjustable", principal: true) { apuntando = .mantenimiento }
                boton("Avería", "exclamationmark.triangle") { apuntando = .reparacion }
                if vehiculo.tipo?.reposta ?? true {
                    boton("Repostaje", "fuelpump") { repostando = true }
                }
                boton("Otro gasto", "eurosign") { apuntando = .gasto }
            }
        }
        .padding(.horizontal)
        .padding(.vertical, 10)
        .background(Color(.systemGroupedBackground))
        .overlay(alignment: .top) { Divider() }
        .dynamicTypeSize(...DynamicTypeSize.xxxLarge)
        .sheet(item: $apuntando) { tipo in
            NavigationStack { FormRegistro(vehiculo: vehiculo, registro: nil, tipoInicial: tipo) }
        }
        .sheet(isPresented: $repostando) { Repostaje(vehiculo: vehiculo) }
    }

    private func boton(_ nombre: String, _ icono: String, principal: Bool = false,
                       accion: @escaping () -> Void) -> some View {
        Button(action: accion) {
            VStack(spacing: 4) {
                Image(systemName: icono)
                    .font(.system(size: 18, weight: .semibold))
                    .foregroundStyle(principal ? Color(.systemBackground) : .primary)
                    .frame(maxWidth: .infinity, minHeight: 44)
                    .background(principal ? Color.primary : Color(claro: 0xDEDEE4, oscuro: 0x2E3035), in: Capsule())
                Text(nombre).font(.caption2.weight(.semibold)).lineLimit(1).minimumScaleFactor(0.7)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

/// Principio y final de la escala, bajo la aguja.
struct EscalaAguja: View {
    let final: Int

    var body: some View {
        HStack {
            Text("0")
            Spacer()
            Text(String(final))
        }
        .font(.caption2)
        .foregroundStyle(Cuadro.gris)
        .padding(.horizontal, 10)
        .accessibilityHidden(true)
    }
}

// MARK: - El cuadro

private struct CuadroVehiculo: View {
    let vehiculo: Vehiculo
    let copia: Copia
    let hoy: FechaDia

    private var reposta: Bool { vehiculo.tipo?.reposta ?? true }

    var body: some View {
        let restos = copia.restos(de: vehiculo.id, hoy: hoy)
        let consumo = reposta ? ResumenConsumo(copia.consumos[vehiculo.id]) : nil
        // En el centro, el consumo; lo que no reposta enseña ahí su aviso más urgente.
        let enGrande = reposta ? nil : restos.first
        let pequenos = Array((enGrande == nil ? restos : Array(restos.dropFirst())).prefix(3))
        VStack(spacing: 0) {
            NavigationLink(value: vehiculo.id) {
                VStack(spacing: 12) {
                    cabecera
                    HStack(spacing: 18) {
                        dibujo(consumo, enGrande).frame(width: 138)
                        texto(consumo, enGrande, sinAvisos: restos.isEmpty)
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }
                    if !pequenos.isEmpty {
                        VStack(spacing: 11) {
                            Cuadro.borde.frame(height: 1)
                            HStack(spacing: 8) {
                                ForEach(pequenos) { AvisoPequeno(resto: $0) }
                                ForEach(pequenos.count..<3, id: \.self) { _ in Color.clear.frame(maxWidth: .infinity, maxHeight: 1) }
                            }
                            Cuadro.borde.frame(height: 1)
                        }
                    }
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            if restos.isEmpty && vehiculo.permiso.puedeEditar {
                BotonesSugerencia(vehiculo: vehiculo).padding(.top, 14)
            }
            NavigationLink(value: vehiculo.id) {
                HStack {
                    if let km = copia.odometroActual(de: vehiculo.id, en: vehiculo.unidadDistancia) {
                        Rodillos(km: km, unidad: vehiculo.unidadDistancia)
                    } else {
                        Text("Sin km apuntados").font(.footnote).foregroundStyle(Cuadro.gris)
                    }
                    Spacer()
                    Label("Abrir", systemImage: "chevron.right")
                        .labelStyle(TextoYFlecha())
                        .font(.subheadline.weight(.semibold))
                        .padding(.horizontal, 13)
                        .padding(.vertical, 7)
                        .background(Cuadro.boton, in: Capsule())
                }
                .padding(.top, 13)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
        }
        .padding(.horizontal, 18)
        .padding(.vertical, 16)
        .panelOscuro()
    }

    private var cabecera: some View {
        HStack(spacing: 10) {
            Text(vehiculo.nombre).font(.title2.weight(.heavy)).lineLimit(1)
            Spacer(minLength: 0)
            if let m = vehiculo.matricula { PlacaMatricula(texto: m, color: .white) }
        }
    }

    @ViewBuilder private func dibujo(_ consumo: ResumenConsumo?, _ enGrande: Resto?) -> some View {
        if let enGrande {
            DibujoPieza(resto: enGrande, tamano: 96)
        } else if !reposta, let tipo = vehiculo.tipo {
            DibujoVehiculo(tipo: tipo, ancho: 116).padding(.vertical, 8)
        } else {
            VStack(spacing: 2) {
                AgujaConsumo(consumo: consumo)
                if let consumo { EscalaAguja(final: consumo.escala) }
            }
        }
    }

    @ViewBuilder private func texto(_ consumo: ResumenConsumo?, _ enGrande: Resto?, sinAvisos: Bool) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            if let enGrande {
                Text("Lo próximo").font(.footnote).foregroundStyle(Cuadro.gris)
                Text(enGrande.aviso.titulo).font(.title3.weight(.bold)).lineLimit(2)
                Text(enGrande.plazo.texto()).font(.headline).foregroundStyle(Cuadro.color(enGrande.estado))
            } else if let consumo {
                Text(consumo.unidad == .kwh ? "Última carga" : "Último depósito")
                    .font(.footnote).foregroundStyle(Cuadro.gris)
                Text(Formato.cifra(consumo.ultimo))
                    .font(.system(size: 40, weight: .heavy).monospacedDigit())
                Text(Formato.unidadConsumo(consumo.unidad)).font(.footnote).foregroundStyle(Cuadro.gris)
                if let media = consumo.media {
                    HStack(spacing: 6) {
                        Circle().fill(.white).frame(width: 7, height: 7)
                        Text("media \(Formato.cifra(media))").font(.footnote).foregroundStyle(Cuadro.gris)
                    }
                }
            } else if sinAvisos {
                Text("¿Qué le toca?").font(.title3.weight(.bold))
                Text("Pon una fecha o unos km y te avisa.").font(.footnote).foregroundStyle(Cuadro.gris)
            } else {
                Text("Sin consumo aún").font(.headline)
                Text("Sale con dos repostajes llenando el depósito y apuntando los km.")
                    .font(.footnote).foregroundStyle(Cuadro.gris)
            }
        }
    }
}

private struct TextoYFlecha: LabelStyle {
    func makeBody(configuration: Configuration) -> some View {
        HStack(spacing: 5) {
            configuration.title
            configuration.icon.font(.caption.weight(.bold))
        }
    }
}

private struct AvisoPequeno: View {
    let resto: Resto

    var body: some View {
        HStack(spacing: 7) {
            DibujoPieza(resto: resto, tamano: 36)
            VStack(alignment: .leading, spacing: 0) {
                Text(Formato.nombreCorto(resto)).font(.footnote.weight(.bold))
                Text(Formato.plazoCorto(resto.plazo))
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(Cuadro.color(resto.estado))
            }
            .lineLimit(1)
            .minimumScaleFactor(0.75)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityElement(children: .combine)
    }
}

/// Los km como en el cuentakilómetros del coche. Con más de seis cifras, en texto.
private struct Rodillos: View {
    let km: Int
    let unidad: UnidadDistancia

    var body: some View {
        let cifras = String(km)
        HStack(spacing: 8) {
            if cifras.count > 6 {
                Text(cifras).font(.system(size: 22, weight: .bold).monospacedDigit())
            } else {
                let ceros = 6 - cifras.count
                let todas = Array(String(repeating: "0", count: ceros) + cifras)
                HStack(spacing: 3) {
                    ForEach(todas.indices, id: \.self) { i in
                        Text(String(todas[i]))
                            .font(.system(size: 22, weight: .bold).monospacedDigit())
                            .foregroundStyle(i < ceros ? Color(hex: 0x6A6C72) : .white)
                            .frame(width: 25, height: 36)
                            .background(Self.cilindro, in: RoundedRectangle(cornerRadius: 6))
                    }
                }
            }
            Text(unidad.rawValue).font(.footnote).foregroundStyle(Cuadro.gris)
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Formato.distancia(km, unidad) ?? "")
    }

    private static let cilindro = LinearGradient(
        stops: [.init(color: Color(hex: 0x0A0A0B), location: 0), .init(color: Color(hex: 0x34363B), location: 0.48),
                .init(color: Color(hex: 0x2A2C30), location: 0.52), .init(color: Color(hex: 0x08080A), location: 1)],
        startPoint: .top, endPoint: .bottom)
}

// MARK: - Los demás y el gasto

private struct FilaVehiculo: View {
    let vehiculo: Vehiculo
    let copia: Copia
    let hoy: FechaDia

    var body: some View {
        let primero = copia.restos(de: vehiculo.id, hoy: hoy).first
        HStack(spacing: 12) {
            MiniVehiculo(vehiculo: vehiculo)
            VStack(alignment: .leading, spacing: 1) {
                Text(vehiculo.nombre).font(.headline).lineLimit(1)
                let detalle = [
                    Formato.distancia(copia.odometroActual(de: vehiculo.id, en: vehiculo.unidadDistancia), vehiculo.unidadDistancia),
                    Formato.permiso(vehiculo.permiso),
                ].compactMap { $0 }.joined(separator: " · ")
                if !detalle.isEmpty {
                    Text(detalle).font(.footnote).foregroundStyle(.secondary).lineLimit(1)
                }
            }
            Spacer(minLength: 0)
            VStack(alignment: .trailing, spacing: 1) {
                Text(primero.map(Formato.nombreCorto) ?? "Sin avisos").fontWeight(.bold)
                if let primero { Text(primero.plazo.texto()) }
            }
            .font(.footnote)
            .lineLimit(1)
            .foregroundStyle(Estilo.color(primero?.estado ?? .alDia))
        }
        .padding(.leading, 10)
        .padding(.trailing, 16)
        .padding(.vertical, 9)
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }
}

/// Lo gastado este mes entre todos los vehículos: un total por moneda, sin sumar nunca monedas distintas.
private struct GastoDelMes: View {
    let copia: Copia
    let hoy: FechaDia

    var body: some View {
        let gastos = copia.gastoDelMes(hoy: hoy)
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .firstTextBaseline) {
                VStack(alignment: .leading, spacing: 0) {
                    Text(hoy.instante().formatted(.dateTime.month(.wide)).capitalized(with: .current))
                        .font(.subheadline.weight(.semibold))
                    if copia.vehiculos.count > 1 {
                        Text("todos los vehículos").font(.footnote).foregroundStyle(.secondary)
                    }
                }
                Spacer()
                VStack(alignment: .trailing, spacing: 0) {
                    if gastos.isEmpty { total(0, copia.cuenta?.moneda) }
                    ForEach(gastos) { total($0.total, $0.moneda) }
                }
            }
            ForEach(gastos) { Reparto(gasto: $0) }
        }
        .padding(.horizontal, 18)
        .padding(.vertical, 12)
        .tarjetaGaraje()
    }

    private func total(_ centimos: Int, _ moneda: String?) -> some View {
        Text(Formato.importe(centimos, moneda) ?? "").font(.title2.weight(.bold).monospacedDigit())
    }

    private struct Reparto: View {
        let gasto: GastoMes

        var body: some View {
            let partes = [("Mantenimiento", gasto.mantenimiento, Estilo.acento),
                          ("Combustible", gasto.combustible, Color(claro: 0x8E939B, oscuro: 0x7C8089)),
                          ("Otros", gasto.otros, Color(claro: 0xC9CDD4, oscuro: 0x4A4D54))].filter { $0.1 > 0 }
            VStack(spacing: 6) {
                GeometryReader { hueco in
                    let ancho = hueco.size.width - CGFloat(max(partes.count - 1, 0)) * 3
                    HStack(spacing: 3) {
                        ForEach(partes, id: \.0) { p in
                            Capsule().fill(p.2).frame(width: max(ancho * Double(p.1) / Double(max(gasto.total, 1)), 3))
                        }
                    }
                }
                .frame(height: 8)
                .accessibilityHidden(true)
                ForEach(partes, id: \.0) { p in
                    HStack(spacing: 7) {
                        Circle().fill(p.2).frame(width: 7, height: 7)
                        Text(p.0)
                        Spacer()
                        Text(Formato.importe(p.1, gasto.moneda) ?? "").monospacedDigit()
                    }
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                }
            }
        }
    }
}
