import assert from 'node:assert/strict';
import { afterEach, test } from 'node:test';
import { crear, ErrorApi } from './api.ts';

const deVerdad = globalThis.fetch;
afterEach(() => {
  globalThis.fetch = deVerdad;
});

/** Un servidor que ya tiene guardado `guardado`: el alta lo devuelve sin cambiarlo. Apunta lo que se le pide. */
function servidorCon(guardado: object): string[] {
  const pedidos: string[] = [];
  globalThis.fetch = async (ruta, opciones) => {
    pedidos.push(`${opciones?.method} ${ruta}`);
    return Response.json(guardado);
  };
  return pedidos;
}

const alta = (datos: object, anteriores: object[]) => crear('t', 'registros', 'r1', datos, anteriores, 'v1');
const ALTA = 'POST api/vehiculos/v1/registros';
const primero = { titulo: 'Aceite', odometro: 100, notas: null };
const corregido = { ...primero, odometro: 120 };

test('un alta normal, o repetida sin cambios, solo se manda como alta', async () => {
  for (const anteriores of [[], [primero]]) {
    const pedidos = servidorCon({ id: 'r1', creado_en: 'x', ...primero });
    await alta(primero, anteriores);
    assert.deepEqual(pedidos, [ALTA]);
  }
});

test('lo corregido antes de repetirla se guarda como cambio', async () => {
  const pedidos = servidorCon({ id: 'r1', ...primero });
  await alta(corregido, [primero]);
  assert.deepEqual(pedidos, [ALTA, 'PUT api/registros/r1']);
});

test('lo que otro dispositivo ha cambiado mientras tanto no se pisa', async () => {
  const pedidos = servidorCon({ id: 'r1', ...primero, titulo: 'Aceite y filtro' });
  await assert.rejects(alta(primero, [primero]), ErrorApi);
  await assert.rejects(alta(corregido, [primero]), ErrorApi);
  assert.deepEqual(pedidos, [ALTA, ALTA]);
});
