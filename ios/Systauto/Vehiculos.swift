import PhotosUI
import SwiftUI
import SystautoKit

/// Una línea discreta abajo cuando algo no va: sin conexión, sesión caducada o cambios rechazados.
struct EstadoSincronizacion: View {
    @EnvironmentObject private var libreta: Libreta

    var body: some View {
        if let aviso = libreta.aviso {
            Label(aviso, systemImage: "icloud.slash")
                .font(.footnote)
                .foregroundStyle(.secondary)
                .padding(.horizontal)
                .padding(.vertical, 8)
                .frame(maxWidth: .infinity)
                .background(.bar)
        } else if !libreta.copia.problemas.isEmpty {
            Label("El servidor rechazó \(libreta.copia.problemas.count) cambio(s). Mira Ajustes.",
                  systemImage: "exclamationmark.triangle")
                .font(.footnote)
                .padding(.horizontal)
                .padding(.vertical, 8)
                .frame(maxWidth: .infinity)
                .background(.bar)
        }
    }
}

/// El vehículo por dentro: su foto de fondo, el combustible con su aguja y su gráfica, y cada aviso con su pieza.
/// Debajo, los últimos apuntes. Abajo, fijos, los mismos botones de apuntar que en el garaje.
struct DetalleVehiculo: View {
    @EnvironmentObject private var libreta: Libreta
    @Environment(\.dismiss) private var cerrar
    let id: UUID

    @State private var editando = false
    @State private var apuntando: TipoRegistro?
    @State private var confirmarBorrado = false
    @State private var haciendoFoto = false
    @State private var fotoElegida: PhotosPickerItem?
    @State private var quitandoFoto = false
    @State private var subiendoFoto = false
    @State private var errorFoto: String?

    var body: some View {
        if let v = libreta.copia.vehiculo(id) {
            contenido(v)
        } else {
            Vacio(titulo: "Este vehículo ya no está", icono: "car")
        }
    }

    private func contenido(_ v: Vehiculo) -> some View {
        let puedeEditar = v.permiso.puedeEditar
        return ScrollView {
            VStack(alignment: .leading, spacing: 10) {
                cabecera(v)
                if v.tipo?.reposta ?? true {
                    TarjetaCombustible(vehiculo: v, consumo: ResumenConsumo(libreta.copia.consumos[id]))
                }
                RejillaPiezas(vehiculo: v, restos: libreta.copia.restos(de: id, hoy: FechaDia.hoy()))
                apuntes(v)
            }
            .padding(.horizontal)
            .padding(.top, v.fotoUrl == nil ? 0 : 84)
            .padding(.bottom, 20)
            .background(alignment: .top) {
                // Sube por detrás de la barra y se funde con el fondo por abajo.
                FotoVehiculo(vehiculo: v, alto: 320)
                    .mask(LinearGradient(stops: [.init(color: .black.opacity(0.5), location: 0),
                                                 .init(color: .black, location: 0.35),
                                                 .init(color: .black, location: 0.5),
                                                 .init(color: .clear, location: 1)],
                                         startPoint: .top, endPoint: .bottom))
                    .offset(y: -110)
                    .allowsHitTesting(false)
            }
        }
        .background(FondoVehiculo(color: Estilo.color(de: id)))
        .navigationTitle(v.nombre)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            // El nombre ya va en grande en la cabecera; arriba no se repite.
            ToolbarItem(placement: .principal) { Text("") }
            if puedeEditar {
                ToolbarItem(placement: .primaryAction) {
                    Menu("Más", icono: "ellipsis.circle") {
                        MenuFotoVehiculo(vehiculo: v, haciendoFoto: $haciendoFoto, elegida: $fotoElegida,
                                         quitando: $quitandoFoto)
                        Button("Apuntar los km", icono: Formato.icono(.lectura)) { apuntando = .lectura }
                        if v.tipo?.reposta ?? true {
                            Button("Repostaje sin fotos", icono: Formato.icono(.repostaje)) { apuntando = .repostaje }
                        }
                        Button("Editar vehículo", icono: "pencil") { editando = true }
                        if v.permiso == .propietario {
                            Button("Borrar vehículo", icono: "trash", role: .destructive) {
                                confirmarBorrado = true
                            }
                        }
                    }
                }
            }
        }
        .safeAreaInset(edge: .bottom, spacing: 0) {
            VStack(spacing: 0) {
                EstadoSincronizacion()
                if puedeEditar { BotonesApuntar(vehiculo: v) }
            }
        }
        .refreshable { await libreta.sincronizar() }
        .sheet(isPresented: $editando) { FormVehiculo(vehiculo: v) }
        .sheet(item: $apuntando) { tipo in
            NavigationStack { FormRegistro(vehiculo: v, registro: nil, tipoInicial: tipo) }
        }
        .confirmationDialog("¿Borrar «\(v.nombre)» con todo su historial?", isPresented: $confirmarBorrado,
                            titleVisibility: .visible) {
            Button("Borrar", role: .destructive) {
                if libreta.hacer(.borrarVehiculo(v.id)) { cerrar() }
            }
        }
        .confirmationDialog("¿Quitar la foto de «\(v.nombre)»?", isPresented: $quitandoFoto, titleVisibility: .visible) {
            Button("Quitar foto", role: .destructive) { cambiarFoto(nil) }
        }
        .fullScreenCover(isPresented: $haciendoFoto) {
            Camara { imagen in
                haciendoFoto = false
                if let imagen { cambiarFoto(imagen) }
            }
            .ignoresSafeArea()
        }
        .onChange(of: fotoElegida) { elegida in
            guard let elegida else { return }
            fotoElegida = nil
            Task {
                // Las de la fototeca suelen ser HEIC: `UIImage` las lee y `FotosVehiculo.jpeg` las pasa a JPEG.
                if let datos = try? await elegida.loadTransferable(type: Data.self), let imagen = UIImage(data: datos) {
                    cambiarFoto(imagen)
                } else {
                    errorFoto = "No se ha podido abrir esa foto."
                }
            }
        }
        .overlay {
            if subiendoFoto {
                ProgressView("Subiendo la foto…")
                    .padding(20)
                    .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 16))
            }
        }
        .alert("No se ha podido cambiar la foto", isPresented: Binding(get: { errorFoto != nil },
                                                                       set: { if !$0 { errorFoto = nil } })) {
            Button("Vale", role: .cancel) {}
        } message: {
            Text(errorFoto ?? "")
        }
    }

    private func cambiarFoto(_ imagen: UIImage?) {
        subiendoFoto = true
        Task {
            errorFoto = await libreta.cambiarFoto(id, imagen: imagen)
            subiendoFoto = false
        }
    }

    private func cabecera(_ v: Vehiculo) -> some View {
        HStack(spacing: 10) {
            VStack(alignment: .leading, spacing: 2) {
                Text(v.nombre).font(.largeTitle.weight(.heavy)).lineLimit(2)
                let detalle = [
                    Formato.distancia(libreta.copia.odometroActual(de: id, en: v.unidadDistancia), v.unidadDistancia),
                    Formato.limpio([v.marca, v.modelo].compactMap { $0 }.joined(separator: " ")),
                    Formato.permiso(v.permiso),
                ].compactMap { $0 }.joined(separator: " · ")
                if !detalle.isEmpty { Text(detalle).font(.subheadline.weight(.semibold)) }
            }
            Spacer(minLength: 0)
            if let m = v.matricula { PlacaMatricula(texto: m) }
        }
        .padding(.horizontal, 4)
    }

    private func apuntes(_ v: Vehiculo) -> some View {
        let registros = libreta.copia.registros(de: id)
        return VStack(alignment: .leading, spacing: 8) {
            Text("Últimos apuntes").font(.headline).padding(.leading, 4).padding(.top, 10)
            LazyVStack(alignment: .leading, spacing: 0) {
                if registros.isEmpty {
                    Text("Aún no hay nada apuntado.").foregroundStyle(.secondary).padding(16)
                }
                ForEach(registros) { r in
                    if r.id != registros.first?.id { Divider().padding(.leading, 16) }
                    NavigationLink {
                        FormRegistro(vehiculo: v, registro: r)
                    } label: {
                        FilaRegistro(registro: r)
                            .padding(.horizontal, 16)
                            .padding(.vertical, 11)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .contextMenu {
                        if v.permiso.puedeEditar {
                            Button("Borrar", icono: "trash", role: .destructive) { libreta.hacer(.borrarRegistro(r.id)) }
                        }
                    }
                }
            }
            .background(Estilo.tarjeta)
            .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
        }
    }
}

extension TipoRegistro: @retroactive Identifiable {
    public var id: String { rawValue }
}

/// La aguja con el último depósito y las barras de los últimos siete.
private struct TarjetaCombustible: View {
    let vehiculo: Vehiculo
    let consumo: ResumenConsumo?

    var body: some View {
        let electrico = consumo.map { $0.unidad == .kwh } ?? (vehiculo.combustible == .electrico)
        VStack(alignment: .leading, spacing: 8) {
            Label(electrico ? "Electricidad" : "Combustible", systemImage: electrico ? "bolt.fill" : "fuelpump.fill")
                .font(.subheadline.weight(.semibold))
            HStack(alignment: consumo == nil ? .center : .bottom, spacing: 16) {
                VStack(spacing: 2) {
                    AgujaConsumo(consumo: consumo)
                    if let consumo {
                        EscalaAguja(final: consumo.escala)
                        HStack(alignment: .firstTextBaseline, spacing: 4) {
                            Text(Formato.cifra(consumo.ultimo)).font(.title2.weight(.heavy).monospacedDigit())
                            Text(Formato.unidadConsumo(consumo.unidad)).font(.caption).foregroundStyle(Cuadro.gris)
                        }
                        .lineLimit(1)
                        .minimumScaleFactor(0.8)
                    }
                }
                .frame(width: 138)
                if let consumo {
                    VStack(spacing: 6) {
                        Barras(valores: consumo.ultimos)
                        Text(pie(consumo)).font(.caption2).foregroundStyle(Cuadro.gris).multilineTextAlignment(.center)
                    }
                    .frame(maxWidth: .infinity)
                } else {
                    Text("El consumo sale con dos repostajes llenando el depósito y apuntando los km.")
                        .font(.subheadline).foregroundStyle(Cuadro.gris)
                }
            }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 14)
        .panelOscuro()
    }

    private func pie(_ c: ResumenConsumo) -> String {
        let cuantos = c.ultimos.count == 1 ? "tu primer depósito" : "últimos \(c.ultimos.count) depósitos"
        return cuantos + (c.media.map { " · media \(Formato.cifra($0))" } ?? "")
    }

    /// Una barra por depósito, desde cero y con su cifra encima; la última, en ámbar.
    private struct Barras: View {
        let valores: [Double]

        var body: some View {
            let maximo = max(valores.max() ?? 0, 0.1)
            HStack(alignment: .bottom, spacing: 5) {
                ForEach(valores.indices, id: \.self) { i in
                    let ultima = i == valores.count - 1
                    VStack(spacing: 3) {
                        Text(Formato.cifra(valores[i]))
                            .font(.system(size: 10, weight: .semibold).monospacedDigit())
                            .foregroundStyle(ultima ? .white : Cuadro.gris)
                            .lineLimit(1)
                            .minimumScaleFactor(0.7)
                        RoundedRectangle(cornerRadius: 5)
                            .fill(ultima ? Cuadro.ambar : Cuadro.barra)
                            .frame(height: max(56 * valores[i] / maximo, 3))
                    }
                    .frame(maxWidth: .infinity)
                }
            }
        }
    }
}

/// Los avisos, de tres en tres, cada uno con su pieza. Tocar uno lo abre: ahí se cambia o se marca como hecho.
private struct RejillaPiezas: View {
    let vehiculo: Vehiculo
    let restos: [Resto]
    @AppStorage("piezasExplicadas") private var explicadas = false
    @State private var creando = false

    private static let columnas = Array(repeating: GridItem(.flexible(), spacing: 9, alignment: .top), count: 3)

    var body: some View {
        let puedeEditar = vehiculo.permiso.puedeEditar
        VStack(alignment: .leading, spacing: 9) {
            if restos.isEmpty {
                VStack(alignment: .leading, spacing: 4) {
                    Text(puedeEditar ? "¿Qué le toca?" : "Sin avisos").font(.title3.weight(.bold))
                    if puedeEditar {
                        Text("Pon una fecha o unos km y te avisa.").font(.subheadline).foregroundStyle(Cuadro.gris)
                        BotonesSugerencia(vehiculo: vehiculo).padding(.top, 10)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(16)
                .panelOscuro()
            }
            LazyVGrid(columns: Self.columnas, spacing: 9) {
                ForEach(restos) { r in
                    NavigationLink {
                        FormAviso(vehiculo: vehiculo, aviso: r.aviso)
                    } label: {
                        celda(r)
                    }
                    .buttonStyle(.plain)
                }
                if puedeEditar {
                    Button { creando = true } label: { celdaNueva }.buttonStyle(.plain)
                }
            }
            if !restos.isEmpty && !explicadas {
                HStack {
                    Text("Los dibujos enseñan el tiempo o los km que faltan. No miden el desgaste real.")
                        .font(.footnote).foregroundStyle(.secondary)
                    Spacer(minLength: 8)
                    Button("Entendido") { withAnimation { explicadas = true } }.font(.footnote.weight(.semibold))
                }
                .padding(.horizontal, 4)
            }
        }
        .sheet(isPresented: $creando) { NavigationStack { FormAviso(vehiculo: vehiculo, aviso: nil) } }
    }

    private func celda(_ r: Resto) -> some View {
        VStack(spacing: 2) {
            DibujoPieza(resto: r, tamano: 68).padding(.bottom, 6)
            Text(r.aviso.titulo).font(.footnote.weight(.bold)).lineLimit(2)
            Text(r.plazo.texto()).font(.caption.weight(.semibold)).foregroundStyle(Cuadro.color(r.estado)).lineLimit(2)
        }
        .multilineTextAlignment(.center)
        .padding(.horizontal, 6)
        .padding(.vertical, 13)
        .frame(minHeight: 150, alignment: .top)
        .panelOscuro()
        .accessibilityElement(children: .combine)
    }

    private var celdaNueva: some View {
        VStack(spacing: 8) {
            Image(systemName: "plus").font(.system(size: 26, weight: .semibold)).frame(width: 68, height: 68)
            Text("Añadir aviso").font(.footnote.weight(.semibold)).multilineTextAlignment(.center)
        }
        .foregroundStyle(Cuadro.gris)
        .padding(.vertical, 13)
        .frame(minHeight: 150, alignment: .top)
        .panelOscuro()
    }
}

struct FilaRegistro: View {
    let registro: Registro

    var body: some View {
        HStack(alignment: .firstTextBaseline) {
            Image(systemName: Formato.icono(registro.tipo))
                .foregroundStyle(.secondary)
                .frame(width: 24)
            VStack(alignment: .leading, spacing: 2) {
                Text(registro.titulo ?? Formato.nombre(registro.tipo))
                Text([Formato.fecha(registro.fecha), Formato.distancia(registro.odometro, registro.unidadDistancia)]
                    .compactMap { $0 }.joined(separator: " · "))
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }
            Spacer()
            if let importe = Formato.importe(registro.importeCentimos, registro.moneda) {
                Text(importe).monospacedDigit()
            }
        }
    }
}

struct FormVehiculo: View {
    @EnvironmentObject private var libreta: Libreta
    @Environment(\.dismiss) private var cerrar
    let vehiculo: Vehiculo?

    /// Los que ya había pueden no tenerlo: se quedan sin tipo hasta que se elija.
    @State private var tipo: TipoVehiculo?
    @State private var nombre = ""
    @State private var marca = ""
    @State private var modelo = ""
    @State private var anio = ""
    @State private var combustible: Combustible?
    @State private var unidad: UnidadDistancia = .km
    @State private var matricula = ""
    @State private var bastidor = ""

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    ElegirTipo(tipo: $tipo)
                }
                Section {
                    TextField("Nombre (p. ej. «Coche de diario»)", text: $nombre)
                    TextField("Marca", text: $marca)
                    TextField("Modelo", text: $modelo)
                    TextField("Año", text: $anio).keyboardType(.numberPad)
                }
                Section {
                    if tipo?.reposta ?? true {
                        Picker("Combustible", selection: $combustible) {
                            Text("Sin indicar").tag(Combustible?.none)
                            ForEach(Combustible.allCases, id: \.self) { Text(Formato.nombre($0)).tag(Combustible?.some($0)) }
                        }
                    }
                    Picker("Distancia en", selection: $unidad) {
                        Text("Kilómetros").tag(UnidadDistancia.km)
                        Text("Millas").tag(UnidadDistancia.mi)
                    }
                }
                Section {
                    TextField("Matrícula", text: $matricula).textInputAutocapitalization(.characters)
                    TextField("Bastidor (VIN)", text: $bastidor).textInputAutocapitalization(.characters)
                } footer: {
                    Text("Opcional. Se quedan en tu servidor.")
                }
            }
            .navigationTitle(vehiculo == nil ? "Nuevo vehículo" : "Editar vehículo")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancelar") { cerrar() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Guardar", action: guardar).disabled(Formato.limpio(nombre) == nil || !anioValido || !textosValidos)
                }
            }
            .onAppear(perform: cargar)
        }
    }

    /// Las mismas reglas que el servidor: hasta el año que viene más uno.
    private var anioValido: Bool {
        guard let a = Formato.limpio(anio) else { return true }
        let maximo = Calendar.current.component(.year, from: Date()) + 2
        return Int(a).map { (1886...maximo).contains($0) } ?? false
    }

    /// Los largos del servidor (la matrícula y el bastidor se miden ya en mayúsculas, como se guardan).
    private var textosValidos: Bool {
        Formato.cabe(nombre, en: 100) && Formato.cabe(marca, en: 100) && Formato.cabe(modelo, en: 100)
            && Formato.cabe(matricula, en: 20, mayusculas: true) && Formato.cabe(bastidor, en: 32, mayusculas: true)
    }

    private func cargar() {
        guard let v = vehiculo else {
            tipo = .coche
            unidad = libreta.copia.cuenta?.unidadDistancia ?? .km
            return
        }
        tipo = v.tipo
        nombre = v.nombre
        marca = v.marca ?? ""
        modelo = v.modelo ?? ""
        anio = v.anio.map(String.init) ?? ""
        combustible = v.combustible
        unidad = v.unidadDistancia
        matricula = v.matricula ?? ""
        bastidor = v.bastidor ?? ""
    }

    private func guardar() {
        var datos = DatosVehiculo(nombre: Formato.limpio(nombre) ?? "", marca: Formato.limpio(marca),
                                  modelo: Formato.limpio(modelo), anio: Formato.limpio(anio).flatMap { Int($0) },
                                  combustible: tipo?.reposta ?? true ? combustible : nil, unidadDistancia: unidad,
                                  matricula: Formato.limpio(matricula)?.uppercased(),
                                  bastidor: Formato.limpio(bastidor)?.uppercased(), tipo: tipo)
        let guardado: Bool
        if let v = vehiculo {
            guardado = libreta.hacer(.cambiarVehiculo(v.id, datos))
        } else {
            datos.id = UUID()
            guardado = libreta.hacer(.crearVehiculo(datos))
        }
        if guardado { cerrar() }
    }
}

/// Los seis tipos con su icono, de tres en tres.
private struct ElegirTipo: View {
    @Binding var tipo: TipoVehiculo?

    var body: some View {
        LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 8), count: 3), spacing: 8) {
            ForEach(TipoVehiculo.allCases, id: \.self) { t in
                let elegido = t == tipo
                Button { tipo = t } label: {
                    VStack(spacing: 6) {
                        DibujoVehiculo(tipo: t, ancho: 48, color: elegido ? Color(.systemBackground) : .primary)
                        Text(Formato.nombre(t)).font(.caption.weight(.semibold)).lineLimit(1).minimumScaleFactor(0.8)
                    }
                    .foregroundStyle(elegido ? Color(.systemBackground) : .primary)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 10)
                    .background(elegido ? Color.primary : Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 14))
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(elegido ? .isSelected : [])
            }
        }
        .padding(.vertical, 4)
    }
}
