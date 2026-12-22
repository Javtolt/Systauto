//! Avisos: lo que le toca a un vehículo por fecha, por distancia o lo que llegue antes (aceite cada 15.000 km o un
//! año; ITV; seguro; impuesto de circulación).
//!
//! Permisos: los de su vehículo, comprobados dentro de cada consulta con `sql_permiso!`. Ver necesita cualquier
//! permiso; crear, cambiar, marcar como hecho y borrar, propietario o edición. Uno ajeno responde 404.
//!
//! - `GET /api/avisos`: los de todos tus vehículos, primero los vencidos.
//! - `GET /api/vehiculos/{id}/avisos` y `POST /api/vehiculos/{id}/avisos` (admite `id` del móvil).
//! - `GET /api/avisos/{id}`, `PUT /api/avisos/{id}`, `DELETE /api/avisos/{id}`.
//! - `POST /api/avisos/{id}/hecho`: apunta que se ha hecho y calcula el siguiente con `cada_meses` y
//!   `cada_distancia`. Un aviso sin repetición no se marca: se cambia su fecha o se borra.
//!
//! Cada respuesta lleva `estado` (`vencido`, `pronto` o `al_dia`) y `odometro_actual` (la lectura más alta de sus
//! registros, pasada a la unidad del aviso). «Hoy» es la fecha local de quien pregunta: el cliente la manda en
//! `?hoy=AAAA-MM-DD`; si no, se usa la fecha UTC del servidor.

use std::cmp::Ordering;

use axum::Json;
use axum::extract::{Path, Query, State};
use axum::http::StatusCode;
use chrono::{DateTime, Days, NaiveDate, Utc};
use serde::{Deserialize, Serialize};
use uuid::Uuid;

use crate::Estado;
use crate::auth::Sesion;
use crate::error::ErrorApi;
use crate::registros::{
    ODOMETRO_MAX, de_la_lista, notas, puede_editar, validar_fecha, validar_odometro, validar_unidad_distancia,
};
use crate::vehiculos::{YA_BORRADO, fue_borrado, sin_permiso, sql_permiso, texto_opcional};

const TIPOS: &[&str] = &["mantenimiento", "itv", "seguro", "impuesto", "otro"];
const CADA_DISTANCIA_MAX: i64 = 1_000_000;
// El tope de `km_del_aviso!` en `hecho` va escrito en el SQL.
const _: () = assert!(ODOMETRO_MAX - CADA_DISTANCIA_MAX == 9_000_000);

/// Columnas de `FilaAviso` (tabla con alias `a`). La lectura actual sale de los registros del vehículo (pasando
/// millas a km o al revés, en decimal exacto) y de la última vez que se marcó como hecho.
macro_rules! columnas_aviso {
    () => {
        "a.id, a.vehiculo_id, a.tipo, a.titulo, a.notas, a.proxima_fecha, a.proximo_odometro, a.cada_meses,
         a.cada_distancia, a.unidad_distancia, a.antelacion_dias, a.antelacion_distancia, a.ultima_fecha,
         a.ultimo_odometro, a.creado_en, a.actualizado_en,
         GREATEST(a.ultimo_odometro,
                  (SELECT floor(max(CASE WHEN r.unidad_distancia = a.unidad_distancia THEN r.odometro::numeric
                                         WHEN r.unidad_distancia = 'mi' THEN r.odometro * 1.609344
                                         ELSE r.odometro / 1.609344 END))::bigint
                   FROM registros r WHERE r.vehiculo_id = a.vehiculo_id AND r.odometro IS NOT NULL)
         ) AS odometro_actual"
    };
}

#[derive(sqlx::FromRow)]
struct FilaAviso {
    id: Uuid,
    vehiculo_id: Uuid,
    tipo: String,
    titulo: String,
    notas: Option<String>,
    proxima_fecha: Option<NaiveDate>,
    proximo_odometro: Option<i64>,
    cada_meses: Option<i16>,
    cada_distancia: Option<i64>,
    unidad_distancia: String,
    antelacion_dias: i16,
    antelacion_distancia: i64,
    ultima_fecha: Option<NaiveDate>,
    ultimo_odometro: Option<i64>,
    creado_en: DateTime<Utc>,
    actualizado_en: DateTime<Utc>,
    odometro_actual: Option<i64>,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, PartialOrd, Ord, Serialize)]
#[serde(rename_all = "snake_case")]
pub enum EstadoAviso {
    Vencido,
    Pronto,
    AlDia,
}

#[derive(Serialize)]
pub struct Aviso {
    pub id: Uuid,
    pub vehiculo_id: Uuid,
    pub tipo: String,
    pub titulo: String,
    pub notas: Option<String>,
    pub proxima_fecha: Option<NaiveDate>,
    pub proximo_odometro: Option<i64>,
    pub cada_meses: Option<i16>,
    pub cada_distancia: Option<i64>,
    pub unidad_distancia: String,
    pub antelacion_dias: i16,
    pub antelacion_distancia: i64,
    pub ultima_fecha: Option<NaiveDate>,
    pub ultimo_odometro: Option<i64>,
    pub odometro_actual: Option<i64>,
    pub estado: EstadoAviso,
    pub creado_en: DateTime<Utc>,
    pub actualizado_en: DateTime<Utc>,
}

/// Situación de un aviso. Por fecha: vencido al día siguiente de `proxima_fecha` (la ITV o el seguro valen hasta ese
/// día incluido) y pronto desde `antelacion_dias` antes. Por distancia: vencido al llegar a `proximo_odometro` y
/// pronto desde `antelacion_distancia` antes. Con las dos, manda la peor (lo que llegue antes).
pub fn calcular_estado(
    hoy: NaiveDate,
    proxima_fecha: Option<NaiveDate>,
    antelacion_dias: i16,
    proximo_odometro: Option<i64>,
    antelacion_distancia: i64,
    odometro_actual: Option<i64>,
) -> EstadoAviso {
    let por_fecha = proxima_fecha.map(|f| {
        let aviso = f
            .checked_sub_days(Days::new(u64::try_from(antelacion_dias).unwrap_or(0)))
            .unwrap_or(f);
        if hoy > f {
            EstadoAviso::Vencido
        } else if hoy >= aviso {
            EstadoAviso::Pronto
        } else {
            EstadoAviso::AlDia
        }
    });
    let por_distancia = match (proximo_odometro, odometro_actual) {
        (Some(objetivo), Some(actual)) if actual >= objetivo => Some(EstadoAviso::Vencido),
        (Some(objetivo), Some(actual)) if actual >= objetivo.saturating_sub(antelacion_distancia) => {
            Some(EstadoAviso::Pronto)
        }
        _ => None,
    };
    por_fecha
        .into_iter()
        .chain(por_distancia)
        .min()
        .unwrap_or(EstadoAviso::AlDia)
}

impl FilaAviso {
    fn con_estado(self, hoy: NaiveDate) -> Aviso {
        let estado = calcular_estado(
            hoy,
            self.proxima_fecha,
            self.antelacion_dias,
            self.proximo_odometro,
            self.antelacion_distancia,
            self.odometro_actual,
        );
        Aviso {
            id: self.id,
            vehiculo_id: self.vehiculo_id,
            tipo: self.tipo,
            titulo: self.titulo,
            notas: self.notas,
            proxima_fecha: self.proxima_fecha,
            proximo_odometro: self.proximo_odometro,
            cada_meses: self.cada_meses,
            cada_distancia: self.cada_distancia,
            unidad_distancia: self.unidad_distancia,
            antelacion_dias: self.antelacion_dias,
            antelacion_distancia: self.antelacion_distancia,
            ultima_fecha: self.ultima_fecha,
            ultimo_odometro: self.ultimo_odometro,
            odometro_actual: self.odometro_actual,
            estado,
            creado_en: self.creado_en,
            actualizado_en: self.actualizado_en,
        }
    }
}

/// `?hoy=AAAA-MM-DD`: la fecha local de quien pregunta.
#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Hoy {
    #[serde(default)]
    hoy: Option<NaiveDate>,
}

impl Hoy {
    fn fecha(&self) -> NaiveDate {
        self.hoy.unwrap_or_else(|| Utc::now().date_naive())
    }
}

/// Primero lo vencido, luego lo próximo; dentro de cada grupo, por fecha y por distancia.
fn ordenar(avisos: &mut [Aviso]) {
    avisos.sort_by(|a, b| {
        a.estado
            .cmp(&b.estado)
            .then_with(|| match (a.proxima_fecha, b.proxima_fecha) {
                (Some(x), Some(y)) => x.cmp(&y),
                (Some(_), None) => Ordering::Less,
                (None, Some(_)) => Ordering::Greater,
                (None, None) => Ordering::Equal,
            })
            .then_with(|| a.titulo.cmp(&b.titulo))
            .then_with(|| a.id.cmp(&b.id))
    });
}

#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
pub struct DatosAviso {
    #[serde(default)]
    pub id: Option<Uuid>,
    pub tipo: String,
    pub titulo: String,
    #[serde(default)]
    pub notas: Option<String>,
    #[serde(default)]
    pub proxima_fecha: Option<NaiveDate>,
    #[serde(default)]
    pub proximo_odometro: Option<i64>,
    #[serde(default)]
    pub cada_meses: Option<i16>,
    #[serde(default)]
    pub cada_distancia: Option<i64>,
    #[serde(default)]
    pub unidad_distancia: Option<String>,
    #[serde(default)]
    pub antelacion_dias: Option<i16>,
    #[serde(default)]
    pub antelacion_distancia: Option<i64>,
}

struct AvisoValido {
    tipo: String,
    titulo: String,
    notas: Option<String>,
    proxima_fecha: Option<NaiveDate>,
    proximo_odometro: Option<i64>,
    cada_meses: Option<i16>,
    cada_distancia: Option<i64>,
    unidad_distancia: Option<String>,
    antelacion_dias: i16,
    antelacion_distancia: i64,
}

impl DatosAviso {
    fn validar(self) -> Result<AvisoValido, ErrorApi> {
        let proxima_fecha = self.proxima_fecha.map(validar_fecha).transpose()?;
        let proximo_odometro = validar_odometro(self.proximo_odometro, ODOMETRO_MAX)?;
        if proxima_fecha.is_none() && proximo_odometro.is_none() {
            return Err(ErrorApi::NoValida(
                "falta cuándo toca: una fecha, un cuentakilómetros o los dos",
            ));
        }
        if self.cada_meses.is_some_and(|m| !(1..=240).contains(&m)) {
            return Err(ErrorApi::NoValida("cada_meses va de 1 a 240"));
        }
        if self.cada_meses.is_some() && proxima_fecha.is_none() {
            return Err(ErrorApi::NoValida("para repetir por meses hace falta la próxima fecha"));
        }
        if self
            .cada_distancia
            .is_some_and(|d| !(1..=CADA_DISTANCIA_MAX).contains(&d))
        {
            return Err(ErrorApi::NoValida("cada_distancia va de 1 a 1.000.000"));
        }
        if self.cada_distancia.is_some() && proximo_odometro.is_none() {
            return Err(ErrorApi::NoValida(
                "para repetir por distancia hace falta el próximo cuentakilómetros",
            ));
        }
        let antelacion_dias = self.antelacion_dias.unwrap_or(30);
        if !(0..=365).contains(&antelacion_dias) {
            return Err(ErrorApi::NoValida("antelacion_dias va de 0 a 365"));
        }
        let antelacion_distancia = self.antelacion_distancia.unwrap_or(1000);
        if !(0..=100_000).contains(&antelacion_distancia) {
            return Err(ErrorApi::NoValida("antelacion_distancia va de 0 a 100.000"));
        }
        Ok(AvisoValido {
            tipo: de_la_lista(self.tipo, TIPOS, "tipo de aviso no válido")?,
            titulo: texto_opcional(Some(self.titulo), 200, "el título admite hasta 200 caracteres")?
                .ok_or(ErrorApi::NoValida("falta el título"))?,
            notas: notas(self.notas)?,
            proxima_fecha,
            proximo_odometro,
            cada_meses: self.cada_meses,
            cada_distancia: self.cada_distancia,
            unidad_distancia: validar_unidad_distancia(self.unidad_distancia)?,
            antelacion_dias,
            antelacion_distancia,
        })
    }
}

async fn leer(estado: &Estado, usuario_id: Uuid, id: Uuid) -> Result<Option<FilaAviso>, ErrorApi> {
    Ok(sqlx::query_as::<_, FilaAviso>(concat!(
        "SELECT ",
        columnas_aviso!(),
        " FROM avisos a JOIN vehiculos v ON v.id = a.vehiculo_id
         WHERE a.id = $2 AND (",
        sql_permiso!(),
        ") IS NOT NULL"
    ))
    .bind(usuario_id)
    .bind(id)
    .fetch_optional(&estado.pool)
    .await?)
}

pub async fn listar_todos(
    State(estado): State<Estado>,
    sesion: Sesion,
    Query(hoy): Query<Hoy>,
) -> Result<Json<Vec<Aviso>>, ErrorApi> {
    let filas = sqlx::query_as::<_, FilaAviso>(concat!(
        "SELECT ",
        columnas_aviso!(),
        " FROM avisos a JOIN vehiculos v ON v.id = a.vehiculo_id
         WHERE (",
        sql_permiso!(),
        ") IS NOT NULL"
    ))
    .bind(sesion.usuario_id)
    .fetch_all(&estado.pool)
    .await?;
    let hoy = hoy.fecha();
    let mut avisos: Vec<Aviso> = filas.into_iter().map(|f| f.con_estado(hoy)).collect();
    ordenar(&mut avisos);
    Ok(Json(avisos))
}

pub async fn listar(
    State(estado): State<Estado>,
    sesion: Sesion,
    Path(vehiculo_id): Path<Uuid>,
    Query(hoy): Query<Hoy>,
) -> Result<Json<Vec<Aviso>>, ErrorApi> {
    let filas = sqlx::query_as::<_, FilaAviso>(concat!(
        "SELECT ",
        columnas_aviso!(),
        " FROM avisos a JOIN vehiculos v ON v.id = a.vehiculo_id
         WHERE v.id = $2 AND (",
        sql_permiso!(),
        ") IS NOT NULL"
    ))
    .bind(sesion.usuario_id)
    .bind(vehiculo_id)
    .fetch_all(&estado.pool)
    .await?;
    if filas.is_empty()
        && crate::vehiculos::permiso_sobre(&estado.pool, sesion.usuario_id, vehiculo_id)
            .await?
            .is_none()
    {
        return Err(ErrorApi::NoEncontrado);
    }
    let hoy = hoy.fecha();
    let mut avisos: Vec<Aviso> = filas.into_iter().map(|f| f.con_estado(hoy)).collect();
    ordenar(&mut avisos);
    Ok(Json(avisos))
}

pub async fn ver(
    State(estado): State<Estado>,
    sesion: Sesion,
    Path(id): Path<Uuid>,
    Query(hoy): Query<Hoy>,
) -> Result<Json<Aviso>, ErrorApi> {
    leer(&estado, sesion.usuario_id, id)
        .await?
        .map(|f| Json(f.con_estado(hoy.fecha())))
        .ok_or(ErrorApi::NoEncontrado)
}

pub async fn crear(
    State(estado): State<Estado>,
    sesion: Sesion,
    Path(vehiculo_id): Path<Uuid>,
    Query(hoy): Query<Hoy>,
    Json(datos): Json<DatosAviso>,
) -> Result<(StatusCode, Json<Aviso>), ErrorApi> {
    let id = datos.id.unwrap_or_else(Uuid::new_v4);
    let a = datos.validar()?;
    let creado = sqlx::query(concat!(
        "INSERT INTO avisos (id, vehiculo_id, tipo, titulo, notas, proxima_fecha, proximo_odometro, cada_meses,
                             cada_distancia, unidad_distancia, antelacion_dias, antelacion_distancia)
         SELECT $2, v.id, $4, $5, $6, $7, $8, $9, $10, COALESCE($11, v.unidad_distancia), $12, $13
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
    .bind(&a.tipo)
    .bind(&a.titulo)
    .bind(&a.notas)
    .bind(a.proxima_fecha)
    .bind(a.proximo_odometro)
    .bind(a.cada_meses)
    .bind(a.cada_distancia)
    .bind(&a.unidad_distancia)
    .bind(a.antelacion_dias)
    .bind(a.antelacion_distancia)
    .execute(&estado.pool)
    .await?
    .rows_affected()
        == 1;

    if creado {
        let aviso = leer(&estado, sesion.usuario_id, id).await?.ok_or(ErrorApi::Interno)?;
        return Ok((StatusCode::CREATED, Json(aviso.con_estado(hoy.fecha()))));
    }
    let existente: Option<Uuid> = sqlx::query_scalar("SELECT vehiculo_id FROM avisos WHERE id = $1")
        .bind(id)
        .fetch_optional(&estado.pool)
        .await?;
    match existente {
        Some(v) if v == vehiculo_id && puede_editar(&estado, sesion.usuario_id, v).await? => {
            let aviso = leer(&estado, sesion.usuario_id, id).await?.ok_or(ErrorApi::Interno)?;
            Ok((StatusCode::OK, Json(aviso.con_estado(hoy.fecha()))))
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

pub async fn cambiar(
    State(estado): State<Estado>,
    sesion: Sesion,
    Path(id): Path<Uuid>,
    Query(hoy): Query<Hoy>,
    Json(datos): Json<DatosAviso>,
) -> Result<Json<Aviso>, ErrorApi> {
    if datos.id.is_some_and(|otro| otro != id) {
        return Err(ErrorApi::NoValida("el id del cuerpo no coincide con el de la ruta"));
    }
    let a = datos.validar()?;
    // Lo de la última vez que se hizo (`ultima_*`) solo lo cambia «hecho»; si cambia la unidad, la última lectura se
    // pasa a la nueva (en `SET`, `a.*` son los valores de antes del cambio).
    let cambiado = sqlx::query(concat!(
        "UPDATE avisos a SET tipo = $3, titulo = $4, notas = $5, proxima_fecha = $6, proximo_odometro = $7,
                cada_meses = $8, cada_distancia = $9, unidad_distancia = COALESCE($10, a.unidad_distancia),
                ultimo_odometro = CASE
                    WHEN a.ultimo_odometro IS NULL OR COALESCE($10, a.unidad_distancia) = a.unidad_distancia
                        THEN a.ultimo_odometro
                    WHEN a.unidad_distancia = 'km' THEN round(a.ultimo_odometro / 1.609344)::bigint
                    ELSE LEAST(round(a.ultimo_odometro * 1.609344), 10000000)::bigint END,
                antelacion_dias = $11, antelacion_distancia = $12, actualizado_en = now()
         FROM vehiculos v
         WHERE a.id = $2 AND v.id = a.vehiculo_id AND (",
        sql_permiso!(),
        ") IN ('propietario', 'edicion')"
    ))
    .bind(sesion.usuario_id)
    .bind(id)
    .bind(&a.tipo)
    .bind(&a.titulo)
    .bind(&a.notas)
    .bind(a.proxima_fecha)
    .bind(a.proximo_odometro)
    .bind(a.cada_meses)
    .bind(a.cada_distancia)
    .bind(&a.unidad_distancia)
    .bind(a.antelacion_dias)
    .bind(a.antelacion_distancia)
    .execute(&estado.pool)
    .await?
    .rows_affected()
        == 1;
    if !cambiado {
        return Err(rechazo(&estado, sesion.usuario_id, id).await);
    }
    let aviso = leer(&estado, sesion.usuario_id, id)
        .await?
        .ok_or(ErrorApi::NoEncontrado)?;
    Ok(Json(aviso.con_estado(hoy.fecha())))
}

/// Cuándo se hizo. `odometro`, en la unidad del aviso; obligatorio si el aviso se repite por distancia.
#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Hecho {
    pub fecha: NaiveDate,
    #[serde(default)]
    pub odometro: Option<i64>,
    /// Unidad en que va `odometro`. Si es otra que la del aviso (alguien la cambió antes de que el móvil
    /// sincronizara), se pasa a la del aviso. Sin ella, se entiende la del aviso.
    #[serde(default)]
    pub unidad_distancia: Option<String>,
}

pub async fn hecho(
    State(estado): State<Estado>,
    sesion: Sesion,
    Path(id): Path<Uuid>,
    Query(hoy): Query<Hoy>,
    Json(datos): Json<Hecho>,
) -> Result<Json<Aviso>, ErrorApi> {
    let fecha = validar_fecha(datos.fecha)?;
    // Con margen para sumar `cada_distancia` sin pasarse del máximo.
    let odometro = validar_odometro(datos.odometro, ODOMETRO_MAX - CADA_DISTANCIA_MAX)?;
    let unidad = validar_unidad_distancia(datos.unidad_distancia)?;
    // El cuentakilómetros en la unidad del aviso (con el mismo tope), redondeando hacia abajo como la lectura actual
    // y como las apps, para que lo que calcula el móvil sin conexión sea lo mismo que guarda el servidor.
    macro_rules! km_del_aviso {
        () => {
            concat!(
                "(CASE WHEN $4::bigint IS NULL OR $5::text IS NULL OR $5 = a.unidad_distancia THEN $4::bigint
                       WHEN a.unidad_distancia = 'km' THEN LEAST(floor($4 * 1.609344), ",
                "9000000",
                ")::bigint
                       ELSE floor($4 / 1.609344)::bigint END)"
            )
        };
    }
    // Todo en una sola sentencia: permiso, que se repita y el cálculo del siguiente.
    let cambiado = sqlx::query(concat!(
        "UPDATE avisos a SET ultima_fecha = $3, ultimo_odometro = ",
        km_del_aviso!(),
        ",
                proxima_fecha = CASE WHEN a.cada_meses IS NULL THEN NULL
                                     ELSE ($3::date + make_interval(months => a.cada_meses))::date END,
                proximo_odometro = CASE WHEN a.cada_distancia IS NULL THEN NULL
                                        ELSE ",
        km_del_aviso!(),
        " + a.cada_distancia END,
                actualizado_en = now()
         FROM vehiculos v
         WHERE a.id = $2 AND v.id = a.vehiculo_id AND (",
        sql_permiso!(),
        ") IN ('propietario', 'edicion')
           AND (a.cada_meses IS NOT NULL OR a.cada_distancia IS NOT NULL)
           AND (a.cada_distancia IS NULL OR $4::bigint IS NOT NULL)"
    ))
    .bind(sesion.usuario_id)
    .bind(id)
    .bind(fecha)
    .bind(odometro)
    .bind(unidad)
    .execute(&estado.pool)
    .await?
    .rows_affected()
        == 1;
    if !cambiado {
        // Por qué no: primero el permiso (sin revelar nada de lo ajeno), luego lo que falta.
        let Some(fila) = leer(&estado, sesion.usuario_id, id).await? else {
            return Err(ErrorApi::NoEncontrado);
        };
        if !puede_editar(&estado, sesion.usuario_id, fila.vehiculo_id).await? {
            return Err(ErrorApi::Prohibido("solo puedes ver este vehículo"));
        }
        if fila.cada_meses.is_none() && fila.cada_distancia.is_none() {
            return Err(ErrorApi::NoValida(
                "este aviso no se repite: cambia su próxima fecha o bórralo",
            ));
        }
        return Err(ErrorApi::NoValida(
            "falta el cuentakilómetros: este aviso se repite por distancia",
        ));
    }
    let aviso = leer(&estado, sesion.usuario_id, id)
        .await?
        .ok_or(ErrorApi::NoEncontrado)?;
    Ok(Json(aviso.con_estado(hoy.fecha())))
}

pub async fn borrar(
    State(estado): State<Estado>,
    sesion: Sesion,
    Path(id): Path<Uuid>,
) -> Result<StatusCode, ErrorApi> {
    let borrado = sqlx::query(concat!(
        "DELETE FROM avisos a USING vehiculos v
         WHERE a.id = $2 AND v.id = a.vehiculo_id AND (",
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

/// Tras un cambio rechazado: 403 si puedes ver el aviso, 404 si no existe o no es tuyo.
async fn rechazo(estado: &Estado, usuario_id: Uuid, id: Uuid) -> ErrorApi {
    let vehiculo: Result<Option<Uuid>, _> = sqlx::query_scalar("SELECT vehiculo_id FROM avisos WHERE id = $1")
        .bind(id)
        .fetch_optional(&estado.pool)
        .await;
    match vehiculo {
        Ok(Some(v)) => sin_permiso(estado, usuario_id, v, "solo puedes ver este vehículo").await,
        Ok(None) => ErrorApi::NoEncontrado,
        Err(e) => e.into(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn dia(t: &str) -> NaiveDate {
        NaiveDate::parse_from_str(t, "%Y-%m-%d").unwrap()
    }

    #[test]
    fn por_fecha_vence_el_dia_siguiente() {
        let f = Some(dia("2027-03-10"));
        assert_eq!(
            calcular_estado(dia("2027-01-01"), f, 30, None, 1000, None),
            EstadoAviso::AlDia
        );
        assert_eq!(
            calcular_estado(dia("2027-02-08"), f, 30, None, 1000, None),
            EstadoAviso::Pronto
        );
        assert_eq!(
            calcular_estado(dia("2027-03-10"), f, 30, None, 1000, None),
            EstadoAviso::Pronto
        );
        assert_eq!(
            calcular_estado(dia("2027-03-11"), f, 30, None, 1000, None),
            EstadoAviso::Vencido
        );
    }

    #[test]
    fn por_distancia_vence_al_llegar() {
        let hoy = dia("2027-01-01");
        let p = Some(15_000);
        assert_eq!(calcular_estado(hoy, None, 30, p, 1000, None), EstadoAviso::AlDia);
        assert_eq!(
            calcular_estado(hoy, None, 30, p, 1000, Some(13_999)),
            EstadoAviso::AlDia
        );
        assert_eq!(
            calcular_estado(hoy, None, 30, p, 1000, Some(14_000)),
            EstadoAviso::Pronto
        );
        assert_eq!(
            calcular_estado(hoy, None, 30, p, 1000, Some(15_000)),
            EstadoAviso::Vencido
        );
    }

    #[test]
    fn manda_lo_que_llegue_antes() {
        let hoy = dia("2027-01-01");
        // Fecha lejana, pero ya se pasó de km.
        let e = calcular_estado(hoy, Some(dia("2028-01-01")), 30, Some(15_000), 1000, Some(15_100));
        assert_eq!(e, EstadoAviso::Vencido);
        // Km lejanos, pero la fecha está cerca.
        let e = calcular_estado(hoy, Some(dia("2027-01-15")), 30, Some(15_000), 1000, Some(2_000));
        assert_eq!(e, EstadoAviso::Pronto);
    }
}
