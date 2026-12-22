<script lang="ts">
  // Añadir o cambiar un vehículo, con su foto. Solo el nombre es obligatorio.
  import { untrack } from 'svelte';
  import { goto } from '$app/navigation';
  import * as api from './api.ts';
  import { conConsumo } from './calculos.ts';
  import Campo from './Campo.svelte';
  import DibujoVehiculo from './DibujoVehiculo.svelte';
  import * as f from './formularios.ts';
  import Formulario from './Formulario.svelte';
  import type { Vehiculo } from './modelos.ts';
  import Opciones from './Opciones.svelte';
  import { sesion } from './sesion.svelte.ts';

  let { vehiculo, alCerrar }: { vehiculo?: Vehiculo; alCerrar: () => void } = $props();

  // Los datos pueden volver a cargarse con la ventana abierta: se edita lo que había al abrirla.
  const antes = untrack(() => vehiculo);
  const id = antes?.id ?? f.nuevoId();
  let campos = $state(f.camposVehiculo(antes));
  let errores = $state.raw<f.Errores>({});
  let foto = $state.raw<File | null>(null);
  let quitarFoto = $state(false);
  /** Lo que ya se ha mandado, por si se perdió la respuesta y hay que repetirlo. */
  const enviados: object[] = [];
  const nombreTipo = $props.id();

  async function guardar(): Promise<boolean> {
    const { datos, errores: mal } = f.leerVehiculo(campos, new Date().getFullYear());
    errores = mal ?? {};
    if (!datos) return false;
    const anteriores = [...enviados];
    enviados.push(datos);
    await sesion.guardar(async (token) => {
      if (antes) await api.cambiar(token, 'vehiculos', id, datos);
      else await api.crear(token, 'vehiculos', id, datos, anteriores);
      if (foto || quitarFoto) await api.ponerFoto(token, id, foto);
    });
    if (!antes) void goto(`#/vehiculos/${id}`);
    return true;
  }

  async function borrar(): Promise<void> {
    await sesion.guardar((token) => api.borrar(token, 'vehiculos', id));
    void goto('#/');
  }
</script>

<Formulario
  titulo={antes ? 'Editar vehículo' : 'Añadir vehículo'}
  subtitulo={antes?.nombre}
  {guardar}
  borrar={antes?.permiso === 'propietario'
    ? {
        pregunta: `¿Borrar «${antes.nombre}»? Se borran también su historial y sus avisos, para ti y para quien lo comparta contigo. No se puede deshacer.`,
        hacer: borrar
      }
    : undefined}
  {alCerrar}
>
  <Campo nombre="Nombre" bind:valor={campos.nombre} error={errores.nombre} placeholder="Coche de diario" entero />
  <fieldset>
    <legend>Tipo</legend>
    {#each f.TIPOS_VEHICULO as [tipo, nombre] (tipo)}
      <label>
        <input type="radio" name={nombreTipo} value={tipo} bind:group={campos.tipo} />
        <span class="ficha"><span class="dibujo"><DibujoVehiculo {tipo} /></span>{nombre}</span>
      </label>
    {/each}
  </fieldset>
  <Campo nombre="Marca" bind:valor={campos.marca} error={errores.marca} />
  <Campo nombre="Modelo" bind:valor={campos.modelo} error={errores.modelo} />
  <Campo nombre="Año" bind:valor={campos.anio} error={errores.anio} inputmode="numeric" />
  {#if conConsumo(campos)}
    <div class="campo">
      <label for="{nombreTipo}-combustible">Combustible</label>
      <select id="{nombreTipo}-combustible" bind:value={campos.combustible}>
        <option value="">Sin indicar</option>
        {#each f.COMBUSTIBLES as [clave, nombre] (clave)}<option value={clave}>{nombre}</option>{/each}
      </select>
    </div>
  {/if}
  <Campo nombre="Matrícula" bind:valor={campos.matricula} error={errores.matricula} />
  <Campo nombre="Bastidor" bind:valor={campos.bastidor} error={errores.bastidor} />
  <Opciones nombre="Distancias en" opciones={[['km', 'Kilómetros'], ['mi', 'Millas']]} bind:valor={campos.unidad} />
  <div class="campo todo">
    <label for="{nombreTipo}-foto">{antes?.foto_url ? 'Cambiar la foto' : 'Foto'}</label>
    <input
      id="{nombreTipo}-foto"
      type="file"
      accept="image/jpeg,image/png,image/webp"
      onchange={(e) => (foto = e.currentTarget.files?.[0] ?? null)}
    />
    {#if antes?.foto_url && !foto}
      <label class="quitar"><input type="checkbox" bind:checked={quitarFoto} /> Quitar la foto</label>
    {/if}
  </div>
</Formulario>

<style>
  fieldset { display: grid; grid-column: 1 / -1; grid-template-columns: repeat(auto-fit, minmax(4.7rem, 1fr)); gap: 0.5rem; min-width: 0; margin: 0; padding: 0; border: 0; }
  legend { padding: 0; margin-bottom: 0.3rem; font-size: 0.9rem; }
  fieldset label { position: relative; cursor: pointer; }
  fieldset input { position: absolute; opacity: 0; pointer-events: none; }
  .ficha { display: grid; justify-items: center; gap: 0.3rem; padding: 0.6rem 0.25rem; border-radius: 0.9rem; background: var(--encima); font-size: 0.85rem; }
  .dibujo { width: 2.6rem; }
  fieldset input:checked + .ficha { background: var(--texto); color: var(--texto-boton); font-weight: 600; }
  fieldset input:focus-visible + .ficha { outline: 2px solid var(--acento); outline-offset: 2px; }
  .campo { display: grid; gap: 0.3rem; min-width: 0; }
  .campo label { font-size: 0.9rem; }
  .campo select, .campo input[type='file'] { width: 100%; }
  .todo { grid-column: 1 / -1; }
  .quitar { display: flex; align-items: center; gap: 0.5rem; }
</style>
