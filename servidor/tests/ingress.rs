//! La página de Home Assistant y la primera cuenta. Correos y contraseñas inventados.

mod comun;

use std::net::SocketAddr;

use axum::body::Body;
use axum::extract::ConnectInfo;
use axum::http::{Request, StatusCode};
use comun::{Api, CONTRASENA};
use serde_json::json;
use sqlx::PgPool;
use systauto::ingress::{self, IP_DE_HOME_ASSISTANT};
use tower::ServiceExt;

/// Pide algo a la página como si llegara desde `origen` (sin él, como si no se supiera de dónde).
async fn pedir(api: &Api, origen: Option<&str>, metodo: &str, ruta: &str, email: &str) -> StatusCode {
    let mut peticion = Request::builder()
        .method(metodo)
        .uri(ruta)
        .header("content-type", "application/json")
        // No debe servir de nada: solo cuenta la dirección de la conexión.
        .header("x-forwarded-for", IP_DE_HOME_ASSISTANT.to_string())
        .body(Body::from(
            json!({ "email": email, "contrasena": CONTRASENA }).to_string(),
        ))
        .unwrap();
    if let Some(ip) = origen {
        let origen: SocketAddr = format!("{ip}:40000").parse().unwrap();
        peticion.extensions_mut().insert(ConnectInfo(origen));
    }
    ingress::app(api.estado.clone(), IP_DE_HOME_ASSISTANT, "<!doctype html>".into())
        .oneshot(peticion)
        .await
        .unwrap()
        .status()
}

fn en_home_assistant(pool: PgPool, registro_abierto: bool) -> Api {
    let mut api = Api::nueva(pool, registro_abierto);
    api.estado = api.estado.con_primera_cuenta_por_ingress();
    api
}

const HA: Option<&str> = Some("172.30.32.2");

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn la_primera_cuenta_solo_se_crea_desde_home_assistant(pool: PgPool) {
    let api = en_home_assistant(pool, false);
    assert_eq!(api.registrar("intruso@ejemplo.test").await.0, StatusCode::FORBIDDEN);

    assert_eq!(
        pedir(&api, HA, "POST", "/cuentas", "ana@ejemplo.test").await,
        StatusCode::CREATED
    );
    let admin: bool = sqlx::query_scalar("SELECT es_admin FROM usuarios WHERE email = 'ana@ejemplo.test'")
        .fetch_one(api.pool())
        .await
        .unwrap();
    assert!(admin);
    // Con la cuenta creada, el registro sigue cerrado por los dos sitios.
    assert_eq!(
        pedir(&api, HA, "POST", "/cuentas", "b@ejemplo.test").await,
        StatusCode::FORBIDDEN
    );
    assert_eq!(api.registrar("b@ejemplo.test").await.0, StatusCode::FORBIDDEN);
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn con_registro_abierto_la_primera_tambien_es_desde_home_assistant(pool: PgPool) {
    let api = en_home_assistant(pool, true);
    assert_eq!(api.registrar("intruso@ejemplo.test").await.0, StatusCode::FORBIDDEN);
    assert_eq!(
        pedir(&api, HA, "POST", "/cuentas", "ana@ejemplo.test").await,
        StatusCode::CREATED
    );
    let (codigo, cuenta) = api.registrar("b@ejemplo.test").await;
    assert_eq!(codigo, StatusCode::CREATED);
    assert_eq!(cuenta["es_admin"], false);
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn la_pagina_solo_atiende_al_proxy_de_home_assistant(pool: PgPool) {
    let api = en_home_assistant(pool, false);
    for origen in [Some("192.168.1.50"), Some("172.30.33.4"), Some("127.0.0.1"), None] {
        for (metodo, ruta) in [
            ("GET", "/"),
            ("GET", "/estado"),
            ("POST", "/cuentas"),
            ("GET", "/api/yo"),
        ] {
            assert_eq!(
                pedir(&api, origen, metodo, ruta, "intruso@ejemplo.test").await,
                StatusCode::FORBIDDEN,
                "{origen:?} {ruta}"
            );
        }
    }
    for ruta in ["/", "/estado"] {
        assert_eq!(pedir(&api, HA, "GET", ruta, "").await, StatusCode::OK, "{ruta}");
    }
    // Haber entrado en Home Assistant no basta para ver los datos.
    for ruta in ["/api/yo", "/api/vehiculos", "/api/avisos"] {
        assert_eq!(
            pedir(&api, HA, "GET", ruta, "").await,
            StatusCode::UNAUTHORIZED,
            "{ruta}"
        );
    }
}
