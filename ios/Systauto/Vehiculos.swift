import SwiftUI
import SystautoKit

struct ListaVehiculos: View {
    @Environment(Libreta.self) private var libreta
    @State private var creando = false

    var body: some View {
        NavigationStack {
            List {
                ForEach(libreta.copia.vehiculos) { v in
                    NavigationLink(value: v.id) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(v.nombre).font(.headline)
                            let detalle = [v.marca, v.modelo, v.matricula].compactMap { $0 }.joined(separator: " · ")
                            if !detalle.isEmpty {
                                Text(detalle).font(.subheadline).foregroundStyle(.secondary)
                            }
                        }
                    }
                }
            }
            .overlay {
                if libreta.copia.vehiculos.isEmpty {
                    ContentUnavailableView {
                        Label("Sin vehículos", systemImage: "car")
                    } description: {
                        Text("Añade tu coche o tu moto para empezar a apuntar.")
                    } actions: {
                        Button("Añadir vehículo") { creando = true }
                    }
                }
            }
            .navigationTitle("Vehículos")
            .navigationDestination(for: UUID.self) { DetalleVehiculo(id: $0) }
            .toolbar {
                Button("Añadir", systemImage: "plus") { creando = true }
            }
            .refreshable { await libreta.sincronizar() }
            .safeAreaInset(edge: .bottom) { EstadoSincronizacion() }
            .sheet(isPresented: $creando) { FormVehiculo(vehiculo: nil) }
        }
    }
}

/// Una línea discreta abajo cuando algo no va: sin conexión, sesión caducada o cambios rechazados.
struct EstadoSincronizacion: View {
    @Environment(Libreta.self) private var libreta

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
    @Environment(Libreta.self) private var libreta
    @Environment(\.dismiss) private var cerrar
    let id: UUID

    @State private var editando = false
    @State private var apuntando: TipoRegistro?
    @State private var repostando = false
    @State private var nuevoAviso = false
    @State private var confirmarBorrado = false

    var body: some View {
        if let v = libreta.copia.vehiculo(id) {
            contenido(v)
        } else {
            ContentUnavailableView("Este vehículo ya no está", systemImage: "car")
        }
    }

    private func contenido(_ v: Vehiculo) -> some View {
        let registros = libreta.copia.registros(de: id)
        let avisos = libreta.copia.avisos(de: id)
        let puedeEditar = v.permiso.puedeEditar
        return List {
            Section {
                if let km = libreta.copia.odometroActual(de: id, en: v.unidadDistancia) {
                    LabeledContent("Cuentakilómetros", value: Formato.distancia(km, v.unidadDistancia) ?? "")
                }
                ForEach(libreta.copia.consumos[id]?.medias ?? [], id: \.unidad) { m in
                    LabeledContent("Consumo medio", value: Formato.consumo(m.por100km, m.unidad))
                }
                if let ultimo = libreta.copia.consumos[id]?.tramos.last {
                    LabeledContent("Último tramo", value: Formato.consumo(ultimo.por100km, ultimo.unidad))
                }
            }

            if !avisos.isEmpty {
                Section("Avisos") {
                    ForEach(avisos) { FilaAviso(aviso: $0, mostrarVehiculo: false) }
                }
            }

            Section("Historial") {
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
        .toolbar {
            if puedeEditar {
                ToolbarItem(placement: .primaryAction) {
                    Menu("Añadir", systemImage: "plus") {
                        Button("Repostaje con foto", systemImage: "camera") { repostando = true }
                        ForEach(TipoRegistro.allCases, id: \.self) { tipo in
                            Button(Formato.nombre(tipo), systemImage: Formato.icono(tipo)) { apuntando = tipo }
                        }
                        Divider()
                        Button("Aviso", systemImage: "bell") { nuevoAviso = true }
                    }
                }
                ToolbarItem(placement: .secondaryAction) {
                    Button("Editar vehículo", systemImage: "pencil") { editando = true }
                }
                if v.permiso == .propietario {
                    ToolbarItem(placement: .secondaryAction) {
                        Button("Borrar vehículo", systemImage: "trash", role: .destructive) { confirmarBorrado = true }
                    }
                }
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
                libreta.hacer(.borrarVehiculo(v.id))
                cerrar()
            }
        }
    }
}

extension TipoRegistro: @retroactive Identifiable {
    public var id: String { rawValue }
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
    @Environment(Libreta.self) private var libreta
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
                    Button("Guardar", action: guardar).disabled(Formato.limpio(nombre) == nil || !anioValido)
                }
            }
            .onAppear(perform: cargar)
        }
    }

    private var anioValido: Bool {
        guard let a = Formato.limpio(anio) else { return true }
        return Int(a).map { (1886...2100).contains($0) } ?? false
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
        if let v = vehiculo {
            libreta.hacer(.cambiarVehiculo(v.id, datos))
        } else {
            datos.id = UUID()
            libreta.hacer(.crearVehiculo(datos))
        }
        cerrar()
    }
}
