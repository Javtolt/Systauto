// Cálculos y textos, sin nada de la pantalla: se prueban con `npm test`.
import type { Aviso, Registro, Unidad } from './modelos.ts';

const ES = 'es-ES';
const PALETA = ['#2B50D8', '#B8432F', '#2F6B4F', '#6B4FD8', '#B7791F', '#1F6F8B'] as const;

/** Color de un vehículo a partir de su id: la misma regla que en las apps (docs/diseno-apps.md). */
export function colorVehiculo(id: string): string {
  const inicio = id.replaceAll('-', '').slice(0, 8);
  const n = /^[0-9a-f]{8}$/i.test(inicio) ? parseInt(inicio, 16) : 0;
  return PALETA[n % PALETA.length]!;
}

/** La fecha del calendario de quien mira, no la de UTC. */
export function hoyLocal(ahora = new Date()): string {
  const dos = (n: number) => String(n).padStart(2, '0');
  return `${ahora.getFullYear()}-${dos(ahora.getMonth() + 1)}-${dos(ahora.getDate())}`;
}

const enUtc = (fecha: string) => new Date(`${fecha}T00:00:00Z`);

export function diasHasta(fecha: string, hoy: string): number {
  return Math.round((enUtc(fecha).getTime() - enUtc(hoy).getTime()) / 86_400_000);
}

export function textoFecha(fecha: string): string {
  return enUtc(fecha).toLocaleDateString(ES, { day: 'numeric', month: 'short', year: 'numeric', timeZone: 'UTC' });
}

/** Pasa de km a millas o al revés, sin decimales y hacia abajo, como el servidor. */
export function convertir(valor: number, de: Unidad, a: Unidad): number {
  if (de === a) return valor;
  return de === 'mi' ? Math.floor((valor * 1_609_344) / 1_000_000) : Math.floor((valor * 1_000_000) / 1_609_344);
}

export function distancia(valor: number, unidad: Unidad): string {
  return `${valor.toLocaleString(ES, { useGrouping: 'always' })} ${unidad}`;
}

/** El cuentakilómetros más alto apuntado, en la unidad del vehículo. */
export function odometroActual(registros: Registro[], unidad: Unidad): number | null {
  const lecturas = registros.flatMap((r) =>
    r.odometro === null ? [] : [convertir(r.odometro, r.unidad_distancia, unidad)]
  );
  return lecturas.length ? Math.max(...lecturas) : null;
}

/** Siempre con dos decimales: se guardan centésimas también en monedas que no las usan, como el yen. */
export function importe(centimos: number, moneda: string): string {
  return (centimos / 100).toLocaleString(ES, {
    style: 'currency', currency: moneda, useGrouping: 'always', minimumFractionDigits: 2, maximumFractionDigits: 2
  });
}

export interface Gasto {
  moneda: string;
  total: number;
  mantenimiento: number;
  combustible: number;
  otros: number;
}

/** Gasto en céntimos enteros: uno por moneda (nunca se suman), con la de la cuenta delante. */
export function gasto(registros: Registro[], principal: string): Gasto[] {
  const vacio = (moneda: string): Gasto => ({ moneda, total: 0, mantenimiento: 0, combustible: 0, otros: 0 });
  const porMoneda = new Map([[principal, vacio(principal)]]);
  for (const r of registros) {
    if (r.importe_centimos === null || !r.moneda) continue;
    const suma = porMoneda.get(r.moneda) ?? vacio(r.moneda);
    const parte =
      r.tipo === 'repostaje' ? 'combustible' : r.tipo === 'mantenimiento' || r.tipo === 'reparacion' ? 'mantenimiento' : 'otros';
    suma[parte] += r.importe_centimos;
    suma.total += r.importe_centimos;
    porMoneda.set(r.moneda, suma);
  }
  return [...porMoneda.values()];
}

/** `mes` es «2026-12». */
export const gastoDelMes = (registros: Registro[], principal: string, mes: string): Gasto[] =>
  gasto(registros.filter((r) => r.fecha.startsWith(mes)), principal);

/** El último año hasta hoy, sin lo que esté apuntado con fecha futura. */
export function gastoDelAnio(registros: Registro[], principal: string, hoy: string): Gasto[] {
  const desde = restarMeses(hoy, 12);
  return gasto(registros.filter((r) => r.fecha > desde && r.fecha <= hoy), principal);
}

/** Los últimos `n` meses, el de `hoy` al final: «2026-12». */
export const ultimosMeses = (hoy: string, n: number): string[] =>
  Array.from({ length: n }, (_, i) => restarMeses(`${hoy.slice(0, 7)}-01`, n - 1 - i).slice(0, 7));

/** `mes` es «2026-12». */
export function nombreMes(mesDelAnio: string, largo: 'long' | 'short' = 'long'): string {
  const mes = enUtc(`${mesDelAnio}-01`).toLocaleDateString(ES, { month: largo, timeZone: 'UTC' });
  return mes.charAt(0).toUpperCase() + mes.slice(1);
}

export type Pieza = 'itv' | 'seguro' | 'aceite' | 'frenos' | 'ruedas' | 'bateria' | 'otra';

export const NOMBRE_PIEZA: Record<Exclude<Pieza, 'otra'>, string> = {
  itv: 'ITV',
  seguro: 'Seguro',
  aceite: 'Aceite',
  frenos: 'Frenos',
  ruedas: 'Ruedas',
  bateria: 'Batería'
};

const PALABRAS: [string, Pieza][] = [
  ['aceite', 'aceite'],
  ['freno', 'frenos'],
  ['pastilla', 'frenos'],
  ['rueda', 'ruedas'],
  ['neumatico', 'ruedas'],
  ['cubierta', 'ruedas'],
  ['bateria', 'bateria']
];

/** Qué dibujo lleva un aviso: por su tipo o, si es de mantenimiento, por la primera palabra conocida del título. */
export function pieza(aviso: Aviso): Pieza {
  if (aviso.tipo === 'itv' || aviso.tipo === 'seguro') return aviso.tipo;
  if (aviso.tipo !== 'mantenimiento' && aviso.tipo !== 'otro') return 'otra';
  const titulo = aviso.titulo.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase();
  for (const palabra of titulo.split(/[^\p{L}\p{N}]+/u)) {
    const encontrada = PALABRAS.find(([inicio]) => palabra.startsWith(inicio));
    if (encontrada) return encontrada[1];
  }
  return 'otra';
}

/** La misma fecha `meses` antes, o el último día del mes si ese día no existe. */
function restarMeses(fecha: string, meses: number): string {
  const [anio, mes, dia] = fecha.split('-').map(Number) as [number, number, number];
  const ultimo = new Date(Date.UTC(anio, mes - meses, 0)).getUTCDate();
  return new Date(Date.UTC(anio, mes - 1 - meses, Math.min(dia, ultimo))).toISOString().slice(0, 10);
}

function textoDias(dias: number): string {
  if (dias === 0) return 'hoy';
  if (dias <= 60) return `en ${dias} ${dias === 1 ? 'día' : 'días'}`;
  const meses = Math.round(dias / 30.44);
  return meses < 24 ? `en ${meses} meses` : `en ${Math.round(dias / 365.25)} años`;
}

export interface Resta {
  /** De 0 (vencido) a 1 (recién hecho); `null` si faltan los kilómetros del vehículo para saberlo. */
  parte: number | null;
  texto: string;
}

/** Cuánto queda hasta que toque. Es tiempo o distancia, no el desgaste real de la pieza. */
export function resta(aviso: Aviso, hoy: string): Resta {
  if (aviso.estado === 'vencido') return { parte: 0, texto: 'vencido' };
  const opciones: { parte: number; texto: string }[] = [];
  if (aviso.proxima_fecha) {
    const dias = diasHasta(aviso.proxima_fecha, hoy);
    const total = aviso.cada_meses ? diasHasta(aviso.proxima_fecha, restarMeses(aviso.proxima_fecha, aviso.cada_meses)) : 365;
    opciones.push({ parte: dias / total, texto: textoDias(dias) });
  }
  if (aviso.proximo_odometro !== null && aviso.odometro_actual !== null) {
    const faltan = aviso.proximo_odometro - aviso.odometro_actual;
    const total = aviso.cada_distancia ?? (aviso.unidad_distancia === 'mi' ? 9_000 : 15_000);
    opciones.push({ parte: faltan / total, texto: `en ${distancia(faltan, aviso.unidad_distancia)}` });
  }
  if (!opciones.length) {
    const km = aviso.proximo_odometro;
    return { parte: null, texto: km === null ? '' : `a los ${distancia(km, aviso.unidad_distancia)}` };
  }
  const menor = opciones.reduce((a, b) => (b.parte < a.parte ? b : a));
  // Una pieza vacía solo puede querer decir que ha vencido.
  return { parte: Math.min(1, Math.max(0.04, menor.parte)), texto: menor.texto };
}

/** Cuándo toca exactamente: «3 ene 2027 o 150.000 km». */
export function cuandoToca(aviso: Aviso): string {
  return [
    aviso.proxima_fecha && textoFecha(aviso.proxima_fecha),
    aviso.proximo_odometro !== null && distancia(aviso.proximo_odometro, aviso.unidad_distancia)
  ].filter(Boolean).join(' o ');
}

/** «Cada 12 meses o 15.000 km»; vacío si no se repite. */
export function cadaCuanto(aviso: Aviso): string {
  const meses = aviso.cada_meses;
  const partes = [
    meses && (meses % 12 ? `${meses} ${meses === 1 ? 'mes' : 'meses'}` : `${meses / 12} ${meses === 12 ? 'año' : 'años'}`),
    aviso.cada_distancia && distancia(aviso.cada_distancia, aviso.unidad_distancia)
  ].filter(Boolean);
  return partes.length ? `Cada ${partes.join(' o ')}` : '';
}

const URGENCIA = { vencido: 0, pronto: 1, al_dia: 2 } as const;

/** Primero lo vencido y lo cercano; dentro de cada grupo, lo que menos deje, y al final lo que no se sabe. */
export function porUrgencia(avisos: Aviso[], hoy: string): Aviso[] {
  const parte = (a: Aviso) => resta(a, hoy).parte ?? 2;
  return [...avisos].sort((a, b) => URGENCIA[a.estado] - URGENCIA[b.estado] || parte(a) - parte(b));
}

/** Tope de la aguja: el primero en el que quepan todos los valores. */
export function topeAguja(valores: number[], unidad: 'l' | 'kwh'): number {
  const topes = unidad === 'l' ? [12, 20, 30, 50] : [30, 50, 100];
  return topes.find((t) => valores.every((v) => v <= t)) ?? topes.at(-1)!;
}

export const decimal = (n: number): string =>
  n.toLocaleString(ES, { minimumFractionDigits: 1, maximumFractionDigits: 1 });

export const unidadConsumo = (unidad: 'l' | 'kwh'): string => (unidad === 'l' ? 'l/100 km' : 'kWh/100 km');

/** Las bicis y los patinetes no llevan consumo. */
export const conConsumo = (v: { tipo?: string | null }): boolean => v.tipo !== 'bicicleta' && v.tipo !== 'patinete';

const UNIDADES: Record<string, string> = { l: 'l', gal_us: 'gal (EE. UU.)', gal_uk: 'gal (R. U.)', kwh: 'kWh' };

export const unidadCantidad = (unidad: string): string => UNIDADES[unidad] ?? unidad;

export function cantidad(milesimas: number, unidad: string): string {
  return `${(milesimas / 1000).toLocaleString(ES, { maximumFractionDigits: 3 })} ${unidadCantidad(unidad)}`;
}

const TIPOS: Record<string, string> = {
  repostaje: 'Repostaje',
  mantenimiento: 'Mantenimiento',
  reparacion: 'Reparación',
  gasto: 'Gasto',
  lectura: 'Lectura de km'
};

export const tipoRegistro = (tipo: string): string => TIPOS[tipo] ?? tipo;

/** Marca, modelo y año; `null` si no añade nada al nombre. */
export function detalleVehiculo(v: {
  nombre: string;
  marca: string | null;
  modelo: string | null;
  anio: number | null;
}): string | null {
  const modelo = [v.marca, v.modelo].filter(Boolean).join(' ');
  const partes = [modelo.toLowerCase() === v.nombre.toLowerCase() ? '' : modelo, v.anio ? String(v.anio) : ''];
  return partes.filter(Boolean).join(' · ') || null;
}

/** Registros cuyo título, taller o notas contienen lo escrito, sin mirar mayúsculas ni tildes. */
export function buscar(registros: Registro[], texto: string): Registro[] {
  const llano = (t: string) => t.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase();
  const buscado = llano(texto.trim());
  if (!buscado) return registros;
  return registros.filter((r) =>
    llano([r.titulo, tipoRegistro(r.tipo), r.proveedor, r.notas].filter(Boolean).join(' ')).includes(buscado)
  );
}
