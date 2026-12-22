# Cómo funciona Systauto

Explicación con dibujos para quien llega nuevo. El detalle técnico está en [arquitectura.md](arquitectura.md) y los
motivos de cada decisión, en [decisiones.md](decisiones.md). Parte de lo que aparece aquí aún no está hecho: el estado
real está en [TRASPASO.md](TRASPASO.md).

## Las piezas

Un único programa, el **servidor**, guarda tus datos y comprueba quién puede ver qué. Todo lo demás le habla a él.

```mermaid
flowchart LR
    subgraph casa["Tu casa (o tu servidor)"]
        servidor["Servidor Systauto<br/>(API + web)"]
        bd[("Postgres<br/>tus datos")]
        docs[("Almacén<br/>facturas y fotos")]
        servidor --- bd
        servidor --- docs
    end

    pc["💻 Navegador<br/>(web)"] --> servidor
    ha["🏠 Panel de Home Assistant<br/>(la web dentro de HA)"] --> servidor
    movil["📱 App iPhone / Android<br/>(con copia de tus datos)"] --> servidor
```

- **La web** se abre en el navegador del PC o desde el panel de Home Assistant. No hay que instalar nada.
- **Las apps** (iPhone y Android) se descargan de las tiendas y tienen las mismas funciones que la web.
- **El servidor** es el mismo programa en todas las formas de instalarlo.

## Formas de instalarlo

```mermaid
flowchart TB
    subgraph gratis["Gratis: autoalojado"]
        ha["App de Home Assistant"]
        docker["Docker / Unraid / un VPS"]
    end
    subgraph despues["Más adelante, de pago"]
        intermedio["Acceso desde fuera + copia cifrada<br/>(los datos siguen en tu casa)"]
        alojado["Alojado: no te montas nada"]
    end
    apps["📱 Apps de las tiendas<br/>al entrar eliges tu servidor"] --> gratis
    apps --> despues
```

| | Dónde están tus datos | Qué tienes que montar | Precio |
| --- | --- | --- | --- |
| **Autoalojado** | En tu casa o tu servidor | Home Assistant, Docker o Unraid, y una forma de llegar desde fuera (VPN o Tailscale) | Gratis |
| **Acceso desde fuera + copia** (más adelante) | En tu casa | Solo Home Assistant o Docker | Cuota baja |
| **Alojado** (más adelante) | En nuestros servidores, en la UE | Nada | Cuota |

## Desde fuera de casa, y si no hay conexión

La app del móvil guarda **una copia completa** de tus datos. Si no llega a tu servidor (estás fuera sin VPN, o la
VPN falla), sigue funcionando: ves todo y apuntas lo nuevo. Cuando vuelve a llegar, se pone al día sola.

```mermaid
sequenceDiagram
    participant M as 📱 App
    participant S as Servidor en casa
    Note over M,S: En casa o con VPN / Tailscale
    M->>S: ¿Qué ha cambiado desde la última vez?
    S-->>M: Cambios y borrados
    Note over M: Fuera de casa, sin acceso
    M->>M: Apuntas un repostaje y la foto del ticket<br/>(se guardan en el móvil)
    Note over M,S: Vuelve la conexión
    M->>S: Sube lo pendiente (cada dato con su identificador:<br/>repetir el envío no lo duplica)
    S-->>M: Listo
```

## Home Assistant

```mermaid
flowchart LR
    sx["Systauto<br/>(alojado o en tu casa)"] -- "lectura con una clave" --> int["Integración en Home Assistant"]
    int --> sensores["Sensores por vehículo:<br/>ITV en 20 días, km, gasto del mes"]
    sensores --> auto["Tus automatizaciones<br/>y avisos"]
```

- **Panel de Home Assistant:** si instalas Systauto como app de Home Assistant, la web se abre dentro de su panel.
- **Integración** (más adelante): Home Assistant lee tus vehículos y avisos como sensores, tanto de la versión
  alojada como de la tuya.
- Nunca hay dos copias completas del servidor sincronizándose entre sí: tus datos viven en **un solo** servidor.

## Quién ve qué

- Cada persona tiene su cuenta. Un vehículo es de quien lo crea, y puede compartirlo con otras personas para que lo
  vean o lo editen.
- Los registros, avisos y documentos tienen los permisos de su vehículo. Lo que no es tuyo, para ti no existe: el
  servidor responde igual que si no estuviera.
