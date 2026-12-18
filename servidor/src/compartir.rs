//! Compartir un vehículo con invitaciones de un solo uso.
//!
//! El propietario crea una invitación y manda el token por donde quiera (mensaje, QR…). Quien la acepta con su
//! sesión recibe el permiso. No hay búsqueda de cuentas por correo, así que nadie puede averiguar quién tiene cuenta.
//!
//! - `POST /api/vehiculos/{id}/invitaciones` `{permiso}`: crear (solo el propietario). Caduca a los 7 días.
//! - `DELETE /api/vehiculos/{id}/invitaciones`: anular todas las pendientes (solo el propietario).
//! - `POST /api/invitaciones/aceptar` `{token}`: aceptar con la sesión actual.
//! - `GET /api/vehiculos/{id}/accesos`: quién más tiene acceso (solo el propietario).
//! - `DELETE /api/vehiculos/{id}/accesos/{usuario_id}`: quitar un acceso (el propietario) o salirse (uno mismo).

use axum::Json;
use axum::extract::{Path, State};
use axum::http::StatusCode;
use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};
use uuid::Uuid;

use crate::Estado;
use crate::auth::{self, Sesion};
use crate::error::ErrorApi;
use crate::vehiculos::{self, Permiso, Vehiculo, permiso_sobre};

pub const DIAS_DE_INVITACION: i32 = 7;

/// Solo el propietario: 403 si al menos lo ves, 404 si no.
async fn exigir_propietario(estado: &Estado, usuario_id: Uuid, vehiculo_id: Uuid) -> Result<(), ErrorApi> {
    match permiso_sobre(&estado.pool, usuario_id, vehiculo_id).await? {
        Some(Permiso::Propietario) => Ok(()),
        Some(_) => Err(ErrorApi::Prohibido("solo el propietario puede compartirlo")),
        None => Err(ErrorApi::NoEncontrado),
    }
}

/// Permiso que se puede regalar: lectura o edición, nunca la propiedad.
fn permiso_compartible(texto: &str) -> Result<&'static str, ErrorApi> {
    match texto {
        "lectura" => Ok("lectura"),
        "edicion" => Ok("edicion"),
        _ => Err(ErrorApi::NoValida("el permiso tiene que ser lectura o edicion")),
    }
}

#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
pub struct NuevaInvitacion {
    pub permiso: String,
}

#[derive(Serialize)]
pub struct Invitacion {
    pub token: String,
    pub permiso: &'static str,
    pub caduca_en: DateTime<Utc>,
}

pub async fn invitar(
    State(estado): State<Estado>,
    sesion: Sesion,
    Path(vehiculo_id): Path<Uuid>,
    Json(datos): Json<NuevaInvitacion>,
) -> Result<(StatusCode, Json<Invitacion>), ErrorApi> {
    let permiso = permiso_compartible(&datos.permiso)?;
    exigir_propietario(&estado, sesion.usuario_id, vehiculo_id).await?;
    let token = auth::nuevo_token();
    // El propietario va también en el INSERT: si dejara de serlo entre medias, no se crea nada.
    let caduca_en: Option<DateTime<Utc>> = sqlx::query_scalar(
        "INSERT INTO invitaciones (vehiculo_id, hash_token, permiso, caduca_en)
         SELECT v.id, $3, $4, now() + make_interval(days => $5) FROM vehiculos v
         WHERE v.id = $1 AND v.propietario_id = $2
         RETURNING caduca_en",
    )
    .bind(vehiculo_id)
    .bind(sesion.usuario_id)
    .bind(auth::hash_token(&token))
    .bind(permiso)
    .bind(DIAS_DE_INVITACION)
    .fetch_optional(&estado.pool)
    .await?;
    let caduca_en = caduca_en.ok_or(ErrorApi::NoEncontrado)?;
    Ok((
        StatusCode::CREATED,
        Json(Invitacion {
            token,
            permiso,
            caduca_en,
        }),
    ))
}

pub async fn anular_invitaciones(
    State(estado): State<Estado>,
    sesion: Sesion,
    Path(vehiculo_id): Path<Uuid>,
) -> Result<StatusCode, ErrorApi> {
    exigir_propietario(&estado, sesion.usuario_id, vehiculo_id).await?;
    sqlx::query(
        "DELETE FROM invitaciones i USING vehiculos v
         WHERE i.vehiculo_id = v.id AND v.id = $1 AND v.propietario_id = $2",
    )
    .bind(vehiculo_id)
    .bind(sesion.usuario_id)
    .execute(&estado.pool)
    .await?;
    Ok(StatusCode::NO_CONTENT)
}

#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Aceptar {
    pub token: String,
}

pub async fn aceptar(
    State(estado): State<Estado>,
    sesion: Sesion,
    Json(datos): Json<Aceptar>,
) -> Result<Json<Vehiculo>, ErrorApi> {
    const NO_VALIDA: ErrorApi = ErrorApi::NoValida("la invitación no es válida o ha caducado");
    let token = datos.token.trim();
    if !auth::token_bien_formado(token) {
        return Err(NO_VALIDA);
    }
    let mut tx = estado.pool.begin().await?;
    // FOR UPDATE: dos aceptaciones a la vez del mismo token no pueden usarlo las dos.
    let fila: Option<(Uuid, Uuid, String, Uuid)> = sqlx::query_as(
        "SELECT i.id, i.vehiculo_id, i.permiso, v.propietario_id
         FROM invitaciones i JOIN vehiculos v ON v.id = i.vehiculo_id
         WHERE i.hash_token = $1 AND i.caduca_en > now()
         FOR UPDATE OF i",
    )
    .bind(auth::hash_token(token))
    .fetch_optional(&mut *tx)
    .await?;
    let (invitacion_id, vehiculo_id, permiso, propietario_id) = fila.ok_or(NO_VALIDA)?;
    if propietario_id == sesion.usuario_id {
        // No se gasta: el propietario se la habrá abierto a sí mismo por error.
        return Err(ErrorApi::Conflicto("ya eres el propietario de este vehículo"));
    }
    sqlx::query("DELETE FROM invitaciones WHERE id = $1")
        .bind(invitacion_id)
        .execute(&mut *tx)
        .await?;
    sqlx::query(
        "INSERT INTO vehiculo_accesos (vehiculo_id, usuario_id, permiso) VALUES ($1, $2, $3)
         ON CONFLICT (vehiculo_id, usuario_id) DO UPDATE SET permiso = EXCLUDED.permiso",
    )
    .bind(vehiculo_id)
    .bind(sesion.usuario_id)
    .bind(&permiso)
    .execute(&mut *tx)
    .await?;
    tx.commit().await?;
    let vehiculo = vehiculos::leer(&estado, sesion.usuario_id, vehiculo_id)
        .await?
        .ok_or(ErrorApi::NoEncontrado)?;
    Ok(Json(vehiculo))
}

#[derive(Serialize, sqlx::FromRow)]
pub struct Acceso {
    pub usuario_id: Uuid,
    pub email: String,
    pub permiso: String,
    pub creado_en: DateTime<Utc>,
}

pub async fn listar_accesos(
    State(estado): State<Estado>,
    sesion: Sesion,
    Path(vehiculo_id): Path<Uuid>,
) -> Result<Json<Vec<Acceso>>, ErrorApi> {
    exigir_propietario(&estado, sesion.usuario_id, vehiculo_id).await?;
    let accesos = sqlx::query_as::<_, Acceso>(
        "SELECT a.usuario_id, u.email, a.permiso, a.creado_en
         FROM vehiculo_accesos a
         JOIN vehiculos v ON v.id = a.vehiculo_id
         JOIN usuarios u ON u.id = a.usuario_id
         WHERE v.id = $1 AND v.propietario_id = $2
         ORDER BY a.creado_en, a.usuario_id",
    )
    .bind(vehiculo_id)
    .bind(sesion.usuario_id)
    .fetch_all(&estado.pool)
    .await?;
    Ok(Json(accesos))
}

pub async fn quitar_acceso(
    State(estado): State<Estado>,
    sesion: Sesion,
    Path((vehiculo_id, usuario_id)): Path<(Uuid, Uuid)>,
) -> Result<StatusCode, ErrorApi> {
    // Lo quita el propietario del vehículo o la propia persona que tiene el acceso.
    let quitado = sqlx::query(
        "DELETE FROM vehiculo_accesos a USING vehiculos v
         WHERE a.vehiculo_id = v.id AND a.vehiculo_id = $1 AND a.usuario_id = $2
           AND (v.propietario_id = $3 OR a.usuario_id = $3)",
    )
    .bind(vehiculo_id)
    .bind(usuario_id)
    .bind(sesion.usuario_id)
    .execute(&estado.pool)
    .await?
    .rows_affected()
        == 1;
    if quitado {
        return Ok(StatusCode::NO_CONTENT);
    }
    match permiso_sobre(&estado.pool, sesion.usuario_id, vehiculo_id).await? {
        // El propietario (o cualquiera que lo ve) pidiendo quitar un acceso que no existe.
        Some(Permiso::Propietario) => Err(ErrorApi::NoEncontrado),
        Some(_) => Err(ErrorApi::Prohibido(
            "solo el propietario puede quitar el acceso a otros",
        )),
        None => Err(ErrorApi::NoEncontrado),
    }
}
