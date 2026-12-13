# Traspaso

Documento para retomar el proyecto sin contexto previo. Actualizado el **11-dic-2026**.

## Lo que falta — empezar por aquí

Lista numerada. Al terminar algo, se quita en la misma PR. Los números no se reutilizan: lo nuevo lleva el
siguiente (último usado: 6).

1. **Texto del CLA y cómo se firma** (CLA Assistant u otro). Mientras no esté, no se aceptan PR externas.
   Conviene que lo mire un abogado antes de aceptar la primera.
2. **Secretos de la revisión de IA** (los pone Javier): `GEMINI_API_KEY`, `DEEPSEEK_API_KEY` y, opcional,
   `GROQ_API_KEY`; Codex con acceso al repositorio y la revisión automática en «Follow personal preferences»
   (no «All PRs»), con «Automatic review» activado en tus preferencias personales, para que solo revise tus PR;
   etiqueta `revisar`.
3. **Activar en GitHub** el aviso privado de vulnerabilidades (*Settings → Security*) y proteger `main`.
4. **Arquitectura**: elegir servidor, base de datos, web y apps. Pasa por el consejo de cinco puntos de vista.
5. **Diferenciación frente a LubeLogger** y alcance de la primera versión.
6. **Marca y dominio «Systauto»**: comprobar en la OEPM y la EUIPO antes de darle publicidad.

## Qué es

Aplicación libre (AGPL-3.0) de mantenimiento de vehículos para particulares. Gratis autoalojada (Docker o add-on
de Home Assistant), de pago alojada. Sin facturación: solo guarda facturas y tickets.

## Dónde lo dejamos

- Configuración inicial del repositorio desde la plantilla común: `AGENTS.md`, revisión de IA, `docs/`.
- Sin código todavía.

## Dónde se trabaja

Sesiones de Claude Code en la nube. Las pruebas en local se definirán con la arquitectura.
