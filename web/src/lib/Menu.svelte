<script lang="ts">
  // Menú fijo a la izquierda. En una ventana estrecha pasa arriba, con los vehículos en una tira.
  import { page } from '$app/state';
  import * as c from './calculos.ts';
  import ConectarMovil from './ConectarMovil.svelte';
  import FormVehiculo from './FormVehiculo.svelte';
  import IconoVehiculo from './IconoVehiculo.svelte';
  import { sesion } from './sesion.svelte.ts';

  let conectando = $state(false);
  let anadiendo = $state(false);
  const urgentes = $derived(
    c.porUrgencia(sesion.datos?.avisos ?? [], sesion.hoy).filter((a) => a.estado !== 'al_dia')
  );
</script>

<aside>
  <p class="marca">Systauto</p>
  <nav aria-label="Vehículos">
    {#each sesion.datos?.vehiculos ?? [] as v (v.id)}
      {const aviso = $derived(urgentes.find((a) => a.vehiculo_id === v.id))}
      <a href="#/vehiculos/{v.id}" aria-current={page.params.id === v.id ? 'page' : undefined}>
        <IconoVehiculo vehiculo={v} />
        <span class="texto">
          <strong>{v.nombre}</strong>
          {#if aviso}
            <span class="aviso inicial {aviso.estado}">{c.resta(aviso, sesion.hoy).texto} · {aviso.titulo}</span>
          {/if}
        </span>
      </a>
    {/each}
    {#if sesion.datos}
      <button class="nuevo" onclick={() => (anadiendo = true)}><span aria-hidden="true">+</span> Añadir vehículo</button>
    {/if}
  </nav>
  <div class="cuenta">
    {#if sesion.datos}<p class="suave correo">{sesion.datos.cuenta.email}</p>{/if}
    <button class="enlace" onclick={() => (conectando = true)}>Conectar un móvil</button>
    <button class="enlace" onclick={() => sesion.salir()}>Cerrar sesión</button>
  </div>
</aside>
{#if conectando}<ConectarMovil alCerrar={() => (conectando = false)} />{/if}
{#if anadiendo}<FormVehiculo alCerrar={() => (anadiendo = false)} />{/if}

<style>
  aside { position: sticky; top: 0; display: flex; flex-direction: column; height: 100vh; padding: 1.4rem 0.75rem 1rem; border-right: 1px solid var(--linea); background: var(--menu); }
  .marca { padding: 0 0.6rem 1.1rem; font-size: 1.25rem; font-weight: 800; letter-spacing: -0.02em; }
  nav { flex: 1; min-height: 0; overflow-y: auto; }
  nav a { display: flex; align-items: center; gap: 0.7rem; padding: 0.5rem 0.6rem; border-radius: 0.8rem; color: inherit; text-decoration: none; }
  .nuevo { display: flex; align-items: center; gap: 0.7rem; width: 100%; padding: 0.5rem 0.6rem; border: 0; border-radius: 0.8rem; background: none; color: var(--suave); font: inherit; font-size: 0.92rem; cursor: pointer; }
  .nuevo span { width: 2.75rem; font-size: 1.4rem; line-height: 1; text-align: center; }
  .nuevo:hover { background: var(--encima); }
  .nuevo:focus-visible { outline-offset: -2px; }
  nav a:hover { background: var(--encima); }
  nav a[aria-current] { background: var(--elegido); }
  nav a:focus-visible { outline-offset: -2px; }
  .texto { min-width: 0; line-height: 1.3; }
  .texto > * { display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
  .aviso { font-size: 0.82rem; }
  .cuenta { display: grid; justify-items: start; gap: 0.55rem; padding: 0.9rem 0.6rem 0; border-top: 1px solid var(--linea); font-size: 0.92rem; }
  .correo { max-width: 100%; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }

  @media (max-width: 56rem) {
    aside { position: static; display: grid; grid-template-columns: auto 1fr; align-items: center; height: auto; padding: 0.8rem 0 0; border-right: 0; border-bottom: 1px solid var(--linea); }
    .marca { padding: 0 1rem; }
    .cuenta { grid-row: 1; grid-column: 2; display: flex; justify-content: flex-end; gap: 1rem; padding: 0 1rem; border: 0; font-size: 0.88rem; }
    .correo { display: none; }
    nav { grid-column: 1 / -1; display: flex; gap: 0.25rem; padding: 0.6rem 0.75rem; overflow-x: auto; }
    nav a { flex: none; max-width: 15rem; }
    .nuevo { flex: none; width: auto; }
    .nuevo span { width: auto; }
  }
</style>
