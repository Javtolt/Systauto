// Llamadas al servidor. Todas las rutas son relativas: dentro de Home Assistant la web vive bajo una ruta que cambia.
import type { Aviso, Consumo, Cuenta, Datos, Registro, Vehiculo } from './modelos.ts';

export class ErrorApi extends Error {
  /** El token ya no vale: hay que volver a entrar. */
  readonly sinSesion: boolean;
  /** El código HTTP; 0 si no llegó respuesta y no se sabe si el servidor hizo lo que se le pedía. */
  readonly estado: number;
  constructor(mensaje: string, sinSesion = false, estado = 0) {
    super(mensaje);
    this.sinSesion = sinSesion;
    this.estado = estado;
  }
}

export async function pedir<T>(ruta: string, opciones: RequestInit = {}, token?: string): Promise<T> {
  const cabeceras = new Headers(opciones.headers);
  if (token) cabeceras.set('Authorization', `Bearer ${token}`);
  // Un archivo lleva ya su tipo.
  if (typeof opciones.body === 'string') cabeceras.set('Content-Type', 'application/json');
  let respuesta: Response;
  try {
    respuesta = await fetch(ruta, { ...opciones, headers: cabeceras, cache: 'no-store' });
  } catch {
    throw new ErrorApi('El servidor no responde. Prueba otra vez en unos segundos.');
  }
  const esJson = respuesta.headers.get('Content-Type')?.includes('application/json') ?? false;
  if (respuesta.ok) return (esJson ? await respuesta.json() : undefined) as T;
  // Home Assistant deja de dar paso a la página si lleva un rato abierta: responde 401 él mismo, y no en JSON.
  if (respuesta.status === 401 && !esJson) {
    throw new ErrorApi('La página llevaba demasiado tiempo abierta. Recárgala y vuelve a intentarlo.', false, 401);
  }
  const { error } = esJson ? await respuesta.json().catch(() => ({})) : {};
  throw new ErrorApi(
    typeof error === 'string' ? `${error.charAt(0).toUpperCase()}${error.slice(1)}.` : 'El servidor ha fallado. Prueba otra vez.',
    respuesta.status === 401 && token !== undefined,
    respuesta.status
  );
}

const credenciales = (email: string, contrasena: string): RequestInit => ({
  method: 'POST',
  body: JSON.stringify({ email, contrasena })
});

export const hayCuentas = async (): Promise<boolean> =>
  (await pedir<{ hay_cuentas: boolean }>('estado')).hay_cuentas;

export const crearPrimeraCuenta = (email: string, contrasena: string): Promise<Cuenta> =>
  pedir('cuentas', credenciales(email, contrasena));

export const entrar = async (email: string, contrasena: string): Promise<string> =>
  (await pedir<{ token: string }>('api/sesiones', credenciales(email, contrasena))).token;

export const salir = (token: string): Promise<void> => pedir('api/sesiones/actual', { method: 'DELETE' }, token);

/** Código de un solo uso para entrar en un móvil. */
export interface Vinculo {
  codigo: string;
  caduca_en: string;
}

export const crearVinculo = (token: string): Promise<Vinculo> => pedir('api/vinculos', { method: 'POST' }, token);

export const anularVinculo = (token: string): Promise<void> => pedir('api/vinculos', { method: 'DELETE' }, token);

export type Recurso = 'vehiculos' | 'registros' | 'avisos';

export const cambiar = (token: string, recurso: Recurso, id: string, datos: object): Promise<void> =>
  pedir(`api/${recurso}/${id}`, { method: 'PUT', body: JSON.stringify(datos) }, token);

/**
 * Da de alta algo con su `id` ya puesto: repetirlo no lo duplica. Pero el servidor no cambia lo que ya existe, así que
 * en un reintento (se perdió la respuesta y quizá se ha corregido algo) se manda también como cambio.
 * Los registros y los avisos cuelgan de su vehículo.
 */
export async function crear(
  token: string, recurso: Recurso, id: string, datos: object, reintento: boolean, vehiculo?: string
): Promise<void> {
  const ruta = vehiculo ? `api/vehiculos/${vehiculo}/${recurso}` : `api/${recurso}`;
  await pedir(ruta, { method: 'POST', body: JSON.stringify({ id, ...datos }) }, token);
  if (reintento) await cambiar(token, recurso, id, datos);
}

export const borrar = (token: string, recurso: Recurso, id: string): Promise<void> =>
  pedir(`api/${recurso}/${id}`, { method: 'DELETE' }, token);

export const marcarHecho = (token: string, id: string, datos: object): Promise<void> =>
  pedir(`api/avisos/${id}/hecho`, { method: 'POST', body: JSON.stringify(datos) }, token);

/** `null` quita la que haya. */
export const ponerFoto = (token: string, vehiculo: string, foto: File | null): Promise<void> =>
  pedir(`api/vehiculos/${vehiculo}/foto`, foto ? { method: 'PUT', body: foto } : { method: 'DELETE' }, token);

export async function cargar(token: string, hoy: string): Promise<Datos> {
  const [cuenta, vehiculos, avisos] = await Promise.all([
    pedir<Cuenta>('api/yo', {}, token),
    pedir<Vehiculo[]>('api/vehiculos', {}, token),
    pedir<Aviso[]>(`api/avisos?hoy=${hoy}`, {}, token)
  ]);
  const porVehiculo = await Promise.all(
    vehiculos.map(async (v) => {
      const [registros, consumo] = await Promise.all([
        pedir<Registro[]>(`api/vehiculos/${v.id}/registros`, {}, token),
        pedir<Consumo>(`api/vehiculos/${v.id}/consumo`, {}, token)
      ]);
      return [v.id, registros, consumo] as const;
    })
  );
  return {
    cuenta,
    vehiculos,
    avisos,
    registros: Object.fromEntries(porVehiculo.map(([id, r]) => [id, r])),
    consumos: Object.fromEntries(porVehiculo.map(([id, , c]) => [id, c]))
  };
}
