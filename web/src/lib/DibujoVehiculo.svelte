<script lang="ts">
  import { ICONOS } from './iconos.ts';
  import type { TipoVehiculo } from './modelos.ts';

  let { tipo }: { tipo: TipoVehiculo } = $props();
  const icono = $derived(ICONOS[tipo]);
</script>

<svg viewBox="0 0 64 40" aria-hidden="true">
  <path d={icono.relleno} fill="currentColor" fill-rule="evenodd" />
  <path d={icono.trazo} class="trazo" />
  {#each icono.ruedas as [cx, cy, r, rellena] (cx)}
    <circle {cx} {cy} {r} class={rellena ? 'llena' : 'trazo'} />
  {/each}
</svg>

<style>
  svg { display: block; width: 100%; }
  .trazo { fill: none; stroke: currentColor; stroke-width: 3.2; stroke-linecap: round; stroke-linejoin: round; }
  .llena { fill: currentColor; }
</style>
