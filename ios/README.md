# App de iPhone

App nativa en Swift y SwiftUI (iOS 16 o superior). Hace lo mismo que la API: vehículos, registros, avisos,
consumo y repostaje con fotos, y funciona sin conexión con una copia completa
([reglas de la sincronización](../docs/sincronizacion-apps.md)).

## Cómo está montada

- `SystautoKit/`: paquete de Swift **sin interfaz**, solo con Foundation. Modelos de la API, cliente HTTP, copia
  local y cola de cambios, sincronización, estado de los avisos y lectura del texto de tickets y del cuadro. Sus
  pruebas corren también en Linux.
- `Systauto/`: la app (SwiftUI). `Libreta.swift` es el estado de la app; `Llavero.swift` guarda el token en el
  llavero; `OCR.swift` lee el texto de una foto con Vision, en el propio iPhone; el resto son pantallas.
- `Systauto.xcodeproj`: proyecto de Xcode 16 o superior. La carpeta `Systauto/` está enlazada entera: un archivo
  nuevo dentro entra solo en la app, sin tocar el proyecto.

## Abrirla y probarla en un iPhone (en un Mac)

1. Abre `ios/Systauto.xcodeproj` con Xcode 16 o superior.
2. En el objetivo **Systauto → Signing & Capabilities**, elige tu equipo de desarrollo. El identificador es
   `io.github.javtolt.systauto`; para probarla con otra cuenta de Apple, cámbialo por uno tuyo.
3. Conecta el iPhone y pulsa Ejecutar. Al entrar, escribe la dirección de tu servidor; el iPhone solo se conecta
   por **HTTPS** (con Tailscale, activa los certificados HTTPS de tu red privada; punto 19 del traspaso).

## Pruebas

```sh
cd ios/SystautoKit
swift test                      # en un Mac
docker run --rm -v "$PWD":/kit -w /kit swift:6.2-noble swift test   # en Linux
```

Prueba contra un servidor de verdad (recién creado, sin cuentas; crea la primera):

```sh
# en otra terminal: servidor con una base vacía escuchando en 127.0.0.1:8090 (ver servidor/README.md)
docker run --rm --network host -e SYSTAUTO_PRUEBA_SERVIDOR=http://127.0.0.1:8090 \
  -v "$PWD":/kit -w /kit swift:6.2-noble swift test --filter ServidorReal
```

La interfaz solo compila en un Mac. En cada PR que toque `ios/`, el workflow **iPhone** (`.github/workflows/ios.yml`)
pasa las pruebas y compila la app para el simulador; con la etiqueta «compilar» se repite, también en borrador.

Para TestFlight, el workflow **Tienda iPhone** la firma y la sube, sin Mac ([pasos](../docs/tiendas.md#subir-una-versión)).

## Qué falta

En [`docs/TRASPASO.md`](../docs/TRASPASO.md), puntos 22 y 23.
