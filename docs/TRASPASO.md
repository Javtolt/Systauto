# Traspaso

Documento para retomar el proyecto sin contexto previo. Actualizado el **13-dic-2026**.

## Lo que falta — empezar por aquí

Lista numerada. Al terminar algo, se quita en la misma PR. Los números no se reutilizan: lo nuevo lleva el
siguiente (último usado: 9).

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
9. **Esqueleto del servidor** (Rust + Postgres en Docker Compose), modelo de datos, cuentas y permisos con sus
   tests. No depende del alcance: puede empezar ya.

## Qué es

Aplicación libre (AGPL-3.0) de mantenimiento de vehículos para particulares. Gratis autoalojada (Docker o add-on
de Home Assistant), de pago alojada. Sin facturación: solo guarda facturas y tickets.

## Dónde lo dejamos

- Configuración inicial del repositorio desde la plantilla común: `AGENTS.md`, revisión de IA, `docs/`.
- Producto ([`producto.md`](producto.md)) y arquitectura ([`arquitectura.md`](arquitectura.md)) escritos, con
  las decisiones técnicas pendientes y una recomendación para cada una.
- Tecnología decidida el 13-dic: Rust (Axum + SQLx), solo Postgres, SvelteKit estática y dos apps nativas.
- Sin código todavía. Lo siguiente: el punto 9 (esqueleto del servidor).

## Dónde se trabaja

Sesiones de Claude Code en la nube. Las pruebas en local se definirán con la arquitectura.
