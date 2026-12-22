<script lang="ts" generics="T">
  // Elegir una entre pocas, todas a la vista.
  let {
    nombre,
    opciones,
    valor = $bindable(),
    error = ''
  }: { nombre: string; opciones: [T, string][]; valor: T | null; error?: string } = $props();

  const id = $props.id();
</script>

<fieldset aria-describedby={error ? `${id}-nota` : undefined}>
  <legend>{nombre}</legend>
  <div class="segmentos">
    {#each opciones as [clave, texto], i (clave)}
      <label>
        <input
          type="radio"
          name={id}
          checked={valor === clave}
          data-mal={error && !i ? '' : undefined}
          onchange={() => (valor = clave)}
        />
        <span>{texto}</span>
      </label>
    {/each}
  </div>
  {#if error}<p id="{id}-nota" class="vencido">{error}</p>{/if}
</fieldset>

<style>
  fieldset { grid-column: 1 / -1; min-width: 0; margin: 0; padding: 0; border: 0; }
  legend { padding: 0; margin-bottom: 0.3rem; font-size: 0.9rem; }
  input { position: absolute; opacity: 0; pointer-events: none; }
  label { position: relative; cursor: pointer; }
  p { margin-top: 0.3rem; font-size: 0.85rem; }
</style>
