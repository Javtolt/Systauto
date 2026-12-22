<script lang="ts">
  // Lo que ya se ha importado en este vehículo, para poder deshacerlo.
  import { ErrorApi } from '../api.ts';
  import { textoFecha, hoyLocal } from '../calculos.ts';
  import { sesion } from '../sesion.svelte.ts';
  import { deshacer, listar, type Importacion } from './api.ts';

  let { vehiculo, alDeshacer }: { vehiculo: string; alDeshacer: () => void } = $props();

  let hechas = $state.raw<Importacion[]>([]);
  let confirmando = $state('');
  let ocupado = $state(false);
  let error = $state('');

  // Otra vez con cada recarga de los datos: tras importar, deshacer o borrar algo.
  $effect(() => {
    const token = sesion.token;
    if (!sesion.datos || !token) return;
    let vigente = true;
    listar(token, vehiculo).then(
      (l) => vigente && (hechas = l),
      // La sesión caducada y el servidor caído ya los cuenta la página.
      () => {}
    );
    return () => (vigente = false);
  });

  async function quitar(id: string) {
    ocupado = true;
    error = '';
    try {
      await sesion.guardar((token) => deshacer(token, id));
      alDeshacer();
      confirmando = '';
    } catch (e) {
      error = e instanceof ErrorApi ? e.message : 'Algo ha fallado. Recarga la página.';
    } finally {
      ocupado = false;
    }
  }

  const apuntes = (n: number) => `${n.toLocaleString('es-ES')} ${n === 1 ? 'apunte' : 'apuntes'}`;
</script>

{#if hechas.length}
  <section class="tarjeta">
    <div class="titulo"><h2>Importado antes</h2></div>
    {#if error}<p class="error" role="alert">{error}</p>{/if}
    <ul>
      {#each hechas as i (i.id)}
        <li>
          <div>
            <strong>{i.archivo ?? 'Sin nombre'}</strong>
            <p class="suave">{textoFecha(hoyLocal(new Date(i.creada_en)))} · {apuntes(i.registros)}</p>
          </div>
          {#if confirmando === i.id}
            <p>
              Se {i.registros === 1 ? 'borra' : 'borran'} {apuntes(i.registros)}{i.cambiados
                ? `, también ${i.cambiados === 1 ? 'el que has cambiado' : `los ${i.cambiados} que has cambiado`} después`
                : ''}.
            </p>
            <button class="boton" disabled={ocupado} onclick={() => (confirmando = '')}>Cancelar</button>
            <button class="boton peligro" disabled={ocupado} onclick={() => quitar(i.id)}>Sí, deshacer</button>
          {:else}
            <button class="boton" disabled={ocupado} onclick={() => (confirmando = i.id)}>Deshacer</button>
          {/if}
        </li>
      {/each}
    </ul>
  </section>
{/if}

<style>
  ul { margin: 0; padding: 0; list-style: none; }
  li { display: flex; flex-wrap: wrap; align-items: center; gap: 0.6rem; padding: 0.8rem 1.25rem; border-top: 1px solid var(--linea); }
  li div { flex: 1 1 14rem; min-width: 0; }
  .error { margin: 0 1.25rem 0.8rem; }
  .peligro { background: var(--vencido); color: var(--solida); }
</style>
