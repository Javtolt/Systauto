<script lang="ts">
  import { onMount } from 'svelte';
  import '../app.css';
  import Acceso from '#lib/Acceso.svelte';
  import Menu from '#lib/Menu.svelte';
  import { sesion } from '#lib/sesion.svelte.ts';

  let { children } = $props();

  onMount(() => {
    void sesion.cargar();
    // Al volver a la pestaña: pudo apuntarse algo en el móvil, y las fotos llevan una dirección que caduca.
    const alVolver = () => document.visibilityState === 'visible' && void sesion.cargar();
    document.addEventListener('visibilitychange', alVolver);
    return () => document.removeEventListener('visibilitychange', alVolver);
  });
</script>

{#if !sesion.token}
  <Acceso />
{:else}
  <div class="ventana">
    <Menu />
    <main>
      <div class="contenido">
        {#if sesion.error}
          <p class="error" role="alert">
            {sesion.error}
            <button class="enlace" onclick={() => sesion.cargar()}>Reintentar</button>
          </p>
        {/if}
        {#if sesion.datos}{@render children()}{:else if !sesion.error}<p class="suave">Cargando…</p>{/if}
      </div>
    </main>
  </div>
{/if}

<style>
  .ventana { display: grid; grid-template-columns: 16rem minmax(0, 1fr); min-height: 100vh; }
  main { position: relative; isolation: isolate; }
  .contenido { max-width: 88rem; margin: 0 auto; padding: 1.75rem 2rem 3rem; }
  @media (max-width: 56rem) {
    .ventana { display: block; }
    .contenido { padding: 1.25rem 1rem 3rem; }
  }
</style>
