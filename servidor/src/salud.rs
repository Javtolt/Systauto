//! `GET /health`: si el servidor está vivo y llega a la base de datos. Lo usan Docker, Home Assistant y los
//! balanceadores. No pide sesión, así que no devuelve nada más que el estado y la versión.

use std::time::Duration;

use axum::Json;
use axum::extract::State;
use axum::http::StatusCode;
use serde::Serialize;

use crate::Estado;

#[derive(Serialize)]
pub struct Salud {
    pub estado: &'static str,
    pub base_de_datos: &'static str,
    pub version: &'static str,
}

pub async fn salud(State(estado): State<Estado>) -> (StatusCode, Json<Salud>) {
    let consulta = sqlx::query_scalar::<_, i32>("SELECT 1").fetch_one(&estado.pool);
    let bd_ok = matches!(tokio::time::timeout(Duration::from_secs(3), consulta).await, Ok(Ok(1)));
    if !bd_ok {
        // El detalle va al log, no a la respuesta (podría decir dónde está la base).
        tracing::warn!("comprobación de salud: no se llega a la base de datos");
    }
    let codigo = if bd_ok {
        StatusCode::OK
    } else {
        StatusCode::SERVICE_UNAVAILABLE
    };
    (
        codigo,
        Json(Salud {
            estado: if bd_ok { "ok" } else { "error" },
            base_de_datos: if bd_ok { "ok" } else { "error" },
            version: env!("CARGO_PKG_VERSION"),
        }),
    )
}
