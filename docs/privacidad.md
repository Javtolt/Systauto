# Política de privacidad de las apps de Systauto

Última actualización: 22 de diciembre de 2026.

Esta política explica qué hacen con tus datos las apps de Systauto para iPhone y Android. Es corta a propósito:
la app guarda poco y no lo usa para nada más que para que lleves el mantenimiento de tus vehículos.

## En resumen

- La app guarda tus datos **en el servidor de Systauto que tú elijas**: el tuyo, si lo tienes en casa, o el que
  te ofrezca quien lo gestione.
- **Las fotos de los tickets y del cuadro se leen en el propio móvil** y no salen de él. La foto del vehículo, si la
  pones, sí se guarda en tu servidor.
- **Sin publicidad, sin vender datos y sin seguimiento.**
- En Android, la lectura de fotos usa una pieza de Google (ML Kit) que envía a Google datos técnicos de
  funcionamiento, nunca tus fotos ni lo que contienen. Lo explicamos más abajo.

## Quién es el responsable de tus datos

Systauto es un programa libre ([AGPL-3.0](../LICENSE)) que cualquiera puede instalar en su propio servidor. Por eso:

- **Si usas tu propio servidor**, tus datos están en él y el responsable eres tú (o quien lo administre). Ni la app
  ni el desarrollador de Systauto pueden verlos.
- **Si usas un servidor de otra persona o empresa**, el responsable es quien lo gestiona, con su propia política.
- Para cualquier duda sobre las apps o esta política: **javtolt@gmail.com**.

## Qué datos maneja la app

| Dato | Para qué | Dónde se guarda |
| --- | --- | --- |
| Tu correo y tu contraseña | Entrar en tu cuenta | En el servidor; de la contraseña solo se guarda una huella (Argon2id) de la que no se puede sacar. En el móvil, la contraseña no se guarda nunca: queda una clave de sesión en el almacén seguro del teléfono, y el correo, hasta que cierres sesión |
| Dirección del servidor | Saber dónde conectarse | En el móvil |
| Vehículos: nombre, tipo, marca, modelo, año, combustible, matrícula y número de bastidor | Llevar cada vehículo | En el servidor y una copia en el móvil |
| Registros: fecha, kilómetros, importes, litros, taller o gasolinera y notas | Gastos, consumo y mantenimiento | En el servidor y una copia en el móvil |
| Avisos: ITV, seguro, revisiones y otros vencimientos | Recordarte lo que toca | En el servidor y una copia en el móvil |
| Foto del vehículo (opcional) | Reconocerlo de un vistazo | En el servidor, sin los datos ocultos de la foto (como el lugar donde se hizo), y una copia en el móvil |
| Fotos de tickets, del surtidor y del cuadro | Leer litros, importe y kilómetros para rellenar el registro | **Solo en el móvil**, y se borran al terminar |
| Código QR para entrar | Entrar sin escribir la dirección ni la contraseña | En el móvil no se guarda. El servidor guarda solo su huella (SHA-256) y cuándo caduca, y vale una vez: se borra al usarlo, al anularlo o al pedir otro, y a los 5 minutos deja de servir |

La copia del móvil sirve para que la app funcione sin conexión. Es privada de la app y se borra al cerrar sesión.
No va a la copia de seguridad de Google ni a la de iCloud: la app la excluye, y la clave de sesión no sale del
teléfono. En iPhone, solo la dirección del servidor y tu correo (para rellenarlos al volver a entrar) pueden ir en
la copia de iCloud si la tienes activada.

La app no usa tu ubicación, tus contactos ni el micrófono. La cámara y las fotos solo se usan cuando tú lo pides
para leer un ticket, el cuadro o el QR de entrar, o para poner la foto del vehículo.

## Conexión

La app solo se conecta a tu servidor por una conexión cifrada (HTTPS). No se conecta a ningún servidor del
desarrollador de Systauto.

## Servicios de terceros

- **iPhone**: la lectura de fotos usa Vision, de Apple, que funciona dentro del teléfono. No envía nada.
- **Android**: la lectura de fotos usa **ML Kit**, de Google, con el modelo incluido en la app: la foto se lee en el
  teléfono y no se envía. Aun así, ML Kit manda a Google, por una conexión cifrada, datos técnicos para medir su
  funcionamiento: modelo y sistema del móvil, versión de la app, tiempos de respuesta, errores y un identificador
  de esa instalación que no sirve para saber quién eres. Google lo explica en
  [su página sobre los datos de ML Kit](https://developers.google.com/ml-kit/android-data-disclosure).

No hay más servicios de terceros: ni publicidad, ni analítica, ni redes sociales.

## Compartir vehículos

Si compartes un vehículo con otra cuenta de tu servidor, esa persona verá sus datos y registros, con el permiso que
le des. Puedes quitarle el acceso cuando quieras.

## Tus derechos

Tienes derecho a acceder a tus datos, corregirlos, borrarlos, llevártelos y oponerte a su uso. Puedes cambiar o
borrar tus vehículos y registros desde la app, y borrar tu cuenta entera en **Ajustes → Borrar cuenta** (te pide la
contraseña). Los pasos, también sin la app, están en [Borrar tu cuenta](borrar-cuenta.md). Si no te atienden, puedes reclamar ante la Agencia Española de Protección de Datos
([aepd.es](https://www.aepd.es)).

## Cuánto tiempo se guardan

Mientras tengas la cuenta. Al cerrar sesión se borra la copia del móvil; al borrar la cuenta, sus datos salen del
servidor al momento. Si el servidor guarda fotos de tus vehículos y en ese momento no puede borrarlas del disco, lo
reintenta cada hora hasta conseguirlo; mientras tanto ya no se pueden descargar.

## Menores

La app no está pensada para menores de 16 años.

## Cambios

Si esta política cambia, se publicará aquí con su fecha. Los cambios quedan en el historial del repositorio.
