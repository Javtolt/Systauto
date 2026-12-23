<script lang="ts">
  // Añadir o cambiar algo del historial. Los campos cambian con el tipo, como en las apps.
  import { untrack } from 'svelte';
  import * as api from './api.ts';
  import * as c from './calculos.ts';
  import Campo from './Campo.svelte';
  import * as f from './formularios.ts';
  import Formulario from './Formulario.svelte';
  import type { Registro, Vehiculo } from './modelos.ts';
  import Opciones from './Opciones.svelte';
  import { sesion } from './sesion.svelte.ts';

  let { vehiculo, registro, alCerrar }: { vehiculo: Vehiculo; registro?: Registro; alCerrar: () => void } = $props();

  // Los datos pueden volver a cargarse con la ventana abierta: se edita lo que había al abrirla.
  const { v, antes } = untrack(() => ({ v: vehiculo, antes: registro }));
  const id = antes?.id ?? f.nuevoId();
  const unidades = f.unidadesRegistro(v, sesion.datos!.cuenta.moneda, antes);
  const ultimo = c.odometroActual(sesion.datos!.registros[v.id] ?? [], unidades.distancia);
  const tipos = f.TIPOS_REGISTRO.filter((t) => t !== 'repostaje' || c.conConsumo(v) || antes?.tipo === t);
  let campos = $state(f.camposRegistro(c.hoyLocal(), antes));
  const opcionesLleno: [boolean | 'no_se' | null, string][] = [[true, 'Sí, lleno'], [false, 'No']];
  if (antes?.tipo === 'repostaje' && antes.deposito_lleno === null) opcionesLleno.push(['no_se', 'No lo sé']);
  let errores = $state.raw<f.Errores>({});
  /** Lo que ya se ha mandado, por si se perdió la respuesta y hay que repetirlo. */
  const enviados: object[] = [];

  const repostaje = $derived(campos.tipo === 'repostaje');
  const lectura = $derived(campos.tipo === 'lectura');
  const gasto = $derived(campos.tipo === 'gasto');

  async function guardar(): Promise<boolean> {
    const { datos, errores: mal } = f.leerRegistro(campos, unidades);
    errores = mal ?? {};
    if (!datos) return false;
    const anteriores = [...enviados];
    enviados.push(datos);
    await sesion.guardar((token) =>
      antes ? api.cambiar(token, 'registros', id, datos) : api.crear(token, 'registros', id, datos, anteriores, v.id)
    );
    return true;
  }
</script>

<Formulario
  titulo={antes ? 'Editar apunte' : 'Añadir al historial'}
  subtitulo={v.nombre}
  {guardar}
  borrar={antes && {
    pregunta: `¿Borrar este apunte del ${c.textoFecha(antes.fecha)}? No se puede deshacer.`,
    hacer: () => sesion.guardar((token) => api.borrar(token, 'registros', id))
  }}
  {alCerrar}
>
  <Opciones nombre="Tipo" opciones={tipos.map((t) => [t, c.tipoRegistro(t)])} bind:valor={campos.tipo} />
  {#if !lectura && !repostaje}
    <Campo nombre={gasto ? 'Concepto' : 'Qué se ha hecho'} bind:valor={campos.titulo} error={errores.titulo} entero />
  {/if}
  <Campo nombre="Fecha" type="date" bind:valor={campos.fecha} error={errores.fecha} />
  <Campo
    nombre="Cuentakilómetros"
    unidad={unidades.distancia}
    bind:valor={campos.km}
    error={errores.km}
    ayuda={ultimo === null ? '' : `El más alto apuntado: ${c.distancia(ultimo, unidades.distancia)}`}
    inputmode="numeric"
  />
  {#if repostaje}
    <Campo nombre="Cantidad" unidad={c.unidadCantidad(unidades.cantidad)} bind:valor={campos.cantidad} error={errores.cantidad} inputmode="decimal" />
  {/if}
  {#if !lectura}
    <Campo nombre="Importe" unidad={unidades.moneda} bind:valor={campos.importe} error={errores.importe} inputmode="decimal" />
    <Campo
      nombre={repostaje ? 'Gasolinera' : gasto ? 'Dónde' : 'Taller'}
      bind:valor={campos.proveedor}
      error={errores.proveedor}
      entero={repostaje}
    />
  {/if}
  {#if repostaje}
    <Opciones nombre="¿Has llenado el depósito?" opciones={opcionesLleno} bind:valor={campos.lleno} error={errores.lleno} />
  {/if}
  <Campo nombre="Notas" bind:valor={campos.notas} error={errores.notas} lineas={3} entero />
</Formulario>
