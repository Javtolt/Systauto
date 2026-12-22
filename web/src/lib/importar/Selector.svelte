<script lang="ts" generics="T extends string">
  // Elegir una de una lista. Vacío = sin elegir todavía.
  let {
    nombre,
    opciones,
    valor = $bindable(),
    ayuda = '',
    falta = false
  }: { nombre: string; opciones: [T, string][]; valor: T | ''; ayuda?: string; falta?: boolean } = $props();

  const id = $props.id();
</script>

<div>
  <label for={id}>{nombre}</label>
  <select {id} bind:value={valor} aria-invalid={falta ? 'true' : undefined} aria-describedby={ayuda ? `${id}-nota` : undefined}>
    {#if valor === ''}<option value="" disabled>Elige…</option>{/if}
    {#each opciones as [clave, texto] (clave)}<option value={clave}>{texto}</option>{/each}
  </select>
  {#if ayuda}<p id="{id}-nota" class={falta ? 'pronto' : 'suave'}>{ayuda}</p>{/if}
</div>

<style>
  div { display: grid; align-content: start; gap: 0.3rem; min-width: 0; }
  label { font-size: 0.9rem; }
  select { width: 100%; }
  [aria-invalid] { border-color: var(--pronto); }
  p { font-size: 0.85rem; }
</style>
