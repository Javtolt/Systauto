# Sincronización de las apps

Reglas que siguen las dos apps (iPhone y Android) para trabajar sin conexión. Como no comparten código, las dos
tienen que cumplir esto mismo y tener pruebas equivalentes. En iPhone vive en
[`ios/SystautoKit/Sources/SystautoKit/Copia.swift`](../ios/SystautoKit/Sources/SystautoKit/Copia.swift) y
[`Sincronizacion.swift`](../ios/SystautoKit/Sources/SystautoKit/Sincronizacion.swift).

## Qué guarda el móvil

- Una **copia completa**: cuenta, vehículos, registros, avisos y el último consumo calculado de cada vehículo.
- Una **cola de cambios pendientes**, en orden. Todo lo que se crea en el móvil lleva ya su UUID.
- Los **problemas**: cambios que el servidor rechazó, para enseñárselos al usuario.
- La copia lleva **de quién es** (servidor y correo). Si al abrir o al entrar no coincide con la sesión, se borra
  sin enseñarla ni subir sus cambios.
- Entrar con el QR sigue las mismas reglas. Si es para volver a entrar, no vale otro servidor ni otra cuenta, y se
  comprueba el servidor antes de gastar el código. Volver a entrar con la contraseña cumple lo mismo.
- Al entrar por primera vez con un QR, la app **enseña de qué cuenta y servidor es y pide confirmarlo** antes de guardar
  nada en el móvil: con un QR ajeno, lo que se apuntara acabaría en la cuenta de otro. Si se cancela, cierra la sesión.
- Las **fotos de los vehículos** descargadas van en una caché aparte. Se borran al salir de la cuenta, y las que ya no
  corresponden a ninguna foto vigente, después de sincronizar.
- El token de sesión va aparte, en el almacén seguro del sistema (Llavero en iPhone), nunca en la copia.

## Al cambiar algo

1. Se aplica a la copia al momento (se ve sin esperar al servidor) y se añade a la cola. El formulario solo se
   cierra cuando la copia y la cola están **guardadas en el disco**; si no se pueden guardar, el cambio se deshace
   y el formulario sigue abierto. No se mandan datos sueltos que el servidor rechazaría (moneda sin importe, unidad
   sin cantidad).
2. La cola se compacta: crear y luego cambiar = crear con los datos nuevos; crear y luego borrar = nada; dos
   cambios seguidos del mismo elemento = el último; borrar un vehículo quita de la cola lo que colgaba de él.
   **Un cambio solo se junta con el último paso pendiente de ese mismo elemento**: cambiar, «hecho» y cambiar un
   aviso son tres pasos, en ese orden, porque «hecho» calcula el siguiente con la repetición que había antes.
   **Solo se compactan altas que nunca han salido del móvil**: si un alta se mandó y no llegó la respuesta, puede
   estar guardada en el servidor, y un alta repetida no aplica datos nuevos ni se deshace sola. Esas altas se
   quedan en la cola y lo posterior va detrás como cambio o borrado.
3. Los avisos recalculan su estado en el móvil con la misma regla que el servidor (`calcular_estado`), para que
   «vencido» y «pronto» sean correctos sin conexión.

## Al sincronizar (al abrir la app, al tirar hacia abajo y después de cada cambio)

0. Antes de mandar nada se guarda en el disco qué altas van a salir (pueden llegar aunque no llegue la
   respuesta), y se comprueba con `/api/yo` que la sesión es **de la misma cuenta (por su id)** que la copia: una
   cuenta borrada y creada otra vez con el mismo correo es otra cuenta. Si no lo es, no se sube nada y se pide
   entrar de nuevo. Las peticiones **no siguen redirecciones** (podrían llevar la sesión a otro sitio).
1. **Subir** la cola en orden, una petición por cambio.
   - Aceptado: fuera de la cola.
   - 422 en un vehículo que lleva `tipo`: puede ser un servidor anterior a ese campo. Se repite una vez sin él; si así
     entra, se apunta un aviso para que se actualice el servidor.
   - 422 en un «hecho» que lleva `unidad_distancia`: igual, puede ser un servidor anterior. Se le pregunta la unidad que
     tiene ahora el aviso, se pasa la lectura a ella y se repite una vez sin el campo.
   - Rechazado por su contenido (400, 403, 404, 409, 422): fuera de la cola y apuntado como problema; **manda el
     servidor**. Borrar algo que ya no existe (404) cuenta como hecho, sin problema.
   - Sin conexión, sesión caducada (401) o fallo del servidor (5xx): se para aquí; lo que queda se sube la próxima
     vez en el mismo orden. Con 401 se pide volver a entrar sin borrar nada.
   - Repetir una alta no duplica: el servidor acepta el `id` del móvil y responde con lo que ya existe.
   - «Hecho» de un aviso también se puede repetir: el siguiente se calcula desde la fecha y los km que se mandan,
     no desde el aviso anterior, así que dos veces dan lo mismo. Límite conocido (punto 27 del traspaso): si el
     primer «hecho» llegó sin respuesta y entre medias alguien edita ese aviso en la web, el reintento pisa la
     edición.
2. **Descargar todo** (`/api/yo`, `/api/vehiculos`, los registros de cada vehículo, su consumo si tiene repostajes y
   `/api/avisos?hoy=`), solo si la subida terminó. Lo descargado **sustituye** a la copia: así se entera también de
   lo borrado o cambiado en la web. Es la regla «manda el servidor y gana el último cambio».
   Si la subida terminó pero la descarga se corta, lo aceptado sale de la cola y sigue en la copia tal como se
   apuntó (no desaparece de la pantalla).
3. **Volver a aplicar** encima solo los cambios hechos mientras tanto. Si uno es un alta de algo que ya existe en
   el servidor (se editó justo mientras subía), se convierte en un cambio, porque un alta repetida no toca los datos.

## Límites conocidos

- La descarga es completa en cada sincronización. Para el coche y la moto de un particular son pocas peticiones;
  con el punto 21 del [traspaso](TRASPASO.md) («cambios desde») se podrá bajar solo lo nuevo.
- Un cambio hecho sin conexión sobre algo que otro borró en la web se pierde (404, manda el servidor) y se avisa.
- Dos personas que editan el mismo registro a la vez: gana el último que sube, y el anterior no se guarda hasta
  que exista el historial (punto 18).
