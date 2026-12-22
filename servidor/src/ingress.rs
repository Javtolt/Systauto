//! Página que se abre dentro de Home Assistant (ingress). Hasta que exista la web, sirve para crear la primera
//! cuenta, que es la de administración.
//!
//! El puerto de la API lo ve toda la red de casa: si la primera cuenta se pudiera crear por ahí, se la quedaría quien
//! llegara antes. Por eso, en la app de Home Assistant solo se crea aquí. Esta página va en otro puerto, que no se
//! publica y que solo atiende al proxy de Home Assistant, que ya ha comprobado que quien llega ha iniciado sesión en él.

use std::net::{IpAddr, Ipv4Addr, SocketAddr};

use axum::extract::{ConnectInfo, Request, State};
use axum::http::{StatusCode, header};
use axum::middleware::{self, Next};
use axum::response::{IntoResponse, Response};
use axum::routing::{get, post};
use axum::{Json, Router};
use serde_json::{Value, json};

use crate::Estado;
use crate::cuentas::{self, Credenciales, Cuenta};
use crate::error::ErrorApi;

/// El proxy de ingress: siempre esta dirección, según la documentación de Home Assistant.
pub const IP_DE_HOME_ASSISTANT: IpAddr = IpAddr::V4(Ipv4Addr::new(172, 30, 32, 2));

/// Rutas de la página. Hay que servirla con `into_make_service_with_connect_info::<SocketAddr>()`; sin la dirección
/// de quien llama, no atiende a nadie.
pub fn app(estado: Estado, permitida: IpAddr) -> Router {
    Router::new()
        .route("/", get(pagina))
        .route("/pagina.js", get(guion))
        .route("/estado", get(ver_estado))
        .route("/cuentas", post(crear_cuenta))
        .layer(middleware::from_fn(move |peticion: Request, siguiente: Next| {
            solo_desde(permitida, peticion, siguiente)
        }))
        .with_state(estado)
}

async fn solo_desde(permitida: IpAddr, peticion: Request, siguiente: Next) -> Response {
    let origen = peticion
        .extensions()
        .get::<ConnectInfo<SocketAddr>>()
        .map(|c| c.0.ip().to_canonical());
    if origen != Some(permitida) {
        return StatusCode::FORBIDDEN.into_response();
    }
    siguiente.run(peticion).await
}

async fn pagina() -> impl IntoResponse {
    (
        [
            (header::CONTENT_TYPE, "text/html; charset=utf-8"),
            (header::CACHE_CONTROL, "no-store"),
            (
                header::CONTENT_SECURITY_POLICY,
                "default-src 'none'; script-src 'self'; style-src 'unsafe-inline'; connect-src 'self'; \
                 form-action 'none'; base-uri 'none'; frame-ancestors 'self'",
            ),
        ],
        include_str!("ingress/pagina.html"),
    )
}

async fn guion() -> impl IntoResponse {
    (
        [
            (header::CONTENT_TYPE, "text/javascript; charset=utf-8"),
            (header::CACHE_CONTROL, "no-store"),
        ],
        include_str!("ingress/pagina.js"),
    )
}

async fn ver_estado(State(estado): State<Estado>) -> Result<Json<Value>, ErrorApi> {
    Ok(Json(json!({ "hay_cuentas": cuentas::hay_cuentas(&estado).await? })))
}

async fn crear_cuenta(
    State(estado): State<Estado>,
    Json(datos): Json<Credenciales>,
) -> Result<(StatusCode, Json<Cuenta>), ErrorApi> {
    cuentas::alta(&estado, datos, true).await
}
