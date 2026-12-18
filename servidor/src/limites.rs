//! Límite de intentos fallidos de contraseña, por cuenta (correo normalizado).
//!
//! Tras `MAX_FALLOS` fallos seguidos en `VENTANA`, esa cuenta no admite más intentos hasta que pase la ventana: el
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
    /// Si la cuenta está bloqueada, cuánto falta para que se pueda volver a intentar.
    pub fn espera(&self, clave: &str) -> Option<Duration> {
        let mapa = self.fallos.lock().unwrap_or_else(|e| e.into_inner());
        let f = mapa.get(clave)?;
        let pasado = f.desde.elapsed();
        (f.cuantos >= MAX_FALLOS && pasado < VENTANA).then(|| VENTANA - pasado)
    }

    pub fn fallo(&self, clave: &str) {
        let mut mapa = self.fallos.lock().unwrap_or_else(|e| e.into_inner());
        if !mapa.contains_key(clave) && mapa.len() >= MAX_CLAVES {
            mapa.retain(|_, f| f.desde.elapsed() < VENTANA);
            if mapa.len() >= MAX_CLAVES
                && let Some(mas_vieja) = mapa.iter().min_by_key(|(_, f)| f.desde).map(|(k, _)| k.clone())
            {
                mapa.remove(&mas_vieja);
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
    }

    pub fn exito(&self, clave: &str) {
        self.fallos.lock().unwrap_or_else(|e| e.into_inner()).remove(clave);
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn bloquea_tras_cinco_fallos_y_solo_a_esa_cuenta() {
        let l = LimiteIntentos::default();
        for _ in 0..MAX_FALLOS - 1 {
            l.fallo("a@ejemplo.test");
        }
        assert!(l.espera("a@ejemplo.test").is_none());
        l.fallo("a@ejemplo.test");
        let espera = l.espera("a@ejemplo.test").unwrap();
        assert!(espera <= VENTANA && espera > VENTANA - Duration::from_secs(5));
        assert!(l.espera("b@ejemplo.test").is_none());
    }

    #[test]
    fn un_acierto_borra_los_fallos() {
        let l = LimiteIntentos::default();
        for _ in 0..MAX_FALLOS - 1 {
            l.fallo("a@ejemplo.test");
        }
        l.exito("a@ejemplo.test");
        l.fallo("a@ejemplo.test");
        assert!(l.espera("a@ejemplo.test").is_none());
    }

    #[test]
    fn la_memoria_tiene_tope() {
        let l = LimiteIntentos::default();
        for i in 0..MAX_CLAVES + 50 {
            l.fallo(&format!("{i}@ejemplo.test"));
        }
        assert!(l.fallos.lock().unwrap().len() <= MAX_CLAVES);
    }
}
