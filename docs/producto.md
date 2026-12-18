# Producto

Qué es Systauto, para quién, qué hace y qué no. La parte técnica está en [arquitectura.md](arquitectura.md); lo
ya decidido, en [decisiones.md](decisiones.md). Actualizado el **18-dic-2026**.

## En una frase

Una aplicación libre para que un particular lleve **todo lo de sus vehículos en un sitio**: revisiones, gastos,
kilómetros, avisos y los papeles (facturas, tickets, ITV, seguro), con el menor tecleo posible.

## Para quién

- **Principal**: particular con uno a cuatro vehículos (coche, moto, furgoneta) que quiere saber qué le toca, cuánto
  gasta y tener los papeles a mano. No sabe ni quiere saber qué es un servidor: usa la versión alojada o la app.
- **Autoalojado**: quien ya tiene Home Assistant o un servidor en casa y prefiere que sus datos no salgan de ahí.
  Es el público de LubeLogger y el que da a conocer el proyecto.
- **Fuera**: talleres, flotas y empresas. Sin facturación, sin clientes, sin órdenes de trabajo.

## Qué hace (primera versión)

Alcance decidido el 16-dic ([decisiones.md](decisiones.md), [consejo-alcance-v1.md](consejo-alcance-v1.md)).
**Solo autoalojado y gratis.** La web y las apps de iPhone y Android tienen **las mismas funciones**: todo se
gestiona desde el PC o desde el móvil. Las apps guardan una copia completa y funcionan sin conexión; se sincronizan
al volver a llegar al servidor (red de casa, Tailscale o VPN). Al entrar, la app pregunta la dirección del servidor,
como Bitwarden.

1. **Vehículos**: datos básicos (marca, modelo, año, combustible, unidades de distancia y consumo). Varias personas
   pueden compartir un vehículo (pareja, familia).
2. **Registros**: mantenimiento, reparaciones, repostajes o cargas, otros gastos (seguro, impuesto, ITV, peajes) y
   lecturas de kilómetros. Cada uno con fecha, kilómetros, importe y documentos.
3. **Almacén de documentos**: fotos y PDF de facturas y tickets, ligados a un registro o sueltos (seguro, permiso
   de circulación). Se buscan por texto.
4. **Lectura de tickets (OCR)**: haces la foto y la app propone fecha, importe, taller y conceptos. **Tú
   confirmas** antes de guardar. Tres niveles: en el móvil (gratis), en tu servidor con tu clave de IA u Ollama, y
   con IA incluida en la versión alojada.
5. **Avisos**: de mantenimiento por fecha, por kilómetros o lo que llegue antes (aceite cada 15.000 km o un año),
   y de **ITV, seguro e impuesto de circulación**.
6. **Resumen**: gasto por mes y por tipo, coste por kilómetro, consumo medio.
7. **Tus datos son tuyos**: exportar todo (datos y documentos) en un archivo abierto e importar desde LubeLogger.
   Borrar la cuenta borra todo.
8. **App de Home Assistant** con ingress, para autoalojarlo donde ya está el servidor de casa.

## Después (no en la primera versión)

- **Traccar**: leer kilómetros y trayectos de tu servidor Traccar para que los kilómetros se apunten solos y los
  avisos salten a tiempo sin teclear.
- **Integración de Home Assistant** que lee la API: sensores por vehículo (próximo mantenimiento, kilómetros, gasto
  del mes) y, opcional, enviar los km.
- Importar CSV de Fuelio, Drivvo y Fuelly.
- Los planes de pago (acceso remoto con copia cifrada y versión alojada). La versión alojada será **solo de
  pago**: no habrá nube gratis.
- Planes de mantenimiento por modelo, varios idiomas.

## Cómo se usa (formas de instalarlo)

| | Gratis autoalojado | Acceso remoto + copia cifrada | Alojado |
| --- | --- | --- | --- |
| Cuándo | Primera versión | Después de la primera versión | Después de la primera versión |
| Dónde corre | Tu Docker, tu Home Assistant o Unraid | Tu Home Assistant o tu servidor | Nuestros servidores (UE) |
| Acceso fuera de casa | Te lo montas tú (Tailscale, VPN) | Incluido, sin abrir puertos | Incluido |
| Copia de seguridad | Te la haces tú | Cifrada, solo tú la puedes leer | Incluida |
| OCR | Móvil, o tu clave u Ollama | Igual que gratis | IA incluida |
| Precio | 0 € | Cuota baja (por fijar) | Cuota (por fijar) |

Las cifras se fijan con el «consejo» de [revision-manual.md](revision-manual.md) y no antes de tener la primera
versión funcionando.

## Frente a la competencia (comprobado el 11-dic-2026)

| | Qué tiene | Qué no tiene |
| --- | --- | --- |
| **LubeLogger** (.NET, autoalojado) | Muy completo y maduro: registros, recordatorios, documentos adjuntos, varios usuarios, API con claves y webhooks, Postgres, web adaptada al móvil | OCR de tickets, app nativa oficial, integración propia con Traccar o Home Assistant, versión alojada oficial |
| **AutoLog** (app de Home Assistant, ago-2026) | Repostajes y mantenimiento dentro de HA, un dispositivo por vehículo con sensores por MQTT, importa Fuelly, Fuelio y Drivvo | Documentos, OCR, varios usuarios, app móvil. Es nuevo y de una sola persona |
| **Drivvo, Fuelio, Fuelly** (apps cerradas) | Apps móviles pulidas, mucha base de usuarios | Autoalojarlo, datos tuyos de verdad, código abierto |

### Diferenciación

Ninguna de las ideas, por sí sola, basta:

- **Add-on de Home Assistant**: AutoLog ya existe y LubeLogger se puede meter en HA en un rato. Es una forma de
  instalarlo, no una razón para cambiarse.
- **Traccar**: lo usa poca gente, y la API de LubeLogger ya permite conectarlo con una automatización. Suma, pero a
  un público pequeño.
- **OCR de tickets**: es lo único que **nadie** del mundo autoalojado ofrece hoy, y es lo que más tecleo ahorra.

Propuesta: venderlo como **«la libreta del coche que se rellena sola»**. Foto al ticket y se apunta; los kilómetros
llegan de Traccar o del móvil; los avisos saltan sin que mires nada. Eso une las tres ideas en una sola promesa y
pide que la primera versión haga **muy bien** el OCR y los avisos, y que el resto sea correcto y sencillo.

Sigue siendo una hipótesis: el consejo del 16-dic pide comprobar con usuarios reales y con tickets reales (punto 7
del TRASPASO) que el OCR es razón suficiente para cambiarse antes de usarlo como reclamo.

## Riesgos que hay que mirar de frente

- **LubeLogger es gratis y bueno.** Quien ya lo usa solo se cambia si el ahorro de tiempo es evidente y hay
  importador desde LubeLogger el primer día.
- **¿Quién paga?** El autoalojado no paga por definición. El plan de acceso remoto exige montar y mantener un túnel
  y copias para cada usuario por una cuota baja: es el plan que más trabajo de servidor da por euro. El alojado
  compite con apps gratis con anuncios. Sin una prueba con usuarios reales, los precios son suposiciones.
- **Dos apps nativas y una web con las mismas funciones** desde el principio (decidido el 13 y el 16-dic): cada
  función se programa tres veces y la primera versión tardará bastante más. Es el mayor riesgo de plazo del
  proyecto.
- **OCR de tickets españoles**: los tickets de taller y gasolinera son muy distintos entre sí. Hay que probarlo con
  tickets reales (sin subirlos al repositorio) antes de prometerlo.
- **Marca**: «Systauto» no está comprobado oficialmente en la OEPM ni en la EUIPO (punto 6 del TRASPASO).
