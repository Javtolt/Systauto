// Lo que se escribe en los formularios, comprobado y pasado a lo que espera la API. Las mismas reglas que las apps y
// que el servidor (`servidor/src/{vehiculos,registros,avisos}.rs`), para avisar en el campo antes de mandar nada.
// Sin nada de la pantalla: se prueba con `npm test`.
import type { Aviso, Registro, TipoVehiculo, Unidad, Vehiculo } from './modelos.ts';

const KM_MAX = 10_000_000;
const CENTIMOS_MAX = 10_000_000_000;
const MILESIMAS_MAX = 10_000_000;

/** Kilómetros enteros: «123.456», «123 456» o «123456». Un separador solo vale si agrupa miles de tres en tres. */
export function kilometros(texto: string): number | null {
  const t = texto.trim();
  if (!/^\d{1,8}$/.test(t) && !/^[1-9]\d{0,2}([., \u00a0\u202f])\d{3}(\1\d{3})*$/.test(t)) return null;
  const n = Number(t.replace(/\D/g, ''));
  return n <= KM_MAX ? n : null;
}

/**
 * Un número con decimales, a entero con `decimales` cifras fijas y sin pasar por coma flotante. Ante la duda, `null`:
 * mejor pedir que se corrija que guardar otro número. Con coma y punto, el último es el decimal; uno repetido separa
 * miles; y «1.234» en un importe no se adivina.
 */
function exacto(texto: string, decimales: number, max: number): number | null {
  const t = texto.replace(/[\s€]/g, '');
  if (!/^[\d.,]+$/.test(t) || !/\d/.test(t)) return null;
  const signos = t.replace(/\d/g, '');
  const ultimo = signos.at(-1);
  let entera = t;
  let decimal = '';
  let miles = '';
  if (ultimo && signos.indexOf(ultimo) === signos.length - 1) {
    // El último signo sale una sola vez: es el decimal, y delante solo puede quedar el otro, separando miles.
    [entera, decimal] = [t.slice(0, t.lastIndexOf(ultimo)), t.slice(t.lastIndexOf(ultimo) + 1)];
    if (signos.length === 1 && decimal.length === 3 && decimales < 3) return null;
    miles = signos.length > 1 ? signos[0]! : '';
  } else if (ultimo) {
    if (new Set(signos).size > 1) return null;
    miles = ultimo;
  }
  if (miles) {
    const grupos = entera.split(miles);
    if (!/^[1-9]\d{0,2}$/.test(grupos[0]!) || !grupos.slice(1).every((g) => /^\d{3}$/.test(g))) return null;
    entera = grupos.join('');
  }
  if (decimal.length > decimales || entera.length > 12) return null;
  const n = Number(entera + decimal.padEnd(decimales, '0'));
  return n <= max ? n : null;
}

/** «45,30», «45.3», «45,30 €» o «1.234,56», en céntimos. */
export const centimos = (texto: string): number | null => exacto(texto, 2, CENTIMOS_MAX);

/** «38,52» litros o kWh, en milésimas. */
export const milesimas = (texto: string): number | null => exacto(texto, 3, MILESIMAS_MAX);

/** Para volver a editarlo: 4530 → «45,30». */
export const textoCentimos = (c: number): string => `${Math.floor(c / 100)},${String(c % 100).padStart(2, '0')}`;

/** Para volver a editarlo, sin ceros de más: 38520 → «38,52». */
export function textoMilesimas(m: number): string {
  const decimal = String(m % 1000).padStart(3, '0').replace(/0+$/, '');
  return `${Math.floor(m / 1000)}${decimal && `,${decimal}`}`;
}

/** UUID para un alta. `crypto.randomUUID` no existe en las páginas sin https, como un Home Assistant en casa. */
export function nuevoId(): string {
  const b = crypto.getRandomValues(new Uint8Array(16));
  b[6] = (b[6]! & 0x0f) | 0x40;
  b[8] = (b[8]! & 0x3f) | 0x80;
  const hex = Array.from(b, (n) => n.toString(16).padStart(2, '0')).join('');
  return hex.replace(/^(.{8})(.{4})(.{4})(.{4})/, '$1-$2-$3-$4-');
}

export type Errores = Record<string, string>;
/** O los datos para la API, o qué está mal en cada campo. */
export type Leido<T> = { datos: T; errores?: undefined } | { datos?: undefined; errores: Errores };

const limpio = (t: string): string | null => t.trim() || null;
/** En caracteres, como los cuenta el servidor (un emoji es uno). */
const largo = (t: string): number => [...t.trim()].length;

function medir(errores: Errores, campos: Record<string, string>, topes: Record<string, number>): void {
  for (const [campo, tope] of Object.entries(topes)) {
    if (largo(campos[campo]!) > tope) errores[campo] = `Hasta ${tope} caracteres.`;
  }
}

const resultado = <T>(errores: Errores, datos: T): Leido<T> => (Object.keys(errores).length ? { errores } : { datos });

const FECHA = /^\d{4}-\d{2}-\d{2}$/;
const fechaValida = (f: string): boolean => FECHA.test(f) && f >= '1886-01-01' && f <= '2100-12-31';

// --- Vehículo ---

export const TIPOS_VEHICULO: [TipoVehiculo, string][] = [
  ['coche', 'Coche'],
  ['moto', 'Moto'],
  ['furgoneta', 'Furgoneta'],
  ['camion', 'Camión'],
  ['bicicleta', 'Bici'],
  ['patinete', 'Patinete']
];

export const COMBUSTIBLES: [string, string][] = [
  ['gasolina', 'Gasolina'],
  ['diesel', 'Diésel'],
  ['hibrido', 'Híbrido'],
  ['hibrido_enchufable', 'Híbrido enchufable'],
  ['electrico', 'Eléctrico'],
  ['glp', 'GLP'],
  ['gnc', 'GNC'],
  ['otro', 'Otro']
];

export function camposVehiculo(v?: Vehiculo) {
  return {
    nombre: v?.nombre ?? '',
    // Uno sin tipo, anterior a este dato, sigue sin él hasta que se elija.
    tipo: v ? (v.tipo ?? null) : ('coche' as TipoVehiculo),
    marca: v?.marca ?? '',
    modelo: v?.modelo ?? '',
    anio: v?.anio?.toString() ?? '',
    combustible: v?.combustible ?? '',
    unidad: v?.unidad_distancia ?? ('km' as Unidad),
    matricula: v?.matricula ?? '',
    bastidor: v?.bastidor ?? ''
  };
}

export function leerVehiculo(c: ReturnType<typeof camposVehiculo>, anioActual: number) {
  const errores: Errores = {};
  // En mayúsculas antes de medir, como el servidor: alguna letra crece al pasarla.
  const [matricula, bastidor] = [c.matricula.toUpperCase(), c.bastidor.toUpperCase()];
  medir(errores, { ...c, matricula, bastidor } as Record<string, string>, { nombre: 100, marca: 100, modelo: 100, matricula: 20, bastidor: 32 });
  if (!limpio(c.nombre)) errores.nombre = 'Ponle un nombre, por ejemplo «Coche de diario».';
  const anio = limpio(c.anio);
  if (anio && !(/^\d{4}$/.test(anio) && Number(anio) >= 1886 && Number(anio) <= anioActual + 2)) errores.anio = 'Año no válido.';
  return resultado(errores, {
    nombre: c.nombre.trim(),
    tipo: c.tipo,
    marca: limpio(c.marca),
    modelo: limpio(c.modelo),
    anio: anio ? Number(anio) : null,
    combustible: c.combustible || null,
    unidad_distancia: c.unidad,
    matricula: limpio(matricula),
    bastidor: limpio(bastidor)
  });
}

// --- Registro ---

export const TIPOS_REGISTRO = ['mantenimiento', 'reparacion', 'repostaje', 'gasto', 'lectura'];

export function camposRegistro(hoy: string, r?: Registro) {
  return {
    tipo: r?.tipo ?? 'mantenimiento',
    fecha: r?.fecha ?? hoy,
    titulo: r?.titulo ?? '',
    proveedor: r?.proveedor ?? '',
    notas: r?.notas ?? '',
    km: r?.odometro?.toString() ?? '',
    importe: r?.importe_centimos == null ? '' : textoCentimos(r.importe_centimos),
    cantidad: r?.cantidad_milesimas == null ? '' : textoMilesimas(r.cantidad_milesimas),
    // Un repostaje guardado sin ese dato (importado, o apuntado desde otro sitio) puede seguir sin él.
    lleno: (r?.tipo === 'repostaje' ? (r.deposito_lleno ?? 'no_se') : null) as boolean | 'no_se' | null
  };
}

/** En qué se guarda: lo que ya tuviera el registro o, si es nuevo, lo de su vehículo y su cuenta. */
export function unidadesRegistro(v: Vehiculo, moneda: string, r?: Registro) {
  return {
    distancia: r?.unidad_distancia ?? v.unidad_distancia,
    moneda: r?.moneda ?? moneda,
    cantidad: r?.unidad_cantidad ?? (v.combustible === 'electrico' ? 'kwh' : 'l')
  };
}

export function leerRegistro(c: ReturnType<typeof camposRegistro>, unidades: ReturnType<typeof unidadesRegistro>) {
  const errores: Errores = {};
  const lectura = c.tipo === 'lectura';
  const repostaje = c.tipo === 'repostaje';
  // Solo cuentan los campos que se ven con ese tipo.
  const importe = lectura ? '' : c.importe.trim();
  const cantidad = repostaje ? c.cantidad.trim() : '';
  const km = kilometros(c.km);
  if (!fechaValida(c.fecha)) errores.fecha = 'Pon una fecha válida.';
  if (lectura && !c.km.trim()) errores.km = 'Escribe los km.';
  else if (c.km.trim() && km === null) errores.km = 'Escribe solo el número, sin decimales.';
  if (importe && centimos(importe) === null) errores.importe = 'Importe no válido. Escríbelo como 1234,56.';
  if (cantidad && !milesimas(cantidad)) errores.cantidad = 'Cantidad no válida. Escríbela como 38,52.';
  if (repostaje && c.lleno === null) errores.lleno = 'Di si has llenado el depósito.';
  medir(errores, c as unknown as Record<string, string>, lectura ? { notas: 5000 } : { titulo: 200, proveedor: 200, notas: 5000 });
  return resultado(errores, {
    tipo: c.tipo,
    fecha: c.fecha,
    titulo: lectura ? null : limpio(c.titulo),
    proveedor: lectura ? null : limpio(c.proveedor),
    notas: limpio(c.notas),
    odometro: km,
    unidad_distancia: unidades.distancia,
    importe_centimos: importe ? centimos(importe) : null,
    moneda: importe ? unidades.moneda : null,
    cantidad_milesimas: cantidad ? milesimas(cantidad) : null,
    unidad_cantidad: cantidad ? unidades.cantidad : null,
    deposito_lleno: repostaje && c.lleno !== 'no_se' ? c.lleno : null
  });
}

// --- Aviso ---

export const TIPOS_AVISO: [string, string][] = [
  ['mantenimiento', 'Mantenimiento'],
  ['itv', 'ITV'],
  ['seguro', 'Seguro'],
  ['impuesto', 'Impuesto'],
  ['otro', 'Otro']
];

export function camposAviso(a?: Aviso) {
  return {
    tipo: a?.tipo ?? 'mantenimiento',
    titulo: a?.titulo ?? '',
    fecha: a?.proxima_fecha ?? '',
    km: a?.proximo_odometro?.toString() ?? '',
    meses: a?.cada_meses?.toString() ?? '',
    cadaKm: a?.cada_distancia?.toString() ?? '',
    dias: (a?.antelacion_dias ?? 30).toString(),
    notas: a?.notas ?? ''
  };
}

const entero = (texto: string, min: number, max: number): number | null => {
  const n = /^\d{1,4}$/.test(texto.trim()) ? Number(texto) : NaN;
  return n >= min && n <= max ? n : null;
};

export function leerAviso(c: ReturnType<typeof camposAviso>, unidad: Unidad, antes?: Aviso) {
  const errores: Errores = {};
  const propio = c.tipo === 'mantenimiento' || c.tipo === 'otro';
  const titulo = limpio(c.titulo) ?? (propio ? '' : (TIPOS_AVISO.find(([t]) => t === c.tipo)?.[1] ?? ''));
  medir(errores, c, { titulo: 200, notas: 5000 });
  if (!titulo) errores.titulo = 'Pon qué toca, por ejemplo «Cambio de aceite».';
  const km = kilometros(c.km);
  const meses = entero(c.meses, 1, 240);
  const cada = kilometros(c.cadaKm);
  const dias = entero(c.dias, 0, 365);
  if (c.fecha && !fechaValida(c.fecha)) errores.fecha = 'Pon una fecha válida.';
  if (c.km.trim() && km === null) errores.km = 'Escribe solo el número, sin decimales.';
  else if (!c.fecha && km === null) errores.fecha = 'Pon una fecha, un cuentakilómetros o los dos.';
  if (c.meses.trim() && meses === null) errores.meses = 'De 1 a 240 meses.';
  else if (meses && !c.fecha) errores.meses = 'Para repetirlo por meses hace falta la fecha.';
  if (c.cadaKm.trim() && (!cada || cada > 1_000_000)) errores.cadaKm = 'De 1 a 1.000.000.';
  else if (cada && !c.km.trim()) errores.cadaKm = 'Para repetirlo por distancia hace falta «A los».';
  if (dias === null) errores.dias = 'De 0 a 365 días.';
  return resultado(errores, {
    tipo: c.tipo,
    titulo,
    notas: limpio(c.notas),
    proxima_fecha: c.fecha || null,
    proximo_odometro: km,
    cada_meses: meses,
    cada_distancia: cada,
    unidad_distancia: unidad,
    antelacion_dias: dias,
    // No se cambia desde aquí. En uno nuevo, la misma que pondría el servidor.
    antelacion_distancia: antes?.antelacion_distancia ?? 1000
  });
}

export const seRepite = (a: Aviso): boolean => a.cada_meses !== null || a.cada_distancia !== null;

/** «Hecho»: cuándo y con cuántos km. El siguiente lo calcula el servidor. */
export function leerHecho(c: { fecha: string; km: string }, a: Aviso) {
  const errores: Errores = {};
  const km = kilometros(c.km);
  if (!fechaValida(c.fecha)) errores.fecha = 'Pon una fecha válida.';
  // El servidor deja sitio para sumar la repetición.
  if (c.km.trim() ? km === null || km > KM_MAX - 1_000_000 : a.cada_distancia !== null) {
    errores.km = c.km.trim() ? 'Escribe solo el número, sin decimales.' : 'Se repite por distancia: escribe cuántos llevaba.';
  }
  return resultado(errores, { fecha: c.fecha, odometro: km, unidad_distancia: a.unidad_distancia });
}
