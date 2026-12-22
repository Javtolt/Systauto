//! Servidor de Systauto: API y, más adelante, la web estática.

pub mod auth;
pub mod avisos;
pub mod compartir;
pub mod config;
pub mod consumo;
pub mod cuentas;
pub mod db;
pub mod error;
pub mod limites;
pub mod registros;
pub mod salud;
pub mod vehiculos;

use std::sync::Arc;

use axum::Router;
use axum::routing::{delete, get, post};
use sqlx::PgPool;
use tokio::sync::Semaphore;
use tower_http::trace::TraceLayer;

/// Lo que comparten todas las rutas.
#[derive(Clone)]
pub struct Estado {
    pub pool: PgPool,
    /// Si cualquiera puede crearse una cuenta (además de la primera). Cerrado por defecto.
    pub registro_abierto: bool,
    /// Cálculos de contraseña (Argon2, unos 19 MB cada uno) que pueden ir a la vez.
    pub calculos_contrasena: Arc<Semaphore>,
    /// Intentos fallidos de contraseña por cuenta.
    pub intentos: Arc<limites::LimiteIntentos>,
}

impl Estado {
    pub fn nuevo(pool: PgPool, registro_abierto: bool) -> Self {
        let nucleos = std::thread::available_parallelism().map_or(2, |n| n.get());
        Estado {
            pool,
            registro_abierto,
            calculos_contrasena: Arc::new(Semaphore::new(nucleos.clamp(1, 8))),
            intentos: Arc::default(),
        }
    }
}

pub fn app(estado: Estado) -> Router {
    let api = Router::new()
        .route("/cuentas", post(cuentas::crear_cuenta))
        .route("/sesiones", post(cuentas::iniciar_sesion))
        .route("/sesiones/actual", delete(cuentas::cerrar_sesion))
        .route("/yo", get(cuentas::yo).delete(cuentas::borrar_cuenta))
        .route("/yo/exportar", get(cuentas::exportar))
        .route("/vehiculos", get(vehiculos::listar).post(vehiculos::crear))
        .route(
            "/vehiculos/{id}",
            get(vehiculos::ver).put(vehiculos::cambiar).delete(vehiculos::borrar),
        )
        .route(
            "/vehiculos/{id}/registros",
            get(registros::listar).post(registros::crear),
        )
        .route("/vehiculos/{id}/consumo", get(consumo::ver))
        .route(
            "/registros/{id}",
            get(registros::ver).put(registros::cambiar).delete(registros::borrar),
        )
        .route("/avisos", get(avisos::listar_todos))
        .route("/vehiculos/{id}/avisos", get(avisos::listar).post(avisos::crear))
        .route(
            "/avisos/{id}",
            get(avisos::ver).put(avisos::cambiar).delete(avisos::borrar),
        )
        .route("/avisos/{id}/hecho", post(avisos::hecho))
        .route(
            "/vehiculos/{id}/invitaciones",
            post(compartir::invitar).delete(compartir::anular_invitaciones),
        )
        .route("/vehiculos/{id}/accesos", get(compartir::listar_accesos))
        .route("/vehiculos/{id}/accesos/{usuario_id}", delete(compartir::quitar_acceso))
        .route("/invitaciones/aceptar", post(compartir::aceptar));
    Router::new()
        .route("/health", get(salud::salud))
        .nest("/api", api)
        // Registra método, ruta y código de cada petición; nunca cuerpos ni cabeceras.
        .layer(TraceLayer::new_for_http())
        .with_state(estado)
}
