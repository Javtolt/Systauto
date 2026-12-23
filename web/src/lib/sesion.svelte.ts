// Sesión y datos de la web. El token se guarda solo mientras dure la pestaña y junto al usuario de Home Assistant que
// la tenía abierta: la página comparte origen con Home Assistant, y quien entre después en ese mismo navegador, aunque
// sea en la misma pestaña, no debe encontrarse la sesión abierta.
import * as api from './api.ts';
import { hoyLocal } from './calculos.ts';
import type { Datos } from './modelos.ts';

const CLAVE = 'systauto.token';
/** Id del último vehículo que se miró. No es un secreto: se recuerda en el navegador. */
export const CLAVE_ELEGIDO = 'systauto.elegido';

/** Lo guardado por esta pestaña. Hasta la 0.5.0 era solo el token, sin saber de quién. */
function leerGuardada(): { token: string; quien: string | null } | null {
  const texto = sessionStorage.getItem(CLAVE);
  if (!texto) return null;
  try {
    const { token, quien } = JSON.parse(texto);
    if (typeof token === 'string') return { token, quien: typeof quien === 'string' ? quien : null };
  } catch {
    // Formato antiguo.
  }
  return { token: texto, quien: null };
}

class Sesion {
  token = $state<string | null>(null);
  /** `null` hasta que el servidor responde; mientras tanto no se sabe si la sesión guardada vale. */
  hayCuentas = $state<boolean | null>(null);
  datos = $state.raw<Datos | null>(null);
  hoy = $state(hoyLocal());
  error = $state('');
  /** Token de la carga en curso. Una sesión nueva no espera a la carga que dejó a medias la anterior. */
  private cargando: string | null = null;
  private enCurso: Promise<void> = Promise.resolve();

  private quien: string | null = null;

  /** Al abrir la página: recupera la sesión de esta pestaña solo si sigue siendo la misma persona. */
  async iniciar(): Promise<void> {
    this.error = '';
    let estado;
    try {
      estado = await api.estado();
    } catch (e) {
      this.error = e instanceof api.ErrorApi ? e.message : 'Algo ha fallado. Recarga la página.';
      return;
    }
    this.quien = estado.quien;
    const guardada = leerGuardada();
    if (guardada && estado.quien !== null && guardada.quien === estado.quien) {
      this.token = guardada.token;
    } else if (guardada) {
      sessionStorage.removeItem(CLAVE);
      void api.salir(guardada.token).catch(() => {});
    }
    this.hayCuentas = estado.hay_cuentas;
    await this.cargar();
  }

  async entrar(email: string, contrasena: string): Promise<void> {
    const token = await api.entrar(email, contrasena);
    // Sin saber quién es, la sesión dura lo que la página.
    if (this.quien !== null) sessionStorage.setItem(CLAVE, JSON.stringify({ token, quien: this.quien }));
    this.token = token;
    await this.cargar();
  }

  /** Vuelve a pedirlo todo. Si algo falla, se queda lo que ya se veía, con el aviso del fallo. */
  cargar(): Promise<void> {
    const token = this.token;
    if (token && this.cargando !== token) this.enCurso = this.pedirTodo(token);
    return this.enCurso;
  }

  private async pedirTodo(token: string): Promise<void> {
    this.cargando = token;
    try {
      const hoy = hoyLocal();
      const datos = await api.cargar(token, hoy);
      // Mientras llegaba se pudo cerrar la sesión.
      if (this.token !== token) return;
      this.hoy = hoy;
      this.datos = datos;
      this.error = '';
    } catch (e) {
      if (this.token !== token) return;
      if (e instanceof api.ErrorApi && e.sinSesion) this.olvidar('La sesión ha caducado. Vuelve a entrar.');
      else this.error = e instanceof api.ErrorApi ? e.message : 'Algo ha fallado. Recarga la página.';
    } finally {
      if (this.cargando === token) this.cargando = null;
    }
  }

  pedirCodigo(): Promise<api.Vinculo> {
    return this.conToken(api.crearVinculo);
  }

  /** Guarda algo en el servidor y vuelve a pedirlo todo, para enseñar lo que ha quedado guardado de verdad. */
  async guardar(hacer: (token: string) => Promise<void>): Promise<void> {
    await this.conToken(hacer);
    // Una carga que empezó antes de guardar puede no traer el cambio.
    if (this.cargando === this.token) await this.enCurso;
    await this.cargar();
  }

  private async conToken<T>(hacer: (token: string) => Promise<T>): Promise<T> {
    const token = this.token;
    if (!token) throw new api.ErrorApi('La sesión se ha cerrado. Vuelve a entrar.');
    try {
      return await hacer(token);
    } catch (e) {
      if (e instanceof api.ErrorApi && e.sinSesion && this.token === token) {
        this.olvidar('La sesión ha caducado. Vuelve a entrar.');
      }
      throw e;
    }
  }

  /** Si falla no pasa nada: el código caduca solo. */
  anularCodigo(codigo: string): void {
    if (this.token) void api.anularVinculo(this.token, codigo).catch(() => {});
  }

  /** Cierra la sesión también en el servidor; si no se llega a él, al menos se olvida aquí. */
  async salir(): Promise<void> {
    const token = this.token;
    this.olvidar();
    if (token) await api.salir(token).catch(() => {});
  }

  private olvidar(error = ''): void {
    sessionStorage.removeItem(CLAVE);
    this.token = null;
    this.datos = null;
    this.error = error;
  }
}

export const sesion = new Sesion();
