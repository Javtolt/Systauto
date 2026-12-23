//! Cuentas y sesiones.
//!
//! - `POST /api/cuentas`: crear cuenta. La primera cuenta de la instalación es la de administración; las demás solo
//!   si el registro está abierto (`SYSTAUTO_REGISTRO_ABIERTO`, cerrado por defecto).
//! - `POST /api/sesiones`: iniciar sesión con correo y contraseña; devuelve un token.
//! - `DELETE /api/sesiones/actual`: cerrar la sesión del token usado.
//! - `GET /api/yo`: la cuenta de la sesión.
//! - `DELETE /api/yo`: borrar la cuenta y todo lo suyo (pide la contraseña).
//! - `GET /api/yo/exportar`: todos sus datos en JSON.

use axum::Json;
use axum::extract::State;
use axum::http::{StatusCode, header};
use axum::response::IntoResponse;
use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};
use uuid::Uuid;

use crate::Estado;
use crate::auth::{self, Sesion};
use crate::error::{ErrorApi, es_duplicado};

/// Mínimo de caracteres de una contraseña (recomendación del NIST: largas mejor que «complejas»).
pub const MIN_CONTRASENA: usize = 12;
/// Máximo en bytes, para que nadie mande megas a Argon2.
pub const MAX_CONTRASENA_BYTES: usize = 1024;
/// Clave del bloqueo de Postgres que pone en fila las altas, para que dos «primeras cuentas» a la vez no sean las
/// dos de administración.
const BLOQUEO_ALTAS: i64 = 0x5359_5354_4155_544f; // «SYSTAUTO»

#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Credenciales {
    pub email: String,
    pub contrasena: String,
}

#[derive(Serialize, sqlx::FromRow)]
pub struct Cuenta {
    pub id: Uuid,
    pub email: String,
    pub es_admin: bool,
    pub idioma: String,
    pub moneda: String,
    pub unidad_distancia: String,
    pub creado_en: DateTime<Utc>,
}

/// Columnas de `Cuenta`. Es una macro para montar el SQL con `concat!` sin texto dinámico.
macro_rules! columnas_cuenta {
    () => {
        "id, email, es_admin, idioma, moneda, unidad_distancia, creado_en"
    };
}

#[derive(Serialize)]
pub struct NuevaSesion {
    pub token: String,
    pub caduca_en: DateTime<Utc>,
}

/// Correo en minúsculas y sin espacios alrededor. No se intenta validar del todo (eso solo lo hace un correo de
/// verificación): basta con que tenga forma de correo y quepa en la base.
pub fn normalizar_email(email: &str) -> Result<String, ErrorApi> {
    const NO_VALIDO: ErrorApi = ErrorApi::NoValida("el correo no es válido");
    let email = email.trim().to_lowercase();
    if email.len() < 3 || email.len() > 254 || email.chars().any(|c| c.is_whitespace() || c.is_control()) {
        return Err(NO_VALIDO);
    }
    match email.split_once('@') {
        Some((local, dominio)) if !local.is_empty() && !dominio.is_empty() && !dominio.contains('@') => Ok(email),
        _ => Err(NO_VALIDO),
    }
}

/// La contraseña se usa tal cual (sin recortar espacios): solo se comprueba su largo.
pub fn validar_contrasena(contrasena: &str) -> Result<(), ErrorApi> {
    if contrasena.len() > MAX_CONTRASENA_BYTES {
        return Err(ErrorApi::NoValida("la contraseña es demasiado larga"));
    }
    if contrasena.chars().count() < MIN_CONTRASENA {
        return Err(ErrorApi::NoValida("la contraseña necesita al menos 12 caracteres"));
    }
    Ok(())
}

pub async fn crear_cuenta(
    State(estado): State<Estado>,
    Json(datos): Json<Credenciales>,
) -> Result<(StatusCode, Json<Cuenta>), ErrorApi> {
    let puede_ser_primera = !estado.primera_cuenta_por_ingress;
    alta(&estado, datos, puede_ser_primera).await
}

/// Alta de una cuenta. Con `puede_ser_primera` a `false`, si aún no hay ninguna se rechaza (la primera es la de
/// administración y en Home Assistant solo se crea desde su página).
pub(crate) async fn alta(
    estado: &Estado,
    datos: Credenciales,
    puede_ser_primera: bool,
) -> Result<(StatusCode, Json<Cuenta>), ErrorApi> {
    const CERRADO: ErrorApi = ErrorApi::Prohibido("el registro está cerrado en esta instalación");
    const PRIMERA_EN_HA: ErrorApi =
        ErrorApi::Prohibido("la primera cuenta se crea desde Home Assistant: abre allí la app Systauto");
    let email = normalizar_email(&datos.email)?;
    validar_contrasena(&datos.contrasena)?;

    // Si el registro está cerrado y ya hay cuentas, se corta aquí, antes del cálculo caro de la contraseña.
    let hay = hay_cuentas(estado).await?;
    if hay && !estado.registro_abierto {
        return Err(CERRADO);
    }
    if !hay && !puede_ser_primera {
        return Err(PRIMERA_EN_HA);
    }
    let hash = auth::hash_contrasena(estado, datos.contrasena).await?;

    let mut tx = estado.pool.begin().await?;
    sqlx::query("SELECT pg_advisory_xact_lock($1)")
        .bind(BLOQUEO_ALTAS)
        .execute(&mut *tx)
        .await?;
    let primera: bool = sqlx::query_scalar("SELECT NOT EXISTS (SELECT 1 FROM usuarios)")
        .fetch_one(&mut *tx)
        .await?;
    if !primera && !estado.registro_abierto {
        return Err(CERRADO);
    }
    // Otra vez, ya con el bloqueo: la última cuenta pudo borrarse mientras tanto.
    if primera && !puede_ser_primera {
        return Err(PRIMERA_EN_HA);
    }
    let cuenta = sqlx::query_as::<_, Cuenta>(concat!(
        "INSERT INTO usuarios (email, hash_contrasena, es_admin) VALUES ($1, $2, $3) RETURNING ",
        columnas_cuenta!()
    ))
    .bind(&email)
    .bind(&hash)
    .bind(primera)
    .fetch_one(&mut *tx)
    .await
    .map_err(|e| {
        if es_duplicado(&e) {
            ErrorApi::Conflicto("ya hay una cuenta con ese correo")
        } else {
            e.into()
        }
    })?;
    tx.commit().await?;
    if cuenta.es_admin {
        tracing::info!("creada la primera cuenta (administración)");
    }
    Ok((StatusCode::CREATED, Json(cuenta)))
}

pub(crate) async fn hay_cuentas(estado: &Estado) -> Result<bool, ErrorApi> {
    Ok(sqlx::query_scalar("SELECT EXISTS (SELECT 1 FROM usuarios)")
        .fetch_one(&estado.pool)
        .await?)
}

const INCORRECTAS: ErrorApi = ErrorApi::NoAutenticado("correo o contraseña incorrectos");

/// Comprueba correo y contraseña con el límite de intentos. Devuelve la cuenta si son correctos.
async fn comprobar_credenciales(estado: &Estado, email: &str, contrasena: String) -> Result<Uuid, ErrorApi> {
    // Un correo o una contraseña con mala forma no pueden ser correctos; se responde igual que si lo fueran.
    let Ok(email) = normalizar_email(email) else {
        return Err(INCORRECTAS);
    };
    if contrasena.len() > MAX_CONTRASENA_BYTES {
        return Err(INCORRECTAS);
    }
    let fila: Option<(Uuid, String)> = sqlx::query_as("SELECT id, hash_contrasena FROM usuarios WHERE email = $1")
        .bind(&email)
        .fetch_optional(&estado.pool)
        .await?;
    let (usuario_id, hash) = match fila {
        Some((id, hash)) => (Some(id), Some(hash)),
        None => (None, None),
    };
    // Se reserva el intento antes de comprobar la contraseña (cuenta como fallo hasta que acierte), así no se cuelan
    // muchos a la vez.
    if let Err(espera) = estado.intentos.reservar(&email, usuario_id.is_some()) {
        return Err(ErrorApi::DemasiadosIntentos(espera.as_secs().max(1)));
    }
    // Si el correo no existe, se comprueba igualmente contra un señuelo: la respuesta tarda lo mismo.
    let correcta = auth::comprobar_contrasena(estado, contrasena, hash).await?;
    match (correcta, usuario_id) {
        (true, Some(id)) => {
            estado.intentos.exito(&email);
            Ok(id)
        }
        // El fallo ya quedó apuntado al reservar.
        _ => Err(INCORRECTAS),
    }
}

pub async fn iniciar_sesion(
    State(estado): State<Estado>,
    Json(datos): Json<Credenciales>,
) -> Result<(StatusCode, Json<NuevaSesion>), ErrorApi> {
    let usuario_id = comprobar_credenciales(&estado, &datos.email, datos.contrasena).await?;

    let mut tx = estado.pool.begin().await?;
    let sesion = abrir_sesion(&mut tx, usuario_id).await?;
    tx.commit().await?;
    Ok((StatusCode::CREATED, Json(sesion)))
}

/// Abre una sesión para una cuenta. Quien llama ya ha comprobado que es ella.
pub(crate) async fn abrir_sesion(tx: &mut sqlx::PgConnection, usuario_id: Uuid) -> Result<NuevaSesion, ErrorApi> {
    let token = auth::nuevo_token();
    // De paso, se limpian las sesiones caducadas de esta cuenta.
    sqlx::query("DELETE FROM sesiones WHERE usuario_id = $1 AND caduca_en <= now()")
        .bind(usuario_id)
        .execute(&mut *tx)
        .await?;
    let caduca_en: DateTime<Utc> = sqlx::query_scalar(
        "INSERT INTO sesiones (usuario_id, hash_token, caduca_en) VALUES ($1, $2, now() + make_interval(days => $3))
         RETURNING caduca_en",
    )
    .bind(usuario_id)
    .bind(auth::hash_token(&token))
    .bind(auth::DIAS_DE_SESION as i32)
    .fetch_one(&mut *tx)
    .await?;
    Ok(NuevaSesion { token, caduca_en })
}

pub async fn cerrar_sesion(State(estado): State<Estado>, sesion: Sesion) -> Result<StatusCode, ErrorApi> {
    sqlx::query("DELETE FROM sesiones WHERE id = $1")
        .bind(sesion.id)
        .execute(&estado.pool)
        .await?;
    Ok(StatusCode::NO_CONTENT)
}

pub async fn yo(State(estado): State<Estado>, sesion: Sesion) -> Result<Json<Cuenta>, ErrorApi> {
    let cuenta = sqlx::query_as::<_, Cuenta>(concat!("SELECT ", columnas_cuenta!(), " FROM usuarios WHERE id = $1"))
        .bind(sesion.usuario_id)
        .fetch_optional(&estado.pool)
        .await?
        // La sesión se borra con la cuenta, así que esto no debería pasar.
        .ok_or(ErrorApi::NoAutenticado("hace falta iniciar sesión"))?;
    Ok(Json(cuenta))
}

#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Confirmacion {
    pub contrasena: String,
}

/// `DELETE /api/yo`: borra la cuenta de verdad, con sus sesiones, sus vehículos (y lo que cuelgue de ellos) y los
/// accesos que tenía a vehículos de otros. Pide la contraseña otra vez, con el mismo límite de intentos que al entrar.
pub async fn borrar_cuenta(
    State(estado): State<Estado>,
    sesion: Sesion,
    Json(datos): Json<Confirmacion>,
) -> Result<StatusCode, ErrorApi> {
    // Si otra petición acaba de borrarla, la sesión ya no vale.
    let email: String = sqlx::query_scalar("SELECT email FROM usuarios WHERE id = $1")
        .bind(sesion.usuario_id)
        .fetch_optional(&estado.pool)
        .await?
        .ok_or(ErrorApi::NoAutenticado("hace falta iniciar sesión"))?;
    let id = comprobar_credenciales(&estado, &email, datos.contrasena)
        .await
        .map_err(|e| match e {
            ErrorApi::NoAutenticado(_) => ErrorApi::Prohibido("la contraseña no es correcta"),
            otro => otro,
        })?;
    if id != sesion.usuario_id {
        return Err(ErrorApi::Interno);
    }
    // Las claves ajenas con ON DELETE CASCADE se llevan todo lo demás.
    sqlx::query("DELETE FROM usuarios WHERE id = $1")
        .bind(sesion.usuario_id)
        .execute(&estado.pool)
        .await?;
    // El disparador de la migración 0004 ha apuntado las fotos de sus vehículos en `archivos_por_borrar`.
    estado.archivos.borrar_pendientes(&estado.pool).await;
    tracing::info!("cuenta borrada a petición de su dueño");
    Ok(StatusCode::NO_CONTENT)
}

/// `GET /api/yo/exportar`: todos los datos de la cuenta en JSON (RGPD): la cuenta, sus vehículos (con un enlace a su
/// foto), sus registros, avisos e importaciones, y los accesos compartidos. Los documentos se añadirán cuando existan.
pub async fn exportar(State(estado): State<Estado>, sesion: Sesion) -> Result<impl IntoResponse, ErrorApi> {
    let cuenta = sqlx::query_as::<_, Cuenta>(concat!("SELECT ", columnas_cuenta!(), " FROM usuarios WHERE id = $1"))
        .bind(sesion.usuario_id)
        .fetch_optional(&estado.pool)
        .await?
        .ok_or(ErrorApi::NoAutenticado("hace falta iniciar sesión"))?;
    let mut vehiculos = sqlx::query_as::<_, VehiculoExportado>(
        "SELECT id, nombre, tipo, marca, modelo, anio, combustible, unidad_distancia, matricula, bastidor, foto,
                foto_cambiada_en, creado_en, actualizado_en
         FROM vehiculos WHERE propietario_id = $1 ORDER BY creado_en, id",
    )
    .bind(sesion.usuario_id)
    .fetch_all(&estado.pool)
    .await?;
    for v in &mut vehiculos {
        v.foto_url = v.foto.as_deref().map(|clave| estado.archivos.url_firmada(clave));
    }
    // Registros y avisos de sus vehículos, con todas sus columnas (también las que se añadan más adelante).
    let registros = filas_en_json(
        &estado,
        "SELECT coalesce(jsonb_agg(to_jsonb(r) ORDER BY r.fecha, r.creado_en, r.id), '[]')::text
         FROM registros r JOIN vehiculos v ON v.id = r.vehiculo_id WHERE v.propietario_id = $1",
        sesion.usuario_id,
    )
    .await?;
    let avisos = filas_en_json(
        &estado,
        "SELECT coalesce(jsonb_agg(to_jsonb(a) ORDER BY a.creado_en, a.id), '[]')::text
         FROM avisos a JOIN vehiculos v ON v.id = a.vehiculo_id WHERE v.propietario_id = $1",
        sesion.usuario_id,
    )
    .await?;
    let importaciones = filas_en_json(
        &estado,
        "SELECT coalesce(jsonb_agg(to_jsonb(i) ORDER BY i.creada_en, i.id), '[]')::text
         FROM importaciones i JOIN vehiculos v ON v.id = i.vehiculo_id WHERE v.propietario_id = $1",
        sesion.usuario_id,
    )
    .await?;
    let compartidos_por_mi = sqlx::query_as::<_, AccesoExportado>(
        "SELECT a.vehiculo_id, u.email, a.permiso, a.creado_en
         FROM vehiculo_accesos a JOIN vehiculos v ON v.id = a.vehiculo_id JOIN usuarios u ON u.id = a.usuario_id
         WHERE v.propietario_id = $1 ORDER BY a.creado_en",
    )
    .bind(sesion.usuario_id)
    .fetch_all(&estado.pool)
    .await?;
    let compartidos_conmigo = sqlx::query_as::<_, CompartidoConmigo>(
        "SELECT a.vehiculo_id, v.nombre, a.permiso, a.creado_en
         FROM vehiculo_accesos a JOIN vehiculos v ON v.id = a.vehiculo_id
         WHERE a.usuario_id = $1 ORDER BY a.creado_en",
    )
    .bind(sesion.usuario_id)
    .fetch_all(&estado.pool)
    .await?;
    Ok((
        [(
            header::CONTENT_DISPOSITION,
            "attachment; filename=\"systauto-datos.json\"",
        )],
        Json(Exportacion {
            exportado_en: Utc::now(),
            cuenta,
            vehiculos,
            registros,
            avisos,
            importaciones,
            compartidos_por_mi,
            compartidos_conmigo,
        }),
    ))
}

#[derive(Serialize)]
pub struct Exportacion {
    pub exportado_en: DateTime<Utc>,
    pub cuenta: Cuenta,
    pub vehiculos: Vec<VehiculoExportado>,
    pub registros: serde_json::Value,
    pub avisos: serde_json::Value,
    pub importaciones: serde_json::Value,
    pub compartidos_por_mi: Vec<AccesoExportado>,
    pub compartidos_conmigo: Vec<CompartidoConmigo>,
}

#[derive(Serialize, sqlx::FromRow)]
pub struct VehiculoExportado {
    pub id: Uuid,
    pub nombre: String,
    pub tipo: Option<String>,
    pub marca: Option<String>,
    pub modelo: Option<String>,
    pub anio: Option<i16>,
    pub combustible: Option<String>,
    pub unidad_distancia: String,
    pub matricula: Option<String>,
    pub bastidor: Option<String>,
    /// Clave en el almacén: no sale; en su lugar, `foto_url` para descargar la foto (caduca a los pocos minutos).
    #[serde(skip)]
    pub foto: Option<String>,
    #[sqlx(skip)]
    pub foto_url: Option<String>,
    pub foto_cambiada_en: Option<DateTime<Utc>>,
    pub creado_en: DateTime<Utc>,
    pub actualizado_en: DateTime<Utc>,
}

/// Una consulta que devuelve un array JSON (como texto) con un parámetro: el usuario.
async fn filas_en_json(estado: &Estado, sql: &'static str, usuario: Uuid) -> Result<serde_json::Value, ErrorApi> {
    let texto: String = sqlx::query_scalar(sql).bind(usuario).fetch_one(&estado.pool).await?;
    serde_json::from_str(&texto).map_err(|e| {
        tracing::error!(error = %e, "la base devolvió un JSON que no se puede leer");
        ErrorApi::Interno
    })
}

#[derive(Serialize, sqlx::FromRow)]
pub struct AccesoExportado {
    pub vehiculo_id: Uuid,
    pub email: String,
    pub permiso: String,
    pub creado_en: DateTime<Utc>,
}

#[derive(Serialize, sqlx::FromRow)]
pub struct CompartidoConmigo {
    pub vehiculo_id: Uuid,
    pub nombre: String,
    pub permiso: String,
    pub creado_en: DateTime<Utc>,
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn normaliza_correos() {
        assert_eq!(normalizar_email("  Ana@Ejemplo.ES ").unwrap(), "ana@ejemplo.es");
        for malo in [
            "",
            "a",
            "sin-arroba",
            "@ejemplo.es",
            "ana@",
            "a@b@c",
            "a na@ejemplo.es",
            "a\u{0}@b",
        ] {
            assert!(normalizar_email(malo).is_err(), "{malo:?}");
        }
        assert!(normalizar_email(&format!("{}@e.es", "a".repeat(260))).is_err());
    }

    #[test]
    fn valida_contrasenas() {
        assert!(validar_contrasena("corta").is_err());
        assert!(validar_contrasena("once letras").is_err());
        assert!(validar_contrasena("doce letras!").is_ok());
        // Cuenta caracteres, no bytes: 12 eñes son 24 bytes y valen.
        assert!(validar_contrasena(&"ñ".repeat(12)).is_ok());
        assert!(validar_contrasena(&"ñ".repeat(11)).is_err());
        assert!(validar_contrasena(&"a".repeat(MAX_CONTRASENA_BYTES + 1)).is_err());
    }
}
