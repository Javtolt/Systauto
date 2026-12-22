//! Compartir vehículos con invitaciones. Datos inventados.

mod comun;

use axum::http::{Method, StatusCode};
use comun::Api;
use serde_json::{Value, json};
use sqlx::PgPool;

/// A, B y C con sesión; A tiene un vehículo.
async fn preparar(pool: PgPool) -> (Api, String, String, String, String) {
    let api = Api::nueva(pool, true);
    let a = api.cuenta_con_sesion("a@ejemplo.test").await;
    let b = api.cuenta_con_sesion("b@ejemplo.test").await;
    let c = api.cuenta_con_sesion("c@ejemplo.test").await;
    let (_, v) = api
        .pedir(
            Method::POST,
            "/api/vehiculos",
            Some(&a),
            Some(json!({ "nombre": "Coche de A" })),
        )
        .await;
    (api, a, b, c, v["id"].as_str().unwrap().to_owned())
}

async fn invitar(api: &Api, token: &str, id: &str, permiso: &str) -> (StatusCode, Value) {
    api.pedir(
        Method::POST,
        &format!("/api/vehiculos/{id}/invitaciones"),
        Some(token),
        Some(json!({ "permiso": permiso })),
    )
    .await
}

async fn aceptar(api: &Api, sesion: &str, invitacion: &str) -> (StatusCode, Value) {
    api.pedir(
        Method::POST,
        "/api/invitaciones/aceptar",
        Some(sesion),
        Some(json!({ "token": invitacion })),
    )
    .await
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn invitar_y_aceptar_da_el_permiso(pool: PgPool) {
    let (api, a, b, _, id) = preparar(pool).await;
    let (codigo, inv) = invitar(&api, &a, &id, "edicion").await;
    assert_eq!(codigo, StatusCode::CREATED);
    let (codigo, v) = aceptar(&api, &b, inv["token"].as_str().unwrap()).await;
    assert_eq!(codigo, StatusCode::OK);
    assert_eq!(v["permiso"], "edicion");
    let ruta = format!("/api/vehiculos/{id}");
    assert_eq!(
        api.pedir(Method::PUT, &ruta, Some(&b), Some(json!({ "nombre": "Cambiado" })))
            .await
            .0,
        StatusCode::OK
    );
    // El propietario ve quién tiene acceso.
    let (codigo, accesos) = api.pedir(Method::GET, &format!("{ruta}/accesos"), Some(&a), None).await;
    assert_eq!(codigo, StatusCode::OK);
    assert_eq!(accesos[0]["email"], "b@ejemplo.test");
    assert_eq!(accesos[0]["permiso"], "edicion");
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn una_invitacion_solo_vale_una_vez(pool: PgPool) {
    let (api, a, b, c, id) = preparar(pool).await;
    let (_, inv) = invitar(&api, &a, &id, "lectura").await;
    let token = inv["token"].as_str().unwrap();
    assert_eq!(aceptar(&api, &b, token).await.0, StatusCode::OK);
    assert_eq!(aceptar(&api, &c, token).await.0, StatusCode::BAD_REQUEST);
    let ruta = format!("/api/vehiculos/{id}");
    assert_eq!(
        api.pedir(Method::GET, &ruta, Some(&c), None).await.0,
        StatusCode::NOT_FOUND
    );
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn aceptar_a_la_vez_solo_entra_uno(pool: PgPool) {
    let (api, a, b, c, _) = preparar(pool).await;
    let (_, v) = api
        .pedir(
            Method::POST,
            "/api/vehiculos",
            Some(&a),
            Some(json!({ "nombre": "Otro" })),
        )
        .await;
    let (_, inv) = invitar(&api, &a, v["id"].as_str().unwrap(), "lectura").await;
    let token = inv["token"].as_str().unwrap();
    let (rb, rc) = tokio::join!(aceptar(&api, &b, token), aceptar(&api, &c, token));
    let mut codigos = [rb.0, rc.0];
    codigos.sort();
    assert_eq!(codigos, [StatusCode::OK, StatusCode::BAD_REQUEST]);
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn solo_el_propietario_invita_y_ve_los_accesos(pool: PgPool) {
    let (api, a, b, c, id) = preparar(pool).await;
    // Sin acceso: 404. Con lectura o edición: 403. Nadie puede regalar la propiedad.
    assert_eq!(invitar(&api, &b, &id, "lectura").await.0, StatusCode::NOT_FOUND);
    let (_, inv) = invitar(&api, &a, &id, "edicion").await;
    aceptar(&api, &b, inv["token"].as_str().unwrap()).await;
    assert_eq!(invitar(&api, &b, &id, "lectura").await.0, StatusCode::FORBIDDEN);
    assert_eq!(invitar(&api, &a, &id, "propietario").await.0, StatusCode::BAD_REQUEST);
    let accesos = format!("/api/vehiculos/{id}/accesos");
    assert_eq!(
        api.pedir(Method::GET, &accesos, Some(&b), None).await.0,
        StatusCode::FORBIDDEN
    );
    assert_eq!(
        api.pedir(Method::GET, &accesos, Some(&c), None).await.0,
        StatusCode::NOT_FOUND
    );
    let invitaciones = format!("/api/vehiculos/{id}/invitaciones");
    assert_eq!(
        api.pedir(Method::DELETE, &invitaciones, Some(&b), None).await.0,
        StatusCode::FORBIDDEN
    );
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn invitaciones_caducadas_anuladas_o_inventadas_no_valen(pool: PgPool) {
    let (api, a, b, _, id) = preparar(pool).await;
    let (_, inv) = invitar(&api, &a, &id, "lectura").await;
    sqlx::query("UPDATE invitaciones SET caduca_en = now() - interval '1 second'")
        .execute(api.pool())
        .await
        .unwrap();
    assert_eq!(
        aceptar(&api, &b, inv["token"].as_str().unwrap()).await.0,
        StatusCode::BAD_REQUEST
    );

    let (_, inv) = invitar(&api, &a, &id, "lectura").await;
    let ruta = format!("/api/vehiculos/{id}/invitaciones");
    assert_eq!(
        api.pedir(Method::DELETE, &ruta, Some(&a), None).await.0,
        StatusCode::NO_CONTENT
    );
    assert_eq!(
        aceptar(&api, &b, inv["token"].as_str().unwrap()).await.0,
        StatusCode::BAD_REQUEST
    );

    assert_eq!(aceptar(&api, &b, &"0".repeat(64)).await.0, StatusCode::BAD_REQUEST);
    assert_eq!(aceptar(&api, &b, "' OR 1=1 --").await.0, StatusCode::BAD_REQUEST);
    assert_eq!(
        api.pedir(Method::GET, &format!("/api/vehiculos/{id}"), Some(&b), None)
            .await
            .0,
        StatusCode::NOT_FOUND
    );
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn el_propietario_no_gasta_su_propia_invitacion(pool: PgPool) {
    let (api, a, b, _, id) = preparar(pool).await;
    let (_, inv) = invitar(&api, &a, &id, "lectura").await;
    let token = inv["token"].as_str().unwrap();
    assert_eq!(aceptar(&api, &a, token).await.0, StatusCode::CONFLICT);
    assert_eq!(aceptar(&api, &b, token).await.0, StatusCode::OK);
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn quitar_y_salirse(pool: PgPool) {
    let (api, a, b, c, id) = preparar(pool).await;
    for sesion in [&b, &c] {
        let (_, inv) = invitar(&api, &a, &id, "lectura").await;
        aceptar(&api, sesion, inv["token"].as_str().unwrap()).await;
    }
    let id_b = api.id_de("b@ejemplo.test").await;
    let id_c = api.id_de("c@ejemplo.test").await;
    // C no puede echar a B.
    let ruta_b = format!("/api/vehiculos/{id}/accesos/{id_b}");
    assert_eq!(
        api.pedir(Method::DELETE, &ruta_b, Some(&c), None).await.0,
        StatusCode::FORBIDDEN
    );
    // El propietario echa a B; C se sale solo.
    assert_eq!(
        api.pedir(Method::DELETE, &ruta_b, Some(&a), None).await.0,
        StatusCode::NO_CONTENT
    );
    let ruta_c = format!("/api/vehiculos/{id}/accesos/{id_c}");
    assert_eq!(
        api.pedir(Method::DELETE, &ruta_c, Some(&c), None).await.0,
        StatusCode::NO_CONTENT
    );
    let ruta = format!("/api/vehiculos/{id}");
    assert_eq!(
        api.pedir(Method::GET, &ruta, Some(&b), None).await.0,
        StatusCode::NOT_FOUND
    );
    assert_eq!(
        api.pedir(Method::GET, &ruta, Some(&c), None).await.0,
        StatusCode::NOT_FOUND
    );
    assert_eq!(api.pedir(Method::GET, &ruta, Some(&a), None).await.0, StatusCode::OK);
}
