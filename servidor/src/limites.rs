//! Límite de intentos fallidos de contraseña, por cuenta (correo normalizado).
//!
//! Tras `MAX_FALLOS` intentos sin acertar en `VENTANA`, esa cuenta no admite más hasta que pase la ventana: el
//! servidor responde 429 sin llegar a calcular el hash. Se cuenta también para correos que no existen, para que la
//! respuesta no delate cuáles tienen cuenta.
//!
//! Vive en memoria: se pierde al reiniciar y cada proceso lleva su cuenta. Basta para un servidor de casa y para un
//! alojado con un solo proceso; con varios, habría que pasarlo a la base.

use std::collections::HashMap;
use std::sync::Mutex;
use std::time::{Duration, Instant};

pub const MAX_FALLOS: u32 = 5;
pub const VENTANA: Duration = Duration::from_secs(15 * 60);
/// Cuentas vigiladas a la vez como mucho, para que nadie llene la memoria probando correos inventados.
const MAX_CLAVES: usize = 10_000;

struct Fallos {
    cuantos: u32,
    desde: Instant,
}

#[derive(Default)]
pub struct LimiteIntentos {
    fallos: Mutex<HashMap<String, Fallos>>,
}

impl LimiteIntentos {
    /// Reserva un intento para la cuenta, de forma atómica: cuenta como fallo desde ya (si acierta, `exito` lo
    /// borra). Así muchas peticiones a la vez no pueden colarse todas antes de que se apunte el primer fallo. Si la
    /// cuenta está bloqueada, no reserva nada y devuelve cuánto falta para poder volver a intentarlo.
    pub fn reservar(&self, clave: &str) -> Result<(), Duration> {
        let mut mapa = self.fallos.lock().unwrap_or_else(|e| e.into_inner());
        if let Some(f) = mapa.get(clave) {
            let pasado = f.desde.elapsed();
            if f.cuantos >= MAX_FALLOS && pasado < VENTANA {
                return Err(VENTANA - pasado);
            }
        }
        if !mapa.contains_key(clave) && mapa.len() >= MAX_CLAVES {
            mapa.retain(|_, f| f.desde.elapsed() < VENTANA);
            if mapa.len() >= MAX_CLAVES {
                // Se hace sitio quitando la que menos fallos lleva (y, entre esas, la más vieja). Nunca una cuenta
                // bloqueada: si no, llenar el mapa con correos inventados levantaría el bloqueo de una de verdad. Si
                // todas lo están, no se vigila una más y se responde como bloqueada.
                let candidata = mapa
                    .iter()
                    .filter(|(_, f)| f.cuantos < MAX_FALLOS)
                    .min_by_key(|(_, f)| (f.cuantos, f.desde))
                    .map(|(k, _)| k.clone());
                match candidata {
                    Some(k) => {
                        mapa.remove(&k);
                    }
                    None => return Err(VENTANA),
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
        self.fallos.lock().unwrap_or_else(|e| e.into_inner()).remove(clave);
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn llenar_el_mapa_no_levanta_un_bloqueo() {
        let l = LimiteIntentos::default();
        for _ in 0..MAX_FALLOS {
            l.reservar(A).unwrap();
        }
        for i in 0..MAX_CLAVES + 10 {
            let _ = l.reservar(&format!("inventado{i}@ejemplo.test"));
        }
        assert!(l.reservar(A).is_err());
    }

    #[test]
    fn con_todo_bloqueado_no_se_vigila_una_mas() {
        let l = LimiteIntentos::default();
        {
            let mut mapa = l.fallos.lock().unwrap();
            for i in 0..MAX_CLAVES {
                mapa.insert(
                    format!("b{i}"),
                    Fallos {
                        cuantos: MAX_FALLOS,
                        desde: Instant::now(),
                    },
                );
            }
        }
        assert!(l.reservar(A).is_err());
        assert_eq!(l.fallos.lock().unwrap().len(), MAX_CLAVES);
    }

    const A: &str = "a@ejemplo.test";

    #[test]
    fn bloquea_tras_cinco_intentos_y_solo_a_esa_cuenta() {
        let l = LimiteIntentos::default();
        for _ in 0..MAX_FALLOS {
            assert!(l.reservar(A).is_ok());
        }
        let espera = l.reservar(A).unwrap_err();
        assert!(espera <= VENTANA && espera > VENTANA - Duration::from_secs(5));
        assert!(l.reservar("b@ejemplo.test").is_ok());
    }

    #[test]
    fn un_acierto_borra_los_fallos() {
        let l = LimiteIntentos::default();
        for _ in 0..MAX_FALLOS - 1 {
            l.reservar(A).unwrap();
        }
        l.exito(A);
        for _ in 0..MAX_FALLOS {
            assert!(l.reservar(A).is_ok());
        }
    }

    #[test]
    fn muchos_a_la_vez_solo_pasan_cinco() {
        let l = std::sync::Arc::new(LimiteIntentos::default());
        let hilos: Vec<_> = (0..50)
            .map(|_| {
                let l = l.clone();
                std::thread::spawn(move || l.reservar(A).is_ok())
            })
            .collect();
        let pasan = hilos.into_iter().map(|h| h.join().unwrap()).filter(|ok| *ok).count();
        assert_eq!(pasan, MAX_FALLOS as usize);
    }

    #[test]
    fn la_memoria_tiene_tope() {
        let l = LimiteIntentos::default();
        for i in 0..MAX_CLAVES + 50 {
            let _ = l.reservar(&format!("{i}@ejemplo.test"));
        }
        assert!(l.fallos.lock().unwrap().len() <= MAX_CLAVES);
    }
}
