//! Errores de la API. La respuesta lleva solo un texto corto (`{"error": "..."}`); el detalle de un fallo interno va
//! al log, nunca a quien llama.

use axum::Json;
use axum::http::{StatusCode, header};
use axum::response::{IntoResponse, Response};
use serde_json::json;

#[derive(Debug)]
pub enum ErrorApi {
    /// 400: la petición no es válida. El texto dice qué falta o qué está mal, sin repetir el valor recibido.
    NoValida(&'static str),
    /// 401: sin sesión, con una sesión caducada o con credenciales incorrectas.
    NoAutenticado(&'static str),
    /// 403: se ve el recurso, pero no se puede hacer esto con él (o el registro está cerrado).
    Prohibido(&'static str),
    /// 404: no existe o no es tuyo. Se responde igual en los dos casos para no revelar lo que es de otro.
    NoEncontrado,
    /// 409: choca con algo que ya existe.
    Conflicto(&'static str),
    /// 413: el cuerpo supera el tamaño máximo.
    DemasiadoGrande(&'static str),
    /// 503: este servidor no tiene configurado lo que hace falta (por ejemplo, el almacén de archivos).
    NoDisponible(&'static str),
    /// 429: demasiados intentos fallidos; lleva los segundos que hay que esperar (cabecera `Retry-After`).
    DemasiadosIntentos(u64),
    /// 500: fallo interno. El detalle ya se ha apuntado en el log.
    Interno,
}

impl IntoResponse for ErrorApi {
    fn into_response(self) -> Response {
        let (codigo, texto) = match self {
            ErrorApi::NoValida(t) => (StatusCode::BAD_REQUEST, t),
            ErrorApi::NoAutenticado(t) => (StatusCode::UNAUTHORIZED, t),
            ErrorApi::Prohibido(t) => (StatusCode::FORBIDDEN, t),
            ErrorApi::NoEncontrado => (StatusCode::NOT_FOUND, "no encontrado"),
            ErrorApi::Conflicto(t) => (StatusCode::CONFLICT, t),
            ErrorApi::DemasiadoGrande(t) => (StatusCode::PAYLOAD_TOO_LARGE, t),
            ErrorApi::NoDisponible(t) => (StatusCode::SERVICE_UNAVAILABLE, t),
            ErrorApi::DemasiadosIntentos(segundos) => {
                return (
                    StatusCode::TOO_MANY_REQUESTS,
                    [(header::RETRY_AFTER, segundos.to_string())],
                    Json(json!({ "error": "demasiados intentos fallidos; prueba más tarde" })),
                )
                    .into_response();
            }
            ErrorApi::Interno => (StatusCode::INTERNAL_SERVER_ERROR, "error interno"),
        };
        (codigo, Json(json!({ "error": texto }))).into_response()
    }
}

impl From<sqlx::Error> for ErrorApi {
    fn from(e: sqlx::Error) -> Self {
        if let sqlx::Error::Database(d) = &e {
            // Un alta coincidió con el borrado de ese mismo id (disparador de la migración 0009).
            if d.code().as_deref() == Some("SY001") {
                return crate::vehiculos::YA_BORRADO;
            }
            // Aquello a lo que apunta la fila (su vehículo, por ejemplo) se borró mientras se guardaba.
            if d.is_foreign_key_violation() {
                return ErrorApi::NoEncontrado;
            }
        }
        // Los errores de Postgres dan el mensaje y el nombre de la restricción, no los valores de la fila.
        tracing::error!(error = %e, "error de base de datos");
        ErrorApi::Interno
    }
}

/// Si el error de la base es por romper una restricción `UNIQUE` (o la clave primaria).
pub fn es_duplicado(e: &sqlx::Error) -> bool {
    matches!(e, sqlx::Error::Database(d) if d.is_unique_violation())
}
