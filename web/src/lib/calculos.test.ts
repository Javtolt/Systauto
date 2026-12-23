import assert from 'node:assert/strict';
import { test } from 'node:test';
import * as c from './calculos.ts';
import type { Aviso, Registro } from './modelos.ts';

const registro = (r: Partial<Registro>): Registro => ({
  id: 'r', vehiculo_id: 'v', tipo: 'gasto', fecha: '2026-12-10', titulo: null, proveedor: null, notas: null,
  odometro: null, unidad_distancia: 'km', importe_centimos: null, moneda: null, cantidad_milesimas: null,
  unidad_cantidad: null, deposito_lleno: null, ...r
});
const aviso = (a: Partial<Aviso>): Aviso => ({
  id: 'a', vehiculo_id: 'v', tipo: 'itv', titulo: 'ITV', proxima_fecha: null, proximo_odometro: null, cada_meses: null, cada_distancia: null,
  notas: null, antelacion_dias: 30, antelacion_distancia: 1000, unidad_distancia: 'km', odometro_actual: null, estado: 'al_dia', ...a
});

test('el color sale del id con la regla de las apps', () => {
  assert.equal(c.colorVehiculo('00000000-0000-0000-0000-000000000000'), '#2B50D8');
  assert.equal(c.colorVehiculo('00000005-0000-0000-0000-000000000000'), '#1F6F8B');
  assert.equal(c.colorVehiculo('FFFFFFFF-0000-0000-0000-000000000000'), '#6B4FD8');
  assert.equal(c.colorVehiculo('no-es-un-id'), '#2B50D8');
});

test('hoy es el día del calendario local', () => {
  assert.equal(c.hoyLocal(new Date(2026, 0, 5, 0, 30)), '2026-01-05');
  assert.equal(c.hoyLocal(new Date(2026, 11, 31, 23, 59)), '2026-12-31');
});

test('las millas se pasan hacia abajo, como en el servidor', () => {
  assert.equal(c.convertir(100, 'mi', 'km'), 160);
  assert.equal(c.convertir(160, 'km', 'mi'), 99);
  assert.equal(c.convertir(1_000_000, 'mi', 'km'), 1_609_344);
  assert.equal(c.convertir(7, 'km', 'km'), 7);
});

test('el cuentakilómetros es la lectura más alta, no la última', () => {
  const lecturas = [registro({ odometro: 100 }), registro({ odometro: 100, unidad_distancia: 'mi' }), registro({})];
  assert.equal(c.odometroActual(lecturas, 'km'), 160);
  assert.equal(c.odometroActual([registro({})], 'km'), null);
});

test('el gasto es solo de este mes, por partes y sin mezclar monedas', () => {
  const lista = [
    registro({ tipo: 'repostaje', fecha: '2026-01-31', importe_centimos: 10, moneda: 'EUR' }),
    registro({ tipo: 'reparacion', fecha: '2026-01-01', importe_centimos: 20, moneda: 'EUR' }),
    registro({ tipo: 'gasto', fecha: '2026-01-02', importe_centimos: 999, moneda: 'USD' }),
    registro({ fecha: '2025-12-31', importe_centimos: 5, moneda: 'EUR' }),
    registro({ fecha: '2025-01-02', importe_centimos: 5, moneda: 'EUR' })
  ];
  assert.deepEqual(c.gastoDelMes(lista, 'EUR', '2026-01'), [
    { moneda: 'EUR', total: 30, mantenimiento: 20, combustible: 10, otros: 0 },
    { moneda: 'USD', total: 999, mantenimiento: 0, combustible: 0, otros: 999 }
  ]);
  assert.equal(c.gastoDelMes([], 'EUR', '2026-01')[0]!.total, 0);
});

test('cada aviso lleva su pieza', () => {
  const de = (titulo: string, tipo = 'mantenimiento') => c.pieza(aviso({ titulo, tipo }));
  assert.equal(de('lo que sea', 'itv'), 'itv');
  assert.equal(de('Cambio de aceite'), 'aceite');
  assert.equal(de('NEUMÁTICOS delanteros'), 'ruedas');
  assert.equal(de('Pastillas y aceite'), 'frenos');
  assert.equal(de('Batería', 'otro'), 'bateria');
  assert.equal(de('Correa'), 'otra');
  assert.equal(de('Afrenos'), 'otra');
  assert.equal(de('Ruedas', 'impuesto'), 'otra');
});

test('cuánto queda de cada aviso', () => {
  const hoy = '2026-12-22';
  const de = (a: Partial<Aviso>) => c.resta(aviso(a), hoy);
  assert.deepEqual(de({ proxima_fecha: '2026-12-22', cada_meses: 12 }), { parte: 0.04, texto: 'hoy' });
  assert.equal(de({ proxima_fecha: '2026-12-23' }).texto, 'en 1 día');
  assert.equal(de({ proxima_fecha: '2027-02-20' }).texto, 'en 60 días');
  assert.equal(de({ proxima_fecha: '2027-07-22' }).texto, 'en 7 meses');
  assert.equal(de({ proxima_fecha: '2028-12-22' }).texto, 'en 2 años');
  assert.equal(de({ proxima_fecha: '2027-12-22' }).parte, 1);
  // Del 31 de agosto, seis meses antes es el 28 de febrero: 184 días.
  assert.equal(de({ proxima_fecha: '2027-08-31', cada_meses: 6 }).parte, 1);
  assert.deepEqual(de({ proximo_odometro: 9000, odometro_actual: 7500 }), { parte: 0.1, texto: 'en 1.500 km' });
  assert.equal(de({ proximo_odometro: 9000, odometro_actual: 4500, unidad_distancia: 'mi' }).parte, 0.5);
  // Con las dos cosas manda lo que menos deje.
  assert.equal(
    de({ proxima_fecha: '2027-01-01', cada_meses: 12, proximo_odometro: 9000, odometro_actual: 1000, cada_distancia: 10000 }).texto,
    'en 10 días'
  );
  assert.deepEqual(de({ proximo_odometro: 77800 }), { parte: null, texto: 'a los 77.800 km' });
  assert.deepEqual(de({ proxima_fecha: '2026-12-01', estado: 'vencido' }), { parte: 0, texto: 'vencido' });
});

test('primero lo más urgente y al final lo que no se sabe', () => {
  const lista = [
    aviso({ id: 'sin-km', proximo_odometro: 5000 }),
    aviso({ id: 'lejos', proxima_fecha: '2027-11-01' }),
    aviso({ id: 'medio', proxima_fecha: '2027-05-01' }),
    aviso({ id: 'pronto', proxima_fecha: '2027-01-01', estado: 'pronto' }),
    aviso({ id: 'vencido', proxima_fecha: '2026-01-01', estado: 'vencido' })
  ];
  assert.deepEqual(
    c.porUrgencia(lista, '2026-12-22').map((a) => a.id),
    ['vencido', 'pronto', 'medio', 'lejos', 'sin-km']
  );
});

test('la aguja cambia de tope cuando algo no cabe', () => {
  assert.equal(c.topeAguja([5.6, 12], 'l'), 12);
  assert.equal(c.topeAguja([5.6, 12.1], 'l'), 20);
  assert.equal(c.topeAguja([80], 'l'), 50);
  assert.equal(c.topeAguja([18], 'kwh'), 30);
});

test('el detalle no repite el nombre', () => {
  const v = { nombre: 'Marca Uno', marca: 'Marca', modelo: 'uno', anio: null };
  assert.equal(c.detalleVehiculo(v), null);
  assert.equal(c.detalleVehiculo({ ...v, anio: 2010 }), '2010');
  assert.equal(c.detalleVehiculo({ ...v, nombre: 'Coche de casa' }), 'Marca uno');
});

test('el gasto del último año no cuenta el mismo día del año pasado ni lo futuro', () => {
  const en = (fecha: string) => registro({ fecha, importe_centimos: 1, moneda: 'EUR' });
  const lista = [en('2025-12-22'), en('2025-12-23'), en('2026-12-22'), en('2026-12-23')];
  assert.equal(c.gastoDelAnio(lista, 'EUR', '2026-12-22')[0]!.total, 2);
});

test('los últimos meses cruzan el año y no se saltan febrero', () => {
  assert.deepEqual(c.ultimosMeses('2026-03-31', 4), ['2025-12', '2026-01', '2026-02', '2026-03']);
});

test('se dice cuándo toca y cada cuánto', () => {
  const a = aviso({ proxima_fecha: '2027-01-03', proximo_odometro: 150_000, cada_meses: 12, cada_distancia: 15_000 });
  assert.equal(c.cuandoToca(a), '3 ene 2027 o 150.000 km');
  assert.equal(c.cadaCuanto(a), 'Cada 1 año o 15.000 km');
  assert.equal(c.cadaCuanto(aviso({ cada_meses: 6 })), 'Cada 6 meses');
  assert.equal(c.cadaCuanto(aviso({})), '');
});

test('buscar no mira tildes ni mayúsculas', () => {
  const lista = [registro({ titulo: 'Batería nueva' }), registro({ proveedor: 'Taller Sur' }), registro({ tipo: 'repostaje' })];
  assert.equal(c.buscar(lista, ' BATERIA ').length, 1);
  assert.equal(c.buscar(lista, 'sur').length, 1);
  assert.equal(c.buscar(lista, 'repos').length, 1);
  assert.equal(c.buscar(lista, '').length, 3);
});

test('los importes llevan siempre dos decimales, también en yenes', () => {
  assert.match(c.importe(1234, 'JPY'), /^12,34\s/);
  assert.match(c.importe(1200, 'EUR'), /^12,00\s€$/);
});
