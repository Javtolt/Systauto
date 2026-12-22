<script lang="ts">
  // Ventana encima de la página, con su título y «Cerrar». La tecla Escape también la cierra, salvo si está ocupada.
  import { onMount, type Snippet } from 'svelte';

  let {
    titulo,
    subtitulo = '',
    ancho = '24rem',
    ocupada = false,
    alCerrar,
    children
  }: {
    titulo: string;
    subtitulo?: string;
    ancho?: string;
    ocupada?: boolean;
    alCerrar: () => void;
    children: Snippet;
  } = $props();

  const id = $props.id();
  let dialogo: HTMLDialogElement;
  onMount(() => dialogo.showModal());
</script>

<dialog
  bind:this={dialogo}
  aria-labelledby={id}
  style:--ancho={ancho}
  onclose={alCerrar}
  oncancel={(e) => ocupada && e.preventDefault()}
>
  <header>
    <div>
      <h2 {id}>{titulo}</h2>
      {#if subtitulo}<p class="suave">{subtitulo}</p>{/if}
    </div>
    <button type="button" class="enlace" disabled={ocupada} onclick={() => dialogo.close()}>Cerrar</button>
  </header>
  {@render children()}
</dialog>

<style>
  dialog { width: min(var(--ancho), calc(100vw - 2rem)); max-height: calc(100dvh - 2rem); padding: 1.25rem; border: 0; border-radius: 1.4rem; background: var(--solida); color: var(--texto); }
  dialog::backdrop { background: rgb(0 0 0 / 0.5); }
  header { display: flex; align-items: start; justify-content: space-between; gap: 1rem; margin-bottom: 1.25rem; }
  h2 { font-size: 1.3rem; }
</style>
