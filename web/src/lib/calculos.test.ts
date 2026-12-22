import assert from 'node:assert/strict';
import { test } from 'node:test';
import * as c from './calculos.ts';
import type { Aviso, Registro } from './modelos.ts';

const registro = (r: Partial<Registro>): Registro => ({
  id: 'r', vehiculo_id: 'v', tipo: 'gasto', fecha: '2026-12-10', titulo: null, proveedor: null, notas: null,
  odometro: null, unidad_distancia: 'km', importe_centimos: null, moneda: null, cantidad_milesimas: null,
  unidad_cantidad: null, ...r
});
const aviso = (a: Partial<Aviso>): Aviso => ({
  id: 'a', vehiculo_id: 'v', tipo: 'itv', titulo: 'ITV', proxima_fecha: null, proximo_odometro: null,
  unidad_distancia: 'km', odometro_actual: null, estado: 'al_dia', ...a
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

test('el gasto suma por mes, cruza el año y no mezcla monedas', () => {
  const lista = [
    registro({ fecha: '2026-01-31', importe_centimos: 10, moneda: 'EUR' }),
    registro({ fecha: '2026-01-01', importe_centimos: 20, moneda: 'EUR' }),
    registro({ fecha: '2025-12-31', importe_centimos: 5, moneda: 'EUR' }),
    registro({ fecha: '2026-01-02', importe_centimos: 999, moneda: 'USD' }),
    registro({ fecha: '2025-01-02', importe_centimos: 999, moneda: 'EUR' })
  ];
  assert.deepEqual(c.gastoPorMes(lista, 'EUR', '2026-01-15', 3), [
    { mes: '2025-11', centimos: 0 },
    { mes: '2025-12', centimos: 5 },
    { mes: '2026-01', centimos: 30 }
  ]);
  assert.deepEqual(c.otrasMonedas(lista, 'EUR', '2026-01-15'), ['USD']);
});

test('cuándo toca un aviso', () => {
  const hoy = '2026-12-22';
  assert.equal(c.cuando(aviso({ proxima_fecha: '2026-12-22' }), hoy), 'hoy');
  assert.equal(c.cuando(aviso({ proxima_fecha: '2026-12-23' }), hoy), 'en 1 día');
  assert.equal(c.cuando(aviso({ proxima_fecha: '2026-12-20' }), hoy), 'hace 2 días');
  assert.equal(c.cuando(aviso({ proximo_odometro: 1000, odometro_actual: 1000 }), hoy), 'ya toca');
  assert.equal(c.cuando(aviso({ proximo_odometro: 1000, odometro_actual: 1300 }), hoy), 'pasado por 300 km');
  assert.equal(
    c.cuando(aviso({ proxima_fecha: '2027-01-01', proximo_odometro: 9000, odometro_actual: 7300 }), hoy),
    'en 10 días o en 1.700 km'
  );
});

test('el detalle no repite el nombre', () => {
  const v = { nombre: 'Marca Uno', marca: 'Marca', modelo: 'uno', anio: null };
  assert.equal(c.detalleVehiculo(v), null);
  assert.equal(c.detalleVehiculo({ ...v, anio: 2010 }), '2010');
  assert.equal(c.detalleVehiculo({ ...v, nombre: 'Coche de casa' }), 'Marca uno');
});
