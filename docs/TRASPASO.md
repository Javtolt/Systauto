# Traspaso

Documento para retomar el proyecto sin contexto previo. Actualizado el **13-dic-2026**.

## Lo que falta — empezar por aquí

Lista numerada. Al terminar algo, se quita en la misma PR. Los números no se reutilizan: lo nuevo lleva el
siguiente (último usado: 11).

1. **CLA: activar la firma** (Javier). El texto ya está en [`CLA.md`](CLA.md), pendiente de que lo mire un abogado
   antes de aceptar la primera PR externa. Falta: crear un gist (puede ser secreto) con ese `CLA.md`, entrar en
   [cla-assistant.io](https://cla-assistant.io) con GitHub, «Configure CLA», elegir `Javtolt/Systauto`, pegar la URL
   *raw* del gist y añadir `*[bot]` a las excepciones. No usa workflows ni `pull_request_target`.
2. **Secretos de la revisión de IA** (los pone Javier): `GEMINI_API_KEY`, `DEEPSEEK_API_KEY` y, opcional,
   `GROQ_API_KEY`; Codex con acceso al repositorio y la revisión automática en «Follow personal preferences»
   (no «All PRs»), con «Automatic review» activado en tus preferencias personales, para que solo revise tus PR.
   Las etiquetas `revisar` y `compilar` ya están creadas. Las claves van en *Settings → Secrets and variables →
   Actions → New repository secret*.
3. **Activar en GitHub** (Javier; el agente no tiene permiso para cambiar estos ajustes):
   - Aviso privado de vulnerabilidades: *Settings → Advanced Security* (o *Code security*) *→ Private vulnerability reporting → Enable*.
   - Proteger `main`: *Settings → Branches → Add classic branch protection rule*, patrón `main`, marcar «Require a
     pull request before merging» (sin aprobaciones obligatorias, porque eres el único mantenedor) y «Require
     conversation resolution»; dejar sin marcar «Allow force pushes» y «Allow deletions».
5. **Alcance de la primera versión**: el consejo propone cambiar la propuesta (ver
   [`consejo-alcance-v1.md`](consejo-alcance-v1.md)): servidor + web, avisos de ITV, seguro e impuesto, apps nativas
   solo para capturar y Traccar fuera. **Decide Javier**; la decisión va a `decisiones.md`.
6. **Marca y dominio «Systauto»**: en una búsqueda web (16-dic) no aparece nadie usando el nombre. Falta lo
   oficial (Javier, 5 minutos): buscar «Systauto» en [TMview](https://www.tmdn.org/tmview/) (marcas de la UE y de
   España a la vez) y mirar si `systauto.com`, `.es` y `.app` están libres en un registrador. Registrar la marca en
   la OEPM por internet cuesta unos 130 € la primera clase y unos 85 € cada clase más (tarifas de 2025; comprobar
   las de 2026). Clases útiles: 9 (software) y 42 (servicio en línea).
7. **Probar el OCR del móvil con tickets reales** de taller y gasolinera (sin subirlos al repositorio) antes de
   prometerlo como lo que diferencia el producto.
8. **Precios de los planes de pago** y diseño del acceso remoto con túnel. No antes de tener la primera versión.
9. **Modelo de datos, cuentas y permisos** con sus tests («el usuario B no ve lo de A»). El esqueleto del servidor
   ya está ([`servidor/`](../servidor/README.md)). No depende del alcance: puede empezar ya.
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
  alojada en Neon (Frankfurt, plan gratis), solo para comprobar `main`: «Prueba en Neon» en verde el 14-dic.
- Lo siguiente: el punto 9 (modelo de datos, cuentas y permisos).

## Dónde se trabaja

Sesiones de Claude Code en la nube. Antes de cada push: `cargo fmt --check`, `cargo clippy --all-targets -- -D
warnings` y `cargo test` en `servidor/`, con un Postgres local (ver [`servidor/README.md`](../servidor/README.md)).
