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
  - `src/limites.rs`: límite de intentos fallidos de contraseña.
  - `src/vehiculos.rs`: vehículos y la regla de permisos (`sql_permiso!`), que reutilizará todo lo que cuelgue de
    un vehículo. `src/error.rs`: errores de la API.
  - `src/registros.rs`: registros de un vehículo (gastos, mantenimiento, repostajes, lecturas de km).
  - `src/avisos.rs`: avisos por fecha o distancia, su estado (`calcular_estado`) y «hecho».
  - `src/consumo.rs`: consumo de lleno a lleno a partir de los repostajes (`calcular`).
  - `migrations/`: migraciones SQL, en orden; nunca se edita una ya publicada.
  - `tests/`: pruebas contra Postgres (`#[sqlx::test]` crea una base por prueba). `tests/vehiculos.rs`,
    `tests/compartir.rs`, `tests/registros.rs` y `tests/avisos.rs` tienen las de «el usuario B no ve lo de A»;
    `tests/comun/` las ayudas para pedir a la API.
  - `Dockerfile`: imagen en dos fases, distroless y sin root.
- `ios/`: app de iPhone ([README](../ios/README.md)).
  - `SystautoKit/`: paquete de Swift sin interfaz (se prueba en Linux). `Modelos.swift` (lo que da y recibe la
    API), `ClienteAPI.swift` (rutas y errores; `DireccionServidor` exige HTTPS), `Copia.swift` (copia local, cola de
    cambios y estado de los avisos sin conexión), `Sincronizacion.swift` (subir, descargar e integrar),
    `Lectura.swift` (números de tickets, surtidor y cuadro), `Numeros.swift` (céntimos y milésimas),
    `FechaDia.swift` (fechas sin hora), `AlmacenCopia.swift` (archivo cifrado por el sistema),
    `ColorVehiculo.swift` (color de cada vehículo a partir de su id, igual que en Android).
    `Tests/`: pruebas, con un servidor falso y una contra el servidor de verdad (`ServidorRealTests`).
  - `Systauto/`: pantallas en SwiftUI. `Estilo.swift` (colores y piezas del diseño), `Libreta.swift` (estado de la app y sesión), `Llavero.swift` (token),
    `OCR.swift` (Vision), `Repostaje.swift`, `Vehiculos.swift`, `Registros.swift`, `Avisos.swift`, `Ajustes.swift`, `BorrarCuenta.swift` (borrar la cuenta desde Ajustes).
  - `Systauto.xcodeproj`: proyecto de Xcode con la carpeta `Systauto/` enlazada (los archivos nuevos entran solos).
- `docs/sincronizacion-apps.md`: reglas de la copia sin conexión, comunes a iPhone y Android.
- `docs/diseno-apps.md`: guía de diseño de las apps (colores, letra, icono y pantallas clave), común a iPhone y Android.
- `compose.yaml` + `.env.example`: autoalojado con Docker (servidor + Postgres).
- `docs/CLA.md`: acuerdo de licencia de colaborador. `docs/consejo-alcance-v1.md`: consejo sobre el alcance de la
  primera versión.
- `docs/repostaje-con-fotos.md`: repostaje con fotos (surtidor, ticket, cuadro) y cálculo del consumo.
- `docs/neon.md`: base de pruebas alojada y cómo se configura su secreto.

## Workflows y scripts

- `.github/workflows/servidor.yml`: formato, clippy, pruebas e imagen, una vez por PR que toque `servidor/`.
- `.github/workflows/ios.yml`: pruebas de `SystautoKit` y compilación de la app en un Mac, una vez por PR que toque
  `ios/` (etiqueta «compilar» para repetir, también en borrador).
- `.github/workflows/neon.yml`: arranca `main` contra la base de Neon (al fusionar o a mano).
- `.github/workflows/revision-ia.yml` + `.github/scripts/revision-ia.py`: revisión de IA de cada PR de una rama
  del repositorio ([ci.md](ci.md)).
