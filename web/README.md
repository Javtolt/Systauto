# Web de Systauto

SvelteKit compilado a un solo archivo, `build/index.html`, con el código y los estilos dentro. Lo sirve el servidor en
la página de Home Assistant (`servidor/src/ingress.rs`, variable `SYSTAUTO_WEB`). Enseña los vehículos, el
gasto, los avisos, el consumo y el historial, y permite añadirlos, cambiarlos y borrarlos. Cómo se reparte la pantalla, en
[`docs/diseno-apps.md`](../docs/diseno-apps.md#la-web-en-el-ordenador).

```bash
npm ci
npm run check   # tipos
npm test        # cálculos, formularios e importación
npm run build
```

- Todas las rutas son relativas: dentro de Home Assistant la web vive bajo una ruta que cambia. Por eso la página va
  detrás de `#`.
- Al guardar se vuelve a pedir todo al servidor: lo que se ve es lo que ha quedado guardado. Las altas llevan su `id` puesto por la
  web, así que reintentar una no la duplica.
- «Importar» lee el Excel o el CSV en el navegador (`src/lib/importar/`); al servidor solo van las filas elegidas.
- El QR de «Conectar un móvil» lo dibuja [uqr](https://github.com/unjs/uqr) (MIT, sin dependencias).
- Hay que entrar con la cuenta de Systauto. La sesión dura lo que la pestaña (`src/lib/sesion.svelte.ts`).
