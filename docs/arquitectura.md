# Arquitectura

Cómo se monta Systauto por dentro. Qué hace el producto, en [producto.md](producto.md). Lo decidido, en
[decisiones.md](decisiones.md). **El lenguaje, la base de datos, la web y las apps todavía no están decididos**:
este documento describe las piezas y las reglas que valen elijamos lo que elijamos, y al final las decisiones
pendientes con una recomendación. Actualizado el **11-dic-2026**.

## Las piezas

```
 App iPhone ─┐                       ┌─ Base de datos
 App Android ┼─ API (OpenAPI) ─ Servidor ┼─ Almacén de documentos (compatible S3 o disco)
 Web ────────┘        │              ├─ OCR (clave del usuario, Ollama o IA alojada)
                      │              └─ Traccar (solo lectura, opcional)
              Home Assistant (ingress y sensores, opcional)
```

- **Un solo servidor**, un único contenedor Docker que sirve la API y la web. El mismo programa para autoalojado y
  alojado; lo que cambia es la configuración.
- **API descrita en OpenAPI**: el archivo de la API es la fuente única. Los clientes de la web y de las apps se
  generan a partir de él, para que no se desincronicen.
- **Web**: archivos estáticos que sirve el propio servidor. Sin un segundo servidor para la web.
- **Apps móviles**: nativas, hablan con la misma API. Funcionan sin conexión para apuntar cosas (ver más abajo).

## Mismo código para autoalojado y alojado

- **Siempre varios usuarios.** Aunque en casa haya una sola persona, todo dato lleva su dueño y toda consulta
  filtra por él. Así el alojado no es un caso especial y no hay fugas entre usuarios.
- **Permisos en el servidor**: un vehículo pertenece a un usuario y se puede compartir con otros (lectura o
  edición). Cada acceso a un vehículo, registro o documento comprueba ese permiso. Tests obligatorios de «el
  usuario B no ve lo de A» en cada ruta.
- **Configuración por variables de entorno**, con valores por defecto seguros: sin usuario ni contraseña por
  defecto (el primero que entra crea la cuenta de administración), sin registro abierto en autoalojado salvo que se
  active.
- **Sesiones**: cuentas propias con contraseña y llaves de acceso (passkeys); inicio de sesión con un proveedor
  externo (OIDC: Authentik, Authelia, Google…) opcional para autoalojados. Las apps usan tokens de corta duración que
  se renuevan.

## Datos (primer esbozo)

| Tabla | Qué guarda |
| --- | --- |
| `usuarios` | Cuenta, idioma, unidades y moneda por defecto |
| `vehiculos` | Marca, modelo, año, combustible, unidades; matrícula y bastidor opcionales |
| `vehiculo_accesos` | Quién más puede ver o editar cada vehículo |
| `registros` | Tipo (mantenimiento, reparación, repostaje, gasto, lectura de km), fecha, km, importe, notas |
| `registro_lineas` | Conceptos de un registro (aceite, filtro, mano de obra…) con su importe |
| `documentos` | Archivo en el almacén, tipo, tamaño, huella, texto leído por OCR, estado de la lectura |
| `avisos` | Regla (cada X km, cada X meses o lo que llegue antes) y último cumplimiento |
| `integraciones` | Configuración de Traccar u OCR del usuario, con las claves **cifradas** |

Reglas fijas (también en las pautas de revisión de `AGENTS.md`):

- **Identificadores UUID** generados por quien crea el dato (servidor o móvil), para que la sincronización no
  duplique.
- **Dinero en céntimos enteros** con la moneda guardada al lado.
- **Unidades guardadas junto al valor** (km o millas; litros, galones o kWh).
- **Fechas**: la fecha de un registro es de calendario, sin hora; las marcas de tiempo, en UTC.
- **Borrado**: borrar la cuenta borra filas y archivos de verdad, no solo los marca.

## Documentos

- Un **almacén compatible con S3**: el disco local o MinIO en autoalojado, Cloudflare R2 (región UE) en alojado.
  En Home Assistant, el disco del propio add-on.
- Cada archivo, con nombre aleatorio y la ruta del usuario dentro; el nombre original solo en la base de datos.
- Se sube y se descarga con **URL firmadas que caducan** en minutos. Nada público.
- Tipos permitidos: JPEG, PNG, HEIC, WebP y PDF; tamaño máximo configurable. Se comprueba el contenido, no solo la
  extensión. Las fotos se reducen y se les quitan los datos de ubicación (EXIF) antes de guardarlas.

## OCR de tickets

1. **En el móvil** (gratis, sin conexión): Vision en iPhone, ML Kit en Android. Extrae el texto; unas reglas
   sencillas buscan fecha, importe total, NIF y taller.
2. **En el servidor**, si el usuario lo configura: su propia clave de un servicio de IA o un Ollama de su casa. Se
   manda la imagen o el texto y se pide una respuesta con un esquema fijo.
3. **Alojado de pago**: igual que el 2, con nuestra cuenta de IA (proveedor con servidores en la UE y sin uso de
   los datos para entrenar).

En los tres casos la salida es **una propuesta**: se valida contra el esquema y el usuario la confirma o corrige.
El texto del ticket nunca da órdenes al sistema (instrucciones escondidas en un documento se ignoran).

## Sin conexión en el móvil

- La app guarda en local lo que el usuario crea y lo sube cuando hay red, con el UUID ya puesto (subir dos veces no
  duplica).
- Primera versión: **el servidor manda**. Si alguien cambia el mismo registro en dos sitios, gana el último cambio
  y se guarda el anterior en el historial. Nada de fusiones complejas hasta que haga falta.

## Home Assistant

- Desde la versión 2026.2, Home Assistant llama **«apps»** a lo que antes eran add-ons. Se publica como app con
  **ingress** (se abre dentro de Home Assistant sin abrir puertos).
- Con ingress, la web vive bajo una ruta que cambia: todas las rutas de la web deben ser relativas.
- El usuario de Home Assistant llega en cabeceras que solo se aceptan si la petición viene del proxy interno de
  Home Assistant; nunca desde fuera.
- Más adelante: sensores por vehículo (próximo mantenimiento, km, gasto del mes) publicados por MQTT o con una
  integración propia.

## Traccar (después de la primera versión)

- **Solo lectura**, por la API de Traccar, con un usuario de Traccar que el propio usuario crea con permisos
  mínimos. La contraseña o el token se guardan cifrados.
- Se lee el cuentakilómetros del dispositivo (o la distancia de los trayectos) cada cierto tiempo y se apunta como
  lectura de km. Los trayectos detallados **no se copian**: son datos de ubicación y no hacen falta para los avisos.
- Tiempos de espera cortos; si Traccar falla, la app sigue funcionando y lo avisa.

## Copias y acceso remoto (plan de cuota baja)

- **Copia cifrada en el equipo del usuario** con una clave que solo él tiene; al servidor llega ya cifrada. Si la
  pierde, no se puede recuperar: se le avisa claramente.
- **Acceso remoto** con un túnel saliente desde su servidor, sin abrir puertos. Es la pieza con más trabajo de
  servidor de todo el proyecto; se diseña aparte cuando haya primera versión.

## RGPD

- Alojado: servidores y proveedores en la UE, cifrado en reposo y en tránsito.
- Exportar todo (datos en JSON y CSV, documentos en un zip) y borrar todo, desde la propia app.
- Ni matrículas, ni bastidores, ni ubicaciones en los logs.

## Decisiones pendientes

Se deciden con el «consejo» de cinco puntos de vista. La recomendación es la mía; la decisión es de Javier.

### 1. Lenguaje del servidor

| Opción | A favor | En contra |
| --- | --- | --- |
| **Rust** (Axum + SQLx) — recomendada | Un binario pequeño que gasta muy poca memoria (importa en una Raspberry con Home Assistant). El compilador frena muchos errores antes de ejecutar, útil si el código lo escribe sobre todo una IA. Consultas SQL comprobadas al compilar | Compila lento. Menos colaboradores posibles que con Go o TypeScript. Curva alta si algún día hay que leerlo a mano |
| Go | También un binario pequeño, compila rápido, fácil para colaborar | Detecta menos errores al compilar; manejo de errores más pesado |
| TypeScript (Node) | El más conocido; se comparte lenguaje con la web | Más memoria, imagen más grande y más dependencias que vigilar |

### 2. Base de datos

| Opción | A favor | En contra |
| --- | --- | --- |
| **SQLite en autoalojado y Postgres en alojado** — recomendada | En casa, un solo archivo: nada que instalar, copia trivial, ideal en Home Assistant | Cada consulta se prueba en las dos. SQLx comprueba consultas por base de datos, así que hay que limitarse a SQL común y pasar los tests en ambas |
| Solo Postgres | Una sola base que probar | El add-on de Home Assistant tendría que llevar Postgres dentro: más memoria y más cosas que se rompen |
| Solo SQLite (también alojado) | Lo más sencillo | Escalar el alojado y hacer copias en caliente es más delicado |

Como el repositorio es público, las Actions de GitHub no gastan minutos de pago: probar en las dos bases en cada
PR no cuesta dinero, solo tiempo.

### 3. Web

| Opción | A favor | En contra |
| --- | --- | --- |
| **SvelteKit como web estática** — recomendada | Ligera, mucha documentación y componentes, la sirve el servidor sin un segundo proceso | Un segundo lenguaje (TypeScript) en el repositorio |
| Leptos (Rust) | Todo en Rust, tipos compartidos | Ecosistema pequeño, menos componentes; el cliente generado desde OpenAPI ya da los tipos |

### 4. Apps móviles

| Opción | A favor | En contra |
| --- | --- | --- |
| **iPhone nativo primero (Swift), Android nativo después** — recomendada | Una sola app que cuidar al principio; en Android, mientras tanto, la web instalable | Android llega más tarde |
| Dos apps nativas desde el principio | Las dos plataformas a la vez | El doble de trabajo cuando aún no se sabe si el producto engancha |
| Kotlin Multiplatform para la lógica (sincronización, modelos) y pantallas nativas | La sincronización se escribe una vez | Una capa más en el proyecto de iPhone; la lógica compartida será pequeña si el servidor manda |

### 5. Alcance y diferenciación de la primera versión

Ver [producto.md](producto.md#diferenciación-sin-cerrar-y-es-lo-más-importante). Recomendación: primera versión
con registros, documentos, OCR en el móvil, avisos, importar de LubeLogger y app de Home Assistant; Traccar justo
después.
