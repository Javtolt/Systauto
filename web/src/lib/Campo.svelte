<script lang="ts">
  // Un dato de un formulario: su nombre, lo escrito, la unidad y, si está mal, por qué.
  import type { HTMLInputAttributes } from 'svelte/elements';

  let {
    nombre,
    valor = $bindable(),
    unidad = '',
    ayuda = '',
    error = '',
    entero = false,
    lineas = 1,
    ...resto
  }: {
    nombre: string;
    valor: string;
    unidad?: string;
    ayuda?: string;
    error?: string;
    /** Ocupa todo el ancho del formulario. */
    entero?: boolean;
    lineas?: number;
  } & Pick<HTMLInputAttributes, 'type' | 'inputmode' | 'placeholder' | 'required'> = $props();

  const id = $props.id();
  const comunes = $derived({
    id,
    'aria-invalid': error ? ('true' as const) : undefined,
    'aria-describedby': error || ayuda ? `${id}-nota` : undefined
  });
</script>

<div class={["campo", { entero }]}>
  <label for={id}>{nombre}{#if unidad}<span class="suave">{` (${unidad})`}</span>{/if}</label>
  {#if lineas > 1}
    <textarea {...comunes} rows={lineas} bind:value={valor}></textarea>
  {:else}
    <input {...comunes} autocomplete="off" {...resto} bind:value={valor} />
  {/if}
  {#if error || ayuda}<p id="{id}-nota" class={error ? 'vencido' : 'suave'}>{error || ayuda}</p>{/if}
</div>

<style>
  .campo { display: grid; gap: 0.3rem; min-width: 0; }
  .entero { grid-column: 1 / -1; }
  label { font-size: 0.9rem; }
  input, textarea { width: 100%; }
  textarea { resize: vertical; }
  [aria-invalid] { border-color: var(--vencido); }
  p { font-size: 0.85rem; }
</style>
