<script lang="ts">
  import Aguja from '#lib/Aguja.svelte';
  import * as c from '#lib/calculos.ts';
  import ConectarMovil from '#lib/ConectarMovil.svelte';
  import IconoVehiculo from '#lib/IconoVehiculo.svelte';
  import Pieza from '#lib/Pieza.svelte';
  import { sesion } from '#lib/sesion.svelte.ts';

  let conectando = $state(false);

  const datos = $derived(sesion.datos!);
  const urgentes = $derived(c.porUrgencia(datos.avisos, sesion.hoy));
  // El último elegido; la primera vez, el que tenga el aviso más urgente.
  const elegido = $derived(
    datos.vehiculos.find((v) => v.id === sesion.elegido) ??
      datos.vehiculos.find((v) => v.id === urgentes[0]?.vehiculo_id) ??
      datos.vehiculos[0]
  );
  const otros = $derived(datos.vehiculos.filter((v) => v !== elegido));
  const suyos = $derived(urgentes.filter((a) => a.vehiculo_id === elegido?.id));
  // Sin consumo, el más urgente ya va en grande.
  const enFila = $derived(elegido && c.conConsumo(elegido) ? suyos.slice(0, 3) : suyos.slice(1, 4));
  const km = $derived(elegido ? c.odometroActual(datos.registros[elegido.id] ?? [], elegido.unidad_distancia) : null);
  const media = $derived(elegido && datos.consumos[elegido.id]?.medias[0]);
  const ultimo = $derived(elegido && datos.consumos[elegido.id]?.tramos.findLast((t) => t.unidad === media?.unidad));
  const gastos = $derived(
    c.gastoDelMes(Object.values(datos.registros).flat(), datos.cuenta.moneda, sesion.hoy)
  );
</script>

{#if elegido}<div class="resplandor" style:--color={c.colorVehiculo(elegido.id)}></div>{/if}
<header class="cabecera">
  <h1>Garaje</h1>
  <div class="acciones">
    <button class="enlace" onclick={() => (conectando = true)}>Conectar un móvil</button>
    <button class="enlace" onclick={() => sesion.salir()}>Cerrar sesión</button>
  </div>
</header>
{#if conectando}<ConectarMovil alCerrar={() => (conectando = false)} />{/if}

{#if elegido}
  <div class="columnas">
    <a class="cuadro" href="#/vehiculos/{elegido.id}">
      <div class="linea">
        <h2>{elegido.nombre}</h2>
        {#if elegido.matricula}<span class="placa">{elegido.matricula}</span>{/if}
      </div>
      {#if c.conConsumo(elegido)}
        <div class="consumo">
          <Aguja
            ultimo={ultimo?.por_100km}
            media={media?.por_100km}
            tope={media && ultimo ? c.topeAguja([media.por_100km, ultimo.por_100km], media.unidad) : 12}
          />
          {#if media && ultimo}
            <div>
              <p class="suave">Último depósito</p>
              <p class="grande">{c.decimal(ultimo.por_100km)}</p>
              <p class="suave">{c.unidadConsumo(media.unidad)} <i class="punto"></i>media {c.decimal(media.por_100km)}</p>
            </div>
          {:else}
            <p class="suave">Tras dos depósitos llenos verás aquí tu consumo.</p>
          {/if}
        </div>
      {:else if suyos[0]}
        <div class="consumo">
          <div class="unica"><Pieza aviso={suyos[0]} hoy={sesion.hoy} lado={120} /></div>
          <div>
            <h2>{suyos[0].titulo}</h2>
            <span class={suyos[0].estado}>{c.resta(suyos[0], sesion.hoy).texto}</span>
          </div>
        </div>
      {/if}
      {#if !suyos.length || enFila.length}
        <div class="piezas">
          {#each enFila as aviso (aviso.id)}
            {const cual = $derived(c.pieza(aviso))}
            <div class="pieza">
              <Pieza {aviso} hoy={sesion.hoy} lado={38} />
              <div>
                <strong>{cual === 'otra' ? aviso.titulo : c.NOMBRE_PIEZA[cual]}</strong>
                <span class={aviso.estado}>{c.resta(aviso, sesion.hoy).texto.replace(/^en /, '')}</span>
              </div>
            </div>
          {:else}
            <p class="suave">Sin avisos. Añádelos desde la app del móvil.</p>
          {/each}
        </div>
      {/if}
      <div class="linea">
        {#if km === null}
          <span class="suave">Sin kilómetros apuntados</span>
        {:else}
          <span class="odometro" role="img" aria-label={c.distancia(km, elegido.unidad_distancia)}>
            {#each String(km).padStart(6, '0') as cifra, i (i)}<span>{cifra}</span>{/each}
            <small>{elegido.unidad_distancia}</small>
          </span>
        {/if}
        <span class="abrir">Abrir ›</span>
      </div>
    </a>

    <div class="lado">
      {#if otros.length}
        <section class="tarjeta">
          {#each otros as v (v.id)}
            {const lectura = $derived(c.odometroActual(datos.registros[v.id] ?? [], v.unidad_distancia))}
            {const aviso = $derived(urgentes.find((a) => a.vehiculo_id === v.id))}
            <button class="fila" onclick={() => sesion.elegir(v.id)}>
              <IconoVehiculo vehiculo={v} />
              <span class="crece">
                <strong>{v.nombre}</strong>
                {#if lectura !== null}<span class="suave">{c.distancia(lectura, v.unidad_distancia)}</span>{/if}
              </span>
              {#if aviso}
                <span class="derecha {aviso.estado}">{aviso.titulo}<br />{c.resta(aviso, sesion.hoy).texto}</span>
              {:else}
                <span class="suave">Sin avisos</span>
              {/if}
            </button>
          {/each}
        </section>
      {/if}
      <section class="tarjeta gasto">
        {#each gastos as g, i (g.moneda)}
          <div class="linea">
            <div>
              {#if i === 0}
                <strong>{c.nombreMes(sesion.hoy)}</strong>
                <p class="suave">todos los vehículos</p>
              {/if}
            </div>
            <p class="cifra">{c.importe(g.total, g.moneda)}</p>
          </div>
          {#if g.total > 0}
            {const partes = $derived([
              ['Mantenimiento', g.mantenimiento],
              ['Combustible', g.combustible],
              ['Otros', g.otros]
            ] as const)}
            <div class="barra">
              {#each partes as [nombre, centimos] (nombre)}
                {#if centimos}<span class={nombre} style:flex-grow={centimos}></span>{/if}
              {/each}
            </div>
            <div class="leyenda">
              {#each partes as [nombre, centimos] (nombre)}
                {#if centimos}<span class="suave"><i class={nombre}></i>{nombre} {c.importe(centimos, g.moneda)}</span>{/if}
              {/each}
            </div>
          {/if}
        {/each}
      </section>
    </div>
  </div>
{:else}
  <p class="suave">Todavía no hay vehículos. Añádelos desde la app del móvil.</p>
{/if}

<style>
  .acciones { display: flex; flex-wrap: wrap; justify-content: flex-end; gap: 0.3rem 1.25rem; }
  .lado { display: grid; align-content: start; gap: 1rem; }
  .cuadro { display: grid; grid-template-columns: minmax(0, 1fr); align-content: start; gap: 1.1rem; }
  .linea { display: flex; align-items: center; justify-content: space-between; gap: 1rem; }
  .linea h2 { margin: 0; font-size: 1.45rem; }
  .consumo { display: grid; grid-template-columns: 1fr 1fr; align-items: center; gap: 1.25rem; }
  .consumo h2 { margin: 0; }
  .unica { justify-self: center; }
  .punto { display: inline-block; width: 8px; height: 8px; margin: 0 0.3rem 0 0.4rem; border-radius: 50%; background: #fff; }
  .grande { font-size: 2.9rem; font-weight: 800; line-height: 1.05; letter-spacing: -0.03em; }
  .piezas { display: flex; flex-wrap: wrap; gap: 0.6rem; padding: 0.9rem 0; border-block: 1px solid var(--linea); }
  /* El ancho lo pide el plazo, que se lee siempre entero; lo que se corta es el título. */
  .pieza { display: flex; flex: 1 0 0; align-items: center; gap: 0.4rem; line-height: 1.3; white-space: nowrap; }
  .pieza div { flex: 1; }
  .pieza strong { display: block; width: 0; min-width: 100%; overflow: hidden; text-overflow: ellipsis; font-size: 0.85rem; }
  .pieza span { font-size: 0.85rem; }
  .odometro { display: flex; align-items: center; gap: 3px; font-size: 1.5rem; font-weight: 700; }
  .odometro span { width: 1.7rem; padding: 0.15rem 0; border-radius: 0.4rem; background: linear-gradient(#0a0a0b, #34363b 48%, #2a2c30 52%, #08080a); text-align: center; }
  .odometro small { margin-left: 0.4rem; color: var(--suave); font-size: 0.9rem; font-weight: 400; }
  .abrir { padding: 0.4rem 1rem; border-radius: 2rem; background: #3a3d45; font-weight: 600; white-space: nowrap; }
  button.fila { width: 100%; border-width: 0; background: none; color: inherit; font: inherit; text-align: left; cursor: pointer; }
  button.fila + button.fila { border-top: 1px solid var(--linea); }
  button.fila:hover { background: var(--encima); }
  .crece span { display: block; }
  .gasto { display: grid; gap: 0.7rem; padding: 1.1rem; }
  .barra { display: flex; gap: 3px; height: 8px; }
  .barra span { flex-basis: 4px; border-radius: 4px; }
  .leyenda { display: flex; flex-wrap: wrap; gap: 0.2rem 1rem; }
  .leyenda i { display: inline-block; width: 8px; height: 8px; margin-right: 0.35rem; border-radius: 50%; }
  .Mantenimiento { background: var(--acento); }
  .Combustible { background: #7c7f87; }
  .Otros { background: #4c7df0; }
</style>
