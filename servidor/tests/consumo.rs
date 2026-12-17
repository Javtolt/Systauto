//! Consumo: cálculo a través de la API y permisos del vehículo. Datos inventados.

mod comun;

use axum::http::{Method, StatusCode};
use comun::Api;
use serde_json::json;
use sqlx::PgPool;

#[sqlx::test]
async fn calcula_de_lleno_a_lleno_y_no_se_ve_lo_ajeno(pool: PgPool) {
    let api = Api::nueva(pool, true);
    let a = api.cuenta_con_sesion("a@ejemplo.test").await;
    let b = api.cuenta_con_sesion("b@ejemplo.test").await;
    let vehiculo = api.vehiculo(&a, json!({ "nombre": "Coche de A" })).await;
    let ruta = format!("/api/vehiculos/{vehiculo}/registros");
    for (fecha, km, litros, lleno) in [
        ("2026-11-01", Some(10_000), 40_000, true),
        ("2026-11-05", None, 20_000, false),
        ("2026-11-09", Some(11_000), 30_000, true),
    ] {
        let (codigo, r) = api
            .pedir(
                Method::POST,
                &ruta,
                Some(&a),
                Some(
                    json!({ "tipo": "repostaje", "fecha": fecha, "odometro": km, "cantidad_milesimas": litros,
                             "unidad_cantidad": "l", "deposito_lleno": lleno, "importe_centimos": 6000 }),
                ),
            )
            .await;
        assert_eq!(codigo, StatusCode::CREATED, "{r}");
    }

    let consumo = format!("/api/vehiculos/{vehiculo}/consumo");
    let (codigo, c) = api.pedir(Method::GET, &consumo, Some(&a), None).await;
    assert_eq!(codigo, StatusCode::OK, "{c}");
    assert_eq!(c["tramos"].as_array().unwrap().len(), 1);
    assert_eq!(c["tramos"][0]["por_100km"], 5.0);
    assert_eq!(c["medias"][0]["unidad"], "l");

    // B no lo ve: 404, como si no existiera. Con permiso de lectura, sí.
    let (codigo, _) = api.pedir(Method::GET, &consumo, Some(&b), None).await;
    assert_eq!(codigo, StatusCode::NOT_FOUND);
    api.compartir(&vehiculo, "b@ejemplo.test", "lectura").await;
    let (codigo, _) = api.pedir(Method::GET, &consumo, Some(&b), None).await;
    assert_eq!(codigo, StatusCode::OK);

    // Sin sesión, nada.
    let (codigo, _) = api.pedir(Method::GET, &consumo, None, None).await;
    assert_eq!(codigo, StatusCode::UNAUTHORIZED);
}

#[sqlx::test]
async fn sin_repostajes_da_vacio(pool: PgPool) {
    let api = Api::nueva(pool, true);
    let a = api.cuenta_con_sesion("a@ejemplo.test").await;
    let vehiculo = api.vehiculo(&a, json!({ "nombre": "Coche nuevo" })).await;
    let (codigo, c) = api
        .pedir(
            Method::GET,
            &format!("/api/vehiculos/{vehiculo}/consumo"),
            Some(&a),
            None,
        )
        .await;
    assert_eq!(codigo, StatusCode::OK);
    assert_eq!(c, json!({ "tramos": [], "medias": [] }));
}
