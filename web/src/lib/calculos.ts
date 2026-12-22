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

export function importe(centimos: number, moneda: string): string {
  return (centimos / 100).toLocaleString(ES, { style: 'currency', currency: moneda, useGrouping: 'always' });
}

export interface GastoMes {
  mes: string;
  centimos: number;
}

/** Suma en céntimos enteros de los últimos `cuantos` meses (del más antiguo al actual), en una sola moneda. */
export function gastoPorMes(registros: Registro[], moneda: string, hoy: string, cuantos = 6): GastoMes[] {
  const [anio, mes] = hoy.split('-').map(Number) as [number, number];
  return Array.from({ length: cuantos }, (_, i) => {
    const clave = new Date(Date.UTC(anio, mes - cuantos + i, 1)).toISOString().slice(0, 7);
    const centimos = registros
      .filter((r) => r.moneda === moneda && r.fecha.startsWith(clave))
      .reduce((suma, r) => suma + (r.importe_centimos ?? 0), 0);
    return { mes: clave, centimos };
  });
}

/** Monedas en las que hay gastos este mes, sin contar `principal`: se enseñan aparte, nunca sumadas. */
export function otrasMonedas(registros: Registro[], principal: string, hoy: string): string[] {
  const mes = hoy.slice(0, 7);
  const usadas = registros.filter((r) => r.importe_centimos !== null && r.moneda && r.fecha.startsWith(mes));
  return [...new Set(usadas.map((r) => r.moneda!))].filter((m) => m !== principal).sort();
}

export function nombreMes(mes: string, formato: 'long' | 'narrow'): string {
  return enUtc(`${mes}-01`).toLocaleDateString(ES, { month: formato, timeZone: 'UTC' });
}

/** Cuánto falta: lo que lleve el aviso (fecha, distancia o las dos). */
export function cuando(aviso: Aviso, hoy: string): string {
  const partes: string[] = [];
  if (aviso.proxima_fecha) {
    const dias = diasHasta(aviso.proxima_fecha, hoy);
    if (dias === 0) partes.push('hoy');
    else if (Math.abs(dias) > 60) partes.push(textoFecha(aviso.proxima_fecha));
    else partes.push(`${dias > 0 ? 'en' : 'hace'} ${Math.abs(dias)} ${Math.abs(dias) === 1 ? 'día' : 'días'}`);
  }
  if (aviso.proximo_odometro !== null) {
    const faltan = aviso.odometro_actual === null ? null : aviso.proximo_odometro - aviso.odometro_actual;
    if (faltan === null) partes.push(`a los ${distancia(aviso.proximo_odometro, aviso.unidad_distancia)}`);
    else if (faltan > 0) partes.push(`en ${distancia(faltan, aviso.unidad_distancia)}`);
    else if (faltan === 0) partes.push('ya toca');
    else partes.push(`pasado por ${distancia(-faltan, aviso.unidad_distancia)}`);
  }
  return partes.join(' o ');
}

export function consumo(por100km: number, unidad: 'l' | 'kwh'): string {
  const cifra = por100km.toLocaleString(ES, { minimumFractionDigits: 1, maximumFractionDigits: 1 });
  return `${cifra} ${unidad === 'l' ? 'l' : 'kWh'}/100 km`;
}

const UNIDADES: Record<string, string> = { l: 'l', gal_us: 'gal (EE. UU.)', gal_uk: 'gal (R. U.)', kwh: 'kWh' };

export function cantidad(milesimas: number, unidad: string): string {
  return `${(milesimas / 1000).toLocaleString(ES, { maximumFractionDigits: 3 })} ${UNIDADES[unidad] ?? unidad}`;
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
