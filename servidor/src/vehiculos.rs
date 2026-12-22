//! Vehículos y sus permisos.
//!
//! Regla: cada consulta filtra por la sesión dentro del propio SQL (nunca se lee una fila y se comprueba después).
//! Un vehículo de otro al que no tienes acceso responde 404, igual que uno que no existe.
//!
//! - `GET /api/vehiculos`: los tuyos y los compartidos contigo.
//! - `POST /api/vehiculos`: crear. Admite un `id` puesto por el móvil; repetir la misma petición no duplica.
//! - `GET /api/vehiculos/{id}`: ver (propietario, lectura o edición).
//! - `PUT /api/vehiculos/{id}`: cambiar sus datos (propietario o edición).
//! - `DELETE /api/vehiculos/{id}`: borrar (solo el propietario). Borra también su foto.
//! - `PUT /api/vehiculos/{id}/foto`: poner o cambiar la foto (propietario o edición). El cuerpo es la imagen tal cual
//!   (JPEG, PNG o WebP); ver `archivos.rs`.
//! - `DELETE /api/vehiculos/{id}/foto`: quitar la foto (propietario o edición).
//!
//! Cada vehículo lleva `foto_url` (URL firmada que caduca a los pocos minutos, o `null` si no tiene foto) y
//! `foto_cambiada_en`.

use axum::Json;
use axum::body::Body;
use axum::extract::{Path, State};
use axum::http::StatusCode;
use chrono::{DateTime, Datelike, Utc};
use serde::{Deserialize, Serialize};
use uuid::Uuid;

use crate::Estado;
use crate::archivos::leer_subida;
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
            "v.id, v.nombre, v.tipo, v.marca, v.modelo, v.anio, v.combustible, v.unidad_distancia, v.matricula, v.bastidor,
             v.foto, v.foto_cambiada_en, v.creado_en, v.actualizado_en, ",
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

const TIPOS: &[&str] = &["coche", "moto", "furgoneta", "camion", "bicicleta", "patinete"];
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
    /// `coche`, `moto`… Al cambiar un vehículo, si no viene se queda el que tenía: así una app o una web anteriores a
    /// este campo no lo borran.
    #[serde(default)]
    pub tipo: Option<String>,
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
    tipo: Option<String>,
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
        let tipo = texto_opcional(self.tipo, 20, "tipo de vehículo no válido")?;
        if let Some(t) = &tipo
            && !TIPOS.contains(&t.as_str())
        {
            return Err(ErrorApi::NoValida("tipo de vehículo no válido"));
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
            tipo,
            marca: texto_opcional(self.marca, 100, "la marca admite hasta 100 caracteres")?,
            modelo: texto_opcional(self.modelo, 100, "el modelo admite hasta 100 caracteres")?,
            anio: self.anio,
            combustible,
            unidad_distancia,
            // En mayúsculas antes de medir: alguna letra crece al pasarla (ß → SS).
            matricula: texto_opcional(
                self.matricula.map(|m| m.to_uppercase()),
                20,
                "la matrícula admite hasta 20 caracteres",
            )?,
            bastidor: texto_opcional(
                self.bastidor.map(|b| b.to_uppercase()),
                32,
                "el bastidor admite hasta 32 caracteres",
            )?,
        })
    }
}

#[derive(Serialize, sqlx::FromRow)]
pub struct Vehiculo {
    pub id: Uuid,
    pub nombre: String,
    /// `coche`, `moto`, `furgoneta`, `camion`, `bicicleta`, `patinete` o `null` (sin indicar).
    pub tipo: Option<String>,
    pub marca: Option<String>,
    pub modelo: Option<String>,
    pub anio: Option<i16>,
    pub combustible: Option<String>,
    pub unidad_distancia: String,
    pub matricula: Option<String>,
    pub bastidor: Option<String>,
    /// Clave de la foto en el almacén. No sale en la respuesta: en su lugar va `foto_url`.
    #[serde(skip)]
    pub foto: Option<String>,
    /// URL firmada para descargar la foto, válida unos minutos. `null` si no tiene foto.
    #[sqlx(skip)]
    pub foto_url: Option<String>,
    /// Cuándo se puso o se quitó la foto por última vez (`null` si nunca ha tenido).
    pub foto_cambiada_en: Option<DateTime<Utc>>,
    pub creado_en: DateTime<Utc>,
    pub actualizado_en: DateTime<Utc>,
    /// Tu permiso sobre este vehículo: `propietario`, `edicion` o `lectura`.
    pub permiso: String,
}

/// Pone en cada vehículo la URL firmada de su foto.
fn con_url_de_foto(estado: &Estado, mut v: Vehiculo) -> Vehiculo {
    v.foto_url = v.foto.as_deref().map(|clave| estado.archivos.url_firmada(clave));
    v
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
    Ok(Json(
        vehiculos.into_iter().map(|v| con_url_de_foto(&estado, v)).collect(),
    ))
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
    .await?
    .map(|v| con_url_de_foto(estado, v)))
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
                                matricula, bastidor, tipo)
         SELECT $1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11
         WHERE NOT EXISTS (SELECT 1 FROM borrados b WHERE b.id = $1)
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
    .bind(&v.tipo)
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
        None if fue_borrado(&estado, id).await? => Err(YA_BORRADO),
        _ => Err(ErrorApi::Conflicto("ese identificador ya está en uso")),
    }
}

/// El reintento de un alta que ya se borró (en otro dispositivo, antes de que llegara el reintento): no se vuelve a
/// crear. 409, como un id en uso, para que las apps lo den por definitivo.
pub(crate) const YA_BORRADO: ErrorApi = ErrorApi::Conflicto("se borró en otro dispositivo; no se vuelve a crear");

/// Si ese id fue de un vehículo, registro o aviso que se borró (tabla `borrados`, migración 0005).
pub(crate) async fn fue_borrado(estado: &Estado, id: Uuid) -> Result<bool, ErrorApi> {
    Ok(
        sqlx::query_scalar("SELECT EXISTS (SELECT 1 FROM borrados WHERE id = $1)")
            .bind(id)
            .fetch_one(&estado.pool)
            .await?,
    )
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
                unidad_distancia = $8, matricula = $9, bastidor = $10,
                tipo = coalesce($11, v.tipo), actualizado_en = now()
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
    .bind(&v.tipo)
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
    // El disparador de la migración 0004 apunta su foto en `archivos_por_borrar` en la misma transacción.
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
    estado.archivos.borrar_pendientes(&estado.pool).await;
    Ok(StatusCode::NO_CONTENT)
}

/// Cambia la foto de un vehículo (`None` la quita) si la sesión puede editarlo. Devuelve `Some` si se cambió y `None`
/// si no tiene permiso o el vehículo no existe. En la misma sentencia (todo o nada): comprueba el permiso, bloquea la
/// fila (dos cambios a la vez no se pisan) y, con el disparador de la migración 0004, apunta la foto anterior en
/// `archivos_por_borrar`, para que su archivo se borre aunque el borrado del disco falle ahora.
async fn cambiar_foto(
    estado: &Estado,
    usuario_id: Uuid,
    id: Uuid,
    nueva: Option<&str>,
) -> Result<Option<()>, ErrorApi> {
    Ok(sqlx::query_scalar::<_, i32>(concat!(
        "WITH a AS (SELECT id, foto AS anterior FROM vehiculos WHERE id = $2 FOR UPDATE),
         c AS (
            UPDATE vehiculos v SET foto = $3,
                foto_cambiada_en = CASE WHEN a.anterior IS DISTINCT FROM $3 THEN now() ELSE v.foto_cambiada_en END,
                actualizado_en = CASE WHEN a.anterior IS DISTINCT FROM $3 THEN now() ELSE v.actualizado_en END
            FROM a
            WHERE v.id = a.id AND (",
        sql_permiso!(),
        ") IN ('propietario', 'edicion')
            RETURNING a.anterior
         )
         SELECT 1 FROM c"
    ))
    .bind(usuario_id)
    .bind(id)
    .bind(nueva)
    .fetch_optional(&estado.pool)
    .await?
    .map(|_| ()))
}

/// `PUT /api/vehiculos/{id}/foto`: el cuerpo es la imagen. Responde con el vehículo, ya con su `foto_url` nueva.
///
/// Orden: almacén, permiso y turno antes de leer el cuerpo; así una subida que no se va a aceptar no ocupa memoria, y
/// las que esperan turno tampoco.
pub async fn poner_foto(
    State(estado): State<Estado>,
    sesion: Sesion,
    Path(id): Path<Uuid>,
    cuerpo: Body,
) -> Result<Json<Vehiculo>, ErrorApi> {
    estado.archivos.disponible()?;
    // ¿Existe, lo puede editar y de quién es? (La foto va en la carpeta del propietario.)
    let fila: Option<(Uuid, Option<String>)> = sqlx::query_as(concat!(
        "SELECT v.propietario_id, ",
        sql_permiso!(),
        " FROM vehiculos v WHERE v.id = $2"
    ))
    .bind(sesion.usuario_id)
    .bind(id)
    .fetch_optional(&estado.pool)
    .await?;
    let propietario = match fila {
        Some((p, Some(permiso))) if permiso == "propietario" || permiso == "edicion" => p,
        Some((_, Some(_))) => return Err(ErrorApi::Prohibido("solo puedes ver este vehículo")),
        _ => return Err(ErrorApi::NoEncontrado),
    };

    let turno = estado.archivos.turno().await?;
    let contenido = leer_subida(cuerpo, estado.archivos.max_subida).await?;
    if contenido.is_empty() {
        return Err(ErrorApi::NoValida("falta la foto"));
    }
    let foto = estado.archivos.preparar_foto(turno, contenido).await?;
    let clave = estado.archivos.guardar(propietario, foto).await?;
    match cambiar_foto(&estado, sesion.usuario_id, id, Some(&clave)).await {
        Ok(Some(())) => estado.archivos.borrar_pendientes(&estado.pool).await,
        // Entre la comprobación y el cambio le han quitado el permiso o han borrado el vehículo.
        Ok(None) => {
            estado.archivos.borrar_sin_usar(&clave).await;
            return Err(sin_permiso(&estado, sesion.usuario_id, id, "solo puedes ver este vehículo").await);
        }
        // No se sabe si el cambio llegó a guardarse (por ejemplo, se cortó la conexión tras confirmarlo). Solo se
        // borra el archivo nuevo si consta que la base no lo usa; si no se puede saber, se deja (como mucho, huérfano).
        Err(e) => {
            let en_uso: Result<bool, sqlx::Error> =
                sqlx::query_scalar("SELECT EXISTS (SELECT 1 FROM vehiculos WHERE foto = $1)")
                    .bind(&clave)
                    .fetch_one(&estado.pool)
                    .await;
            if matches!(en_uso, Ok(false)) {
                estado.archivos.borrar_sin_usar(&clave).await;
            }
            return Err(e);
        }
    }
    let vehiculo = leer(&estado, sesion.usuario_id, id)
        .await?
        .ok_or(ErrorApi::NoEncontrado)?;
    Ok(Json(vehiculo))
}

/// `DELETE /api/vehiculos/{id}/foto`: quita la foto. Quitarla dos veces no es un error (reintentos de las apps), y
/// cada vez se reintentan los borrados del disco que quedaron pendientes.
pub async fn quitar_foto(
    State(estado): State<Estado>,
    sesion: Sesion,
    Path(id): Path<Uuid>,
) -> Result<StatusCode, ErrorApi> {
    match cambiar_foto(&estado, sesion.usuario_id, id, None).await? {
        Some(()) => {
            estado.archivos.borrar_pendientes(&estado.pool).await;
            Ok(StatusCode::NO_CONTENT)
        }
        None => Err(sin_permiso(&estado, sesion.usuario_id, id, "solo puedes ver este vehículo").await),
    }
}

/// Tras un cambio rechazado: 403 si al menos lo puedes ver (ya sabes que existe), 404 si no.
pub(crate) async fn sin_permiso(estado: &Estado, usuario_id: Uuid, id: Uuid, texto: &'static str) -> ErrorApi {
    match permiso_sobre(&estado.pool, usuario_id, id).await {
        Ok(Some(_)) => ErrorApi::Prohibido(texto),
        Ok(None) => ErrorApi::NoEncontrado,
        Err(e) => e,
    }
}
