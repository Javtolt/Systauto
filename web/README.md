# Web de Systauto

SvelteKit compilado a un solo archivo, `build/index.html`, con el código y los estilos dentro. Lo sirve el servidor en
la página de Home Assistant (`servidor/src/ingress.rs`, variable `SYSTAUTO_WEB`). Por ahora solo enseña los datos:
vehículos, gasto, avisos, consumo y apuntes. Se añaden y se cambian desde las apps. Cómo se reparte la pantalla, en
[`docs/diseno-apps.md`](../docs/diseno-apps.md#la-web-en-el-ordenador).

```bash
npm ci
npm run check   # tipos
npm test        # cálculos (src/lib/calculos.ts)
npm run build
```

- Todas las rutas son relativas: dentro de Home Assistant la web vive bajo una ruta que cambia. Por eso la página va
  detrás de `#`.
- El QR de «Conectar un móvil» lo dibuja [uqr](https://github.com/unjs/uqr) (MIT, sin dependencias).
- Hay que entrar con la cuenta de Systauto. La sesión dura lo que la pestaña (`src/lib/sesion.svelte.ts`).
