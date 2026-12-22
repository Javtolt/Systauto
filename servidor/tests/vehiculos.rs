//! Vehículos y permisos: «el usuario B no ve lo de A». Datos inventados (sin matrículas reales).

mod comun;

use axum::http::{Method, StatusCode};
use comun::Api;
use serde_json::{Value, json};
use sqlx::PgPool;
use uuid::Uuid;

/// Dos cuentas, A y B, con sesión; A tiene un vehículo.
async fn preparar(pool: PgPool) -> (Api, String, String, String) {
    let api = Api::nueva(pool, true);
    let a = api.cuenta_con_sesion("a@ejemplo.test").await;
    let b = api.cuenta_con_sesion("b@ejemplo.test").await;
    let (codigo, v) = api
        .pedir(
            Method::POST,
            "/api/vehiculos",
            Some(&a),
            Some(
                json!({ "nombre": "Coche de A", "marca": "Marca", "anio": 2015, "combustible": "diesel",
                         "matricula": "0000 xxx" }),
            ),
        )
        .await;
    assert_eq!(codigo, StatusCode::CREATED);
    assert_eq!(v["permiso"], "propietario");
    assert_eq!(v["matricula"], "0000 XXX");
    (api, a, b, v["id"].as_str().unwrap().to_owned())
}

async fn compartir(api: &Api, vehiculo: &str, email: &str, permiso: &str) {
    sqlx::query("INSERT INTO vehiculo_accesos (vehiculo_id, usuario_id, permiso) VALUES ($1, $2, $3)")
        .bind(Uuid::parse_str(vehiculo).unwrap())
        .bind(api.id_de(email).await)
        .bind(permiso)
        .execute(api.pool())
        .await
        .unwrap();
}

fn cambio(nombre: &str) -> Option<Value> {
    Some(json!({ "nombre": nombre }))
}

async fn nombre_en_base(api: &Api, id: &str) -> Option<String> {
    sqlx::query_scalar("SELECT nombre FROM vehiculos WHERE id = $1")
        .bind(Uuid::parse_str(id).unwrap())
        .fetch_optional(api.pool())
        .await
        .unwrap()
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn b_no_ve_ni_toca_lo_de_a(pool: PgPool) {
    let (api, a, b, id) = preparar(pool).await;
    let ruta = format!("/api/vehiculos/{id}");

    let (codigo, lista) = api.pedir(Method::GET, "/api/vehiculos", Some(&b), None).await;
    assert_eq!(codigo, StatusCode::OK);
    assert_eq!(lista, json!([]));

    // Ver, cambiar y borrar: 404, igual que si no existiera.
    let (codigo, cuerpo) = api.pedir(Method::GET, &ruta, Some(&b), None).await;
    assert_eq!(codigo, StatusCode::NOT_FOUND);
    assert!(!cuerpo.to_string().contains("Coche de A"));
    assert_eq!(
        api.pedir(Method::PUT, &ruta, Some(&b), cambio("Mío")).await.0,
        StatusCode::NOT_FOUND
    );
    assert_eq!(
        api.pedir(Method::DELETE, &ruta, Some(&b), None).await.0,
        StatusCode::NOT_FOUND
    );
    let inventado = format!("/api/vehiculos/{}", Uuid::new_v4());
    assert_eq!(
        api.pedir(Method::GET, &inventado, Some(&b), None).await.0,
        StatusCode::NOT_FOUND
    );

    // Lo de A sigue intacto y A lo sigue viendo.
    assert_eq!(nombre_en_base(&api, &id).await.as_deref(), Some("Coche de A"));
    let (codigo, lista) = api.pedir(Method::GET, "/api/vehiculos", Some(&a), None).await;
    assert_eq!(codigo, StatusCode::OK);
    assert_eq!(lista.as_array().unwrap().len(), 1);
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn sin_sesion_no_hay_vehiculos(pool: PgPool) {
    let (api, _, _, id) = preparar(pool).await;
    assert_eq!(
        api.pedir(Method::GET, "/api/vehiculos", None, None).await.0,
        StatusCode::UNAUTHORIZED
    );
    let ruta = format!("/api/vehiculos/{id}");
    assert_eq!(
        api.pedir(Method::GET, &ruta, None, None).await.0,
        StatusCode::UNAUTHORIZED
    );
    assert_eq!(
        api.pedir(Method::DELETE, &ruta, None, None).await.0,
        StatusCode::UNAUTHORIZED
    );
    assert_eq!(
        api.pedir(Method::POST, "/api/vehiculos", None, cambio("x")).await.0,
        StatusCode::UNAUTHORIZED
    );
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn compartido_en_lectura_se_ve_pero_no_se_toca(pool: PgPool) {
    let (api, _, b, id) = preparar(pool).await;
    compartir(&api, &id, "b@ejemplo.test", "lectura").await;
    let ruta = format!("/api/vehiculos/{id}");

    let (codigo, v) = api.pedir(Method::GET, &ruta, Some(&b), None).await;
    assert_eq!(codigo, StatusCode::OK);
    assert_eq!(v["permiso"], "lectura");
    let (_, lista) = api.pedir(Method::GET, "/api/vehiculos", Some(&b), None).await;
    assert_eq!(lista.as_array().unwrap().len(), 1);

    assert_eq!(
        api.pedir(Method::PUT, &ruta, Some(&b), cambio("Mío")).await.0,
        StatusCode::FORBIDDEN
    );
    assert_eq!(
        api.pedir(Method::DELETE, &ruta, Some(&b), None).await.0,
        StatusCode::FORBIDDEN
    );
    assert_eq!(nombre_en_base(&api, &id).await.as_deref(), Some("Coche de A"));
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn compartido_en_edicion_se_cambia_pero_no_se_borra(pool: PgPool) {
    let (api, a, b, id) = preparar(pool).await;
    compartir(&api, &id, "b@ejemplo.test", "edicion").await;
    let ruta = format!("/api/vehiculos/{id}");

    let (codigo, v) = api.pedir(Method::PUT, &ruta, Some(&b), cambio("Nuevo nombre")).await;
    assert_eq!(codigo, StatusCode::OK);
    assert_eq!(v["nombre"], "Nuevo nombre");
    assert_eq!(v["permiso"], "edicion");
    assert_eq!(
        api.pedir(Method::DELETE, &ruta, Some(&b), None).await.0,
        StatusCode::FORBIDDEN
    );

    // El propietario sí lo borra, y con él se van los accesos.
    assert_eq!(
        api.pedir(Method::DELETE, &ruta, Some(&a), None).await.0,
        StatusCode::NO_CONTENT
    );
    assert_eq!(
        api.pedir(Method::GET, &ruta, Some(&b), None).await.0,
        StatusCode::NOT_FOUND
    );
    let accesos: i64 = sqlx::query_scalar("SELECT count(*) FROM vehiculo_accesos")
        .fetch_one(api.pool())
        .await
        .unwrap();
    assert_eq!(accesos, 0);
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn un_acceso_a_otro_vehiculo_no_abre_este(pool: PgPool) {
    let (api, a, b, id) = preparar(pool).await;
    // B tiene edición sobre otro vehículo de A, no sobre este.
    let (_, otro) = api
        .pedir(Method::POST, "/api/vehiculos", Some(&a), cambio("Moto de A"))
        .await;
    compartir(&api, otro["id"].as_str().unwrap(), "b@ejemplo.test", "edicion").await;
    let ruta = format!("/api/vehiculos/{id}");
    assert_eq!(
        api.pedir(Method::GET, &ruta, Some(&b), None).await.0,
        StatusCode::NOT_FOUND
    );
    assert_eq!(
        api.pedir(Method::PUT, &ruta, Some(&b), cambio("Mío")).await.0,
        StatusCode::NOT_FOUND
    );
    let (_, lista) = api.pedir(Method::GET, "/api/vehiculos", Some(&b), None).await;
    assert_eq!(lista.as_array().unwrap().len(), 1);
    assert_eq!(lista[0]["nombre"], "Moto de A");
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn crear_con_id_del_movil_no_duplica(pool: PgPool) {
    let (api, a, _, _) = preparar(pool).await;
    let id = Uuid::new_v4();
    let cuerpo = Some(json!({ "id": id, "nombre": "Furgoneta" }));
    let (c1, v1) = api
        .pedir(Method::POST, "/api/vehiculos", Some(&a), cuerpo.clone())
        .await;
    let (c2, v2) = api.pedir(Method::POST, "/api/vehiculos", Some(&a), cuerpo).await;
    assert_eq!(c1, StatusCode::CREATED);
    assert_eq!(c2, StatusCode::OK);
    assert_eq!(v1["id"], id.to_string());
    assert_eq!(v1["id"], v2["id"]);
    let n: i64 = sqlx::query_scalar("SELECT count(*) FROM vehiculos WHERE id = $1")
        .bind(id)
        .fetch_one(api.pool())
        .await
        .unwrap();
    assert_eq!(n, 1);
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn b_no_puede_pisar_un_vehiculo_de_a_con_su_id(pool: PgPool) {
    let (api, _, b, id) = preparar(pool).await;
    let (codigo, cuerpo) = api
        .pedir(
            Method::POST,
            "/api/vehiculos",
            Some(&b),
            Some(json!({ "id": id, "nombre": "Mío" })),
        )
        .await;
    assert_eq!(codigo, StatusCode::CONFLICT);
    assert!(!cuerpo.to_string().contains("Coche de A"));
    assert_eq!(nombre_en_base(&api, &id).await.as_deref(), Some("Coche de A"));
    let propietario: Uuid = sqlx::query_scalar("SELECT propietario_id FROM vehiculos WHERE id = $1")
        .bind(Uuid::parse_str(&id).unwrap())
        .fetch_one(api.pool())
        .await
        .unwrap();
    assert_eq!(propietario, api.id_de("a@ejemplo.test").await);
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn el_propietario_no_se_elige_desde_fuera(pool: PgPool) {
    let (api, _, b, _) = preparar(pool).await;
    let id_a = api.id_de("a@ejemplo.test").await;
    let (codigo, _) = api
        .pedir(
            Method::POST,
            "/api/vehiculos",
            Some(&b),
            Some(json!({ "nombre": "Regalo", "propietario_id": id_a })),
        )
        .await;
    assert!(codigo.is_client_error());
    let de_a: i64 = sqlx::query_scalar("SELECT count(*) FROM vehiculos WHERE propietario_id = $1")
        .bind(id_a)
        .fetch_one(api.pool())
        .await
        .unwrap();
    assert_eq!(de_a, 1);
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn valida_los_datos_del_vehiculo(pool: PgPool) {
    let (api, a, _, id) = preparar(pool).await;
    for cuerpo in [
        json!({ "nombre": "   " }),
        json!({ "nombre": "x".repeat(101) }),
        json!({ "nombre": "Coche", "anio": 1800 }),
        json!({ "nombre": "Coche", "combustible": "carbon" }),
        json!({ "nombre": "Coche", "unidad_distancia": "leguas" }),
        json!({ "nombre": "Coche", "matricula": "x".repeat(21) }),
        json!({ "nombre": "Coche\u{0}" }),
    ] {
        let (codigo, _) = api
            .pedir(Method::POST, "/api/vehiculos", Some(&a), Some(cuerpo.clone()))
            .await;
        assert_eq!(codigo, StatusCode::BAD_REQUEST, "{cuerpo}");
    }
    // Cambiar con un id distinto en el cuerpo no mueve el vehículo.
    let ruta = format!("/api/vehiculos/{id}");
    let (codigo, _) = api
        .pedir(
            Method::PUT,
            &ruta,
            Some(&a),
            Some(json!({ "id": Uuid::new_v4(), "nombre": "x" })),
        )
        .await;
    assert_eq!(codigo, StatusCode::BAD_REQUEST);
    // Un id que no es UUID no llega a la base.
    assert_eq!(
        api.pedir(Method::GET, "/api/vehiculos/1%20OR%201=1", Some(&a), None)
            .await
            .0,
        StatusCode::BAD_REQUEST
    );
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn tipo_de_vehiculo(pool: PgPool) {
    let (api, a, b, id) = preparar(pool).await;
    let ruta = format!("/api/vehiculos/{id}");

    // Creado sin tipo (una app anterior): sin indicar, no se adivina.
    let (_, v) = api.pedir(Method::GET, &ruta, Some(&a), None).await;
    assert_eq!(v["tipo"], Value::Null);

    for tipo in ["coche", "moto", "furgoneta", "camion", "bicicleta", "patinete"] {
        let (codigo, v) = api
            .pedir(
                Method::PUT,
                &ruta,
                Some(&a),
                Some(json!({ "nombre": "X", "tipo": tipo })),
            )
            .await;
        assert_eq!(codigo, StatusCode::OK);
        assert_eq!(v["tipo"], tipo);
    }
    // Quien no conoce el campo no lo borra al cambiar otra cosa.
    let (_, v) = api.pedir(Method::PUT, &ruta, Some(&a), cambio("Y")).await;
    assert_eq!((&v["nombre"], &v["tipo"]), (&json!("Y"), &json!("patinete")));

    // Uno que no existe no se guarda, y el de otro no se toca.
    let malo = Some(json!({ "nombre": "X", "tipo": "cohete" }));
    let (codigo, _) = api.pedir(Method::PUT, &ruta, Some(&a), malo).await;
    assert_eq!(codigo, StatusCode::BAD_REQUEST);
    let ajeno = Some(json!({ "nombre": "X", "tipo": "moto" }));
    let (codigo, _) = api.pedir(Method::PUT, &ruta, Some(&b), ajeno).await;
    assert_eq!(codigo, StatusCode::NOT_FOUND);
    let (_, v) = api.pedir(Method::GET, &ruta, Some(&a), None).await;
    assert_eq!(v["tipo"], "patinete");

    // Al crear, y en la exportación de datos.
    let nuevo = Some(json!({ "nombre": "Bici", "tipo": "bicicleta" }));
    let (codigo, v) = api.pedir(Method::POST, "/api/vehiculos", Some(&a), nuevo).await;
    assert_eq!((codigo, &v["tipo"]), (StatusCode::CREATED, &json!("bicicleta")));
    let (_, datos) = api.pedir(Method::GET, "/api/yo/exportar", Some(&a), None).await;
    let tipos: Vec<&Value> = datos["vehiculos"]
        .as_array()
        .unwrap()
        .iter()
        .map(|v| &v["tipo"])
        .collect();
    assert_eq!(tipos, [&json!("patinete"), &json!("bicicleta")]);
}
