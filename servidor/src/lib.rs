//! Servidor de Systauto: API y, más adelante, la web estática.

pub mod config;
pub mod db;
pub mod salud;

use axum::Router;
use axum::routing::get;
use sqlx::PgPool;
use tower_http::trace::TraceLayer;

/// Lo que comparten todas las rutas.
#[derive(Clone)]
pub struct Estado {
    pub pool: PgPool,
}

pub fn app(estado: Estado) -> Router {
    Router::new()
        .route("/health", get(salud::salud))
        // Registra método, ruta y código de cada petición; nunca cuerpos ni cabeceras.
        .layer(TraceLayer::new_for_http())
        .with_state(estado)
}
