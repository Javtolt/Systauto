# Systauto en Home Assistant

## Instalar

1. *Ajustes → Aplicaciones → Instalar aplicación*, menú de los tres puntos → *Repositorios → Añadir*, y pega
   `https://github.com/Javtolt/systauto`.
2. Busca **Systauto**, pulsa *Instalar* y después *Iniciar*. El primer arranque tarda unos segundos más: crea la base.
3. Pulsa *Abrir interfaz web* y **crea tu cuenta**. Es la de administración.

La primera cuenta solo se puede crear desde esa página, dentro de Home Assistant. Por el puerto de las apps se rechaza,
así que nadie de tu red puede adelantarse.

## Ver tus datos desde Home Assistant

*Abrir interfaz web* (o **Systauto** en el menú, si lo has activado) enseña tus vehículos, gastos, avisos y consumo, y
deja añadirlos y cambiarlos. Pide tu cuenta de Systauto aunque ya hayas entrado en Home Assistant, porque su usuario
puede compartirlo toda la casa. La sesión se olvida al cerrar la pestaña o si entra otra persona en Home Assistant.

## Conectar el móvil

Las apps hablan con el puerto **8480** de tu Home Assistant (se cambia en *Configuración → Red*) y piden **HTTPS**, que
esta app no pone por sí misma. La dirección de Nabu Casa no sirve: solo lleva a Home Assistant, no a este puerto.
Elige una de estas dos formas. Ninguna abre nada a internet: el móvil necesita Tailscale encendido fuera de casa.

Cuando tengas la dirección, entra en Systauto desde Home Assistant y pulsa **Conectar un móvil**. Escribe la dirección una
vez y sale un QR; en la app, pulsa *Entrar con un QR*. Vale una sola vez y caduca a los 5 minutos. No se lo enseñes a
nadie: quien lo escanee entra en tu cuenta.

### Con un dominio tuyo y Nginx Proxy Manager

1. En el DNS de tu dominio, crea un registro A (por ejemplo `systauto.tu-dominio.com`) que apunte a la dirección de
   Tailscale de tu Home Assistant (empieza por `100.`). Es una dirección privada: desde internet no se llega a ella.
2. En Nginx Proxy Manager, pide un certificado de Let's Encrypt para ese nombre con **DNS Challenge** (la forma normal
   no vale, porque Let's Encrypt no puede llegar a esa dirección).
3. Crea un *Proxy Host* con ese nombre, destino `http`, la IP de tu Home Assistant en casa y el puerto `8480`; elige el
   certificado y marca *Force SSL*. En *Advanced* pon `client_max_body_size 20m;` para que quepan las fotos.
4. En el móvil, escribe `systauto.tu-dominio.com` como servidor.

### Solo con Tailscale (Tailscale Services)

Tailscale exige que el equipo que ofrece un servicio lleve una etiqueta. Etiquetarlo cambia de quién es ese equipo en tu
red: si tienes reglas de acceso propias, revísalas antes para no quedarte sin entrar.

1. En la consola de Tailscale, *DNS*: activa MagicDNS y *HTTPS Certificates*.
2. En *Access controls*, crea una etiqueta (por ejemplo `tag:casa`). En *Services*, define un servicio `systauto` con el
   extremo `tcp:443`.
3. En la app Tailscale de Home Assistant, *Configuración*: añade la etiqueta en *Advertise tags* y, en *Service hosts*,
   un servicio con nombre `svc:systauto`, destino `http://127.0.0.1:8480`, protocolo `https` y puerto `443`. Guarda y
   reinicia la app Tailscale.
4. Vuelve a *Services* en la consola y aprueba el equipo.
5. En el móvil, escribe `systauto.tu-red.ts.net` como servidor.

### Si cambias de dirección más adelante

En el móvil la copia sin conexión va unida a la dirección del servidor. **Antes de cambiarla, abre la app y espera a que
no quede nada pendiente de subir**: lo que no haya subido se pierde. En el servidor no hay que cambiar nada.

## Más cuentas

Cuando ya hay una cuenta, el registro queda cerrado. Para que alguien de casa cree la suya, activa *Registro abierto* en
*Configuración*, reinicia la app, que la cree desde su móvil, y vuelve a desactivarlo.

## Copias de seguridad

Entra en las copias de Home Assistant, con la base de datos y las fotos. Mientras se copia, Home Assistant para la app y
luego la vuelve a arrancar; las apps del móvil siguen funcionando sin conexión.

Una copia lleva los datos sin cifrar por Systauto: activa el cifrado de las copias de Home Assistant si las guardas fuera
de casa. Al desinstalar la app se borran sus datos.

## Si algo falla

Mira la pestaña *Registro*. No lleva contraseñas ni datos de tus vehículos.
