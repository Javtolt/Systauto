<script lang="ts">
  import * as c from '#lib/calculos.ts';
  import ListaAvisos from '#lib/ListaAvisos.svelte';
  import { sesion } from '#lib/sesion.svelte.ts';

  const datos = $derived(sesion.datos!);
  const todos = $derived(Object.values(datos.registros).flat());
  const moneda = $derived(datos.cuenta.moneda);
  const meses = $derived(c.gastoPorMes(todos, moneda, sesion.hoy));
  const actual = $derived(meses.at(-1)!);
  const maximo = $derived(Math.max(...meses.map((m) => m.centimos)));
  const otras = $derived(
    c.otrasMonedas(todos, moneda, sesion.hoy).map((m) => c.importe(c.gastoPorMes(todos, m, sesion.hoy, 1)[0]!.centimos, m))
  );
</script>

<header class="cabecera">
  <h1>Vehículos</h1>
  <button class="enlace" onclick={() => sesion.salir()}>Cerrar sesión</button>
</header>

<div class="rejilla">
  {#each datos.vehiculos as v (v.id)}
    {const km = $derived(c.odometroActual(datos.registros[v.id] ?? [], v.unidad_distancia))}
    {const media = $derived(datos.consumos[v.id]?.medias[0])}
    {const detalle = $derived(c.detalleVehiculo(v))}
    <a class="tarjeta vehiculo" href="#/vehiculos/{v.id}">
      {#if v.foto_url}<img src={v.foto_url} alt="" />{/if}
      <div class="cuerpo">
        <h2>
          <span class="punto" style:background={c.colorVehiculo(v.id)}></span>
          {v.nombre}
          {#if v.matricula}<span class="placa">{v.matricula}</span>{/if}
        </h2>
        {#if detalle}<p class="suave">{detalle}</p>{/if}
        {#if km !== null}<p class="cifra">{c.distancia(km, v.unidad_distancia)}</p>{/if}
        {#if media}<p class="suave">{c.consumo(media.por_100km, media.unidad)} de media</p>{/if}
      </div>
    </a>
  {:else}
    <p class="suave">Todavía no hay vehículos. Añádelos desde la app del móvil.</p>
  {/each}
</div>

{#if datos.vehiculos.length}
  <div class="columnas">
    <div>
      <h2>Gasto</h2>
      <section class="tarjeta gasto">
        <div>
          <p class="suave">Gastado en {c.nombreMes(actual.mes, 'long')}</p>
          <p class="cifra">{c.importe(actual.centimos, moneda)}</p>
          {#each otras as otra}<p class="suave">y {otra}</p>{/each}
        </div>
        {#if maximo > 0}
          <ol class="barras">
            {#each meses as m (m.mes)}
              <li class={{ actual: m === actual }} title="{c.nombreMes(m.mes, 'long')}: {c.importe(m.centimos, moneda)}">
                <span style:height="{(m.centimos / maximo) * 100}%"></span>
                <abbr>{c.nombreMes(m.mes, 'narrow')}</abbr>
              </li>
            {/each}
          </ol>
        {/if}
      </section>
    </div>
    <div>
      <h2>Próximo</h2>
      <ListaAvisos avisos={datos.avisos} hoy={sesion.hoy} vehiculos={datos.vehiculos} />
    </div>
  </div>
{/if}

<style>
  .rejilla { display: grid; align-items: start; grid-template-columns: repeat(auto-fill, minmax(18rem, 1fr)); gap: 1rem; }
  .vehiculo { color: inherit; text-decoration: none; }
  .vehiculo img { display: block; width: 100%; height: 10rem; object-fit: cover; }
  .cuerpo { padding: 1rem; }
  h2 { display: flex; align-items: center; flex-wrap: wrap; gap: 0.5rem; }
  .cuerpo h2 { margin: 0 0 0.25rem; }
  .cuerpo .cifra { margin-top: 0.75rem; }
  .gasto { display: flex; align-items: end; justify-content: space-between; gap: 1.5rem; padding: 1rem; }
  .barras { display: flex; gap: 0.4rem; margin: 0; padding: 0; list-style: none; }
  .barras li { display: flex; flex-direction: column; justify-content: end; align-items: center; height: 6rem; }
  .barras span { width: 1.1rem; min-height: 2px; border-radius: 0.25rem; background: var(--linea); }
  .barras .actual span { background: var(--acento); }
  abbr { color: var(--suave); font-size: 0.75rem; }
</style>
