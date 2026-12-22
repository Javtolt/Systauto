//! Consumo de un vehículo, calculado a partir de sus repostajes.
//!
//! - `GET /api/vehiculos/{id}/consumo`: los tramos entre dos llenados y la media. Ver necesita cualquier permiso
//!   sobre el vehículo; un vehículo ajeno responde 404.
//!
//! Método «de lleno a lleno», el único exacto con lo que ve el conductor: un tramo empieza en un repostaje con el
//! depósito lleno y termina en el siguiente lleno. El combustible del tramo es lo que entró en los repostajes
//! posteriores al primero (los parciales del medio y el lleno final); la distancia, la diferencia de
//! cuentakilómetros. Si falta un dato que hace falta (cuánto entró, si se llenó, los km de un lleno), el tramo se
//! corta: es mejor no dar consumo que dar uno falso.
//!
//! El resultado va siempre en unidades métricas (`l/100 km` o `kWh/100 km`); la conversión a mpg es de la
//! pantalla. Son medidas, no dinero: aquí sí se usa coma flotante.

use axum::Json;
use axum::extract::{Path, State};
use chrono::NaiveDate;
use serde::Serialize;
use uuid::Uuid;

use crate::Estado;
use crate::auth::Sesion;
use crate::error::ErrorApi;
use crate::vehiculos::sql_permiso;

const LITROS_POR_GALON_US: f64 = 3.785_411_784;
const LITROS_POR_GALON_UK: f64 = 4.546_09;

/// Lo que hace falta de cada repostaje para el cálculo.
#[derive(Clone, Debug, sqlx::FromRow)]
pub struct Repostaje {
    pub id: Uuid,
    pub fecha: NaiveDate,
    pub odometro: Option<i64>,
    pub unidad_distancia: String,
    pub cantidad_milesimas: Option<i64>,
    pub unidad_cantidad: Option<String>,
    pub deposito_lleno: Option<bool>,
}

#[derive(Clone, Copy, Debug, PartialEq, Serialize)]
pub enum Energia {
    /// Gasolina, gasóleo, GLP… medidos en litros.
    #[serde(rename = "l")]
    Litros,
    #[serde(rename = "kwh")]
    Kwh,
}

/// Milímetros en un kilómetro y en una milla (exacta: 1.609,344 m). Las distancias se ordenan, comparan y restan en
/// milímetros enteros, para que dos lecturas iguales en km y en millas den exactamente lo mismo; solo el cociente
/// final va en coma flotante.
const MM_POR_KM: i64 = 1_000_000;
const MM_POR_MILLA: i64 = 1_609_344_000;

impl Repostaje {
    /// Cuentakilómetros en milímetros.
    fn km(&self) -> Option<i64> {
        let o = self.odometro?;
        Some(if self.unidad_distancia == "mi" {
            o * MM_POR_MILLA / 1000
        } else {
            o * MM_POR_KM
        })
    }

    /// Cantidad en litros o kWh, o `None` si no se apuntó.
    fn cantidad(&self) -> Option<(f64, Energia)> {
        let c = self.cantidad_milesimas? as f64 / 1000.0;
        match self.unidad_cantidad.as_deref()? {
            "l" => Some((c, Energia::Litros)),
            "gal_us" => Some((c * LITROS_POR_GALON_US, Energia::Litros)),
            "gal_uk" => Some((c * LITROS_POR_GALON_UK, Energia::Litros)),
            "kwh" => Some((c, Energia::Kwh)),
            _ => None,
        }
    }
}

#[derive(Debug, Serialize)]
pub struct Tramo {
    /// Repostaje lleno donde empieza y repostaje lleno donde acaba.
    pub desde: Uuid,
    pub hasta: Uuid,
    pub desde_fecha: NaiveDate,
    pub hasta_fecha: NaiveDate,
    pub distancia_km: f64,
    pub cantidad: f64,
    pub unidad: Energia,
    /// Litros (o kWh) cada 100 km.
    pub por_100km: f64,
}

#[derive(Debug, Serialize)]
pub struct Media {
    pub unidad: Energia,
    pub distancia_km: f64,
    pub cantidad: f64,
    pub por_100km: f64,
}

#[derive(Debug, Serialize)]
pub struct Consumo {
    /// Del más antiguo al más reciente.
    pub tramos: Vec<Tramo>,
    /// Una por tipo de energía (un híbrido enchufable puede tener las dos). Es el total de cantidad entre el total
    /// de distancia, no la media de las medias: un tramo corto no pesa lo mismo que uno largo.
    pub medias: Vec<Media>,
}

fn redondear(x: f64, decimales: i32) -> f64 {
    let f = 10f64.powi(decimales);
    (x * f).round() / f
}

/// Un parcial con su cantidad: en el mismo día da igual en qué orden vayan varios.
fn es_parcial_valido(r: &Repostaje) -> bool {
    r.deposito_lleno == Some(false) && r.cantidad().is_some()
}

/// Calcula los tramos. `repostajes` llega en orden de alta (fecha, `creado_en`); aquí se ordena por fecha y, dentro
/// del día, por km ya pasados a kilómetros (los que no tienen km, al final del día).
pub fn calcular(repostajes: &[Repostaje]) -> Consumo {
    struct Ancla {
        id: Uuid,
        fecha: NaiveDate,
        km: i64,
        /// Los últimos km vistos en el tramo (la ancla o un parcial posterior). Si alguno retrocede, se corta.
        ultimo_km: i64,
        energia: Energia,
    }

    let mut orden: Vec<&Repostaje> = repostajes.iter().collect();
    // `sort_by` es estable: con la misma fecha y km se respeta el orden de alta.
    orden.sort_by(|a, b| {
        a.fecha
            .cmp(&b.fecha)
            .then(a.km().unwrap_or(i64::MAX).cmp(&b.km().unwrap_or(i64::MAX)))
    });

    // Días en los que el orden no se puede saber: dos repostajes del día sin un orden claro entre ellos (a alguno le
    // faltan los km, o tienen los mismos) y que no sean los dos parciales con cantidad (entre esos el orden da igual).
    // Uno de ellos pudo ser antes o después de un lleno, así que ese día corta la cadena entera.
    let mut dias_ambiguos = std::collections::HashSet::new();
    for dia in orden.chunk_by(|a, b| a.fecha == b.fecha) {
        let ambiguo = dia.iter().enumerate().any(|(i, x)| {
            dia[i + 1..].iter().any(|y| {
                let sin_orden = match (x.km(), y.km()) {
                    (Some(a), Some(b)) => a == b,
                    _ => true,
                };
                sin_orden && !(es_parcial_valido(x) && es_parcial_valido(y))
            })
        });
        if ambiguo {
            dias_ambiguos.insert(dia[0].fecha);
        }
    }

    let mut ancla: Option<Ancla> = None;
    let mut acumulado = 0.0;
    let mut tramos = Vec::new();

    for r in orden {
        if dias_ambiguos.contains(&r.fecha) {
            ancla = None;
            acumulado = 0.0;
            continue;
        }
        // Sin saber cuánto entró, lo que viene después no se puede repartir.
        let Some((cantidad, energia)) = r.cantidad() else {
            ancla = None;
            acumulado = 0.0;
            continue;
        };
        // Cambiar de energía (híbrido enchufable) empieza de cero.
        if ancla.as_ref().is_some_and(|a| a.energia != energia) {
            ancla = None;
        }
        match r.deposito_lleno {
            Some(true) => {
                let km = r.km();
                if let (Some(a), Some(km)) = (&ancla, km) {
                    let distancia = (km - a.km) as f64 / MM_POR_KM as f64;
                    let total = acumulado + cantidad;
                    // Un cuentakilómetros que retrocede (o no avanza) es un error de lectura: no hay tramo.
                    if km > a.km && km >= a.ultimo_km {
                        tramos.push(Tramo {
                            desde: a.id,
                            hasta: r.id,
                            desde_fecha: a.fecha,
                            hasta_fecha: r.fecha,
                            distancia_km: distancia,
                            cantidad: total,
                            unidad: energia,
                            por_100km: total / distancia * 100.0,
                        });
                    }
                }
                ancla = km.map(|km| Ancla {
                    id: r.id,
                    fecha: r.fecha,
                    km,
                    ultimo_km: km,
                    energia,
                });
                acumulado = 0.0;
            }
            // Parcial: suma al tramo en curso (sin ancla no hay tramo al que sumar). Si trae km, no pueden ser menos
            // que los últimos vistos.
            Some(false) => match (ancla.as_mut(), r.km()) {
                (Some(a), Some(km)) if km < a.ultimo_km => ancla = None,
                (Some(a), km) => {
                    if let Some(km) = km {
                        a.ultimo_km = km;
                    }
                    acumulado += cantidad;
                }
                (None, _) => {}
            },
            // No se sabe si se llenó: suponer cualquiera de las dos cosas puede dar un consumo falso.
            None => ancla = None,
        }
        if ancla.is_none() {
            acumulado = 0.0;
        }
    }

    let mut medias = Vec::new();
    for energia in [Energia::Litros, Energia::Kwh] {
        let (distancia, cantidad) = tramos
            .iter()
            .filter(|t| t.unidad == energia)
            .fold((0.0, 0.0), |(d, c), t| (d + t.distancia_km, c + t.cantidad));
        if distancia > 0.0 {
            medias.push(Media {
                unidad: energia,
                distancia_km: redondear(distancia, 1),
                cantidad: redondear(cantidad, 2),
                por_100km: redondear(cantidad / distancia * 100.0, 2),
            });
        }
    }
    for t in &mut tramos {
        t.distancia_km = redondear(t.distancia_km, 1);
        t.cantidad = redondear(t.cantidad, 2);
        t.por_100km = redondear(t.por_100km, 2);
    }
    Consumo { tramos, medias }
}

pub async fn ver(
    State(estado): State<Estado>,
    sesion: Sesion,
    Path(vehiculo_id): Path<Uuid>,
) -> Result<Json<Consumo>, ErrorApi> {
    // El permiso va dentro de la consulta (cualquier permiso basta para ver).
    let repostajes = sqlx::query_as::<_, Repostaje>(concat!(
        "SELECT r.id, r.fecha, r.odometro, r.unidad_distancia, r.cantidad_milesimas, r.unidad_cantidad,
                r.deposito_lleno
         FROM registros r JOIN vehiculos v ON v.id = r.vehiculo_id
         WHERE v.id = $2 AND r.tipo = 'repostaje' AND (",
        sql_permiso!(),
        ") IS NOT NULL
         ORDER BY r.fecha, r.creado_en, r.id"
    ))
    .bind(sesion.usuario_id)
    .bind(vehiculo_id)
    .fetch_all(&estado.pool)
    .await?;
    // Sin filas: o no tiene repostajes, o el vehículo no es tuyo (404, como si no existiera).
    if repostajes.is_empty()
        && crate::vehiculos::permiso_sobre(&estado.pool, sesion.usuario_id, vehiculo_id)
            .await?
            .is_none()
    {
        return Err(ErrorApi::NoEncontrado);
    }
    Ok(Json(calcular(&repostajes)))
}

#[cfg(test)]
mod pruebas {
    use super::*;

    fn r(dia: u32, km: Option<i64>, litros: Option<f64>, lleno: Option<bool>) -> Repostaje {
        Repostaje {
            id: Uuid::new_v4(),
            fecha: NaiveDate::from_ymd_opt(2026, 11, dia).unwrap(),
            odometro: km,
            unidad_distancia: "km".into(),
            cantidad_milesimas: litros.map(|l| (l * 1000.0).round() as i64),
            unidad_cantidad: litros.map(|_| "l".into()),
            deposito_lleno: lleno,
        }
    }

    #[test]
    fn de_lleno_a_lleno() {
        let c = calcular(&[
            r(1, Some(10_000), Some(40.0), Some(true)),
            r(8, Some(10_600), Some(36.0), Some(true)),
        ]);
        assert_eq!(c.tramos.len(), 1);
        // 36 l en 600 km: 6 l/100 km. El primer llenado no cuenta (es lo que se gastó antes).
        assert_eq!(c.tramos[0].por_100km, 6.0);
        assert_eq!(c.medias[0].por_100km, 6.0);
    }

    #[test]
    fn los_parciales_suman_al_siguiente_lleno() {
        let c = calcular(&[
            r(1, Some(10_000), Some(40.0), Some(true)),
            r(4, None, Some(20.0), Some(false)),
            r(8, Some(11_000), Some(30.0), Some(true)),
        ]);
        assert_eq!(c.tramos.len(), 1);
        assert_eq!(c.tramos[0].cantidad, 50.0);
        assert_eq!(c.tramos[0].por_100km, 5.0);
    }

    #[test]
    fn sin_saber_si_se_lleno_no_se_calcula() {
        let c = calcular(&[
            r(1, Some(10_000), Some(40.0), Some(true)),
            r(4, Some(10_300), Some(20.0), None),
            r(8, Some(10_600), Some(18.0), Some(true)),
            r(15, Some(11_200), Some(42.0), Some(true)),
        ]);
        // Solo el último tramo, que empieza en un lleno seguro.
        assert_eq!(c.tramos.len(), 1);
        assert_eq!(c.tramos[0].por_100km, 7.0);
    }

    #[test]
    fn sin_cantidad_o_sin_km_se_corta() {
        let c = calcular(&[
            r(1, Some(10_000), Some(40.0), Some(true)),
            r(4, Some(10_300), None, Some(false)),
            r(8, Some(10_600), Some(18.0), Some(true)),
            r(10, None, Some(30.0), Some(true)),
            r(15, Some(11_200), Some(42.0), Some(true)),
        ]);
        assert!(c.tramos.is_empty());
        assert!(c.medias.is_empty());
    }

    #[test]
    fn un_parcial_antes_del_primer_lleno_no_cuenta() {
        let c = calcular(&[
            r(1, Some(9_800), Some(15.0), Some(false)),
            r(2, Some(10_000), Some(40.0), Some(true)),
            r(8, Some(10_500), Some(30.0), Some(true)),
        ]);
        assert_eq!(c.tramos.len(), 1);
        assert_eq!(c.tramos[0].por_100km, 6.0);
    }

    #[test]
    fn km_que_retroceden_no_dan_tramo() {
        let c = calcular(&[
            r(1, Some(10_000), Some(40.0), Some(true)),
            r(8, Some(9_000), Some(30.0), Some(true)),
            r(15, Some(9_500), Some(25.0), Some(true)),
        ]);
        assert_eq!(c.tramos.len(), 1);
        assert_eq!(c.tramos[0].por_100km, 5.0);
    }

    #[test]
    fn un_parcial_sin_km_el_dia_de_un_lleno_no_se_reparte_mal() {
        // El parcial pudo ser antes o después del lleno del día 8: ese tramo no se da, ni el siguiente.
        let c = calcular(&[
            r(1, Some(10_000), Some(40.0), Some(true)),
            r(8, Some(11_000), Some(30.0), Some(true)),
            r(8, None, Some(20.0), Some(false)),
            r(15, Some(11_600), Some(36.0), Some(true)),
        ]);
        assert!(c.tramos.is_empty());
        // En otro día sí se sabe dónde va.
        let c = calcular(&[
            r(1, Some(10_000), Some(40.0), Some(true)),
            r(5, None, Some(20.0), Some(false)),
            r(8, Some(11_000), Some(30.0), Some(true)),
        ]);
        assert_eq!(c.tramos[0].por_100km, 5.0);
    }

    #[test]
    fn un_dia_con_algo_sin_km_y_un_lleno_corta_la_cadena() {
        // Sin km y sin saber si se llenó, sin cantidad, o lleno sin km: todos el día 8, junto a un lleno con km.
        for raro in [
            r(8, None, Some(20.0), None),
            r(8, None, None, Some(false)),
            r(8, None, Some(20.0), Some(true)),
        ] {
            let c = calcular(&[
                r(1, Some(10_000), Some(40.0), Some(true)),
                r(8, Some(11_000), Some(30.0), Some(true)),
                raro,
                r(15, Some(11_600), Some(36.0), Some(true)),
            ]);
            assert!(c.tramos.is_empty(), "{:?}", c.tramos);
        }
        // Dos llenos y un parcial sin km el mismo día: ninguno de los tramos que tocan ese día.
        let c = calcular(&[
            r(1, Some(10_000), Some(40.0), Some(true)),
            r(8, Some(10_500), Some(30.0), Some(true)),
            r(8, Some(11_000), Some(30.0), Some(true)),
            r(8, None, Some(20.0), Some(false)),
        ]);
        assert!(c.tramos.is_empty(), "{:?}", c.tramos);
        // Solo parciales con cantidad ese día: el orden entre ellos da igual.
        let c = calcular(&[
            r(1, Some(10_000), Some(40.0), Some(true)),
            r(5, None, Some(10.0), Some(false)),
            r(5, Some(10_400), Some(10.0), Some(false)),
            r(8, Some(11_000), Some(30.0), Some(true)),
        ]);
        assert_eq!(c.tramos[0].por_100km, 5.0);
    }

    #[test]
    fn un_parcial_con_los_mismos_km_que_un_lleno_del_dia_es_ambiguo() {
        let c = calcular(&[
            r(1, Some(10_000), Some(40.0), Some(true)),
            r(8, Some(10_600), Some(30.0), Some(true)),
            r(8, Some(10_600), Some(10.0), Some(false)),
            r(15, Some(11_200), Some(36.0), Some(true)),
        ]);
        assert!(c.tramos.is_empty(), "{:?}", c.tramos);
    }

    #[test]
    fn un_retroceso_entre_parciales_corta_el_tramo() {
        let c = calcular(&[
            r(1, Some(10_000), Some(40.0), Some(true)),
            r(3, Some(10_400), Some(10.0), Some(false)),
            r(5, Some(10_300), Some(10.0), Some(false)),
            r(8, Some(11_000), Some(30.0), Some(true)),
        ]);
        assert!(c.tramos.is_empty(), "{:?}", c.tramos);
    }

    #[test]
    fn un_parcial_con_km_que_retroceden_corta_el_tramo() {
        for km in [9_500, 12_000] {
            let c = calcular(&[
                r(1, Some(10_000), Some(40.0), Some(true)),
                r(5, Some(km), Some(20.0), Some(false)),
                r(8, Some(10_600), Some(36.0), Some(true)),
            ]);
            assert!(c.tramos.is_empty(), "{km}: {:?}", c.tramos);
        }
    }

    #[test]
    fn el_orden_del_dia_va_por_km_reales_aunque_cambie_la_unidad() {
        // Mismo día: parcial a 10.200 mi (unos 16.415 km) y lleno a 16.000 km. El lleno va antes.
        let mut parcial = r(8, Some(10_200), Some(20.0), Some(false));
        parcial.unidad_distancia = "mi".into();
        let c = calcular(&[
            r(1, Some(15_000), Some(40.0), Some(true)),
            parcial,
            r(8, Some(16_000), Some(50.0), Some(true)),
            r(15, Some(17_000), Some(30.0), Some(true)),
        ]);
        assert_eq!(c.tramos.len(), 2);
        assert_eq!(c.tramos[0].por_100km, 5.0);
        assert_eq!(c.tramos[1].por_100km, 5.0);
    }

    #[test]
    fn parcial_en_km_antes_de_un_lleno_en_millas_el_mismo_dia() {
        // 10 l a 10.100 km y luego lleno de 30 l a 6.400 mi (unos 10.299,8 km): 40 l en unos 399,8 km.
        let mut lleno = r(8, Some(6_400), Some(30.0), Some(true));
        lleno.unidad_distancia = "mi".into();
        let c = calcular(&[
            r(1, Some(9_900), Some(40.0), Some(true)),
            lleno,
            r(8, Some(10_100), Some(10.0), Some(false)),
        ]);
        assert_eq!(c.tramos.len(), 1);
        assert_eq!(c.tramos[0].por_100km, 10.0);
    }

    #[test]
    fn la_media_pesa_por_distancia() {
        let c = calcular(&[
            r(1, Some(10_000), Some(40.0), Some(true)),
            r(2, Some(10_100), Some(10.0), Some(true)), // 10 l/100 km en 100 km
            r(9, Some(11_000), Some(45.0), Some(true)), // 5 l/100 km en 900 km
        ]);
        // 55 l en 1.000 km = 5,5, no (10 + 5) / 2 = 7,5.
        assert_eq!(c.medias[0].por_100km, 5.5);
    }

    #[test]
    fn millas_y_galones_se_pasan_a_metrico() {
        let mut a = r(1, Some(10_000), Some(10.0), Some(true));
        let mut b = r(8, Some(10_300), Some(10.0), Some(true));
        for x in [&mut a, &mut b] {
            x.unidad_distancia = "mi".into();
            x.unidad_cantidad = Some("gal_us".into());
        }
        let c = calcular(&[a, b]);
        // 10 galones US en 300 millas (30 mpg US) son unos 7,84 l/100 km.
        assert_eq!(c.tramos[0].por_100km, 7.84);
    }

    #[test]
    fn cambiar_de_energia_empieza_de_cero() {
        let mut carga = r(5, Some(10_200), Some(20.0), Some(true));
        carga.unidad_cantidad = Some("kwh".into());
        let c = calcular(&[
            r(1, Some(10_000), Some(40.0), Some(true)),
            carga,
            r(8, Some(10_600), Some(30.0), Some(true)),
        ]);
        assert!(c.tramos.is_empty());
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn lleno(dia: u32, odometro: i64, unidad: &str, litros: i64) -> Repostaje {
        Repostaje {
            id: Uuid::new_v4(),
            fecha: NaiveDate::from_ymd_opt(2026, 12, dia).unwrap(),
            odometro: Some(odometro),
            unidad_distancia: unidad.into(),
            cantidad_milesimas: Some(litros * 1000),
            unidad_cantidad: Some("l".into()),
            deposito_lleno: Some(true),
        }
    }

    #[test]
    fn la_misma_distancia_en_km_y_en_millas_no_da_tramo() {
        // 78.125 mi son exactamente 125.730 km: no se ha movido, no hay consumo que dar.
        let c = calcular(&[lleno(1, 125_730, "km", 40), lleno(2, 78_125, "mi", 40)]);
        assert!(c.tramos.is_empty(), "{:?}", c.tramos);
    }

    #[test]
    fn mezcla_de_unidades_calcula_bien() {
        // 62.500 mi = 100.584 km; 500 km después, 50 l: 10 l/100 km.
        let c = calcular(&[lleno(1, 62_500, "mi", 40), lleno(2, 101_084, "km", 50)]);
        assert_eq!(c.tramos.len(), 1);
        assert_eq!(c.tramos[0].distancia_km, 500.0);
        assert_eq!(c.tramos[0].por_100km, 10.0);
    }
}
