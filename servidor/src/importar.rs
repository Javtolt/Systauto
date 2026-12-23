//! Traer de una vez el historial pasado de un vehículo (Excel, CSV o LubeLogger) y poder deshacerlo.
//!
//! El archivo lo lee la web en el navegador, donde la persona revisa cada fila; aquí solo llegan registros normales,
//! con las mismas comprobaciones que uno escrito a mano. Entra todo o nada.
//!
//! - `POST /api/vehiculos/{id}/importaciones`: importar. El `id` lo pone quien llama; repetir no duplica.
//! - `GET /api/vehiculos/{id}/importaciones`: las que se pueden deshacer, de la más nueva a la más vieja.
//! - `DELETE /api/importaciones/{id}`: deshacer: borra sus registros, también los que se hayan cambiado después.
//!
//! Las tres necesitan propietario o edición. En un vehículo ajeno, 404.

use axum::Json;
use axum::extract::{Path, State};
use axum::http::StatusCode;
use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};
use uuid::Uuid;

use crate::Estado;
use crate::auth::Sesion;
use crate::error::ErrorApi;
use crate::registros::{DatosRegistro, puede_editar};
use crate::vehiculos::{YA_BORRADO, fue_borrado, sin_permiso, sql_permiso, texto_opcional};

pub const MAX_REGISTROS: usize = 5000;
/// Tamaño máximo de la petición: de sobra para `MAX_REGISTROS` con notas normales.
pub const MAX_CUERPO: usize = 10 * 1024 * 1024;

const SOLO_VER: &str = "solo puedes ver este vehículo";

#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
pub struct DatosImportacion {
    pub id: Uuid,
    /// Nombre del archivo, para reconocer la importación.
    #[serde(default)]
    pub archivo: Option<String>,
    pub registros: Vec<DatosRegistro>,
}

#[derive(Serialize, sqlx::FromRow)]
pub struct Importacion {
    pub id: Uuid,
    pub vehiculo_id: Uuid,
    pub archivo: Option<String>,
    pub creada_en: DateTime<Utc>,
    /// Los que siguen existiendo.
    pub registros: i64,
    /// De ellos, los que alguien ha cambiado después de importarlos.
    pub cambiados: i64,
}

macro_rules! sql_importacion {
    () => {
        "SELECT i.id, i.vehiculo_id, i.archivo, i.creada_en, count(r.id) AS registros,
                count(r.id) FILTER (WHERE r.actualizado_en > r.creado_en) AS cambiados
         FROM importaciones i LEFT JOIN registros r ON r.importacion_id = i.id"
    };
}

pub async fn crear(
    State(estado): State<Estado>,
    sesion: Sesion,
    Path(vehiculo_id): Path<Uuid>,
    Json(datos): Json<DatosImportacion>,
) -> Result<(StatusCode, Json<Importacion>), ErrorApi> {
    if datos.registros.is_empty() {
        return Err(ErrorApi::NoValida("no hay nada que importar"));
    }
    if datos.registros.len() > MAX_REGISTROS {
        return Err(ErrorApi::NoValida("demasiadas filas: como mucho 5000 por importación"));
    }
    if datos.registros.iter().any(|r| r.id.is_some()) {
        return Err(ErrorApi::NoValida("los registros de una importación no llevan id"));
    }
    let archivo = texto_opcional(datos.archivo, 200, "el nombre del archivo admite hasta 200 caracteres")?;
    let validos = datos
        .registros
        .into_iter()
        .map(DatosRegistro::validar)
        .collect::<Result<Vec<_>, _>>()?;

    let mut tx = estado.pool.begin().await?;
    // El permiso va dentro del INSERT, como en un registro suelto.
    let creada = sqlx::query(concat!(
        "INSERT INTO importaciones (id, vehiculo_id, archivo)
         SELECT $2, v.id, $4 FROM vehiculos v
         WHERE v.id = $3 AND (",
        sql_permiso!(),
        ") IN ('propietario', 'edicion')
           AND NOT EXISTS (SELECT 1 FROM borrados b WHERE b.id = $2)
         ON CONFLICT (id) DO NOTHING"
    ))
    .bind(sesion.usuario_id)
    .bind(datos.id)
    .bind(vehiculo_id)
    .bind(&archivo)
    .execute(&mut *tx)
    .await?
    .rows_affected()
        == 1;
    if !creada {
        drop(tx);
        return repetida(&estado, sesion.usuario_id, vehiculo_id, datos.id).await;
    }

    // Si se estaba deshaciendo a la vez, el INSERT esperó a que terminara y su propia consulta aún no veía la lápida.
    // Esta sentencia ya la ve: READ COMMITTED mira la base de nuevo en cada una.
    let borrada: bool = sqlx::query_scalar("SELECT EXISTS (SELECT 1 FROM borrados WHERE id = $1)")
        .bind(datos.id)
        .fetch_one(&mut *tx)
        .await?;
    if borrada {
        return Err(YA_BORRADO);
    }

    // Una sola sentencia para todas las filas: cada columna viaja como un array.
    macro_rules! columna {
        ($campo:ident) => {
            validos.iter().map(|r| r.$campo.clone()).collect::<Vec<_>>()
        };
    }
    sqlx::query(
        "INSERT INTO registros (id, vehiculo_id, importacion_id, tipo, fecha, titulo, proveedor, notas, odometro,
                                unidad_distancia, importe_centimos, moneda, cantidad_milesimas, unidad_cantidad,
                                deposito_lleno)
         SELECT gen_random_uuid(), v.id, $3, f.tipo, f.fecha, f.titulo, f.proveedor, f.notas, f.odometro,
                COALESCE(f.unidad_distancia, v.unidad_distancia), f.importe,
                CASE WHEN f.importe IS NOT NULL THEN COALESCE(f.moneda, u.moneda) END,
                f.cantidad, f.unidad_cantidad, f.lleno
         FROM UNNEST($4::text[], $5::date[], $6::text[], $7::text[], $8::text[], $9::bigint[], $10::text[],
                     $11::bigint[], $12::text[], $13::bigint[], $14::text[], $15::bool[])
              AS f (tipo, fecha, titulo, proveedor, notas, odometro, unidad_distancia, importe, moneda, cantidad,
                    unidad_cantidad, lleno)
         JOIN vehiculos v ON v.id = $2
         JOIN usuarios u ON u.id = $1",
    )
    .bind(sesion.usuario_id)
    .bind(vehiculo_id)
    .bind(datos.id)
    .bind(columna!(tipo))
    .bind(columna!(fecha))
    .bind(columna!(titulo))
    .bind(columna!(proveedor))
    .bind(columna!(notas))
    .bind(columna!(odometro))
    .bind(columna!(unidad_distancia))
    .bind(columna!(importe_centimos))
    .bind(columna!(moneda))
    .bind(columna!(cantidad_milesimas))
    .bind(columna!(unidad_cantidad))
    .bind(columna!(deposito_lleno))
    .execute(&mut *tx)
    .await?;
    let importacion = leer(&mut tx, datos.id).await?;
    tx.commit().await?;
    Ok((StatusCode::CREATED, Json(importacion)))
}

/// Quien llama ya ha comprobado el permiso.
async fn leer(conexion: &mut sqlx::PgConnection, id: Uuid) -> Result<Importacion, ErrorApi> {
    sqlx::query_as::<_, Importacion>(concat!(sql_importacion!(), " WHERE i.id = $1 GROUP BY i.id"))
        .bind(id)
        .fetch_optional(conexion)
        .await?
        .ok_or(ErrorApi::NoEncontrado)
}

/// No se insertó: es un reintento, el id está cogido, ya se deshizo o no hay permiso.
async fn repetida(
    estado: &Estado,
    usuario_id: Uuid,
    vehiculo_id: Uuid,
    id: Uuid,
) -> Result<(StatusCode, Json<Importacion>), ErrorApi> {
    if !puede_editar(estado, usuario_id, vehiculo_id).await? {
        return Err(sin_permiso(estado, usuario_id, vehiculo_id, SOLO_VER).await);
    }
    let suya: Option<Uuid> = sqlx::query_scalar("SELECT vehiculo_id FROM importaciones WHERE id = $1")
        .bind(id)
        .fetch_optional(&estado.pool)
        .await?;
    match suya {
        Some(v) if v == vehiculo_id => {
            let mut conexion = estado.pool.acquire().await?;
            Ok((StatusCode::OK, Json(leer(&mut conexion, id).await?)))
        }
        None if fue_borrado(estado, id).await? => Err(YA_BORRADO),
        _ => Err(ErrorApi::Conflicto("ese identificador ya está en uso")),
    }
}

pub async fn listar(
    State(estado): State<Estado>,
    sesion: Sesion,
    Path(vehiculo_id): Path<Uuid>,
) -> Result<Json<Vec<Importacion>>, ErrorApi> {
    if !puede_editar(&estado, sesion.usuario_id, vehiculo_id).await? {
        return Err(sin_permiso(&estado, sesion.usuario_id, vehiculo_id, SOLO_VER).await);
    }
    let importaciones = sqlx::query_as::<_, Importacion>(concat!(
        sql_importacion!(),
        " JOIN vehiculos v ON v.id = i.vehiculo_id
         WHERE i.vehiculo_id = $2 AND (",
        sql_permiso!(),
        ") IN ('propietario', 'edicion')
         GROUP BY i.id HAVING count(r.id) > 0
         ORDER BY i.creada_en DESC, i.id"
    ))
    .bind(sesion.usuario_id)
    .bind(vehiculo_id)
    .fetch_all(&estado.pool)
    .await?;
    Ok(Json(importaciones))
}

pub async fn deshacer(
    State(estado): State<Estado>,
    sesion: Sesion,
    Path(id): Path<Uuid>,
) -> Result<StatusCode, ErrorApi> {
    // Sus registros se van con ella (ON DELETE CASCADE).
    let borrada = sqlx::query(concat!(
        "DELETE FROM importaciones i USING vehiculos v
         WHERE i.id = $2 AND v.id = i.vehiculo_id AND (",
        sql_permiso!(),
        ") IN ('propietario', 'edicion')"
    ))
    .bind(sesion.usuario_id)
    .bind(id)
    .execute(&estado.pool)
    .await?
    .rows_affected()
        == 1;
    if borrada {
        return Ok(StatusCode::NO_CONTENT);
    }
    let vehiculo: Option<Uuid> = sqlx::query_scalar("SELECT vehiculo_id FROM importaciones WHERE id = $1")
        .bind(id)
        .fetch_optional(&estado.pool)
        .await?;
    Err(match vehiculo {
        Some(v) => sin_permiso(&estado, sesion.usuario_id, v, SOLO_VER).await,
        None => ErrorApi::NoEncontrado,
    })
}
