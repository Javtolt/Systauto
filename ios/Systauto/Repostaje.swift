import SwiftUI
import SystautoKit

/// Repostaje con fotos (docs/repostaje-con-fotos.md): foto del ticket o del surtidor (litros, importe, fecha), foto
/// del cuadro (km) y «¿has llenado el depósito?». Todo lo leído se ve y se corrige antes de guardar.
struct Repostaje: View {
    @EnvironmentObject private var libreta: Libreta
    @Environment(\.dismiss) private var cerrar
    let vehiculo: Vehiculo

    private enum Foto: Identifiable {
        case ticket, cuadro
        var id: Self { self }
    }

    @State private var foto: Foto?
    @State private var leyendo = false
    @State private var mensaje: String?

    @State private var fecha = Date()
    @State private var cantidad = ""
    @State private var importe = ""
    @State private var precio: Int?
    @State private var km = ""
    @State private var candidatos: [Int] = []
    @State private var lleno: Bool?
    @State private var usarTrip = false
    @State private var trip = ""
    @State private var tripACero: Bool?

    private var unidad: UnidadCantidad { vehiculo.combustible == .electrico ? .kwh : .l }
    private var ultimoLleno: Registro? { libreta.copia.ultimoLleno(de: vehiculo.id) }
    /// Km del último lleno en la unidad del vehículo (la del trip).
    private var kmUltimoLleno: Int? { libreta.copia.kmUltimoLleno(de: vehiculo.id, en: vehiculo.unidadDistancia) }

    /// Repostaje en tres pasos (docs/diseno-apps.md): 1 ticket o surtidor, 2 cuadro, 3 «¿has llenado?».
    @State private var paso = 1

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    VStack(alignment: .leading, spacing: 14) {
                        BarraPasos(paso: paso, total: 3)
                        Text(tituloPaso).font(.largeTitle.weight(.heavy)).fixedSize(horizontal: false, vertical: true)
                        Text(explicacionPaso).font(.subheadline).foregroundStyle(.secondary)
                    }
                    .listRowInsets(EdgeInsets())
                    .listRowBackground(Color.clear)
                }

                switch paso {
                case 1: pasoTicket
                case 2: pasoCuadro
                default: pasoLleno
                }

                if let mensaje {
                    Section { Text(mensaje).foregroundStyle(.secondary) }
                }
            }
            .navigationTitle("Repostaje")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    if paso == 1 {
                        Button("Cancelar") { cerrar() }
                    } else {
                        Button("Atrás", icono: "chevron.backward") { withAnimation { paso -= 1 } }
                            .labelStyle(.titleAndIcon)
                    }
                }
                ToolbarItem(placement: .principal) {
                    if leyendo { ProgressView() } else {
                        TituloConVehiculo(titulo: "Repostaje · paso \(paso) de 3", vehiculo: vehiculo)
                    }
                }
            }
            .safeAreaInset(edge: .bottom) {
                Group {
                    if paso < 3 {
                        Button("Siguiente") { withAnimation { paso += 1 } }
                            .disabled(paso == 1 && !ticketValido || paso == 2 && kmFinal == nil && hayKm)
                    } else {
                        Button("Guardar repostaje", action: guardar)
                            .disabled(!ticketValido || kmFinal == nil && hayKm || lleno == nil)
                    }
                }
                .buttonStyle(BotonPrincipal())
                .padding(.horizontal)
                .padding(.vertical, 8)
                .background(.bar)
            }
            .fullScreenCover(item: $foto) { tipo in
                Camara { imagen in
                    foto = nil
                    if let imagen { leer(imagen, tipo) }
                }
                .ignoresSafeArea()
            }
        }
    }

    private var tituloPaso: String {
        switch paso {
        case 1: "Foto del ticket o del surtidor"
        case 2: "Foto del cuadro"
        default: "¿Has llenado el depósito?"
        }
    }

    private var explicacionPaso: String {
        switch paso {
        case 1: "Leo los litros, el importe y la fecha. Revísalos antes de seguir."
        case 2: "Propongo el número más parecido a los últimos km apuntados. Compruébalo."
        default: "Si lo llenas, calculo el consumo desde el último lleno."
        }
    }

    @ViewBuilder private var pasoTicket: some View {
        Section {
            Button { foto = .ticket } label: {
                Label("Hacer la foto", systemImage: "doc.text.viewfinder")
            }
            CampoNumero(titulo: Formato.campoCantidad(unidad), texto: $cantidad,
                        valido: cantidadValida)
            CampoNumero(titulo: "Importe", texto: $importe, valido: importeValido)
            DatePicker("Fecha", selection: $fecha, displayedComponents: .date)
        } footer: {
            if let precio {
                Text("Precio leído: \(Numeros.textoMilesimas(precio)) €/\(unidad == .kwh ? "kWh" : "l")")
            }
        }
    }

    @ViewBuilder private var pasoCuadro: some View {
        Section {
            Button { foto = .cuadro } label: {
                Label("Hacer la foto", systemImage: "speedometer")
            }
            if usarTrip {
                CampoNumero(titulo: "Trip", texto: $trip, teclado: .numberPad,
                            valido: Formato.limpio(trip) == nil || Numeros.kilometros(trip) != nil)
            } else {
                CampoNumero(titulo: Formato.campoDistancia(vehiculo.unidadDistancia, total: true), texto: $km, teclado: .numberPad,
                            valido: Formato.limpio(km) == nil || Numeros.kilometros(km) != nil)
                if candidatos.count > 1 {
                    Picker("Otros números de la foto", selection: $km) {
                        ForEach(candidatos, id: \.self) { Text($0.formatted()).tag(String($0)) }
                    }
                }
            }
            if ultimoLleno?.odometro != nil {
                Toggle("Solo veo el trip", isOn: $usarTrip.animation())
            }
        }

        if usarTrip, let base = ultimoLleno, let baseKm = kmUltimoLleno {
            Section {
                Picker("¿Pusiste el trip a cero en el último lleno (\(Formato.fecha(base.fecha)))?",
                       selection: $tripACero) {
                    Text("Sí").tag(Bool?.some(true))
                    Text("No").tag(Bool?.some(false))
                }
                .pickerStyle(.inline)
                if tripACero == true, let t = Numeros.kilometros(trip) {
                    LabeledContent(Formato.campoDistancia(vehiculo.unidadDistancia, total: true),
                                   value: Lectura.kmDesdeTrip(kmUltimoLleno: baseKm, trip: t).formatted())
                }
            } footer: {
                if tripACero == false {
                    Text("Entonces el trip no sirve: apunta los kilómetros totales.")
                }
            }
        }
    }

    @ViewBuilder private var pasoLleno: some View {
        Section {
            VStack(spacing: 10) {
                OpcionGrande(titulo: "Sí, hasta arriba", elegida: lleno == true) { lleno = true }
                OpcionGrande(titulo: "No, solo una parte", elegida: lleno == false) { lleno = false }
            }
            .listRowInsets(EdgeInsets())
            .listRowBackground(Color.clear)
        } footer: {
            Text("El consumo solo es exacto de un lleno al siguiente.")
        }

        Section("Lo que has apuntado") {
            LabeledContent("Ticket", value: [
                Formato.limpio(cantidad).map { "\($0) \(unidad == .kwh ? "kWh" : "l")" },
                Formato.limpio(importe).map { "\($0) €" },
            ].compactMap { $0 }.joined(separator: " · ").ifEmpty("Sin datos"))
            LabeledContent("Cuadro", value: kmFinal.flatMap { Formato.distancia($0, vehiculo.unidadDistancia) } ?? "Sin datos")
            LabeledContent("Fecha", value: fecha.formatted(date: .abbreviated, time: .omitted))
        }
    }

    /// Lo escrito se guarda tal cual o no se deja guardar: nunca se tira en silencio un número mal escrito. La
    /// cantidad tiene que ser mayor que cero (el servidor la rechazaría y se perdería el repostaje entero).
    private var cantidadValida: Bool {
        Formato.limpio(cantidad) == nil || Numeros.milesimas(cantidad).map { $0 > 0 } == true
    }
    private var importeValido: Bool { Formato.limpio(importe) == nil || Numeros.centimos(importe) != nil }
    private var ticketValido: Bool { cantidadValida && importeValido }

    /// Hay algo escrito en el campo de km (o del trip).
    private var hayKm: Bool { Formato.limpio(usarTrip ? trip : km) != nil }

    /// Km totales que se guardarán: los escritos, o los del último lleno más el trip si se puso a cero.
    private var kmFinal: Int? {
        if usarTrip {
            guard tripACero == true, let t = Numeros.kilometros(trip), let base = kmUltimoLleno else { return nil }
            return Lectura.kmDesdeTrip(kmUltimoLleno: base, trip: t)
        }
        return Numeros.kilometros(km)
    }

    private func leer(_ imagen: UIImage, _ tipo: Foto) {
        leyendo = true
        mensaje = nil
        Task {
            defer { leyendo = false }
            let lineas = await OCR.lineas(de: imagen)
            switch tipo {
            case .ticket:
                let l = Lectura.repostaje(lineas: lineas)
                if let c = l.litrosMilesimas { cantidad = Numeros.textoEditable(milesimas: c) }
                if let i = l.importeCentimos { importe = Numeros.textoEditable(centimos: i) }
                if let f = l.fecha { fecha = f.instante() }
                precio = l.precioMilesimas
                if l.litrosMilesimas == nil && l.importeCentimos == nil {
                    mensaje = "No se han leído los litros ni el importe. Escríbelos o prueba con otra foto."
                }
            case .cuadro:
                let ultimo = libreta.copia.odometroActual(de: vehiculo.id, en: vehiculo.unidadDistancia)
                let l = Lectura.cuadro(lineas: lineas, ultimoKm: ultimo)
                candidatos = l.candidatos
                if let total = l.total {
                    km = String(total)
                } else if let t = l.trip, ultimoLleno != nil {
                    usarTrip = true
                    trip = String(t)
                } else {
                    mensaje = "No se han leído los kilómetros. Escríbelos o prueba con otra foto."
                }
            }
        }
    }

    private func guardar() {
        let milesimas = Formato.limpio(cantidad).flatMap(Numeros.milesimas)
        let datos = DatosRegistro(
            id: UUID(), tipo: .repostaje, fecha: FechaDia(fecha), odometro: kmFinal,
            unidadDistancia: vehiculo.unidadDistancia,
            importeCentimos: Formato.limpio(importe).flatMap(Numeros.centimos),
            cantidadMilesimas: milesimas, unidadCantidad: milesimas == nil ? nil : unidad,
            depositoLleno: lleno)
        if libreta.hacer(.crearRegistro(vehiculo: vehiculo.id, datos)) {
            cerrar()
        } else {
            mensaje = "No se ha podido guardar en el iPhone. Inténtalo otra vez."
        }
    }
}

/// Barra de progreso de un flujo en pasos.
struct BarraPasos: View {
    let paso: Int
    let total: Int

    var body: some View {
        HStack(spacing: 6) {
            ForEach(1...total, id: \.self) { i in
                Capsule().fill(i <= paso ? Color.primary : Color(.systemFill)).frame(height: 4)
            }
        }
        .accessibilityElement()
        .accessibilityLabel("Paso \(paso) de \(total)")
    }
}

private extension String {
    func ifEmpty(_ otro: String) -> String { isEmpty ? otro : self }
}
