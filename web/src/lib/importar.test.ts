import assert from 'node:assert/strict';
import test from 'node:test';
import { deflateRawSync } from 'node:zlib';
import { ErrorArchivo, esIlegible, fechaDeExcel, leerArchivo, leerCsv } from './importar/archivo.ts';
import * as f from './importar/filas.ts';

// Datos inventados.

const bytes = (t: string) => new Uint8Array(new TextEncoder().encode(t));
const abrir = (datos: Uint8Array<ArrayBuffer>) => leerArchivo(new Blob([datos]));

/** Un ZIP como los de Excel: contenido comprimido, tamaños en el índice. */
function zip(partes: Record<string, string>, comprimir = true): Uint8Array<ArrayBuffer> {
  const locales: Buffer[] = [];
  const indice: Buffer[] = [];
  let posicion = 0;
  for (const [nombre, texto] of Object.entries(partes)) {
    const datos = comprimir ? deflateRawSync(texto) : Buffer.from(texto);
    const local = Buffer.alloc(30);
    local.writeUInt32LE(0x04034b50, 0);
    local.writeUInt16LE(8, 8);
    local.writeUInt16LE(nombre.length, 26);
    const central = Buffer.alloc(46);
    central.writeUInt32LE(0x02014b50, 0);
    central.writeUInt16LE(comprimir ? 8 : 0, 10);
    central.writeUInt32LE(datos.length, 20);
    central.writeUInt16LE(nombre.length, 28);
    central.writeUInt32LE(posicion, 42);
    locales.push(local, Buffer.from(nombre), datos);
    indice.push(central, Buffer.from(nombre));
    posicion += 30 + nombre.length + datos.length;
  }
  const fin = Buffer.alloc(22);
  fin.writeUInt32LE(0x06054b50, 0);
  fin.writeUInt16LE(Object.keys(partes).length, 10);
  fin.writeUInt32LE(posicion, 16);
  return new Uint8Array(Buffer.concat([...locales, ...indice, fin]));
}

const libro = (hoja: string, extra: Record<string, string> = {}) =>
  zip({
    'xl/workbook.xml':
      '<workbook><sheets><sheet name="Gastos &amp; más" sheetId="1" r:id="rId1"/><sheet name="Oculta" state="hidden" r:id="rId1"/></sheets></workbook>',
    'xl/_rels/workbook.xml.rels': '<Relationships><Relationship Id="rId1" Type="t" Target="worksheets/sheet1.xml"/></Relationships>',
    'xl/worksheets/sheet1.xml': `<worksheet><cols><col min="1"/></cols><sheetData>${hoja}</sheetData></worksheet>`,
    'xl/sharedStrings.xml': '<sst><si><t>Fecha</t></si><si><r><t>Cambio </t></r><r><t xml:space="preserve">de aceite</t></r></si></sst>',
    'xl/styles.xml':
      '<styleSheet><numFmts><numFmt numFmtId="164" formatCode="dd/mm/yyyy"/><numFmt numFmtId="165" formatCode="#,##0.00\\ &quot;day&quot;"/></numFmts><cellStyleXfs><xf numFmtId="14"/></cellStyleXfs><cellXfs><xf numFmtId="0"/><xf numFmtId="164"/><xf numFmtId="165"/><xf numFmtId="14"/></cellXfs></styleSheet>',
    ...extra
  });

test('lee un Excel: textos, números, fechas y celdas vacías', async () => {
  const { hojas, filas } = await abrir(
    libro(
      '<row r="1"><c r="A1" t="s"><v>0</v></c><c r="C1" t="inlineStr"><is><t>Km</t></is></c></row>' +
        '<row r="2" spans="1:3"><c r="A2" s="1"/></row>' +
        '<row r="4"><c r="A4" s="1"><v>45291</v></c><c r="B4" t="s"><v>1</v></c><c r="C4" s="2"><v>45.670000000000002</v></c><c r="D4" s="3"><v>45292.5</v></c><c r="E4" t="e"><v>#N/A</v></c><c r="F4" t="str"><f>A1</f><v>a &lt; b</v></c></row>'
    )
  );
  assert.deepEqual(hojas.map((h) => h.nombre), ['Gastos & más']);
  assert.deepEqual(filas, [
    { n: 1, celdas: ['Fecha', null, 'Km'] },
    { n: 4, celdas: ['2023-12-31', 'Cambio de aceite', 45.670000000000002, '2024-01-01', '#N/A', 'a < b'] }
  ]);
});

test('una celda ilegible de Excel no pasa por vacía', async () => {
  const { filas } = await abrir(
    libro(
      '<row r="1"><c r="A1" t="e"><f>1/0</f><v>#DIV/0!</v></c><c r="B1"><f>A2*2</f><v></v></c><c r="C1"><f>A2*2</f></c>' +
        '<c r="D1" t="s"><v>99</v></c><c r="E1" t="str"><f>""</f><v></v></c><c r="F1"/><c r="G1"><v>5</v></c></row>'
    )
  );
  const celdas = filas[0]!.celdas;
  assert.deepEqual(celdas.map(esIlegible), [true, true, true, true, false, false, false]);
  assert.deepEqual(celdas.slice(4), [null, null, 5]);
  for (const t of ['#N/D', '#¡VALOR!', '#¿NOMBRE?', '#REF!']) assert.ok(esIlegible(t), t);
  for (const t of ['#12', '# de factura', 'N/A', '']) assert.ok(!esIlegible(t), t);
});

test('lee los Excel de otros programas: comillas simples, rutas enteras y sin comprimir', async () => {
  const partes = (destino: string) => ({
    'xl/workbook.xml': "<workbook><workbookPr date1904='1'/><sheets><sheet name='Hoja' sheetId='1' r:id='rId1'/></sheets></workbook>",
    'xl/_rels/workbook.xml.rels': `<Relationships><Relationship Id='rId1' Target='${destino}'/></Relationships>`,
    'xl/worksheets/sheet1.xml': "<worksheet><sheetData><row r='1'><c r='B1'><v>43829</v></c></row></sheetData></worksheet>"
  });
  for (const destino of ['worksheets/sheet1.xml', '/xl/worksheets/sheet1.xml', 'xl/worksheets/sheet1.xml', './worksheets/sheet1.xml']) {
    const { hojas, filas } = await abrir(zip(partes(destino), false));
    assert.equal(hojas[0]!.desde1904, true);
    assert.deepEqual(filas[0]!.celdas, [null, 43829], destino);
  }
  // Una hoja que no está no es una hoja vacía.
  await assert.rejects(abrir(zip(partes('worksheets/otra.xml'))), /dañado/);
  // Al índice le falta un trozo del contenido.
  const roto = zip(partes('worksheets/sheet1.xml'), false);
  const corto = Buffer.from(roto);
  corto.writeUInt32LE(9_000_000, corto.lastIndexOf('xl/worksheets/sheet1.xml') - 46 + 20);
  await assert.rejects(abrir(new Uint8Array(corto)), /dañado/);
});

test('abre la primera hoja con datos y no carga las demás', async () => {
  const hoja = (dentro: string) => `<worksheet><sheetData>${dentro}</sheetData></worksheet>`;
  const enorme = hoja(' '.repeat(35 * 1024 * 1024));
  const partes = {
    'xl/workbook.xml': '<workbook><sheets><sheet name="A" r:id="r1"/><sheet name="B" r:id="r2"/><sheet name="C" r:id="r3"/></sheets></workbook>',
    'xl/_rels/workbook.xml.rels':
      '<Relationships><Relationship Id="r1" Target="a.xml"/><Relationship Id="r2" Target="b.xml"/><Relationship Id="r3" Target="c.xml"/></Relationships>',
    'xl/a.xml': enorme,
    'xl/b.xml': hoja('<row r="1"><c r="A1"><v>7</v></c></row>'),
    'xl/c.xml': enorme
  };
  const { hojas, n, filas } = await abrir(zip(partes));
  assert.deepEqual([hojas.length, n, filas[0]!.celdas], [3, 1, [7]]);
  assert.deepEqual(await hojas[2]!.leer(), []);
  // El límite cuenta las partes comunes y la hoja juntas.
  await assert.rejects(abrir(zip({ ...partes, 'xl/sharedStrings.xml': enorme })), /demasiado grande/);
});

test('las fechas de Excel, también las de Mac y las de antes de marzo de 1900', () => {
  assert.equal(fechaDeExcel(1), '1900-01-01');
  assert.equal(fechaDeExcel(61), '1900-03-01');
  assert.equal(fechaDeExcel(43829, true), '2023-12-31');
});

test('dice qué pasa con lo que no puede leer', async () => {
  const falla = (datos: Uint8Array<ArrayBuffer>, texto: RegExp) =>
    assert.rejects(abrir(datos), (e) => e instanceof ErrorArchivo && texto.test(e.message));
  await falla(new Uint8Array([0xd0, 0xcf, 0x11, 0xe0, 0, 0]), /antiguo/);
  await falla(new Uint8Array([1, 0, 0, 5]), /no se puede leer/);
  await falla(bytes(''), /vacío/);
  await falla(libro(''), /vacío/);
  // Se mira el tamaño sin llegar a leerlo.
  const grande = { size: 11 * 1024 * 1024, arrayBuffer: () => assert.fail('no hay que cargarlo') } as unknown as Blob;
  await assert.rejects(leerArchivo(grande), /como mucho, 10 MB/);
  await falla(libro('').subarray(0, 200), /dañado/);
  await falla(zip({ 'content.xml': '<x/>' }), /Guárdalo como Excel/);
  await falla(libro('', { 'xl/worksheets/sheet1.xml': ' '.repeat(61 * 1024 * 1024) }), /demasiado grande/);
});

test('lee CSV con distintos separadores, comillas y letras de Windows', async () => {
  const filas = (t: string) => leerCsv(t).map((x) => x.celdas);
  assert.deepEqual(filas('Fecha;Importe;Litros\r\n01/02/2023;45,60;30,1\r\n03/02/2023;1,5;2,5\r\n'), [
    ['Fecha', 'Importe', 'Litros'],
    ['01/02/2023', '45,60', '30,1'],
    ['03/02/2023', '1,5', '2,5']
  ]);
  assert.deepEqual(filas('Date,Notes\n1/2/2023,"una, dos\ny ""tres"""\n'), [['Date', 'Notes'], ['1/2/2023', 'una, dos\ny "tres"']]);
  assert.deepEqual(filas('sep=,\na,b;c\n'), [['a', 'b;c']]);
  assert.deepEqual(leerCsv('a;b\n\n"x\ny";1\nz;2').map((x) => x.n), [1, 3, 5]);
  const windows = new Uint8Array(Buffer.from('Fecha;Descripción\n1/1/2023;Batería', 'latin1'));
  assert.deepEqual((await abrir(windows)).filas[1]!.celdas, ['1/1/2023', 'Batería']);
  assert.deepEqual((await abrir(bytes('\ufeffFecha;Km\n1/1/2023;5'))).filas[0]!.celdas, ['Fecha', 'Km']);
});

test('reconoce columnas, y lo que no conoce lo manda a las notas', () => {
  assert.deepEqual(
    f.reconocer(['Fecha', 'Concepto', 'Precio', 'Total €', 'Km', 'Próxima fecha', 'Km recorridos', '€/l', 'Litros', 'Color']),
    ['fecha', 'titulo', 'a_notas', 'importe', 'odometro', 'a_notas', 'a_notas', 'a_notas', 'cantidad', 'a_notas']
  );
  // «Total» gana a «Precio»; «Precio por litro» no es el importe.
  assert.deepEqual(f.reconocer(['Precio', 'Total']), ['a_notas', 'importe']);
  assert.deepEqual(f.reconocer(['Precio por litro', 'Importe repostaje']), ['a_notas', 'importe']);
  // En un taller, la cantidad son piezas.
  assert.deepEqual(f.reconocer(['Cantidad', 'Fecha factura']), ['a_notas', 'fecha']);
  const hoja = leerCsv('Gastos del coche;;\n;;\nFecha;Qué;Importe\n1/1/2023;x;5');
  assert.equal(hoja[f.buscarCabecera(hoja)]!.n, 3);
});

test('distingue las pestañas de LubeLogger por sus columnas', () => {
  const p = (t: string) => f.pestanaLubeLogger(t.split(','));
  assert.equal(p('Date,Odometer,FuelConsumed,Cost,FuelEconomy,IsFillToFull,MissedFuelUp,Notes,Tags'), 'repostajes');
  assert.equal(p('Date,Description,Cost,Notes,Odometer,Tags,extrafield_Garaje'), 'trabajos');
  assert.equal(p('Date,InitialOdometer,Odometer,Notes,Tags'), 'km');
  assert.equal(p('Date,Description,Cost,Notes,Tags'), 'impuestos');
  assert.equal(p('Date,PartNumber,PartSupplier,PartQuantity,Description,Notes,Cost,Tags'), 'suministros');
  assert.equal(p('Fecha,Importe'), null);
  assert.throws(() => p('DateCreated,DateModified,Description,Notes,Type,Priority,Progress,Cost'), ErrorArchivo);
  assert.throws(() => p('Description,Notes,Tags,IsEquipped'), ErrorArchivo);
});

test('fechas escritas de muchas formas', () => {
  for (const t of ['2023-04-03', '3/4/2023', '03-04-23', '3. 4. 2023', '3/4/2023 10:22', 'lunes, 3 de abril de 2023', '3 abr 2023', 'April 3, 2023', 45019]) {
    assert.equal(f.leerFecha(t, 'dia'), '2023-04-03', String(t));
  }
  assert.equal(f.leerFecha('4/3/2023', 'mes'), '2023-04-03');
  for (const t of ['31/02/2023', '13/13/2023', 'Total', '2023', '4/2023', 12]) assert.equal(f.leerFecha(t, 'dia'), null, String(t));
});

test('si es día o mes lo dice la columna entera, o se pregunta', () => {
  assert.equal(f.ordenDeFechas(['3/4/2023', '25/4/2023']), 'dia');
  assert.equal(f.ordenDeFechas(['3/4/2023', '4/25/2023']), 'mes');
  assert.equal(f.ordenDeFechas(['3/4/2023', '5/6/2023']), 'duda');
  assert.equal(f.ordenDeFechas(['4/4/2023', '2023-05-06']), 'dia');
  // Con pruebas de los dos órdenes no se elige ninguno: solo valen las que no dejan duda.
  assert.equal(f.ordenDeFechas(['13/04/26', '04/13/26', '03/04/26']), 'mezcla');
  assert.deepEqual(['13/04/26', '04/13/26', '03/04/26', '4/4/26'].map((t) => f.leerFecha(t, 'mezcla')), ['2026-04-13', '2026-04-13', null, '2026-04-04']);
  assert.match(leer('Fecha;Importe\n03/04/26;5', { orden: 'mezcla' })[0]!.motivo, /qué es el día/);
  assert.equal(f.leerFecha(43829, 'dia', true), '2023-12-31');
});

test('importes en céntimos exactos, escritos a la española o a la inglesa', () => {
  const n = (c: string | number, decimal: f.Decimal = null) => f.leerNumero(c, 2, decimal, 'miles');
  assert.equal(n('1.234,56 €'), 123456);
  assert.equal(n('$1,234.56'), 123456);
  assert.equal(n('45,6'), 4560);
  assert.equal(n('1 234,50'), 123450);
  assert.equal(n('1.234.567'), 123456700);
  assert.equal(n(45.670000000000002), 4567);
  assert.equal(n(1.005), 101);
  assert.equal(n(0.1 + 0.2), 30);
  assert.equal(n('($5.00)'), -500);
  assert.equal(n('-5,00 €'), -500);
  assert.equal(n('5,00- €'), -500);
  for (const menos of ['€ -5', 'EUR -5.00', '-$5.00', '−5,00 €', '€ −5']) assert.equal(n(menos), -500, menos);
  assert.equal(n('EUR 5.00'), 500);
  assert.equal(n(',50 €'), 50);
  assert.equal(n('0,50'), 50);
  assert.equal(n('(5,00 €) abono'), -500);
  assert.equal(n('45,00 - pagado'), 4500);
  assert.equal(n('45 (IVA incluido)'), 4500);
  assert.equal(n('#DIV/0!'), null);
  // «1.234» depende de la columna.
  assert.equal(n('1.234'), 123400);
  assert.equal(n('1.234', '.'), 123);
  assert.equal(n('1.234', 'duda'), null);
  for (const malo of ['12.34,5', '1,2,3', 'gratis', '12/03', '3 x 45', '1.23.456']) assert.equal(n(malo), null, malo);
  assert.equal(f.leerNumero('45.123 l', 3, null, 'decimales'), 45123);
  assert.equal(f.leerNumero('120.500 km', 1, null, 'miles'), 1205000);
  assert.equal(f.signoDecimal(['1.234', '45,60 €']), ',');
  assert.equal(f.signoDecimal(['1.234', '1.234.567']), ',');
  assert.equal(f.signoDecimal(['45.60', '45,60']), 'duda');
  assert.equal(f.signoDecimal(['1,234', '0,500']), ',');
  // Si nada lo aclara, hay que preguntar.
  assert.equal(f.cifraDudosa(['12', '1.234 €', '0']), '1.234');
  assert.equal(f.cifraDudosa(['1.234', '45,60']), null);
  assert.equal(f.cifraDudosa([1.234, 'x', null]), null);
});

test('«$» es la moneda de la cuenta si se escribe así', () => {
  assert.equal(f.monedaDeColumna(['$5', '$6'], 'EUR'), 'USD');
  assert.equal(f.monedaDeColumna(['$5', '$6'], 'MXN'), 'MXN');
  assert.equal(f.monedaDeColumna(['US$5'], 'MXN'), 'USD');
  assert.equal(f.monedaDeColumna(['5 €'], 'MXN'), 'EUR');
  assert.equal(f.monedaDeColumna(['5 €', '$5'], 'MXN'), null);
});

test('el tipo sale de las palabras', () => {
  assert.equal(f.tipoPorTexto('Cambio de aceite'), 'mantenimiento');
  assert.equal(f.tipoPorTexto('Filtro de gasolina'), 'mantenimiento');
  assert.equal(f.tipoPorTexto('Gasolina 95'), 'repostaje');
  assert.equal(f.tipoPorTexto('Bomba de gasolina'), 'reparacion');
  assert.equal(f.tipoPorTexto('ITV'), 'gasto');
  assert.equal(f.tipoPorTexto('Varios'), null);
});

const opciones: Omit<f.Opciones, 'destinos'> = {
  orden: 'dia', tipo: 'gasto', adivinarTipo: true, unidadDistancia: 'km', unidadCantidad: 'l', moneda: 'EUR', lleno: null,
  vehiculo: null, ceroEsSinKm: false, desde1904: false, tresCifras: { importe: 'miles', cantidad: 'decimales' }
};

function leer(csv: string, cambios: Partial<f.Opciones> = {}): f.Leida[] {
  const [cabecera, ...filas] = leerCsv(csv);
  return f.convertirFilas(filas, cabecera!.celdas, { ...opciones, destinos: f.reconocer(cabecera!.celdas), ...cambios });
}

test('un Excel casero: repostajes, trabajos, lecturas y la fila del total', () => {
  const leidas = leer(
    'Fecha;Concepto;Importe;Litros;Km;Factura\n' +
      '25/01/2023;Repsol;60,12 €;40,08;90.100;\n' +
      '26/01/2023;Cambio de aceite;99;;90.200;F-12\n' +
      '27/01/2023;;;;90.300;\n' +
      '28/01/2023;Parking;3,5;;;\n' +
      ';Total;162,62;;;\n' +
      '30/01/2023;Algo;abc;;;'
  );
  assert.deepEqual(leidas.map((l) => l.registro?.tipo ?? l.motivo), [
    'repostaje', 'mantenimiento', 'lectura', 'gasto', 'No tiene fecha', 'No se entiende el importe «abc»'
  ]);
  assert.deepEqual(leidas[0]!.registro, {
    tipo: 'repostaje', fecha: '2023-01-25', titulo: 'Repsol', proveedor: null, notas: null, odometro: 90100,
    unidad_distancia: 'km', importe_centimos: 6012, moneda: 'EUR', cantidad_milesimas: 40080, unidad_cantidad: 'l',
    deposito_lleno: null
  });
  assert.equal(leidas[1]!.registro!.notas, 'Factura: F-12');
  assert.equal(leidas[5]!.n, 7);
});

test('un error de Excel en una columna que se usa para la fila', () => {
  const leidas = leer('Fecha;Concepto;Importe;Media\n25/01/2023;Aceite;#¡VALOR!;1\n26/01/2023;Peaje;5;#¡DIV/0!');
  assert.equal(leidas[0]!.motivo, 'En «Importe» pone #¡VALOR!');
  assert.equal(leidas[1]!.registro!.notas, 'Media: #¡DIV/0!');
});

test('los repostajes de LubeLogger, con el que falta sin inventar consumo', () => {
  const leidas = leer(
    'Date,Odometer,FuelConsumed,Cost,FuelEconomy,IsFillToFull,MissedFuelUp,Notes,Tags\n' +
      '1/25/2023,90100,40.08,$60.12,0,True,False,,viaje\n' +
      '2/3/2023,0,20,$30.00,0,False,False,,\n' +
      '2/20/2023,91000,41,$61.00,6.1,True,True,,',
    { orden: 'mes', moneda: 'USD', adivinarTipo: false, tipo: 'repostaje', ceroEsSinKm: true }
  ).map((l) => l.registro!);
  assert.deepEqual(leidas.map((r) => [r.fecha, r.odometro, r.deposito_lleno, r.moneda]), [
    ['2023-01-25', 90100, true, 'USD'], ['2023-02-03', null, false, 'USD'], ['2023-02-20', 91000, null, 'USD']
  ]);
  assert.equal(leidas[0]!.notas, 'Tags: viaje');
  assert.match(leidas[2]!.notas!, /falta un repostaje/);
});

test('un archivo con varios coches y varias monedas', () => {
  const csv = 'Fecha;Coche;Concepto;Importe\n25/01/2023;Ibiza;Lavado;5 €\n26/01/2023;Golf;Lavado;6 €\n27/01/2023;Ibiza;Peaje;£7';
  const leidas = leer(csv, { vehiculo: 'Ibiza' });
  assert.deepEqual(leidas.map((l) => [l.n, l.registro!.moneda]), [[2, 'EUR'], [4, 'GBP']]);
  const [cabecera, ...filas] = leerCsv(csv);
  assert.deepEqual(f.vehiculosDe(filas, f.reconocer(cabecera!.celdas)), ['Ibiza', 'Golf']);
});

test('un texto demasiado largo no se pierde', () => {
  const r = leer(`Fecha;Concepto\n25/01/2023;${'a'.repeat(300)}`)[0]!.registro!;
  assert.equal(r.titulo!.length, 200);
  assert.equal(r.notas, 'a'.repeat(300));
});

test('marca lo que ya estaba, y cada apunte tapa una sola fila', () => {
  const leidas = leer(
    'Fecha;Concepto;Importe;Km\n25/01/2023;Peaje;1,90;\n25/01/2023;Peaje;1,90;\n26/01/2023;Aceite;50;90.000\n26/01/2023;Frenos;50;90.000\n27/01/2023;;;91.000'
  );
  const base = { unidad_distancia: 'km', cantidad_milesimas: null, unidad_cantidad: null, moneda: 'EUR', proveedor: null, notas: null } as const;
  const marcadas = f.marcarRepetidas(leidas, [
    { ...base, tipo: 'gasto', fecha: '2023-01-25', titulo: 'peaje', odometro: null, importe_centimos: 190 },
    { ...base, tipo: 'mantenimiento', fecha: '2023-01-26', titulo: 'Aceite', odometro: 90000, importe_centimos: 5000 },
    { ...base, tipo: 'reparacion', fecha: '2023-01-27', titulo: 'Correa', odometro: 91000, importe_centimos: 30000 }
  ]);
  assert.deepEqual(marcadas.map((l) => l.repetida), [true, false, true, false, true]);
  // Importar dos veces lo mismo no deja nada nuevo.
  const apuntados = leidas.map((l) => l.registro!);
  assert.ok(f.marcarRepetidas(leidas, apuntados).every((l) => l.repetida));
});

test('de otro tipo es solo una sospecha, y sin cifras cuenta el texto', () => {
  const base = { unidad_distancia: 'km', cantidad_milesimas: null, unidad_cantidad: null, moneda: 'EUR', proveedor: null, notas: null } as const;
  const leidas = leer('Fecha;Importe;Km\n25/01/2023;50;90.000');
  const conReparacion = f.marcarRepetidas(leidas, [
    { ...base, tipo: 'reparacion', fecha: '2023-01-25', titulo: 'Correa', odometro: 90000, importe_centimos: 5000 }
  ]);
  assert.deepEqual([conReparacion[0]!.repetida, conReparacion[0]!.parecida], [false, true]);
  assert.match(f.avisosDe(conReparacion, '2026-12-22').join(), /Fila 2: ya hay un apunte parecido/);
  // El trabajo y la lectura que LubeLogger apunta con los mismos kilómetros.
  const dos = leer('Fecha;Concepto;Importe;Km\n25/01/2023;Aceite;50;90.000\n25/01/2023;;;90.000');
  assert.ok(f.marcarRepetidas(dos, [dos[0]!.registro!]).every((l) => l.repetida));
  const solas = leer('Fecha;Concepto\n25/01/2023;Aceite\n25/01/2023;Frenos');
  assert.deepEqual(f.marcarRepetidas(solas, [solas[0]!.registro!]).map((l) => [l.repetida, l.parecida]), [[true, false], [false, false]]);
});

test('avisa de lo raro sin impedirlo', () => {
  const leidas = leer(
    'Fecha;Concepto;Importe;Km\n25/01/2023;A;1;90.000\n26/01/2023;B;1;900.000\n27/01/2023;C;1;91.000\n25/01/2030;D;1;\n25/01/2030;D;1;'
  );
  const avisos = f.avisosDe(leidas, '2026-12-22');
  assert.equal(avisos.length, 3);
  assert.match(avisos[0]!, /^Filas 5, 6: la fecha/);
  assert.match(avisos[1]!, /^Fila 4: hay menos/);
  assert.match(avisos[2]!, /^Fila 6: igual/);
});
