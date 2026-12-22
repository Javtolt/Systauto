<script lang="ts">
  import { colorVehiculo } from './calculos.ts';
  import DibujoVehiculo from './DibujoVehiculo.svelte';
  import { ICONOS } from './iconos.ts';
  import type { Vehiculo } from './modelos.ts';

  let { vehiculo }: { vehiculo: Vehiculo } = $props();
</script>

<span class="icono" style:background-color={colorVehiculo(vehiculo.id)}>
  {#if vehiculo.foto_url}
    <img src={vehiculo.foto_url} alt="" />
  <!-- Un tipo que esta versión no conozca se queda en la inicial. -->
  {:else if vehiculo.tipo && ICONOS[vehiculo.tipo]}
    <span class="dibujo"><DibujoVehiculo tipo={vehiculo.tipo} /></span>
  {:else}
    {[...vehiculo.nombre][0]?.toUpperCase() ?? ''}
  {/if}
</span>

<style>
  .icono { display: grid; flex: none; place-items: center; width: 2.75rem; height: 2.5rem; border-radius: 0.75rem; overflow: hidden; color: #fff; font-size: 1.15rem; font-weight: 700; }
  img { width: 100%; height: 100%; object-fit: cover; }
  .dibujo { width: 80%; }
</style>
