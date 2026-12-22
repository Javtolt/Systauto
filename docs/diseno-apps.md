# Diseño de las apps (iPhone y Android)

Elegido por Javier el 18-dic-2026 entre cinco propuestas («E · Limpia»). Esta guía vale para las dos apps: si una
pantalla nueva no encaja aquí, se apunta antes de hacerla.

## La idea

Casi en blanco y negro, con la letra del sistema, y el color solo donde hay que mirar. Lo que se mide va en cifras
grandes y en negrita. Nada de botones de más: una acción principal por pantalla.

## Color

| Uso | Claro | Oscuro |
|---|---|---|
| Fondo | gris de sistema agrupado (`#F2F2F7`) | negro (`#000000`) |
| Tarjetas | blanco | `#1C1C1E` |
| Texto y botón principal | casi negro `#111111` (botón con texto blanco) | casi blanco `#F2F2F3` (botón con texto negro) |
| Acento (lo que se mide: barra del último tramo, consumo calculado) | verde azulado `#0E7C6B` | ámbar `#F5A524` |
| Avisos que vencen o están cerca | ámbar oscuro `#B45309` | ámbar `#F5A524` |

- El modo oscuro sigue al del teléfono; no hay interruptor propio.
- **Color de cada vehículo**: solo un punto de 12 px junto al nombre. Por ahora sale de su `id`; elegirlo a mano
  necesita un campo en el servidor. Fórmula (igual en las dos apps): quitar los guiones del id, tomar los 8 primeros
  caracteres hexadecimales en minúsculas como número sin signo y hacer módulo 6; si no se pueden leer, el 0. Paleta,
  en este orden y la misma en claro y en oscuro: `#2B50D8` cobalto, `#B8432F` teja, `#2F6B4F` verde botella,
  `#6B4FD8` violeta, `#B7791F` mostaza, `#1F6F8B` petróleo.
- Nada de degradados, sombras marcadas ni bordes de color a un lado.

## Letra

La del sistema (SF Pro en iPhone, Roboto en Android), respetando el tamaño de letra que tenga puesto cada uno. Títulos
grandes en negrita gruesa; cifras en negrita con números de ancho fijo. Sin fuentes propias.

## Icono

Cuadrado casi negro (`#16171A`) con un arco de cuentakilómetros blanco y un punto verde azulado en la punta de la
aguja. Sin texto.

## Pantallas clave

1. **Lista de vehículos**: una tarjeta por vehículo con foto opcional arriba; debajo, el punto de color, el nombre y la
   matrícula en una placa pequeña; el consumo medio en grande; abajo, el aviso más cercano (en ámbar si vence o está
   cerca, «Todo al día» si no, «Sin avisos» si no hay ninguno apuntado) y los kilómetros. Botón redondo negro «+» arriba a la derecha.
2. **Ficha del vehículo**: título grande con el punto de color; tarjeta con el consumo medio en grande, el último
   tramo, el cuentakilómetros y barras de los últimos seis tramos (la última en el color de acento); «Próximo» con los
   avisos; «Últimos apuntes»; abajo, dos botones fijos: **Repostar** (negro) y **Apuntar gasto** (blanco con borde).
3. **Repostaje con fotos, en tres pasos** con barra de progreso: 1) ticket o surtidor (foto, litros, importe, fecha);
   2) cuadro (foto y kilómetros, o el trip); 3) «¿Has llenado el depósito?» con dos opciones grandes y un resumen de lo
   leído. Botón fijo abajo: «Siguiente» y, en el último paso, «Guardar repostaje».

## Matrícula y foto

- La matrícula sale siempre que exista. Es un dato personal: en capturas para las tiendas o el repositorio, siempre
  inventada.
- La foto del vehículo es opcional (decidido el 18-dic). Se pone, se cambia o se quita desde el botón «Más» de la
  ficha del vehículo (hacerla, elegirla de la galería o quitarla) y sale en la franja de arriba de su tarjeta; sin
  foto, la tarjeta queda sin esa franja.
- La foto solo se cambia con conexión (no entra en la cola de cambios sin conexión). Si el vehículo se creó sin
  conexión, antes se sube el vehículo. El móvil manda siempre JPEG de 1600 px como mucho (nunca HEIC) y guarda las
  fotos bajadas en su caché por `foto_cambiada_en`, porque la dirección firmada caduca a los 15 minutos. Al cerrar
  la sesión o borrar la cuenta, la caché se borra.

El lienzo con las cinco propuestas está fuera del repositorio; esta guía es la referencia.
