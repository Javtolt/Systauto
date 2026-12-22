<script lang="ts">
  import { page } from '$app/state';
  import Aguja from '#lib/Aguja.svelte';
  import Apuntes from '#lib/Apuntes.svelte';
  import * as c from '#lib/calculos.ts';
  import IconoVehiculo from '#lib/IconoVehiculo.svelte';
  import Pieza from '#lib/Pieza.svelte';
  import { sesion } from '#lib/sesion.svelte.ts';

  const datos = $derived(sesion.datos!);
  const v = $derived(datos.vehiculos.find((x) => x.id === page.params.id));
  const registros = $derived(v ? (datos.registros[v.id] ?? []) : []);
  const km = $derived(v ? c.odometroActual(registros, v.unidad_distancia) : null);
  const consumo = $derived(v ? datos.consumos[v.id] : undefined);
  const avisos = $derived(c.porUrgencia(datos.avisos.filter((a) => a.vehiculo_id === v?.id), sesion.hoy));
  const gastos = $derived(c.gastoDelAnio(registros, datos.cuenta.moneda, sesion.hoy).filter((g, i) => !i || g.total));
  const detalle = $derived(v ? c.detalleVehiculo(v) : null);
</script>

{#if v}
  <div class="resplandor" style:--color={c.colorVehiculo(v.id)}></div>
  <header class="cabecera">
    {#if v.foto_url}<img src={v.foto_url} alt="Foto de {v.nombre}" />{:else}<IconoVehiculo vehiculo={v} />{/if}
    <div class="nombre">
      <h1>{v.nombre}</h1>
      {#if detalle}<p class="suave">{detalle}</p>{/if}
    </div>
    {#if v.matricula}<span class="placa">{v.matricula}</span>{/if}
  </header>

  <div class="datos">
    <div class="tarjeta">
      <p class="suave">Kilómetros</p>
      {#if km === null}
        <p class="cifra">Sin apuntar</p>
      {:else}
        <p class="odometro" role="img" aria-label={c.distancia(km, v.unidad_distancia)}>
          {#each String(km).padStart(6, '0') as cifra, i (i)}<span>{cifra}</span>{/each}
          <small>{v.unidad_distancia}</small>
        </p>
      {/if}
    </div>
    {#if c.conConsumo(v)}
      <div class="tarjeta">
        <p class="suave">Consumo medio</p>
        {#each consumo?.medias ?? [] as m (m.unidad)}
          <p class="cifra">{c.decimal(m.por_100km)} <small>{c.unidadConsumo(m.unidad)}</small></p>
        {:else}
          <p class="cifra">Sin datos</p>
        {/each}
      </div>
    {/if}
    <div class="tarjeta">
      <p class="suave">Gasto en 12 meses</p>
      <p class="cifra">{c.importe(gastos[0]!.total, gastos[0]!.moneda)}</p>
      {#each gastos.slice(1) as g (g.moneda)}<p class="suave">y {c.importe(g.total, g.moneda)}</p>{/each}
    </div>
  </div>

  <div class={['medio', !c.conConsumo(v) && 'entero']}>
    <section class="tarjeta tabla">
      <div class="titulo"><h2>Mantenimientos</h2></div>
      {#if avisos.length}
        <table>
          <thead><tr><th>Qué</th><th>Queda</th><th>Toca</th><th>Se repite</th></tr></thead>
          <tbody>
            {#each avisos as aviso (aviso.id)}
              <tr>
                <td class="primero">
                  <div class="dibujo"><Pieza {aviso} hoy={sesion.hoy} lado={44} /><strong>{aviso.titulo}</strong></div>
                </td>
                <td class="segundo"><div class="inicial {aviso.estado}">{c.resta(aviso, sesion.hoy).texto}</div></td>
                <td class="suave">{c.cuandoToca(aviso)}</td>
                <td class="suave">{c.cadaCuanto(aviso)}</td>
              </tr>
            {/each}
          </tbody>
        </table>
        <p class="suave nota">Cada dibujo enseña lo que falta para la próxima vez, no el estado real de la pieza.</p>
      {:else}
        <p class="suave nada">Sin avisos. Añádelos desde la app del móvil.</p>
      {/if}
    </section>

    {#if c.conConsumo(v)}
      <div class="consumos">
        {#each consumo?.medias ?? [] as media (media.unidad)}
          {const tramos = $derived(consumo!.tramos.filter((t) => t.unidad === media.unidad).slice(-7))}
          {const ultimo = $derived(tramos.at(-1)!.por_100km)}
          {const maximo = $derived(Math.max(...tramos.map((t) => t.por_100km)))}
          <section class="cuadro">
            <h2>{media.unidad === 'l' ? 'Consumo de combustible' : 'Consumo eléctrico'}</h2>
            <div class="aguja">
              <Aguja {ultimo} media={media.por_100km} tope={c.topeAguja([ultimo, media.por_100km], media.unidad)} />
              <div>
                <p class="suave"><i class="ambar"></i>Último depósito</p>
                <p class="cifra">{c.decimal(ultimo)}</p>
                <p class="suave">{c.unidadConsumo(media.unidad)}</p>
                <p class="suave media"><i></i>Media {c.decimal(media.por_100km)}</p>
              </div>
            </div>
            <div class="depositos">
              <ol aria-label="Consumo de los últimos depósitos">
                {#each tramos as t (t.hasta)}
                  <li title={c.textoFecha(t.hasta_fecha)}>
                    {c.decimal(t.por_100km)}
                    <span style:height="{(t.por_100km / maximo) * 5}rem"></span>
                  </li>
                {/each}
              </ol>
              <p class="suave pie">{tramos.length === 1 ? 'Último depósito' : `Últimos ${tramos.length} depósitos`}</p>
            </div>
          </section>
        {:else}
          <section class="cuadro">
            <h2>Consumo</h2>
            <div class="aguja">
              <Aguja tope={12} />
              <p class="suave">Tras dos depósitos llenos verás aquí tu consumo.</p>
            </div>
          </section>
        {/each}
      </div>
    {/if}
  </div>

  <!-- Con la clave, el filtro y lo buscado no pasan de un vehículo a otro. -->
  {#key v.id}<Apuntes {registros} moneda={datos.cuenta.moneda} />{/key}
{:else}
  <p class="suave">Ese vehículo no existe o ya no tienes acceso.</p>
{/if}

<style>
  .cabecera { justify-content: flex-start; }
  .cabecera img { width: 8.5rem; height: 5.5rem; border-radius: 1rem; object-fit: cover; }
  .nombre { min-width: 0; margin-right: auto; }
  .datos { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 14rem), 1fr)); gap: 1.25rem; }
  .datos .tarjeta { padding: 0.9rem 1.25rem 1rem; }
  small { color: var(--suave); font-size: 0.9rem; font-weight: 400; letter-spacing: 0; }
  .odometro { display: flex; align-items: center; gap: 3px; margin-top: 0.2rem; font-size: 1.35rem; font-weight: 700; }
  .odometro span { width: 1.55rem; border-radius: 0.35rem; background: linear-gradient(#0a0a0b, #34363b 48%, #2a2c30 52%, #08080a); color: #f2f2f3; text-align: center; }
  .odometro small { margin-left: 0.4rem; }
  .medio { display: grid; grid-template-columns: minmax(0, 1fr) 24rem; align-items: start; gap: 1.25rem; margin: 1.25rem 0; }
  .entero { grid-template-columns: minmax(0, 1fr); }
  .nota { padding: 0.8rem 1.25rem 1rem; border-top: 1px solid var(--linea); }
  .nada { padding: 0.25rem 1.25rem 1.25rem; }
  .consumos { display: grid; gap: 1.25rem; }
  .aguja { display: grid; grid-template-columns: 1.2fr 1fr; align-items: center; gap: 1.25rem; margin-top: 0.75rem; }
  .aguja .cifra { font-size: 2.4rem; line-height: 1.1; }
  .media { margin-top: 0.4rem; }
  i { display: inline-block; width: 8px; height: 8px; margin-right: 0.4rem; border-radius: 50%; background: #fff; }
  .ambar { background: var(--acento); }
  ol { display: flex; align-items: end; gap: 0.35rem; margin: 1.25rem 0 0.4rem; padding: 0; color: var(--suave); font-size: 0.8rem; list-style: none; text-align: center; }
  li { flex: 1; min-width: 0; max-width: 2.5rem; margin: 0 auto; white-space: nowrap; }
  li span { display: block; margin-top: 0.25rem; border-radius: 4px 4px 0 0; background: #5b5f69; }
  li:last-child { color: var(--texto); font-weight: 600; }
  li:last-child span { background: var(--acento); }
  .pie { text-align: center; }
  @media (max-width: 80rem) { .medio { grid-template-columns: minmax(0, 1fr); } }
  /* A todo el ancho, la aguja y la gráfica van una al lado de la otra. */
  @media (min-width: 44rem) and (max-width: 80rem) {
    .cuadro { display: grid; grid-template-columns: 1fr 1fr; align-items: end; column-gap: 2rem; }
    .cuadro h2 { grid-column: 1 / -1; }
  }
  @media (max-width: 56rem) { .cabecera img { width: 5.5rem; height: 4rem; } }
</style>
