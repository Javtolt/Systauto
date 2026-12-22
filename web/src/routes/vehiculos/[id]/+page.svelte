<script lang="ts">
  import { page } from '$app/state';
  import Aguja from '#lib/Aguja.svelte';
  import * as c from '#lib/calculos.ts';
  import Pieza from '#lib/Pieza.svelte';
  import { sesion } from '#lib/sesion.svelte.ts';

  const datos = $derived(sesion.datos!);
  const v = $derived(datos.vehiculos.find((x) => x.id === page.params.id));
  const registros = $derived(v ? (datos.registros[v.id] ?? []) : []);
  const km = $derived(v ? c.odometroActual(registros, v.unidad_distancia) : null);
  const consumo = $derived(v ? datos.consumos[v.id] : undefined);
  const avisos = $derived(c.porUrgencia(datos.avisos.filter((a) => a.vehiculo_id === v?.id), sesion.hoy));
  const detalle = $derived(
    v ? [km === null ? null : c.distancia(km, v.unidad_distancia), c.detalleVehiculo(v)].filter(Boolean).join(' · ') : ''
  );
</script>

{#if v}
  <div class="resplandor" style:--color={c.colorVehiculo(v.id)}></div>
{/if}
<p class="volver"><a href="#/">‹ Garaje</a></p>
{#if v}
  {#if v.foto_url}<img class="tarjeta" src={v.foto_url} alt="Foto de {v.nombre}" />{/if}
  <header class="cabecera">
    <div>
      <h1>{v.nombre}</h1>
      <p>{detalle}</p>
    </div>
    {#if v.matricula}<span class="placa">{v.matricula}</span>{/if}
  </header>

  <div class="columnas">
    {#if c.conConsumo(v)}
      <div class="lado">
        {#each consumo?.medias ?? [] as media (media.unidad)}
          {const tramos = $derived(consumo!.tramos.filter((t) => t.unidad === media.unidad).slice(-7))}
          {const ultimo = $derived(tramos.at(-1)!.por_100km)}
          {const maximo = $derived(Math.max(...tramos.map((t) => t.por_100km)))}
          <section class="cuadro">
            <h2>{media.unidad === 'l' ? 'Combustible' : 'Electricidad'}</h2>
            <div class="consumo">
              <div class="aguja">
                <Aguja {ultimo} media={media.por_100km} tope={c.topeAguja([ultimo, media.por_100km], media.unidad)} />
                <p><strong class="cifra">{c.decimal(ultimo)}</strong> <span class="suave">{c.unidadConsumo(media.unidad)}</span></p>
                <p class="suave">media {c.decimal(media.por_100km)}</p>
              </div>
              <div class="grafica">
                <ol>
                  {#each tramos as t (t.hasta)}
                    <li title={c.textoFecha(t.hasta_fecha)}>
                      {c.decimal(t.por_100km)}
                      <span style:height="{(t.por_100km / maximo) * 6}rem"></span>
                    </li>
                  {/each}
                </ol>
                <p class="suave">{tramos.length === 1 ? 'último depósito' : `últimos ${tramos.length} depósitos`}</p>
              </div>
            </div>
          </section>
        {:else}
          <section class="cuadro">
            <h2>Combustible</h2>
            <div class="consumo">
              <Aguja tope={12} />
              <p class="suave">Tras dos depósitos llenos verás aquí tu consumo.</p>
            </div>
          </section>
        {/each}
      </div>
    {/if}
    <div>
      <div class="rejilla">
        {#each avisos as aviso (aviso.id)}
          <section class="tarjeta aviso">
            <Pieza {aviso} hoy={sesion.hoy} lado={68} />
            <strong>{aviso.titulo}</strong>
            <span class={aviso.estado}>{c.resta(aviso, sesion.hoy).texto}</span>
          </section>
        {:else}
          <p class="suave">Sin avisos. Añádelos desde la app del móvil.</p>
        {/each}
      </div>
      {#if avisos.length}
        <p class="suave nota">Cada dibujo enseña lo que falta para la próxima vez, no el estado real de la pieza.</p>
      {/if}
    </div>
  </div>

  <h2>Apuntes</h2>
  <section class="tarjeta">
    {#each registros as r (r.id)}
      {const datosRegistro = $derived(
        [
          c.textoFecha(r.fecha),
          r.titulo ? c.tipoRegistro(r.tipo) : null,
          r.proveedor,
          r.odometro === null ? null : c.distancia(r.odometro, r.unidad_distancia),
          r.cantidad_milesimas !== null && r.unidad_cantidad ? c.cantidad(r.cantidad_milesimas, r.unidad_cantidad) : null
        ].filter(Boolean)
      )}
      <div class="fila">
        <div class="crece">
          <strong>{r.titulo ?? c.tipoRegistro(r.tipo)}</strong>
          <div class="suave">{datosRegistro.join(' · ')}</div>
          {#if r.notas}<div class="suave notas">{r.notas}</div>{/if}
        </div>
        {#if r.importe_centimos !== null && r.moneda}<strong>{c.importe(r.importe_centimos, r.moneda)}</strong>{/if}
      </div>
    {:else}
      <p class="suave vacio">Sin apuntes todavía.</p>
    {/each}
  </section>
{:else}
  <p class="suave">Ese vehículo no existe o ya no tienes acceso.</p>
{/if}

<style>
  .volver a { display: inline-block; padding: 0.4rem 0; color: inherit; font-weight: 600; text-decoration: none; }
  img { display: block; width: 100%; max-height: 18rem; margin-top: 0.5rem; object-fit: cover; }
  .lado { display: grid; align-content: start; gap: 1rem; }
  .cuadro h2 { margin: 0 0 0.9rem; }
  .consumo { display: grid; grid-template-columns: 1fr 1fr; align-items: end; gap: 1.25rem; }
  .aguja { text-align: center; }
  .grafica { text-align: center; }
  ol { display: flex; align-items: end; gap: 0.25rem; margin: 0 0 0.4rem; padding: 0; list-style: none; font-size: 0.7rem; color: var(--suave); }
  li { flex: 1; min-width: 0; max-width: 2.5rem; margin: 0 auto; white-space: nowrap; }
  li span { display: block; margin-top: 0.25rem; border-radius: 0.35rem; background: #5b5f69; }
  li:last-child { color: var(--texto); font-weight: 600; }
  li:last-child span { background: var(--acento); }
  .rejilla { display: grid; grid-template-columns: repeat(auto-fill, minmax(6.6rem, 1fr)); gap: 0.6rem; }
  .aviso { display: flex; flex-direction: column; align-items: center; gap: 0.15rem; padding: 0.9rem 0.4rem; text-align: center; font-size: 0.9rem; }
  .aviso strong { margin-top: 0.4rem; }
  .nota { margin-top: 0.6rem; }
  .notas { white-space: pre-line; }
</style>
