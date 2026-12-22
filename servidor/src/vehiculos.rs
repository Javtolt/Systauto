//! Vehículos y sus permisos.
//!
//! Regla: cada consulta filtra por la sesión dentro del propio SQL (nunca se lee una fila y se comprueba después).
//! Un vehículo de otro al que no tienes acceso responde 404, igual que uno que no existe.
//!
//! - `GET /api/vehiculos`: los tuyos y los compartidos contigo.
//! - `POST /api/vehiculos`: crear. Admite un `id` puesto por el móvil; repetir la misma petición no duplica.
//! - `GET /api/vehiculos/{id}`: ver (propietario, lectura o edición).
//! - `PUT /api/vehiculos/{id}`: cambiar sus datos (propietario o edición).
//! - `DELETE /api/vehiculos/{id}`: borrar (solo el propietario).

use axum::Json;
use axum::extract::{Path, State};
use axum::http::StatusCode;
use chrono::{DateTime, Datelike, Utc};
use serde::{Deserialize, Serialize};
use uuid::Uuid;

use crate::Estado;
use crate::auth::Sesion;
use crate::error::ErrorApi;

/// Qué puede hacer una cuenta con un vehículo. El orden importa: cada nivel incluye los anteriores.
#[derive(Clone, Copy, Debug, PartialEq, Eq, PartialOrd, Ord, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Permiso {
    Lectura,
    Edicion,
    Propietario,
}

impl Permiso {
    fn desde_texto(t: &str) -> Option<Self> {
        match t {
            "lectura" => Some(Permiso::Lectura),
            "edicion" => Some(Permiso::Edicion),
            "propietario" => Some(Permiso::Propietario),
            _ => None,
        }
    }
}

/// Parte de SQL que da el permiso de la cuenta `$1` sobre el vehículo `v` (o `NULL` si no tiene ninguno). La usan
/// todas las consultas de vehículos, para que la regla esté en un solo sitio. Es una macro para montar el SQL con
/// `concat!`: todo el SQL es texto fijo y los datos van siempre como parámetros.
macro_rules! sql_permiso {
    () => {
        "CASE WHEN v.propietario_id = $1 THEN 'propietario'
         ELSE (SELECT a.permiso FROM vehiculo_accesos a WHERE a.vehiculo_id = v.id AND a.usuario_id = $1) END"
    };
}
// Registros y avisos usan la misma regla.
pub(crate) use sql_permiso;

/// Columnas de `Vehiculo`, con el permiso de la cuenta `$1`.
macro_rules! columnas_vehiculo {
    () => {
        concat!(
            "v.id, v.nombre, v.marca, v.modelo, v.anio, v.combustible, v.unidad_distancia, v.matricula, v.bastidor,
             v.creado_en, v.actualizado_en, ",
            sql_permiso!(),
            " AS permiso"
        )
    };
}

/// Permiso de una cuenta sobre un vehículo; `None` si no existe o no tiene acceso (para quien pregunta, es lo mismo).
pub async fn permiso_sobre(
    pool: &sqlx::PgPool,
    usuario_id: Uuid,
    vehiculo_id: Uuid,
) -> Result<Option<Permiso>, ErrorApi> {
    let texto: Option<Option<String>> =
        sqlx::query_scalar(concat!("SELECT ", sql_permiso!(), " FROM vehiculos v WHERE v.id = $2"))
            .bind(usuario_id)
            .bind(vehiculo_id)
            .fetch_optional(pool)
            .await?;
    Ok(texto.flatten().as_deref().and_then(Permiso::desde_texto))
}

const COMBUSTIBLES: &[&str] = &[
    "gasolina",
    "diesel",
    "electrico",
    "hibrido",
    "hibrido_enchufable",
    "glp",
    "gnc",
    "otro",
];
pub(crate) const UNIDADES_DISTANCIA: &[&str] = &["km", "mi"];

/// Datos que manda quien crea o cambia un vehículo. El propietario nunca viene de aquí: es siempre la sesión.
#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
pub struct DatosVehiculo {
    /// Solo al crear: identificador generado por el móvil, para que reintentar no duplique.
    #[serde(default)]
    pub id: Option<Uuid>,
    pub nombre: String,
    #[serde(default)]
    pub marca: Option<String>,
    #[serde(default)]
    pub modelo: Option<String>,
    #[serde(default)]
    pub anio: Option<i16>,
    #[serde(default)]
    pub combustible: Option<String>,
    #[serde(default)]
    pub unidad_distancia: Option<String>,
    #[serde(default)]
    pub matricula: Option<String>,
    #[serde(default)]
    pub bastidor: Option<String>,
}

/// Datos ya comprobados, listos para la base.
struct VehiculoValido {
    nombre: String,
    marca: Option<String>,
    modelo: Option<String>,
    anio: Option<i16>,
    combustible: Option<String>,
    unidad_distancia: String,
    matricula: Option<String>,
    bastidor: Option<String>,
}

/// Texto opcional: sin espacios alrededor, vacío cuenta como «sin dato», y con un máximo de caracteres.
pub(crate) fn texto_opcional(t: Option<String>, max: usize, error: &'static str) -> Result<Option<String>, ErrorApi> {
    let Some(t) = t.map(|t| t.trim().to_owned()).filter(|t| !t.is_empty()) else {
        return Ok(None);
    };
    if t.chars().count() > max || t.chars().any(char::is_control) {
        return Err(ErrorApi::NoValida(error));
    }
    Ok(Some(t))
}

impl DatosVehiculo {
    fn validar(self) -> Result<VehiculoValido, ErrorApi> {
        let nombre = texto_opcional(Some(self.nombre), 100, "el nombre admite hasta 100 caracteres")?
            .ok_or(ErrorApi::NoValida("falta el nombre"))?;
        let anio_max = Utc::now().year() + 2;
        if let Some(anio) = self.anio
            && !(1886..=anio_max).contains(&i32::from(anio))
        {
            return Err(ErrorApi::NoValida("el año no es válido"));
        }
        let combustible = texto_opcional(self.combustible, 30, "combustible no válido")?;
        if let Some(c) = &combustible
            && !COMBUSTIBLES.contains(&c.as_str())
        {
            return Err(ErrorApi::NoValida("combustible no válido"));
        }
        let unidad_distancia = texto_opcional(self.unidad_distancia, 2, "unidad de distancia no válida (km o mi)")?
            .unwrap_or_else(|| "km".into());
        if !UNIDADES_DISTANCIA.contains(&unidad_distancia.as_str()) {
            return Err(ErrorApi::NoValida("unidad de distancia no válida (km o mi)"));
        }
        Ok(VehiculoValido {
            nombre,
            marca: texto_opcional(self.marca, 100, "la marca admite hasta 100 caracteres")?,
            modelo: texto_opcional(self.modelo, 100, "el modelo admite hasta 100 caracteres")?,
            anio: self.anio,
            combustible,
            unidad_distancia,
            matricula: texto_opcional(self.matricula, 20, "la matrícula admite hasta 20 caracteres")?
                .map(|m| m.to_uppercase()),
            bastidor: texto_opcional(self.bastidor, 32, "el bastidor admite hasta 32 caracteres")?
                .map(|b| b.to_uppercase()),
        })
    }
}

#[derive(Serialize, sqlx::FromRow)]
pub struct Vehiculo {
    pub id: Uuid,
    pub nombre: String,
    pub marca: Option<String>,
    pub modelo: Option<String>,
    pub anio: Option<i16>,
    pub combustible: Option<String>,
    pub unidad_distancia: String,
    pub matricula: Option<String>,
    pub bastidor: Option<String>,
    pub creado_en: DateTime<Utc>,
    pub actualizado_en: DateTime<Utc>,
    /// Tu permiso sobre este vehículo: `propietario`, `edicion` o `lectura`.
    pub permiso: String,
}

pub async fn listar(State(estado): State<Estado>, sesion: Sesion) -> Result<Json<Vec<Vehiculo>>, ErrorApi> {
    let vehiculos = sqlx::query_as::<_, Vehiculo>(concat!(
        "SELECT ",
        columnas_vehiculo!(),
        " FROM vehiculos v
         WHERE v.propietario_id = $1
            OR EXISTS (SELECT 1 FROM vehiculo_accesos a WHERE a.vehiculo_id = v.id AND a.usuario_id = $1)
         ORDER BY v.nombre, v.id"
    ))
    .bind(sesion.usuario_id)
    .fetch_all(&estado.pool)
    .await?;
    Ok(Json(vehiculos))
}

/// Lee un vehículo si la sesión tiene algún permiso sobre él.
pub(crate) async fn leer(estado: &Estado, usuario_id: Uuid, id: Uuid) -> Result<Option<Vehiculo>, ErrorApi> {
    Ok(sqlx::query_as::<_, Vehiculo>(concat!(
        "SELECT * FROM (SELECT ",
        columnas_vehiculo!(),
        " FROM vehiculos v WHERE v.id = $2) x WHERE x.permiso IS NOT NULL"
    ))
    .bind(usuario_id)
    .bind(id)
    .fetch_optional(&estado.pool)
    .await?)
}

pub async fn ver(
    State(estado): State<Estado>,
    sesion: Sesion,
    Path(id): Path<Uuid>,
) -> Result<Json<Vehiculo>, ErrorApi> {
    leer(&estado, sesion.usuario_id, id)
        .await?
        .map(Json)
        .ok_or(ErrorApi::NoEncontrado)
}

pub async fn crear(
    State(estado): State<Estado>,
    sesion: Sesion,
    Json(datos): Json<DatosVehiculo>,
) -> Result<(StatusCode, Json<Vehiculo>), ErrorApi> {
    let id = datos.id.unwrap_or_else(Uuid::new_v4);
    let v = datos.validar()?;
    let creado = sqlx::query(
        "INSERT INTO vehiculos (id, propietario_id, nombre, marca, modelo, anio, combustible, unidad_distancia,
                                matricula, bastidor)
         VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10)
         ON CONFLICT (id) DO NOTHING",
    )
    .bind(id)
    .bind(sesion.usuario_id)
    .bind(&v.nombre)
    .bind(&v.marca)
    .bind(&v.modelo)
    .bind(v.anio)
    .bind(&v.combustible)
    .bind(&v.unidad_distancia)
    .bind(&v.matricula)
    .bind(&v.bastidor)
    .execute(&estado.pool)
    .await?
    .rows_affected()
        == 1;

    if creado {
        let vehiculo = leer(&estado, sesion.usuario_id, id).await?.ok_or(ErrorApi::Interno)?;
        return Ok((StatusCode::CREATED, Json(vehiculo)));
    }
    // Ya existía. Si es tuyo, es un reintento: se devuelve tal cual está, sin cambiarlo. Si no, el id está cogido y
    // no se dice nada más de ese vehículo.
    match permiso_sobre(&estado.pool, sesion.usuario_id, id).await? {
        Some(Permiso::Propietario) => {
            let vehiculo = leer(&estado, sesion.usuario_id, id).await?.ok_or(ErrorApi::Interno)?;
            Ok((StatusCode::OK, Json(vehiculo)))
        }
        _ => Err(ErrorApi::Conflicto("ese identificador ya está en uso")),
    }
}

pub async fn cambiar(
    State(estado): State<Estado>,
    sesion: Sesion,
    Path(id): Path<Uuid>,
    Json(datos): Json<DatosVehiculo>,
) -> Result<Json<Vehiculo>, ErrorApi> {
    if datos.id.is_some_and(|otro| otro != id) {
        return Err(ErrorApi::NoValida("el id del cuerpo no coincide con el de la ruta"));
    }
    let v = datos.validar()?;
    // El permiso va dentro del UPDATE: no hay hueco entre comprobar y cambiar.
    let cambiado = sqlx::query(concat!(
        "UPDATE vehiculos v SET nombre = $3, marca = $4, modelo = $5, anio = $6, combustible = $7,
                unidad_distancia = $8, matricula = $9, bastidor = $10, actualizado_en = now()
         WHERE v.id = $2 AND (",
        sql_permiso!(),
        ") IN ('propietario', 'edicion')"
    ))
    .bind(sesion.usuario_id)
    .bind(id)
    .bind(&v.nombre)
    .bind(&v.marca)
    .bind(&v.modelo)
    .bind(v.anio)
    .bind(&v.combustible)
    .bind(&v.unidad_distancia)
    .bind(&v.matricula)
    .bind(&v.bastidor)
    .execute(&estado.pool)
    .await?
    .rows_affected()
        == 1;
    if !cambiado {
        return Err(sin_permiso(&estado, sesion.usuario_id, id, "solo puedes ver este vehículo").await);
    }
    let vehiculo = leer(&estado, sesion.usuario_id, id)
        .await?
        .ok_or(ErrorApi::NoEncontrado)?;
    Ok(Json(vehiculo))
}

pub async fn borrar(
    State(estado): State<Estado>,
    sesion: Sesion,
    Path(id): Path<Uuid>,
) -> Result<StatusCode, ErrorApi> {
    let borrado = sqlx::query("DELETE FROM vehiculos WHERE id = $1 AND propietario_id = $2")
        .bind(id)
        .bind(sesion.usuario_id)
        .execute(&estado.pool)
        .await?
        .rows_affected()
        == 1;
    if !borrado {
        return Err(sin_permiso(&estado, sesion.usuario_id, id, "solo el propietario puede borrarlo").await);
    }
    Ok(StatusCode::NO_CONTENT)
}

/// Tras un cambio rechazado: 403 si al menos lo puedes ver (ya sabes que existe), 404 si no.
pub(crate) async fn sin_permiso(estado: &Estado, usuario_id: Uuid, id: Uuid, texto: &'static str) -> ErrorApi {
    match permiso_sobre(&estado.pool, usuario_id, id).await {
        Ok(Some(_)) => ErrorApi::Prohibido(texto),
        Ok(None) => ErrorApi::NoEncontrado,
        Err(e) => e,
    }
}
