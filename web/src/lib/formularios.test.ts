import assert from 'node:assert/strict';
import { test } from 'node:test';
import * as f from './formularios.ts';
import type { Aviso, Registro, Vehiculo } from './modelos.ts';

const vehiculo: Vehiculo = {
  id: 'v', tipo: 'coche', nombre: 'Coche', marca: null, modelo: null, anio: 2015, combustible: 'diesel',
  unidad_distancia: 'km', matricula: null, bastidor: null, foto_url: null, permiso: 'propietario'
};
const registro: Registro = {
  id: 'r', vehiculo_id: 'v', tipo: 'repostaje', fecha: '2026-12-10', titulo: null, proveedor: 'Gasolinera', notas: 'a\nb',
  odometro: 1200, unidad_distancia: 'mi', importe_centimos: 4505, moneda: 'USD', cantidad_milesimas: 38520,
  unidad_cantidad: 'gal_us', deposito_lleno: false
};
const aviso: Aviso = {
  id: 'a', vehiculo_id: 'v', tipo: 'mantenimiento', titulo: 'Aceite', notas: null, proxima_fecha: '2027-05-01',
  proximo_odometro: 90000, cada_meses: 12, cada_distancia: 15000, unidad_distancia: 'km', antelacion_dias: 15,
  antelacion_distancia: 500, odometro_actual: 80000, estado: 'al_dia'
};

test('los kilómetros son enteros y sus separadores, de miles', () => {
  for (const bien of ['123456', '123.456', '123 456', '123,456', ' 123456 ']) assert.equal(f.kilometros(bien), 123456, bien);
  assert.equal(f.kilometros('0'), 0);
  assert.equal(f.kilometros('10.000.000'), 10_000_000);
  for (const mal of ['', '12345,6', '12.3.4', '1.234,567', '0.123', '-5', '10000001', '12e3', 'abc']) {
    assert.equal(f.kilometros(mal), null, mal);
  }
});

test('un importe se pasa a céntimos exactos o no vale', () => {
  const casos: [string, number][] = [
    ['45,30', 4530], ['45.3', 4530], ['45', 4500], ['45,30 €', 4530], ['1.234,56', 123456], ['1,234.56', 123456],
    ['1.234.567', 123456700], ['0,29', 29], [',5', 50], ['1.234.567,8', 123456780], ['100000000', 10_000_000_000]
  ];
  for (const [texto, valor] of casos) assert.equal(f.centimos(texto), valor, texto);
  for (const mal of ['', '1.234', '1,234', '12,345', '12,34.56,7', '1.23.456', '1.2,34', '-5', '.', '5 euros', '100000001']) {
    assert.equal(f.centimos(mal), null, mal);
  }
  assert.equal(f.milesimas('38,527'), 38527);
  assert.equal(f.milesimas('38,5271'), null);
});

test('lo guardado vuelve igual al editarlo', () => {
  for (const n of [0, 5, 29, 4530, 123456]) assert.equal(f.centimos(f.textoCentimos(n)), n);
  for (const n of [1, 500, 38520, 40000]) assert.equal(f.milesimas(f.textoMilesimas(n)), n);
  assert.equal(f.textoMilesimas(38520), '38,52');
  assert.equal(f.textoMilesimas(40000), '40');
});

test('el identificador nuevo es un UUID v4', () => {
  assert.match(f.nuevoId(), /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/);
  assert.notEqual(f.nuevoId(), f.nuevoId());
});

test('vehículo: abrir y guardar sin tocar nada no cambia nada', () => {
  const { id, foto_url, permiso, ...datos } = { ...vehiculo, bastidor: 'ABC', matricula: '0000 XXX' };
  assert.deepEqual(f.leerVehiculo(f.camposVehiculo({ id, foto_url, permiso, ...datos }), 2026).datos, datos);
});

test('vehículo: lo que no vale se dice en su campo', () => {
  const campos = { ...f.camposVehiculo(), nombre: '  ', anio: '2029', matricula: 'ß'.repeat(11) };
  assert.deepEqual(Object.keys(f.leerVehiculo(campos, 2026).errores!).sort(), ['anio', 'matricula', 'nombre']);
  assert.equal(f.leerVehiculo({ ...f.camposVehiculo(), nombre: '🚗'.repeat(100), anio: '2028' }, 2026).errores, undefined);
});

test('registro: abrir y guardar sin tocar nada conserva unidades y moneda', () => {
  const { id, vehiculo_id, ...datos } = registro;
  const campos = f.camposRegistro('2026-12-22', registro);
  assert.deepEqual(f.leerRegistro(campos, f.unidadesRegistro(vehiculo, 'EUR', registro)).datos, datos);
});

test('registro: un repostaje sin saber si se llenó se puede editar y sigue sin saberse', () => {
  const sinSaber = { ...registro, deposito_lleno: null };
  const campos = f.camposRegistro('2026-12-22', sinSaber);
  const unidades = f.unidadesRegistro(vehiculo, 'EUR', sinSaber);
  assert.equal(f.leerRegistro(campos, unidades).datos!.deposito_lleno, null);
  assert.equal(f.leerRegistro({ ...campos, lleno: true }, unidades).datos!.deposito_lleno, true);
});

test('registro: solo se guarda lo que se ve con cada tipo', () => {
  const campos = f.camposRegistro('2026-12-22', registro);
  const unidades = f.unidadesRegistro(vehiculo, 'EUR');
  const lectura = f.leerRegistro({ ...campos, tipo: 'lectura', importe: 'mal' }, unidades).datos!;
  assert.deepEqual([lectura.importe_centimos, lectura.moneda, lectura.cantidad_milesimas, lectura.proveedor], [null, null, null, null]);
  const gasto = f.leerRegistro({ ...campos, tipo: 'gasto' }, unidades).datos!;
  assert.deepEqual([gasto.importe_centimos, gasto.moneda, gasto.unidad_cantidad, gasto.deposito_lleno], [4505, 'EUR', null, null]);
});

test('registro: lo que falta o no vale', () => {
  const unidades = f.unidadesRegistro({ ...vehiculo, combustible: 'electrico' }, 'EUR');
  assert.equal(unidades.cantidad, 'kwh');
  const mal = (c: object) => Object.keys(f.leerRegistro({ ...f.camposRegistro('2026-12-22'), ...c }, unidades).errores ?? {}).sort();
  assert.deepEqual(mal({}), []);
  assert.deepEqual(mal({ tipo: 'lectura' }), ['km']);
  assert.deepEqual(mal({ tipo: 'repostaje', cantidad: '0' }), ['cantidad', 'lleno']);
  assert.deepEqual(mal({ fecha: '', importe: '1.234', km: '12,5' }), ['fecha', 'importe', 'km']);
});

test('aviso: abrir y guardar sin tocar nada no cambia nada', () => {
  const { id, vehiculo_id, odometro_actual, estado, ...datos } = aviso;
  assert.deepEqual(f.leerAviso(f.camposAviso(aviso), 'km', aviso).datos, datos);
});

test('aviso: hace falta saber qué toca y cuándo', () => {
  const mal = (c: object) => Object.keys(f.leerAviso({ ...f.camposAviso(), ...c }, 'km').errores ?? {}).sort();
  assert.deepEqual(mal({}), ['fecha', 'titulo']);
  assert.deepEqual(mal({ titulo: 'Aceite', km: '90000' }), []);
  assert.deepEqual(mal({ titulo: 'Aceite', km: '90000', meses: '12' }), ['meses']);
  assert.deepEqual(mal({ titulo: 'Aceite', fecha: '2027-01-01', cadaKm: '15000', dias: '400' }), ['cadaKm', 'dias']);
  // Sin título, los que tienen nombre propio llevan el suyo.
  assert.equal(f.leerAviso({ ...f.camposAviso(), tipo: 'itv', fecha: '2027-01-01' }, 'km').datos!.titulo, 'ITV');
});

test('hecho: los km solo son obligatorios si se repite por distancia', () => {
  const sinKm = { fecha: '2026-12-22', km: '' };
  assert.deepEqual(Object.keys(f.leerHecho(sinKm, aviso).errores!), ['km']);
  assert.equal(f.leerHecho(sinKm, { ...aviso, cada_distancia: null }).datos!.odometro, null);
  assert.ok(f.leerHecho({ fecha: '2026-12-22', km: '9.000.001' }, aviso).errores);
});
