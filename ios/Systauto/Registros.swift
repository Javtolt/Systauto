import SwiftUI
import SystautoKit

/// Alta o edición de un registro (mantenimiento, reparación, repostaje, gasto o lectura de km).
struct FormRegistro: View {
    @EnvironmentObject private var libreta: Libreta
    @Environment(\.dismiss) private var cerrar
    let vehiculo: Vehiculo
    let registro: Registro?
    var tipoInicial: TipoRegistro = .mantenimiento

    @State private var tipo: TipoRegistro = .mantenimiento
    @State private var fecha = Date()
    @State private var titulo = ""
    @State private var proveedor = ""
    @State private var km = ""
    @State private var importe = ""
    @State private var cantidad = ""
    @State private var lleno = true
    @State private var notas = ""
    @State private var cargado = false

    private var soloLectura: Bool { !vehiculo.permiso.puedeEditar }
    private var unidadCantidad: UnidadCantidad { vehiculo.combustible == .electrico ? .kwh : .l }

    var body: some View {
        Form {
            Section {
                if registro == nil {
                    Picker("Tipo", selection: $tipo) {
                        ForEach(TipoRegistro.allCases, id: \.self) { Text(Formato.nombre($0)).tag($0) }
                    }
                }
                DatePicker("Fecha", selection: $fecha, displayedComponents: .date)
                if tipo != .lectura {
                    TextField(tipo == .repostaje ? "Concepto (opcional)" : "Qué se hizo", text: $titulo)
                    TextField(tipo == .repostaje ? "Gasolinera" : "Taller o tienda", text: $proveedor)
                }
            }
            Section {
                CampoNumero(titulo: vehiculo.unidadDistancia == .km ? "Kilómetros" : "Millas", texto: $km,
                            teclado: .numberPad, valido: kmValido)
                if tipo != .lectura {
                    CampoNumero(titulo: "Importe", texto: $importe, teclado: .decimalPad, valido: importeValido)
                }
                if tipo == .repostaje {
                    CampoNumero(titulo: unidadCantidad == .kwh ? "kWh" : "Litros", texto: $cantidad,
                                teclado: .decimalPad, valido: cantidadValida)
                    Toggle("Depósito lleno", isOn: $lleno)
                }
            } footer: {
                if tipo == .repostaje {
                    Text("Con el depósito lleno y los km se calcula el consumo de lleno a lleno.")
                }
            }
            Section("Notas") {
                TextField("Notas", text: $notas, axis: .vertical).lineLimit(3...8)
            }
        }
        .disabled(soloLectura)
        .navigationTitle(registro == nil ? Formato.nombre(tipo) : (registro?.titulo ?? Formato.nombre(tipo)))
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            if registro == nil {
                ToolbarItem(placement: .cancellationAction) { Button("Cancelar") { cerrar() } }
            }
            if !soloLectura {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Guardar", action: guardar).disabled(!todoValido)
                }
            }
        }
        .onAppear(perform: cargar)
    }

    private var kmValido: Bool { Formato.limpio(km) == nil ? tipo != .lectura : Numeros.kilometros(km) != nil }
    private var importeValido: Bool { Formato.limpio(importe) == nil || Numeros.centimos(importe) != nil }
    private var cantidadValida: Bool { Formato.limpio(cantidad) == nil || Numeros.milesimas(cantidad).map { $0 > 0 } == true }
    private var todoValido: Bool { kmValido && importeValido && cantidadValida }

    private func cargar() {
        guard !cargado else { return }
        cargado = true
        guard let r = registro else {
            tipo = tipoInicial
            return
        }
        tipo = r.tipo
        fecha = r.fecha.instante()
        titulo = r.titulo ?? ""
        proveedor = r.proveedor ?? ""
        km = r.odometro.map(String.init) ?? ""
        importe = r.importeCentimos.map { Numeros.textoEditable(centimos: $0) } ?? ""
        cantidad = r.cantidadMilesimas.map { Numeros.textoEditable(milesimas: $0) } ?? ""
        lleno = r.depositoLleno ?? false
        notas = r.notas ?? ""
    }

    private func guardar() {
        let esRepostaje = tipo == .repostaje
        let milesimas = esRepostaje ? Formato.limpio(cantidad).flatMap(Numeros.milesimas) : nil
        var datos = DatosRegistro(
            tipo: tipo, fecha: FechaDia(fecha),
            titulo: tipo == .lectura ? nil : Formato.limpio(titulo),
            proveedor: tipo == .lectura ? nil : Formato.limpio(proveedor),
            notas: Formato.limpio(notas), odometro: Formato.limpio(km).flatMap(Numeros.kilometros),
            unidadDistancia: registro?.unidadDistancia ?? vehiculo.unidadDistancia,
            importeCentimos: tipo == .lectura ? nil : Formato.limpio(importe).flatMap(Numeros.centimos),
            moneda: registro?.moneda,
            cantidadMilesimas: milesimas,
            unidadCantidad: milesimas == nil ? nil : (registro?.unidadCantidad ?? unidadCantidad),
            depositoLleno: esRepostaje ? lleno : nil)
        if let r = registro {
            libreta.hacer(.cambiarRegistro(r.id, datos))
        } else {
            datos.id = UUID()
            libreta.hacer(.crearRegistro(vehiculo: vehiculo.id, datos))
        }
        cerrar()
    }
}

/// Campo numérico con su etiqueta a la izquierda; se pone rojo si lo escrito no es un número válido.
struct CampoNumero: View {
    let titulo: String
    @Binding var texto: String
    var teclado: UIKeyboardType = .decimalPad
    var valido = true

    var body: some View {
        LabeledContent(titulo) {
            TextField(titulo, text: $texto)
                .keyboardType(teclado)
                .multilineTextAlignment(.trailing)
                .foregroundStyle(valido ? Color.primary : Color.red)
                .monospacedDigit()
        }
    }
}
