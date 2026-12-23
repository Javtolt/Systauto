<script lang="ts">
  // Todo lo apuntado de un vehículo, con filtro por tipo y buscador.
  import * as c from './calculos.ts';
  import FormRegistro from './FormRegistro.svelte';
  import type { Registro, Vehiculo } from './modelos.ts';

  let { vehiculo, registros, moneda }: { vehiculo: Vehiculo; registros: Registro[]; moneda: string } = $props();

  // Lo que se edita; `nuevo` si se añade.
  let editando = $state.raw<Registro | 'nuevo' | null>(null);
  const editable = $derived(vehiculo.permiso !== 'lectura');

  const POR_PAGINA = 50;
  let tipo = $state('');
  let texto = $state('');
  let ver = $state(POR_PAGINA);

  const tipos = $derived([...new Set(registros.map((r) => r.tipo))]);
  // Si el tipo elegido deja de existir al volver a cargar, se enseñan todos.
  const filtro = $derived(tipos.includes(tipo) ? tipo : '');
  const vistos = $derived(c.buscar(registros, texto).filter((r) => !filtro || r.tipo === filtro));
  const total = $derived(
    c.gasto(vistos, moneda).filter((g) => g.total).map((g) => c.importe(g.total, g.moneda)).join(' y ')
  );
</script>

<section class="tarjeta tabla">
  <div class="titulo">
    <h2>Historial</h2>
    {#if registros.length}
      <div class="filtros" role="group" aria-label="Tipo de apunte">
        {#each ['', ...tipos] as t (t)}
          <button aria-pressed={filtro === t} onclick={() => ((tipo = t), (ver = POR_PAGINA))}>
            {t ? c.tipoRegistro(t) : 'Todo'}
          </button>
        {/each}
      </div>
      <input type="search" placeholder="Buscar" aria-label="Buscar en el historial" bind:value={texto} oninput={() => (ver = POR_PAGINA)} />
    {/if}
    {#if editable}<a class="boton" href="#/vehiculos/{vehiculo.id}/importar">Importar</a>{/if}
    {#if editable}<button class="boton" onclick={() => (editando = 'nuevo')}>Añadir</button>{/if}
  </div>
  {#if vistos.length}
    <table>
      <thead>
        <tr>
          <th>Fecha</th><th>Qué</th><th>Tipo</th><th>Dónde</th>
          <th class="numero">Kilómetros</th><th class="numero">Cantidad</th><th class="numero">Importe</th>
        </tr>
      </thead>
      <tbody>
        {#each vistos.slice(0, ver) as r (r.id)}
          <tr class={{ pulsable: editable }}>
            <td class="fecha">{c.textoFecha(r.fecha)}</td>
            <td class="primero">
              {#if editable}
                <button class="enlace abrir" title="Editar" onclick={() => (editando = r)}><strong>{r.titulo ?? c.tipoRegistro(r.tipo)}</strong></button>
              {:else}
                <strong>{r.titulo ?? c.tipoRegistro(r.tipo)}</strong>
              {/if}
              {#if r.notas}<div class="suave notas">{r.notas}</div>{/if}
            </td>
            <td>{r.titulo ? c.tipoRegistro(r.tipo) : ''}</td>
            <td>{r.proveedor ?? ''}</td>
            <td class="numero">{r.odometro === null ? '' : c.distancia(r.odometro, r.unidad_distancia)}</td>
            <td class="numero">{r.cantidad_milesimas !== null && r.unidad_cantidad ? c.cantidad(r.cantidad_milesimas, r.unidad_cantidad) : ''}</td>
            <td class="numero segundo"><strong>{r.importe_centimos !== null && r.moneda ? c.importe(r.importe_centimos, r.moneda) : ''}</strong></td>
          </tr>
        {/each}
      </tbody>
    </table>
    <div class="pie">
      <span class="suave">{vistos.length} {vistos.length === 1 ? 'apunte' : 'apuntes'}{total && ` · ${total}`}</span>
      {#if vistos.length > ver}<button class="enlace" onclick={() => (ver += POR_PAGINA)}>Ver más</button>{/if}
    </div>
  {:else}
    <p class="suave nada">{registros.length ? 'Nada coincide con lo que buscas.' : 'Sin apuntes todavía: revisiones, averías, repostajes y otros gastos.'}</p>
  {/if}
</section>
{#if editando}
  <FormRegistro {vehiculo} registro={editando === 'nuevo' ? undefined : editando} alCerrar={() => (editando = null)} />
{/if}

<style>
  a.boton { text-decoration: none; }
  h2 { margin-right: auto; }
  .filtros { display: flex; flex-wrap: wrap; gap: 0.15rem; padding: 0.2rem; border-radius: 0.8rem; background: var(--encima); }
  .filtros button { padding: 0.3rem 0.75rem; border: 0; border-radius: 0.65rem; background: none; color: inherit; font: inherit; font-size: 0.9rem; cursor: pointer; }
  .filtros button[aria-pressed='true'] { background: var(--elegido); font-weight: 600; }
  input { width: 13rem; padding: 0.4rem 0.8rem; font-size: 0.95rem; }
  .fecha { white-space: nowrap; }
  .notas { white-space: pre-line; }
  .pie { display: flex; justify-content: space-between; gap: 1rem; padding: 0.8rem 1.25rem 1rem; border-top: 1px solid var(--linea); }
  .nada { padding: 0.25rem 1.25rem 1.25rem; }
  @container (max-width: 36rem) { input { width: 100%; } }
</style>
