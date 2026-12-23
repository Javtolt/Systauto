//! Entrar en un móvil con un QR, sin escribir correo ni contraseña.
//!
//! Desde una sesión abierta (la web) se pide un código, que se enseña en un QR junto a la dirección del servidor. El
//! móvil lo cambia por una sesión suya. El código es una llave de la cuenta: sirve una sola vez, dura `MINUTOS` y
//! pedir otro anula el anterior.
//!
//! - `POST /api/vinculos`: crear el código (con sesión).
//! - `DELETE /api/vinculos` `{codigo}`: anular ese (con sesión); sin cuerpo, el que haya. Con el código, una anulación
//!   que llega tarde no se lleva el que se haya pedido después.
//! - `POST /api/vinculos/canjear` `{codigo}`: cambiarlo por una sesión nueva.

use axum::Json;
use axum::extract::State;
use axum::http::StatusCode;
use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};
use uuid::Uuid;

use crate::Estado;
use crate::auth::{self, Sesion};
use crate::cuentas::{self, NuevaSesion};
use crate::error::ErrorApi;

pub const MINUTOS: i32 = 5;

#[derive(Serialize)]
pub struct Vinculo {
    pub codigo: String,
    pub caduca_en: DateTime<Utc>,
}

pub async fn crear(State(estado): State<Estado>, sesion: Sesion) -> Result<(StatusCode, Json<Vinculo>), ErrorApi> {
    let codigo = auth::nuevo_token();
    let caduca_en = sqlx::query_scalar(
        "INSERT INTO vinculos (usuario_id, hash_token, caduca_en) VALUES ($1, $2, now() + make_interval(mins => $3))
         ON CONFLICT (usuario_id) DO UPDATE SET hash_token = EXCLUDED.hash_token, caduca_en = EXCLUDED.caduca_en
         RETURNING caduca_en",
    )
    .bind(sesion.usuario_id)
    .bind(auth::hash_token(&codigo))
    .bind(MINUTOS)
    .fetch_one(&estado.pool)
    .await?;
    Ok((StatusCode::CREATED, Json(Vinculo { codigo, caduca_en })))
}

pub async fn anular(
    State(estado): State<Estado>,
    sesion: Sesion,
    datos: Option<Json<Canje>>,
) -> Result<StatusCode, ErrorApi> {
    let hash = datos.map(|Json(d)| auth::hash_token(&d.codigo));
    sqlx::query("DELETE FROM vinculos WHERE usuario_id = $1 AND ($2::bytea IS NULL OR hash_token = $2)")
        .bind(sesion.usuario_id)
        .bind(hash)
        .execute(&estado.pool)
        .await?;
    Ok(StatusCode::NO_CONTENT)
}

#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Canje {
    pub codigo: String,
}

/// Sin límite de intentos: el código son 256 bits al azar, no se puede acertar probando.
pub async fn canjear(
    State(estado): State<Estado>,
    Json(datos): Json<Canje>,
) -> Result<(StatusCode, Json<NuevaSesion>), ErrorApi> {
    const NO_VALIDO: ErrorApi = ErrorApi::NoValida("el código no es válido o ha caducado");
    if !auth::token_bien_formado(&datos.codigo) {
        return Err(NO_VALIDO);
    }
    let mut tx = estado.pool.begin().await?;
    // Borrarlo es lo que lo gasta: si llegan dos canjes a la vez, solo uno encuentra la fila.
    let usuario_id: Uuid =
        sqlx::query_scalar("DELETE FROM vinculos WHERE hash_token = $1 AND caduca_en > now() RETURNING usuario_id")
            .bind(auth::hash_token(&datos.codigo))
            .fetch_optional(&mut *tx)
            .await?
            .ok_or(NO_VALIDO)?;
    let sesion = cuentas::abrir_sesion(&mut tx, usuario_id).await?;
    tx.commit().await?;
    Ok((StatusCode::CREATED, Json(sesion)))
}
