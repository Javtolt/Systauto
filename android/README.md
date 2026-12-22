# App de Android

Kotlin y Jetpack Compose, sin Kotlin Multiplatform ([decisión del 13-dic](../docs/decisiones.md)). Android 8 (API 26)
o superior.

## Cómo está montado

- `nucleo/`: **Kotlin puro, sin el SDK de Android**. Es una compilación de Gradle aparte, incluida en la de la app,
  para poder probarlo en cualquier sitio (también en el entorno de Claude, que no llega al SDK de Android).
  - `Modelos.kt`: lo que da y recibe la API, con los mismos nombres que el servidor.
  - `ApiCliente.kt`: llamadas a la API y sus fallos (sin conexión, sesión caducada, rechazado, fallo del servidor).
    Solo HTTPS (HTTP únicamente si se pide, para el emulador en la versión de depuración).
  - `Cambios.kt`: la copia de los datos y los cambios pendientes (crear, cambiar y borrar vehículos, registros y
    avisos), cada uno con su petición y con cómo se ve en la copia mientras no llega al servidor.
  - `Repositorio.kt`: copia local en un archivo JSON, cola de cambios y sincronización.
  - `Avisos.kt`: estado de los avisos (vencido, pronto, al día) con la misma regla que el servidor.
  - `Numeros.kt`: importes a céntimos y cantidades a milésimas sin coma flotante.
  - `LecturaFoto.kt`: qué números del texto de una foto son litros, importe, precio, fecha o km.
  - `ColorVehiculo.kt`: qué color de la paleta le toca a cada vehículo (la misma fórmula que en iPhone).
- `app/`: la app.
  - `SystautoApp.kt`: sesión y sincronización (al abrir la app, tras cada cambio y al volver la red).
  - `GuardaSesion.kt`: servidor y token; el token, cifrado con una clave del almacén de claves de Android.
  - `Ocr.kt`: OCR en el móvil con ML Kit (modelo incluido: no descarga nada ni manda la foto fuera). ML Kit no es
    libre: la licencia tiene un permiso adicional para enlazarlo ([`LICENSE-EXCEPCION-MLKIT.md`](../LICENSE-EXCEPCION-MLKIT.md)).
  - `ui/`: pantallas. `Raiz.kt` (navegación), `PantallaConectar.kt`, `PantallaInicio.kt`, `PantallaVehiculo.kt`,
    `FormVehiculo.kt`, `FormRegistro.kt` (repostaje nuevo en tres pasos, con fotos), `FormAviso.kt`,
    `PantallaAjustes.kt`. `Tema.kt`: diseño «E · Limpia» ([`docs/diseno-apps.md`](../docs/diseno-apps.md)): casi
    blanco y negro, modo oscuro según el teléfono y color solo en lo medido. La tarjeta del vehículo ya acepta una
    foto, a la espera de que el servidor la guarde.

## Sin conexión

Mismas reglas que la app de iPhone ([`sincronizacion-apps.md`](../docs/sincronizacion-apps.md), en la PR de la app de iPhone), salvo que aquí la cola no se compacta: el móvil guarda una copia completa y una cola de cambios. Al sincronizar,
primero manda los cambios en orden y después baja todo de nuevo, que sustituye a la copia (así se entera de lo
borrado o cambiado en la web); lo que siga pendiente se enseña encima. Manda el servidor y gana el último cambio.

- Crear lleva el id puesto por el móvil, así que repetirlo no duplica; cambiar manda el registro entero; borrar algo
  que ya no está se da por hecho. Por eso un cambio se puede reintentar sin miedo si se pierde la respuesta.
- Un cambio que el servidor rechaza (400, 403, 404, 409…) sale de la cola y se enseña en Ajustes.
- Sin conexión o con un fallo del servidor, se para y lo que queda se manda la próxima vez, en el mismo orden. Con la
  sesión caducada se pide entrar otra vez sin perder nada.
- Marcar un aviso como hecho también va a la cola: el servidor calcula el siguiente desde la fecha y los km que se
  mandan, así que repetirlo da lo mismo. El móvil hace el mismo cálculo para enseñarlo al momento.
- La copia es un archivo privado de la app (Android cifra el almacenamiento del móvil). Sin copia de seguridad en la
  nube de Google ni transferencia a otro móvil. Cerrar sesión la borra.

## Probarla

```sh
cd android
./gradlew -p nucleo test        # núcleo, sin el SDK de Android
./gradlew :app:assembleDebug    # app (necesita el SDK de Android, por ejemplo con Android Studio)
```

La versión de depuración admite `http://` solo en dos casos: `http://10.0.2.2:8080` en el emulador (el servidor en el
propio ordenador) y direcciones de Tailscale (`100.x.y.z` o `*.ts.net`), que ya va cifrado; nunca por la wifi. La
versión de las tiendas solo admite HTTPS; desde casa, con los certificados de Tailscale (punto 19 del
[traspaso](../docs/TRASPASO.md)).

La CI (`.github/workflows/android.yml`) pasa las pruebas, compila, pasa lint y deja el APK de depuración como
artefacto de la ejecución durante 7 días.

Para Google Play, el workflow **Tienda Android** genera el `.aab` firmado ([pasos](../docs/tiendas.md#subir-una-versión)).
