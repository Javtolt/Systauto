//! Contraseñas, tokens de sesión y el extractor `Sesion`, que toda ruta privada pide como argumento.
//!
//! - Contraseñas con Argon2id (parámetros por defecto de la librería, los que recomienda OWASP), calculadas fuera
//!   del hilo de la API y con un máximo de cálculos a la vez, para que muchas peticiones no agoten la memoria.
//! - Tokens opacos de 32 bytes aleatorios. En la base solo se guarda su SHA-256.

use std::sync::LazyLock;

use argon2::password_hash::{PasswordHasher, PasswordVerifier};
use argon2::{Argon2, PasswordHash};
use axum::extract::FromRequestParts;
use axum::http::header::AUTHORIZATION;
use axum::http::request::Parts;
use sha2::{Digest, Sha256};
use uuid::Uuid;

use crate::Estado;
use crate::error::ErrorApi;

/// Cuánto dura una sesión desde que se abre.
pub const DIAS_DE_SESION: i64 = 30;
const LARGO_TOKEN_HEX: usize = 64;

/// Calcula el hash de una contraseña (formato PHC, Argon2id).
pub async fn hash_contrasena(estado: &Estado, contrasena: String) -> Result<String, ErrorApi> {
    // El turno viaja dentro del cálculo: si se corta la petición, el cálculo sigue y el turno no se suelta antes.
    let turno = estado
        .calculos_contrasena
        .clone()
        .acquire_owned()
        .await
        .map_err(|_| ErrorApi::Interno)?;
    tokio::task::spawn_blocking(move || {
        let _turno = turno;
        Argon2::default()
            .hash_password(contrasena.as_bytes())
            .map(|h| h.to_string())
            .map_err(|e| {
                tracing::error!(error = %e, "no se pudo calcular el hash de una contraseña");
                ErrorApi::Interno
            })
    })
    .await
    .map_err(|_| ErrorApi::Interno)?
}

/// Hash de una contraseña que nadie conoce. Se comprueba contra él cuando el correo no existe, para que la
/// respuesta tarde lo mismo y no delate qué correos tienen cuenta.
static HASH_SENUELO: LazyLock<String> = LazyLock::new(|| {
    Argon2::default()
        .hash_password(nuevo_token().as_bytes())
        .expect("hash del señuelo")
        .to_string()
});

/// Comprueba una contraseña contra su hash. Con `None` compara contra el señuelo (y devuelve siempre `false`).
pub async fn comprobar_contrasena(estado: &Estado, contrasena: String, hash: Option<String>) -> Result<bool, ErrorApi> {
    // El turno viaja dentro del cálculo: si se corta la petición, el cálculo sigue y el turno no se suelta antes.
    let turno = estado
        .calculos_contrasena
        .clone()
        .acquire_owned()
        .await
        .map_err(|_| ErrorApi::Interno)?;
    tokio::task::spawn_blocking(move || {
        let _turno = turno;
        let existe = hash.is_some();
        let hash = hash.unwrap_or_else(|| HASH_SENUELO.clone());
        let Ok(hash) = PasswordHash::new(&hash) else {
            tracing::error!("hash de contraseña guardado con un formato no válido");
            return false;
        };
        let correcta = Argon2::default().verify_password(contrasena.as_bytes(), &hash).is_ok();
        existe && correcta
    })
    .await
    .map_err(|_| ErrorApi::Interno)
}

/// Un token nuevo: 32 bytes del generador seguro del sistema, en hexadecimal (64 caracteres).
pub fn nuevo_token() -> String {
    let mut bytes = [0u8; 32];
    getrandom::fill(&mut bytes).expect("generador aleatorio del sistema");
    bytes.iter().map(|b| format!("{b:02x}")).collect()
}

/// Si un texto tiene la forma de un token (64 caracteres hexadecimales en minúscula). Lo que no la tiene no llega
/// a la base.
pub fn token_bien_formado(token: &str) -> bool {
    token.len() == LARGO_TOKEN_HEX && token.bytes().all(|b| matches!(b, b'0'..=b'9' | b'a'..=b'f'))
}

/// Lo que se guarda de un token: su SHA-256.
pub fn hash_token(token: &str) -> Vec<u8> {
    Sha256::digest(token.as_bytes()).to_vec()
}

/// Sesión válida de la petición. Pedirla como argumento de una ruta la hace privada: sin un token válido y sin
/// caducar, responde 401 antes de entrar en la ruta.
#[derive(Clone, Copy, Debug)]
pub struct Sesion {
    pub id: Uuid,
    pub usuario_id: Uuid,
}

impl FromRequestParts<Estado> for Sesion {
    type Rejection = ErrorApi;

    async fn from_request_parts(parts: &mut Parts, estado: &Estado) -> Result<Self, Self::Rejection> {
        const SIN_SESION: ErrorApi = ErrorApi::NoAutenticado("hace falta iniciar sesión");
        let cabecera = parts
            .headers
            .get(AUTHORIZATION)
            .and_then(|v| v.to_str().ok())
            .ok_or(SIN_SESION)?;
        let (esquema, token) = cabecera.split_once(' ').ok_or(SIN_SESION)?;
        let token = token.trim();
        // Un token mal formado no llega a la base.
        if !esquema.eq_ignore_ascii_case("bearer") || !token_bien_formado(token) {
            return Err(SIN_SESION);
        }
        let fila: Option<(Uuid, Uuid)> =
            sqlx::query_as("SELECT id, usuario_id FROM sesiones WHERE hash_token = $1 AND caduca_en > now()")
                .bind(hash_token(token))
                .fetch_optional(&estado.pool)
                .await?;
        let (id, usuario_id) = fila.ok_or(SIN_SESION)?;
        Ok(Sesion { id, usuario_id })
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn tokens_distintos_y_bien_formados() {
        let a = nuevo_token();
        let b = nuevo_token();
        assert_ne!(a, b);
        assert_eq!(a.len(), LARGO_TOKEN_HEX);
        assert!(a.bytes().all(|c| c.is_ascii_hexdigit() && !c.is_ascii_uppercase()));
        assert_eq!(hash_token(&a).len(), 32);
        assert_ne!(hash_token(&a), hash_token(&b));
    }
}
