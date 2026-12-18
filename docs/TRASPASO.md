# Traspaso

Documento para retomar el proyecto sin contexto previo. Actualizado el **16-dic-2026**.

## Lo que falta — empezar por aquí

Lista numerada. Al terminar algo, se quita en la misma PR. Los números no se reutilizan: lo nuevo lleva el
siguiente (último usado: 26; el 23 es de la app de iPhone).

1. **CLA: activar la firma** (Javier). El texto ya está en [`CLA.md`](CLA.md), pendiente de que lo mire un abogado
   antes de aceptar la primera PR externa. Falta: crear un gist (puede ser secreto) con ese `CLA.md`, entrar en
   [cla-assistant.io](https://cla-assistant.io) con GitHub, «Configure CLA», elegir `Javtolt/Systauto`, pegar la URL
   *raw* del gist y añadir `*[bot]` a las excepciones. No usa workflows ni `pull_request_target`.
2. **Clave gratuita de Gemini** (la pone Javier, opcional): crear una clave en el plan gratis de
   [AI Studio](https://aistudio.google.com/apikey) y guardarla en *Settings → Secrets and variables → Actions → New
   repository secret* como `GEMINI_API_KEY`; opcional, lo mismo con `GROQ_API_KEY` (gratis) de reserva. Sin ellas,
   solo revisa Codex. Las etiquetas `revisar` y `compilar` ya están creadas.
3. **Activar en GitHub** (Javier; el agente no tiene permiso para cambiar estos ajustes):
   - Aviso privado de vulnerabilidades: *Settings → Advanced Security* (o *Code security*) *→ Private vulnerability reporting → Enable*.
   - Proteger `main`: *Settings → Branches → Add classic branch protection rule*, patrón `main`, marcar «Require a
     pull request before merging» (sin aprobaciones obligatorias, porque eres el único mantenedor) y «Require
     conversation resolution»; dejar sin marcar «Allow force pushes» y «Allow deletions».
6. **Marca y dominio «Systauto»**: en una búsqueda web (16-dic) no aparece nadie usando el nombre. Falta lo
   oficial (Javier, 5 minutos): buscar «Systauto» en [TMview](https://www.tmdn.org/tmview/) (marcas de la UE y de
   España a la vez) y mirar si `systauto.com`, `.es` y `.app` están libres en un registrador. Registrar la marca en
   la OEPM por internet cuesta unos 130 € la primera clase y unos 85 € cada clase más (tarifas de 2025; comprobar
   las de 2026). Clases útiles: 9 (software) y 42 (servicio en línea).
7. **Probar el OCR del móvil con tickets reales** de taller y gasolinera (sin subirlos al repositorio) antes de
   prometerlo como lo que diferencia el producto.
8. **Precios de los planes de pago** y diseño del acceso remoto con túnel. No antes de tener la primera versión.
11. **API en OpenAPI y web estática**: describir la API en un archivo OpenAPI (fuente de los clientes de la web y
    las apps) y que el servidor sirva la web de SvelteKit. Llega con las primeras rutas de producto.
12. **Compartir vehículos desde la API.** La tabla `vehiculo_accesos` y los permisos ya funcionan (con pruebas),
    pero aún no hay ruta para invitar. Decidir cómo se invita sin revelar qué correos tienen cuenta (por ejemplo,
    un enlace de invitación en vez de buscar por correo).
13. **Límite de intentos al iniciar sesión** (fuerza bruta) y al crear cuentas. Imprescindible antes de abrir una
    instalación a internet o de la versión alojada.
17. **Documentos (facturas, tickets, papeles del coche)**: tabla `documentos`, almacén (disco en autoalojado,
    compatible con S3 en alojado), subida y descarga con URL firmadas que caducan, tipo comprobado por el contenido
    (JPEG, PNG, HEIC, WebP y PDF), tamaño máximo configurable, EXIF fuera y ligado a un registro o suelto. Permisos
    del vehículo (`sql_permiso!`). Ver [arquitectura.md](arquitectura.md#documentos).
18. **Conceptos de un registro** (`registro_lineas`: aceite, filtro, mano de obra… con su importe) e **historial de
    cambios** («gana el último cambio y se guarda el anterior», de [arquitectura.md](arquitectura.md)). Hoy un
    registro tiene un solo importe y un cambio pisa al anterior sin guardarlo.
15. **Sesiones de la web y de las apps**: cookie `HttpOnly` + `SameSite` con protección CSRF para la web; tokens
    cortos que se renuevan en las apps; llaves de acceso (passkeys) y OIDC opcional. Hoy hay un solo tipo de
    sesión: token `Bearer` de 30 días.
16. **Borrar la cuenta y exportar todo desde la API** (RGPD). La base ya borra en cascada sesiones, vehículos y
    accesos al borrar un usuario.
19. **Acceso desde el móvil a un servidor de casa** (Tailscale o similar): la app de Home Assistant necesita un
    puerto propio para la API, visible solo desde la red privada (el ingress sirve para la web, no para las apps, que
    no tienen la sesión de Home Assistant), y HTTPS (certificados de Tailscale), porque iPhone y Android bloquean HTTP.
    Documentarlo paso a paso.
20. **Servidor de demostración para la revisión de las tiendas**: Apple y Google piden un servidor y una cuenta de
    prueba para revisar una app que necesita servidor. Pequeño, público, con datos inventados y en un plan gratis.
    Antes de subir la primera app.
21. **API para la copia sin conexión de las apps**: pedir «lo que ha cambiado desde X» (por `actualizado_en` o un
    contador) y saber **qué se ha borrado** (hoy se borra la fila y el móvil no se enteraría: hace falta guardar los
    borrados o una marca), además de decidir qué documentos se guardan en el móvil. Antes de empezar las apps.
22. **Repostaje con fotos en las apps** (surtidor o ticket + cuadro, y «¿has llenado?»): diseño y puntos débiles
    en [`repostaje-con-fotos.md`](repostaje-con-fotos.md). En Android ya está la pantalla y la lectura con ML Kit
    (`android/app/.../ui/FormRegistro.kt`, reglas en `android/nucleo/.../LecturaFoto.kt`). Falta afinar las reglas
    con fotos reales (punto 7) y guardar las fotos como documentos (punto 17). El trip va como alternativa (decidido
    el 18-dic).
24. **App de Android: lo que falta para probarla en serio y publicarla** ([`android/README.md`](../android/README.md)):
    - Probarla en un móvil de verdad contra el servidor de casa (Javier): entrar, apuntar sin conexión, volver a
      casa y ver que sube; repostaje con fotos reales de tickets y del cuadro. El APK de depuración sale como
      artefacto de la CI de cada PR.
    - Icono definitivo, firma de la versión de publicación (clave fuera del repositorio) y ficha de Google Play (necesita
      el servidor de demostración, punto 20).
    - Sincronizar en segundo plano (WorkManager) y avisos como notificaciones; hoy sincroniza al abrir la app, tras
      cada cambio y al volver la red con la app abierta.
    - Compartir vehículos (punto 12) y exportar o borrar la cuenta (punto 16) cuando lleguen a la API.
25. **Servidor: «marcar como hecho» repetible.** `POST /api/avisos/{id}/hecho` adelanta el aviso cada vez que se
    llama: si se pierde la respuesta y el móvil reintenta, salta dos veces. Por eso en Android solo funciona con
    conexión. Arreglo propuesto: no repetir si la fecha y los km son los de `ultima_fecha` y `ultimo_odometro`.
26. **Licencia de ML Kit** (decide Javier): el OCR de Android usa ML Kit, gratis y sin mandar fotos fuera, pero es
    un binario cerrado de Google. Opciones: mantenerlo y añadir a la AGPL un permiso para enlazarlo (sección 7), pasar
    a Tesseract (libre, lee peor las fotos) o quitar el OCR en Android. F-Droid no acepta apps con ML Kit.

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
- Cuentas, sesiones y permisos (16-dic): tablas `usuarios`, `sesiones`, `vehiculos` y `vehiculo_accesos`; alta
  (la primera cuenta es la de administración, el resto solo con registro abierto), inicio y cierre de sesión, y
  vehículos con permisos de propietario, edición y lectura. Pruebas de «el usuario B no ve lo de A».
- Registros y avisos (16-dic): tablas `registros` (mantenimiento, reparación, repostaje, gasto y lectura de km;
  importe en céntimos con moneda, distancia y cantidad con su unidad) y `avisos` (por fecha, por distancia o lo
  que llegue antes, con repetición; cubre ITV, seguro e impuesto). El estado de cada aviso (vencido, pronto, al
  día) se calcula con la lectura más alta del vehículo. Mismos permisos que el vehículo, con sus pruebas.
- App de Android (18-dic): Kotlin y Jetpack Compose en `android/`, con un núcleo en Kotlin puro (`android/nucleo`)
  probado sin el SDK de Android. Vehículos, registros, avisos, consumo y repostaje con fotos (OCR con ML Kit en el
  propio móvil); copia completa sin conexión y sincronización «manda el servidor».
- Lo siguiente: los documentos (punto 17).

## Dónde se trabaja

Sesiones de Claude Code en la nube. Antes de cada push: `cargo fmt --check`, `cargo clippy --all-targets -- -D
warnings` y `cargo test` en `servidor/`, con un Postgres local (ver [`servidor/README.md`](../servidor/README.md)).
