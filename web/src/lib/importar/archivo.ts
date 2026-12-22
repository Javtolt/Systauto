// Lee un Excel (.xlsx) o un CSV dentro del navegador: el archivo no sale de él. Sin dependencias: un .xlsx es un ZIP
// con XML, y descomprimir ya sabe el navegador.

/** Las fechas de Excel llegan ya como texto «2026-12-22». */
export type Celda = string | number | null;

export interface Fila {
  /** Número de fila en el archivo, como lo ve quien lo abre. */
  n: number;
  celdas: Celda[];
}

export interface Hoja {
  nombre: string;
  /** Los Excel de Mac antiguos cuentan los días desde 1904. */
  desde1904: boolean;
  /** Sin las filas vacías. Se lee al pedirla: un libro puede traer muchas hojas grandes que no hacen falta. */
  leer: () => Promise<Fila[]>;
}

export interface Libro {
  hojas: Hoja[];
  /** La primera hoja con algo dentro, y sus filas. */
  n: number;
  filas: Fila[];
}

/** El mensaje se enseña tal cual. */
export class ErrorArchivo extends Error {}

export const MAX_ARCHIVO = 10 * 1024 * 1024;
/** Lo que puede ocupar, una vez descomprimido, todo lo que hace falta para leer una hoja. */
const MAX_DESCOMPRIMIDO = 60 * 1024 * 1024;
const MAX_FILAS = 20_000;
const MAX_COLUMNAS = 100;

/**
 * Así llega una celda con un error de Excel («#N/A», «#¡DIV/0!»), también en un CSV, o con un valor que no se puede leer.
 * No es una celda vacía: quien la use tiene que decirlo.
 */
export const esIlegible = (celda: Celda): boolean =>
  typeof celda === 'string' && /^#(?:[¡¿].+|N\/[AD]|[A-Z_/0]+[!?])$/.test(celda.trim());
const SIN_CALCULAR = '#¡FÓRMULA SIN CALCULAR!';
const ILEGIBLE = '#¡VALOR ILEGIBLE!';

export async function leerArchivo(archivo: Blob): Promise<Libro> {
  // Antes de cargarlo en memoria.
  if (archivo.size > MAX_ARCHIVO) throw new ErrorArchivo('El archivo es demasiado grande: como mucho, 10 MB.');
  const datos = new Uint8Array(await archivo.arrayBuffer());
  const empieza = (...bytes: number[]) => bytes.every((b, i) => datos[i] === b);
  let hojas: Hoja[];
  if (empieza(0x50, 0x4b, 0x03, 0x04)) hojas = await leerXlsx(datos);
  else if (empieza(0xd0, 0xcf, 0x11, 0xe0)) {
    throw new ErrorArchivo('Es un Excel antiguo (.xls) o con contraseña. Ábrelo y guárdalo como .xlsx, sin contraseña.');
  } else {
    const filas = leerCsv(descodificar(datos));
    hojas = [{ nombre: '', desde1904: false, leer: async () => filas }];
  }

  for (const [n, hoja] of hojas.entries()) {
    const filas = await hoja.leer();
    if (filas.length) return { hojas, n, filas };
  }
  throw new ErrorArchivo('El archivo está vacío.');
}

function anadir(filas: Fila[], n: number, celdas: Celda[]): void {
  if (celdas.every((c) => c === null || c === '')) return;
  if (filas.length >= MAX_FILAS) throw new ErrorArchivo('El archivo tiene demasiadas filas. Divídelo en varios.');
  // Las celdas saltadas quedan como huecos del array: se rellenan.
  filas.push({ n, celdas: Array.from(celdas, (c) => c ?? null) });
}

// --- CSV ---

/** UTF-8 si lo es de verdad; si no, lo que escribe Excel en Windows. */
function descodificar(datos: Uint8Array): string {
  if (datos[0] === 0xff && datos[1] === 0xfe) return new TextDecoder('utf-16le').decode(datos);
  if (datos.subarray(0, 4096).includes(0)) {
    throw new ErrorArchivo('Ese archivo no se puede leer. Tiene que ser un Excel (.xlsx) o un CSV.');
  }
  try {
    return new TextDecoder('utf-8', { fatal: true }).decode(datos);
  } catch {
    return new TextDecoder('windows-1252').decode(datos);
  }
}

export function leerCsv(texto: string): Fila[] {
  const indicado = /^sep=(.)\r?\n/i.exec(texto);
  const separador = indicado?.[1] ?? adivinarSeparador(texto);
  const filas: Fila[] = [];
  for (const { n, campos } of trocear(texto, separador)) {
    if (indicado && n === 1) continue;
    anadir(filas, n, campos.slice(0, MAX_COLUMNAS).map((c) => c.trim() || null));
  }
  return filas;
}

/** El que parte las primeras filas en el mismo número de columnas; si empatan, el que saca más. */
function adivinarSeparador(texto: string): string {
  let mejor = { separador: ';', iguales: 0, columnas: 0 };
  for (const separador of [';', '\t', ',', '|']) {
    const veces = new Map<number, number>();
    let vistas = 0;
    for (const { campos } of trocear(texto, separador)) {
      if (campos.length > 1) veces.set(campos.length, (veces.get(campos.length) ?? 0) + 1);
      if (++vistas === 20) break;
    }
    for (const [columnas, iguales] of veces) {
      if (iguales > mejor.iguales || (iguales === mejor.iguales && columnas > mejor.columnas)) {
        mejor = { separador, iguales, columnas };
      }
    }
  }
  return mejor.separador;
}

/** Una fila cada vez, con comillas («""» es una comilla) y saltos de línea dentro de ellas. */
function* trocear(texto: string, separador: string): Generator<{ n: number; campos: string[] }> {
  let campos: string[] = [];
  let campo = '';
  let entreComillas = false;
  let linea = 1;
  let inicio = 1;
  for (let i = 0; i < texto.length; i++) {
    const c = texto[i]!;
    if (c === '\n') linea++;
    if (entreComillas) {
      if (c !== '"') campo += c;
      else if (texto[i + 1] === '"') campo += texto[++i];
      else entreComillas = false;
    } else if (c === '"' && !campo.trim()) {
      entreComillas = true;
      campo = '';
    } else if (c === separador) {
      campos.push(campo);
      campo = '';
    } else if (c === '\n' || (c === '\r' && texto[i + 1] !== '\n')) {
      if (c === '\r') linea++;
      yield { n: inicio, campos: [...campos, campo] };
      campos = [];
      campo = '';
      inicio = linea;
    } else if (c !== '\r') campo += c;
  }
  if (campo || campos.length) yield { n: inicio, campos: [...campos, campo] };
}

// --- Excel ---

async function leerXlsx(datos: Uint8Array<ArrayBuffer>): Promise<Hoja[]> {
  const partes = indiceZip(datos);
  const cupo = { queda: MAX_DESCOMPRIMIDO };
  const texto = async (nombre: string, limite = cupo) => {
    const parte = partes.get(nombre);
    return parte ? new TextDecoder().decode(await descomprimir(datos, parte, limite)) : '';
  };
  const libro = await texto('xl/workbook.xml');
  if (!libro) throw new ErrorArchivo('Ese archivo no se puede leer. Guárdalo como Excel (.xlsx) o como CSV.');

  const enlaces = new Map(
    etiquetas(await texto('xl/_rels/workbook.xml.rels'), 'Relationship').map((e) => [
      atributo(e.atributos, 'Id'),
      atributo(e.atributos, 'Target') ?? ''
    ])
  );
  const compartidos = etiquetas(await texto('xl/sharedStrings.xml'), 'si').map((e) => textoDe(e.dentro));
  const esFecha = estilosDeFecha(await texto('xl/styles.xml'));
  const desde1904 = /^(?:1|true)$/.test(atributo(etiquetas(libro, 'workbookPr')[0]?.atributos ?? '', 'date1904') ?? '');

  return etiquetas(libro, 'sheet')
    .filter(({ atributos }) => !atributo(atributos, 'state')?.toLowerCase().includes('hidden'))
    .map(({ atributos }) => ({
      nombre: atributo(atributos, 'name') ?? '',
      desde1904,
      leer: () => leerHoja(enlaces.get(atributo(atributos, 'id')) ?? '')
    }));

  async function leerHoja(destino: string): Promise<Fila[]> {
    // Lo normal es una ruta desde «xl/»; algunos programas la escriben entera, con barra delante o sin ella.
    const nombre = [destino.startsWith('/') ? destino.slice(1) : `xl/${destino.replace(/^\.\//, '')}`, destino].find((x) => partes.has(x));
    if (!nombre) throw new ErrorArchivo(ROTO);
    // Cada hoja gasta de lo que dejaron las partes comunes, no de lo que gastó otra hoja.
    const xml = await texto(nombre, { ...cupo });
    const filas: Fila[] = [];
    let n = 0;
    for (const fila of recorrer(xml, 'row')) {
      n = Number(atributo(fila.atributos, 'r')) || n + 1;
      const celdas: Celda[] = [];
      let columna = -1;
      for (const celda of etiquetas(fila.dentro, 'c')) {
        columna = numeroDeColumna(atributo(celda.atributos, 'r')) ?? columna + 1;
        if (columna < MAX_COLUMNAS) celdas[columna] = valor(celda.atributos, celda.dentro);
      }
      anadir(filas, n, celdas);
    }
    return filas;
  }

  function valor(atributos: string, dentro: string): Celda {
    const tipo = atributo(atributos, 't');
    if (tipo === 'inlineStr') return textoDe(dentro).trim() || null;
    const v = etiquetas(dentro, 'v')[0]?.dentro;
    // Una fórmula que da un texto vacío es una celda vacía; sin resultado guardado, no se sabe qué valía.
    if (!v) return tipo !== 'str' && etiquetas(dentro, 'f').length ? SIN_CALCULAR : null;
    if (tipo === 'e') return esIlegible(sinEscapes(v)) ? sinEscapes(v).trim() : ILEGIBLE;
    if (tipo === 's') return (compartidos[Number(v)] ?? ILEGIBLE).trim() || null;
    if (tipo === 'b') return v === '1' ? 'sí' : 'no';
    if (tipo === 'd') return v.slice(0, 10);
    if (tipo === 'str') return sinEscapes(v).trim() || null;
    const numero = Number(v);
    if (!Number.isFinite(numero)) return ILEGIBLE;
    return numero >= 1 && esFecha[Number(atributo(atributos, 's') ?? 0)] ? fechaDeExcel(numero, desde1904) : numero;
  }
}

/** Excel cuenta días desde 1900 (o 1904). El 60 es el 29 de febrero de 1900, que no existió. */
export function fechaDeExcel(dias: number, desde1904 = false): string {
  const enteros = Math.floor(dias);
  const base = desde1904 ? Date.UTC(1904, 0, 1) : Date.UTC(1899, 11, enteros < 60 ? 31 : 30);
  const fecha = new Date(base + enteros * 86_400_000);
  return Number.isNaN(fecha.getTime()) ? '' : fecha.toISOString().slice(0, 10);
}

/** Para cada estilo de celda, si su formato es una fecha. */
function estilosDeFecha(xml: string): boolean[] {
  const propios = new Map(
    etiquetas(xml, 'numFmt').map((e) => {
      const formato = sinEscapes(atributo(e.atributos, 'formatCode') ?? '');
      // Sin lo que va literal, entre corchetes o escapado: ahí puede haber cualquier letra.
      const limpio = formato.replace(/"[^"]*"|\[[^\]]*\]|\\.|_./g, '').toLowerCase();
      return [Number(atributo(e.atributos, 'numFmtId')), /[dy]|a{2,}/.test(limpio) && !/general/.test(limpio)];
    })
  );
  const conocido = (id: number) => (id >= 14 && id <= 17) || id === 22 || (id >= 27 && id <= 36) || (id >= 50 && id <= 58);
  const estilos = etiquetas(xml, 'cellXfs')[0]?.dentro ?? '';
  return etiquetas(estilos, 'xf').map((e) => {
    const id = Number(atributo(e.atributos, 'numFmtId'));
    return propios.get(id) ?? conocido(id);
  });
}

/** «C7» es la columna 2. */
function numeroDeColumna(celda: string | undefined): number | undefined {
  const letras = /^[A-Z]{1,3}/.exec(celda ?? '')?.[0];
  return letras ? [...letras].reduce((n, l) => n * 26 + l.charCodeAt(0) - 64, 0) - 1 : undefined;
}

// El XML de un Excel lo escribe un programa y es siempre igual de simple: no hace falta más.

const etiquetas = (xml: string, nombre: string) => [...recorrer(xml, nombre)];

function* recorrer(xml: string, nombre: string): Generator<{ atributos: string; dentro: string }> {
  const patron = new RegExp(`<(?:\\w+:)?${nombre}(?=[\\s/>])([^>]*?)(?:/>|>([\\s\\S]*?)</(?:\\w+:)?${nombre}>)`, 'g');
  for (const m of xml.matchAll(patron)) yield { atributos: m[1] ?? '', dentro: m[2] ?? '' };
}

const atributo = (atributos: string, nombre: string): string | undefined => {
  const m = new RegExp(`(?:^|[\\s:])${nombre}\\s*=\\s*(?:"([^"]*)"|'([^']*)')`).exec(atributos);
  return m ? sinEscapes(m[1] ?? m[2] ?? '') : undefined;
};

/** El texto de una celda puede ir en trozos con distinto formato; `rPh` es la pronunciación japonesa. */
const textoDe = (xml: string): string =>
  etiquetas(xml.replace(/<(?:\w+:)?rPh\b[\s\S]*?<\/(?:\w+:)?rPh>/g, ''), 't')
    .map((e) => sinEscapes(e.dentro))
    .join('');

const ENTIDADES: Record<string, string> = { amp: '&', lt: '<', gt: '>', quot: '"', apos: "'" };

const sinEscapes = (texto: string): string =>
  texto
    .replace(/&(?:#x([0-9a-f]{1,6})|#(\d{1,7})|(amp|lt|gt|quot|apos));/gi, (todo, hex, dec, nombre) => {
      if (nombre) return ENTIDADES[nombre.toLowerCase()]!;
      const codigo = hex ? parseInt(hex, 16) : Number(dec);
      return codigo <= 0x10ffff ? String.fromCodePoint(codigo) : todo;
    })
    .replace(/_x([0-9a-f]{4})_/gi, (_, hex) => String.fromCharCode(parseInt(hex, 16)));

// --- ZIP ---

interface Parte {
  comprimida: boolean;
  tamano: number;
  cabecera: number;
}

const ROTO = 'El Excel está dañado. Ábrelo, guárdalo otra vez y vuelve a probar.';

function indiceZip(datos: Uint8Array<ArrayBuffer>): Map<string, Parte> {
  const vista = new DataView(datos.buffer, datos.byteOffset, datos.byteLength);
  // El índice está al final, detrás de un comentario de hasta 64 KB.
  let fin = datos.length - 22;
  const tope = Math.max(0, fin - 65_535);
  while (fin >= tope && vista.getUint32(fin, true) !== 0x06054b50) fin--;
  if (fin < tope) throw new ErrorArchivo(ROTO);

  const partes = new Map<string, Parte>();
  try {
    let p = vista.getUint32(fin + 16, true);
    for (let quedan = vista.getUint16(fin + 10, true); quedan > 0; quedan--) {
      if (vista.getUint32(p, true) !== 0x02014b50) throw new RangeError();
      const largo = vista.getUint16(p + 28, true);
      partes.set(new TextDecoder().decode(datos.subarray(p + 46, p + 46 + largo)), {
        comprimida: vista.getUint16(p + 10, true) !== 0,
        tamano: vista.getUint32(p + 20, true),
        cabecera: vista.getUint32(p + 42, true)
      });
      p += 46 + largo + vista.getUint16(p + 30, true) + vista.getUint16(p + 32, true);
    }
  } catch {
    throw new ErrorArchivo(ROTO);
  }
  return partes;
}

async function descomprimir(datos: Uint8Array<ArrayBuffer>, parte: Parte, cupo: { queda: number }): Promise<Uint8Array> {
  const vista = new DataView(datos.buffer, datos.byteOffset, datos.byteLength);
  try {
    if (vista.getUint32(parte.cabecera, true) !== 0x04034b50) throw new RangeError();
    const inicio = parte.cabecera + 30 + vista.getUint16(parte.cabecera + 26, true) + vista.getUint16(parte.cabecera + 28, true);
    if (inicio + parte.tamano > datos.length) throw new RangeError();
    const contenido = datos.subarray(inicio, inicio + parte.tamano);
    const gastar = (bytes: number) => {
      cupo.queda -= bytes;
      if (cupo.queda < 0) throw new ErrorArchivo('El Excel es demasiado grande. Deja solo las filas que quieras importar.');
    };
    if (!parte.comprimida) {
      gastar(contenido.length);
      return contenido;
    }
    const trozos: Uint8Array<ArrayBuffer>[] = [];
    const lector = new Blob([contenido]).stream().pipeThrough(new DecompressionStream('deflate-raw')).getReader();
    for (let r = await lector.read(); !r.done; r = await lector.read()) {
      try {
        gastar(r.value.length);
      } catch (e) {
        void lector.cancel();
        throw e;
      }
      trozos.push(r.value);
    }
    return new Uint8Array(await new Blob(trozos).arrayBuffer());
  } catch (e) {
    throw e instanceof ErrorArchivo ? e : new ErrorArchivo(ROTO);
  }
}
