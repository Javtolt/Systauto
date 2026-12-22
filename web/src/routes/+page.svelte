<script lang="ts">
  // La entrada lleva al último vehículo que se miró; la primera vez, al que tenga el aviso más urgente.
  import { goto } from '$app/navigation';
  import * as c from '#lib/calculos.ts';
  import { CLAVE_ELEGIDO, sesion } from '#lib/sesion.svelte.ts';

  const datos = $derived(sesion.datos!);

  $effect(() => {
    const existe = (id?: string | null) => datos.vehiculos.find((v) => v.id === id)?.id;
    const id =
      existe(localStorage.getItem(CLAVE_ELEGIDO)) ??
      existe(c.porUrgencia(datos.avisos, sesion.hoy)[0]?.vehiculo_id) ??
      datos.vehiculos[0]?.id;
    if (id) void goto(`#/vehiculos/${id}`, { replaceState: true });
  });
</script>

{#if !datos.vehiculos.length}
  <h1>Garaje</h1>
  <p class="suave">Todavía no hay vehículos. Añádelos desde la app del móvil.</p>
{/if}
