import { pedir } from '../api.ts';
import type { Nuevo } from './filas.ts';

export interface Importacion {
  id: string;
  archivo: string | null;
  creada_en: string;
  registros: number;
  /** De esos, los que se han cambiado después. */
  cambiados: number;
}

/** El máximo de filas que admite el servidor de una vez. */
export const MAX_FILAS = 5000;

/** Entra todo o nada. Repetirla con el mismo `id` no duplica. */
export const importar = (token: string, vehiculo: string, id: string, archivo: string, registros: Nuevo[]): Promise<void> =>
  pedir(
    `api/vehiculos/${vehiculo}/importaciones`,
    { method: 'POST', body: JSON.stringify({ id, archivo: archivo.replace(/\p{Cc}/gu, '').slice(0, 100) || null, registros }) },
    token
  );

export const listar = (token: string, vehiculo: string): Promise<Importacion[]> =>
  pedir(`api/vehiculos/${vehiculo}/importaciones`, {}, token);

export const deshacer = (token: string, id: string): Promise<void> =>
  pedir(`api/importaciones/${id}`, { method: 'DELETE' }, token);
