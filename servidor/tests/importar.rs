//! Importaciones: todo o nada, sin duplicar en un reintento, deshacer y permisos. Datos inventados.

mod comun;

use axum::http::{Method, StatusCode};
use comun::Api;
use serde_json::{Value, json};
use sqlx::PgPool;
use uuid::Uuid;

async fn preparar(pool: PgPool) -> (Api, String, String, String) {
    let api = Api::nueva(pool, true);
    let a = api.cuenta_con_sesion("a@ejemplo.test").await;
    let b = api.cuenta_con_sesion("b@ejemplo.test").await;
    let vehiculo = api.vehiculo(&a, json!({ "nombre": "Coche de A" })).await;
    (api, a, b, vehiculo)
}

fn cuerpo(id: Uuid) -> Value {
    json!({ "id": id, "archivo": "gastos.xlsx", "registros": [
        { "tipo": "repostaje", "fecha": "2023-03-04", "odometro": 90100, "importe_centimos": 6012,
          "cantidad_milesimas": 40080, "unidad_cantidad": "l", "deposito_lleno": true },
        { "tipo": "mantenimiento", "fecha": "2023-05-10", "titulo": "Aceite", "importe_centimos": 9900, "moneda": "USD" },
        { "tipo": "lectura", "fecha": "2023-06-01", "odometro": 60000, "unidad_distancia": "mi" },
    ]})
}

async fn cuantos(api: &Api) -> i64 {
    sqlx::query_scalar("SELECT count(*) FROM registros")
        .fetch_one(api.pool())
        .await
        .unwrap()
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn importa_y_un_reintento_no_duplica(pool: PgPool) {
    let (api, a, _, vehiculo) = preparar(pool).await;
    let ruta = format!("/api/vehiculos/{vehiculo}/importaciones");
    let id = Uuid::new_v4();
    let (codigo, i) = api.pedir(Method::POST, &ruta, Some(&a), Some(cuerpo(id))).await;
    assert_eq!(codigo, StatusCode::CREATED, "{i}");
    assert_eq!(i["registros"], 3);
    let (codigo, i) = api.pedir(Method::POST, &ruta, Some(&a), Some(cuerpo(id))).await;
    assert_eq!(codigo, StatusCode::OK, "{i}");
    assert_eq!(cuantos(&api).await, 3);

    let (_, r) = api
        .pedir(
            Method::GET,
            &format!("/api/vehiculos/{vehiculo}/registros"),
            Some(&a),
            None,
        )
        .await;
    // Del más nuevo al más viejo. Cada fila conserva sus datos; sin moneda o unidad, las de la cuenta y el vehículo.
    assert_eq!(r[0]["unidad_distancia"], "mi");
    assert_eq!(r[0]["moneda"], Value::Null);
    assert_eq!(r[1]["titulo"], "Aceite");
    assert_eq!(r[1]["moneda"], "USD");
    assert_eq!(r[2]["moneda"], "EUR");
    assert_eq!(r[2]["unidad_distancia"], "km");
    assert_eq!(r[2]["cantidad_milesimas"], 40080);
    assert_eq!(r[2]["deposito_lleno"], true);

    let (_, exportado) = api.pedir(Method::GET, "/api/yo/exportar", Some(&a), None).await;
    assert_eq!(exportado["importaciones"][0]["archivo"], "gastos.xlsx");
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn una_fila_mala_no_deja_nada_a_medias(pool: PgPool) {
    let (api, a, _, vehiculo) = preparar(pool).await;
    let ruta = format!("/api/vehiculos/{vehiculo}/importaciones");
    let mut mala = cuerpo(Uuid::new_v4());
    mala["registros"][2]["odometro"] = Value::Null;
    let mut con_id = cuerpo(Uuid::new_v4());
    con_id["registros"][0]["id"] = json!(Uuid::new_v4());
    let vacia = json!({ "id": Uuid::new_v4(), "registros": [] });
    let fila = json!({ "tipo": "gasto", "fecha": "2023-01-01" });
    let larga = json!({ "id": Uuid::new_v4(), "registros": vec![fila.clone(); 5001] });
    for malo in [mala, con_id, vacia, larga] {
        let (codigo, _) = api.pedir(Method::POST, &ruta, Some(&a), Some(malo)).await;
        assert_eq!(codigo, StatusCode::BAD_REQUEST);
    }
    assert_eq!(cuantos(&api).await, 0);
    let (_, lista) = api.pedir(Method::GET, &ruta, Some(&a), None).await;
    assert_eq!(lista, json!([]));

    // El máximo sí entra, aunque pase de los 2 MB que admite el resto de la API.
    let mut fila = fila;
    fila["notas"] = json!("n".repeat(600));
    let maxima = json!({ "id": Uuid::new_v4(), "registros": vec![fila; 5000] });
    let (codigo, i) = api.pedir(Method::POST, &ruta, Some(&a), Some(maxima)).await;
    assert_eq!(codigo, StatusCode::CREATED);
    assert_eq!(i["registros"], 5000);
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn deshacer_borra_solo_lo_importado(pool: PgPool) {
    let (api, a, _, vehiculo) = preparar(pool).await;
    let registros = format!("/api/vehiculos/{vehiculo}/registros");
    let ruta = format!("/api/vehiculos/{vehiculo}/importaciones");
    let suyo = json!({ "tipo": "gasto", "fecha": "2026-01-01", "titulo": "A mano" });
    api.pedir(Method::POST, &registros, Some(&a), Some(suyo)).await;
    let id = Uuid::new_v4();
    api.pedir(Method::POST, &ruta, Some(&a), Some(cuerpo(id))).await;

    // Uno se cambia después: sigue siendo de la importación y se avisa de cuántos hay.
    let (_, lista) = api.pedir(Method::GET, &registros, Some(&a), None).await;
    let lectura = lista[1]["id"].as_str().unwrap();
    let cambio = json!({ "tipo": "lectura", "fecha": "2023-06-01", "odometro": 60001 });
    let (codigo, _) = api
        .pedir(
            Method::PUT,
            &format!("/api/registros/{lectura}"),
            Some(&a),
            Some(cambio),
        )
        .await;
    assert_eq!(codigo, StatusCode::OK);
    let (_, importaciones) = api.pedir(Method::GET, &ruta, Some(&a), None).await;
    assert_eq!(importaciones[0]["registros"], 3);
    assert_eq!(importaciones[0]["cambiados"], 1);

    let una = format!("/api/importaciones/{id}");
    assert_eq!(
        api.pedir(Method::DELETE, &una, Some(&a), None).await.0,
        StatusCode::NO_CONTENT
    );
    let (_, lista) = api.pedir(Method::GET, &registros, Some(&a), None).await;
    assert_eq!(lista.as_array().unwrap().len(), 1);
    assert_eq!(lista[0]["titulo"], "A mano");
    // Un reintento que llega tarde no la resucita.
    let (codigo, _) = api.pedir(Method::POST, &ruta, Some(&a), Some(cuerpo(id))).await;
    assert_eq!(codigo, StatusCode::CONFLICT);
    assert_eq!(cuantos(&api).await, 1);
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn b_no_ve_ni_toca_las_importaciones_de_a(pool: PgPool) {
    let (api, a, b, vehiculo) = preparar(pool).await;
    let ruta = format!("/api/vehiculos/{vehiculo}/importaciones");
    let id = Uuid::new_v4();
    let una = format!("/api/importaciones/{id}");
    api.pedir(Method::POST, &ruta, Some(&a), Some(cuerpo(id))).await;

    // Sin acceso, como si no existiera; con acceso solo para ver, prohibido.
    for esperado in [StatusCode::NOT_FOUND, StatusCode::FORBIDDEN] {
        if esperado == StatusCode::FORBIDDEN {
            api.compartir(&vehiculo, "b@ejemplo.test", "lectura").await;
        }
        for (metodo, r, c) in [
            (Method::POST, &ruta, Some(cuerpo(Uuid::new_v4()))),
            (Method::POST, &ruta, Some(cuerpo(id))),
            (Method::GET, &ruta, None),
            (Method::DELETE, &una, None),
        ] {
            let (codigo, texto) = api.pedir(metodo.clone(), r, Some(&b), c).await;
            assert_eq!(codigo, esperado, "{metodo} {r}");
            assert!(!texto.to_string().contains("gastos.xlsx"));
        }
    }
    assert_eq!(cuantos(&api).await, 3);

    // El id de A no le sirve a B en su propio vehículo.
    let suyo = api.vehiculo(&b, json!({ "nombre": "Coche de B" })).await;
    let (codigo, texto) = api
        .pedir(
            Method::POST,
            &format!("/api/vehiculos/{suyo}/importaciones"),
            Some(&b),
            Some(cuerpo(id)),
        )
        .await;
    assert_eq!(codigo, StatusCode::CONFLICT);
    assert!(!texto.to_string().contains("gastos.xlsx"));
    assert_eq!(cuantos(&api).await, 3);
    assert_eq!(
        api.pedir(Method::DELETE, &una, None, None).await.0,
        StatusCode::UNAUTHORIZED
    );
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn compartido_en_edicion_importa_y_deshace(pool: PgPool) {
    let (api, _, b, vehiculo) = preparar(pool).await;
    api.compartir(&vehiculo, "b@ejemplo.test", "edicion").await;
    let ruta = format!("/api/vehiculos/{vehiculo}/importaciones");
    let id = Uuid::new_v4();
    let (codigo, _) = api.pedir(Method::POST, &ruta, Some(&b), Some(cuerpo(id))).await;
    assert_eq!(codigo, StatusCode::CREATED);
    let (codigo, _) = api
        .pedir(Method::DELETE, &format!("/api/importaciones/{id}"), Some(&b), None)
        .await;
    assert_eq!(codigo, StatusCode::NO_CONTENT);
    assert_eq!(cuantos(&api).await, 0);
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn un_reintento_mientras_se_deshace_no_la_resucita(pool: PgPool) {
    let (api, a, _, vehiculo) = preparar(pool).await;
    let ruta = format!("/api/vehiculos/{vehiculo}/importaciones");
    let id = Uuid::new_v4();
    api.pedir(Method::POST, &ruta, Some(&a), Some(cuerpo(id))).await;

    let mut borrado = api.pool().begin().await.unwrap();
    sqlx::query("DELETE FROM importaciones WHERE id = $1")
        .bind(id)
        .execute(&mut *borrado)
        .await
        .unwrap();
    // El borrado se confirma cuando el alta ya está esperándolo.
    let confirmar = async {
        loop {
            let esperando: bool = sqlx::query_scalar(
                "SELECT EXISTS (SELECT 1 FROM pg_stat_activity WHERE datname = current_database()
                 AND wait_event_type = 'Lock' AND query LIKE 'INSERT INTO importaciones%')",
            )
            .fetch_one(api.pool())
            .await
            .unwrap();
            if esperando {
                break;
            }
            tokio::time::sleep(std::time::Duration::from_millis(20)).await;
        }
        borrado.commit().await.unwrap();
    };
    let alta = api.pedir(Method::POST, &ruta, Some(&a), Some(cuerpo(id)));
    let ((codigo, _), ()) = tokio::time::timeout(std::time::Duration::from_secs(20), async {
        tokio::join!(alta, confirmar)
    })
    .await
    .expect("el alta no llegó a esperar al borrado");
    assert_eq!(codigo, StatusCode::CONFLICT);
    assert_eq!(cuantos(&api).await, 0);
}
