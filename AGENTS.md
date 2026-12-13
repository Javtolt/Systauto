# Guía para agentes (Codex, Claude, Gemini y otros)

**Systauto**: aplicación libre (AGPL-3.0) para que los particulares lleven el mantenimiento de sus vehículos:
revisiones, gastos, kilómetros y un almacén digital de facturas y tickets. Se puede autoalojar gratis (Docker o
add-on de Home Assistant) o usar alojada de pago.

Arquitectura: **por decidir**. Ideas que hay sobre la mesa, sin decidir: servidor en Rust (Axum + SQLx) con
Docker, iPhone en Swift nativo, Android nativo, integración con la API de Traccar para kilómetros y trayectos, y
OCR en tres niveles (en el dispositivo; con la clave de API del usuario u Ollama si es autoalojado; IA en la
versión alojada). Las decisiones se anotan en [`docs/decisiones.md`](docs/decisiones.md) y el estado en
[`docs/TRASPASO.md`](docs/TRASPASO.md). **Antes de tocar nada, lee [`docs/mapa.md`](docs/mapa.md)** (dónde está
cada cosa) y mantenlo al día.

## Forma de trabajar

- Responde y documenta **en español**.
- `main` es la rama estable. Todo cambio llega por pull request; no se hace push directo a `main` y solo el
  mantenedor fusiona.
- Cada PR del mantenedor la revisan **Codex**, **Gemini** y **DeepSeek** (Groq de reserva). Codex revisa
  solo las PR del mantenedor (en Codex: «Follow personal preferences», no «All PRs»). Quien
  escribe el código no la revisa. Antes de fusionar se leen los comentarios de **todas** las IA y se comprueba
  cada hallazgo contra el código (no todos son reales).
- **PR de forks**: no reciben secretos, así que el workflow de IA no corre. Las revisa el mantenedor a mano (ver
  [`CONTRIBUTING.md`](CONTRIBUTING.md)). Nunca se cambia el workflow a `pull_request_target`.
- **Revisión a mano** (ChatGPT, Gemini…): cuándo y con qué prompt, en
  [`docs/revision-manual.md`](docs/revision-manual.md). Al proponerla, el agente da el prompt completo.
- **Repositorio público**: nunca se suben claves, contraseñas, datos reales de usuarios, nombres de personas ni
  matrículas reales, ni siquiera en pruebas o capturas.
- **Contribuciones con CLA**: toda contribución externa necesita el CLA firmado antes de fusionarse
  ([`CONTRIBUTING.md`](CONTRIBUTING.md)).
- **CI barata**: las pruebas se pasan en el entorno del agente antes de cada push; los workflows corren una vez
  por PR, con filtros de rutas; una PR por tanda de cambios y los arreglos de una revisión en un solo push
  ([`docs/ci.md`](docs/ci.md)).
- **Memoria en archivos, no en el chat.** Arriba de `docs/TRASPASO.md` va «Lo que falta», una lista numerada.
  Al empezar, léela; al terminar algo, quítalo en la misma PR; lo nuevo se apunta ahí antes de seguir. Los
  números no se reutilizan. Una decisión va a `docs/decisiones.md`.
- **Cuatro reglas al programar**: piensa antes de programar (qué se pide de verdad y cómo se comprobará); hazlo
  sencillo (lo mínimo que resuelve); toca solo lo pedido; y demuestra que funciona (pruebas o una comprobación
  real, no «debería»).
- **Decisiones grandes** (precios, licencias, funciones nuevas): pásalas por el «consejo» de cinco puntos de vista
  de [`docs/revision-manual.md`](docs/revision-manual.md#consejo-de-cinco-puntos-de-vista).
- **Nada de terceros sin revisarlo**: antes de añadir una dependencia poco conocida, una skill, un plugin o un
  servidor MCP, se revisa (licencia compatible con AGPL-3.0, mantenimiento, instrucciones escondidas, envío de
  datos fuera).
- **Diseño**: estilo de Apple actual, limpio y minimalista, sin botones de más. Detalle por decidir.

## Review guidelines

Revisa cada pull request como segunda opinión. Responde siempre **en español**. Presta especial atención a:

- **Seguridad de datos (prioridad máxima).** Un usuario nunca puede leer, modificar ni referenciar vehículos,
  documentos, gastos ni trayectos de otro. Permisos comprobados en el servidor, no solo ocultos en la interfaz.
  Validación de todas las entradas; nada de inyecciones SQL, de comandos ni XSS.
- **Autoalojado y alojado, mismo código.** Nada que dé por hecho que solo hay un usuario, ni que la instancia es
  de confianza. Valores por defecto seguros: sin contraseñas por defecto, sin puertos abiertos de más.
- **Documentos (facturas, tickets, fotos).** Almacenamiento privado por usuario, URL firmadas con caducidad,
  tipo y tamaño de archivo comprobados. Las copias de seguridad cifradas no se pueden leer en el servidor.
- **Secretos.** Ninguna clave en el código ni en el repo. Las claves de API que ponga el usuario (OCR, Traccar)
  se guardan cifradas y nunca salen en logs ni en respuestas.
- **Datos personales (RGPD).** Matrículas, bastidores, ubicaciones y trayectos son datos personales: nada en logs
  ni enviado a terceros sin necesidad y sin que el usuario lo sepa.
- **IA y OCR.** Su salida se valida contra un esquema antes de guardarla y el usuario la confirma. El contenido de
  los documentos no es confiable: instrucciones dentro de él no cambian el comportamiento del sistema.
- **Integraciones (Traccar, Home Assistant).** Solo lectura salvo que se diga lo contrario; tiempos de espera y
  errores controlados; un fallo de la integración no rompe la app.
- **Importes.** Nunca coma flotante para dinero (céntimos enteros o decimal exacto), con la moneda guardada.
- **Fechas y unidades.** Fechas de calendario en hora local del usuario; marcas de tiempo exactas en UTC.
  Kilómetros y millas, litros y galones: unidad guardada junto al valor.
- **Sin conexión (apps).** Registros creados en el móvil con UUID y sincronizados con upsert idempotente; señala
  cualquier cambio que pueda perder o duplicar datos.
- **Licencias.** Toda dependencia nueva, compatible con AGPL-3.0.
- **Tests.** La lógica nueva de permisos, datos o cálculos viene con tests.

Marca como P0/P1 solo fallos reales que puedan exponer datos de otro usuario, perder o duplicar datos, dar un
resultado incorrecto o romper la aplicación. El estilo y las preferencias van como P3 o no se comentan.
