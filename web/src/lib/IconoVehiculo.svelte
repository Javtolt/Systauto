<script lang="ts">
  import { colorVehiculo } from './calculos.ts';
  import { ICONOS } from './iconos.ts';
  import type { Vehiculo } from './modelos.ts';

  let { vehiculo }: { vehiculo: Vehiculo } = $props();
  // Un tipo que esta versión no conozca se queda en la inicial.
  const icono = $derived(vehiculo.tipo ? ICONOS[vehiculo.tipo] : undefined);
</script>

<span class="icono" style:background-color={colorVehiculo(vehiculo.id)}>
  {#if vehiculo.foto_url}
    <img src={vehiculo.foto_url} alt="" />
  {:else if icono}
    <svg viewBox="0 0 64 40" aria-hidden="true">
      <path d={icono.relleno} fill="#fff" fill-rule="evenodd" />
      <path d={icono.trazo} class="trazo" />
      {#each icono.ruedas as [cx, cy, r, rellena] (cx)}
        <circle {cx} {cy} {r} class={rellena ? 'llena' : 'trazo'} />
      {/each}
    </svg>
  {:else}
    {[...vehiculo.nombre][0]?.toUpperCase() ?? ''}
  {/if}
</span>

<style>
  .icono { display: grid; flex: none; place-items: center; width: 2.75rem; height: 2.5rem; border-radius: 0.75rem; overflow: hidden; color: #fff; font-size: 1.15rem; font-weight: 700; }
  img { width: 100%; height: 100%; object-fit: cover; }
  svg { width: 80%; }
  .trazo { fill: none; stroke: #fff; stroke-width: 3.2; stroke-linecap: round; stroke-linejoin: round; }
  .llena { fill: #fff; }
</style>
