//! Avisos: permisos del vehículo, estado (vencido, pronto, al día), «hecho» y unidades. Datos inventados.

mod comun;

use axum::http::{Method, StatusCode};
use comun::Api;
use serde_json::{Value, json};
use sqlx::PgPool;
use uuid::Uuid;

/// Dos cuentas, A y B; A tiene un vehículo (en km) con un aviso de aceite cada 12 meses o 15.000 km.
async fn preparar(pool: PgPool) -> (Api, String, String, String, String) {
    let api = Api::nueva(pool, true);
    let a = api.cuenta_con_sesion("a@ejemplo.test").await;
    let b = api.cuenta_con_sesion("b@ejemplo.test").await;
    let vehiculo = api.vehiculo(&a, json!({ "nombre": "Coche de A" })).await;
    let (codigo, aviso) = api
        .pedir(
            Method::POST,
            &format!("/api/vehiculos/{vehiculo}/avisos"),
            Some(&a),
            Some(aceite()),
        )
        .await;
    assert_eq!(codigo, StatusCode::CREATED, "{aviso}");
    (api, a, b, vehiculo, aviso["id"].as_str().unwrap().to_owned())
}

fn aceite() -> Value {
    json!({ "tipo": "mantenimiento", "titulo": "Cambio de aceite", "proxima_fecha": "2027-06-30",
            "proximo_odometro": 135000, "cada_meses": 12, "cada_distancia": 15000 })
}

async fn apuntar_km(api: &Api, token: &str, vehiculo: &str, odometro: i64, unidad: &str) {
    let (codigo, r) = api
        .pedir(
            Method::POST,
            &format!("/api/vehiculos/{vehiculo}/registros"),
            Some(token),
            Some(json!({ "tipo": "lectura", "fecha": "2026-12-01", "odometro": odometro,
                         "unidad_distancia": unidad })),
        )
        .await;
    assert_eq!(codigo, StatusCode::CREATED, "{r}");
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn b_no_ve_ni_toca_los_avisos_de_a(pool: PgPool) {
    let (api, a, b, vehiculo, id) = preparar(pool).await;
    let uno = format!("/api/avisos/{id}");

    let (codigo, todos) = api.pedir(Method::GET, "/api/avisos", Some(&b), None).await;
    assert_eq!(codigo, StatusCode::OK);
    assert_eq!(todos, json!([]));
    assert_eq!(
        api.pedir(
            Method::GET,
            &format!("/api/vehiculos/{vehiculo}/avisos"),
            Some(&b),
            None
        )
        .await
        .0,
        StatusCode::NOT_FOUND
    );
    let (codigo, cuerpo) = api.pedir(Method::GET, &uno, Some(&b), None).await;
    assert_eq!(codigo, StatusCode::NOT_FOUND);
    assert!(!cuerpo.to_string().contains("aceite"));
    assert_eq!(
        api.pedir(Method::PUT, &uno, Some(&b), Some(aceite())).await.0,
        StatusCode::NOT_FOUND
    );
    assert_eq!(
        api.pedir(
            Method::POST,
            &format!("{uno}/hecho"),
            Some(&b),
            Some(json!({ "fecha": "2027-01-01", "odometro": 1 }))
        )
        .await
        .0,
        StatusCode::NOT_FOUND
    );
    assert_eq!(
        api.pedir(Method::DELETE, &uno, Some(&b), None).await.0,
        StatusCode::NOT_FOUND
    );
    assert_eq!(
        api.pedir(
            Method::POST,
            &format!("/api/vehiculos/{vehiculo}/avisos"),
            Some(&b),
            Some(aceite())
        )
        .await
        .0,
        StatusCode::NOT_FOUND
    );
    // Lo de A sigue igual.
    let (_, aviso) = api.pedir(Method::GET, &uno, Some(&a), None).await;
    assert_eq!(aviso["proximo_odometro"], 135000);
    assert_eq!(aviso["ultima_fecha"], Value::Null);
    let total: i64 = sqlx::query_scalar("SELECT count(*) FROM avisos")
        .fetch_one(api.pool())
        .await
        .unwrap();
    assert_eq!(total, 1);
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn compartido_en_lectura_se_ve_pero_no_se_marca(pool: PgPool) {
    let (api, _, b, vehiculo, id) = preparar(pool).await;
    api.compartir(&vehiculo, "b@ejemplo.test", "lectura").await;
    let uno = format!("/api/avisos/{id}");

    let (codigo, todos) = api.pedir(Method::GET, "/api/avisos", Some(&b), None).await;
    assert_eq!(codigo, StatusCode::OK);
    assert_eq!(todos.as_array().unwrap().len(), 1);
    assert_eq!(
        api.pedir(
            Method::POST,
            &format!("{uno}/hecho"),
            Some(&b),
            Some(json!({ "fecha": "2027-01-01", "odometro": 1 }))
        )
        .await
        .0,
        StatusCode::FORBIDDEN
    );
    assert_eq!(
        api.pedir(Method::PUT, &uno, Some(&b), Some(aceite())).await.0,
        StatusCode::FORBIDDEN
    );
    assert_eq!(
        api.pedir(Method::DELETE, &uno, Some(&b), None).await.0,
        StatusCode::FORBIDDEN
    );
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn el_estado_sale_de_la_fecha_y_de_los_km(pool: PgPool) {
    let (api, a, _, vehiculo, id) = preparar(pool).await;
    let uno = format!("/api/avisos/{id}");

    let (_, aviso) = api
        .pedir(Method::GET, &format!("{uno}?hoy=2027-01-10"), Some(&a), None)
        .await;
    assert_eq!(aviso["estado"], "al_dia");
    assert_eq!(aviso["odometro_actual"], Value::Null);
    // La fecha se acerca (30 días antes) y luego se pasa.
    let (_, aviso) = api
        .pedir(Method::GET, &format!("{uno}?hoy=2027-06-15"), Some(&a), None)
        .await;
    assert_eq!(aviso["estado"], "pronto");
    let (_, aviso) = api
        .pedir(Method::GET, &format!("{uno}?hoy=2027-07-01"), Some(&a), None)
        .await;
    assert_eq!(aviso["estado"], "vencido");
    // Por km: a 500 km es «pronto»; pasado, «vencido», aunque la fecha quede lejos.
    apuntar_km(&api, &a, &vehiculo, 134_500, "km").await;
    let (_, aviso) = api
        .pedir(Method::GET, &format!("{uno}?hoy=2027-01-10"), Some(&a), None)
        .await;
    assert_eq!(aviso["odometro_actual"], 134_500);
    assert_eq!(aviso["estado"], "pronto");
    apuntar_km(&api, &a, &vehiculo, 135_200, "km").await;
    let (_, todos) = api
        .pedir(Method::GET, "/api/avisos?hoy=2027-01-10", Some(&a), None)
        .await;
    assert_eq!(todos[0]["estado"], "vencido");
    // Una fecha mal escrita en `hoy` no se acepta.
    assert!(
        api.pedir(Method::GET, &format!("{uno}?hoy=mañana"), Some(&a), None)
            .await
            .0
            .is_client_error()
    );
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn las_millas_se_pasan_a_km(pool: PgPool) {
    let (api, a, _, vehiculo, id) = preparar(pool).await;
    // 10.000 millas = 16.093,44 km.
    apuntar_km(&api, &a, &vehiculo, 10_000, "mi").await;
    let (_, aviso) = api
        .pedir(Method::GET, &format!("/api/avisos/{id}"), Some(&a), None)
        .await;
    assert_eq!(aviso["unidad_distancia"], "km");
    assert_eq!(aviso["odometro_actual"], 16_093);
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn hecho_calcula_el_siguiente(pool: PgPool) {
    let (api, a, _, vehiculo, id) = preparar(pool).await;
    let hecho = format!("/api/avisos/{id}/hecho");

    // Se repite por km: sin cuentakilómetros no se puede marcar.
    let (codigo, _) = api
        .pedir(Method::POST, &hecho, Some(&a), Some(json!({ "fecha": "2027-01-31" })))
        .await;
    assert_eq!(codigo, StatusCode::BAD_REQUEST);

    let (codigo, aviso) = api
        .pedir(
            Method::POST,
            &hecho,
            Some(&a),
            Some(json!({ "fecha": "2027-01-31", "odometro": 131000 })),
        )
        .await;
    assert_eq!(codigo, StatusCode::OK, "{aviso}");
    assert_eq!(aviso["ultima_fecha"], "2027-01-31");
    assert_eq!(aviso["ultimo_odometro"], 131000);
    assert_eq!(aviso["proxima_fecha"], "2028-01-31");
    assert_eq!(aviso["proximo_odometro"], 146000);
    assert_eq!(aviso["odometro_actual"], 131000);

    // Cada mes desde el 31 de enero: el 28 de febrero, no el 3 de marzo.
    let (codigo, mensual) = api
        .pedir(
            Method::POST,
            &format!("/api/vehiculos/{vehiculo}/avisos"),
            Some(&a),
            Some(
                json!({ "tipo": "otro", "titulo": "Revisar presión", "proxima_fecha": "2027-01-31",
                         "cada_meses": 1 }),
            ),
        )
        .await;
    assert_eq!(codigo, StatusCode::CREATED);
    let (codigo, mensual) = api
        .pedir(
            Method::POST,
            &format!("/api/avisos/{}/hecho", mensual["id"].as_str().unwrap()),
            Some(&a),
            Some(json!({ "fecha": "2027-01-31" })),
        )
        .await;
    assert_eq!(codigo, StatusCode::OK);
    assert_eq!(mensual["proxima_fecha"], "2027-02-28");
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn un_aviso_sin_repeticion_no_se_marca(pool: PgPool) {
    let (api, a, _, vehiculo, _) = preparar(pool).await;
    let (codigo, itv) = api
        .pedir(
            Method::POST,
            &format!("/api/vehiculos/{vehiculo}/avisos"),
            Some(&a),
            Some(json!({ "tipo": "itv", "titulo": "ITV", "proxima_fecha": "2027-03-10", "antelacion_dias": 45 })),
        )
        .await;
    assert_eq!(codigo, StatusCode::CREATED, "{itv}");
    assert_eq!(itv["antelacion_dias"], 45);
    let ruta = format!("/api/avisos/{}", itv["id"].as_str().unwrap());
    let (codigo, _) = api
        .pedir(
            Method::POST,
            &format!("{ruta}/hecho"),
            Some(&a),
            Some(json!({ "fecha": "2027-03-01" })),
        )
        .await;
    assert_eq!(codigo, StatusCode::BAD_REQUEST);
    // Se cambia la fecha a mano; lo de la última vez no se toca desde aquí.
    let (codigo, itv) = api
        .pedir(
            Method::PUT,
            &ruta,
            Some(&a),
            Some(json!({ "tipo": "itv", "titulo": "ITV", "proxima_fecha": "2029-03-10" })),
        )
        .await;
    assert_eq!(codigo, StatusCode::OK);
    assert_eq!(itv["proxima_fecha"], "2029-03-10");
    assert_eq!(itv["antelacion_dias"], 30);
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn crear_con_id_del_movil_no_duplica(pool: PgPool) {
    let (api, a, b, vehiculo, _) = preparar(pool).await;
    let id = Uuid::new_v4().to_string();
    let mut datos = aceite();
    datos["id"] = json!(id);
    let ruta = format!("/api/vehiculos/{vehiculo}/avisos");
    assert_eq!(
        api.pedir(Method::POST, &ruta, Some(&a), Some(datos.clone())).await.0,
        StatusCode::CREATED
    );
    assert_eq!(
        api.pedir(Method::POST, &ruta, Some(&a), Some(datos.clone())).await.0,
        StatusCode::OK
    );
    let suyo = api.vehiculo(&b, json!({ "nombre": "Coche de B" })).await;
    assert_eq!(
        api.pedir(
            Method::POST,
            &format!("/api/vehiculos/{suyo}/avisos"),
            Some(&b),
            Some(datos)
        )
        .await
        .0,
        StatusCode::CONFLICT
    );
    let total: i64 = sqlx::query_scalar("SELECT count(*) FROM avisos")
        .fetch_one(api.pool())
        .await
        .unwrap();
    assert_eq!(total, 2);
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn valida_los_datos_del_aviso(pool: PgPool) {
    let (api, a, _, vehiculo, _) = preparar(pool).await;
    let ruta = format!("/api/vehiculos/{vehiculo}/avisos");
    let malos = [
        json!({ "tipo": "itv", "titulo": "Sin cuándo" }),
        json!({ "tipo": "fiesta", "titulo": "x", "proxima_fecha": "2027-01-01" }),
        json!({ "tipo": "itv", "titulo": "  ", "proxima_fecha": "2027-01-01" }),
        json!({ "tipo": "itv", "titulo": "x", "proximo_odometro": 1000, "cada_meses": 12 }),
        json!({ "tipo": "itv", "titulo": "x", "proxima_fecha": "2027-01-01", "cada_distancia": 1000 }),
        json!({ "tipo": "itv", "titulo": "x", "proxima_fecha": "2027-01-01", "cada_meses": 0 }),
        json!({ "tipo": "itv", "titulo": "x", "proxima_fecha": "2027-01-01", "antelacion_dias": -1 }),
        json!({ "tipo": "itv", "titulo": "x", "proximo_odometro": -5 }),
    ];
    for malo in malos {
        let (codigo, _) = api.pedir(Method::POST, &ruta, Some(&a), Some(malo.clone())).await;
        assert_eq!(codigo, StatusCode::BAD_REQUEST, "{malo}");
    }
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn cambiar_la_unidad_pasa_la_ultima_lectura(pool: PgPool) {
    let (api, a, _, _, id) = preparar(pool).await;
    let (codigo, _) = api
        .pedir(
            Method::POST,
            &format!("/api/avisos/{id}/hecho"),
            Some(&a),
            Some(json!({ "fecha": "2027-01-31", "odometro": 100000 })),
        )
        .await;
    assert_eq!(codigo, StatusCode::OK);
    // Pasa a millas con el siguiente objetivo ya convertido (115.000 km = 71.458 mi): aún no toca.
    let mut datos = aceite();
    datos["unidad_distancia"] = json!("mi");
    datos["proximo_odometro"] = json!(71458);
    datos["cada_distancia"] = json!(9321);
    let (codigo, aviso) = api
        .pedir(
            Method::PUT,
            &format!("/api/avisos/{id}?hoy=2027-02-01"),
            Some(&a),
            Some(datos),
        )
        .await;
    assert_eq!(codigo, StatusCode::OK, "{aviso}");
    // 100.000 km = 62.137 mi.
    assert_eq!(aviso["ultimo_odometro"], 62137);
    assert_eq!(aviso["odometro_actual"], 62137);
    assert_eq!(aviso["estado"], "al_dia");
    // Y de vuelta a km.
    let mut datos = aceite();
    datos["unidad_distancia"] = json!("km");
    let (_, aviso) = api
        .pedir(Method::PUT, &format!("/api/avisos/{id}"), Some(&a), Some(datos))
        .await;
    assert_eq!(aviso["ultimo_odometro"], 100000);
}

#[sqlx::test]
async fn hecho_en_otra_unidad_se_pasa_a_la_del_aviso(pool: PgPool) {
    // El aviso va en km (cada 15.000). El móvil apuntó la lectura en millas antes de enterarse del cambio.
    let (api, a, _, _, id) = preparar(pool).await;
    let hecho = format!("/api/avisos/{id}/hecho");
    let (codigo, aviso) = api
        .pedir(
            Method::POST,
            &hecho,
            Some(&a),
            Some(json!({ "fecha": "2027-01-31", "odometro": 100000, "unidad_distancia": "mi" })),
        )
        .await;
    assert_eq!(codigo, StatusCode::OK, "{aviso}");
    assert_eq!(aviso["unidad_distancia"], "km");
    assert_eq!(aviso["ultimo_odometro"], 160934);
    assert_eq!(aviso["proximo_odometro"], 175934);

    // Hacia abajo, como las apps sin conexión: 10.002 mi son 16.096,6 km → 16.096 (con `round` daba 16.097).
    let (_, aviso) = api
        .pedir(
            Method::POST,
            &hecho,
            Some(&a),
            Some(json!({ "fecha": "2027-01-31", "odometro": 10002, "unidad_distancia": "mi" })),
        )
        .await;
    assert_eq!(aviso["ultimo_odometro"], 16096);

    // En la misma unidad, tal cual; una unidad que no existe, rechazada.
    let (_, aviso) = api
        .pedir(
            Method::POST,
            &hecho,
            Some(&a),
            Some(json!({ "fecha": "2027-02-01", "odometro": 170000, "unidad_distancia": "km" })),
        )
        .await;
    assert_eq!(aviso["ultimo_odometro"], 170000);
    let (codigo, _) = api
        .pedir(
            Method::POST,
            &hecho,
            Some(&a),
            Some(json!({ "fecha": "2027-02-01", "odometro": 170000, "unidad_distancia": "leguas" })),
        )
        .await;
    assert_eq!(codigo, StatusCode::BAD_REQUEST);
}
