import adapter from '@sveltejs/adapter-static';
import { sveltekit } from '@sveltejs/kit/vite';
import { defineConfig } from 'vite';

export default defineConfig({
  plugins: [
    sveltekit({
      adapter: adapter(),
      // Dentro de Home Assistant la web vive bajo una ruta que cambia. Por eso la página va detrás de `#` y el código y
      // los estilos van dentro de index.html: SvelteKit los enlazaría desde la raíz del dominio.
      router: { type: 'hash' },
      output: { bundleStrategy: 'inline' },
      // La huella de ese código cambia en cada compilación; el resto de la política la pone el servidor (`ingress.rs`).
      csp: { mode: 'hash', directives: { 'script-src': ['self'] } }
    })
  ]
});
