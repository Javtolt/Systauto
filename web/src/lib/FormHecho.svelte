<script lang="ts">
  // «Hecho»: cuándo y con cuántos km. El servidor calcula el siguiente con la repetición del aviso.
  import { untrack } from 'svelte';
  import * as api from './api.ts';
  import { hoyLocal } from './calculos.ts';
  import Campo from './Campo.svelte';
  import * as f from './formularios.ts';
  import Formulario from './Formulario.svelte';
  import type { Aviso } from './modelos.ts';
  import { sesion } from './sesion.svelte.ts';

  let { aviso, alCerrar }: { aviso: Aviso; alCerrar: () => void } = $props();

  const a = untrack(() => aviso);
  let campos = $state({ fecha: hoyLocal(), km: a.odometro_actual?.toString() ?? '' });
  let errores = $state.raw<f.Errores>({});

  async function guardar(): Promise<boolean> {
    const { datos, errores: mal } = f.leerHecho(campos, a);
    errores = mal ?? {};
    if (!datos) return false;
    await sesion.guardar((token) => api.marcarHecho(token, a.id, datos));
    return true;
  }
</script>

<Formulario titulo="Marcar como hecho" subtitulo={a.titulo} boton="Hecho" {guardar} {alCerrar}>
  <Campo nombre="Hecho el" type="date" bind:valor={campos.fecha} error={errores.fecha} />
  <Campo nombre="Cuentakilómetros" unidad={a.unidad_distancia} bind:valor={campos.km} error={errores.km} inputmode="numeric" />
  <p class="suave">El siguiente se calcula desde esta vez. El coste no se apunta aquí: añádelo en «Historial».</p>
</Formulario>

<style>
  p { grid-column: 1 / -1; }
</style>
