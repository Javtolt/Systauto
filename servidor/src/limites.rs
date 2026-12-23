//! Límite de intentos fallidos de contraseña, por cuenta (correo normalizado).
//!
//! Tras `MAX_FALLOS` intentos sin acertar en `VENTANA`, esa cuenta no admite más hasta que pase la ventana: el
//! servidor responde 429 sin llegar a calcular el hash. Se cuenta también para correos que no existen, para que la
//! respuesta no delate cuáles tienen cuenta.
//!
//! Los correos sin cuenta van aparte y con un tope: probar miles de correos inventados ni llena la memoria, ni levanta
//! el bloqueo de una cuenta de verdad, ni le impide entrar. Las cuentas de verdad no necesitan tope: no puede haber
//! más entradas que cuentas. Quien llegue a llenar el tope sí podría ver que a un correo inventado se le levanta el
//! bloqueo antes de tiempo; se acepta, porque lo contrario era dejar sin entrar a los demás.
//!
//! Vive en memoria: se pierde al reiniciar y cada proceso lleva su cuenta. Basta para un servidor de casa y para un
//! alojado con un solo proceso; con varios, habría que pasarlo a la base.

use std::collections::HashMap;
use std::sync::Mutex;
use std::time::{Duration, Instant};

pub const MAX_FALLOS: u32 = 5;
pub const VENTANA: Duration = Duration::from_secs(15 * 60);
/// Correos sin cuenta vigilados a la vez como mucho. En las cuentas de verdad, a partir de aquí se limpian las
/// ventanas pasadas.
const MAX_CLAVES: usize = 10_000;

struct Fallos {
    cuantos: u32,
    desde: Instant,
}

type Mapa = HashMap<String, Fallos>;

#[derive(Default)]
struct Mapas {
    cuentas: Mapa,
    desconocidos: Mapa,
}

#[derive(Default)]
pub struct LimiteIntentos {
    fallos: Mutex<Mapas>,
}

impl LimiteIntentos {
    /// Reserva un intento para el correo, de forma atómica: cuenta como fallo desde ya (si acierta, `exito` lo
    /// borra). Así muchas peticiones a la vez no pueden colarse todas antes de que se apunte el primer fallo. Si está
    /// bloqueado, no reserva nada y devuelve cuánto falta para poder volver a intentarlo. `existe`: si ese correo
    /// tiene cuenta.
    pub fn reservar(&self, clave: &str, existe: bool) -> Result<(), Duration> {
        let mut mapas = self.fallos.lock().unwrap_or_else(|e| e.into_inner());
        let mapa = if existe {
            &mut mapas.cuentas
        } else {
            &mut mapas.desconocidos
        };
        if let Some(f) = mapa.get(clave) {
            let pasado = f.desde.elapsed();
            if f.cuantos >= MAX_FALLOS && pasado < VENTANA {
                return Err(VENTANA - pasado);
            }
        }
        if !mapa.contains_key(clave) && mapa.len() >= MAX_CLAVES {
            mapa.retain(|_, f| f.desde.elapsed() < VENTANA);
            if !existe && mapa.len() >= MAX_CLAVES {
                // Se hace sitio quitando el que menos fallos lleva y, entre esos, el más viejo: los bloqueados, los
                // últimos.
                let sobra = mapa
                    .iter()
                    .min_by_key(|(_, f)| (f.cuantos, f.desde))
                    .map(|(k, _)| k.clone());
                if let Some(k) = sobra {
                    mapa.remove(&k);
                }
            }
        }
        let f = mapa.entry(clave.to_owned()).or_insert(Fallos {
            cuantos: 0,
            desde: Instant::now(),
        });
        // Una ventana ya pasada vuelve a empezar.
        if f.desde.elapsed() >= VENTANA {
            *f = Fallos {
                cuantos: 0,
                desde: Instant::now(),
            };
        }
        f.cuantos += 1;
        Ok(())
    }

    /// Contraseña correcta: se olvidan los fallos de esa cuenta.
    pub fn exito(&self, clave: &str) {
        let mut mapas = self.fallos.lock().unwrap_or_else(|e| e.into_inner());
        mapas.cuentas.remove(clave);
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    const A: &str = "a@ejemplo.test";

    #[test]
    fn llenar_el_mapa_no_levanta_un_bloqueo_ni_impide_entrar_a_otra_cuenta() {
        let l = LimiteIntentos::default();
        for _ in 0..MAX_FALLOS {
            l.reservar(A, true).unwrap();
        }
        // Todos los inventados, bloqueados.
        for i in 0..MAX_CLAVES + 10 {
            for _ in 0..MAX_FALLOS {
                l.reservar(&format!("inventado{i}@ejemplo.test"), false).unwrap();
            }
        }
        assert!(l.reservar(A, true).is_err());
        assert!(l.reservar("b@ejemplo.test", true).is_ok());
        assert!(l.fallos.lock().unwrap().desconocidos.len() <= MAX_CLAVES);
    }

    #[test]
    fn un_correo_sin_cuenta_tambien_se_bloquea() {
        let l = LimiteIntentos::default();
        for _ in 0..MAX_FALLOS {
            l.reservar(A, false).unwrap();
        }
        assert!(l.reservar(A, false).is_err());
    }

    #[test]
    fn bloquea_tras_cinco_intentos_y_solo_a_esa_cuenta() {
        let l = LimiteIntentos::default();
        for _ in 0..MAX_FALLOS {
            assert!(l.reservar(A, true).is_ok());
        }
        let espera = l.reservar(A, true).unwrap_err();
        assert!(espera <= VENTANA && espera > VENTANA - Duration::from_secs(5));
        assert!(l.reservar("b@ejemplo.test", true).is_ok());
    }

    #[test]
    fn un_acierto_borra_los_fallos() {
        let l = LimiteIntentos::default();
        for _ in 0..MAX_FALLOS - 1 {
            l.reservar(A, true).unwrap();
        }
        l.exito(A);
        for _ in 0..MAX_FALLOS {
            assert!(l.reservar(A, true).is_ok());
        }
    }

    #[test]
    fn muchos_a_la_vez_solo_pasan_cinco() {
        let l = std::sync::Arc::new(LimiteIntentos::default());
        let hilos: Vec<_> = (0..50)
            .map(|_| {
                let l = l.clone();
                std::thread::spawn(move || l.reservar(A, true).is_ok())
            })
            .collect();
        let pasan = hilos.into_iter().map(|h| h.join().unwrap()).filter(|ok| *ok).count();
        assert_eq!(pasan, MAX_FALLOS as usize);
    }
}
