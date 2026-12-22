//! Pruebas contra un Postgres de verdad. `#[sqlx::test]` crea una base nueva para cada prueba, le aplica las
//! migraciones y la borra al terminar. Necesita `DATABASE_URL` apuntando a un Postgres de pruebas.

use axum::body::Body;
use axum::http::{Request, StatusCode};
use http_body_util::BodyExt;
use sqlx::PgPool;
use sqlx::postgres::PgPoolOptions;
use systauto::{Estado, app};
use tower::ServiceExt;

async fn pedir_salud(pool: PgPool) -> (StatusCode, serde_json::Value) {
    let respuesta = app(Estado::nuevo(pool, false))
        .oneshot(Request::get("/health").body(Body::empty()).unwrap())
        .await
        .unwrap();
    let codigo = respuesta.status();
    let cuerpo = respuesta.into_body().collect().await.unwrap().to_bytes();
    (codigo, serde_json::from_slice(&cuerpo).unwrap())
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn salud_ok_con_base_de_datos(pool: PgPool) {
    let (codigo, cuerpo) = pedir_salud(pool).await;
    assert_eq!(codigo, StatusCode::OK);
    assert_eq!(cuerpo["estado"], "ok");
    assert_eq!(cuerpo["base_de_datos"], "ok");
    assert_eq!(cuerpo["version"], env!("CARGO_PKG_VERSION"));
}

#[tokio::test]
async fn salud_503_sin_base_de_datos() {
    // Un puerto donde no escucha nadie: la conexión falla al primer intento.
    let pool = PgPoolOptions::new()
        .acquire_timeout(std::time::Duration::from_secs(1))
        .connect_lazy("postgres://nadie:nada@127.0.0.1:1/ninguna")
        .unwrap();
    let (codigo, cuerpo) = pedir_salud(pool).await;
    assert_eq!(codigo, StatusCode::SERVICE_UNAVAILABLE);
    assert_eq!(cuerpo["estado"], "error");
    // La respuesta no cuenta dónde está la base ni por qué falló.
    let texto = cuerpo.to_string();
    assert!(!texto.contains("127.0.0.1") && !texto.contains("nadie"));
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn las_migraciones_quedan_apuntadas(pool: PgPool) {
    let aplicadas: i64 = sqlx::query_scalar("SELECT count(*) FROM _sqlx_migrations WHERE success")
        .fetch_one(&pool)
        .await
        .unwrap();
    assert_eq!(aplicadas, systauto::db::MIGRACIONES.iter().count() as i64);
}

#[sqlx::test(migrations = false)]
async fn migrar_dos_veces_no_falla(pool: PgPool) {
    systauto::db::migrar(&pool).await.unwrap();
    systauto::db::migrar(&pool).await.unwrap();
}

/// Una contraseña con caracteres que romperían una URL (`/`, `@`, `%`, `#`) funciona si va en
/// `SYSTAUTO_DATABASE_PASSWORD`.
#[sqlx::test(migrations = false)]
async fn contrasena_aparte_con_caracteres_raros(pool: PgPool) {
    let contrasena = "a/b@c%20#d e";
    sqlx::query("DROP ROLE IF EXISTS prueba_contrasena")
        .execute(&pool)
        .await
        .unwrap();
    sqlx::query("CREATE ROLE prueba_contrasena LOGIN PASSWORD 'a/b@c%20#d e'")
        .execute(&pool)
        .await
        .unwrap();
    let base = std::env::var("DATABASE_URL").unwrap();
    let opciones: sqlx::postgres::PgConnectOptions = base.parse().unwrap();
    let url = format!(
        "postgres://prueba_contrasena@{}:{}/{}",
        opciones.get_host(),
        opciones.get_port(),
        opciones.get_database().unwrap_or("postgres")
    );
    let config = systauto::config::Config::desde(|k| match k {
        "SYSTAUTO_DATABASE_URL" => Some(url.clone()),
        "SYSTAUTO_DATABASE_PASSWORD" => Some(contrasena.into()),
        _ => None,
    })
    .unwrap();
    let otra = systauto::db::conectar(&config).await.unwrap();
    let uno: i32 = sqlx::query_scalar("SELECT 1").fetch_one(&otra).await.unwrap();
    assert_eq!(uno, 1);
    otra.close().await;
    sqlx::query("DROP ROLE prueba_contrasena").execute(&pool).await.unwrap();
}
