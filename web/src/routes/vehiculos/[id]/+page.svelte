<script lang="ts">
  import { page } from '$app/state';
  import * as c from '#lib/calculos.ts';
  import ListaAvisos from '#lib/ListaAvisos.svelte';
  import { sesion } from '#lib/sesion.svelte.ts';

  const datos = $derived(sesion.datos!);
  const v = $derived(datos.vehiculos.find((x) => x.id === page.params.id));
  const registros = $derived(v ? (datos.registros[v.id] ?? []) : []);
  const km = $derived(v ? c.odometroActual(registros, v.unidad_distancia) : null);
  const consumo = $derived(v ? datos.consumos[v.id] : undefined);
  const detalle = $derived(v ? c.detalleVehiculo(v) : null);
</script>

<p><a class="enlace" href="#/">‹ Vehículos</a></p>
{#if v}
  <header class="cabecera">
    <h1>
      <span class="punto" style:background={c.colorVehiculo(v.id)}></span>
      {v.nombre}
      {#if v.matricula}<span class="placa">{v.matricula}</span>{/if}
    </h1>
  </header>
  {#if detalle}<p class="suave">{detalle}</p>{/if}
  {#if v.foto_url}<img class="tarjeta" src={v.foto_url} alt="Foto de {v.nombre}" />{/if}

  <div class="columnas">
    <div>
      <h2>Resumen</h2>
      <section class="tarjeta">
        <div class="fila">
          <span class="crece">Cuentakilómetros</span>
          <strong>{km === null ? 'Sin apuntar' : c.distancia(km, v.unidad_distancia)}</strong>
        </div>
        {#each consumo?.medias ?? [] as media (media.unidad)}
          {const ultimo = $derived(consumo?.tramos.findLast((t) => t.unidad === media.unidad))}
          <div class="fila">
            <span class="crece">Consumo medio</span><strong>{c.consumo(media.por_100km, media.unidad)}</strong>
          </div>
          {#if ultimo}
            <div class="fila">
              <span class="crece">Último depósito</span><strong>{c.consumo(ultimo.por_100km, ultimo.unidad)}</strong>
            </div>
          {/if}
        {:else}
          <p class="suave vacio">El consumo sale tras dos depósitos llenos.</p>
        {/each}
      </section>
    </div>
    <div>
      <h2>Próximo</h2>
      <ListaAvisos avisos={datos.avisos.filter((a) => a.vehiculo_id === v.id)} hoy={sesion.hoy} />
    </div>
  </div>

  <h2>Apuntes</h2>
  <section class="tarjeta">
    {#each registros as r (r.id)}
      {const datosRegistro = $derived([
        c.textoFecha(r.fecha),
        r.titulo ? c.tipoRegistro(r.tipo) : null,
        r.proveedor,
        r.odometro === null ? null : c.distancia(r.odometro, r.unidad_distancia),
        r.cantidad_milesimas !== null && r.unidad_cantidad ? c.cantidad(r.cantidad_milesimas, r.unidad_cantidad) : null
      ].filter(Boolean))}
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
  h1 { display: flex; align-items: center; flex-wrap: wrap; gap: 0.6rem; }
  img { display: block; width: 100%; max-height: 20rem; margin-top: 1rem; object-fit: cover; }
  .notas { white-space: pre-line; }
</style>
