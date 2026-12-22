<script lang="ts">
  import { onMount } from 'svelte';
  import '../app.css';
  import Acceso from '#lib/Acceso.svelte';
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
  <main class="pagina">
    {#if sesion.error}
      <p class="error" role="alert">
        {sesion.error}
        <button class="enlace" onclick={() => sesion.cargar()}>Reintentar</button>
      </p>
    {/if}
    {#if sesion.datos}{@render children()}{:else if !sesion.error}<p class="suave">Cargando…</p>{/if}
  </main>
{/if}
