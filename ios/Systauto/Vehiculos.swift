import PhotosUI
import SwiftUI
import SystautoKit

struct ListaVehiculos: View {
    @EnvironmentObject private var libreta: Libreta
    @State private var creando = false

    var body: some View {
        NavigationStack {
            ScrollView {
                LazyVStack(spacing: 12) {
                    ForEach(libreta.copia.vehiculos) { v in
                        NavigationLink(value: v.id) { TarjetaVehiculo(vehiculo: v) }
                            .buttonStyle(.plain)
                    }
                }
                .padding(.horizontal)
                .padding(.top, 8)
            }
            .background(Color(.systemGroupedBackground))
            .overlay {
                if libreta.copia.vehiculos.isEmpty {
                    Vacio(titulo: "Sin vehículos", icono: "car",
                          texto: "Añade tu coche o tu moto para empezar a apuntar.") {
                        Button("Añadir vehículo") { creando = true }
                            .buttonStyle(BotonPrincipal())
                            .frame(maxWidth: 240)
                    }
                }
            }
            .navigationTitle("Vehículos")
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
            .safeAreaInset(edge: .bottom) { EstadoSincronizacion() }
            .sheet(isPresented: $creando) { FormVehiculo(vehiculo: nil) }
        }
    }
}

/// Tarjeta de la lista: punto de color, nombre y matrícula; consumo medio en grande; aviso más cercano y km.
/// La foto opcional va arriba (docs/diseno-apps.md).
struct TarjetaVehiculo: View {
    @EnvironmentObject private var libreta: Libreta
    let vehiculo: Vehiculo

    var body: some View {
        let media = libreta.copia.consumos[vehiculo.id]?.medias.first
        let aviso = libreta.copia.avisos(de: vehiculo.id).first
        let km = Formato.distancia(libreta.copia.odometroActual(de: vehiculo.id, en: vehiculo.unidadDistancia),
                                   vehiculo.unidadDistancia)
        VStack(spacing: 0) {
            FotoVehiculo(vehiculo: vehiculo)
            VStack(alignment: .leading, spacing: 12) {
                HStack(spacing: 10) {
                    PuntoVehiculo(id: vehiculo.id)
                    Text(vehiculo.nombre).font(.title3.weight(.bold)).lineLimit(1)
                    Spacer(minLength: 8)
                    if let m = vehiculo.matricula { PlacaMatricula(texto: m) }
                }
                if let media {
                    HStack(alignment: .firstTextBaseline, spacing: 6) {
                        Text(Formato.cifra(media.por100km))
                            .font(.system(size: 40, weight: .heavy).monospacedDigit())
                        Text("\(Formato.unidadConsumo(media.unidad)) de media")
                            .font(.subheadline).foregroundStyle(.secondary)
                    }
                } else {
                    Text("Aún sin consumo: apunta dos llenos.")
                        .font(.subheadline).foregroundStyle(.secondary)
                }
                HStack {
                    if let aviso, (aviso.estado ?? .alDia) != .alDia {
                        Text([aviso.titulo, Formato.cuando(aviso)].compactMap { $0 }.joined(separator: " "))
                            .fontWeight(.semibold).foregroundStyle(Estilo.aviso)
                    } else {
                        Text(aviso == nil ? "Sin avisos" : "Todo al día").foregroundStyle(.secondary)
                    }
                    Spacer()
                    if let km { Text(km).monospacedDigit().foregroundStyle(.secondary) }
                }
                .font(.subheadline)
            }
            .padding(18)
        }
        .background(Estilo.tarjeta)
        .clipShape(RoundedRectangle(cornerRadius: 20))
        .contentShape(RoundedRectangle(cornerRadius: 20))
        .accessibilityElement(children: .combine)
    }
}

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

struct DetalleVehiculo: View {
    @EnvironmentObject private var libreta: Libreta
    @Environment(\.dismiss) private var cerrar
    let id: UUID

    @State private var editando = false
    @State private var apuntando: TipoRegistro?
    @State private var repostando = false
    @State private var nuevoAviso = false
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
        let registros = libreta.copia.registros(de: id)
        let avisos = libreta.copia.avisos(de: id)
        let puedeEditar = v.permiso.puedeEditar
        let consumo = libreta.copia.consumos[id]
        return List {
            Section {
                VStack(alignment: .leading, spacing: 16) {
                    HStack(spacing: 10) {
                        PuntoVehiculo(id: id, tamano: 14)
                        Text(v.nombre).font(.largeTitle.weight(.heavy)).lineLimit(2)
                    }
                    if let m = v.matricula { PlacaMatricula(texto: m) }
                    TarjetaConsumo(consumo: consumo,
                                   km: Formato.distancia(libreta.copia.odometroActual(de: id, en: v.unidadDistancia),
                                                         v.unidadDistancia))
                }
                .listRowInsets(EdgeInsets(top: 0, leading: 0, bottom: 4, trailing: 0))
                .listRowBackground(Color.clear)
            }

            if !avisos.isEmpty {
                Section("Próximo") {
                    ForEach(avisos) { FilaAviso(aviso: $0, mostrarVehiculo: false) }
                }
            }

            Section("Últimos apuntes") {
                if registros.isEmpty {
                    Text("Aún no hay nada apuntado.").foregroundStyle(.secondary)
                }
                ForEach(registros) { r in
                    NavigationLink {
                        FormRegistro(vehiculo: v, registro: r)
                    } label: {
                        FilaRegistro(registro: r)
                    }
                    .swipeActions {
                        if puedeEditar {
                            Button("Borrar", role: .destructive) { libreta.hacer(.borrarRegistro(r.id)) }
                        }
                    }
                }
            }
        }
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
                        Button("Nuevo aviso", icono: "bell") { nuevoAviso = true }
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
        .safeAreaInset(edge: .bottom) {
            if puedeEditar {
                HStack(spacing: 10) {
                    Button("Repostar") { repostando = true }
                        .buttonStyle(BotonPrincipal())
                    Menu {
                        ForEach(TipoRegistro.allCases.filter { $0 != .repostaje }, id: \.self) { tipo in
                            Button(Formato.nombre(tipo), icono: Formato.icono(tipo)) { apuntando = tipo }
                        }
                        Button("Repostaje sin fotos", icono: Formato.icono(.repostaje)) { apuntando = .repostaje }
                    } label: {
                        Text("Apuntar gasto")
                    }
                    .buttonStyle(BotonSecundario())
                }
                .padding(.horizontal)
                .padding(.vertical, 8)
                .background(.bar)
            }
        }
        .refreshable { await libreta.sincronizar() }
        .sheet(isPresented: $editando) { FormVehiculo(vehiculo: v) }
        .sheet(item: $apuntando) { tipo in
            NavigationStack { FormRegistro(vehiculo: v, registro: nil, tipoInicial: tipo) }
        }
        .sheet(isPresented: $repostando) { Repostaje(vehiculo: v) }
        .sheet(isPresented: $nuevoAviso) { NavigationStack { FormAviso(vehiculo: v, aviso: nil) } }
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
}

extension TipoRegistro: @retroactive Identifiable {
    public var id: String { rawValue }
}

/// Consumo medio en grande, último tramo, cuentakilómetros y barras de los últimos seis tramos.
struct TarjetaConsumo: View {
    let consumo: Consumo?
    let km: String?

    var body: some View {
        let media = consumo?.medias.first
        let tramos = (consumo?.tramos ?? []).filter { $0.unidad == media?.unidad }.suffix(6)
        VStack(alignment: .leading, spacing: 14) {
            HStack(alignment: .bottom) {
                VStack(alignment: .leading, spacing: 0) {
                    Text("Consumo medio").font(.footnote).foregroundStyle(.secondary)
                    Text(media.map { Formato.cifra($0.por100km) } ?? "—")
                        .font(.system(size: 52, weight: .heavy).monospacedDigit())
                    Text(media.map { Formato.unidadConsumo($0.unidad) } ?? "apunta dos llenos")
                        .font(.footnote).foregroundStyle(.secondary)
                }
                Spacer()
                VStack(alignment: .trailing, spacing: 8) {
                    if let ultimo = tramos.last {
                        Dato(titulo: "Último tramo", valor: Formato.cifra(ultimo.por100km))
                    }
                    if let km { Dato(titulo: "Cuentakilómetros", valor: km) }
                }
            }
            if tramos.count > 1 {
                BarrasConsumo(valores: tramos.map(\.por100km))
            }
            // Un híbrido enchufable tiene dos medias (litros y kWh): la segunda, en pequeño.
            ForEach((consumo?.medias ?? []).dropFirst(), id: \.unidad) { m in
                LabeledContent("Consumo medio", value: Formato.consumo(m.por100km, m.unidad)).font(.subheadline)
            }
        }
        .padding(18)
        .background(Estilo.tarjeta, in: RoundedRectangle(cornerRadius: 20))
    }

    private struct Dato: View {
        let titulo: String
        let valor: String
        var body: some View {
            VStack(alignment: .trailing, spacing: 0) {
                Text(titulo).font(.caption).foregroundStyle(.secondary)
                Text(valor).font(.title3.weight(.bold).monospacedDigit())
            }
        }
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
                    TextField("Nombre (p. ej. «Coche de diario»)", text: $nombre)
                    TextField("Marca", text: $marca)
                    TextField("Modelo", text: $modelo)
                    TextField("Año", text: $anio).keyboardType(.numberPad)
                }
                Section {
                    Picker("Combustible", selection: $combustible) {
                        Text("Sin indicar").tag(Combustible?.none)
                        ForEach(Combustible.allCases, id: \.self) { Text(Formato.nombre($0)).tag(Combustible?.some($0)) }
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
            unidad = libreta.copia.cuenta?.unidadDistancia ?? .km
            return
        }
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
                                  combustible: combustible, unidadDistancia: unidad,
                                  matricula: Formato.limpio(matricula)?.uppercased(),
                                  bastidor: Formato.limpio(bastidor)?.uppercased())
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
