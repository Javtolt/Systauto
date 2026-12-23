<script lang="ts">
  // Traer el historial de un Excel, un CSV o LubeLogger: se elige el archivo, se revisa qué se ha entendido y se importa.
  import { ErrorApi } from '../api.ts';
  import * as c from '../calculos.ts';
  import { nuevoId } from '../formularios.ts';
  import type { Unidad, Vehiculo } from '../modelos.ts';
  import { sesion } from '../sesion.svelte.ts';
  import { importar, MAX_FILAS } from './api.ts';
  import { ErrorArchivo, leerArchivo, type Fila, type Libro } from './archivo.ts';
  import * as f from './filas.ts';
  import Hechas from './Hechas.svelte';
  import Selector from './Selector.svelte';

  let { vehiculo }: { vehiculo: Vehiculo } = $props();

  const POR_PAGINA = 50;
  const datos = $derived(sesion.datos!);

  let archivo = $state('');
  let hojas = $state.raw<Libro['hojas']>([]);
  let contenido = $state.raw<Fila[] | null>(null);
  let nHoja = $state('0');
  let nCabecera = $state('0');
  let destinos = $state<f.Destino[]>([]);
  let pestana = $state<ReturnType<typeof f.pestanaLubeLogger>>(null);

  let orden = $state<f.OrdenFecha | ''>('dia');
  let tipo = $state<f.Tipo | ''>('gasto');
  let distancia = $state<Unidad | ''>('km');
  let cantidad = $state<f.UnidadCantidad | ''>('l');
  let moneda = $state('EUR');
  /** Qué es «1.234» en los importes y en las cantidades, cuando la columna no lo aclara. */
  let tresCifras = $state<Record<'importe' | 'cantidad', 'miles' | 'decimales' | ''>>({ importe: '', cantidad: '' });
  let lleno = $state<'si' | 'no' | 'no_se' | ''>('no_se');
  let cual = $state('');

  /** Filas marcadas o desmarcadas a mano; las demás, según estuvieran ya apuntadas o no. */
  let aMano = $state<Record<number, boolean>>({});
  let vista = $state<'todas' | 'nuevas' | 'repetidas' | 'fallos'>('todas');
  let ver = $state(POR_PAGINA);
  let ocupado = $state(false);
  let error = $state('');
  let hecho = $state('');
  /**
   * Un envío que falló sin que se sepa si el servidor lo guardó. Hasta saberlo solo se puede repetir tal cual, con el
   * mismo id: otra selección, con otro id, duplicaría lo que sí entró.
   */
  let pendiente = $state.raw<{ id: string; registros: f.Nuevo[] } | null>(null);

  const cabecera = $derived(contenido?.[Number(nCabecera)]?.celdas ?? []);
  const filas = $derived(contenido?.slice(Number(nCabecera) + 1) ?? []);
  // Una celda de más a la derecha, sin nombre, también es una columna.
  const columnas = $derived(
    destinos
      .map((_, i) => ({ i, nombre: String(cabecera[i] ?? ''), ejemplo: filas.find((x) => x.celdas[i] != null)?.celdas[i] ?? null }))
      .filter((x) => x.nombre || x.ejemplo !== null)
  );
  const vehiculos = $derived(f.vehiculosDe(filas, destinos));
  /** Las de Excel y las que empiezan por el año no dejan duda. */
  const fechas = $derived(f.columna(filas, destinos, 'fecha'));
  const fechasEscritas = $derived(fechas.some((x) => typeof x === 'string' && /^\d{1,2}\D/.test(x)));
  const mezcladas = $derived(f.ordenDeFechas(fechas) === 'mezcla');
  const dudosas = $derived({
    importe: f.cifraDudosa(f.columna(filas, destinos, 'importe')),
    cantidad: f.cifraDudosa(f.columna(filas, destinos, 'cantidad'))
  });
  const hay = (d: f.Destino) => destinos.includes(d);

  const falta = $derived(
    !hay('fecha') ? 'Elige qué columna lleva la fecha.'
    : !orden ? 'Elige cómo están escritas las fechas.'
    : dudosas.importe && !tresCifras.importe ? 'Elige cómo se leen los importes.'
    : dudosas.cantidad && !tresCifras.cantidad ? 'Elige cómo se leen las cantidades.'
    : !tipo ? 'Elige de qué pestaña de LubeLogger es.'
    : vehiculos.length > 1 && !cual ? 'Elige qué vehículo del archivo es este.'
    : ''
  );
  const leidas = $derived.by(() => {
    if (falta || !orden || !tipo || !distancia || !cantidad) return [];
    const convertidas = f.convertirFilas(filas, cabecera, {
      destinos, orden, tipo, moneda,
      adivinarTipo: !pestana,
      unidadDistancia: distancia,
      unidadCantidad: cantidad,
      lleno: lleno === 'si' ? true : lleno === 'no' ? false : null,
      vehiculo: vehiculos.length > 1 ? cual : null,
      ceroEsSinKm: pestana !== null,
      desde1904: hojas[Number(nHoja)]?.desde1904 ?? false,
      // Con dudas no se llega aquí sin haber elegido.
      tresCifras: { importe: tresCifras.importe || 'miles', cantidad: tresCifras.cantidad || 'decimales' }
    });
    return f.marcarRepetidas(convertidas, datos.registros[vehiculo.id] ?? []);
  });
  const avisos = $derived(f.avisosDe(leidas, sesion.hoy));
  const grupos = $derived({
    todas: leidas,
    nuevas: leidas.filter((l) => l.registro && !l.repetida),
    repetidas: leidas.filter((l) => l.repetida),
    fallos: leidas.filter((l) => !l.registro)
  });
  const vistas = $derived(grupos[vista]);
  const entra = (l: f.Leida) => l.registro !== null && (aMano[l.n] ?? !l.repetida);
  const elegidas = $derived(leidas.filter(entra));
  const repostajes = $derived(leidas.some((l) => l.registro?.tipo === 'repostaje'));

  const MONEDAS = ['EUR', 'USD', 'GBP', 'CHF', 'MXN', 'ARS', 'CLP', 'COP', 'PEN'];
  const monedas = $derived([...new Set([datos.cuenta.moneda, ...MONEDAS])].map((m): [string, string] => [m, m]));

  async function abrir(e: Event & { currentTarget: HTMLInputElement }) {
    const elegido = e.currentTarget.files?.[0];
    // Para poder elegir otra vez el mismo, ya corregido.
    e.currentTarget.value = '';
    if (!elegido) return;
    olvidar();
    hecho = '';
    ocupado = true;
    try {
      // Lo repetido se busca en lo que hay ahora, no en lo que había al abrir la página.
      const [leido] = await Promise.all([leerArchivo(elegido), sesion.cargar()]);
      hojas = leido.hojas;
      archivo = elegido.name;
      nHoja = String(leido.n);
      empezar(leido.filas);
    } catch (x) {
      olvidar();
      error = x instanceof ErrorArchivo ? x.message : 'Ese archivo no se puede leer.';
    } finally {
      ocupado = false;
    }
  }

  function olvidar() {
    hojas = [];
    contenido = null;
    pendiente = null;
    archivo = '';
    error = '';
  }

  async function alElegirHoja(n: string) {
    nHoja = n;
    ocupado = true;
    try {
      const leidas = await hojas[Number(n)]!.leer();
      if (nHoja === n) empezar(leidas);
    } catch (x) {
      olvidar();
      error = x instanceof ErrorArchivo ? x.message : 'Ese archivo no se puede leer.';
    } finally {
      ocupado = false;
    }
  }

  function empezar(leidas: Fila[]) {
    contenido = leidas;
    nCabecera = String(f.buscarCabecera(leidas));
    alElegirCabecera();
  }

  /** Con otra cabecera, todo lo que se había supuesto o elegido ya no vale. */
  function alElegirCabecera() {
    error = '';
    try {
      pestana = f.pestanaLubeLogger(cabecera);
    } catch (x) {
      const mensaje = x instanceof ErrorArchivo ? x.message : 'Ese archivo no se puede leer.';
      olvidar();
      error = mensaje;
      return;
    }
    const ancho = Math.max(cabecera.length, ...filas.slice(0, 200).map((x) => x.celdas.length));
    destinos = f.reconocer(Array.from({ length: ancho }, (_, i) => cabecera[i] ?? null));
    aMano = {};
    vista = 'todas';
    ver = POR_PAGINA;
    cual = '';
    lleno = 'no_se';
    tipo = pestana === 'trabajos' ? '' : pestana === 'repostajes' ? 'repostaje' : pestana === 'km' ? 'lectura' : 'gasto';
    suponer();
  }

  /** Lo que dicen los propios datos sobre cómo están escritos. */
  function suponer(solo?: f.Destino) {
    const toca = (d: f.Destino) => !solo || solo === d;
    const nombre = (d: f.Destino) => String(cabecera[destinos.indexOf(d)] ?? '').toLowerCase();
    if (toca('fecha')) {
      const o = f.ordenDeFechas(f.columna(filas, destinos, 'fecha'));
      orden = o === 'duda' || o === 'mezcla' ? '' : o;
    }
    if (toca('odometro')) {
      distancia = /\b(mi|millas|miles)\b/.test(nombre('odometro')) ? 'mi' : /km|kil/.test(nombre('odometro')) ? 'km'
        : vehiculo.unidad_distancia;
    }
    if (toca('cantidad')) {
      tresCifras.cantidad = '';
      cantidad = /kwh/.test(nombre('cantidad')) || vehiculo.combustible === 'electrico' ? 'kwh' : /gal/.test(nombre('cantidad')) ? 'gal_us' : 'l';
    }
    if (toca('importe')) {
      tresCifras.importe = '';
      moneda = f.monedaDeColumna(f.columna(filas, destinos, 'importe'), datos.cuenta.moneda) ?? datos.cuenta.moneda;
    }
  }

  /** Cada dato sale de una sola columna: la que lo tuviera pasa a las notas. */
  function alElegirDestino(i: number, d: f.Destino) {
    if (d !== 'a_notas' && d !== 'nada') destinos = destinos.map((x) => (x === d ? 'a_notas' : x));
    destinos[i] = d;
    suponer(d);
    if (d === 'vehiculo') cual = '';
  }

  async function enviar() {
    const reintento = pendiente !== null;
    const envio = pendiente ?? { id: nuevoId(), registros: elegidas.map((l) => l.registro!) };
    const cuantos = envio.registros.length;
    ocupado = true;
    error = '';
    try {
      await sesion.guardar((token) => importar(token, vehiculo.id, envio.id, archivo, envio.registros));
      hecho = `${cuantos === 1 ? 'Importado 1 apunte' : `Importados ${numero(cuantos)} apuntes`} de «${archivo}».`;
      olvidar();
      scrollTo({ top: 0 });
    } catch (x) {
      // Un rechazo (4xx) es seguro: no se guardó. Un 401 no dice nada del intento anterior.
      const rechazado = x instanceof ErrorApi && x.estado >= 400 && x.estado < 500 && !(reintento && x.estado === 401);
      pendiente = rechazado ? null : envio;
      error = x instanceof ErrorApi ? x.message : 'Algo ha fallado.';
    } finally {
      ocupado = false;
    }
  }

  const numero = (n: number) => n.toLocaleString('es-ES', { useGrouping: 'always' });
  const recorte = (celda: string | number | null) => {
    const t = typeof celda === 'number' ? celda.toLocaleString('es-ES', { useGrouping: false }) : (celda ?? '');
    return t.length > 60 ? `${t.slice(0, 60)}…` : t;
  };
  const NOMBRE_PESTANA = { repostajes: 'los repostajes', trabajos: 'los trabajos', km: 'los kilómetros', impuestos: 'los impuestos', suministros: 'los suministros' };
</script>

<div class="resplandor" style:--color={c.colorVehiculo(vehiculo.id)}></div>
<header>
  <a href="#/vehiculos/{vehiculo.id}">‹ {vehiculo.nombre}</a>
  <h1>Importar historial</h1>
</header>

{#if hecho}
  <section class="tarjeta hecho" role="status">
    <strong>{hecho}</strong>
    <a class="boton" href="#/vehiculos/{vehiculo.id}">Ver el historial</a>
  </section>
{/if}

<section class="tarjeta elegir">
  <div>
    <h2>{archivo || (hecho ? 'Otro archivo' : 'Elige el archivo')}</h2>
    {#if archivo && pestana}
      <p class="suave">Parece una exportación de LubeLogger con {NOMBRE_PESTANA[pestana]}.</p>
    {:else if !archivo}
      <p class="suave">Un Excel (.xlsx) o un CSV, con una fila por gasto, repostaje o trabajo. Antes de guardar nada verás qué se ha entendido.</p>
      <p class="suave">Desde LubeLogger: abre el vehículo y exporta a CSV cada pestaña. Aquí se importan una a una. Los recordatorios no se pueden exportar.</p>
    {/if}
  </div>
  <label class={['boton', { ocupado: ocupado || pendiente !== null }]}>
    {archivo ? 'Cambiar' : 'Elegir archivo'}
    <input class="oculto" type="file" accept=".xlsx,.csv,.tsv,.txt" disabled={ocupado || pendiente !== null} onchange={abrir} />
  </label>
</section>
{#if error && !archivo}<p class="error" role="alert">{error}</p>{/if}

{#if pendiente}
  <section class="tarjeta duda">
    <h2>No se sabe si se ha guardado</h2>
    <p class="pronto" role="alert">{error}</p>
    <p class="suave">Vuelve a intentarlo antes de salir de aquí. Si los apuntes ya habían entrado, no se duplican.</p>
    <button class="principal" disabled={ocupado} onclick={enviar}>{ocupado ? 'Importando…' : 'Reintentar'}</button>
  </section>
{:else if contenido}
  <section class="tarjeta tabla">
    <div class="titulo"><h2>Qué es cada columna</h2></div>
    {#if hojas.length > 1 || !pestana}
      <div class="opciones">
        {#if hojas.length > 1}
          <Selector nombre="Hoja" opciones={hojas.map((h, i) => [String(i), h.nombre])} bind:valor={() => nHoja, (x) => void alElegirHoja(x)} />
        {/if}
        <Selector
          nombre="Fila con los nombres"
          opciones={contenido.slice(0, 20).map((x, i) => [String(i), `${x.n}: ${recorte(x.celdas.filter((y) => y !== null).join(', '))}`])}
          bind:valor={() => nCabecera, (x) => ((nCabecera = x), alElegirCabecera())}
        />
      </div>
    {/if}
    <table class="columnas">
      <thead><tr><th>Columna</th><th>Ejemplo</th><th>Se guarda como</th></tr></thead>
      <tbody>
        {#each columnas as { i, nombre, ejemplo } (i)}
          <tr>
            <td class="primero"><strong>{nombre || `Columna ${i + 1}`}</strong></td>
            <td>{recorte(ejemplo)}</td>
            <td class="segundo">
              <select
                aria-label="Se guarda como, {nombre || `columna ${i + 1}`}"
                value={destinos[i]}
                onchange={(e) => alElegirDestino(i, e.currentTarget.value as f.Destino)}
              >
                {#each f.DESTINOS as [clave, texto] (clave)}<option value={clave}>{texto}</option>{/each}
              </select>
            </td>
          </tr>
        {/each}
      </tbody>
    </table>
    <div class="opciones ultimas">
      {#if vehiculos.length > 1}
        <Selector
          nombre="{vehiculo.nombre} en el archivo es"
          opciones={vehiculos.map((x) => [x, x])}
          bind:valor={cual}
          falta={!cual}
          ayuda="El archivo trae varios vehículos. Solo se importan las filas de este."
        />
      {/if}
      {#if fechasEscritas}
        <Selector
          nombre="Fechas"
          opciones={[['dia', 'Día/mes/año'], ['mes', 'Mes/día/año'], ...(mezcladas ? [['mezcla', 'Mezcladas: solo las claras'] as ['mezcla', string]] : [])]}
          bind:valor={orden}
          falta={!orden}
          ayuda={mezcladas ? 'Hay fechas escritas de las dos maneras. Revísalas.' : orden ? '' : 'Ninguna fecha aclara si va antes el día o el mes.'}
        />
      {/if}
      {#each [['importe', 'los importes'], ['cantidad', 'las cantidades']] as const as [d, cuales] (d)}
        {const cifra = $derived(dudosas[d])}
        {#if cifra}
          <Selector
            nombre="«{cifra}» en {cuales} es"
            opciones={[['miles', cifra.replace(/[.,]/, '')], ['decimales', `${cifra.replace(/[.,]/, ',')} (con decimales)`]]}
            bind:valor={tresCifras[d]}
            falta={!tresCifras[d]}
            ayuda={tresCifras[d] ? '' : 'Nada en la columna aclara si el signo separa miles o decimales.'}
          />
        {/if}
      {/each}
      {#if pestana === 'trabajos'}
        <Selector
          nombre="Pestaña de LubeLogger"
          opciones={[['mantenimiento', 'Mantenimiento (Service)'], ['reparacion', 'Reparaciones (Repairs)'], ['gasto', 'Mejoras (Upgrades)']]}
          bind:valor={tipo}
          falta={!tipo}
          ayuda={tipo ? '' : 'El archivo no lo dice: las tres salen iguales.'}
        />
      {:else if !pestana}
        <Selector
          nombre="Si no se sabe qué es, apuntar como"
          opciones={(['gasto', 'mantenimiento', 'reparacion', 'repostaje'] as const).map((t) => [t, c.tipoRegistro(t)])}
          bind:valor={tipo}
        />
      {/if}
      {#if hay('odometro')}
        <Selector nombre="Distancia" opciones={[['km', 'Kilómetros'], ['mi', 'Millas']]} bind:valor={distancia} />
      {/if}
      {#if hay('cantidad')}
        <Selector
          nombre="Combustible o carga"
          opciones={[['l', 'Litros'], ['kwh', 'kWh'], ['gal_us', 'Galones (EE. UU.)'], ['gal_uk', 'Galones (R. U.)']]}
          bind:valor={cantidad}
        />
      {/if}
      {#if hay('importe')}<Selector nombre="Moneda" opciones={monedas} bind:valor={moneda} />{/if}
      {#if repostajes && !hay('lleno') && !hay('parcial')}
        <Selector
          nombre="¿Llenabas siempre el depósito?"
          opciones={[['no_se', 'No lo sé'], ['si', 'Sí'], ['no', 'No']]}
          bind:valor={lleno}
          ayuda="El consumo solo se puede calcular entre dos depósitos llenos."
        />
      {/if}
    </div>
  </section>

  <section class="tarjeta tabla">
    <div class="titulo">
      <h2>Qué se va a importar</h2>
      {#if leidas.length}
        <div class="segmentos" role="group" aria-label="Qué filas ver">
          {#each [['todas', 'Todas'], ['nuevas', 'Nuevas'], ['repetidas', 'Ya apuntadas'], ['fallos', 'No se pueden']] as const as [clave, texto] (clave)}
            {#if clave === 'todas' || grupos[clave].length}
              <button aria-pressed={vista === clave} onclick={() => ((vista = clave), (ver = POR_PAGINA))}>{texto} {numero(grupos[clave].length)}</button>
            {/if}
          {/each}
        </div>
      {/if}
    </div>
    {#if falta}
      <p class="nota pronto">{falta}</p>
    {:else if !leidas.length}
      <p class="nota suave">No hay ninguna fila debajo de los nombres de las columnas.</p>
    {:else}
      <div class="enviar">
        {#if error}<p class="error" role="alert">{error}</p>{/if}
        {#if elegidas.length > MAX_FILAS}
          <p class="pronto">De una vez caben {numero(MAX_FILAS)} filas. Divide el archivo en varios.</p>
        {:else}
          <p class="suave">Si te equivocas, luego puedes deshacerlo entero.</p>
        {/if}
        <button class="principal" disabled={ocupado || !elegidas.length || elegidas.length > MAX_FILAS} onclick={enviar}>
          {ocupado ? 'Importando…' : elegidas.length === 1 ? 'Importar 1 apunte' : `Importar ${numero(elegidas.length)} apuntes`}
        </button>
      </div>
      {#if avisos.length}
        <ul class="nota pronto">{#each avisos as a (a)}<li>{a}</li>{/each}</ul>
      {/if}
      <table class="filas">
        <thead>
          <tr>
            <th><span class="oculto">Importar</span></th><th>Fila</th><th>Fecha</th><th>Qué</th><th>Tipo</th>
            <th class="numero">Kilómetros</th><th class="numero">Cantidad</th><th class="numero">Importe</th>
          </tr>
        </thead>
        <tbody>
          {#each vistas.slice(0, ver) as l (l.n)}
            {const r = $derived(l.registro)}
            <tr class={{ fuera: !entra(l) }}>
              <td>
                {#if r}
                  <input type="checkbox" aria-label="Importar la fila {l.n}" checked={entra(l)} onchange={(e) => (aMano[l.n] = e.currentTarget.checked)} />
                {/if}
              </td>
              <td>{l.n}</td>
              {#if r}
                <td class="fecha">{c.textoFecha(r.fecha)}</td>
                <td class="primero">
                  <strong>{r.titulo ?? c.tipoRegistro(r.tipo)}</strong>
                  {#if l.repetida}<span class="suave"> · Ya apuntada</span>{:else if l.parecida}<span class="pronto"> · ¿Ya apuntada?</span>{/if}
                  {#if r.proveedor}<div class="suave">{r.proveedor}</div>{/if}
                  {#if r.notas}<div class="suave notas">{r.notas}</div>{/if}
                </td>
                <td>{c.tipoRegistro(r.tipo)}</td>
                <td class="numero">{r.odometro === null ? '' : c.distancia(r.odometro, r.unidad_distancia)}</td>
                <td class="numero">{r.cantidad_milesimas !== null && r.unidad_cantidad ? c.cantidad(r.cantidad_milesimas, r.unidad_cantidad) : ''}</td>
                <td class="numero segundo"><strong>{r.importe_centimos !== null && r.moneda ? c.importe(r.importe_centimos, r.moneda) : ''}</strong></td>
              {:else}
                <td colspan="6" class="motivo">{l.motivo}</td>
              {/if}
            </tr>
          {/each}
        </tbody>
      </table>
      {#if vistas.length > ver}
        <p class="nota"><button class="enlace" onclick={() => (ver += POR_PAGINA * 4)}>Ver más ({numero(vistas.length - ver)})</button></p>
      {/if}
    {/if}
  </section>
{/if}

{#if !contenido}<Hechas vehiculo={vehiculo.id} />{/if}

<style>
  header { margin-bottom: 1.5rem; }
  header a { color: var(--suave); text-decoration: none; }
  header a:hover { text-decoration: underline; }
  section { margin-bottom: 1.25rem; }
  .elegir, .hecho { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 0.8rem 1.25rem; padding: 1.1rem 1.25rem; }
  .duda { display: grid; justify-items: start; gap: 0.6rem; padding: 1.1rem 1.25rem; }
  .elegir > div { flex: 1 1 18rem; min-width: 0; }
  .elegir p { max-width: 46rem; margin-top: 0.35rem; }
  .hecho a { color: inherit; text-decoration: none; }
  label.boton { position: relative; }
  label.boton:focus-within { outline: 2px solid var(--acento); outline-offset: 2px; }
  label.ocupado { opacity: 0.5; }
  .opciones { display: grid; grid-template-columns: repeat(auto-fill, minmax(min(100%, 15rem), 1fr)); gap: 1rem; padding: 0.25rem 1.25rem 1.1rem; }
  .ultimas { padding-top: 1.1rem; border-top: 1px solid var(--linea); }
  td select { max-width: 15rem; padding: 0.4rem 0.6rem; font-size: 0.92rem; }
  .segmentos button { padding: 0.3rem 0.75rem; border: 0; border-radius: 0.65rem; background: none; color: inherit; font: inherit; font-size: 0.9rem; cursor: pointer; }
  .segmentos button[aria-pressed='true'] { background: var(--elegido); font-weight: 600; }
  .nota { margin: 0; padding: 0.25rem 1.25rem 1rem; }
  ul.nota { list-style: none; }
  .fecha { white-space: nowrap; }
  .notas { display: -webkit-box; overflow: hidden; white-space: pre-line; -webkit-box-orient: vertical; -webkit-line-clamp: 3; line-clamp: 3; }
  .fuera td:not(:first-child) { opacity: 0.55; }
  .fuera td.motivo:not(:first-child) { color: var(--vencido); opacity: 1; }
  input[type='checkbox'] { width: 1.15rem; height: 1.15rem; margin: 0; accent-color: var(--acento); vertical-align: middle; }
  .enviar { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 0.6rem 1.25rem; padding: 0.1rem 1.25rem 1.1rem; }
  .enviar .error { flex: 1 0 100%; margin: 0; }
  .principal { padding-inline: 1.6rem; }
  @container (max-width: 36rem) {
    .columnas tr { display: grid; grid-template-columns: minmax(0, 1fr) auto; align-items: center; row-gap: 0; }
    .columnas td.primero { grid-area: 1 / 1; max-width: none; min-width: 0; }
    .columnas td:nth-child(2) { grid-area: 2 / 1; min-width: 0; }
    .columnas td.segundo { grid-area: 1 / 2 / 3; }
    .columnas select { max-width: 9.5rem; }
  }
</style>
