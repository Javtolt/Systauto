import AVFoundation
import SwiftUI
import SystautoKit

/// Pantalla para escanear el QR de «Conectar un móvil». Avisa una sola vez, con el primer QR de Systauto que vea.
struct EscanerQr: View {
    let alLeer: (CodigoQr) -> Void
    @Environment(\.dismiss) private var cerrar
    @State private var permiso = AVCaptureDevice.authorizationStatus(for: .video)
    @State private var otroQr = false

    var body: some View {
        NavigationStack {
            Group {
                if AVCaptureDevice.default(for: .video) == nil {
                    Vacio(titulo: "Sin cámara", icono: "camera", texto: "Este dispositivo no tiene cámara.")
                } else if permiso == .authorized {
                    VistaCamaraQr { texto in
                        guard let qr = CodigoQr(texto: texto) else {
                            otroQr = true
                            return false
                        }
                        cerrar()
                        alLeer(qr)
                        return true
                    }
                    .ignoresSafeArea()
                    .overlay(alignment: .bottom) {
                        Text(otroQr ? "Ese QR no es de Systauto."
                            : "En el ordenador, abre Systauto y pulsa «Conectar un móvil».")
                            .multilineTextAlignment(.center)
                            .padding()
                            .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 16))
                            .padding()
                    }
                } else if permiso == .notDetermined {
                    ProgressView()
                } else {
                    Vacio(titulo: "Sin permiso de cámara", icono: "camera",
                          texto: "Actívalo en Ajustes → Apps → Systauto, o entra con tu correo y contraseña.")
                }
            }
            .navigationTitle("Entrar con un QR")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancelar") { cerrar() } }
            }
            .task {
                guard permiso == .notDetermined else { return }
                permiso = await AVCaptureDevice.requestAccess(for: .video) ? .authorized : .denied
            }
        }
    }
}

/// La cámara en directo. `alVer` devuelve `true` cuando ya no hace falta seguir.
private struct VistaCamaraQr: UIViewControllerRepresentable {
    let alVer: (String) -> Bool

    func makeUIViewController(context: Context) -> ControladorCamaraQr { ControladorCamaraQr(alVer: alVer) }
    func updateUIViewController(_ controlador: ControladorCamaraQr, context: Context) {}
}

private final class ControladorCamaraQr: UIViewController, AVCaptureMetadataOutputObjectsDelegate {
    private let alVer: (String) -> Bool
    private let captura = AVCaptureSession()
    /// Arrancar y parar la cámara bloquea: siempre aquí, nunca en el hilo de la pantalla.
    private let cola = DispatchQueue(label: "systauto.qr")
    private var capa: AVCaptureVideoPreviewLayer?
    private var terminado = false

    init(alVer: @escaping (String) -> Bool) {
        self.alVer = alVer
        super.init(nibName: nil, bundle: nil)
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) { fatalError("no se usa desde un storyboard") }

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .black
        let salida = AVCaptureMetadataOutput()
        guard let camara = AVCaptureDevice.default(for: .video),
              let entrada = try? AVCaptureDeviceInput(device: camara),
              captura.canAddInput(entrada), captura.canAddOutput(salida) else { return }
        captura.addInput(entrada)
        captura.addOutput(salida)
        salida.setMetadataObjectsDelegate(self, queue: .main)
        if salida.availableMetadataObjectTypes.contains(.qr) { salida.metadataObjectTypes = [.qr] }
        let capa = AVCaptureVideoPreviewLayer(session: captura)
        capa.videoGravity = .resizeAspectFill
        view.layer.addSublayer(capa)
        self.capa = capa
    }

    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        capa?.frame = view.bounds
    }

    override func viewWillAppear(_ animated: Bool) {
        super.viewWillAppear(animated)
        cola.async { [captura] in captura.startRunning() }
    }

    override func viewDidDisappear(_ animated: Bool) {
        super.viewDidDisappear(animated)
        cola.async { [captura] in captura.stopRunning() }
    }

    func metadataOutput(_ output: AVCaptureMetadataOutput, didOutput objetos: [AVMetadataObject],
                        from connection: AVCaptureConnection) {
        guard !terminado, let texto = (objetos.first as? AVMetadataMachineReadableCodeObject)?.stringValue else { return }
        terminado = alVer(texto)
    }
}
