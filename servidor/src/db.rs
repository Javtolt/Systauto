//! Conexión a Postgres y migraciones.

use std::time::Duration;

use sqlx::PgPool;
use sqlx::migrate::Migrator;
use sqlx::postgres::{PgConnectOptions, PgPoolOptions};

use crate::config::Config;

/// Migraciones de `migrations/`, metidas dentro del binario: la imagen no necesita la carpeta.
pub static MIGRACIONES: Migrator = sqlx::migrate!("./migrations");

/// Abre el grupo de conexiones. Espera como mucho 5 s por una conexión libre, para que una base caída no deje
/// peticiones colgadas.
pub async fn conectar(config: &Config) -> Result<PgPool, sqlx::Error> {
    PgPoolOptions::new()
        .max_connections(config.max_conexiones)
        .acquire_timeout(Duration::from_secs(5))
        .connect_with(opciones(config)?)
        .await
}

/// Opciones de conexión: las de la URL y, si se dio aparte, la contraseña.
pub fn opciones(config: &Config) -> Result<PgConnectOptions, sqlx::Error> {
    let opciones: PgConnectOptions = config.url_base_de_datos.parse()?;
    Ok(match &config.contrasena_base_de_datos {
        Some(c) => opciones.password(c),
        None => opciones,
    })
}

/// Aplica las migraciones pendientes. Si dos servidores arrancan a la vez, Postgres los pone en fila con un bloqueo.
pub async fn migrar(pool: &PgPool) -> Result<(), sqlx::migrate::MigrateError> {
    MIGRACIONES.run(pool).await
}
