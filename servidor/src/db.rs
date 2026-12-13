//! Conexión a Postgres y migraciones.

use std::time::Duration;

use sqlx::PgPool;
use sqlx::migrate::Migrator;
use sqlx::postgres::PgPoolOptions;

use crate::config::Config;

/// Migraciones de `migrations/`, metidas dentro del binario: la imagen no necesita la carpeta.
pub static MIGRACIONES: Migrator = sqlx::migrate!("./migrations");

/// Abre el grupo de conexiones. Espera como mucho 5 s por una conexión libre, para que una base caída no deje
/// peticiones colgadas.
pub async fn conectar(config: &Config) -> Result<PgPool, sqlx::Error> {
    PgPoolOptions::new()
        .max_connections(config.max_conexiones)
        .acquire_timeout(Duration::from_secs(5))
        .connect(&config.url_base_de_datos)
        .await
}

/// Aplica las migraciones pendientes. Si dos servidores arrancan a la vez, Postgres los pone en fila con un bloqueo.
pub async fn migrar(pool: &PgPool) -> Result<(), sqlx::migrate::MigrateError> {
    MIGRACIONES.run(pool).await
}
