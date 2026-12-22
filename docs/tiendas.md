# Publicar las apps en Google Play y App Store

Textos de las fichas, respuestas de los formularios de cada tienda y lo que falta para publicar. La política de
privacidad está en [`privacidad.md`](privacidad.md); su dirección pública, una vez en `main`, es
`https://github.com/Javtolt/Systauto/blob/main/docs/privacidad.md`.

- **Identificador** (decidido el 18-dic, no se puede cambiar después de publicar): `io.github.javtolt.systauto` en
  las dos tiendas.
- **Correo de contacto público**: `javtolt@gmail.com`.
- **Precio**: gratis. En Play, una app gratis no puede pasar a ser de pago después.
- Nada se envía a revisión ni se publica sin el permiso del mantenedor en ese momento.

## Ficha (la misma en las dos tiendas)

**Nombre** (30 caracteres): `Systauto`

**Subtítulo de App Store** (30): `Mantenimiento del coche`

**Descripción breve de Google Play** (80):

> Tus coches al día: revisiones, gastos, consumo y avisos, en tu propio servidor.

**Descripción completa**:

> Systauto lleva el mantenimiento de tus vehículos sin papeles ni hojas de cálculo.
>
> **Todo en un sitio**
> Apunta revisiones, reparaciones, repostajes y cualquier gasto. Cada vehículo tiene su ficha con lo que llevas
> gastado, los kilómetros y el consumo real.
>
> **Repostar en segundos**
> Haz una foto al ticket y al cuadro: Systauto lee los litros, el importe y los kilómetros por ti. Las fotos se leen
> en el propio teléfono y no salen de él.
>
> **Que no se te pase nada**
> ITV, seguro, impuesto, cambio de aceite: Systauto te avisa por fecha o por kilómetros, lo que llegue antes.
>
> **El consumo de verdad**
> Calcula lo que gasta tu coche de lleno a lleno, sin estimaciones.
>
> **Funciona sin conexión**
> Apunta en el garaje o en la gasolinera aunque no haya cobertura. Se sincroniza solo al volver la conexión.
>
> **Comparte un vehículo**
> Lleva el coche de casa entre varios: cada uno con su cuenta y el permiso que le des.
>
> **Tus datos son tuyos**
> Systauto es software libre. Tus datos se guardan en tu propio servidor de Systauto, en casa o donde prefieras.
> Sin publicidad y sin seguimiento.
>
> Necesitas un servidor de Systauto para usar la app. Cómo montarlo: github.com/Javtolt/Systauto

**Palabras clave de App Store** (100):
`revisión,ITV,consumo,repostaje,gasolina,taller,gastos,seguro,kilómetros,coche,moto,averías`

**Categoría**: Google Play, «Automoción y vehículos». App Store, «Utilidades» (secundaria «Estilo de vida»).

**Enlaces**: web y soporte `https://github.com/Javtolt/Systauto`; privacidad, la dirección de arriba.

## Imágenes de Google Play

En [`tiendas/play/`](tiendas/play/): icono de 512 px, gráfico de funciones de 1024 × 500 y cinco capturas de
1080 × 1920 con un titular encima. Las capturas sin marco salen del workflow «Capturas de Android» (PR 10) y se
enmarcan con `node docs/tiendas/generar.js <carpeta-capturas>/ <carpeta-salida>/` (Playwright). Datos inventados:
matrículas sin vocales, que no existen en España.

## Google Play: formularios de «Contenido de la aplicación»

- **Acceso a la aplicación**: todo pide iniciar sesión. Hay que dar a Google la dirección de un servidor de
  demostración y una cuenta de prueba (ver «Lo que falta»).
- **Anuncios**: no tiene.
- **Clasificación de contenido** (cuestionario IARC): categoría «Todas las demás tipos de aplicaciones»; sin
  violencia, sexo, lenguaje, drogas ni apuestas. ¿Los usuarios se comunican por voz, texto, imágenes o audio? No
  (compartir un vehículo con otra cuenta no es comunicarse). ¿Contenido en línea? No. ¿Comparte la ubicación? No.
  ¿Compras digitales? No. Enviado el 18-dic (correo `javtolt@gmail.com`).
- **Público objetivo**: 18 años o más (es para conductores). No atrae a niños.
- **App de noticias, gubernamental, sanitaria, financiera, de VPN**: no.
- **Seguridad de los datos**. Para Google, «recopilar» es que un dato salga del móvil, aunque vaya al servidor del
  propio usuario, así que se declara:

  | Tipo de dato | Obligatorio | Para qué | ¿Se comparte? |
  | --- | --- | --- | --- |
  | Información personal → Dirección de correo | Sí | Funcionalidad de la app, gestión de la cuenta | No |
  | Información financiera → Historial de compras (gastos y repostajes) | No | Funcionalidad de la app | No |
  | Mensajes y contenido → Otro contenido generado por el usuario (vehículos, matrícula, bastidor, km, notas) | Sí | Funcionalidad de la app | No |
  | Fotos y vídeos → Fotos (la del vehículo) | No | Funcionalidad de la app | No |
  | Información y rendimiento de la app → Diagnósticos (ML Kit) | Sí | Analíticas | No |
  | Identificadores del dispositivo u otros (ID por instalación de ML Kit) | Sí | Analíticas | No |

  Cifrado en tránsito: sí (solo HTTPS). Los usuarios pueden pedir que se borren sus datos: sí, desde la app y en
  [`borrar-cuenta.md`](borrar-cuenta.md). Las fotos de tickets **no** se declaran porque no salen del móvil.

## App Store: formularios

- **Privacidad de la app** (definición de Apple: datos a los que el desarrollador o terceros pueden acceder). Con
  servidor propio el desarrollador no ve nada, pero como habrá versión alojada se declara lo mismo que en Play,
  **vinculado a la identidad y sin rastreo**: Información de contacto → Correo; Compras → Historial de compras;
  Contenido del usuario → Fotos o vídeos (la del vehículo) y Otro contenido del usuario. Todo con el fin «Funcionalidad de la app». En iPhone no hay
  ML Kit (se usa Vision, dentro del teléfono), así que no hay diagnósticos.
- **Clasificación por edades**: todo «Ninguno»; sin contenido generado sin filtrar visible para desconocidos.
  Resultado esperado: 4+.
- **Cifrado**: `ITSAppUsesNonExemptEncryption = NO` (solo HTTPS del sistema), ya en el proyecto.
- **Información para la revisión**: servidor de demostración, cuenta de prueba y una nota: «Systauto se conecta a
  un servidor que instala el propio usuario. Para la revisión hemos dejado uno de demostración».

## Subir una versión

Las dos subidas son a mano, desde `main`, en *Actions → Run workflow*. Ninguna envía nada a revisión ni lo publica.
El número de versión interno lo pone la CI; el que ve el usuario está en `android/app/build.gradle.kts`
(`versionName`) y en el proyecto de Xcode (`MARKETING_VERSION`).

**Solo la primera vez, el sitio de las claves**: en GitHub, *Settings → Environments → New environment*, llamarlo
`tiendas` y, en *Deployment branches and tags*, elegir *Selected branches and tags* y añadir solo `main`. Todos los
secretos de abajo van en *Environment secrets* de ese entorno, **nunca** en los del repositorio: así solo los reciben
los dos trabajos que firman, y solo desde `main`.

**Android** (`tienda-android.yml`):

1. Solo la primera vez: ejecutar `android/crear-clave-subida.sh` en el ordenador del mantenedor y guardar los secretos
   `ANDROID_CLAVE_SUBIDA` y `ANDROID_CLAVE_SUBIDA_CONTRASENA` en el entorno `tiendas`.
2. Lanzar el workflow, descargar el artefacto `systauto-play-N` y descomprimirlo.
3. Subir el `.aab` en Play Console → *Prueba interna* → *Crear versión*.

**iPhone** (`tienda-ios.yml`):

1. Solo la primera vez: registrar el App ID `io.github.javtolt.systauto` en Apple Developer, crear la app en App
   Store Connect y crear en *Usuarios y acceso → Integraciones* una clave de la API con acceso «Administrador» (Apple
   lo exige para firmar sin un Mac). Secretos del entorno `tiendas`: `APPLE_EQUIPO`, `APPLE_API_CLAVE`, `APPLE_API_CLAVE_ID` y
   `APPLE_API_EMISOR`.
2. Lanzar el workflow: firma en la nube de Apple y sube la versión a TestFlight.

| | Quién la instala | Revisión | Servidor de demostración |
| --- | --- | --- | --- |
| Prueba interna de Play | hasta 100 correos que se elijan | no la habitual | no hace falta |
| TestFlight interno | hasta 100 usuarios de la cuenta de App Store Connect | no | no hace falta |
| Prueba cerrada, TestFlight externo y publicación | más gente | sí | sí |

La versión de las tiendas **solo se conecta por HTTPS**, también en estas pruebas. Con un servidor en
`http://` hay que ponerle HTTPS antes (punto 19 del [traspaso](TRASPASO.md)).

**Antes de cambiar la versión de depuración por la de la tienda en Android**: llevan otra firma, así que hay que
desinstalar la primera, y eso **borra lo que no se haya mandado al servidor**. Con la app vieja y conexión, abrir
*Ajustes*, sincronizar y comprobar que ya no pone «cambio(s) sin mandar». Solo entonces, desinstalar.

## Lo que falta para publicar

1. **Primera subida** a la prueba interna y a TestFlight interno (necesita los secretos de arriba).
2. **Servidor de demostración** público con HTTPS y una cuenta de prueba con datos de ejemplo (sin matrículas
   reales), para las revisiones de Google y Apple. La contraseña va en el formulario de la tienda, nunca al repo.
   En Play desbloquea «Datos de inicio de sesión» y «Público objetivo».
3. **Prueba cerrada en Google Play**: una cuenta personal creada después del 13-nov-2023 necesita 12 personas
   apuntadas a una prueba cerrada durante 14 días seguidos antes de poder ir a producción.
4. **Capturas de iPhone** (6,9", 1320 × 2868) y ficha de la App Store.
5. **Probar las dos apps en un móvil real**. La de iPhone no la ha visto nadie todavía.
