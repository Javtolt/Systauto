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
  - `src/cuentas.rs`: alta, inicio y cierre de sesión, `GET /api/yo`.
  - `src/vehiculos.rs`: vehículos y la regla de permisos (`sql_permiso!`), que reutilizará todo lo que cuelgue de
    un vehículo. `src/error.rs`: errores de la API.
  - `src/registros.rs`: registros de un vehículo (gastos, mantenimiento, repostajes, lecturas de km).
  - `src/avisos.rs`: avisos por fecha o distancia, su estado (`calcular_estado`) y «hecho».
  - `src/consumo.rs`: consumo de lleno a lleno a partir de los repostajes (`calcular`).
  - `src/archivos.rs`: almacén de archivos (carpeta `SYSTAUTO_ALMACEN`), URL firmadas de descarga, y comprobar,
    girar, reducir y quitar el EXIF de las fotos (`preparar_foto`). La foto del vehículo está en `src/vehiculos.rs`.
  - `migrations/`: migraciones SQL, en orden; nunca se edita una ya publicada.
  - `tests/`: pruebas contra Postgres (`#[sqlx::test]` crea una base por prueba). `tests/vehiculos.rs`,
    `tests/registros.rs`, `tests/avisos.rs` y `tests/fotos.rs` tienen las de «el usuario B no ve lo de A»; `tests/comun/` las ayudas para pedir a la API.
  - `Dockerfile`: imagen en dos fases, distroless y sin root.
- `compose.yaml` + `.env.example`: autoalojado con Docker (servidor + Postgres).
- `docs/CLA.md`: acuerdo de licencia de colaborador. `docs/consejo-alcance-v1.md`: consejo sobre el alcance de la
  primera versión.
- `docs/repostaje-con-fotos.md`: repostaje con fotos (surtidor, ticket, cuadro) y cálculo del consumo.
- `docs/neon.md`: base de pruebas alojada y cómo se configura su secreto.

## Workflows y scripts

- `.github/workflows/servidor.yml`: formato, clippy, pruebas e imagen, una vez por PR que toque `servidor/`.
- `.github/workflows/neon.yml`: arranca `main` contra la base de Neon (al fusionar o a mano).
- `.github/workflows/revision-ia.yml` + `.github/scripts/revision-ia.py`: revisión de IA de cada PR de una rama
  del repositorio ([ci.md](ci.md)).
