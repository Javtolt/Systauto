// swift-tools-version:6.0
// Núcleo de la app de iPhone sin interfaz: modelos, cliente de la API, copia local, sincronización y lectura del
// texto de tickets y del cuadro. Solo usa Foundation, así que sus pruebas corren también en Linux.
import PackageDescription

let package = Package(
    name: "SystautoKit",
    platforms: [.iOS(.v16), .macOS(.v13)],
    products: [
        .library(name: "SystautoKit", targets: ["SystautoKit"])
    ],
    targets: [
        .target(name: "SystautoKit"),
        .testTarget(name: "SystautoKitTests", dependencies: ["SystautoKit"]),
    ]
)
