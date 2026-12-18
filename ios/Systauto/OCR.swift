import UIKit
import Vision

/// Texto de una foto, leído en el propio iPhone con Vision (gratis y sin mandar la foto a ningún sitio).
enum OCR {
    /// Líneas de texto de arriba abajo. Vacío si no se lee nada.
    static func lineas(de imagen: UIImage) async -> [String] {
        guard let cg = imagen.cgImage else { return [] }
        let orientacion = CGImagePropertyOrientation(imagen.imageOrientation)
        return await withCheckedContinuation { continuacion in
            let peticion = VNRecognizeTextRequest { peticion, _ in
                let observaciones = (peticion.results as? [VNRecognizedTextObservation]) ?? []
                // Vision da y desde abajo: se ordena de arriba abajo y, en la misma altura, de izquierda a derecha.
                let ordenadas = observaciones.sorted {
                    abs($0.boundingBox.midY - $1.boundingBox.midY) > 0.01
                        ? $0.boundingBox.midY > $1.boundingBox.midY
                        : $0.boundingBox.minX < $1.boundingBox.minX
                }
                continuacion.resume(returning: ordenadas.compactMap { $0.topCandidates(1).first?.string })
            }
            peticion.recognitionLevel = .accurate
            peticion.recognitionLanguages = ["es-ES", "en-US"]
            peticion.usesLanguageCorrection = false  // son números: la corrección los «arregla» mal
            let manejador = VNImageRequestHandler(cgImage: cg, orientation: orientacion)
            DispatchQueue.global(qos: .userInitiated).async {
                do {
                    try manejador.perform([peticion])
                } catch {
                    continuacion.resume(returning: [])
                }
            }
        }
    }
}

extension CGImagePropertyOrientation {
    init(_ o: UIImage.Orientation) {
        switch o {
        case .up: self = .up
        case .down: self = .down
        case .left: self = .left
        case .right: self = .right
        case .upMirrored: self = .upMirrored
        case .downMirrored: self = .downMirrored
        case .leftMirrored: self = .leftMirrored
        case .rightMirrored: self = .rightMirrored
        @unknown default: self = .up
        }
    }
}
