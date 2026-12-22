// Lo que devuelve la API (solo los campos que usa la web). Los nombres son los del servidor.

export type Unidad = 'km' | 'mi';

export interface Cuenta {
  id: string;
  email: string;
  moneda: string;
}

export type TipoVehiculo = 'coche' | 'moto' | 'furgoneta' | 'camion' | 'bicicleta' | 'patinete';

export interface Vehiculo {
  id: string;
  /** Falta en los servidores que aún no lo tienen. */
  tipo?: TipoVehiculo | null;
  nombre: string;
  marca: string | null;
  modelo: string | null;
  anio: number | null;
  combustible: string | null;
  unidad_distancia: Unidad;
  matricula: string | null;
  bastidor: string | null;
  /** Firmada, relativa y válida unos minutos. */
  foto_url: string | null;
  permiso: 'propietario' | 'edicion' | 'lectura';
}

export interface Registro {
  id: string;
  vehiculo_id: string;
  tipo: string;
  fecha: string;
  titulo: string | null;
  proveedor: string | null;
  notas: string | null;
  odometro: number | null;
  unidad_distancia: Unidad;
  importe_centimos: number | null;
  moneda: string | null;
  cantidad_milesimas: number | null;
  unidad_cantidad: string | null;
  deposito_lleno: boolean | null;
}

export interface Aviso {
  id: string;
  vehiculo_id: string;
  tipo: string;
  titulo: string;
  notas: string | null;
  proxima_fecha: string | null;
  proximo_odometro: number | null;
  cada_meses: number | null;
  cada_distancia: number | null;
  unidad_distancia: Unidad;
  antelacion_dias: number;
  antelacion_distancia: number;
  odometro_actual: number | null;
  estado: 'vencido' | 'pronto' | 'al_dia';
}

export interface Consumo {
  tramos: { hasta: string; hasta_fecha: string; unidad: 'l' | 'kwh'; por_100km: number }[];
  medias: { unidad: 'l' | 'kwh'; por_100km: number }[];
}

export interface Datos {
  cuenta: Cuenta;
  vehiculos: Vehiculo[];
  avisos: Aviso[];
  /** Por id de vehículo. */
  registros: Record<string, Registro[]>;
  consumos: Record<string, Consumo>;
}
