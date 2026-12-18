import SwiftUI
import SystautoKit

/// Repostaje con fotos (docs/repostaje-con-fotos.md): foto del ticket o del surtidor (litros, importe, fecha), foto
/// del cuadro (km) y «¿has llenado el depósito?». Todo lo leído se ve y se corrige antes de guardar.
struct Repostaje: View {
    @Environment(Libreta.self) private var libreta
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

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Button {
                        foto = .ticket
                    } label: {
                        Label("Foto del ticket o del surtidor", systemImage: "doc.text.viewfinder")
                    }
                    CampoNumero(titulo: unidad == .kwh ? "kWh" : "Litros", texto: $cantidad,
                                valido: Formato.limpio(cantidad) == nil || Numeros.milesimas(cantidad) != nil)
                    CampoNumero(titulo: "Importe", texto: $importe,
                                valido: Formato.limpio(importe) == nil || Numeros.centimos(importe) != nil)
                    DatePicker("Fecha", selection: $fecha, displayedComponents: .date)
                } footer: {
                    if let precio {
                        Text("Precio leído: \(Numeros.textoMilesimas(precio)) €/\(unidad == .kwh ? "kWh" : "l")")
                    }
                }

                Section {
                    Button {
                        foto = .cuadro
                    } label: {
                        Label("Foto del cuadro", systemImage: "gauge.with.dots.needle.67percent")
                    }
                    if usarTrip {
                        CampoNumero(titulo: "Trip", texto: $trip, teclado: .numberPad,
                                    valido: Formato.limpio(trip) == nil || Numeros.kilometros(trip) != nil)
                    } else {
                        CampoNumero(titulo: "Kilómetros totales", texto: $km, teclado: .numberPad,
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
                } footer: {
                    Text("Se propone el número más parecido a los últimos km apuntados. Compruébalo.")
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
                            LabeledContent("Kilómetros totales",
                                           value: Lectura.kmDesdeTrip(kmUltimoLleno: baseKm, trip: t).formatted())
                        }
                    } footer: {
                        if tripACero == false {
                            Text("Entonces el trip no sirve: apunta los kilómetros totales.")
                        }
                    }
                }

                Section {
                    Picker("¿Has llenado el depósito?", selection: $lleno) {
                        Text("Sí").tag(Bool?.some(true))
                        Text("No").tag(Bool?.some(false))
                    }
                    .pickerStyle(.inline)
                } footer: {
                    Text("El consumo solo es exacto de un lleno al siguiente.")
                }

                if let mensaje {
                    Section { Text(mensaje).foregroundStyle(.secondary) }
                }
            }
            .navigationTitle("Repostaje")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancelar") { cerrar() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Guardar", action: guardar).disabled(kmFinal == nil && hayKm || lleno == nil)
                }
                if leyendo {
                    ToolbarItem(placement: .principal) { ProgressView() }
                }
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
        libreta.hacer(.crearRegistro(vehiculo: vehiculo.id, datos))
        cerrar()
    }
}
