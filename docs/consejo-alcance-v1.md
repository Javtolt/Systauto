# Consejo: alcance de la primera versión

16-dic-2026. Propuesta de partida: [`producto.md`](producto.md#diferenciación-sin-cerrar-y-es-lo-más-importante)
(«la libreta del coche que se rellena sola»). Lo pasó Claude por el consejo de cinco puntos de vista
([`revision-manual.md`](revision-manual.md#consejo-de-cinco-puntos-de-vista)). **Javier eligió «cambiarlo» el
16-dic, con un cambio: las apps nativas sirven para capturar y también para ver todo**; apuntado en [`decisiones.md`](decisiones.md).

Aviso: un consejo hecho por la misma IA que escribió la propuesta tiende a darle la razón. Conviene repetirlo en otro
chat (ChatGPT o Gemini) con el prompt de `revision-manual.md` y comparar.

## 1. El escéptico

- **Demasiado para una persona.** Servidor, web, app de iPhone, app de Android, app de Home Assistant, importadores
  y OCR son siete productos. Con ese alcance, la primera versión sale en muchos meses y sin usuarios que digan si
  va bien.
- **El OCR en el móvil con reglas sencillas fallará en muchos tickets españoles**: papel térmico desgastado, varios
  IVA, «base imponible» frente a «total», talleres que dan factura en PDF por correo. Si el lema promete que «se
  rellena sola» y el usuario corrige la mitad de los campos, la promesa se vuelve en contra.
- **Dinero**: el público autoalojado casi no paga. Sin cifras de cuánto cuesta servir a un usuario alojado (Postgres,
  almacén de fotos, IA), no se sabe si el plan de pago deja margen.
- **Ley**: guardar facturas con nombre, NIF y matrícula, y fotos con ubicación, obliga a cumplir el RGPD desde el
  primer usuario alojado (contrato de encargado con cada proveedor, registro de actividades).

## 2. El que rompe suposiciones

| Lo que se da por hecho | Cómo comprobarlo |
| --- | --- |
| El OCR es la razón para cambiarse | Preguntar en r/selfhosted, el foro de Home Assistant y la comunidad de LubeLogger qué echan en falta, antes de programarlo |
| Las reglas sencillas sacan fecha, total y taller | Punto 7 del traspaso: 20 tickets reales con Vision (iPhone) y medir el % de campos correctos |
| La gente quiere dos apps nativas desde el día 1 | Mirar cuántos usuarios de LubeLogger usan el móvil (su web ya funciona en el móvil) |
| Importar de LubeLogger trae usuarios | Contar instalaciones y estrellas; preguntar si alguien se cambiaría |
| Alguien pagará por el alojado | Lista de espera con precio antes de construir la parte de pago |

## 3. El que busca oportunidades

- **Los papeles del coche, no solo el taller.** En España lo que más se olvida no es el aceite: es la **ITV** (con
  fechas que dependen de la antigüedad y el tipo de vehículo, calculables solas), el **seguro** y el **impuesto de
  circulación**. Ninguna alternativa autoalojada lo hace bien en español. Es fácil de
  programar, no depende del OCR y es útil desde el primer día.
- **Facturas por correo**: muchos talleres mandan PDF. Un PDF con texto se lee sin OCR, de forma fiable. Una
  dirección de correo para reenviarlas o «compartir con Systauto» desde el móvil saca mucho trabajo con poco riesgo.
- **Home Assistant como escaparate**: la comunidad de Home Assistant es la que más prueba cosas nuevas. Un sensor
  «próxima ITV» o «próximo cambio de aceite» se ve en sus foros y trae usuarios.

## 4. Alguien de fuera

- «Autoalojado», «ingress», «Traccar», «OCR»: no se entiende. Para un particular, la promesa es: **«Haz una foto al
  ticket y Systauto te avisa de la ITV, el seguro y la próxima revisión»**.
- Le parecería raro tener que montar un servidor para usar una app de su coche. Si el producto es para
  particulares, el alojado es el producto principal y el autoalojado es para los aficionados.
- No entendería por qué la app del móvil no hace todo lo que hace la web.

## 5. El del lunes por la mañana

1. **Ya en marcha**: modelo de datos, cuentas y permisos (punto 9).
2. **Esta semana, en paralelo y casi gratis**: probar 20 tickets reales con Vision en un iPhone (punto 7). Decide
   cuánto se puede prometer del OCR.
3. **Primera versión usable**: servidor + web. Vehículos, registros, documentos y avisos (revisión por km o fecha,
   ITV, seguro e impuesto). Importar de LubeLogger.
4. **App de Home Assistant** con la web dentro y dos sensores. Es empaquetar, no un producto nuevo.
5. **Apps nativas centradas en capturar**: foto del ticket con OCR, apuntar un repostaje en dos toques y recibir
   avisos. El resto, en la web, hasta que haya usuarios que lo pidan.
6. Después: Traccar, CSV de Fuelio, Drivvo y Fuelly, y la parte de pago.

Coste: solo tiempo. El paso 2 necesita un iPhone y una tarde.

## Desacuerdos al leer a los demás

- El **escéptico** discute la oportunidad de la ITV: los plazos cambian según el tipo y la antigüedad del vehículo, y un
  aviso mal calculado de la ITV es peor que ninguno. Respuesta: proponer la fecha y que el usuario la confirme.
- El de **fuera** choca con el **lunes**: si el alojado es el producto principal, la parte de pago no puede ir al
  final. El **lunes** responde que sin una versión usable no hay nada que cobrar.
- El que **busca oportunidades** discute recortar las apps nativas: el OCR en el móvil es justo lo que se quiere
  probar. El **lunes** está de acuerdo en hacer la captura con OCR en las apps nativas, pero no el resto.

## Decisión del presidente: **cambiarlo**

- **Motivo**: el OCR sigue siendo lo que diferencia, pero no está probado y no basta por sí solo. Los papeles
  del coche (ITV, seguro e impuesto) son útiles desde el primer día y nadie los cubre. Siete productos a la vez es
  demasiado para una persona.
- **Primera versión**: servidor + web completa; avisos de mantenimiento, ITV, seguro e impuesto; documentos;
  importar de LubeLogger; app de Home Assistant; apps nativas (iPhone y Android) **solo para capturar** (foto con
  OCR, repostaje rápido, avisos). **Fuera**: Traccar, los CSV de otras apps y la parte de pago.
- **Primer paso**: probar el OCR con 20 tickets reales (punto 7) mientras avanza el punto 9.
