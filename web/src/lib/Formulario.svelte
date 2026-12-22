<script lang="ts">
  // Ventana con un formulario: guarda, enseña el fallo sin perder lo escrito y pide confirmación antes de borrar.
  import { tick, type Snippet } from 'svelte';
  import { ErrorApi } from './api.ts';
  import Ventana from './Ventana.svelte';

  let {
    titulo,
    subtitulo,
    boton = 'Guardar',
    guardar,
    borrar,
    alCerrar,
    children
  }: {
    titulo: string;
    subtitulo?: string;
    boton?: string;
    /** Devuelve `false` si hay algo mal escrito: la ventana sigue abierta. */
    guardar: () => Promise<boolean>;
    borrar?: { pregunta: string; hacer: () => Promise<void> };
    alCerrar: () => void;
    children: Snippet;
  } = $props();

  let ocupado = $state(false);
  let error = $state('');
  let confirmando = $state(false);
  let formulario: HTMLFormElement;

  async function intentar(hacer: () => Promise<boolean | void>) {
    if (ocupado) return;
    ocupado = true;
    error = '';
    try {
      if ((await hacer()) !== false) return alCerrar();
      // Al primer campo mal escrito, que puede quedar fuera de la vista.
      await tick();
      formulario.querySelector<HTMLElement>('[aria-invalid], [data-mal]')?.focus();
    } catch (e) {
      error = e instanceof ErrorApi ? e.message : 'Algo ha fallado. Recarga la página.';
    } finally {
      ocupado = false;
    }
  }
</script>

<Ventana {titulo} {subtitulo} ancho="36rem" ocupada={ocupado} {alCerrar}>
  <form
    bind:this={formulario}
    novalidate
    onsubmit={(e) => {
      e.preventDefault();
      if (!confirmando) void intentar(guardar);
    }}
  >
    {@render children()}
    <footer>
      {#if error}<p class="error" role="alert">{error}</p>{/if}
      {#if confirmando && borrar}
        <p>{borrar.pregunta}</p>
        <button type="button" class="boton" disabled={ocupado} onclick={() => (confirmando = false)}>Cancelar</button>
        <button type="button" class="boton peligro" disabled={ocupado} onclick={() => intentar(borrar.hacer)}>Sí, borrar</button>
      {:else}
        {#if borrar}
          <button type="button" class="enlace vencido" disabled={ocupado} onclick={() => ((confirmando = true), (error = ''))}>Borrar</button>
        {/if}
        <button class="principal" disabled={ocupado}>{ocupado ? 'Guardando…' : boton}</button>
      {/if}
    </footer>
  </form>
</Ventana>

<style>
  form { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); align-items: start; gap: 1rem; }
  footer { display: flex; flex-wrap: wrap; align-items: center; justify-content: flex-end; gap: 0.75rem; grid-column: 1 / -1; margin-top: 0.25rem; }
  footer p { flex: 1 0 100%; margin: 0; }
  .vencido { margin-right: auto; color: var(--vencido); }
  .principal { min-width: 9rem; }
  .peligro { background: var(--vencido); color: var(--solida); }
  @media (max-width: 34rem) { form { grid-template-columns: minmax(0, 1fr); } }
</style>
