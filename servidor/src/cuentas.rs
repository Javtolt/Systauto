//! Cuentas y sesiones.
//!
//! - `POST /api/cuentas`: crear cuenta. La primera cuenta de la instalación es la de administración; las demás solo
//!   si el registro está abierto (`SYSTAUTO_REGISTRO_ABIERTO`, cerrado por defecto).
//! - `POST /api/sesiones`: iniciar sesión con correo y contraseña; devuelve un token.
//! - `DELETE /api/sesiones/actual`: cerrar la sesión del token usado.
//! - `GET /api/yo`: la cuenta de la sesión.

use axum::Json;
use axum::extract::State;
use axum::http::StatusCode;
use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};
use uuid::Uuid;

use crate::Estado;
use crate::auth::{self, Sesion};
use crate::error::{ErrorApi, es_duplicado};

/// Mínimo de caracteres de una contraseña (recomendación del NIST: largas mejor que «complejas»).
pub const MIN_CONTRASENA: usize = 12;
/// Máximo en bytes, para que nadie mande megas a Argon2.
pub const MAX_CONTRASENA_BYTES: usize = 1024;
/// Clave del bloqueo de Postgres que pone en fila las altas, para que dos «primeras cuentas» a la vez no sean las
/// dos de administración.
const BLOQUEO_ALTAS: i64 = 0x5359_5354_4155_544f; // «SYSTAUTO»

#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Credenciales {
    pub email: String,
    pub contrasena: String,
}

#[derive(Serialize, sqlx::FromRow)]
pub struct Cuenta {
    pub id: Uuid,
    pub email: String,
    pub es_admin: bool,
    pub idioma: String,
    pub moneda: String,
    pub unidad_distancia: String,
    pub creado_en: DateTime<Utc>,
}

/// Columnas de `Cuenta`. Es una macro para montar el SQL con `concat!` sin texto dinámico.
macro_rules! columnas_cuenta {
    () => {
        "id, email, es_admin, idioma, moneda, unidad_distancia, creado_en"
    };
}

#[derive(Serialize)]
pub struct NuevaSesion {
    pub token: String,
    pub caduca_en: DateTime<Utc>,
}

/// Correo en minúsculas y sin espacios alrededor. No se intenta validar del todo (eso solo lo hace un correo de
/// verificación): basta con que tenga forma de correo y quepa en la base.
pub fn normalizar_email(email: &str) -> Result<String, ErrorApi> {
    const NO_VALIDO: ErrorApi = ErrorApi::NoValida("el correo no es válido");
    let email = email.trim().to_lowercase();
    if email.len() < 3 || email.len() > 254 || email.chars().any(|c| c.is_whitespace() || c.is_control()) {
        return Err(NO_VALIDO);
    }
    match email.split_once('@') {
        Some((local, dominio)) if !local.is_empty() && !dominio.is_empty() && !dominio.contains('@') => Ok(email),
        _ => Err(NO_VALIDO),
    }
}

/// La contraseña se usa tal cual (sin recortar espacios): solo se comprueba su largo.
pub fn validar_contrasena(contrasena: &str) -> Result<(), ErrorApi> {
    if contrasena.len() > MAX_CONTRASENA_BYTES {
        return Err(ErrorApi::NoValida("la contraseña es demasiado larga"));
    }
    if contrasena.chars().count() < MIN_CONTRASENA {
        return Err(ErrorApi::NoValida("la contraseña necesita al menos 12 caracteres"));
    }
    Ok(())
}

pub async fn crear_cuenta(
    State(estado): State<Estado>,
    Json(datos): Json<Credenciales>,
) -> Result<(StatusCode, Json<Cuenta>), ErrorApi> {
    const CERRADO: ErrorApi = ErrorApi::Prohibido("el registro está cerrado en esta instalación");
    let email = normalizar_email(&datos.email)?;
    validar_contrasena(&datos.contrasena)?;

    // Si el registro está cerrado y ya hay cuentas, se corta aquí, antes del cálculo caro de la contraseña.
    if !estado.registro_abierto && hay_cuentas(&estado).await? {
        return Err(CERRADO);
    }
    let hash = auth::hash_contrasena(&estado, datos.contrasena).await?;

    let mut tx = estado.pool.begin().await?;
    sqlx::query("SELECT pg_advisory_xact_lock($1)")
        .bind(BLOQUEO_ALTAS)
        .execute(&mut *tx)
        .await?;
    let primera: bool = sqlx::query_scalar("SELECT NOT EXISTS (SELECT 1 FROM usuarios)")
        .fetch_one(&mut *tx)
        .await?;
    if !primera && !estado.registro_abierto {
        return Err(CERRADO);
    }
    let cuenta = sqlx::query_as::<_, Cuenta>(concat!(
        "INSERT INTO usuarios (email, hash_contrasena, es_admin) VALUES ($1, $2, $3) RETURNING ",
        columnas_cuenta!()
    ))
    .bind(&email)
    .bind(&hash)
    .bind(primera)
    .fetch_one(&mut *tx)
    .await
    .map_err(|e| {
        if es_duplicado(&e) {
            ErrorApi::Conflicto("ya hay una cuenta con ese correo")
        } else {
            e.into()
        }
    })?;
    tx.commit().await?;
    if cuenta.es_admin {
        tracing::info!("creada la primera cuenta (administración)");
    }
    Ok((StatusCode::CREATED, Json(cuenta)))
}

async fn hay_cuentas(estado: &Estado) -> Result<bool, ErrorApi> {
    Ok(sqlx::query_scalar("SELECT EXISTS (SELECT 1 FROM usuarios)")
        .fetch_one(&estado.pool)
        .await?)
}

pub async fn iniciar_sesion(
    State(estado): State<Estado>,
    Json(datos): Json<Credenciales>,
) -> Result<(StatusCode, Json<NuevaSesion>), ErrorApi> {
    const INCORRECTAS: ErrorApi = ErrorApi::NoAutenticado("correo o contraseña incorrectos");
    // Un correo o una contraseña con mala forma no pueden ser correctos; se responde igual que si lo fueran.
    let Ok(email) = normalizar_email(&datos.email) else {
        return Err(INCORRECTAS);
    };
    if datos.contrasena.len() > MAX_CONTRASENA_BYTES {
        return Err(INCORRECTAS);
    }

    let fila: Option<(Uuid, String)> = sqlx::query_as("SELECT id, hash_contrasena FROM usuarios WHERE email = $1")
        .bind(&email)
        .fetch_optional(&estado.pool)
        .await?;
    let (usuario_id, hash) = match fila {
        Some((id, hash)) => (Some(id), Some(hash)),
        None => (None, None),
    };
    // Si el correo no existe, se comprueba igualmente contra un señuelo: la respuesta tarda lo mismo.
    let correcta = auth::comprobar_contrasena(&estado, datos.contrasena, hash).await?;
    let (true, Some(usuario_id)) = (correcta, usuario_id) else {
        return Err(INCORRECTAS);
    };

    let token = auth::nuevo_token();
    let mut tx = estado.pool.begin().await?;
    // De paso, se limpian las sesiones caducadas de esta cuenta.
    sqlx::query("DELETE FROM sesiones WHERE usuario_id = $1 AND caduca_en <= now()")
        .bind(usuario_id)
        .execute(&mut *tx)
        .await?;
    let caduca_en: DateTime<Utc> = sqlx::query_scalar(
        "INSERT INTO sesiones (usuario_id, hash_token, caduca_en) VALUES ($1, $2, now() + make_interval(days => $3))
         RETURNING caduca_en",
    )
    .bind(usuario_id)
    .bind(auth::hash_token(&token))
    .bind(auth::DIAS_DE_SESION as i32)
    .fetch_one(&mut *tx)
    .await?;
    tx.commit().await?;
    Ok((StatusCode::CREATED, Json(NuevaSesion { token, caduca_en })))
}

pub async fn cerrar_sesion(State(estado): State<Estado>, sesion: Sesion) -> Result<StatusCode, ErrorApi> {
    sqlx::query("DELETE FROM sesiones WHERE id = $1")
        .bind(sesion.id)
        .execute(&estado.pool)
        .await?;
    Ok(StatusCode::NO_CONTENT)
}

pub async fn yo(State(estado): State<Estado>, sesion: Sesion) -> Result<Json<Cuenta>, ErrorApi> {
    let cuenta = sqlx::query_as::<_, Cuenta>(concat!("SELECT ", columnas_cuenta!(), " FROM usuarios WHERE id = $1"))
        .bind(sesion.usuario_id)
        .fetch_optional(&estado.pool)
        .await?
        // La sesión se borra con la cuenta, así que esto no debería pasar.
        .ok_or(ErrorApi::NoAutenticado("hace falta iniciar sesión"))?;
    Ok(Json(cuenta))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn normaliza_correos() {
        assert_eq!(normalizar_email("  Ana@Ejemplo.ES ").unwrap(), "ana@ejemplo.es");
        for malo in [
            "",
            "a",
            "sin-arroba",
            "@ejemplo.es",
            "ana@",
            "a@b@c",
            "a na@ejemplo.es",
            "a\u{0}@b",
        ] {
            assert!(normalizar_email(malo).is_err(), "{malo:?}");
        }
        assert!(normalizar_email(&format!("{}@e.es", "a".repeat(260))).is_err());
    }

    #[test]
    fn valida_contrasenas() {
        assert!(validar_contrasena("corta").is_err());
        assert!(validar_contrasena("once letras").is_err());
        assert!(validar_contrasena("doce letras!").is_ok());
        // Cuenta caracteres, no bytes: 12 eñes son 24 bytes y valen.
        assert!(validar_contrasena(&"ñ".repeat(12)).is_ok());
        assert!(validar_contrasena(&"ñ".repeat(11)).is_err());
        assert!(validar_contrasena(&"a".repeat(MAX_CONTRASENA_BYTES + 1)).is_err());
    }
}
