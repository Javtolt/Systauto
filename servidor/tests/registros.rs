//! Registros: permisos del vehículo («el usuario B no ve lo de A»), reintentos del móvil y validación.
//! Datos inventados.

mod comun;

use axum::http::{Method, StatusCode};
use comun::Api;
use serde_json::{Value, json};
use sqlx::PgPool;
use uuid::Uuid;

/// Dos cuentas, A y B; A tiene un vehículo (en km) con un registro.
async fn preparar(pool: PgPool) -> (Api, String, String, String, String) {
    let api = Api::nueva(pool, true);
    let a = api.cuenta_con_sesion("a@ejemplo.test").await;
    let b = api.cuenta_con_sesion("b@ejemplo.test").await;
    let vehiculo = api.vehiculo(&a, json!({ "nombre": "Coche de A" })).await;
    let (codigo, r) = api
        .pedir(
            Method::POST,
            &format!("/api/vehiculos/{vehiculo}/registros"),
            Some(&a),
            Some(registro("Cambio de aceite")),
        )
        .await;
    assert_eq!(codigo, StatusCode::CREATED, "{r}");
    (api, a, b, vehiculo, r["id"].as_str().unwrap().to_owned())
}

fn registro(titulo: &str) -> Value {
    json!({ "tipo": "mantenimiento", "fecha": "2026-11-20", "titulo": titulo, "odometro": 120500,
            "importe_centimos": 8995 })
}

async fn titulo_en_base(api: &Api, id: &str) -> Option<String> {
    sqlx::query_scalar("SELECT titulo FROM registros WHERE id = $1")
        .bind(Uuid::parse_str(id).unwrap())
        .fetch_optional(api.pool())
        .await
        .unwrap()
        .flatten()
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn guarda_importe_en_centimos_con_moneda_y_unidad(pool: PgPool) {
    let (api, a, _, vehiculo, id) = preparar(pool).await;
    let (codigo, r) = api
        .pedir(Method::GET, &format!("/api/registros/{id}"), Some(&a), None)
        .await;
    assert_eq!(codigo, StatusCode::OK);
    assert_eq!(r["vehiculo_id"], vehiculo.as_str());
    assert_eq!(r["importe_centimos"], 8995);
    // Sin moneda, la de la cuenta; sin unidad, la del vehículo.
    assert_eq!(r["moneda"], "EUR");
    assert_eq!(r["unidad_distancia"], "km");
    assert_eq!(r["fecha"], "2026-11-20");
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn b_no_ve_ni_toca_los_registros_de_a(pool: PgPool) {
    let (api, a, b, vehiculo, id) = preparar(pool).await;
    let lista = format!("/api/vehiculos/{vehiculo}/registros");
    let uno = format!("/api/registros/{id}");

    let (codigo, cuerpo) = api.pedir(Method::GET, &lista, Some(&b), None).await;
    assert_eq!(codigo, StatusCode::NOT_FOUND);
    assert!(!cuerpo.to_string().contains("aceite"));
    let (codigo, cuerpo) = api.pedir(Method::GET, &uno, Some(&b), None).await;
    assert_eq!(codigo, StatusCode::NOT_FOUND);
    assert!(!cuerpo.to_string().contains("aceite"));
    assert_eq!(
        api.pedir(Method::PUT, &uno, Some(&b), Some(registro("Mío"))).await.0,
        StatusCode::NOT_FOUND
    );
    assert_eq!(
        api.pedir(Method::DELETE, &uno, Some(&b), None).await.0,
        StatusCode::NOT_FOUND
    );
    // Tampoco puede apuntar nada en el vehículo de A.
    assert_eq!(
        api.pedir(Method::POST, &lista, Some(&b), Some(registro("Intruso")))
            .await
            .0,
        StatusCode::NOT_FOUND
    );
    let total: i64 = sqlx::query_scalar("SELECT count(*) FROM registros")
        .fetch_one(api.pool())
        .await
        .unwrap();
    assert_eq!(total, 1);
    assert_eq!(titulo_en_base(&api, &id).await.as_deref(), Some("Cambio de aceite"));
    // A sigue viéndolo todo.
    let (codigo, lista_a) = api.pedir(Method::GET, &lista, Some(&a), None).await;
    assert_eq!(codigo, StatusCode::OK);
    assert_eq!(lista_a.as_array().unwrap().len(), 1);
    // Sin sesión, nada.
    assert_eq!(
        api.pedir(Method::GET, &uno, None, None).await.0,
        StatusCode::UNAUTHORIZED
    );
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn compartido_en_lectura_se_ve_pero_no_se_toca(pool: PgPool) {
    let (api, _, b, vehiculo, id) = preparar(pool).await;
    api.compartir(&vehiculo, "b@ejemplo.test", "lectura").await;
    let lista = format!("/api/vehiculos/{vehiculo}/registros");
    let uno = format!("/api/registros/{id}");

    assert_eq!(api.pedir(Method::GET, &lista, Some(&b), None).await.0, StatusCode::OK);
    assert_eq!(api.pedir(Method::GET, &uno, Some(&b), None).await.0, StatusCode::OK);
    assert_eq!(
        api.pedir(Method::POST, &lista, Some(&b), Some(registro("Nuevo")))
            .await
            .0,
        StatusCode::FORBIDDEN
    );
    assert_eq!(
        api.pedir(Method::PUT, &uno, Some(&b), Some(registro("Cambiado")))
            .await
            .0,
        StatusCode::FORBIDDEN
    );
    assert_eq!(
        api.pedir(Method::DELETE, &uno, Some(&b), None).await.0,
        StatusCode::FORBIDDEN
    );
    assert_eq!(titulo_en_base(&api, &id).await.as_deref(), Some("Cambio de aceite"));
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn compartido_en_edicion_crea_cambia_y_borra(pool: PgPool) {
    let (api, _, b, vehiculo, id) = preparar(pool).await;
    api.compartir(&vehiculo, "b@ejemplo.test", "edicion").await;
    let uno = format!("/api/registros/{id}");

    let (codigo, r) = api
        .pedir(Method::PUT, &uno, Some(&b), Some(registro("Aceite y filtro")))
        .await;
    assert_eq!(codigo, StatusCode::OK, "{r}");
    assert_eq!(r["titulo"], "Aceite y filtro");
    let (codigo, _) = api
        .pedir(
            Method::POST,
            &format!("/api/vehiculos/{vehiculo}/registros"),
            Some(&b),
            Some(registro("Neumáticos")),
        )
        .await;
    assert_eq!(codigo, StatusCode::CREATED);
    assert_eq!(
        api.pedir(Method::DELETE, &uno, Some(&b), None).await.0,
        StatusCode::NO_CONTENT
    );
    assert_eq!(titulo_en_base(&api, &id).await, None);
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn un_registro_no_se_mueve_de_vehiculo(pool: PgPool) {
    let (api, a, _, _, id) = preparar(pool).await;
    let otro = api.vehiculo(&a, json!({ "nombre": "Moto de A" })).await;
    let mut datos = registro("Movido");
    datos["vehiculo_id"] = json!(otro);
    let (codigo, _) = api
        .pedir(Method::PUT, &format!("/api/registros/{id}"), Some(&a), Some(datos))
        .await;
    assert!(codigo.is_client_error());
    assert_eq!(titulo_en_base(&api, &id).await.as_deref(), Some("Cambio de aceite"));
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn crear_con_id_del_movil_no_duplica(pool: PgPool) {
    let (api, a, b, vehiculo, _) = preparar(pool).await;
    let id = Uuid::new_v4().to_string();
    let mut datos = registro("Repostaje");
    datos["id"] = json!(id);
    let ruta = format!("/api/vehiculos/{vehiculo}/registros");

    assert_eq!(
        api.pedir(Method::POST, &ruta, Some(&a), Some(datos.clone())).await.0,
        StatusCode::CREATED
    );
    // El reintento devuelve el que ya hay, sin cambiarlo.
    let mut reintento = datos.clone();
    reintento["titulo"] = json!("Otro título");
    let (codigo, r) = api.pedir(Method::POST, &ruta, Some(&a), Some(reintento)).await;
    assert_eq!(codigo, StatusCode::OK);
    assert_eq!(r["titulo"], "Repostaje");
    let total: i64 = sqlx::query_scalar("SELECT count(*) FROM registros WHERE id = $1")
        .bind(Uuid::parse_str(&id).unwrap())
        .fetch_one(api.pool())
        .await
        .unwrap();
    assert_eq!(total, 1);

    // B, con ese mismo id en su propio vehículo: choca y no toca el de A.
    let suyo = api.vehiculo(&b, json!({ "nombre": "Coche de B" })).await;
    let (codigo, cuerpo) = api
        .pedir(
            Method::POST,
            &format!("/api/vehiculos/{suyo}/registros"),
            Some(&b),
            Some(datos),
        )
        .await;
    assert_eq!(codigo, StatusCode::CONFLICT);
    assert!(!cuerpo.to_string().contains("Repostaje"));
    assert_eq!(titulo_en_base(&api, &id).await.as_deref(), Some("Repostaje"));
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn borrar_el_vehiculo_borra_sus_registros(pool: PgPool) {
    let (api, a, _, vehiculo, id) = preparar(pool).await;
    assert_eq!(
        api.pedir(Method::DELETE, &format!("/api/vehiculos/{vehiculo}"), Some(&a), None)
            .await
            .0,
        StatusCode::NO_CONTENT
    );
    assert_eq!(titulo_en_base(&api, &id).await, None);
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn valida_los_datos_del_registro(pool: PgPool) {
    let (api, a, _, vehiculo, _) = preparar(pool).await;
    let ruta = format!("/api/vehiculos/{vehiculo}/registros");
    let malos = [
        json!({ "tipo": "fiesta", "fecha": "2026-11-20" }),
        json!({ "tipo": "lectura", "fecha": "2026-11-20" }),
        json!({ "tipo": "gasto", "fecha": "1700-01-01" }),
        json!({ "tipo": "gasto", "fecha": "2026-11-20", "importe_centimos": -5 }),
        json!({ "tipo": "gasto", "fecha": "2026-11-20", "moneda": "EUR" }),
        json!({ "tipo": "gasto", "fecha": "2026-11-20", "importe_centimos": 100, "moneda": "euros" }),
        json!({ "tipo": "repostaje", "fecha": "2026-11-20", "cantidad_milesimas": 40000 }),
        json!({ "tipo": "repostaje", "fecha": "2026-11-20", "cantidad_milesimas": 40000, "unidad_cantidad": "cubos" }),
        json!({ "tipo": "gasto", "fecha": "2026-11-20", "odometro": -1 }),
        json!({ "tipo": "gasto", "fecha": "2026-11-20", "unidad_distancia": "leguas" }),
        json!({ "tipo": "gasto", "fecha": "2026-11-20", "titulo": "x".repeat(201) }),
    ];
    for malo in malos {
        let (codigo, _) = api.pedir(Method::POST, &ruta, Some(&a), Some(malo.clone())).await;
        assert_eq!(codigo, StatusCode::BAD_REQUEST, "{malo}");
    }
    // Un repostaje completo, en millas y galones, con otra moneda.
    let (codigo, r) = api
        .pedir(
            Method::POST,
            &ruta,
            Some(&a),
            Some(
                json!({ "tipo": "repostaje", "fecha": "2026-11-21", "odometro": 75000, "unidad_distancia": "mi",
                         "importe_centimos": 5210, "moneda": "usd", "cantidad_milesimas": 12345,
                         "unidad_cantidad": "gal_us", "deposito_lleno": true, "notas": "línea 1\nlínea 2" }),
            ),
        )
        .await;
    assert_eq!(codigo, StatusCode::CREATED, "{r}");
    assert_eq!(r["moneda"], "USD");
    assert_eq!(r["unidad_distancia"], "mi");
    assert_eq!(r["cantidad_milesimas"], 12345);
    assert_eq!(r["deposito_lleno"], true);
}

#[sqlx::test]
async fn un_alta_repetida_no_resucita_lo_borrado(pool: PgPool) {
    // El móvil manda un alta, se pierde la respuesta, otro dispositivo la borra y llega el reintento.
    let api = Api::nueva(pool, true);
    let a = api.cuenta_con_sesion("a@ejemplo.test").await;
    let vehiculo = api.vehiculo(&a, json!({ "nombre": "Coche de A" })).await;
    let id_registro = uuid::Uuid::new_v4();
    let id_aviso = uuid::Uuid::new_v4();
    let registro = json!({ "id": id_registro, "tipo": "gasto", "fecha": "2026-12-01", "titulo": "Lavado" });
    let aviso = json!({ "id": id_aviso, "tipo": "itv", "titulo": "ITV", "proxima_fecha": "2027-03-01" });
    let altas = [
        (
            format!("/api/vehiculos/{vehiculo}/registros"),
            registro,
            format!("/api/registros/{id_registro}"),
        ),
        (
            format!("/api/vehiculos/{vehiculo}/avisos"),
            aviso,
            format!("/api/avisos/{id_aviso}"),
        ),
    ];
    for (ruta, cuerpo, propia) in &altas {
        let (c, _) = api.pedir(Method::POST, ruta, Some(&a), Some(cuerpo.clone())).await;
        assert_eq!(c, StatusCode::CREATED);
        let (c, _) = api.pedir(Method::DELETE, propia, Some(&a), None).await;
        assert_eq!(c, StatusCode::NO_CONTENT);
        let (c, _) = api.pedir(Method::POST, ruta, Some(&a), Some(cuerpo.clone())).await;
        assert_eq!(c, StatusCode::CONFLICT, "{ruta}");
        let (c, _) = api.pedir(Method::GET, propia, Some(&a), None).await;
        assert_eq!(c, StatusCode::NOT_FOUND, "sigue borrado: {propia}");
    }

    // Lo mismo con un vehículo.
    let id = uuid::Uuid::new_v4();
    let cuerpo = json!({ "id": id, "nombre": "Moto" });
    let (c, _) = api
        .pedir(Method::POST, "/api/vehiculos", Some(&a), Some(cuerpo.clone()))
        .await;
    assert_eq!(c, StatusCode::CREATED);
    let (c, _) = api
        .pedir(Method::DELETE, &format!("/api/vehiculos/{id}"), Some(&a), None)
        .await;
    assert_eq!(c, StatusCode::NO_CONTENT);
    let (c, _) = api.pedir(Method::POST, "/api/vehiculos", Some(&a), Some(cuerpo)).await;
    assert_eq!(c, StatusCode::CONFLICT);
    let (_, lista) = api.pedir(Method::GET, "/api/vehiculos", Some(&a), None).await;
    assert_eq!(lista.as_array().unwrap().len(), 1);
}

/// Espera a que haya una consulta parada por un bloqueo de otra (en esta base).
async fn esperar_bloqueo(pool: &PgPool) {
    for _ in 0..200 {
        let parada: bool = sqlx::query_scalar(
            "SELECT EXISTS (SELECT 1 FROM pg_stat_activity
             WHERE datname = current_database() AND wait_event_type = 'Lock')",
        )
        .fetch_one(pool)
        .await
        .unwrap();
        if parada {
            return;
        }
        tokio::time::sleep(std::time::Duration::from_millis(25)).await;
    }
    panic!("el alta no ha llegado a esperar al borrado");
}

#[sqlx::test]
async fn un_alta_que_coincide_con_su_borrado_no_resucita_nada(pool: PgPool) {
    let api = Api::nueva(pool.clone(), true);
    let a = api.cuenta_con_sesion("a@ejemplo.test").await;
    // (qué se da de alta otra vez, si lo que se borra es su vehículo entero)
    for (tabla, en_cascada) in [
        ("vehiculos", false),
        ("registros", false),
        ("avisos", false),
        ("registros", true),
        ("avisos", true),
    ] {
        let vehiculo = api.vehiculo(&a, json!({ "nombre": "Coche de A" })).await;
        let nuevo = uuid::Uuid::new_v4();
        let (ruta, cuerpo) = match tabla {
            "vehiculos" => ("/api/vehiculos".to_owned(), json!({ "id": nuevo, "nombre": "Moto" })),
            "registros" => (
                format!("/api/vehiculos/{vehiculo}/registros"),
                json!({ "id": nuevo, "tipo": "gasto", "fecha": "2026-12-01", "titulo": "Lavado" }),
            ),
            _ => (
                format!("/api/vehiculos/{vehiculo}/avisos"),
                json!({ "id": nuevo, "tipo": "itv", "titulo": "ITV", "proxima_fecha": "2027-03-01" }),
            ),
        };
        let (c, r) = api.pedir(Method::POST, &ruta, Some(&a), Some(cuerpo.clone())).await;
        assert_eq!(c, StatusCode::CREATED, "{r}");

        // Otro dispositivo lo está borrando (sin confirmar aún) cuando llega el reintento del alta.
        let mut tx = pool.begin().await.unwrap();
        let borrar = match (tabla, en_cascada) {
            ("vehiculos", _) | (_, true) => "DELETE FROM vehiculos WHERE id = $1",
            ("registros", _) => "DELETE FROM registros WHERE id = $1",
            _ => "DELETE FROM avisos WHERE id = $1",
        };
        let borrado = if en_cascada { vehiculo.parse().unwrap() } else { nuevo };
        sqlx::query(borrar).bind(borrado).execute(&mut *tx).await.unwrap();
        let alta = api.pedir(Method::POST, &ruta, Some(&a), Some(cuerpo.clone()));
        let confirmar = async {
            esperar_bloqueo(&pool).await;
            tx.commit().await.unwrap();
        };
        let ((c, r), ()) = tokio::join!(alta, confirmar);
        // Con el vehículo también borrado, la fila no tiene dónde ir: 404. En los dos casos es definitivo.
        let esperado = if en_cascada {
            StatusCode::NOT_FOUND
        } else {
            StatusCode::CONFLICT
        };
        assert_eq!(c, esperado, "{tabla}, cascada: {en_cascada}: {r}");
        let (c, _) = api
            .pedir(Method::GET, &format!("/api/{tabla}/{nuevo}"), Some(&a), None)
            .await;
        assert_eq!(c, StatusCode::NOT_FOUND, "{tabla}, cascada: {en_cascada}");
    }
}
