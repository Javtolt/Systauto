# Diseño de las apps (iPhone y Android)

Elegido por Javier el 22-dic-2026, tras varias vueltas a partir de «E · Limpia» (18-dic). Vale para las dos apps y es la
referencia de la web, que solo cambia el reparto ([abajo](#la-web-en-el-ordenador)): si una pantalla nueva no encaja aquí, se apunta antes de hacerla.

## La idea

Un garaje: el vehículo elegido en grande, en un cuadro de instrumentos con la aguja del consumo, y cada mantenimiento
dibujado como su pieza, que se gasta según se acerca. Letra del sistema, pocos botones y siempre los mismos, y el
color solo donde hay que mirar.

## Color

| Uso | Claro | Oscuro |
|---|---|---|
| Fondo | gris de sistema agrupado (`#F2F2F7`) con un resplandor del color del vehículo al 40 % | negro (`#000000`) con el resplandor del color del vehículo |
| Tarjetas normales | blanco al 86 % | gris oscuro del sistema al 86 % |
| Cuadro y piezas | **oscuro siempre**: de `#26292F` a `#0E0F12`, borde blanco al 10 % | igual |
| Texto y botón principal | casi negro `#111111` (botón con texto blanco) | casi blanco `#F2F2F3` (botón con texto negro) |
| Acento (barra del gasto en mantenimiento, consumo calculado) | verde azulado `#0E7C6B` | ámbar `#F5A524` |
| Aviso cerca | `#A34A06` | `#F5A524` |
| Aviso vencido | `#C8372D` | `#FF6961` |
| Aviso al día | `#5F6066` | `#B4B5BB` |

- El modo oscuro sigue al del teléfono; no hay interruptor propio. El cuadro y las piezas no cambian con él: los dibujos
  (metal, aceite, marcas blancas) están pensados para fondo oscuro.
- **Color de cada vehículo**: fondo de la pantalla y de su icono en la fila. Sale de su `id`; elegirlo a mano
  necesita un campo en el servidor. Fórmula (igual en las dos apps): quitar los guiones del id, tomar los 8 primeros
  caracteres hexadecimales en minúsculas como número sin signo y hacer módulo 6; si no se pueden leer, el 0. Paleta,
  en este orden y la misma en claro y en oscuro: `#2B50D8` cobalto, `#B8432F` teja, `#2F6B4F` verde botella,
  `#6B4FD8` violeta, `#B7791F` mostaza, `#1F6F8B` petróleo.

## Letra

La del sistema (SF Pro en iPhone, Roboto en Android), respetando el tamaño de letra que tenga puesto cada uno. Títulos
grandes en negrita gruesa; cifras en negrita con números de ancho fijo. Sin fuentes propias.

## Icono

Cuadrado casi negro (`#16171A`) con un arco de cuentakilómetros blanco y un punto verde azulado en la punta de la
aguja. Sin texto.

## Pantallas clave

1. **Garaje**. Arriba, el cuadro del vehículo elegido: nombre y matrícula, la aguja con el último depósito y la media, los tres
   avisos más urgentes con su pieza, los kilómetros en rodillos y «Abrir». Debajo, los demás vehículos en filas (foto o icono,
   nombre, km y su aviso más urgente) y el gasto del mes. Tocar una fila lo pone en el cuadro; tocar el cuadro entra en
   el vehículo. Se recuerda el último elegido; la primera vez, el que tenga el aviso más urgente.
2. **El vehículo por dentro**. La foto detrás de la cabecera; el combustible, con la aguja y la gráfica de los siete últimos
   depósitos; una celda por aviso, de tres en tres y del más urgente al menos, y al final «Añadir aviso»; los últimos
   apuntes. Tocar una pieza abre su aviso, y ahí se cambia o se marca como hecho. Lo demás (foto, apuntar solo los km, editar, borrar)
   va en el menú «Más».
3. **Botones de apuntar**, fijos abajo en las dos pantallas y con el nombre del vehículo: «Mantenimiento» (el principal), «Avería»,
   «Repostaje» y «Otro gasto». Los formularios también llevan el nombre del vehículo bajo el título.
4. **Repostaje con fotos**: ticket o surtidor (foto, litros, importe, fecha), cuadro (foto y kilómetros, o el trip) y «¿Has
   llenado el depósito?».

**Gasto del mes**: todos los vehículos juntos, un total por moneda (nunca se suman monedas distintas), repartido en mantenimiento
(también averías), combustible y otros.

**Vehículo recién creado**: sin consumo, la aguja sale apagada. Si además no tiene avisos, «¿Qué le toca?» con tres botones que
abren el aviso ya relleno, a falta de la fecha o los km: coche, moto, furgoneta y camión, ITV, seguro y aceite; bicicleta, frenos, ruedas y
cadena; patinete, seguro, frenos y ruedas.

## La web en el ordenador

Pedido por Javier el 22-dic-2026: la pantalla del móvil estirada no se entendía. Mismos colores, dibujos y formas, otro reparto:

1. **Menú fijo a la izquierda**: los vehículos, cada uno con su aviso más urgente si está vencido o cerca. Abajo, la
   cuenta. Por debajo de 56rem de ancho pasa arriba, con los vehículos en una tira.
2. **Una sola pantalla, la del vehículo elegido** (Javier, 22-dic: «una mezcla» del resumen y la ficha, que eran dos páginas).
   Arriba, kilómetros, consumo medio y gasto en 12 meses. Debajo, «Qué toca» en una tabla (qué, cuánto queda, cuándo y cada cuánto
   se repite) y, en la misma tarjeta, lo vencido o cercano de los otros vehículos. Al lado, el consumo y el gasto de todos los
   vehículos en los seis últimos meses (al pulsar un mes, su reparto). Al final, el historial, con filtro por tipo y buscador.
3. **Al entrar** se abre el último vehículo que se miró; la primera vez, el que tenga el aviso más urgente.

Los datos van en tablas con sus columnas tituladas, no en celdas sueltas. El resplandor del color del vehículo solo sale, suave, en
la cabecera de su ficha. En una tarjeta estrecha las tablas pasan a filas de dos líneas. El botón «Añadir» de cada
sección va a la derecha de su título, y «Añadir vehículo», al final de la lista de vehículos. Para cambiar un aviso o un apunte se pulsa
su fila; «Borrar» está dentro, y pide confirmación. Todo se edita en una ventana encima de la página, con los mismos campos que en
las apps. Quien solo puede ver un vehículo no ve ninguno de esos botones.
«Importar», junto al «Añadir» del historial, abre una pantalla propia, porque hay que revisar muchas filas.

## Tipo de vehículo

`tipo` es `coche`, `moto`, `furgoneta`, `camion`, `bicicleta`, `patinete` o vacío (los creados antes del 22-dic: llevan la
inicial del nombre hasta que se elija). Cada uno tiene su icono de 64×40, igual en las dos apps (`IconoVehiculo`).
Bicicleta y patinete no tienen consumo ni botón «Repostaje»: en el sitio de la aguja va su aviso más urgente, en grande.

Las reglas que siguen están en `Piezas.kt` y `Piezas.swift`, con las mismas pruebas en las dos.

## Qué pieza lleva cada aviso
1. Tipo `itv` → pegatina de la ITV (año y mes perforado de `proxima_fecha`). Tipo `seguro` → escudo.
2. Tipo `mantenimiento` u `otro` → por el título, en minúsculas y sin tildes, mirando el principio de cada palabra;
   si encajan varias, la que aparece antes: `aceite` → gota · `freno`, `pastilla` → freno · `rueda`, `neumatico`,
   `cubierta` → rueda · `bateria` → batería.
3. Lo demás (incluido `impuesto`) → la aguja pequeña genérica: llena a la izquierda (recién hecho) y a la derecha (toca).

## Cuánto queda (de 0 a 1)
- Por fecha: `(proxima_fecha − hoy) / total`. `total` = días entre `proxima_fecha − cada_meses` y `proxima_fecha`; si no se
  repite, 365.
- Por km: `(proximo_odometro − km actuales) / total`, todo en la unidad del aviso. `total` = `cada_distancia`; si no se
  repite, 15.000 km (9.000 mi).
- Se recorta entre 0 y 1. Con fecha y km manda **la que menos deje**, y el texto es el de esa.
- Vencido → 0. Si NO está vencido, el dibujo nunca baja de 0,04 (una pieza vacía o rota solo significa vencido).
- **Faltan datos** (aviso solo por km y el vehículo sin km): no se inventa nada. Pieza llena y apagada (45 % de opacidad) y
  el texto «a los 77.800 km».
- Es tiempo o km que quedan, no una medida del desgaste real: explicarlo una vez al usuario y enseñar siempre el texto.

## Estado y color
El color sale del `estado` del aviso (el de siempre, con su antelación: 30 días o 1.000 km), **no** del porcentaje:
- `al_dia` → texto gris, pieza en su color. `pronto` → ámbar. `vencido` → rojo y pieza vacía o rota.
- Fondo oscuro: ámbar #F5A524, rojo #FF6961, gris #B4B5BB. Fondo claro: ámbar #A34A06, rojo #C8372D, gris #5F6066.
- Textos: «en 12 días» (hasta 60 días), «en 7 meses», «en 2 años», «en 1.700 km», «hoy», «vencido».
- Orden: vencido, pronto, al día; dentro de cada uno, el que menos deje; sin datos, al final. En el panel, los 3 primeros.

## Aguja del consumo
- De 0 a 12 l/100 km. Si el último depósito o la media no caben: 20, 30 o 50. Eléctrico: 0 a 30 kWh/100 km; si no, 50 o 100.
- Aguja ámbar = último depósito; punto blanco = media. Marcas blancas, sin zona «mala».
- Gráfica: los 7 últimos depósitos, el último en ámbar, con su cifra encima. Altura proporcional desde cero.

Los dibujos no miden el desgaste real. La primera vez se explica con una línea bajo las piezas, que se quita con «Entendido».
Un híbrido enchufable enseña el consumo de la energía que se apuntó la última vez (litros o kWh), no los dos.

## Matrícula y foto

- La matrícula sale siempre que exista. Es un dato personal: en capturas para las tiendas o el repositorio, siempre
  inventada.
- La foto del vehículo es opcional (decidido el 18-dic). Se pone, se cambia o se quita desde el botón «Más» de la
  ficha del vehículo (hacerla, elegirla de la galería o quitarla). Sale detrás de la cabecera de la ficha, fundida con el
  fondo, y en pequeño en su fila del garaje; sin foto, la fila lleva el icono del tipo de vehículo.
- La foto solo se cambia con conexión (no entra en la cola de cambios sin conexión). Si el vehículo se creó sin
  conexión, antes se sube el vehículo. El móvil manda siempre JPEG de 1600 px como mucho (nunca HEIC) y guarda las
  fotos bajadas en su caché por `foto_cambiada_en`, porque la dirección firmada caduca a los 15 minutos. Al cerrar
  la sesión o borrar la cuenta, la caché se borra.
