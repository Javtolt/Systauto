//! Lo que se abre dentro de Home Assistant (ingress): la web, la API que usa y el alta de la primera cuenta, que es la
//! de administración. Para ver los datos hay que entrar con la cuenta de Systauto: haber entrado en Home Assistant no
//! basta, porque su usuario puede compartirlo toda la casa.
//!
//! El puerto de la API lo ve toda la red de casa: si la primera cuenta se pudiera crear por ahí, se la quedaría quien
//! llegara antes. Por eso, en la app de Home Assistant solo se crea aquí. Esta página va en otro puerto, que no se
//! publica y que solo atiende al proxy de Home Assistant, que ya ha comprobado que quien llega ha iniciado sesión en él.

use std::net::{IpAddr, Ipv4Addr, SocketAddr};

use axum::body::Bytes;
use axum::extract::{ConnectInfo, Request, State};
use axum::http::{HeaderMap, StatusCode, header};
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
///
/// `web` es el `index.html` de la carpeta `web/` ya compilada, que lleva dentro el código y los estilos.
pub fn app(estado: Estado, permitida: IpAddr, web: Bytes) -> Router {
    Router::new()
        .route("/", get(move || async move { pagina(web) }))
        .route("/estado", get(ver_estado))
        .route("/cuentas", post(crear_cuenta))
        .nest("/api", crate::api())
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

fn pagina(web: Bytes) -> impl IntoResponse {
    (
        [
            (header::CONTENT_TYPE, "text/html; charset=utf-8"),
            (header::CACHE_CONTROL, "no-store"),
            (header::X_CONTENT_TYPE_OPTIONS, "nosniff"),
            (header::REFERRER_POLICY, "no-referrer"),
            (
                header::CONTENT_SECURITY_POLICY,
                // La propia página solo deja correr su código, por su huella (`web/vite.config.ts`): por eso aquí se
                // permite el código en línea. Se aplican las dos políticas.
                "default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src 'self'; \
                 connect-src 'self'; form-action 'none'; base-uri 'none'; frame-ancestors 'self'",
            ),
        ],
        web,
    )
}

/// `quien` es el usuario de Home Assistant que tiene la página abierta, según la cabecera que pone su proxy (y que
/// quita si la manda el navegador). La web lo usa para no dejar abierta la sesión de Systauto cuando, en la misma
/// pestaña, entra en Home Assistant otra persona. No da permiso para nada.
async fn ver_estado(State(estado): State<Estado>, cabeceras: HeaderMap) -> Result<Json<Value>, ErrorApi> {
    let quien = cabeceras.get("x-remote-user-id").and_then(|v| v.to_str().ok());
    Ok(Json(
        json!({ "hay_cuentas": cuentas::hay_cuentas(&estado).await?, "quien": quien }),
    ))
}

async fn crear_cuenta(
    State(estado): State<Estado>,
    Json(datos): Json<Credenciales>,
) -> Result<(StatusCode, Json<Cuenta>), ErrorApi> {
    cuentas::alta(&estado, datos, true).await
}
