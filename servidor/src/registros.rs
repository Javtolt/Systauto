//! Registros de un vehículo: mantenimiento, reparaciones, repostajes, otros gastos y lecturas de km.
//!
//! Permisos: los de su vehículo, comprobados dentro de cada consulta con `sql_permiso!`. Ver necesita cualquier
//! permiso; crear, cambiar y borrar, propietario o edición. Un registro de un vehículo ajeno responde 404.
//!
//! - `GET /api/vehiculos/{id}/registros`: los del vehículo, del más nuevo al más viejo.
//! - `POST /api/vehiculos/{id}/registros`: crear. Admite un `id` puesto por el móvil; repetir no duplica.
//! - `GET /api/registros/{id}`, `PUT /api/registros/{id}`, `DELETE /api/registros/{id}`.
//!
//! Importes en céntimos enteros con su moneda (si falta, la de la cuenta). Distancias con su unidad (si falta, la
//! del vehículo). Cantidades repostadas en milésimas con su unidad (`l`, `gal_us`, `gal_uk` o `kwh`).

use axum::Json;
use axum::extract::{Path, State};
use axum::http::StatusCode;
use chrono::{DateTime, Datelike, NaiveDate, Utc};
use serde::{Deserialize, Serialize};
use uuid::Uuid;

use crate::Estado;
use crate::auth::Sesion;
use crate::error::ErrorApi;
use crate::vehiculos::{UNIDADES_DISTANCIA, YA_BORRADO, fue_borrado, sin_permiso, sql_permiso, texto_opcional};

const TIPOS: &[&str] = &["mantenimiento", "reparacion", "repostaje", "gasto", "lectura"];
const UNIDADES_CANTIDAD: &[&str] = &["l", "gal_us", "gal_uk", "kwh"];

pub(crate) const ODOMETRO_MAX: i64 = 10_000_000;
/// 100 millones en la unidad de la moneda: de sobra para cualquier gasto de un vehículo.
const IMPORTE_MAX: i64 = 10_000_000_000;
const CANTIDAD_MAX: i64 = 10_000_000;

/// Columnas de `Registro` (tabla con alias `r`).
macro_rules! columnas_registro {
    () => {
        "r.id, r.vehiculo_id, r.tipo, r.fecha, r.titulo, r.proveedor, r.notas, r.odometro, r.unidad_distancia,
         r.importe_centimos, r.moneda, r.cantidad_milesimas, r.unidad_cantidad, r.deposito_lleno, r.creado_en,
         r.actualizado_en"
    };
}

#[derive(Serialize, sqlx::FromRow)]
pub struct Registro {
    pub id: Uuid,
    pub vehiculo_id: Uuid,
    pub tipo: String,
    pub fecha: NaiveDate,
    pub titulo: Option<String>,
    pub proveedor: Option<String>,
    pub notas: Option<String>,
    pub odometro: Option<i64>,
    pub unidad_distancia: String,
    pub importe_centimos: Option<i64>,
    pub moneda: Option<String>,
    pub cantidad_milesimas: Option<i64>,
    pub unidad_cantidad: Option<String>,
    pub deposito_lleno: Option<bool>,
    pub creado_en: DateTime<Utc>,
    pub actualizado_en: DateTime<Utc>,
}

/// Lo que manda quien crea o cambia un registro. El vehículo viene de la ruta al crear y no se puede cambiar.
#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
pub struct DatosRegistro {
    #[serde(default)]
    pub id: Option<Uuid>,
    pub tipo: String,
    pub fecha: NaiveDate,
    #[serde(default)]
    pub titulo: Option<String>,
    #[serde(default)]
    pub proveedor: Option<String>,
    #[serde(default)]
    pub notas: Option<String>,
    #[serde(default)]
    pub odometro: Option<i64>,
    #[serde(default)]
    pub unidad_distancia: Option<String>,
    #[serde(default)]
    pub importe_centimos: Option<i64>,
    #[serde(default)]
    pub moneda: Option<String>,
    #[serde(default)]
    pub cantidad_milesimas: Option<i64>,
    #[serde(default)]
    pub unidad_cantidad: Option<String>,
    #[serde(default)]
    pub deposito_lleno: Option<bool>,
}

/// Un registro ya comprobado. Lo usa también `importar.rs`.
pub(crate) struct RegistroValido {
    pub(crate) tipo: String,
    pub(crate) fecha: NaiveDate,
    pub(crate) titulo: Option<String>,
    pub(crate) proveedor: Option<String>,
    pub(crate) notas: Option<String>,
    pub(crate) odometro: Option<i64>,
    pub(crate) unidad_distancia: Option<String>,
    pub(crate) importe_centimos: Option<i64>,
    pub(crate) moneda: Option<String>,
    pub(crate) cantidad_milesimas: Option<i64>,
    pub(crate) unidad_cantidad: Option<String>,
    pub(crate) deposito_lleno: Option<bool>,
}

/// Fecha de calendario razonable (sin hora). Se admiten fechas futuras cercanas (un gasto ya pagado de algo que
/// llega después), pero no más allá de 2100.
pub(crate) fn validar_fecha(fecha: NaiveDate) -> Result<NaiveDate, ErrorApi> {
    if (1886..=2100).contains(&fecha.year()) {
        Ok(fecha)
    } else {
        Err(ErrorApi::NoValida("la fecha no es válida"))
    }
}

pub(crate) fn validar_odometro(odometro: Option<i64>, max: i64) -> Result<Option<i64>, ErrorApi> {
    match odometro {
        Some(o) if !(0..=max).contains(&o) => Err(ErrorApi::NoValida("el cuentakilómetros no es válido")),
        o => Ok(o),
    }
}

pub(crate) fn validar_unidad_distancia(unidad: Option<String>) -> Result<Option<String>, ErrorApi> {
    const ERROR: &str = "unidad de distancia no válida (km o mi)";
    let unidad = texto_opcional(unidad, 2, ERROR)?;
    if unidad.as_deref().is_some_and(|u| !UNIDADES_DISTANCIA.contains(&u)) {
        return Err(ErrorApi::NoValida(ERROR));
    }
    Ok(unidad)
}

/// Un valor de una lista cerrada, obligatorio.
pub(crate) fn de_la_lista(valor: String, lista: &[&str], error: &'static str) -> Result<String, ErrorApi> {
    let valor = valor.trim();
    if lista.contains(&valor) {
        Ok(valor.to_owned())
    } else {
        Err(ErrorApi::NoValida(error))
    }
}

impl DatosRegistro {
    pub(crate) fn validar(self) -> Result<RegistroValido, ErrorApi> {
        let tipo = de_la_lista(self.tipo, TIPOS, "tipo de registro no válido")?;
        let odometro = validar_odometro(self.odometro, ODOMETRO_MAX)?;
        if tipo == "lectura" && odometro.is_none() {
            return Err(ErrorApi::NoValida("una lectura necesita el cuentakilómetros"));
        }

        if self.importe_centimos.is_some_and(|i| !(0..=IMPORTE_MAX).contains(&i)) {
            return Err(ErrorApi::NoValida("el importe no es válido"));
        }
        let moneda = texto_opcional(self.moneda, 3, "moneda no válida (código de tres letras, como EUR)")?
            .map(|m| m.to_uppercase());
        if moneda
            .as_deref()
            .is_some_and(|m| m.len() != 3 || !m.chars().all(|c| c.is_ascii_uppercase()))
        {
            return Err(ErrorApi::NoValida("moneda no válida (código de tres letras, como EUR)"));
        }
        if moneda.is_some() && self.importe_centimos.is_none() {
            return Err(ErrorApi::NoValida("hay moneda pero falta el importe"));
        }

        if self
            .cantidad_milesimas
            .is_some_and(|c| !(1..=CANTIDAD_MAX).contains(&c))
        {
            return Err(ErrorApi::NoValida("la cantidad no es válida"));
        }
        let unidad_cantidad = match self.unidad_cantidad {
            Some(u) => Some(de_la_lista(
                u,
                UNIDADES_CANTIDAD,
                "unidad de cantidad no válida (l, gal_us, gal_uk o kwh)",
            )?),
            None => None,
        };
        if self.cantidad_milesimas.is_some() != unidad_cantidad.is_some() {
            return Err(ErrorApi::NoValida("la cantidad y su unidad van juntas"));
        }

        Ok(RegistroValido {
            tipo,
            fecha: validar_fecha(self.fecha)?,
            titulo: texto_opcional(self.titulo, 200, "el título admite hasta 200 caracteres")?,
            proveedor: texto_opcional(self.proveedor, 200, "el proveedor admite hasta 200 caracteres")?,
            notas: notas(self.notas)?,
            odometro,
            unidad_distancia: validar_unidad_distancia(self.unidad_distancia)?,
            importe_centimos: self.importe_centimos,
            moneda,
            cantidad_milesimas: self.cantidad_milesimas,
            unidad_cantidad,
            deposito_lleno: self.deposito_lleno,
        })
    }
}

/// Notas: texto libre de hasta 5000 caracteres. Admite saltos de línea y tabuladores (otros caracteres de control,
/// no).
pub(crate) fn notas(t: Option<String>) -> Result<Option<String>, ErrorApi> {
    const ERROR: &str = "las notas admiten hasta 5000 caracteres";
    let Some(t) = t.map(|t| t.trim().to_owned()).filter(|t| !t.is_empty()) else {
        return Ok(None);
    };
    if t.chars().count() > 5000 || t.chars().any(|c| c.is_control() && !matches!(c, '\n' | '\r' | '\t')) {
        return Err(ErrorApi::NoValida(ERROR));
    }
    Ok(Some(t))
}

/// Lee un registro si la cuenta `usuario_id` tiene algún permiso sobre su vehículo.
async fn leer(estado: &Estado, usuario_id: Uuid, id: Uuid) -> Result<Option<Registro>, ErrorApi> {
    Ok(sqlx::query_as::<_, Registro>(concat!(
        "SELECT ",
        columnas_registro!(),
        " FROM registros r JOIN vehiculos v ON v.id = r.vehiculo_id
         WHERE r.id = $2 AND (",
        sql_permiso!(),
        ") IS NOT NULL"
    ))
    .bind(usuario_id)
    .bind(id)
    .fetch_optional(&estado.pool)
    .await?)
}

pub async fn listar(
    State(estado): State<Estado>,
    sesion: Sesion,
    Path(vehiculo_id): Path<Uuid>,
) -> Result<Json<Vec<Registro>>, ErrorApi> {
    let registros = sqlx::query_as::<_, Registro>(concat!(
        "SELECT ",
        columnas_registro!(),
        " FROM registros r JOIN vehiculos v ON v.id = r.vehiculo_id
         WHERE v.id = $2 AND (",
        sql_permiso!(),
        ") IS NOT NULL
         ORDER BY r.fecha DESC, r.odometro DESC NULLS LAST, r.creado_en DESC, r.id"
    ))
    .bind(sesion.usuario_id)
    .bind(vehiculo_id)
    .fetch_all(&estado.pool)
    .await?;
    // Sin filas: o no tiene registros, o el vehículo no es tuyo (404, como si no existiera).
    if registros.is_empty()
        && crate::vehiculos::permiso_sobre(&estado.pool, sesion.usuario_id, vehiculo_id)
            .await?
            .is_none()
    {
        return Err(ErrorApi::NoEncontrado);
    }
    Ok(Json(registros))
}

pub async fn ver(
    State(estado): State<Estado>,
    sesion: Sesion,
    Path(id): Path<Uuid>,
) -> Result<Json<Registro>, ErrorApi> {
    leer(&estado, sesion.usuario_id, id)
        .await?
        .map(Json)
        .ok_or(ErrorApi::NoEncontrado)
}

pub async fn crear(
    State(estado): State<Estado>,
    sesion: Sesion,
    Path(vehiculo_id): Path<Uuid>,
    Json(datos): Json<DatosRegistro>,
) -> Result<(StatusCode, Json<Registro>), ErrorApi> {
    let id = datos.id.unwrap_or_else(Uuid::new_v4);
    let r = datos.validar()?;
    // El permiso va dentro del INSERT: si no puedes editar el vehículo, no se inserta nada.
    let creado = sqlx::query(concat!(
        "INSERT INTO registros (id, vehiculo_id, tipo, fecha, titulo, proveedor, notas, odometro, unidad_distancia,
                                importe_centimos, moneda, cantidad_milesimas, unidad_cantidad, deposito_lleno)
         SELECT $2, v.id, $4, $5, $6, $7, $8, $9, COALESCE($10, v.unidad_distancia),
                $11, CASE WHEN $11::bigint IS NULL THEN NULL
                          ELSE COALESCE($12, (SELECT u.moneda FROM usuarios u WHERE u.id = $1)) END,
                $13, $14, $15
         FROM vehiculos v
         WHERE v.id = $3 AND (",
        sql_permiso!(),
        ") IN ('propietario', 'edicion')
           AND NOT EXISTS (SELECT 1 FROM borrados b WHERE b.id = $2)
         ON CONFLICT (id) DO NOTHING"
    ))
    .bind(sesion.usuario_id)
    .bind(id)
    .bind(vehiculo_id)
    .bind(&r.tipo)
    .bind(r.fecha)
    .bind(&r.titulo)
    .bind(&r.proveedor)
    .bind(&r.notas)
    .bind(r.odometro)
    .bind(&r.unidad_distancia)
    .bind(r.importe_centimos)
    .bind(&r.moneda)
    .bind(r.cantidad_milesimas)
    .bind(&r.unidad_cantidad)
    .bind(r.deposito_lleno)
    .execute(&estado.pool)
    .await?
    .rows_affected()
        == 1;

    if creado {
        let registro = leer(&estado, sesion.usuario_id, id).await?.ok_or(ErrorApi::Interno)?;
        return Ok((StatusCode::CREATED, Json(registro)));
    }
    // No se insertó: o el id ya existe, o no puedes editar el vehículo.
    let existente: Option<Uuid> = sqlx::query_scalar("SELECT vehiculo_id FROM registros WHERE id = $1")
        .bind(id)
        .fetch_optional(&estado.pool)
        .await?;
    match existente {
        // Reintento de un registro de este vehículo que puedes editar: se devuelve tal cual, sin cambiarlo.
        Some(v) if v == vehiculo_id && puede_editar(&estado, sesion.usuario_id, v).await? => {
            let registro = leer(&estado, sesion.usuario_id, id).await?.ok_or(ErrorApi::Interno)?;
            Ok((StatusCode::OK, Json(registro)))
        }
        Some(_) if puede_editar(&estado, sesion.usuario_id, vehiculo_id).await? => {
            Err(ErrorApi::Conflicto("ese identificador ya está en uso"))
        }
        None if puede_editar(&estado, sesion.usuario_id, vehiculo_id).await? && fue_borrado(&estado, id).await? => {
            Err(YA_BORRADO)
        }
        _ => Err(sin_permiso(&estado, sesion.usuario_id, vehiculo_id, "solo puedes ver este vehículo").await),
    }
}

pub(crate) async fn puede_editar(estado: &Estado, usuario_id: Uuid, vehiculo_id: Uuid) -> Result<bool, ErrorApi> {
    use crate::vehiculos::Permiso;
    Ok(crate::vehiculos::permiso_sobre(&estado.pool, usuario_id, vehiculo_id)
        .await?
        .is_some_and(|p| p >= Permiso::Edicion))
}

pub async fn cambiar(
    State(estado): State<Estado>,
    sesion: Sesion,
    Path(id): Path<Uuid>,
    Json(datos): Json<DatosRegistro>,
) -> Result<Json<Registro>, ErrorApi> {
    if datos.id.is_some_and(|otro| otro != id) {
        return Err(ErrorApi::NoValida("el id del cuerpo no coincide con el de la ruta"));
    }
    let r = datos.validar()?;
    let cambiado = sqlx::query(concat!(
        "UPDATE registros r SET tipo = $3, fecha = $4, titulo = $5, proveedor = $6, notas = $7, odometro = $8,
                unidad_distancia = COALESCE($9, r.unidad_distancia),
                importe_centimos = $10,
                moneda = CASE WHEN $10::bigint IS NULL THEN NULL
                              ELSE COALESCE($11, r.moneda, (SELECT u.moneda FROM usuarios u WHERE u.id = $1)) END,
                cantidad_milesimas = $12, unidad_cantidad = $13, deposito_lleno = $14, actualizado_en = now()
         FROM vehiculos v
         WHERE r.id = $2 AND v.id = r.vehiculo_id AND (",
        sql_permiso!(),
        ") IN ('propietario', 'edicion')"
    ))
    .bind(sesion.usuario_id)
    .bind(id)
    .bind(&r.tipo)
    .bind(r.fecha)
    .bind(&r.titulo)
    .bind(&r.proveedor)
    .bind(&r.notas)
    .bind(r.odometro)
    .bind(&r.unidad_distancia)
    .bind(r.importe_centimos)
    .bind(&r.moneda)
    .bind(r.cantidad_milesimas)
    .bind(&r.unidad_cantidad)
    .bind(r.deposito_lleno)
    .execute(&estado.pool)
    .await?
    .rows_affected()
        == 1;
    if !cambiado {
        return Err(rechazo(&estado, sesion.usuario_id, id).await);
    }
    let registro = leer(&estado, sesion.usuario_id, id)
        .await?
        .ok_or(ErrorApi::NoEncontrado)?;
    Ok(Json(registro))
}

pub async fn borrar(
    State(estado): State<Estado>,
    sesion: Sesion,
    Path(id): Path<Uuid>,
) -> Result<StatusCode, ErrorApi> {
    let borrado = sqlx::query(concat!(
        "DELETE FROM registros r USING vehiculos v
         WHERE r.id = $2 AND v.id = r.vehiculo_id AND (",
        sql_permiso!(),
        ") IN ('propietario', 'edicion')"
    ))
    .bind(sesion.usuario_id)
    .bind(id)
    .execute(&estado.pool)
    .await?
    .rows_affected()
        == 1;
    if !borrado {
        return Err(rechazo(&estado, sesion.usuario_id, id).await);
    }
    Ok(StatusCode::NO_CONTENT)
}

/// Tras un cambio rechazado: 403 si puedes ver el registro, 404 si no existe o no es tuyo.
async fn rechazo(estado: &Estado, usuario_id: Uuid, id: Uuid) -> ErrorApi {
    let vehiculo: Result<Option<Uuid>, _> = sqlx::query_scalar("SELECT vehiculo_id FROM registros WHERE id = $1")
        .bind(id)
        .fetch_optional(&estado.pool)
        .await;
    match vehiculo {
        Ok(Some(v)) => sin_permiso(estado, usuario_id, v, "solo puedes ver este vehículo").await,
        Ok(None) => ErrorApi::NoEncontrado,
        Err(e) => e.into(),
    }
}
