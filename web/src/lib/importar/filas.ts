// De las filas de un archivo cualquiera a registros de Systauto: qué es cada columna, qué quiere decir cada valor y qué
// estaba ya apuntado. Lo que no se entiende se dice; no se inventa ni se pierde en silencio.
import { convertir } from '../calculos.ts';
import type { Registro, Unidad } from '../modelos.ts';
import { ErrorArchivo, esIlegible, fechaDeExcel, type Celda, type Fila } from './archivo.ts';

export type Tipo = 'repostaje' | 'mantenimiento' | 'reparacion' | 'gasto' | 'lectura';
export type UnidadCantidad = 'l' | 'gal_us' | 'gal_uk' | 'kwh';
/** `mezcla`: el archivo trae de los dos, y solo valen las fechas que no dejan duda. */
export type OrdenFecha = 'dia' | 'mes' | 'mezcla';

/** Lo que se manda al servidor por cada fila. */
export interface Nuevo {
  tipo: Tipo;
  fecha: string;
  titulo: string | null;
  proveedor: string | null;
  notas: string | null;
  odometro: number | null;
  unidad_distancia: Unidad;
  importe_centimos: number | null;
  moneda: string | null;
  cantidad_milesimas: number | null;
  unidad_cantidad: UnidadCantidad | null;
  deposito_lleno: boolean | null;
}

/** A dónde va cada columna. `a_notas` guarda «Nombre: valor» en las notas; `nada` no la importa. */
export type Destino =
  | 'fecha' | 'tipo' | 'titulo' | 'proveedor' | 'notas' | 'odometro' | 'importe' | 'moneda' | 'cantidad'
  | 'lleno' | 'parcial' | 'falta_uno' | 'vehiculo' | 'a_notas' | 'nada';

export const DESTINOS: [Destino, string][] = [
  ['a_notas', 'Añadir a las notas'],
  ['nada', 'No importar'],
  ['fecha', 'Fecha'],
  ['titulo', 'Qué se hizo'],
  ['tipo', 'Tipo de apunte'],
  ['importe', 'Importe total'],
  ['moneda', 'Moneda'],
  ['odometro', 'Cuentakilómetros'],
  ['cantidad', 'Combustible o carga'],
  ['lleno', 'Depósito lleno (sí o no)'],
  ['parcial', 'Llenado parcial (sí o no)'],
  ['falta_uno', 'Falta un repostaje antes (sí o no)'],
  ['proveedor', 'Taller o gasolinera'],
  ['notas', 'Notas'],
  ['vehiculo', 'Vehículo']
];

const llano = (t: string): string =>
  t.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase().replace(/[^\p{L}\p{N}€$£]+/gu, ' ').trim();

// --- Columnas ---

/** Nombres exactos, del más claro al más dudoso. Incluye los de las exportaciones de LubeLogger. */
const NOMBRES: [Destino, string[]][] = [
  ['fecha', ['fecha', 'date', 'fuelup date', 'dia']],
  ['tipo', ['tipo', 'categoria', 'type', 'category', 'clase']],
  ['titulo', ['descripcion', 'concepto', 'titulo', 'description', 'trabajo', 'operacion', 'detalle', 'motivo', 'servicio',
    'service', 'mantenimiento', 'reparacion', 'averia', 'que', 'nombre']],
  ['importe', ['importe total', 'precio total', 'coste total', 'total cost', 'totalcost', 'total price', 'importe', 'total',
    'coste', 'costo', 'cost', 'amount', 'precio', 'price', 'gasto', 'pagado', 'euros', 'eur', '€']],
  ['moneda', ['moneda', 'divisa', 'currency']],
  ['odometro', ['odometro', 'cuentakilometros', 'kilometraje', 'kilometros', 'km', 'kms', 'km totales', 'km actuales',
    'odometer', 'odo', 'mileage', 'millas', 'miles']],
  ['cantidad', ['litros', 'fuelconsumed', 'liters', 'litres', 'gallons', 'galones', 'kwh', 'l', 'lts', 'gal', 'volumen']],
  ['lleno', ['isfilltofull', 'filled up', 'deposito lleno', 'tanque lleno', 'lleno', 'full']],
  ['parcial', ['partial fuelup', 'partial tank', 'partial fill', 'parcial', 'llenado parcial']],
  ['falta_uno', ['missedfuelup', 'missed fuelup', 'missed fill up', 'missed fill']],
  ['proveedor', ['taller', 'proveedor', 'gasolinera', 'estacion', 'estacion de servicio', 'establecimiento', 'lugar', 'sitio',
    'donde', 'tienda', 'partsupplier', 'supplier', 'vendor', 'station', 'shop', 'garage', 'location']],
  ['notas', ['notas', 'nota', 'observaciones', 'comentarios', 'comentario', 'notes', 'note', 'comments']],
  ['vehiculo', ['vehiculo', 'coche', 'matricula', 'moto', 'vehicle', 'car', 'vehicleid', 'license plate']],
  // Se calculan solos o repiten otra columna.
  ['nada', ['fueleconomy', 'initialodometer', 'consumo medio', 'mpg', 'l 100km', 'l 100 km']]
];

/** Si ningún nombre es exacto: una palabra dentro del nombre, salvo que otra diga que es otra cosa. */
const PARECIDOS: [Destino, RegExp, RegExp][] = [
  ['fecha', /\b(fecha|date)\b/, /prox|siguiente|next|due|caduc|venc|cread|creat|modif/],
  ['odometro', /\b(kms?|kilometros|kilometraje|cuentakilometros|odometro|odometer|mileage)\b/,
    /prox|siguiente|next|cada|recorrid|desde|parcial|trip|entre|100|\bl\b|litro|hora/],
  ['importe', /\b(importe|total|coste|costo|cost|pagado|precio|amount)\b/, /iva|base|mano|pieza|km|litros|unit|unidad|sin/],
  ['cantidad', /\b(litros|liters|litres|gallons|galones|kwh)\b/, /100|km|consumo/],
  ['titulo', /\b(descripcion|concepto|trabajos?|description)\b/, /^$/],
  ['proveedor', /\b(taller|gasolinera|proveedor)\b/, /telefono|direccion|factura|cif|nif/]
];

/** «€/l», «precio por litro»: no es ni el importe ni la cantidad. */
const PRECIO_UNITARIO = /(€|\$|£|\beur|precio|price|coste?|costo)\s*(\/|por|per)?\s*(el |la )?(l|litro|liter|litre|gal|gal[oó]n|gallon|kwh|unidad|unit)s?\s*$/i;

/** Qué parece cada columna. Cada destino, para una sola; lo desconocido va a las notas para no perderlo. */
export function reconocer(cabecera: Celda[]): Destino[] {
  // «Total €» es «Total».
  const nombres = cabecera.map((c) => llano(String(c ?? '')).replace(/(?<=.) (€|\$|£|eur|euros)$/, ''));
  const destinos: (Destino | null)[] = cabecera.map((c) => (PRECIO_UNITARIO.test(String(c ?? '').trim()) ? 'a_notas' : null));
  const usados = new Set<Destino>();
  const poner = (destino: Destino, i: number) => {
    if (i < 0 || destinos[i] || (destino !== 'nada' && usados.has(destino))) return;
    destinos[i] = destino;
    usados.add(destino);
  };
  for (const [destino, lista] of NOMBRES) {
    for (const nombre of lista) poner(destino, nombres.findIndex((n, i) => n === nombre && !destinos[i]));
  }
  for (const [destino, si, no] of PARECIDOS) {
    poner(destino, nombres.findIndex((n, i) => !destinos[i] && si.test(n) && !no.test(n)));
  }
  return destinos.map((d) => d ?? 'a_notas');
}

/** Posición de la fila con los nombres de las columnas: la que más reconoce de las primeras; si ninguna, la primera. */
export function buscarCabecera(filas: Fila[]): number {
  let mejor = { i: 0, puntos: 1 };
  filas.slice(0, 20).forEach((fila, i) => {
    const puntos = reconocer(fila.celdas).filter((d) => d !== 'a_notas' && d !== 'nada').length;
    if (puntos > mejor.puntos) mejor = { i, puntos };
  });
  return mejor.i;
}

/**
 * Qué pestaña de LubeLogger exportó el archivo, por sus columnas; `null` si no es suyo. Servicio, reparaciones y mejoras
 * salen idénticos (`trabajos`): hay que preguntar cuál es. Columnas según su código: `StaticHelper.Write…ExportModel`.
 */
export function pestanaLubeLogger(cabecera: Celda[]): 'repostajes' | 'trabajos' | 'km' | 'impuestos' | 'suministros' | null {
  const hay = new Set(cabecera.map((c) => String(c ?? '').toLowerCase()));
  const todas = (...n: string[]) => n.every((x) => hay.has(x));
  if (todas('datecreated', 'priority', 'progress')) {
    throw new ErrorArchivo('Es la lista de tareas pendientes de LubeLogger, no el historial. Exporta las otras pestañas.');
  }
  if (todas('description', 'isequipped')) {
    throw new ErrorArchivo('Es la lista de equipamiento de LubeLogger, que no lleva fechas. Exporta las otras pestañas.');
  }
  if (!todas('date', 'tags')) return null;
  if (todas('fuelconsumed', 'isfilltofull')) return 'repostajes';
  if (todas('initialodometer', 'odometer')) return 'km';
  if (todas('partsupplier', 'partquantity')) return 'suministros';
  if (todas('description', 'cost', 'odometer')) return 'trabajos';
  return todas('description', 'cost') ? 'impuestos' : null;
}

// --- Fechas ---

const MESES = ['ene', 'feb', 'mar', 'abr', 'may', 'jun', 'jul', 'ago', 'sep', 'oct', 'nov', 'dic'];
const MESES_EN: Record<string, number> = { jan: 1, apr: 4, aug: 8, dec: 12, set: 9 };
const NUMERICA = /^(\d{1,2})\s*[-/. ]\s*(\d{1,2})\s*[-/. ]\s*(\d{4}|\d{2})(?!\d)/;

const mesDe = (nombre: string): number => {
  const tres = nombre.slice(0, 3);
  return MESES.indexOf(tres) + 1 || (MESES_EN[tres] ?? 0);
};

function fechaReal(anio: number, mes: number, dia: number): string | null {
  const a = anio < 100 ? anio + (anio > 70 ? 1900 : 2000) : anio;
  const f = new Date(Date.UTC(a, mes - 1, dia));
  if (a < 1886 || a > 2100 || f.getUTCMonth() !== mes - 1 || f.getUTCDate() !== dia) return null;
  return f.toISOString().slice(0, 10);
}

/** `null` si no se entiende o no existe. Las horas se descartan. */
export function leerFecha(celda: Celda, orden: OrdenFecha, desde1904 = false): string | null {
  if (typeof celda === 'number') {
    return celda >= 10_000 && celda < 80_000 ? leerFecha(fechaDeExcel(celda, desde1904), orden) : null;
  }
  const t = (celda ?? '').normalize('NFD').replace(/\p{M}/gu, '').toLowerCase().trim().replace(/^[a-z]+\.?,\s*/, '');
  let m = /^(\d{4})\s*[-/.]\s*(\d{1,2})\s*[-/.]\s*(\d{1,2})(?!\d)/.exec(t);
  if (m) return fechaReal(+m[1]!, +m[2]!, +m[3]!);
  m = NUMERICA.exec(t);
  if (m) {
    const comoDia = fechaReal(+m[3]!, +m[2]!, +m[1]!);
    const comoMes = fechaReal(+m[3]!, +m[1]!, +m[2]!);
    if (orden !== 'mezcla') return orden === 'dia' ? comoDia : comoMes;
    return comoDia && comoMes && comoDia !== comoMes ? null : (comoDia ?? comoMes);
  }
  m = /^(\d{1,2})[\s\-/.]*(?:de\s+)?([a-z]{3,})[\s\-/.,]*(?:del?\s+)?(\d{4}|\d{2})(?!\d)/.exec(t);
  if (m) return fechaReal(+m[3]!, mesDe(m[2]!), +m[1]!);
  m = /^([a-z]{3,})\.?\s+(\d{1,2}),?\s+(\d{4})(?!\d)/.exec(t);
  return m ? fechaReal(+m[3]!, mesDe(m[1]!), +m[2]!) : null;
}

/** Si «03/04» es 3 de abril o 4 de marzo, mirando toda la columna. `duda`: ninguna fecha lo aclara. `mezcla`: unas dicen una cosa y otras la contraria. */
export function ordenDeFechas(celdas: Celda[]): OrdenFecha | 'duda' {
  let dia = 0;
  let mes = 0;
  let dudosas = 0;
  for (const c of celdas) {
    const m = typeof c === 'string' ? NUMERICA.exec(c.trim()) : null;
    if (!m) continue;
    if (+m[1]! > 12) dia++;
    else if (+m[2]! > 12) mes++;
    else if (m[1] !== m[2]) dudosas++;
  }
  if (dia && mes) return 'mezcla';
  if (dia || mes) return mes ? 'mes' : 'dia';
  return dudosas ? 'duda' : 'dia';
}

// --- Números ---

const NUMERO = /^([^\d]*?)(\d{1,3}(?:[ '’\u00a0\u202f]\d{3})+(?:[.,]\d+)?|\d[\d.,]*\d|\d|[.,]\d+)([^\d]*)$/;
/** «5- €», «5 EUR-»; pero no «45,00 - pagado». */
const MENOS_DETRAS = /^\s*(?:[€$£]|[a-z]{3})?\s*[-−]\s*(?:[€$£]|[a-z]{3})?\s*$/i;

/** «1.234»: sin más pistas, tanto mil doscientos treinta y cuatro como uno con tres decimales. */
const esDudoso = (n: string): boolean => /^[1-9]\d{0,2}[.,]\d{3}$/.test(n);

const cifrasDe = (celda: Celda): string | null =>
  typeof celda === 'string' ? (NUMERO.exec(celda)?.[2]?.replace(/[ '’\u00a0\u202f]/g, '') ?? null) : null;

export type Decimal = ',' | '.' | 'duda' | null;

/** Qué signo separa los decimales en una columna, por los valores que no dejan duda. */
export function signoDecimal(celdas: Celda[]): Decimal {
  const vistos = new Set<string>();
  for (const c of celdas) {
    const n = cifrasDe(c);
    if (!n) continue;
    const ultimo = Math.max(n.lastIndexOf(','), n.lastIndexOf('.'));
    if (ultimo < 0) continue;
    const signo = n[ultimo]!;
    const otro = signo === ',' ? '.' : ',';
    if (n.split(signo).length > 2) vistos.add(otro);
    else if (!esDudoso(n)) vistos.add(signo);
  }
  return vistos.size > 1 ? 'duda' : ((([...vistos][0] as Decimal) ?? null));
}

/** El primer valor que no se sabe leer porque nada en la columna lo aclara: hay que preguntarlo. `null` si no hay. */
export const cifraDudosa = (celdas: Celda[]): string | null =>
  signoDecimal(celdas) === null ? (celdas.map(cifrasDe).find((n) => n !== null && esDudoso(n)) ?? null) : null;

/**
 * Un número escrito («1.234,56 €», «$45.67», «(5,00)») en unidades de 10^-`decimales`, redondeado, sin pasar por coma
 * flotante. `null` si no se entiende. `siDuda`: qué es un signo con tres cifras detrás cuando la columna no lo aclara.
 */
export function leerNumero(
  celda: Celda,
  decimales: number,
  decimal: Decimal,
  siDuda: 'miles' | 'decimales'
): number | null {
  let negativo = false;
  let entera: string;
  let resto = '';
  if (typeof celda === 'number') {
    // Excel guarda 45,67 como 45.670000000000002: con 15 cifras vuelve a ser lo que se escribió.
    const t = String(Number(celda.toPrecision(15)));
    if (t.includes('e')) return Math.abs(celda) < 1 ? 0 : null;
    negativo = t.startsWith('-');
    [entera = '', resto = ''] = t.replace('-', '').split('.') as [string, string?];
  } else {
    // «#¡DIV/0!» no es un cero.
    const m = esIlegible(celda) ? null : NUMERO.exec(celda ?? '');
    if (!m) return null;
    // El signo puede ir antes o después de la moneda: «-5 €», «€ -5», «5- €». También el menos tipográfico.
    negativo = /[-−]/.test(m[1]!) || (/\([^)]*$/.test(m[1]!) && /^[^(]*\)/.test(m[3]!)) || MENOS_DETRAS.test(m[3]!);
    const n = cifrasDe(celda)!;
    const ultimo = Math.max(n.lastIndexOf(','), n.lastIndexOf('.'));
    const signo = n[ultimo];
    let corte = ultimo;
    if (signo) {
      const otro = signo === ',' ? '.' : ',';
      const veces = n.split(signo).length - 1;
      if (veces > 1) corte = n.includes(otro) ? -2 : -1;
      else if (esDudoso(n)) {
        if (decimal === 'duda') return null;
        const esDecimal = decimal ? decimal === signo : siDuda === 'decimales';
        if (!esDecimal) corte = -1;
      }
    }
    if (corte === -2) return null;
    const miles = corte < 0 ? n : n.slice(0, corte);
    // Los miles van de tres en tres: «12.34,5» no es un número.
    if (/[.,]/.test(miles) && !/^\d{1,3}([.,])\d{3}(?:\1\d{3})*$/.test(miles)) return null;
    entera = miles.replace(/[.,]/g, '');
    resto = corte < 0 ? '' : n.slice(corte + 1);
  }
  const cifras = resto.padEnd(decimales + 1, '0');
  const valor = Number(`${entera || '0'}${cifras.slice(0, decimales)}`) + (cifras[decimales]! >= '5' ? 1 : 0);
  if (!Number.isSafeInteger(valor)) return null;
  return negativo && valor ? -valor : valor;
}

const SIMBOLOS: [RegExp, string][] = [[/€|\beur(os?)?\b/i, 'EUR'], [/£|\bgbp\b/i, 'GBP'], [/\$|\busd\b/i, 'USD']];

/** Las que también se escriben con «$». */
const CON_DOLAR = ['MXN', 'ARS', 'CLP', 'COP', 'UYU', 'DOP', 'CAD', 'AUD', 'NZD', 'HKD', 'SGD'];

/** `propia`: la moneda de quien importa. Un «$» a secas es la suya si se escribe así. */
const monedaDe = (celda: Celda, propia: string): string | null => {
  const t = String(celda ?? '');
  const moneda = SIMBOLOS.find(([s]) => s.test(t))?.[1] ?? null;
  return moneda === 'USD' && CON_DOLAR.includes(propia) && !/\busd\b|\bus\$/i.test(t) ? propia : moneda;
};

/** La moneda de los símbolos de una columna, si todos dicen la misma. */
export function monedaDeColumna(celdas: Celda[], propia: string): string | null {
  const vistas = new Set(celdas.map((c) => monedaDe(c, propia)).filter((m) => m !== null));
  return vistas.size === 1 ? [...vistas][0]! : null;
}

// --- Tipo de apunte ---

const PALABRAS: [Tipo, RegExp][] = [
  ['reparacion', /\b(repara\w*|averia\w*|rotura|repair\w*|embrague|alternador|bomba)\b/],
  ['mantenimiento', /\b(mantenimiento|maintenance|service|servicio|revision|aceite|filtros?|neumaticos?|ruedas?|cubiertas?|pastillas?|frenos?|discos?|bateria|correa|bujias?|liquidos?|refrigerante|escobillas?|alineado|equilibrado)\b/],
  ['gasto', /\b(gastos?|seguro|itv|impuestos?|ivtm|peajes?|parking|aparcamiento|multas?|lavado|tasas?|accesorios?|tax|insurance|toll|adblue)\b/],
  ['repostaje', /\b(repostajes?|repostar|gasolina|gasoil|gasoleo|diesel|combustible|fuel|gas|recarga|glp)\b/],
  ['lectura', /\b(lectura|kilometraje|odometer)\b/]
];

export function tipoPorTexto(texto: string): Tipo | null {
  const t = llano(texto);
  return PALABRAS.find(([, si]) => si.test(t))?.[0] ?? null;
}

// --- Filas ---

export interface Opciones {
  destinos: Destino[];
  orden: OrdenFecha;
  /** Para las filas que no digan qué son. */
  tipo: Tipo;
  /** Si el tipo se busca también en el título («Cambio de aceite»). En LubeLogger no: lo dice la pestaña. */
  adivinarTipo: boolean;
  unidadDistancia: Unidad;
  unidadCantidad: UnidadCantidad;
  moneda: string;
  /** Si los repostajes llenaron el depósito, cuando ninguna columna lo dice. */
  lleno: boolean | null;
  /** Solo las filas de este vehículo, si el archivo trae varios. */
  vehiculo: string | null;
  /** LubeLogger pone un cero cuando no se apuntaron los kilómetros. */
  ceroEsSinKm: boolean;
  /** El Excel cuenta los días desde 1904. */
  desde1904: boolean;
  /** Qué es «1.234» si la columna no lo aclara. */
  tresCifras: { importe: 'miles' | 'decimales'; cantidad: 'miles' | 'decimales' };
}

export interface Leida {
  n: number;
  /** `null`: no se puede importar, y `motivo` dice por qué. */
  registro: Nuevo | null;
  motivo: string;
  /** Ya estaba apuntado en Systauto. */
  repetida: boolean;
  /** Coincide con uno ya apuntado de otro tipo: puede ser el mismo o no. */
  parecida: boolean;
}

export function columna(filas: Fila[], destinos: Destino[], destino: Destino): Celda[] {
  const i = destinos.indexOf(destino);
  return i < 0 ? [] : filas.map((f) => f.celdas[i] ?? null);
}

/** Los vehículos que nombra el archivo, si lleva una columna para eso. */
export const vehiculosDe = (filas: Fila[], destinos: Destino[]): string[] => [
  ...new Set(columna(filas, destinos, 'vehiculo').flatMap((c) => (c === null ? [] : [String(c).trim()])))
];

const SIN_DATO = /^\s*(?:[-–—]+|n\/?a|null)?\s*$/i;
const SI = /^(si|s|x|yes|y|true|verdadero|1|lleno|full)$/;
const NO = /^(no|n|false|falso|0|parcial|partial)$/;

function siONo(celda: Celda): boolean | null {
  const t = llano(String(celda ?? ''));
  return SI.test(t) ? true : NO.test(t) ? false : null;
}

/** Texto como lo enseña un Excel en español, sin caracteres de control. */
const textoDe = (celda: Celda, saltos = false): string =>
  (typeof celda === 'number'
    ? celda.toLocaleString('es-ES', { useGrouping: false, maximumFractionDigits: 6 })
    : (celda ?? '')
  )
    .replace(/\r\n?/g, '\n')
    .replace(saltos ? /[^\P{Cc}\n\t]/gu : /\p{Cc}+/gu, saltos ? '' : ' ')
    .trim();

export function convertirFilas(filas: Fila[], cabecera: Celda[], o: Opciones): Leida[] {
  const decimales = {
    importe: signoDecimal(columna(filas, o.destinos, 'importe')),
    cantidad: signoDecimal(columna(filas, o.destinos, 'cantidad')),
    odometro: signoDecimal(columna(filas, o.destinos, 'odometro'))
  };
  // Con un solo signo en toda la columna manda la moneda elegida («$» puede ser de muchos países).
  const signos = new Set(columna(filas, o.destinos, 'importe').map((c) => monedaDe(c, o.moneda)).filter(Boolean));
  const conCantidad = o.destinos.includes('lleno') || o.destinos.includes('parcial');

  return filas.flatMap((fila): Leida[] => {
    const celda = (d: Destino): Celda => {
      const i = o.destinos.indexOf(d);
      const c = i < 0 ? null : (fila.celdas[i] ?? null);
      return typeof c === 'string' && SIN_DATO.test(c) ? null : c;
    };
    const mal = (motivo: string): Leida[] => [{ n: fila.n, registro: null, motivo, repetida: false, parecida: false }];

    if (o.vehiculo !== null && String(celda('vehiculo') ?? '').trim() !== o.vehiculo) return [];

    const fechaEscrita = celda('fecha');
    if (fechaEscrita === null) return mal('No tiene fecha');
    // Un error de Excel no es una celda vacía: sin el dato, el apunte entraría incompleto y nadie lo notaría.
    const rota = o.destinos.findIndex((d, i) => d !== 'a_notas' && d !== 'nada' && esIlegible(fila.celdas[i] ?? null));
    if (rota >= 0) return mal(`En «${textoDe(cabecera[rota] ?? null) || `Columna ${rota + 1}`}» pone ${textoDe(fila.celdas[rota]!)}`);
    const fecha = leerFecha(fechaEscrita, o.orden, o.desde1904);
    if (!fecha && o.orden === 'mezcla' && leerFecha(fechaEscrita, 'dia')) {
      return mal(`No se sabe qué es el día y qué el mes en «${textoDe(fechaEscrita)}»`);
    }
    if (!fecha) return mal(`No se entiende la fecha «${textoDe(fechaEscrita)}»`);

    const importeEscrito = celda('importe');
    const importe = importeEscrito === null ? null : leerNumero(importeEscrito, 2, decimales.importe, o.tresCifras.importe);
    if (importeEscrito !== null && importe === null) return mal(`No se entiende el importe «${textoDe(importeEscrito)}»`);
    if (importe !== null && importe < 0) return mal('El importe es negativo');
    if (importe !== null && importe > 10_000_000_000) return mal('El importe es demasiado grande');

    const cantidadEscrita = celda('cantidad');
    let cantidad = cantidadEscrita === null ? null : leerNumero(cantidadEscrita, 3, decimales.cantidad, o.tresCifras.cantidad);
    if (cantidadEscrita !== null && cantidad === null) return mal(`No se entiende la cantidad «${textoDe(cantidadEscrita)}»`);
    if (cantidad === 0) cantidad = null;
    if (cantidad !== null && (cantidad < 0 || cantidad > 10_000_000)) return mal('La cantidad no es posible');

    const kmEscritos = celda('odometro');
    const kmConDecimal = kmEscritos === null ? null : leerNumero(kmEscritos, 1, decimales.odometro, 'miles');
    if (kmEscritos !== null && kmConDecimal === null) return mal(`No se entienden los kilómetros «${textoDe(kmEscritos)}»`);
    let odometro = kmConDecimal === null ? null : Math.floor(kmConDecimal / 10);
    if (odometro === 0 && o.ceroEsSinKm) odometro = null;
    if (odometro !== null && (odometro < 0 || odometro > 10_000_000)) return mal('Los kilómetros no son posibles');

    let moneda = o.moneda;
    const escrita = celda('moneda');
    if (escrita !== null) {
      const codigo = monedaDe(escrita, o.moneda) ?? textoDe(escrita).toUpperCase();
      if (!/^[A-Z]{3}$/.test(codigo)) return mal(`No se entiende la moneda «${textoDe(escrita)}»`);
      moneda = codigo;
    } else if (signos.size > 1) moneda = monedaDe(importeEscrito, o.moneda) ?? o.moneda;

    let titulo: string | null = textoDe(celda('titulo')) || null;
    let proveedor: string | null = textoDe(celda('proveedor')) || null;
    const notas: string[] = [textoDe(celda('notas'), true)];
    // Lo que no cabe se guarda entero en las notas.
    if (titulo && [...titulo].length > 200) {
      notas.push(titulo);
      titulo = `${[...titulo].slice(0, 199).join('')}…`;
    }
    if (proveedor && [...proveedor].length > 200) {
      notas.push(proveedor);
      proveedor = `${[...proveedor].slice(0, 199).join('')}…`;
    }

    const tipoEscrito = textoDe(celda('tipo'));
    const conocido = tipoPorTexto(tipoEscrito);
    if (tipoEscrito && !conocido) notas.push(`${textoDe(cabecera[o.destinos.indexOf('tipo')] ?? '') || 'Tipo'}: ${tipoEscrito}`);
    const vacia = importe === null && !titulo && cantidad === null;
    const tipo: Tipo =
      conocido ??
      (cantidad !== null ? 'repostaje' : null) ??
      (o.adivinarTipo && titulo ? tipoPorTexto(titulo) : null) ??
      (vacia && odometro !== null ? 'lectura' : o.tipo);
    if (tipo === 'lectura' && odometro === null) return mal('Es una lectura sin kilómetros');

    let lleno: boolean | null = null;
    if (tipo === 'repostaje') {
      const parcial = siONo(celda('parcial'));
      lleno = conCantidad ? (siONo(celda('lleno')) ?? (parcial === null ? null : !parcial)) : o.lleno;
      if (siONo(celda('falta_uno'))) {
        // Sin saber cuánto entró en el que falta, el consumo saldría falso: el servidor corta ahí el cálculo.
        lleno = null;
        notas.push('Antes de este falta un repostaje sin apuntar.');
      }
    }

    o.destinos.forEach((d, i) => {
      const c = fila.celdas[i] ?? null;
      if (d !== 'a_notas' || c === null || (typeof c === 'string' && SIN_DATO.test(c))) return;
      const nombre = textoDe(cabecera[i] ?? null).replace(/^extrafield_/i, '');
      notas.push(nombre ? `${nombre}: ${textoDe(c, true)}` : textoDe(c, true));
    });
    const nota = notas.filter(Boolean).join('\n');
    if ([...nota].length > 5000) return mal('Las notas pasan de 5000 caracteres');
    if (vacia && odometro === null && !nota) return mal('Solo tiene la fecha');

    return [{
      n: fila.n,
      motivo: '',
      repetida: false,
      parecida: false,
      registro: {
        tipo, fecha, titulo, proveedor, notas: nota || null, odometro,
        unidad_distancia: o.unidadDistancia,
        importe_centimos: importe,
        moneda: importe === null ? null : moneda,
        cantidad_milesimas: cantidad,
        unidad_cantidad: cantidad === null ? null : o.unidadCantidad,
        deposito_lleno: lleno
      }
    }];
  });
}

// --- Repetidas ---

type Comparable = Pick<
  Registro,
  'tipo' | 'fecha' | 'titulo' | 'proveedor' | 'notas' | 'odometro' | 'unidad_distancia' | 'importe_centimos' | 'moneda' | 'cantidad_milesimas' | 'unidad_cantidad'
>;

const km = (r: Comparable) => (r.odometro === null ? null : convertir(r.odometro, r.unidad_distancia, 'km'));

/**
 * Del mismo día, sin mirar el tipo. Lo que falta en uno de los dos no cuenta en contra, pero hacen falta al menos dos
 * datos iguales, o que lo escrito sea idéntico.
 */
function esElMismo(a: Comparable, b: Comparable): boolean {
  let iguales = 0;
  const datos: [unknown, unknown][] = [
    [a.importe_centimos === null ? null : `${a.importe_centimos} ${a.moneda}`, b.importe_centimos === null ? null : `${b.importe_centimos} ${b.moneda}`],
    [a.cantidad_milesimas === null ? null : `${a.cantidad_milesimas} ${a.unidad_cantidad}`, b.cantidad_milesimas === null ? null : `${b.cantidad_milesimas} ${b.unidad_cantidad}`],
    [km(a), km(b)]
  ];
  for (const [x, y] of datos) {
    if (x === null || y === null) continue;
    if (x !== y) return false;
    iguales++;
  }
  // Sin importe, cantidad ni kilómetros en ninguno, solo queda el texto.
  if (datos.every(([x, y]) => x === null && y === null)) {
    return a.titulo === b.titulo && a.proveedor === b.proveedor && a.notas === b.notas;
  }
  if (!a.titulo || !b.titulo) return iguales >= 2;
  // Dos trabajos distintos de la misma visita al taller pueden costar lo mismo.
  return llano(a.titulo) === llano(b.titulo) ? iguales >= 1 : iguales === 3;
}

/** Marca las que ya están apuntadas. Cada apunte solo tapa una fila: dos peajes iguales el mismo día son dos. */
export function marcarRepetidas(leidas: Leida[], apuntados: Comparable[]): Leida[] {
  const porDia = Map.groupBy(apuntados, (r) => r.fecha);
  const libres = new Map([...porDia].map(([dia, rs]) => [dia, [...rs]]));
  const marcadas = leidas.map((l) => {
    const r = l.registro;
    if (!r) return l;
    if (r.tipo === 'lectura') {
      // LubeLogger apunta además una lectura por cada trabajo: si esos kilómetros ya están ese día, sobra.
      return porDia.get(r.fecha)?.some((a) => km(a) === km(r)) ? { ...l, repetida: true } : l;
    }
    const delDia = libres.get(r.fecha) ?? [];
    const i = delDia.findIndex((a) => a.tipo === r.tipo && esElMismo(r, a));
    if (i < 0) return l;
    delDia.splice(i, 1);
    return { ...l, repetida: true };
  });
  // El tipo a veces se supone: si solo falla eso, se dice, pero no se deja fuera sin preguntar.
  return marcadas.map((l) =>
    l.registro && !l.repetida && libres.get(l.registro.fecha)?.some((a) => esElMismo(l.registro!, a)) ? { ...l, parecida: true } : l
  );
}

/** Cosas que se pueden importar pero conviene mirar antes. */
export function avisosDe(leidas: Leida[], hoy: string): string[] {
  const filas = leidas.filter((l) => l.registro && !l.repetida) as (Leida & { registro: Nuevo })[];
  const lista = (ns: number[]) =>
    `${ns.length === 1 ? 'Fila' : 'Filas'} ${ns.slice(0, 5).join(', ')}${ns.length > 5 ? ` y ${ns.length - 5} más` : ''}`;
  const avisos: string[] = [];

  const futuras = filas.filter((l) => l.registro.fecha > hoy).map((l) => l.n);
  if (futuras.length) avisos.push(`${lista(futuras)}: la fecha aún no ha llegado.`);

  const parecidas = filas.filter((l) => l.parecida).map((l) => l.n);
  if (parecidas.length) {
    avisos.push(`${lista(parecidas)}: ya hay un apunte parecido de otro tipo. Si es el mismo, desmárcalo aquí para no tenerlo dos veces.`);
  }

  const bajan: number[] = [];
  let anterior: Nuevo | null = null;
  const conKm = filas.filter((l) => l.registro.odometro !== null);
  for (const l of conKm.sort((a, b) => a.registro.fecha.localeCompare(b.registro.fecha) || a.registro.odometro! - b.registro.odometro!)) {
    if (anterior && l.registro.odometro! < anterior.odometro!) bajan.push(l.n);
    anterior = l.registro;
  }
  if (bajan.length) avisos.push(`${lista(bajan)}: hay menos kilómetros que en la fecha anterior.`);

  const vistas = new Set<string>();
  const gemelas = filas.filter((l) => {
    const clave = JSON.stringify(l.registro);
    return vistas.has(clave) || !vistas.add(clave);
  });
  if (gemelas.length) avisos.push(`${lista(gemelas.map((l) => l.n))}: igual que otra fila del archivo. Se importan todas.`);
  return avisos;
}
