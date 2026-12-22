# Repostaje con fotos y consumo

Idea de Javier (17-dic): apuntar un repostaje haciendo fotos en vez de teclear, y que la app calcule el consumo.

## Cómo funciona para el usuario

1. **Foto del surtidor o del ticket**: la app lee los **litros** y los **euros** (del ticket, también la fecha, la
   gasolinera y el precio por litro).
2. **Foto del cuadro**: la app lee los **kilómetros**.
3. Pregunta **«¿Has llenado el depósito?»** (sí / no). Si solo se leyó el trip, pregunta además si se puso a cero
   en el último lleno.
4. Enseña lo leído para que el usuario lo **confirme o corrija** y guarda un registro de tipo `repostaje`
   (fecha, km, importe, litros y depósito lleno), con las fotos como documentos cuando exista el punto 17.
5. Enseña el consumo del último tramo y la media.

## Lo que ya hace el servidor

`GET /api/vehiculos/{id}/consumo` (`servidor/src/consumo.rs`) calcula el consumo **de lleno a lleno**: un tramo va
de un repostaje con el depósito lleno al siguiente lleno; el combustible del tramo es lo que entró después del
primero (parciales incluidos) y la distancia, la diferencia de cuentakilómetros. La media es el total de litros
entre el total de km, no la media de las medias. Si falta un dato (cuánto entró, si se llenó, los km de un lleno) o
los km retroceden, el tramo se corta: mejor sin consumo que con uno falso. Lo mismo si un día tiene un
repostaje sin km y algo más que parciales (no se sabe si fue antes o después del lleno) o si los km de un parcial
retroceden. Dentro del día se ordena por km ya pasados a kilómetros. Resultado en l/100 km o kWh/100 km; la
pantalla lo pasa a mpg si hace falta.

## Puntos débiles (antes de prometerlo)

- **Sin depósito lleno no hay consumo exacto.** Con un repostaje parcial no se sabe cuánto se gastó. Por eso la
  pregunta útil es «¿has llenado?», no «¿has reseteado el trip?».
- **El trip, solo como alternativa** ([decisión del 18-dic](decisiones.md)). Se usan los km totales del cuadro. Si
  la foto solo da el trip, la app pregunta «¿lo pusiste a cero en el último lleno?» y, con un sí, guarda como km
  los del lleno anterior más el trip; con un no, pide el total. Un olvido daría un consumo falso sin que nadie lo
  note, por eso nunca se supone. El servidor no cambia: recibe siempre km totales.
- **Leer el cuadro es lo menos fiable.** En la foto salen varios números a la vez (total, trip A y B, autonomía,
  temperatura, hora), con reflejos y cifras de siete segmentos. La app debe proponer el número más parecido al
  último km conocido y el usuario siempre confirma.
- **El surtidor también engaña**: muestra importe, litros y precio por litro juntos, y a veces el del surtidor de al
  lado. El ticket es más fiable y además sirve de justificante.
- **El OCR va en el móvil** (Apple Vision y ML Kit, gratis y sin enviar fotos fuera; [decisión del
  11-dic](decisiones.md)). En iPhone ya está (`ios/Systauto/Repostaje.swift`, reglas probadas en `Lectura.swift`); falta Android y probarlo con fotos reales (punto 7).
