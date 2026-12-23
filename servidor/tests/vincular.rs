//! Entrar en un móvil con el código de un QR. Correos inventados.

mod comun;

use axum::http::{Method, StatusCode};
use comun::Api;
use serde_json::json;
use sqlx::PgPool;

async fn pedir_codigo(api: &Api, token: &str) -> String {
    let (estado, v) = api.pedir(Method::POST, "/api/vinculos", Some(token), None).await;
    assert_eq!(estado, StatusCode::CREATED, "{v}");
    v["codigo"].as_str().unwrap().to_owned()
}

async fn canjear(api: &Api, codigo: &str) -> (StatusCode, serde_json::Value) {
    let cuerpo = json!({ "codigo": codigo });
    api.pedir(Method::POST, "/api/vinculos/canjear", None, Some(cuerpo))
        .await
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn el_codigo_abre_una_sesion_de_esa_cuenta_y_solo_una_vez(pool: PgPool) {
    let api = Api::nueva(pool, true);
    let ana = api.cuenta_con_sesion("ana@ejemplo.test").await;
    let bea = api.cuenta_con_sesion("bea@ejemplo.test").await;
    let codigo = pedir_codigo(&api, &ana).await;
    pedir_codigo(&api, &bea).await;

    let (estado, sesion) = canjear(&api, &codigo).await;
    assert_eq!(estado, StatusCode::CREATED);
    let movil = sesion["token"].as_str().unwrap();
    assert_ne!(movil, ana);
    let (_, yo) = api.pedir(Method::GET, "/api/yo", Some(movil), None).await;
    assert_eq!(yo["email"], "ana@ejemplo.test");
    assert_eq!(canjear(&api, &codigo).await.0, StatusCode::BAD_REQUEST);

    // Cerrar la del ordenador no cierra la del móvil.
    api.pedir(Method::DELETE, "/api/sesiones/actual", Some(&ana), None)
        .await;
    assert_eq!(
        api.pedir(Method::GET, "/api/yo", Some(movil), None).await.0,
        StatusCode::OK
    );
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn no_vale_caducado_anulado_sustituido_ni_inventado(pool: PgPool) {
    let api = Api::nueva(pool, true);
    let ana = api.cuenta_con_sesion("ana@ejemplo.test").await;

    let caducado = pedir_codigo(&api, &ana).await;
    sqlx::query("UPDATE vinculos SET caduca_en = now() - interval '1 second'")
        .execute(api.pool())
        .await
        .unwrap();
    assert_eq!(canjear(&api, &caducado).await.0, StatusCode::BAD_REQUEST);

    let viejo = pedir_codigo(&api, &ana).await;
    let nuevo = pedir_codigo(&api, &ana).await;
    assert_eq!(canjear(&api, &viejo).await.0, StatusCode::BAD_REQUEST);

    let (estado, _) = api.pedir(Method::DELETE, "/api/vinculos", Some(&ana), None).await;
    assert_eq!(estado, StatusCode::NO_CONTENT);
    assert_eq!(canjear(&api, &nuevo).await.0, StatusCode::BAD_REQUEST);

    for inventado in ["", "abc", &"0".repeat(64), &ana] {
        assert_eq!(canjear(&api, inventado).await.0, StatusCode::BAD_REQUEST, "{inventado}");
    }
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn hace_falta_sesion_y_en_la_base_no_queda_el_codigo(pool: PgPool) {
    let api = Api::nueva(pool, true);
    for metodo in [Method::POST, Method::DELETE] {
        let (estado, _) = api.pedir(metodo, "/api/vinculos", None, None).await;
        assert_eq!(estado, StatusCode::UNAUTHORIZED);
    }
    let ana = api.cuenta_con_sesion("ana@ejemplo.test").await;
    let codigo = pedir_codigo(&api, &ana).await;
    let guardado: Vec<u8> = sqlx::query_scalar("SELECT hash_token FROM vinculos")
        .fetch_one(api.pool())
        .await
        .unwrap();
    assert_eq!(guardado, systauto::auth::hash_token(&codigo));
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn dos_canjes_a_la_vez_solo_abren_una_sesion(pool: PgPool) {
    let api = Api::nueva(pool, true);
    let ana = api.cuenta_con_sesion("ana@ejemplo.test").await;
    let codigo = pedir_codigo(&api, &ana).await;
    let (a, b) = tokio::join!(canjear(&api, &codigo), canjear(&api, &codigo));
    let buenos = [a.0, b.0].iter().filter(|e| **e == StatusCode::CREATED).count();
    assert_eq!(buenos, 1);
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn anular_un_codigo_viejo_no_se_lleva_el_nuevo(pool: PgPool) {
    let api = Api::nueva(pool, true);
    let ana = api.cuenta_con_sesion("ana@ejemplo.test").await;
    let viejo = pedir_codigo(&api, &ana).await;
    let nuevo = pedir_codigo(&api, &ana).await;
    let anular = |codigo: String| {
        let cuerpo = json!({ "codigo": codigo });
        api.pedir(Method::DELETE, "/api/vinculos", Some(&ana), Some(cuerpo))
    };
    // La anulación del primero llega cuando ya se ha pedido el segundo.
    assert_eq!(anular(viejo).await.0, StatusCode::NO_CONTENT);
    assert_eq!(canjear(&api, &nuevo).await.0, StatusCode::CREATED);
    let otro = pedir_codigo(&api, &ana).await;
    assert_eq!(anular(otro.clone()).await.0, StatusCode::NO_CONTENT);
    assert_eq!(canjear(&api, &otro).await.0, StatusCode::BAD_REQUEST);
}
