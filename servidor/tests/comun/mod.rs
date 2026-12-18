//! Ayudas para las pruebas de la API: peticiones JSON y cuentas de prueba (datos inventados).

#![allow(dead_code)]

use axum::body::Body;
use axum::http::{Method, Request, StatusCode};
use http_body_util::BodyExt;
use serde_json::{Value, json};
use sqlx::PgPool;
use systauto::{Estado, app};
use tower::ServiceExt;

pub const CONTRASENA: &str = "contraseña de prueba larga";

pub struct Api {
    pub estado: Estado,
}

impl Api {
    pub fn nueva(pool: PgPool, registro_abierto: bool) -> Self {
        Api {
            estado: Estado::nuevo(pool, registro_abierto),
        }
    }

    pub fn pool(&self) -> &PgPool {
        &self.estado.pool
    }

    /// Hace una petición. `token` va como `Authorization: Bearer`; `cuerpo`, como JSON.
    pub async fn pedir(
        &self,
        metodo: Method,
        ruta: &str,
        token: Option<&str>,
        cuerpo: Option<Value>,
    ) -> (StatusCode, Value) {
        let mut peticion = Request::builder().method(metodo).uri(ruta);
        if let Some(t) = token {
            peticion = peticion.header("authorization", format!("Bearer {t}"));
        }
        let peticion = match cuerpo {
            Some(c) => peticion
                .header("content-type", "application/json")
                .body(Body::from(c.to_string()))
                .unwrap(),
            None => peticion.body(Body::empty()).unwrap(),
        };
        let respuesta = app(self.estado.clone()).oneshot(peticion).await.unwrap();
        let codigo = respuesta.status();
        let bytes = respuesta.into_body().collect().await.unwrap().to_bytes();
        let valor = if bytes.is_empty() {
            Value::Null
        } else {
            serde_json::from_slice(&bytes).unwrap_or_else(|_| Value::String(String::from_utf8_lossy(&bytes).into()))
        };
        (codigo, valor)
    }

    pub async fn registrar(&self, email: &str) -> (StatusCode, Value) {
        self.pedir(
            Method::POST,
            "/api/cuentas",
            None,
            Some(json!({ "email": email, "contrasena": CONTRASENA })),
        )
        .await
    }

    pub async fn entrar(&self, email: &str, contrasena: &str) -> (StatusCode, Value) {
        self.pedir(
            Method::POST,
            "/api/sesiones",
            None,
            Some(json!({ "email": email, "contrasena": contrasena })),
        )
        .await
    }

    /// Crea la cuenta (con el registro como esté) e inicia sesión. Devuelve el token.
    pub async fn cuenta_con_sesion(&self, email: &str) -> String {
        let (codigo, _) = self.registrar(email).await;
        assert_eq!(codigo, StatusCode::CREATED, "alta de {email}");
        let (codigo, sesion) = self.entrar(email, CONTRASENA).await;
        assert_eq!(codigo, StatusCode::CREATED, "sesión de {email}");
        sesion["token"].as_str().unwrap().to_owned()
    }

    pub async fn id_de(&self, email: &str) -> uuid::Uuid {
        sqlx::query_scalar("SELECT id FROM usuarios WHERE email = $1")
            .bind(email)
            .fetch_one(self.pool())
            .await
            .unwrap()
    }

    /// Crea un vehículo con esos datos y devuelve su id.
    pub async fn vehiculo(&self, token: &str, datos: Value) -> String {
        let (codigo, v) = self
            .pedir(Method::POST, "/api/vehiculos", Some(token), Some(datos))
            .await;
        assert_eq!(codigo, StatusCode::CREATED, "alta de vehículo: {v}");
        v["id"].as_str().unwrap().to_owned()
    }

    /// Comparte un vehículo directamente en la base (aún no hay ruta para invitar).
    pub async fn compartir(&self, vehiculo: &str, email: &str, permiso: &str) {
        sqlx::query("INSERT INTO vehiculo_accesos (vehiculo_id, usuario_id, permiso) VALUES ($1, $2, $3)")
            .bind(uuid::Uuid::parse_str(vehiculo).unwrap())
            .bind(self.id_de(email).await)
            .bind(permiso)
            .execute(self.pool())
            .await
            .unwrap();
    }
}
