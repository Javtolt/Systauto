<script lang="ts">
  import { page } from '$app/state';
  import Aguja from '#lib/Aguja.svelte';
  import Apuntes from '#lib/Apuntes.svelte';
  import * as c from '#lib/calculos.ts';
  import FormAviso from '#lib/FormAviso.svelte';
  import FormHecho from '#lib/FormHecho.svelte';
  import { seRepite } from '#lib/formularios.ts';
  import FormVehiculo from '#lib/FormVehiculo.svelte';
  import Gasto from '#lib/Gasto.svelte';
  import IconoVehiculo from '#lib/IconoVehiculo.svelte';
  import type { Aviso } from '#lib/modelos.ts';
  import Pieza from '#lib/Pieza.svelte';
  import { CLAVE_ELEGIDO, sesion } from '#lib/sesion.svelte.ts';

  const datos = $derived(sesion.datos!);
  const v = $derived(datos.vehiculos.find((x) => x.id === page.params.id));
  const registros = $derived(v ? (datos.registros[v.id] ?? []) : []);
  const km = $derived(v ? c.odometroActual(registros, v.unidad_distancia) : null);
  const consumo = $derived(v ? datos.consumos[v.id] : undefined);
  const todos = $derived(c.porUrgencia(datos.avisos, sesion.hoy));
  const avisos = $derived(todos.filter((a) => a.vehiculo_id === v?.id));
  // De los demás, solo lo que ya corre prisa.
  const ajenos = $derived(todos.filter((a) => a.vehiculo_id !== v?.id && a.estado !== 'al_dia'));
  const gastos = $derived(c.gastoDelAnio(registros, datos.cuenta.moneda, sesion.hoy).filter((g, i) => !i || g.total));
  const detalle = $derived(v ? c.detalleVehiculo(v) : null);

  const editable = $derived(v !== undefined && v.permiso !== 'lectura');
  let editandoVehiculo = $state(false);
  // Lo que se edita; `nuevo` si se añade.
  let editandoAviso = $state.raw<Aviso | 'nuevo' | null>(null);
  let hecho = $state.raw<Aviso | null>(null);

  $effect(() => {
    if (v) localStorage.setItem(CLAVE_ELEGIDO, v.id);
  });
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
    {#if editable}<button class="boton" onclick={() => (editandoVehiculo = true)}>Editar</button>{/if}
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

  <div class="medio">
    <section class="tarjeta tabla">
      <div class="titulo"><h2>Qué toca</h2>{#if editable}<button class="boton" onclick={() => (editandoAviso = 'nuevo')}>Añadir</button>{/if}</div>
      {#if avisos.length}
        <table>
          <thead><tr><th>Qué</th><th>Queda</th><th>Toca</th><th>Se repite</th>{#if editable}<th><span class="oculto">Hecho</span></th>{/if}</tr></thead>
          <tbody>
            {#each avisos as aviso (aviso.id)}
              <tr class={{ pulsable: editable }}>
                <td class="primero">
                  <div class="dibujo"><Pieza {aviso} hoy={sesion.hoy} lado={44} />
                    {#if editable}
                      <button class="enlace abrir" title="Editar" onclick={() => (editandoAviso = aviso)}><strong>{aviso.titulo}</strong></button>
                    {:else}
                      <strong>{aviso.titulo}</strong>
                    {/if}
                  </div>
                </td>
                <td class="segundo"><div class="inicial {aviso.estado}">{c.resta(aviso, sesion.hoy).texto}</div></td>
                <td class="suave">{c.cuandoToca(aviso)}</td>
                <td class="suave">{c.cadaCuanto(aviso)}</td>
                {#if editable}
                  <td class="numero">
                    {#if seRepite(aviso)}<button class="boton" aria-label="Marcar «{aviso.titulo}» como hecho" onclick={() => (hecho = aviso)}>Hecho</button>{/if}
                  </td>
                {/if}
              </tr>
            {/each}
          </tbody>
        </table>
      {:else}
        <p class="suave nada">Sin avisos. Añade la ITV, el seguro o el cambio de aceite y verás aquí cuánto queda.</p>
      {/if}
      {#if ajenos.length}
        <h3>En los otros vehículos</h3>
        <ul>
          {#each ajenos as aviso (aviso.id)}
            <li>
              <a href="#/vehiculos/{aviso.vehiculo_id}">
                <Pieza {aviso} hoy={sesion.hoy} lado={32} />
                <span class="cual">
                  <strong>{aviso.titulo}</strong>
                  <span class="suave">{datos.vehiculos.find((x) => x.id === aviso.vehiculo_id)?.nombre ?? ''}</span>
                </span>
                <span class="inicial plazo {aviso.estado}">{c.resta(aviso, sesion.hoy).texto}</span>
              </a>
            </li>
          {/each}
        </ul>
      {/if}
      {#if avisos.length || ajenos.length}
        <p class="suave nota">Cada dibujo enseña lo que falta para la próxima vez, no el estado real de la pieza.</p>
      {/if}
    </section>

    <div class="lado">
      {#if c.conConsumo(v)}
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
            <ol aria-label="Consumo de los últimos depósitos">
              {#each tramos as t (t.hasta)}
                <li title={c.textoFecha(t.hasta_fecha)}>
                  {c.decimal(t.por_100km)}
                  <span style:height="{(t.por_100km / maximo) * 5}rem"></span>
                </li>
              {/each}
            </ol>
            <p class="suave pie">{tramos.length === 1 ? 'Último depósito' : `Últimos ${tramos.length} depósitos`}</p>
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
      {/if}
      <Gasto registros={Object.values(datos.registros).flat()} moneda={datos.cuenta.moneda} hoy={sesion.hoy} />
    </div>
  </div>

  <!-- Con la clave, el filtro y lo buscado no pasan de un vehículo a otro. -->
  {#key v.id}<Apuntes vehiculo={v} {registros} moneda={datos.cuenta.moneda} />{/key}

  {#if editandoVehiculo}<FormVehiculo vehiculo={v} alCerrar={() => (editandoVehiculo = false)} />{/if}
  {#if editandoAviso}
    <FormAviso vehiculo={v} aviso={editandoAviso === 'nuevo' ? undefined : editandoAviso} alCerrar={() => (editandoAviso = null)} />
  {/if}
  {#if hecho}<FormHecho aviso={hecho} alCerrar={() => (hecho = null)} />{/if}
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
  .nota { padding: 0.8rem 1.25rem 1rem; border-top: 1px solid var(--linea); }
  .nada { padding: 0.25rem 1.25rem 1.25rem; }
  .lado { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 20rem), 1fr)); align-items: start; gap: 1.25rem; }
  h3 { margin: 0; padding: 1rem 1.25rem 0.5rem; border-top: 1px solid var(--linea); font-size: 0.95rem; }
  ul { margin: 0; padding: 0; list-style: none; }
  ul a { display: flex; align-items: center; gap: 0.85rem; padding: 0.55rem 1.25rem; color: inherit; text-decoration: none; }
  ul a:hover { background: var(--encima); }
  .cual { flex: 1; min-width: 0; }
  .cual .suave { margin-left: 0.5rem; }
  .plazo { display: inline-block; white-space: nowrap; }
  .aguja { display: grid; grid-template-columns: 1.2fr 1fr; align-items: center; gap: 1.25rem; margin-top: 0.75rem; }
  .aguja .cifra { font-size: 2.4rem; line-height: 1.1; }
  .media { margin-top: 0.4rem; }
  i { display: inline-block; width: 8px; height: 8px; margin-right: 0.4rem; border-radius: 50%; background: #fff; }
  .ambar { background: var(--acento); }
  ol { display: flex; align-items: end; gap: 0.35rem; margin: 1.25rem 0 0.4rem; padding: 0; color: var(--suave); font-size: 0.8rem; list-style: none; text-align: center; }
  ol li { flex: 1; min-width: 0; max-width: 2.5rem; margin: 0 auto; white-space: nowrap; }
  ol li span { display: block; margin-top: 0.25rem; border-radius: 4px 4px 0 0; background: #5b5f69; }
  ol li:last-child { color: var(--texto); font-weight: 600; }
  ol li:last-child span { background: var(--acento); }
  .pie { text-align: center; }
  @media (max-width: 80rem) { .medio { grid-template-columns: minmax(0, 1fr); } }
  @media (max-width: 56rem) { .cabecera { flex-wrap: wrap; } .nombre { flex: 1 1 10rem; } .cabecera img { width: 5.5rem; height: 4rem; } }
</style>
