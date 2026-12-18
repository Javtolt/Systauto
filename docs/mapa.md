# Mapa del código

Dónde vive cada cosa, para encontrarla **sin recorrer el repositorio**. El porqué, en
[decisiones.md](decisiones.md); el estado, en [TRASPASO.md](TRASPASO.md). Se actualiza en la misma PR que añade,
mueve o renombra algo importante.

## Cómo está montado

- `AGENTS.md` (y `CLAUDE.md`, que es un enlace): qué es el proyecto, forma de trabajar y pautas de revisión.
- `docs/`: traspaso, decisiones, CI, revisión a mano y este mapa.
  - `docs/producto.md`: qué es, para quién, funciones, planes, competencia y diferenciación.
  - `docs/arquitectura.md`: piezas, datos, documentos, OCR, Home Assistant, Traccar, RGPD y decisiones
    técnicas pendientes.
- `.github/`: revisión de IA de cada PR.
- `.claude/skills/security-audit/`: skill de auditoría de seguridad de Cloudflare (MIT, ver su `ORIGEN.md`).
- `servidor/`: servidor en Rust ([README](../servidor/README.md)).
  - `src/main.rs`: arranque, logs, parada ordenada y `comprobar-salud` (para el HEALTHCHECK de Docker).
  - `src/lib.rs`: rutas (`app()`) y estado compartido. `src/config.rs`: variables `SYSTAUTO_*`.
  - `src/db.rs`: conexión a Postgres y migraciones. `src/salud.rs`: `GET /health`.
  - `migrations/`: migraciones SQL, en orden; nunca se edita una ya publicada.
  - `tests/`: pruebas contra Postgres (`#[sqlx::test]` crea una base por prueba).
  - `Dockerfile`: imagen en dos fases, distroless y sin root.
- `compose.yaml` + `.env.example`: autoalojado con Docker (servidor + Postgres).
- `docs/CLA.md`: acuerdo de licencia de colaborador. `docs/consejo-alcance-v1.md`: consejo sobre el alcance de la
  primera versión.
- `docs/tiendas.md`: fichas de Google Play y App Store, respuestas de sus formularios y lo que falta para
  publicar; `docs/tiendas/` sus imágenes y el script que enmarca las capturas. `docs/privacidad.md`: política de privacidad de las apps (se enlaza desde las tiendas).
- `docs/neon.md`: base de pruebas alojada y cómo se configura su secreto.

## Workflows y scripts

- `.github/workflows/servidor.yml`: formato, clippy, pruebas e imagen, una vez por PR que toque `servidor/`.
- `.github/workflows/neon.yml`: arranca `main` contra la base de Neon (al fusionar o a mano).
- `.github/workflows/revision-ia.yml` + `.github/scripts/revision-ia.py`: revisión de IA de cada PR de una rama
  del repositorio ([ci.md](ci.md)).
