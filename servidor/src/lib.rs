//! Servidor de Systauto: API y, más adelante, la web estática.

pub mod archivos;
pub mod auth;
pub mod avisos;
pub mod compartir;
pub mod config;
pub mod consumo;
pub mod cuentas;
pub mod db;
pub mod error;
pub mod importar;
pub mod ingress;
pub mod limites;
pub mod registros;
pub mod salud;
pub mod vehiculos;
pub mod vincular;

use std::sync::Arc;

use axum::Router;
use axum::extract::DefaultBodyLimit;
use axum::http::Request;
use axum::routing::{delete, get, post, put};
use sqlx::PgPool;
use tokio::sync::Semaphore;
use tower_http::trace::TraceLayer;

/// Lo que comparten todas las rutas.
#[derive(Clone)]
pub struct Estado {
    pub pool: PgPool,
    /// Si cualquiera puede crearse una cuenta (además de la primera). Cerrado por defecto.
    pub registro_abierto: bool,
    /// Si la primera cuenta se crea solo desde la página de Home Assistant (`ingress.rs`) y no por la API.
    pub primera_cuenta_por_ingress: bool,
    /// Cálculos de contraseña (Argon2, unos 19 MB cada uno) que pueden ir a la vez.
    pub calculos_contrasena: Arc<Semaphore>,
    /// Almacén de archivos y firma de sus URL.
    pub archivos: archivos::Archivos,
    /// Intentos fallidos de contraseña por cuenta.
    pub intentos: Arc<limites::LimiteIntentos>,
}

impl Estado {
    pub fn nuevo(pool: PgPool, registro_abierto: bool) -> Self {
        let nucleos = std::thread::available_parallelism().map_or(2, |n| n.get());
        Estado {
            pool,
            registro_abierto,
            primera_cuenta_por_ingress: false,
            calculos_contrasena: Arc::new(Semaphore::new(nucleos.clamp(1, 8))),
            archivos: archivos::Archivos::nuevos(config::MAX_SUBIDA_MB_POR_DEFECTO * 1024 * 1024),
            intentos: Arc::default(),
        }
    }

    /// La API deja de crear la primera cuenta: solo se puede desde la página de Home Assistant.
    pub fn con_primera_cuenta_por_ingress(mut self) -> Self {
        self.primera_cuenta_por_ingress = true;
        self
    }

    /// Cambia el almacén de archivos (sin él, no se pueden subir fotos).
    pub fn con_archivos(mut self, archivos: archivos::Archivos) -> Self {
        self.archivos = archivos;
        self
    }
}

/// Rutas de la API, sin el `/api` de delante.
fn api() -> Router<Estado> {
    Router::new()
        .route("/cuentas", post(cuentas::crear_cuenta))
        .route("/sesiones", post(cuentas::iniciar_sesion))
        .route("/sesiones/actual", delete(cuentas::cerrar_sesion))
        .route("/vinculos", post(vincular::crear).delete(vincular::anular))
        .route("/vinculos/canjear", post(vincular::canjear))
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
        .route(
            "/vehiculos/{id}/importaciones",
            get(importar::listar)
                .post(importar::crear)
                .layer(DefaultBodyLimit::max(importar::MAX_CUERPO)),
        )
        .route("/importaciones/{id}", delete(importar::deshacer))
        .route("/vehiculos/{id}/consumo", get(consumo::ver))
        .route(
            "/vehiculos/{id}/foto",
            // El tamaño máximo lo aplica `poner_foto` al leer el cuerpo (después de comprobar el permiso).
            put(vehiculos::poner_foto)
                .delete(vehiculos::quitar_foto)
                .layer(DefaultBodyLimit::disable()),
        )
        .route("/archivos/{usuario}/{nombre}", get(archivos::descargar))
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
        .route("/invitaciones/aceptar", post(compartir::aceptar))
}

pub fn app(estado: Estado) -> Router {
    Router::new()
        .route("/health", get(salud::salud))
        .nest("/api", api())
        // Registra método, ruta y código de cada petición; nunca cuerpos, cabeceras ni la parte tras `?` (las URL
        // firmadas llevan ahí su firma).
        .layer(TraceLayer::new_for_http().make_span_with(
            |p: &Request<_>| tracing::debug_span!("peticion", metodo = %p.method(), ruta = %p.uri().path()),
        ))
        .with_state(estado)
}
