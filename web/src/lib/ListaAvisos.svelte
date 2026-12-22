<script lang="ts">
  import { colorVehiculo, cuando } from './calculos.ts';
  import type { Aviso, Vehiculo } from './modelos.ts';

  interface Props {
    avisos: Aviso[];
    hoy: string;
    /** Si se pasa, cada aviso dice de qué vehículo es. */
    vehiculos?: Vehiculo[];
  }
  let { avisos, hoy, vehiculos }: Props = $props();
</script>

<section class="tarjeta">
  {#each avisos as aviso (aviso.id)}
    {const vehiculo = $derived(vehiculos?.find((v) => v.id === aviso.vehiculo_id))}
    <div class="fila">
      {#if vehiculo}<span class="punto" style:background={colorVehiculo(vehiculo.id)}></span>{/if}
      <div class="crece">
        <strong>{aviso.titulo}</strong>
        {#if vehiculo}<div class="suave">{vehiculo.nombre}</div>{/if}
      </div>
      <span class={aviso.estado === 'al_dia' ? 'suave' : 'aviso'}>
        {aviso.estado === 'vencido' ? 'Vencido, ' : ''}{cuando(aviso, hoy)}
      </span>
    </div>
  {:else}
    <p class="suave vacio">Sin avisos. Añádelos desde la app del móvil.</p>
  {/each}
</section>
