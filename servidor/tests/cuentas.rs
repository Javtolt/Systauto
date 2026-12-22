//! Cuentas y sesiones contra un Postgres de verdad. Correos y contraseñas inventados.

mod comun;

use axum::http::{Method, StatusCode};
use comun::{Api, CONTRASENA};
use serde_json::json;
use sqlx::PgPool;

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn la_primera_cuenta_es_de_administracion_y_luego_se_cierra(pool: PgPool) {
    let api = Api::nueva(pool, false);
    let (codigo, cuenta) = api.registrar("Primera@Ejemplo.test ").await;
    assert_eq!(codigo, StatusCode::CREATED);
    assert_eq!(cuenta["es_admin"], true);
    assert_eq!(cuenta["email"], "primera@ejemplo.test");
    // La respuesta nunca lleva el hash.
    assert!(cuenta.get("hash_contrasena").is_none());

    let (codigo, _) = api.registrar("segunda@ejemplo.test").await;
    assert_eq!(codigo, StatusCode::FORBIDDEN);
    let cuantas: i64 = sqlx::query_scalar("SELECT count(*) FROM usuarios")
        .fetch_one(api.pool())
        .await
        .unwrap();
    assert_eq!(cuantas, 1);
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn con_registro_abierto_las_demas_no_son_admin(pool: PgPool) {
    let api = Api::nueva(pool, true);
    assert_eq!(api.registrar("a@ejemplo.test").await.1["es_admin"], true);
    let (codigo, cuenta) = api.registrar("b@ejemplo.test").await;
    assert_eq!(codigo, StatusCode::CREATED);
    assert_eq!(cuenta["es_admin"], false);
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn dos_primeras_cuentas_a_la_vez_solo_una_es_admin(pool: PgPool) {
    let api = Api::nueva(pool, true);
    let (a, b) = tokio::join!(api.registrar("a@ejemplo.test"), api.registrar("b@ejemplo.test"));
    assert_eq!(a.0, StatusCode::CREATED);
    assert_eq!(b.0, StatusCode::CREATED);
    let admins: i64 = sqlx::query_scalar("SELECT count(*) FROM usuarios WHERE es_admin")
        .fetch_one(api.pool())
        .await
        .unwrap();
    assert_eq!(admins, 1);
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn dos_primeras_cuentas_a_la_vez_con_registro_cerrado_solo_entra_una(pool: PgPool) {
    let api = Api::nueva(pool, false);
    let (a, b) = tokio::join!(api.registrar("a@ejemplo.test"), api.registrar("b@ejemplo.test"));
    let mut codigos = [a.0, b.0];
    codigos.sort();
    assert_eq!(codigos, [StatusCode::CREATED, StatusCode::FORBIDDEN]);
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn correo_repetido_aunque_cambien_mayusculas(pool: PgPool) {
    let api = Api::nueva(pool, true);
    assert_eq!(api.registrar("ana@ejemplo.test").await.0, StatusCode::CREATED);
    assert_eq!(api.registrar(" ANA@ejemplo.test").await.0, StatusCode::CONFLICT);
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn rechaza_datos_no_validos(pool: PgPool) {
    let api = Api::nueva(pool, true);
    let alta = |email: &str, contrasena: &str| json!({ "email": email, "contrasena": contrasena });
    for cuerpo in [
        alta("ana@ejemplo.test", "corta"),
        alta("sin-arroba", CONTRASENA),
        alta("", CONTRASENA),
        alta("ana@ejemplo.test", &"x".repeat(2000)),
    ] {
        let (codigo, _) = api.pedir(Method::POST, "/api/cuentas", None, Some(cuerpo)).await;
        assert_eq!(codigo, StatusCode::BAD_REQUEST);
    }
    // Campos de más (por ejemplo, intentar hacerse admin) se rechazan, no se ignoran.
    let (codigo, _) = api
        .pedir(
            Method::POST,
            "/api/cuentas",
            None,
            Some(json!({ "email": "ana@ejemplo.test", "contrasena": CONTRASENA, "es_admin": true })),
        )
        .await;
    assert!(codigo.is_client_error());
    let cuantas: i64 = sqlx::query_scalar("SELECT count(*) FROM usuarios")
        .fetch_one(api.pool())
        .await
        .unwrap();
    assert_eq!(cuantas, 0);
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn la_contrasena_y_el_token_no_se_guardan_tal_cual(pool: PgPool) {
    let api = Api::nueva(pool, false);
    let token = api.cuenta_con_sesion("ana@ejemplo.test").await;
    let hash: String = sqlx::query_scalar("SELECT hash_contrasena FROM usuarios")
        .fetch_one(api.pool())
        .await
        .unwrap();
    assert!(hash.starts_with("$argon2id$"));
    assert!(!hash.contains(CONTRASENA));
    let guardado: Vec<u8> = sqlx::query_scalar("SELECT hash_token FROM sesiones")
        .fetch_one(api.pool())
        .await
        .unwrap();
    assert_eq!(guardado.len(), 32);
    assert_ne!(guardado, token.as_bytes());
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn iniciar_sesion_y_consultar_la_cuenta(pool: PgPool) {
    let api = Api::nueva(pool, false);
    let token = api.cuenta_con_sesion("ana@ejemplo.test").await;
    let (codigo, yo) = api.pedir(Method::GET, "/api/yo", Some(&token), None).await;
    assert_eq!(codigo, StatusCode::OK);
    assert_eq!(yo["email"], "ana@ejemplo.test");
    assert_eq!(yo["moneda"], "EUR");
    assert_eq!(yo["unidad_distancia"], "km");
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn credenciales_malas_dan_el_mismo_error(pool: PgPool) {
    let api = Api::nueva(pool, false);
    api.registrar("ana@ejemplo.test").await;
    let (c1, e1) = api.entrar("ana@ejemplo.test", "otra contraseña larga").await;
    let (c2, e2) = api.entrar("nadie@ejemplo.test", CONTRASENA).await;
    let (c3, e3) = api.entrar("no es un correo", CONTRASENA).await;
    assert_eq!(c1, StatusCode::UNAUTHORIZED);
    assert_eq!((c1, &e1), (c2, &e2));
    assert_eq!((c1, &e1), (c3, &e3));
    let sesiones: i64 = sqlx::query_scalar("SELECT count(*) FROM sesiones")
        .fetch_one(api.pool())
        .await
        .unwrap();
    assert_eq!(sesiones, 0);
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn sin_token_o_con_token_malo_no_se_entra(pool: PgPool) {
    let api = Api::nueva(pool, false);
    let token = api.cuenta_con_sesion("ana@ejemplo.test").await;
    assert_eq!(
        api.pedir(Method::GET, "/api/yo", None, None).await.0,
        StatusCode::UNAUTHORIZED
    );
    let otro = "0".repeat(64);
    assert_eq!(
        api.pedir(Method::GET, "/api/yo", Some(&otro), None).await.0,
        StatusCode::UNAUTHORIZED
    );
    assert_eq!(
        api.pedir(Method::GET, "/api/yo", Some("corto"), None).await.0,
        StatusCode::UNAUTHORIZED
    );
    // En mayúsculas no es el mismo token.
    let mayusculas = token.to_uppercase();
    assert_eq!(
        api.pedir(Method::GET, "/api/yo", Some(&mayusculas), None).await.0,
        StatusCode::UNAUTHORIZED
    );
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn cerrar_sesion_invalida_el_token(pool: PgPool) {
    let api = Api::nueva(pool, false);
    let token = api.cuenta_con_sesion("ana@ejemplo.test").await;
    let (codigo, _) = api
        .pedir(Method::DELETE, "/api/sesiones/actual", Some(&token), None)
        .await;
    assert_eq!(codigo, StatusCode::NO_CONTENT);
    assert_eq!(
        api.pedir(Method::GET, "/api/yo", Some(&token), None).await.0,
        StatusCode::UNAUTHORIZED
    );
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn una_sesion_caducada_no_vale(pool: PgPool) {
    let api = Api::nueva(pool, false);
    let token = api.cuenta_con_sesion("ana@ejemplo.test").await;
    sqlx::query("UPDATE sesiones SET caduca_en = now() - interval '1 second'")
        .execute(api.pool())
        .await
        .unwrap();
    assert_eq!(
        api.pedir(Method::GET, "/api/yo", Some(&token), None).await.0,
        StatusCode::UNAUTHORIZED
    );
    // Al volver a entrar se limpia la caducada.
    api.entrar("ana@ejemplo.test", CONTRASENA).await;
    let caducadas: i64 = sqlx::query_scalar("SELECT count(*) FROM sesiones WHERE caduca_en <= now()")
        .fetch_one(api.pool())
        .await
        .unwrap();
    assert_eq!(caducadas, 0);
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn borrar_una_cuenta_borra_sus_sesiones_y_vehiculos(pool: PgPool) {
    let api = Api::nueva(pool, false);
    let token = api.cuenta_con_sesion("ana@ejemplo.test").await;
    let (codigo, _) = api
        .pedir(
            Method::POST,
            "/api/vehiculos",
            Some(&token),
            Some(json!({ "nombre": "Coche" })),
        )
        .await;
    assert_eq!(codigo, StatusCode::CREATED);
    sqlx::query("DELETE FROM usuarios").execute(api.pool()).await.unwrap();
    for tabla in ["sesiones", "vehiculos"] {
        let n: i64 = sqlx::query_scalar(sqlx::AssertSqlSafe(format!("SELECT count(*) FROM {tabla}")))
            .fetch_one(api.pool())
            .await
            .unwrap();
        assert_eq!(n, 0, "{tabla}");
    }
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn demasiados_fallos_bloquean_la_cuenta(pool: PgPool) {
    let api = Api::nueva(pool, false);
    api.registrar("ana@ejemplo.test").await;
    for _ in 0..systauto::limites::MAX_FALLOS {
        assert_eq!(
            api.entrar("ana@ejemplo.test", "contraseña equivocada").await.0,
            StatusCode::UNAUTHORIZED
        );
    }
    // Bloqueada aunque ahora acierte, y con la espera en la respuesta.
    let (codigo, cuerpo) = api.entrar("ANA@ejemplo.test", CONTRASENA).await;
    assert_eq!(codigo, StatusCode::TOO_MANY_REQUESTS);
    assert!(cuerpo["error"].is_string());
    // Un correo que no existe se bloquea igual: el 429 no delata quién tiene cuenta.
    for _ in 0..systauto::limites::MAX_FALLOS {
        api.entrar("nadie@ejemplo.test", CONTRASENA).await;
    }
    assert_eq!(
        api.entrar("nadie@ejemplo.test", CONTRASENA).await.0,
        StatusCode::TOO_MANY_REQUESTS
    );
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn borrar_la_cuenta_pide_la_contrasena_y_no_toca_a_otros(pool: PgPool) {
    let api = Api::nueva(pool, true);
    let a = api.cuenta_con_sesion("a@ejemplo.test").await;
    let b = api.cuenta_con_sesion("b@ejemplo.test").await;
    api.pedir(
        Method::POST,
        "/api/vehiculos",
        Some(&a),
        Some(json!({ "nombre": "Coche de A" })),
    )
    .await;
    let (_, vb) = api
        .pedir(
            Method::POST,
            "/api/vehiculos",
            Some(&b),
            Some(json!({ "nombre": "Coche de B" })),
        )
        .await;
    // A tiene acceso al coche de B: al borrarse A, el coche de B sigue.
    let (_, inv) = api
        .pedir(
            Method::POST,
            &format!("/api/vehiculos/{}/invitaciones", vb["id"].as_str().unwrap()),
            Some(&b),
            Some(json!({ "permiso": "lectura" })),
        )
        .await;
    api.pedir(
        Method::POST,
        "/api/invitaciones/aceptar",
        Some(&a),
        Some(json!({ "token": inv["token"] })),
    )
    .await;

    let (codigo, _) = api
        .pedir(
            Method::DELETE,
            "/api/yo",
            Some(&a),
            Some(json!({ "contrasena": "no es la buena, no" })),
        )
        .await;
    assert_eq!(codigo, StatusCode::FORBIDDEN);
    let (codigo, _) = api
        .pedir(
            Method::DELETE,
            "/api/yo",
            Some(&a),
            Some(json!({ "contrasena": CONTRASENA })),
        )
        .await;
    assert_eq!(codigo, StatusCode::NO_CONTENT);

    assert_eq!(
        api.pedir(Method::GET, "/api/yo", Some(&a), None).await.0,
        StatusCode::UNAUTHORIZED
    );
    let quedan: Vec<String> = sqlx::query_scalar("SELECT nombre FROM vehiculos")
        .fetch_all(api.pool())
        .await
        .unwrap();
    assert_eq!(quedan, ["Coche de B"]);
    let accesos: i64 = sqlx::query_scalar("SELECT count(*) FROM vehiculo_accesos")
        .fetch_one(api.pool())
        .await
        .unwrap();
    assert_eq!(accesos, 0);
    assert_eq!(
        api.pedir(Method::GET, "/api/yo", Some(&b), None).await.0,
        StatusCode::OK
    );
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn exportar_da_lo_propio_y_nada_ajeno(pool: PgPool) {
    let api = Api::nueva(pool, true);
    let a = api.cuenta_con_sesion("a@ejemplo.test").await;
    let b = api.cuenta_con_sesion("b@ejemplo.test").await;
    let va = api
        .vehiculo(&a, json!({ "nombre": "Coche de A", "matricula": "0000XXX" }))
        .await;
    let vb = api.vehiculo(&b, json!({ "nombre": "Coche de B" })).await;
    for (token, v, titulo) in [(&a, &va, "Aceite de A"), (&b, &vb, "Aceite de B")] {
        let (c, _) = api
            .pedir(
                Method::POST,
                &format!("/api/vehiculos/{v}/registros"),
                Some(token),
                Some(json!({ "tipo": "mantenimiento", "fecha": "2026-12-01", "titulo": titulo, "importe_centimos": 4500 })),
            )
            .await;
        assert_eq!(c, StatusCode::CREATED);
        let (c, _) = api
            .pedir(
                Method::POST,
                &format!("/api/vehiculos/{v}/avisos"),
                Some(token),
                Some(json!({ "tipo": "itv", "titulo": format!("ITV {titulo}"), "proxima_fecha": "2027-03-01" })),
            )
            .await;
        assert_eq!(c, StatusCode::CREATED);
    }
    let (codigo, datos) = api.pedir(Method::GET, "/api/yo/exportar", Some(&a), None).await;
    assert_eq!(codigo, StatusCode::OK);
    assert_eq!(datos["cuenta"]["email"], "a@ejemplo.test");
    assert_eq!(datos["vehiculos"].as_array().unwrap().len(), 1);
    assert_eq!(datos["vehiculos"][0]["matricula"], "0000XXX");
    assert_eq!(datos["registros"].as_array().unwrap().len(), 1);
    assert_eq!(datos["registros"][0]["titulo"], "Aceite de A");
    assert_eq!(datos["registros"][0]["importe_centimos"], 4500);
    assert_eq!(datos["avisos"].as_array().unwrap().len(), 1);
    assert!(datos["vehiculos"][0].get("foto").is_none());
    let texto = datos.to_string();
    assert!(!texto.contains("Coche de B") && !texto.contains("b@ejemplo.test") && !texto.contains("de B"));
    assert!(!texto.contains("argon2"));
}

#[sqlx::test(migrator = "systauto::db::MIGRACIONES")]
async fn muchos_intentos_a_la_vez_no_se_saltan_el_limite(pool: PgPool) {
    let api = std::sync::Arc::new(Api::nueva(pool, false));
    api.registrar("ana@ejemplo.test").await;
    let tareas: Vec<_> = (0..20)
        .map(|_| {
            let api = api.clone();
            tokio::spawn(async move { api.entrar("ana@ejemplo.test", "contraseña equivocada").await.0 })
        })
        .collect();
    let mut codigos = Vec::new();
    for t in tareas {
        codigos.push(t.await.unwrap());
    }
    let probados = codigos.iter().filter(|c| **c == StatusCode::UNAUTHORIZED).count();
    assert_eq!(probados, systauto::limites::MAX_FALLOS as usize);
    assert!(
        codigos
            .iter()
            .all(|c| *c == StatusCode::UNAUTHORIZED || *c == StatusCode::TOO_MANY_REQUESTS)
    );
}
