//! Archivos de los usuarios: dónde se guardan, cómo se comprueban y cómo se descargan.
//!
//! Hoy lo usa la foto de cada vehículo; los documentos (punto 17 del traspaso) usarán lo mismo.
//!
//! - **Almacén privado** en una carpeta del servidor (`SYSTAUTO_ALMACEN`). Cada archivo, con nombre aleatorio dentro
//!   de la carpeta de su dueño: `<id del usuario>/<32 caracteres aleatorios>.jpg`. Nada se sirve sin firma.
//! - **Subida a través del servidor** (no directa al almacén): así el servidor ve el contenido, lo comprueba y le quita
//!   los metadatos antes de guardarlo.
//! - **Descarga con URL firmada que caduca** (`GET /api/archivos/...?caduca=...&firma=...`): sirve para `<img>` en la
//!   web y para que las apps la descarguen sin cabeceras. La firma es HMAC-SHA256 con una clave que se genera al
//!   arrancar y no se guarda en ningún sitio (al reiniciar, las URL viejas dejan de valer).
//! - **Fotos**: solo JPEG, PNG o WebP, reconocidos por su contenido (no por la extensión ni el `Content-Type`). Se
//!   decodifican con límites de tamaño, se giran según su orientación, se reducen a 1600 px como mucho y se vuelven a
//!   codificar en JPEG. El JPEG nuevo no lleva EXIF (ni ubicación, ni modelo de móvil, ni fecha).

use std::io::Cursor;
use std::path::{Path, PathBuf};
use std::sync::Arc;

use axum::extract::{Path as RutaUrl, Query, State};
use axum::http::{HeaderValue, StatusCode, header};
use axum::response::{IntoResponse, Response};
use chrono::{DateTime, Duration, Utc};
use hmac::{KeyInit, Mac};
use image::{DynamicImage, ImageDecoder, ImageFormat, ImageReader, Limits};
use serde::Deserialize;
use tokio::sync::Semaphore;
use uuid::Uuid;

use crate::Estado;
use crate::error::ErrorApi;

type HmacSha256 = hmac::Hmac<sha2::Sha256>;

/// Cuánto vale una URL firmada desde que se da.
pub const MINUTOS_URL: i64 = 15;
/// Lado mayor de una foto guardada, en píxeles.
pub const LADO_MAX_FOTO: u32 = 1600;
/// Lado mayor de una foto que se acepta para decodificar (una foto de 48 Mpx de móvil mide unos 8064 px).
const LADO_MAX_ENTRADA: u32 = 10_000;
/// Memoria máxima para decodificar una foto (10.000 × 10.000 en RGB son 300 MB).
const MEMORIA_MAX_DECODIFICAR: u64 = 320 * 1024 * 1024;
const CALIDAD_JPEG: u8 = 85;

/// Almacén, clave de firma y límites. Se comparte entre todas las peticiones.
#[derive(Clone)]
pub struct Archivos {
    /// Carpeta del almacén. Sin ella, no se pueden subir archivos (las rutas responden 503).
    carpeta: Option<Arc<PathBuf>>,
    clave: Arc<[u8; 32]>,
    /// Tamaño máximo de una subida, en bytes.
    pub max_subida: usize,
    /// Fotos que se procesan a la vez (decodificar una foto grande ocupa cientos de MB).
    procesando: Arc<Semaphore>,
}

impl Archivos {
    /// Sin almacén, con una clave de firma nueva y el tamaño máximo de subida en bytes.
    pub fn nuevos(max_subida: usize) -> Self {
        let mut clave = [0u8; 32];
        getrandom::fill(&mut clave).expect("generador aleatorio del sistema");
        Archivos {
            carpeta: None,
            clave: Arc::new(clave),
            max_subida,
            procesando: Arc::new(Semaphore::new(2)),
        }
    }

    /// Usa esta carpeta como almacén. La crea si no existe y comprueba que se puede escribir en ella.
    pub fn con_carpeta(mut self, carpeta: PathBuf) -> std::io::Result<Self> {
        std::fs::create_dir_all(&carpeta)?;
        let prueba = carpeta.join(format!(".prueba-{}", Uuid::new_v4().simple()));
        std::fs::write(&prueba, b"")?;
        std::fs::remove_file(&prueba)?;
        self.carpeta = Some(Arc::new(carpeta));
        Ok(self)
    }

    fn carpeta(&self) -> Result<&Path, ErrorApi> {
        self.carpeta
            .as_deref()
            .map(PathBuf::as_path)
            .ok_or(ErrorApi::NoDisponible(
                "este servidor no tiene almacén de archivos (SYSTAUTO_ALMACEN)",
            ))
    }

    /// Guarda una foto ya preparada en la carpeta del usuario y devuelve su clave.
    pub async fn guardar(&self, usuario_id: Uuid, contenido: Vec<u8>) -> Result<String, ErrorApi> {
        let carpeta = self.carpeta()?;
        // UUID v4 en 32 hex: 122 bits aleatorios del generador seguro del sistema.
        let clave = format!("{usuario_id}/{}.jpg", Uuid::new_v4().simple());
        let ruta = carpeta.join(&clave);
        let escribir = async {
            tokio::fs::create_dir_all(carpeta.join(usuario_id.to_string())).await?;
            // `create_new`: nunca pisa un archivo que ya exista.
            let mut f = tokio::fs::OpenOptions::new()
                .write(true)
                .create_new(true)
                .open(&ruta)
                .await?;
            tokio::io::AsyncWriteExt::write_all(&mut f, &contenido).await?;
            f.sync_all().await
        };
        if let Err(e) = escribir.await {
            tracing::error!(error = %e, "no se pudo guardar un archivo en el almacén");
            let _ = tokio::fs::remove_file(&ruta).await;
            return Err(ErrorApi::Interno);
        }
        Ok(clave)
    }

    /// Borra un archivo. Si ya no estaba, no pasa nada; otro fallo se apunta y se sigue (queda un archivo huérfano,
    /// que no es accesible sin una firma válida).
    pub async fn borrar(&self, clave: &str) {
        let (Ok(carpeta), true) = (self.carpeta(), clave_valida(clave)) else {
            return;
        };
        match tokio::fs::remove_file(carpeta.join(clave)).await {
            Ok(()) => {}
            Err(e) if e.kind() == std::io::ErrorKind::NotFound => {}
            Err(e) => tracing::warn!(error = %e, "no se pudo borrar un archivo del almacén"),
        }
    }

    fn firma(&self, clave: &str, caduca: i64) -> HmacSha256 {
        let mut mac = HmacSha256::new_from_slice(self.clave.as_slice()).expect("HMAC admite cualquier clave");
        mac.update(format!("v1\n{clave}\n{caduca}").as_bytes());
        mac
    }

    /// URL firmada para descargar un archivo, válida `MINUTOS_URL` minutos. Es relativa al servidor.
    pub fn url_firmada(&self, clave: &str) -> String {
        self.url_firmada_hasta(clave, Utc::now() + Duration::minutes(MINUTOS_URL))
    }

    pub fn url_firmada_hasta(&self, clave: &str, caduca: DateTime<Utc>) -> String {
        let caduca = caduca.timestamp();
        let firma = hex(&self.firma(clave, caduca).finalize().into_bytes());
        format!("/api/archivos/{clave}?caduca={caduca}&firma={firma}")
    }

    /// Si la firma es de esta clave y este momento, y aún no ha caducado. Compara en tiempo constante.
    fn firma_valida(&self, clave: &str, caduca: i64, firma: &str) -> bool {
        let Some(firma) = desde_hex(firma) else {
            return false;
        };
        caduca > Utc::now().timestamp() && self.firma(clave, caduca).verify_slice(&firma).is_ok()
    }

    /// Comprueba, gira, reduce y vuelve a codificar una foto subida. Ver `preparar_foto`.
    pub async fn preparar_foto(&self, contenido: axum::body::Bytes) -> Result<Vec<u8>, ErrorApi> {
        let _turno = self.procesando.acquire().await.map_err(|_| ErrorApi::Interno)?;
        tokio::task::spawn_blocking(move || preparar_foto(&contenido))
            .await
            .map_err(|_| ErrorApi::Interno)?
    }
}

/// Una clave del almacén bien formada: `<uuid>/<32 hex>.jpg`. Lo que no cumple esto no llega nunca al disco (evita
/// rutas como `../`).
pub fn clave_valida(clave: &str) -> bool {
    let Some((usuario, nombre)) = clave.split_once('/') else {
        return false;
    };
    let Some(aleatorio) = nombre.strip_suffix(".jpg") else {
        return false;
    };
    Uuid::try_parse(usuario).is_ok_and(|u| u.to_string() == usuario)
        && aleatorio.len() == 32
        && aleatorio.bytes().all(|b| matches!(b, b'0'..=b'9' | b'a'..=b'f'))
}

/// Qué tipo de archivo es, mirando sus primeros bytes.
#[derive(Debug, PartialEq, Eq)]
enum Tipo {
    Jpeg,
    Png,
    Webp,
    Heic,
    Pdf,
    Otro,
}

fn tipo_por_contenido(b: &[u8]) -> Tipo {
    if b.starts_with(&[0xFF, 0xD8, 0xFF]) {
        Tipo::Jpeg
    } else if b.starts_with(b"\x89PNG\r\n\x1a\n") {
        Tipo::Png
    } else if b.len() >= 12 && &b[..4] == b"RIFF" && &b[8..12] == b"WEBP" {
        Tipo::Webp
    } else if b.len() >= 12
        && &b[4..8] == b"ftyp"
        && matches!(
            &b[8..12],
            b"heic" | b"heix" | b"hevc" | b"hevx" | b"heim" | b"heis" | b"mif1" | b"msf1"
        )
    {
        Tipo::Heic
    } else if b.starts_with(b"%PDF-") {
        Tipo::Pdf
    } else {
        Tipo::Otro
    }
}

/// Convierte una foto subida en el JPEG que se guarda: comprueba el tipo por el contenido, la decodifica con
/// límites, aplica la orientación de su EXIF, la reduce a `LADO_MAX_FOTO` y la codifica de nuevo sin metadatos.
pub fn preparar_foto(contenido: &[u8]) -> Result<Vec<u8>, ErrorApi> {
    let formato = match tipo_por_contenido(contenido) {
        Tipo::Jpeg => ImageFormat::Jpeg,
        Tipo::Png => ImageFormat::Png,
        Tipo::Webp => ImageFormat::WebP,
        Tipo::Heic => {
            return Err(ErrorApi::NoValida("HEIC aún no se admite: manda la foto en JPEG"));
        }
        Tipo::Pdf | Tipo::Otro => return Err(ErrorApi::NoValida("la foto tiene que ser JPEG, PNG o WebP")),
    };
    const NO_SE_LEE: ErrorApi = ErrorApi::NoValida("no se puede leer la foto (dañada o demasiado grande)");

    let mut lector = ImageReader::with_format(Cursor::new(contenido), formato);
    let mut limites = Limits::default();
    limites.max_image_width = Some(LADO_MAX_ENTRADA);
    limites.max_image_height = Some(LADO_MAX_ENTRADA);
    limites.max_alloc = Some(MEMORIA_MAX_DECODIFICAR);
    lector.limits(limites);
    let mut decodificador = lector.into_decoder().map_err(|_| NO_SE_LEE)?;
    // Sin orientación legible, la foto se deja como viene.
    let orientacion = decodificador.orientation().ok();
    let mut foto = DynamicImage::from_decoder(decodificador).map_err(|_| NO_SE_LEE)?;
    if let Some(o) = orientacion {
        foto.apply_orientation(o);
    }
    if foto.width() > LADO_MAX_FOTO || foto.height() > LADO_MAX_FOTO {
        foto = foto.resize(LADO_MAX_FOTO, LADO_MAX_FOTO, image::imageops::FilterType::Triangle);
    }
    let rgb = sobre_blanco(foto);

    let mut salida = Vec::new();
    image::codecs::jpeg::JpegEncoder::new_with_quality(&mut salida, CALIDAD_JPEG)
        .encode_image(&rgb)
        .map_err(|e| {
            tracing::error!(error = %e, "no se pudo codificar una foto");
            ErrorApi::Interno
        })?;
    Ok(salida)
}

/// JPEG no tiene transparencia: lo transparente se pone sobre blanco (si no, saldría negro).
fn sobre_blanco(foto: DynamicImage) -> image::RgbImage {
    if !foto.color().has_alpha() {
        return foto.into_rgb8();
    }
    let rgba = foto.into_rgba8();
    image::RgbImage::from_fn(rgba.width(), rgba.height(), |x, y| {
        let [r, g, b, a] = rgba.get_pixel(x, y).0;
        let mezcla = |c: u8| ((u16::from(c) * u16::from(a) + 255 * (255 - u16::from(a))) / 255) as u8;
        image::Rgb([mezcla(r), mezcla(g), mezcla(b)])
    })
}

fn hex(bytes: &[u8]) -> String {
    bytes.iter().map(|b| format!("{b:02x}")).collect()
}

fn desde_hex(t: &str) -> Option<Vec<u8>> {
    if t.len() != 64 || !t.bytes().all(|b| matches!(b, b'0'..=b'9' | b'a'..=b'f')) {
        return None;
    }
    (0..t.len())
        .step_by(2)
        .map(|i| u8::from_str_radix(&t[i..i + 2], 16).ok())
        .collect()
}

#[derive(Deserialize)]
pub struct Firma {
    caduca: i64,
    firma: String,
}

/// `GET /api/archivos/{usuario}/{nombre}?caduca=...&firma=...`: descarga con URL firmada. No pide sesión: la firma es
/// el permiso. 403 si la firma no vale o ha caducado (hay que pedir una URL nueva); 404 si el archivo ya no existe.
pub async fn descargar(
    State(estado): State<Estado>,
    RutaUrl((usuario, nombre)): RutaUrl<(String, String)>,
    Query(q): Query<Firma>,
) -> Result<Response, ErrorApi> {
    let clave = format!("{usuario}/{nombre}");
    if !clave_valida(&clave) {
        return Err(ErrorApi::NoEncontrado);
    }
    if !estado.archivos.firma_valida(&clave, q.caduca, &q.firma) {
        return Err(ErrorApi::Prohibido("enlace caducado o no válido"));
    }
    let contenido = match tokio::fs::read(estado.archivos.carpeta()?.join(&clave)).await {
        Ok(c) => c,
        Err(e) if e.kind() == std::io::ErrorKind::NotFound => return Err(ErrorApi::NoEncontrado),
        Err(e) => {
            tracing::error!(error = %e, "no se pudo leer un archivo del almacén");
            return Err(ErrorApi::Interno);
        }
    };
    // El contenido de una clave no cambia nunca (cada foto nueva lleva otro nombre): se puede guardar en caché
    // mientras valga la firma.
    let segundos = (q.caduca - Utc::now().timestamp()).clamp(0, MINUTOS_URL * 60);
    let cabeceras = [
        (header::CONTENT_TYPE, HeaderValue::from_static("image/jpeg")),
        (
            header::CACHE_CONTROL,
            HeaderValue::from_str(&format!("private, max-age={segundos}")).map_err(|_| ErrorApi::Interno)?,
        ),
        (header::X_CONTENT_TYPE_OPTIONS, HeaderValue::from_static("nosniff")),
        (
            header::CONTENT_SECURITY_POLICY,
            HeaderValue::from_static("default-src 'none'; sandbox"),
        ),
        (header::REFERRER_POLICY, HeaderValue::from_static("no-referrer")),
    ];
    Ok((StatusCode::OK, cabeceras, contenido).into_response())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn claves() {
        let u = Uuid::new_v4();
        assert!(clave_valida(&format!("{u}/0123456789abcdef0123456789abcdef.jpg")));
        assert!(!clave_valida(&format!("{u}/../0123456789abcdef0123456789abcd.jpg")));
        assert!(!clave_valida(&format!("{u}/0123456789ABCDEF0123456789abcdef.jpg")));
        assert!(!clave_valida(&format!("{u}/0123456789abcdef0123456789abcdef.png")));
        assert!(!clave_valida("../../etc/0123456789abcdef0123456789abcdef.jpg"));
        assert!(!clave_valida(&format!(
            "{}/0123456789abcdef0123456789abcdef.jpg",
            u.simple()
        )));
    }

    #[test]
    fn firmas() {
        let a = Archivos::nuevos(1);
        let b = Archivos::nuevos(1);
        let clave = format!("{}/0123456789abcdef0123456789abcdef.jpg", Uuid::new_v4());
        let caduca = Utc::now().timestamp() + 60;
        let firma = hex(&a.firma(&clave, caduca).finalize().into_bytes());
        assert!(a.firma_valida(&clave, caduca, &firma));
        // Otra clave de firma, otro momento u otro archivo: no vale.
        assert!(!b.firma_valida(&clave, caduca, &firma));
        assert!(!a.firma_valida(&clave, caduca + 1, &firma));
        let otra = format!("{}/0123456789abcdef0123456789abcdef.jpg", Uuid::new_v4());
        assert!(!a.firma_valida(&otra, caduca, &firma));
        // Caducada.
        let pasado = Utc::now().timestamp() - 1;
        let firma_pasada = hex(&a.firma(&clave, pasado).finalize().into_bytes());
        assert!(!a.firma_valida(&clave, pasado, &firma_pasada));
        assert!(!a.firma_valida(&clave, caduca, "nada"));
    }

    #[test]
    fn tipos() {
        assert_eq!(tipo_por_contenido(b"\xFF\xD8\xFF\xE0"), Tipo::Jpeg);
        assert_eq!(tipo_por_contenido(b"\x89PNG\r\n\x1a\n...."), Tipo::Png);
        assert_eq!(tipo_por_contenido(b"RIFF\0\0\0\0WEBPVP8 "), Tipo::Webp);
        assert_eq!(tipo_por_contenido(b"\0\0\0\x18ftypheic\0\0\0\0"), Tipo::Heic);
        assert_eq!(tipo_por_contenido(b"%PDF-1.7"), Tipo::Pdf);
        assert_eq!(tipo_por_contenido(b"<svg xmlns="), Tipo::Otro);
        assert_eq!(tipo_por_contenido(b""), Tipo::Otro);
    }
}
