<script lang="ts">
  import Aguja from '#lib/Aguja.svelte';
  import * as c from '#lib/calculos.ts';
  import Gasto from '#lib/Gasto.svelte';
  import IconoVehiculo from '#lib/IconoVehiculo.svelte';
  import Pieza from '#lib/Pieza.svelte';
  import { sesion } from '#lib/sesion.svelte.ts';

  const datos = $derived(sesion.datos!);
  const avisos = $derived(c.porUrgencia(datos.avisos, sesion.hoy));
  const vencidos = $derived(avisos.filter((a) => a.estado === 'vencido').length);
  const pronto = $derived(avisos.filter((a) => a.estado === 'pronto').length);
  const frase = $derived(
    vencidos + pronto === 0
      ? 'Todo al día.'
      : [vencidos && `${vencidos} ${vencidos === 1 ? 'vencido' : 'vencidos'}`, pronto && `${pronto} que ${pronto === 1 ? 'toca' : 'tocan'} pronto`]
          .filter(Boolean)
          .join(' y ')
  );
  let todos = $state(false);
  // Lo que ya toca se ve siempre; con lo demás se llega hasta seis.
  const cortos = $derived(Math.max(6, vencidos + pronto));
</script>

<header class="cabecera"><h1>Resumen</h1></header>

{#if datos.vehiculos.length}
  <div class="arriba">
    <section class="tarjeta tabla">
      <div class="titulo">
        <h2>Qué toca</h2>
        {#if avisos.length}<span class={vencidos ? 'vencido' : pronto ? 'pronto' : 'al_dia'}>{frase}</span>{/if}
      </div>
      {#if avisos.length}
        <table>
          <thead><tr><th>Mantenimiento</th><th>Vehículo</th><th>Queda</th><th>Toca</th></tr></thead>
          <tbody>
            {#each todos ? avisos : avisos.slice(0, cortos) as aviso (aviso.id)}
              <tr class="pulsable">
                <td class="primero">
                  <a class="dibujo" href="#/vehiculos/{aviso.vehiculo_id}">
                    <Pieza {aviso} hoy={sesion.hoy} lado={36} /><strong>{aviso.titulo}</strong>
                  </a>
                </td>
                <td>{datos.vehiculos.find((v) => v.id === aviso.vehiculo_id)?.nombre ?? ''}</td>
                <td class="segundo"><div class="inicial {aviso.estado}">{c.resta(aviso, sesion.hoy).texto}</div></td>
                <td class="suave">{c.cuandoToca(aviso)}</td>
              </tr>
            {/each}
          </tbody>
        </table>
        {#if avisos.length > cortos}
          <button class="enlace mas" onclick={() => (todos = !todos)}>
            {todos ? 'Ver menos' : `Ver los ${avisos.length} avisos`}
          </button>
        {/if}
      {:else}
        <p class="suave nada">Sin avisos. Añádelos desde la app del móvil.</p>
      {/if}
    </section>
    <Gasto registros={Object.values(datos.registros).flat()} moneda={datos.cuenta.moneda} hoy={sesion.hoy} />
  </div>

  <h2 class="separado">Vehículos</h2>
  <div class="garaje">
    {#each datos.vehiculos as v (v.id)}
      {const registros = $derived(datos.registros[v.id] ?? [])}
      {const km = $derived(c.odometroActual(registros, v.unidad_distancia))}
      {const media = $derived(datos.consumos[v.id]?.medias[0])}
      {const ultimo = $derived(datos.consumos[v.id]?.tramos.findLast((t) => t.unidad === media?.unidad))}
      {const aviso = $derived(avisos.find((a) => a.vehiculo_id === v.id))}
      <a class="cuadro" href="#/vehiculos/{v.id}">
        <div class="nombre">
          <IconoVehiculo vehiculo={v} />
          <h3>{v.nombre}</h3>
          {#if v.matricula}<span class="placa">{v.matricula}</span>{/if}
        </div>
        <div class="medio">
          {#if c.conConsumo(v)}
            <Aguja
              ultimo={ultimo?.por_100km}
              media={media?.por_100km}
              tope={media && ultimo ? c.topeAguja([media.por_100km, ultimo.por_100km], media.unidad) : 12}
            />
          {:else if aviso}
            <div class="unica"><Pieza {aviso} hoy={sesion.hoy} lado={84} /></div>
          {:else}
            <span></span>
          {/if}
          <dl>
            {#if c.conConsumo(v)}
              <dt>Último consumo</dt>
              <dd>{#if ultimo}{c.decimal(ultimo.por_100km)} <small>{c.unidadConsumo(ultimo.unidad)}</small>{:else}Sin datos{/if}</dd>
            {/if}
            <dt>Kilómetros</dt>
            <dd>{km === null ? 'Sin apuntar' : c.distancia(km, v.unidad_distancia)}</dd>
            <dt>Gasto en 12 meses</dt>
            <dd>{c.gastoDelAnio(registros, datos.cuenta.moneda, sesion.hoy).filter((g, i) => !i || g.total).map((g) => c.importe(g.total, g.moneda)).join(' y ')}</dd>
          </dl>
        </div>
      </a>
    {/each}
  </div>
{:else}
  <p class="suave">Todavía no hay vehículos. Añádelos desde la app del móvil.</p>
{/if}

<style>
  .arriba { display: grid; grid-template-columns: minmax(0, 1fr) 22rem; align-items: start; gap: 1.25rem; }
  .pulsable { position: relative; }
  .pulsable:hover { background: var(--encima); }
  .pulsable a { color: inherit; text-decoration: none; }
  .pulsable a::after { content: ''; position: absolute; inset: 0; }
  .mas { display: block; width: 100%; padding: 0.8rem; border-top: 1px solid var(--linea); font-weight: 600; }
  .nada { padding: 0.25rem 1.25rem 1.25rem; }
  .separado { margin: 2rem 0 0.8rem; }
  .garaje { display: grid; grid-template-columns: repeat(auto-fill, minmax(min(100%, 21rem), 1fr)); gap: 1.25rem; }
  .garaje .cuadro:hover { border-color: rgb(255 255 255 / 0.35); }
  .nombre { display: flex; align-items: center; gap: 0.75rem; }
  h3 { flex: 1; min-width: 0; margin: 0; font-size: 1.15rem; line-height: 1.25; }
  .medio { display: grid; grid-template-columns: 1fr 1fr; align-items: center; gap: 1.25rem; margin-top: 1rem; }
  .unica { justify-self: center; }
  dl { margin: 0; line-height: 1.3; }
  dt { color: var(--suave); font-size: 0.82rem; }
  dd { margin: 0 0 0.6rem; font-weight: 700; }
  dd:last-child { margin: 0; }
  small { color: var(--suave); font-weight: 400; }
  @media (max-width: 72rem) { .arriba { grid-template-columns: minmax(0, 1fr); } }
</style>
