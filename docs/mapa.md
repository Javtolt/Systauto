# Mapa del código

Dónde vive cada cosa, para encontrarla **sin recorrer el repositorio**. El porqué, en
[decisiones.md](decisiones.md); el estado, en [TRASPASO.md](TRASPASO.md). Se actualiza en la misma PR que añade,
mueve o renombra algo importante.

## Cómo está montado

- `AGENTS.md` (y `CLAUDE.md`, que es un enlace): qué es el proyecto, forma de trabajar y pautas de revisión.
- `docs/`: traspaso, decisiones, CI, revisión a mano y este mapa.
  - `docs/producto.md`: qué es, para quién, funciones, planes, competencia y diferenciación.
  - `docs/como-funciona.md`: explicación con diagramas para quien llega nuevo (piezas, formas de instalarlo, sin
    conexión, Home Assistant).
  - `docs/arquitectura.md`: piezas, datos, documentos, OCR, Home Assistant, Traccar, RGPD y decisiones
    técnicas pendientes.
- `.github/`: revisión de IA de cada PR.
- `.claude/skills/security-audit/`: skill de auditoría de seguridad de Cloudflare (MIT, ver su `ORIGEN.md`).
- `servidor/`: servidor en Rust ([README](../servidor/README.md)).
  - `src/main.rs`: arranque, logs, parada ordenada y `comprobar-salud` (para el HEALTHCHECK de Docker).
  - `src/lib.rs`: rutas (`app()`) y estado compartido. `src/config.rs`: variables `SYSTAUTO_*`.
  - `src/db.rs`: conexión a Postgres y migraciones. `src/salud.rs`: `GET /health`.
  - `src/auth.rs`: contraseñas (Argon2id), tokens de sesión y el extractor `Sesion` que hace privada una ruta.
  - `src/cuentas.rs`: alta, inicio y cierre de sesión, `GET /api/yo`, borrar la cuenta y exportar sus datos.
  - `src/compartir.rs`: invitaciones de un solo uso y accesos de otros a un vehículo.
  - `src/ingress.rs`: lo que se abre dentro de Home Assistant: la web, su API y el alta de la primera cuenta.
  - `src/vincular.rs`: código de un solo uso del QR para entrar en un móvil.
  - `src/limites.rs`: límite de intentos fallidos de contraseña.
  - `src/vehiculos.rs`: vehículos y la regla de permisos (`sql_permiso!`), que reutilizará todo lo que cuelgue de
    un vehículo. `src/error.rs`: errores de la API.
  - `src/registros.rs`: registros de un vehículo (gastos, mantenimiento, repostajes, lecturas de km).
  - `src/importar.rs`: importar muchos registros de una vez, listar las importaciones y deshacerlas.
  - `src/avisos.rs`: avisos por fecha o distancia, su estado (`calcular_estado`) y «hecho».
  - `src/consumo.rs`: consumo de lleno a lleno a partir de los repostajes (`calcular`).
  - `src/archivos.rs`: almacén de archivos (carpeta `SYSTAUTO_ALMACEN`), URL firmadas de descarga, y comprobar,
    girar, reducir y quitar el EXIF de las fotos (`preparar_foto`). La foto del vehículo está en `src/vehiculos.rs`.
  - `migrations/`: migraciones SQL, en orden; nunca se edita una ya publicada. `0009`: un disparador
    rechaza el alta cuyo id se borró mientras entraba.
  - `tests/`: pruebas contra Postgres (`#[sqlx::test]` crea una base por prueba). `tests/vehiculos.rs`,
    `tests/compartir.rs`, `tests/registros.rs`, `tests/avisos.rs` y `tests/fotos.rs` tienen las de «el usuario B no
    ve lo de A»; `tests/comun/` las ayudas para pedir a la API.
  - `Dockerfile`: imagen en dos fases, distroless y sin root.
- `web/`: web en SvelteKit, de momento solo dentro de Home Assistant ([README](../web/README.md)).
  `src/lib/api.ts` (llamadas y fallos), `calculos.ts` (fechas, gasto por mes, unidades; con pruebas),
  `sesion.svelte.ts` (sesión y datos), `Acceso.svelte` (entrar y primera cuenta), `Menu.svelte` (menú lateral),
  `formularios.ts` (comprobar lo escrito y pasarlo a lo que espera la API; con pruebas), `Ventana.svelte` y `Formulario.svelte`
  (ventana común: guardar, fallos y confirmar un borrado), `Campo.svelte`, `Opciones.svelte`, `FormVehiculo.svelte`,
  `FormRegistro.svelte`, `FormAviso.svelte` y `FormHecho.svelte`, `Gasto.svelte` (gasto por meses), `Apuntes.svelte` (historial con filtro y buscador), `ConectarMovil.svelte` y
  `vincular.ts` (QR para el móvil) y `src/routes/` (pantallas).
  `src/lib/importar/`: `archivo.ts` (leer .xlsx y CSV en el navegador), `filas.ts` (qué es cada columna, fechas, importes, tipo y
  repetidas; pruebas en `importar.test.ts`), `Importar.svelte` (pantalla) y `Hechas.svelte` (deshacer).
- `ios/`: app de iPhone ([README](../ios/README.md)).
  - `SystautoKit/`: paquete de Swift sin interfaz (se prueba en Linux). `Modelos.swift` (lo que da y recibe la
    API), `ClienteAPI.swift` (rutas y errores; `DireccionServidor` exige HTTPS), `Copia.swift` (copia local, cola de
    cambios y estado de los avisos sin conexión), `Sincronizacion.swift` (subir, descargar e integrar),
    `Lectura.swift` (números de tickets, surtidor y cuadro), `Numeros.swift` (céntimos y milésimas),
    `CodigoQr.swift` (QR para entrar), `FechaDia.swift` (fechas sin hora), `AlmacenCopia.swift` (archivo cifrado por el sistema),
    `ColorVehiculo.swift` (color de cada vehículo a partir de su id, igual que en Android),
    `Piezas.swift` (qué pieza lleva cada aviso, cuánto le queda, resumen del consumo y gasto del mes) e
    `IconoVehiculo.swift` (dibujo de cada tipo de vehículo).
    `Tests/`: pruebas, con un servidor falso y una contra el servidor de verdad (`ServidorRealTests`).
  - `Systauto/`: pantallas en SwiftUI. `Estilo.swift` (colores y piezas del diseño), `Libreta.swift` (estado de la app y sesión), `Llavero.swift` (token),
    `OCR.swift` (Vision), `EscanerQr.swift` (cámara para el QR de entrar), `FotoVehiculo.swift` (foto del vehículo: subirla, caché y menú), `Repostaje.swift`, `Garaje.swift` (pantalla principal), `Dibujos.swift` (aguja, piezas y vehículos), `Vehiculos.swift` (el vehículo por dentro y su formulario), `Registros.swift`, `Avisos.swift`, `Ajustes.swift`, `BorrarCuenta.swift` (borrar la cuenta desde Ajustes).
  - `Systauto.xcodeproj`: proyecto de Xcode con la carpeta `Systauto/` enlazada (los archivos nuevos entran solos).
- `docs/sincronizacion-apps.md`: reglas de la copia sin conexión, comunes a iPhone y Android.
- `docs/diseno-apps.md`: guía de diseño de las apps (colores, letra, icono y pantallas clave), común a iPhone y Android.
- `android/`: app de Android ([README](../android/README.md)).
  - `nucleo/`: Kotlin puro, sin el SDK de Android (`./gradlew -p nucleo test`). `Modelos.kt` (lo que da y recibe la
    API), `ApiCliente.kt` (llamadas y fallos; solo HTTPS), `Cambios.kt` (copia y cambios pendientes),
    `Repositorio.kt` (archivo local, cola y sincronización), `Avisos.kt` (estado sin conexión), `CodigoQr.kt` (leer el QR para entrar), `Numeros.kt`
    (céntimos y milésimas), `LecturaFoto.kt` (números de tickets, surtidor y cuadro), `ColorVehiculo.kt` (color de
    cada vehículo, igual que en iPhone), `Piezas.kt` e `IconoVehiculo.kt` (como en iPhone). Pruebas en `src/test/`, con un
    servidor falso.
  - `app/`: `SystautoApp.kt` (sesión y cuándo sincronizar), `GuardaSesion.kt` (token cifrado), `Ocr.kt` (ML Kit y la foto del QR),
    `FotosVehiculo.kt` (preparar la foto del vehículo y su caché) y `ui/` (pantallas en Compose; `Tema.kt` lleva los
    colores y la letra de `docs/diseno-apps.md`; `Dibujos.kt`, la aguja, las piezas y los vehículos; `Garaje.kt`, lo común al garaje y a la ficha; `FotoVehiculo.kt`, la foto y el menú «Más»).
  - `gradle/libs.versions.toml`: versiones de todas las dependencias.
- `home-assistant/systauto/`: app de Home Assistant. `config.yaml` (versión, puertos, opciones, copia), `Dockerfile`,
  `iniciar.sh` (arranca y para Postgres y el servidor), `DOCS.md` (instalación y conexión del móvil).
  `home-assistant/probar.sh` prueba la imagen entera. `repository.yaml`, en la raíz, lo pide Home Assistant.
- `compose.yaml` + `.env.example`: autoalojado con Docker (servidor + Postgres).
- `LICENSE-EXCEPCION-MLKIT.md`: permiso adicional de la AGPL para enlazar Google ML Kit (OCR de Android).
- `docs/CLA.md`: acuerdo de licencia de colaborador. `docs/consejo-alcance-v1.md`: consejo sobre el alcance de la
  primera versión.
- `docs/tiendas.md`: fichas de Google Play y App Store, respuestas de sus formularios y lo que falta para
  publicar; `docs/tiendas/` sus imágenes y el script que enmarca las capturas. `docs/privacidad.md`: política de privacidad de las apps (se enlaza desde las tiendas).
- `docs/repostaje-con-fotos.md`: repostaje con fotos (surtidor, ticket, cuadro) y cálculo del consumo.
- `docs/neon.md`: base de pruebas alojada y cómo se configura su secreto.
- `docs/borrar-cuenta.md`: página pública de cómo borrar la cuenta (la enlazan Google Play y la App Store).

## Workflows y scripts

- `.github/workflows/servidor.yml`: formato, clippy, pruebas e imagen, una vez por PR que toque `servidor/`.
- `.github/workflows/ios.yml`: pruebas de `SystautoKit` y compilación de la app en un Mac, una vez por PR que toque
  `ios/` (etiqueta «compilar» para repetir, también en borrador).
- `.github/workflows/capturas.yml` + `android/capturas/`: capturas de Google Play con datos inventados (servidor de
  prueba y emulador). La prueba que recorre la app está en `android/app/src/androidTest/`.
- `.github/workflows/android.yml`: pruebas del núcleo, compilación, lint y APK de depuración, una vez por PR que toque
  `android/` (etiqueta «compilar» para repetir, también en borrador).
- `.github/workflows/tienda-android.yml` y `tienda-ios.yml`: versiones firmadas para Google Play (deja el `.aab`) y
  TestFlight (la sube), a mano desde `main`. `android/crear-clave-subida.sh` crea la clave de Android;
  `ios/ExportOptions.plist`, cómo se firma en iPhone. Pasos en [tiendas.md](tiendas.md#subir-una-versión).
- `.github/workflows/app-ha.yml`: imagen de la app de Home Assistant: prueba en las PR y publicación a mano desde `main`.
  `.github/scripts/etiqueta-libre.sh` para la publicación si esa versión ya existe.
- `.github/workflows/web.yml`: tipos, pruebas y compilación de la web, una vez por PR que toque `web/`.
- `.github/workflows/neon.yml`: arranca `main` contra la base de Neon (al fusionar o a mano).
- `.github/workflows/revision-ia.yml` + `.github/scripts/revision-ia.py`: revisión de IA de cada PR de una rama
  del repositorio ([ci.md](ci.md)).
