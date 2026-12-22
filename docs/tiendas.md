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
  | Información y rendimiento de la app → Diagnósticos (ML Kit) | Sí | Analíticas | No |
  | Identificadores del dispositivo u otros (ID por instalación de ML Kit) | Sí | Analíticas | No |

  Cifrado en tránsito: sí (solo HTTPS). Los usuarios pueden pedir que se borren sus datos: sí, en cuanto exista
  borrar la cuenta (ver «Lo que falta»). Las fotos de tickets **no** se declaran porque no salen del móvil. La foto
  del vehículo (PR 11) sí saldrá: al llegar a la app, añadir «Fotos y vídeos → Fotos».

## App Store: formularios

- **Privacidad de la app** (definición de Apple: datos a los que el desarrollador o terceros pueden acceder). Con
  servidor propio el desarrollador no ve nada, pero como habrá versión alojada se declara lo mismo que en Play,
  **vinculado a la identidad y sin rastreo**: Información de contacto → Correo; Compras → Historial de compras;
  Contenido del usuario → Otro contenido del usuario. Todo con el fin «Funcionalidad de la app». En iPhone no hay
  ML Kit (se usa Vision, dentro del teléfono), así que no hay diagnósticos.
- **Clasificación por edades**: todo «Ninguno»; sin contenido generado sin filtrar visible para desconocidos.
  Resultado esperado: 4+.
- **Cifrado**: `ITSAppUsesNonExemptEncryption = NO` (solo HTTPS del sistema), ya en el proyecto.
- **Información para la revisión**: servidor de demostración, cuenta de prueba y una nota: «Systauto se conecta a
  un servidor que instala el propio usuario. Para la revisión hemos dejado uno de demostración».

## Lo que falta para publicar

Bloquea la publicación:

1. **Borrar la cuenta desde la app** y desde una página web. La app de Android deja crear cuenta, y Google Play y
   Apple exigen que también se pueda borrar (ya era una decisión del 11-dic: «borrar todo desde la app»). Queda
   resuelto al fusionar la PR 5 (servidor), las 9 y 10 (Ajustes → Borrar cuenta) y la 13 (página pública
   [`borrar-cuenta.md`](borrar-cuenta.md), cuya URL ya está en «Seguridad de los datos» de Play).
2. **Servidor de demostración** público con HTTPS y una cuenta de prueba con datos de ejemplo (sin matrículas
   reales), para las revisiones de Google y Apple. La contraseña va en el formulario de la tienda, nunca al repo.
3. **Prueba cerrada en Google Play**: la cuenta de desarrollador es personal, así que una app nueva necesita 12
   personas apuntadas a una prueba cerrada durante 14 días seguidos antes de poder ir a producción.
4. **Firma de Android**: crear la clave de subida (la guarda el mantenedor fuera del repo y en los secretos de
   GitHub), activar la firma de apps de Play y un workflow que genere el `.aab` firmado.
5. **iPhone**: cambiar `PRODUCT_BUNDLE_IDENTIFIER` a `io.github.javtolt.systauto`, registrar ese App ID en Apple
   Developer, crear la app en App Store Connect, firmar y subir a TestFlight desde la CI (no hay Mac).
6. **Icono de iPhone** (1024 × 1024, sin transparencia). Android ya tiene el del diseño E.
7. **Capturas de iPhone** del diseño E (6,9", 1320 × 2868 como mínimo). Las de Google Play ya están.
8. **Probar las dos apps en un móvil real** antes de la prueba cerrada y de TestFlight.
9. **Política de privacidad en `main`**: la dirección pública solo existe al fusionar esta PR.
