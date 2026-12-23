<script lang="ts">
  // Añadir o cambiar un aviso: qué toca, cuándo y cada cuánto se repite.
  import { untrack } from 'svelte';
  import * as api from './api.ts';
  import Campo from './Campo.svelte';
  import * as f from './formularios.ts';
  import Formulario from './Formulario.svelte';
  import type { Aviso, Vehiculo } from './modelos.ts';
  import Opciones from './Opciones.svelte';
  import { sesion } from './sesion.svelte.ts';

  let { vehiculo, aviso, alCerrar }: { vehiculo: Vehiculo; aviso?: Aviso; alCerrar: () => void } = $props();

  // Los datos pueden volver a cargarse con la ventana abierta: se edita lo que había al abrirla.
  const { v, antes } = untrack(() => ({ v: vehiculo, antes: aviso }));
  const id = antes?.id ?? f.nuevoId();
  const unidad = antes?.unidad_distancia ?? v.unidad_distancia;
  let campos = $state(f.camposAviso(antes));
  let errores = $state.raw<f.Errores>({});
  /** Lo que ya se ha mandado, por si se perdió la respuesta y hay que repetirlo. */
  const enviados: object[] = [];

  const propio = $derived(campos.tipo === 'mantenimiento' || campos.tipo === 'otro');

  async function guardar(): Promise<boolean> {
    const { datos, errores: mal } = f.leerAviso(campos, unidad, antes);
    errores = mal ?? {};
    if (!datos) return false;
    const anteriores = [...enviados];
    enviados.push(datos);
    await sesion.guardar((token) =>
      antes ? api.cambiar(token, 'avisos', id, datos) : api.crear(token, 'avisos', id, datos, anteriores, v.id)
    );
    return true;
  }
</script>

<Formulario
  titulo={antes ? 'Editar aviso' : 'Añadir aviso'}
  subtitulo={v.nombre}
  {guardar}
  borrar={antes && {
    pregunta: `¿Borrar el aviso «${antes.titulo}»? No se puede deshacer.`,
    hacer: () => sesion.guardar((token) => api.borrar(token, 'avisos', id))
  }}
  {alCerrar}
>
  <Opciones nombre="Tipo" opciones={f.TIPOS_AVISO} bind:valor={campos.tipo} />
  <Campo nombre={propio ? 'Qué toca' : 'Título (opcional)'} bind:valor={campos.titulo} error={errores.titulo} entero />
  <h3>Cuándo toca <span class="suave">Una fecha, una distancia o lo que llegue antes.</span></h3>
  <Campo nombre="El día" type="date" bind:valor={campos.fecha} error={errores.fecha} />
  <Campo nombre="A los" {unidad} bind:valor={campos.km} error={errores.km} inputmode="numeric" />
  <h3>
    Se repite
    <span class="suave">
      {campos.tipo === 'itv' ? 'La ITV cambia de plazo con la edad del vehículo: mejor cambia la fecha a mano.' : 'Déjalo vacío si es una sola vez.'}
    </span>
  </h3>
  <Campo nombre="Cada" unidad="meses" bind:valor={campos.meses} error={errores.meses} inputmode="numeric" />
  <Campo nombre="Cada" {unidad} bind:valor={campos.cadaKm} error={errores.cadaKm} inputmode="numeric" />
  <Campo nombre="Avisar antes" unidad="días" bind:valor={campos.dias} error={errores.dias} inputmode="numeric" />
  <Campo nombre="Notas" bind:valor={campos.notas} error={errores.notas} lineas={2} entero />
</Formulario>

<style>
  h3 { grid-column: 1 / -1; margin: 0.4rem 0 -0.4rem; font-size: 1rem; }
  h3 span { font-weight: 400; }
</style>
