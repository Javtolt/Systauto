<script lang="ts">
  import { page } from '$app/state';
  import Importar from '#lib/importar/Importar.svelte';
  import { sesion } from '#lib/sesion.svelte.ts';

  const v = $derived(sesion.datos!.vehiculos.find((x) => x.id === page.params.id && x.permiso !== 'lectura'));
</script>

{#if v}
  {#key v.id}<Importar vehiculo={v} />{/key}
{:else}
  <h1>Importar</h1>
  <p class="suave">Ese vehículo no existe o solo puedes verlo.</p>
{/if}
