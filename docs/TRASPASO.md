# Traspaso

Documento para retomar el proyecto sin contexto previo. Actualizado el **13-dic-2026**.

## Lo que falta — empezar por aquí

Lista numerada. Al terminar algo, se quita en la misma PR. Los números no se reutilizan: lo nuevo lleva el
siguiente (último usado: 11).

1. **Texto del CLA y cómo se firma** (CLA Assistant u otro). Mientras no esté, no se aceptan PR externas.
   Conviene que lo mire un abogado antes de aceptar la primera.
2. **Secretos de la revisión de IA** (los pone Javier): `GEMINI_API_KEY`, `DEEPSEEK_API_KEY` y, opcional,
   `GROQ_API_KEY`; Codex con acceso al repositorio y la revisión automática en «Follow personal preferences»
   (no «All PRs»), con «Automatic review» activado en tus preferencias personales, para que solo revise tus PR;
   etiqueta `revisar`.
3. **Activar en GitHub** el aviso privado de vulnerabilidades (*Settings → Security*) y proteger `main`.
5. **Diferenciación frente a LubeLogger** y alcance de la primera versión: Javier lo pasa por el consejo de cinco
   puntos de vista. Propuesta en
   [`producto.md`](producto.md#diferenciación-sin-cerrar-y-es-lo-más-importante): «la libreta que se rellena sola».
6. **Marca y dominio «Systauto»**: comprobar en la OEPM y la EUIPO antes de darle publicidad.
7. **Probar el OCR del móvil con tickets reales** de taller y gasolinera (sin subirlos al repositorio) antes de
   prometerlo como lo que diferencia el producto.
8. **Precios de los planes de pago** y diseño del acceso remoto con túnel. No antes de tener la primera versión.
9. **Modelo de datos, cuentas y permisos** con sus tests («el usuario B no ve lo de A»). El esqueleto del servidor
   ya está ([`servidor/`](../servidor/README.md)). No depende del alcance: puede empezar ya.
10. **Base de pruebas en Neon** (la pone Javier): crear en GitHub el entorno `neon-pruebas`, limitado a `main`, con
    el secreto `NEON_DATABASE_URL`, y lanzar a mano «Prueba en Neon». Pasos en [`neon.md`](neon.md).
11. **API en OpenAPI y web estática**: describir la API en un archivo OpenAPI (fuente de los clientes de la web y
    las apps) y que el servidor sirva la web de SvelteKit. Llega con las primeras rutas de producto.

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
  alojada en Neon (Frankfurt, plan gratis), solo para comprobar `main`.
- Lo siguiente: el punto 9 (modelo de datos, cuentas y permisos).

## Dónde se trabaja

Sesiones de Claude Code en la nube. Antes de cada push: `cargo fmt --check`, `cargo clippy --all-targets -- -D
warnings` y `cargo test` en `servidor/`, con un Postgres local (ver [`servidor/README.md`](../servidor/README.md)).
