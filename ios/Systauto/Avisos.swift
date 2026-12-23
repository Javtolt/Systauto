import SwiftUI
import SystautoKit

struct ListaAvisos: View {
    @EnvironmentObject private var libreta: Libreta

    var body: some View {
        NavigationStack {
            let avisos = libreta.copia.avisos()
            List {
                ForEach([EstadoAviso.vencido, .pronto, .alDia], id: \.self) { estado in
                    let grupo = avisos.filter { ($0.estado ?? .alDia) == estado }
                    if !grupo.isEmpty {
                        Section(Formato.nombre(estado)) {
                            ForEach(grupo) { FilaAviso(aviso: $0, mostrarVehiculo: true) }
                        }
                    }
                }
            }
            .overlay {
                if avisos.isEmpty {
                    Vacio(titulo: "Sin avisos", icono: "bell",
                          texto: "Añade la ITV, el seguro o el cambio de aceite desde cada vehículo.")
                }
            }
            .navigationTitle("Avisos")
            .refreshable { await libreta.sincronizar() }
            .safeAreaInset(edge: .bottom) { EstadoSincronizacion() }
        }
    }
}

struct FilaAviso: View {
    @EnvironmentObject private var libreta: Libreta
    let aviso: Aviso
    let mostrarVehiculo: Bool
    @State private var marcando = false

    private var vehiculo: Vehiculo? { libreta.copia.vehiculo(aviso.vehiculoId) }

    var body: some View {
        NavigationLink {
            if let vehiculo { FormAviso(vehiculo: vehiculo, aviso: aviso) }
        } label: {
            HStack {
                Circle()
                    .fill(color)
                    .frame(width: 8, height: 8)
                VStack(alignment: .leading, spacing: 2) {
                    Text(aviso.titulo)
                    Text(detalle).font(.subheadline).foregroundStyle(.secondary)
                }
            }
        }
        .swipeActions(edge: .leading) {
            if aviso.seRepite, vehiculo?.permiso.puedeEditar == true {
                Button("Hecho", icono: "checkmark") { marcando = true }
                    .tint(.green)
            }
        }
        .sheet(isPresented: $marcando) {
            if let vehiculo { MarcarHecho(aviso: aviso, vehiculo: vehiculo) }
        }
    }

    private var color: Color { Estilo.color(aviso.estado ?? .alDia) }

    private var detalle: String {
        var partes: [String] = []
        if mostrarVehiculo, let v = vehiculo { partes.append(v.nombre) }
        if let f = aviso.proximaFecha { partes.append(Formato.fecha(f)) }
        if let d = Formato.distancia(aviso.proximoOdometro, aviso.unidadDistancia) { partes.append(d) }
        return partes.joined(separator: " · ")
    }
}

/// «Hecho»: fecha y km de cuando se hizo; el siguiente lo calcula la repetición del aviso.
struct MarcarHecho: View {
    @EnvironmentObject private var libreta: Libreta
    @Environment(\.dismiss) private var cerrar
    let aviso: Aviso
    let vehiculo: Vehiculo
    var alGuardar: () -> Void = {}
    @State private var fecha = Date()
    @State private var km = ""

    var body: some View {
        NavigationStack {
            Form {
                DatePicker("Fecha", selection: $fecha, displayedComponents: .date)
                CampoNumero(titulo: Formato.campoDistancia(aviso.unidadDistancia), texto: $km,
                            teclado: .numberPad, valido: kmValido)
            }
            .navigationTitle(aviso.titulo)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancelar") { cerrar() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Hecho") {
                        if libreta.hacer(.avisoHecho(aviso.id, Hecho(fecha: FechaDia(fecha),
                                                                     odometro: Numeros.kilometros(km),
                                                                     unidadDistancia: aviso.unidadDistancia))) {
                            alGuardar()
                            cerrar()
                        }
                    }
                    .disabled(!kmValido)
                }
            }
            .onAppear {
                if let actual = aviso.odometroActual { km = String(actual) }
            }
        }
        .presentationDetents([.medium])
    }

    /// Si se repite por distancia, hacen falta los km para saber cuándo toca el siguiente.
    private var kmValido: Bool {
        if Formato.limpio(km) == nil { return aviso.cadaDistancia == nil }
        // El servidor deja sitio para sumar la repetición (servidor/src/avisos.rs, `hecho`).
        return Numeros.kilometros(km).map { $0 <= Numeros.kmMax - 1_000_000 } ?? false
    }
}

struct FormAviso: View {
    @EnvironmentObject private var libreta: Libreta
    @Environment(\.dismiss) private var cerrar
    let vehiculo: Vehiculo
    let aviso: Aviso?
    /// Con qué se rellena uno nuevo.
    var sugerencia: Sugerencia?

    /// La unidad en que se guarda: la del aviso si ya existe.
    private var unidadDistancia: UnidadDistancia { aviso?.unidadDistancia ?? vehiculo.unidadDistancia }

    @State private var tipo: TipoAviso = .mantenimiento
    @State private var titulo = ""
    @State private var conFecha = true
    @State private var fecha = Date()
    @State private var km = ""
    @State private var cadaMeses = 0
    @State private var cadaDistancia = ""
    @State private var antelacionDias = 30
    @State private var notas = ""
    @State private var cargado = false
    @State private var marcando = false
    @State private var hecho = false

    private var soloLectura: Bool { !vehiculo.permiso.puedeEditar }

    var body: some View {
        Form {
            if let aviso, aviso.seRepite, !soloLectura {
                Section {
                    Button("Ya está hecho", icono: "checkmark.circle") { marcando = true }
                } footer: {
                    Text("Apunta cuándo se hizo y calcula el siguiente.")
                }
            }
            Section {
                Picker("Tipo", selection: $tipo) {
                    ForEach(TipoAviso.allCases, id: \.self) { Text(Formato.nombre($0)).tag($0) }
                }
                TextField("Título", text: $titulo)
            }
            Section("Cuándo toca") {
                Toggle("Por fecha", isOn: $conFecha.animation())
                if conFecha {
                    DatePicker("Fecha", selection: $fecha, displayedComponents: .date)
                }
                CampoNumero(titulo: unidadDistancia == .km ? "A los km" : "A las millas", texto: $km,
                            teclado: .numberPad, valido: Formato.limpio(km) == nil || Numeros.kilometros(km) != nil)
            }
            Section {
                Stepper(cadaMeses == 0 ? "Cada: sin repetir por fecha" : "Cada \(cadaMeses) meses",
                        value: $cadaMeses, in: 0...240)
                    .disabled(!conFecha)
                CampoNumero(titulo: unidadDistancia == .km ? "Cada (km)" : "Cada (mi)", texto: $cadaDistancia, teclado: .numberPad,
                            valido: Formato.limpio(cadaDistancia) == nil || Numeros.kilometros(cadaDistancia) != nil)
                Stepper("Avisar \(antelacionDias) días antes", value: $antelacionDias, in: 0...365, step: 5)
            } header: {
                Text("Repetición")
            } footer: {
                Text("La ITV cambia de plazo con la edad del coche: mejor sin repetición y cambiar la fecha a mano.")
            }
            Section("Notas") {
                TextField("Notas", text: $notas, axis: .vertical).lineLimit(2...6)
            }
            if let aviso, !soloLectura {
                Section {
                    Button("Borrar aviso", role: .destructive) {
                        if libreta.hacer(.borrarAviso(aviso.id)) { cerrar() }
                    }
                }
            }
        }
        .disabled(soloLectura)
        .navigationTitle(aviso == nil ? "Nuevo aviso" : aviso?.titulo ?? "")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .principal) {
                TituloConVehiculo(titulo: aviso?.titulo ?? "Nuevo aviso", vehiculo: vehiculo)
            }
            if aviso == nil {
                ToolbarItem(placement: .cancellationAction) { Button("Cancelar") { cerrar() } }
            }
            if !soloLectura {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Guardar", action: guardar).disabled(problema != nil)
                }
            }
        }
        .onAppear(perform: cargar)
        // Al marcarlo cambian sus fechas: este formulario se cierra para no guardar encima las de antes.
        .sheet(isPresented: $marcando, onDismiss: { if hecho { cerrar() } }) {
            if let aviso { MarcarHecho(aviso: aviso, vehiculo: vehiculo, alGuardar: { hecho = true }) }
        }
        .safeAreaInset(edge: .bottom) {
            if let problema, !soloLectura {
                Text(problema).font(.footnote).foregroundStyle(.secondary).padding(8)
            }
        }
    }

    /// Las mismas reglas que el servidor, para no guardar algo que luego rechazará.
    private var problema: String? {
        if Formato.limpio(titulo) == nil { return "Falta el título." }
        if !Formato.cabe(titulo, en: 200) { return "El título admite hasta 200 caracteres." }
        if !Formato.cabe(notas, en: 5000) { return "Las notas admiten hasta 5000 caracteres." }
        let objetivo = Numeros.kilometros(km)
        // Unos km mal escritos no se pueden perder sin decirlo, aunque haya fecha.
        if Formato.limpio(km) != nil && objetivo == nil { return "Los km no son válidos." }
        if !conFecha && objetivo == nil { return "Falta cuándo toca: una fecha, unos km o los dos." }
        if Formato.limpio(cadaDistancia) != nil {
            guard let c = Numeros.kilometros(cadaDistancia), (1...1_000_000).contains(c) else {
                return "La repetición por km va de 1 a 1.000.000."
            }
            if objetivo == nil { return "Para repetir por km hacen falta los km del próximo." }
        }
        return nil
    }

    private func cargar() {
        guard !cargado else { return }
        cargado = true
        guard let a = aviso else {
            if let sugerencia {
                tipo = sugerencia.tipo
                titulo = sugerencia.titulo
            }
            return
        }
        tipo = a.tipo
        titulo = a.titulo
        conFecha = a.proximaFecha != nil
        fecha = a.proximaFecha?.instante() ?? Date()
        km = a.proximoOdometro.map(String.init) ?? ""
        cadaMeses = a.cadaMeses ?? 0
        cadaDistancia = a.cadaDistancia.map(String.init) ?? ""
        antelacionDias = a.antelacionDias
        notas = a.notas ?? ""
    }

    private func guardar() {
        var datos = DatosAviso(
            tipo: tipo, titulo: Formato.limpio(titulo) ?? "", notas: Formato.limpio(notas),
            proximaFecha: conFecha ? FechaDia(fecha) : nil, proximoOdometro: Numeros.kilometros(km),
            cadaMeses: conFecha && cadaMeses > 0 ? cadaMeses : nil,
            cadaDistancia: Formato.limpio(cadaDistancia).flatMap(Numeros.kilometros),
            unidadDistancia: unidadDistancia,
            antelacionDias: antelacionDias, antelacionDistancia: aviso?.antelacionDistancia)
        let guardado: Bool
        if let a = aviso {
            guardado = libreta.hacer(.cambiarAviso(a.id, datos))
        } else {
            datos.id = UUID()
            guardado = libreta.hacer(.crearAviso(vehiculo: vehiculo.id, datos))
        }
        if guardado { cerrar() }
    }
}
