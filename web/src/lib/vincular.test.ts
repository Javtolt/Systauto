import assert from 'node:assert/strict';
import { test } from 'node:test';
import { cuentaAtras, direccionMovil, textoQr } from './vincular.ts';

test('la dirección del móvil: HTTPS, y HTTP solo por Tailscale', () => {
  assert.equal(direccionMovil(' systauto.ejemplo.com/ '), 'https://systauto.ejemplo.com');
  assert.equal(direccionMovil('https://ejemplo.com:8443/systauto/'), 'https://ejemplo.com:8443/systauto');
  assert.equal(direccionMovil('systauto.red.ts.net'), 'https://systauto.red.ts.net');
  assert.equal(direccionMovil('100.64.0.1'), 'http://100.64.0.1:8480');
  assert.equal(direccionMovil('100.127.0.1:9000'), 'http://100.127.0.1:9000');
  assert.equal(direccionMovil('http://100.64.0.1:8480'), 'http://100.64.0.1:8480');
  for (const mala of [
    '', '  ', 'http://ejemplo.com', 'http://192.168.1.5:8480', 'http://100.128.0.1', 'http://100.63.0.1',
    'ftp://ejemplo.com', 'https://a:b@ejemplo.com', 'https://ejemplo.com?x=1', 'dos palabras'
  ]) {
    assert.equal(direccionMovil(mala), null, mala);
  }
});

test('el texto del QR lleva la dirección escapada', () => {
  assert.equal(
    textoQr('http://100.64.0.1:8480', 'ab12'),
    'systauto://conectar?servidor=http%3A%2F%2F100.64.0.1%3A8480&codigo=ab12'
  );
});

test('la cuenta atrás', () => {
  assert.deepEqual([300, 65, 9, 0].map(cuentaAtras), ['5:00', '1:05', '0:09', '0:00']);
});
