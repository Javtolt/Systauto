# Traspaso

Documento para retomar el proyecto sin contexto previo. Actualizado el **22-dic-2026**.

## Lo que falta — empezar por aquí

Lista numerada. Al terminar algo, se quita en la misma PR. Los números no se reutilizan: lo nuevo lleva el
siguiente (último usado: 34).

1. **CLA: activar la firma** (Javier). El texto ya está en [`CLA.md`](CLA.md), pendiente de que lo mire un abogado
   (junto con el permiso adicional para ML Kit, [`LICENSE-EXCEPCION-MLKIT.md`](../LICENSE-EXCEPCION-MLKIT.md))
   antes de aceptar la primera PR externa. Falta: crear un gist (puede ser secreto) con ese `CLA.md`, entrar en
   [cla-assistant.io](https://cla-assistant.io) con GitHub, «Configure CLA», elegir `Javtolt/Systauto`, pegar la URL
   *raw* del gist y añadir `*[bot]` a las excepciones. No usa workflows ni `pull_request_target`.
2. **Clave gratuita de Gemini** (la pone Javier, opcional): crear una clave en el plan gratis de
   [AI Studio](https://aistudio.google.com/apikey) y guardarla en *Settings → Secrets and variables → Actions → New
   repository secret* como `GEMINI_API_KEY`; opcional, lo mismo con `GROQ_API_KEY` (gratis) de reserva. Sin ellas,
   solo revisa Codex. Las etiquetas `revisar` y `compilar` ya están creadas.
3. **Activar en GitHub** (Javier; el agente no tiene permiso para cambiar estos ajustes):
   - Aviso privado de vulnerabilidades: *Settings → Advanced Security* (o *Code security*) *→ Private vulnerability reporting → Enable*.
   - Proteger `main`: *Settings → Branches → Add classic branch protection rule*, patrón `main`, marcar «Require a
     pull request before merging» (sin aprobaciones obligatorias, porque eres el único mantenedor) y «Require
     conversation resolution»; dejar sin marcar «Allow force pushes» y «Allow deletions».
6. **Marca y dominio «Systauto»**: en una búsqueda web (16-dic) no aparece nadie usando el nombre. Falta lo
   oficial (Javier, 5 minutos): buscar «Systauto» en [TMview](https://www.tmdn.org/tmview/) (marcas de la UE y de
   España a la vez) y mirar si `systauto.com`, `.es` y `.app` están libres en un registrador. Registrar la marca en
   la OEPM por internet cuesta unos 130 € la primera clase y unos 85 € cada clase más (tarifas de 2025; comprobar
   las de 2026). Clases útiles: 9 (software) y 42 (servicio en línea).
7. **Probar el OCR del móvil con tickets reales** de taller y gasolinera (sin subirlos al repositorio) antes de
   prometerlo como lo que diferencia el producto.
8. **Precios de los planes de pago** y diseño del acceso remoto con túnel. No antes de tener la primera versión.
26. **Publicar las apps en Google Play y App Store**. Fichas, formularios y lo que falta en
    [`tiendas.md`](tiendas.md); política de privacidad en [`privacidad.md`](privacidad.md). La app ya está creada en
    Play Console (18-dic, `io.github.javtolt.systauto`). Bloquean la publicación (borrar la cuenta ya está en las dos apps):
    servidor de demostración (punto 20), prueba cerrada de 14 días con 12 personas y capturas de iPhone. La subida a la
    prueba interna de Play y a TestFlight está preparada (`tienda-android.yml` y `tienda-ios.yml`); faltan el
    entorno `tiendas` de GitHub con sus secretos y crear la app en App Store Connect ([pasos](tiendas.md#subir-una-versión)).
11. **Web** ([`web/`](../web/README.md)): se ven, añaden, cambian y borran vehículos (con foto), apuntes y avisos dentro de Home Assistant.
    Lleva los dibujos y colores del diseño S con un reparto propio para ordenador ([`diseno-apps.md`](diseno-apps.md#la-web-en-el-ordenador)).
    Falta: leer fotos de tickets y el trip (solo en las apps); compartir vehículos; servirla también sin Home
    Assistant (Docker: la imagen de `servidor/` no la lleva); y describir la API en OpenAPI, de donde saldrán los tipos
    (hoy `web/src/lib/modelos.ts` va a mano).
17. **Documentos (facturas, tickets, papeles del coche)**: tabla `documentos`, subida, descarga, tipo comprobado
    por el contenido (JPEG, PNG, HEIC, WebP y PDF) y ligado a un registro o suelto. Permisos del vehículo
    (`sql_permiso!`). Ver [arquitectura.md](arquitectura.md#documentos). **Ya está la base** (con la foto del
    vehículo, 18-dic): `servidor/src/archivos.rs` guarda en la carpeta `SYSTAUTO_ALMACEN` (`0700`, archivos `0600`)
    con nombre aleatorio dentro de la carpeta del propietario, descarga con URL firmada de 15 minutos (relativa a la
    base del servidor y solo si la clave sigue en uso), tamaño máximo `SYSTAUTO_MAX_SUBIDA_MB`, una subida a la vez
    y fotos vueltas a codificar en JPEG sin EXIF. Lo que deja de usarse lo apunta un disparador en
    `archivos_por_borrar` y se borra del disco después, con reintentos. Falta: la tabla, los PDF (se guardan tal
    cual, comprobando que lo son), **HEIC** (hoy se rechaza: hace falta libheif, que es C, o que las apps manden
    JPEG), el almacén S3 para el alojado, una clave de firma fija si hay varias copias del servidor (hoy se genera al
    arrancar), y borrar los archivos escritos que nunca llegaron a la base (corte entre guardar y apuntar; no se
    pueden descargar).
18. **Conceptos de un registro** (`registro_lineas`: aceite, filtro, mano de obra… con su importe) e **historial de
    cambios** («gana el último cambio y se guarda el anterior», de [arquitectura.md](arquitectura.md)). Hoy un
    registro tiene un solo importe y un cambio pisa al anterior sin guardarlo.
15. **Sesiones de la web y de las apps**: cookie `HttpOnly` + `SameSite` con protección CSRF para la web; tokens
    cortos que se renuevan en las apps; llaves de acceso (passkeys) y OIDC opcional. Hoy hay un solo tipo de
    sesión: token `Bearer` de 30 días.
19. **App de Home Assistant** ([`home-assistant/`](../home-assistant/systauto/DOCS.md)). La 0.5.0 está publicada e instalada
    en un Home Assistant de verdad (22-dic), con un móvil Android conectado por Tailscale. Falta:
    conectar un móvil por HTTPS, y medir la
    memoria en una Raspberry Pi 4 (en un PC, unos 85-110 MB en reposo).
31. **Cambiar y recuperar la contraseña**: no hay ninguna de las dos. Hoy, quien olvida la contraseña de la única
    cuenta tiene que borrar los datos del servidor y empezar de cero. Falta: cambiarla con la sesión abierta
    (pidiendo la actual y cerrando las demás sesiones) y una vía de recuperación para el administrador que exija
    acceso a la máquina (en Home Assistant, desde el ingress), nunca por el puerto de la API.
32. **Entrar con un QR**: hecho en el servidor, la web y las dos apps (`servidor/src/vincular.rs`). Falta probarlo con un
    móvil de verdad (la foto de Android a distintas distancias y pantallas; el escáner del iPhone solo está compilado;
    confirmar la cuenta y el servidor, también solo compilado) y
    ver y cerrar desde la web las sesiones abiertas en otros móviles, que hoy no se puede.
33. **Entrar con Google y con Apple** (pedido por Javier el 22-dic). No evita escribir la dirección del servidor: eso lo hace
    el QR. En la web no vale para una instalación en casa: Google exige para sus clientes web HTTPS y un dominio público,
    no una IP. En las apps hace falta: que Javier cree los clientes en Google Cloud y active la capacidad en Apple; firmar
    el APK siempre con la misma clave (hoy la de depuración cambia en cada CI, y Google la comprueba); que el servidor
    valide el token de Google o Apple con sus claves públicas; y enlazarlo solo desde una sesión ya abierta, nunca por
    tener el mismo correo.
34. **Importar el historial** (Excel, CSV y LubeLogger; `web/src/lib/importar/` y `servidor/src/importar.rs`): hecho en la web.
    Falta probarlo con una exportación real de LubeLogger y con un Excel de verdad (sin subirlos al repositorio: las
    columnas de LubeLogger se han sacado de su código). No entran los archivos adjuntos ni los recordatorios de LubeLogger,
    ni los `.xls` antiguos o `.ods`.
20. **Servidor de demostración para la revisión de las tiendas**: Apple y Google piden un servidor y una cuenta de
    prueba para revisar una app que necesita servidor. Pequeño, público, con datos inventados y en un plan gratis.
    Antes de subir la primera app.
21. **API para la copia sin conexión de las apps**: pedir «lo que ha cambiado desde X» (por `actualizado_en` o un
    contador) y saber **qué se ha borrado** (ya se guarda: tabla `borrados`, migración 0005), además de decidir qué
    documentos se guardan en el móvil. Ya no bloquea: la app de iPhone descarga todo en cada sincronización y así
    se entera de lo borrado ([`sincronizacion-apps.md`](sincronizacion-apps.md)); esto es para bajar solo lo nuevo
    cuando haya muchos datos.
22. **Repostaje con fotos en las apps** (surtidor o ticket + cuadro, y «¿has llenado?»): diseño y puntos débiles
    en [`repostaje-con-fotos.md`](repostaje-con-fotos.md). Ya están la pantalla y la lectura en las dos apps: iPhone
    con Vision (`ios/Systauto/Repostaje.swift`, reglas en `ios/SystautoKit/Sources/SystautoKit/Lectura.swift`) y
    Android con ML Kit (`android/app/.../ui/FormRegistro.kt`, reglas en `android/nucleo/.../LecturaFoto.kt`). Falta
    afinar las reglas con fotos reales (punto 7) y guardar las fotos como documentos (punto 17). El trip va como
    alternativa (decidido el 18-dic).
23. **App de iPhone: lo que falta para probarla en serio y publicarla** ([`ios/README.md`](../ios/README.md)):
    - Probarla en un iPhone de verdad contra el servidor de casa (Javier): entrar, apuntar sin conexión, volver a
      casa y ver que sube; repostaje con fotos reales de tickets y del cuadro.
    - Guardar las fotos del repostaje como documentos cuando exista el punto 17 (hoy solo se leen y se descartan).
    - Diseño del garaje aplicado ([`diseno-apps.md`](diseno-apps.md)), pero **nadie lo ha visto en un iPhone**: solo está
      compilado. Falta mirarlo (también con la letra grande y en modo claro), ver la foto de verdad y pulir el icono.
    - Equipo de firma y ficha de la App Store (necesita el servidor de demostración, punto 20). El identificador ya
      es el definitivo, `io.github.javtolt.systauto` (decidido el 18-dic).
    - Avisar dentro de los formularios si no se pudo guardar en el iPhone (hoy el formulario no se cierra y el
      aviso sale en el garaje; solo pasa con el disco lleno).
    - Compartir vehículos y exportar los datos: ya están en la API, falta ponerlos en la app. Borrar la cuenta ya
      está en Ajustes (pide la contraseña y borra también la copia del iPhone).
    - Pasar la app a Swift 6 estricto (hoy el núcleo ya lo está; la app compila en modo Swift 5).
    - Crear la primera cuenta desde la app (hoy se crea desde la API o la web).
24. **App de Android: lo que falta para probarla en serio y publicarla** ([`android/README.md`](../android/README.md)):
    - Probarla en un móvil de verdad contra el servidor de casa (Javier): entrar, apuntar sin conexión, volver a
      casa y ver que sube; repostaje con fotos reales de tickets y del cuadro. El APK de depuración sale como
      artefacto de la CI de cada PR.
    - Diseño del garaje y foto del vehículo hechos; falta verlos en un móvil de verdad (cámara, galería, giro de la foto y
      letra grande).
    - Icono definitivo, firma de la versión de publicación (clave fuera del repositorio) y ficha de Google Play (necesita
      el servidor de demostración, punto 20).
    - «Hecho» repetido tras perderse la respuesta: si entre medias otro dispositivo cambia la repetición del aviso, el
      servidor recalcula con la regla nueva. Arreglarlo necesita que el servidor reconozca la operación repetida (un id
      de operación) o una versión del aviso; vale para las dos apps.
    - Sincronizar en segundo plano (WorkManager) y avisos como notificaciones; hoy sincroniza al abrir la app, tras
      cada cambio y al volver la red con la app abierta.
    - Compartir vehículos y exportar los datos: ya están en la API, falta ponerlos en la app. Borrar la cuenta ya
      está en Ajustes (pide la contraseña y borra también la copia del móvil).
27. **«Hecho» de un aviso que no se pueda repetir encima de una edición posterior** (servidor, `avisos.rs`): si el
    móvil manda «hecho», la respuesta se pierde y antes del reintento alguien cambia el aviso en la web, el
    reintento recalcula y pisa ese cambio. Arreglo: un id de operación que el servidor recuerde (o una versión del
    aviso como condición). Poco probable con un solo usuario; afecta a iPhone y Android a la vez.
28. **Límites que faltan antes del alojado**: tope de altas cuando el registro está abierto, y llevar el límite de
    intentos (hoy en memoria, por proceso) a la base si el alojado corre con varios procesos. Si la única cuenta
    de administración se borra, la instalación se queda sin ella: decidir qué hacer cuando la administración sirva
    para algo.
30. **Repostaje del iPhone con otras unidades y monedas** (`ios/Systauto/Repostaje.swift`): hoy da por hecho
    litros (o kWh si el vehículo es eléctrico) y euros. Falta elegir galones y usar la moneda de la cuenta, como
    en el formulario normal de registros. Salió en la revisión a mano del 22-dic; es una función, no un fallo.

## Qué es

Aplicación libre (AGPL-3.0) de mantenimiento de vehículos para particulares. Gratis autoalojada (Docker o add-on
de Home Assistant), de pago alojada. Sin facturación: solo guarda facturas y tickets.

## Dónde lo dejamos

- Configuración inicial del repositorio desde la plantilla común: `AGENTS.md`, revisión de IA, `docs/`.
- Producto ([`producto.md`](producto.md)) y arquitectura ([`arquitectura.md`](arquitectura.md)) escritos, con
  las decisiones técnicas pendientes y una recomendación para cada una.
- Tecnología decidida el 13-dic: Rust (Axum + SQLx), solo Postgres, SvelteKit estática y dos apps nativas.
- Esqueleto del servidor (13-dic): Rust con Axum y SQLx, configuración por variables de entorno, Postgres con
  migraciones, `GET /health`, imagen de Docker, `compose.yaml` y CI. Sin funciones de producto. Base de pruebas
  alojada en Neon (Frankfurt, plan gratis), solo para comprobar `main`: «Prueba en Neon» en verde el 14-dic.
- Cuentas, sesiones y permisos (16-dic): tablas `usuarios`, `sesiones`, `vehiculos` y `vehiculo_accesos`; alta
  (la primera cuenta es la de administración, el resto solo con registro abierto), inicio y cierre de sesión, y
  vehículos con permisos de propietario, edición y lectura. Pruebas de «el usuario B no ve lo de A».
- 18-dic, en la misma PR: compartir con invitaciones de un solo uso, límite de 5 intentos fallidos de contraseña
  cada 15 minutos por cuenta, y borrar la cuenta o exportar sus datos desde la API.
- Registros y avisos (16-dic): tablas `registros` (mantenimiento, reparación, repostaje, gasto y lectura de km;
  importe en céntimos con moneda, distancia y cantidad con su unidad) y `avisos` (por fecha, por distancia o lo
  que llegue antes, con repetición; cubre ITV, seguro e impuesto). El estado de cada aviso (vencido, pronto, al
  día) se calcula con la lectura más alta del vehículo. Mismos permisos que el vehículo, con sus pruebas.
- App de iPhone (18-dic): Swift y SwiftUI en `ios/`, con un núcleo sin interfaz (`SystautoKit`) probado en Linux y
  contra el servidor de verdad. Vehículos, registros, avisos, consumo y repostaje con fotos (OCR con Vision en el
  propio iPhone); copia completa sin conexión y sincronización «manda el servidor» ([`sincronizacion-apps.md`](sincronizacion-apps.md)).
- App de Android (18-dic): Kotlin y Jetpack Compose en `android/`, con un núcleo en Kotlin puro (`android/nucleo`)
  probado sin el SDK de Android. Vehículos, registros, avisos, consumo y repostaje con fotos (OCR con ML Kit en el
  propio móvil); copia completa sin conexión y sincronización «manda el servidor».
- Foto de cada vehículo (18-dic): opcional, para la tarjeta de la lista (diseño E). `PUT` y `DELETE
  /api/vehiculos/{id}/foto`; cada vehículo trae `foto_url` (firmada, caduca) y `foto_cambiada_en`. Es la base del
  almacén de documentos.
- Lo siguiente: los documentos (punto 17).

## Dónde se trabaja

Sesiones de Claude Code en la nube. Antes de cada push: `cargo fmt --check`, `cargo clippy --all-targets -- -D
warnings` y `cargo test` en `servidor/`, con un Postgres local (ver [`servidor/README.md`](../servidor/README.md)).
