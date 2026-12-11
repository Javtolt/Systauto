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
- Código: todavía no hay.

## Workflows y scripts

- `.github/workflows/revision-ia.yml` + `.github/scripts/revision-ia.py`: revisión de IA de cada PR de una rama
  del repositorio ([ci.md](ci.md)).
