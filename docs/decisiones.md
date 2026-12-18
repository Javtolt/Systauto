# Decisiones

Lo que se decidió y por qué. Al revisar, no se propone deshacerlo sin hablarlo antes. Las más nuevas, arriba.

| Fecha | Decisión | Por qué |
| --- | --- | --- |
| 2026-12-16 | **Revisión automática solo con IA gratuitas**: Codex y Gemini (plan gratis de AI Studio), con Groq gratis de reserva. Fuera DeepSeek y Qwen | Decisión de Javier: proyecto libre y gratuito, sin gasto fijo; una clave gratuita filtrada no cuesta dinero |
| 2026-12-16 | **Alcance de la primera versión**: servidor y web completos; vehículos, registros, documentos; avisos de mantenimiento (km o fecha), **ITV, seguro e impuesto de circulación**; importar de LubeLogger; app de Home Assistant; apps nativas (iPhone y Android) para **capturar y ver todo**: foto del ticket con OCR, repostaje rápido, avisos y consulta de vehículos, registros, gastos y documentos; la configuración y la edición a fondo, en la web. Fuera de la v1: Traccar, CSV de otras apps y la parte de pago | Decisión de Javier tras el consejo, que proponía apps solo para capturar; Javier añadió «ver todo» ([`consejo-alcance-v1.md`](consejo-alcance-v1.md)): siete productos completos a la vez es demasiado para una persona, el OCR aún no está probado y los papeles del coche son útiles desde el primer día |
| 2026-12-18 | **Identificador de las apps: `io.github.javtolt.systauto`**, el mismo en Google Play y App Store | Decisión de Javier. No depende de un dominio que aún no es nuestro y no se puede cambiar después de publicar |
| 2026-12-13 | **Base de pruebas alojada en Neon** (plan gratis, Frankfurt), solo para comprobar `main`. El desarrollo y las pruebas de cada PR usan un Postgres desechable | Decisión de Javier. Gratis; sin uso solo apaga la base a los 5 minutos y la despierta sola al conectarse; la clave vive solo como secreto de un entorno de GitHub limitado a `main`, nunca al alcance de una PR o un fork |
| 2026-12-13 | **Migraciones con SQLx, dentro del binario** y aplicadas al arrancar; una migración publicada no se edita, se corrige con otra | Un solo archivo que desplegar; dos servidores a la vez no chocan (bloqueo de Postgres) |
| 2026-12-13 | **Configuración solo por variables `SYSTAUTO_*`**; por defecto escucha solo en el propio equipo y compose no publica Postgres ni trae contraseña | Valores por defecto seguros: nada abierto ni con contraseña conocida sin que el usuario lo decida |
| 2026-12-13 | **Imagen de Docker sobre distroless, sin root**, con la comprobación de salud dentro del propio binario | Imagen pequeña (~50 MB) y con poco que atacar: no lleva shell ni curl |
| 2026-12-13 | **Dos apps nativas a la vez**: Swift en iPhone y Kotlin en Android, sin Kotlin Multiplatform | Decisión de Javier: las dos plataformas desde el principio. Coste: la sincronización se escribe dos veces, así que se mantiene simple (manda el servidor, gana el último cambio) |
| 2026-12-13 | **Web en SvelteKit, compilada como archivos estáticos** que sirve el propio servidor | Ligera, con mucho ecosistema y sin un segundo proceso; los tipos llegan del cliente generado desde OpenAPI |
| 2026-12-13 | **Solo Postgres**, también en autoalojado y en la app de Home Assistant | Decisión de Javier: una sola base que probar y mantener. Coste: la app de Home Assistant lleva Postgres dentro y gasta más memoria |
| 2026-12-13 | **Servidor en Rust (Axum + SQLx)** | Binario pequeño y con poca memoria (Raspberry con Home Assistant); el compilador frena muchos errores antes de ejecutar |
| 2026-12-11 | **Mismo programa para autoalojado y alojado, siempre con varios usuarios** | Que el alojado no sea un caso especial y que ningún dato pueda llegar a otro usuario |
| 2026-12-11 | **RGPD**: servidores en la UE, cifrado, exportar todo y borrar todo desde la app | Matrículas, bastidores, ubicaciones y documentos son datos personales |
| 2026-12-11 | **Documentos en un almacén compatible con S3**: disco o MinIO en autoalojado, R2 en alojado | Un solo código para guardar archivos en cualquier sitio |
| 2026-12-11 | **Tres planes**: gratis autoalojado; acceso remoto + copia cifrada (cuota baja); todo alojado con IA | Gratis de verdad para quien se lo monta; se paga por comodidad. Cifras por decidir |
| 2026-12-11 | **Codex solo revisa las PR del mantenedor**, no las de todos | Decisión de Javier. Las PR externas las revisa él a mano |
| 2026-12-11 | **Licencia AGPL-3.0 y CLA para las contribuciones** | La AGPL obliga a quien ofrezca el programa modificado como servicio a publicar sus cambios. El CLA permite mantener la versión alojada de pago y, si hace falta, otras licencias |
| 2026-12-11 | **Repositorio público.** Las PR de forks no pasan por la revisión de IA automática (no reciben secretos) y nunca se usa `pull_request_target` | Usar `pull_request_target` daría las claves de las IA a código ajeno |
| 2026-12-11 | **Integración con Traccar por su API** para kilómetros y trayectos, en vez de rehacerlo | Traccar ya lo resuelve bien y hay usuarios que ya lo tienen |
| 2026-12-11 | **Add-on de Home Assistant** con ingress como forma de autoalojarlo | Es donde mucha gente ya tiene su servidor de casa |
| 2026-12-11 | **OCR en tres niveles**: en el dispositivo (gratis); autoalojado con la clave de API del usuario u Ollama; IA en la versión alojada | Que la versión gratis funcione sin depender de un servicio de pago |
| 2026-12-11 | Revisión automática de cada PR con Codex, Gemini y DeepSeek (Groq de reserva); quien escribe el código no lo revisa | Varias opiniones independientes |
| 2026-12-11 | Revisión a mano con IA de chat: dos revisores si la PR toca datos, uno si es pequeña, ninguno si es documentación | Segunda opinión solo donde compensa |
