//! Archivos de los usuarios: dónde se guardan, cómo se comprueban y cómo se descargan.
//!
//! Hoy lo usa la foto de cada vehículo; los documentos (punto 17 del traspaso) usarán lo mismo.
//!
//! - **Almacén privado** en una carpeta del servidor (`SYSTAUTO_ALMACEN`). Cada archivo, con nombre aleatorio dentro
//!   de la carpeta de su dueño: `<id del usuario>/<32 caracteres aleatorios>.jpg`. Nada se sirve sin firma.
//! - **Subida a través del servidor** (no directa al almacén): así el servidor ve el contenido, lo comprueba y le quita
//!   los metadatos antes de guardarlo.
//! - **Descarga con URL firmada que caduca** (`GET /api/archivos/...?caduca=...&firma=...`): sirve para `<img>` en la
//!   web y para que las apps la descarguen sin cabeceras. Además, la clave tiene que seguir en uso en la base.
//! - **Borrados apuntados**: al dejar de usar un archivo, su clave entra en `archivos_por_borrar` en la misma
//!   sentencia que lo deja de usar; se borra del disco después y, si falla, se reintenta. La firma es HMAC-SHA256 con una clave que se genera al
//!   arrancar y no se guarda en ningún sitio (al reiniciar, las URL viejas dejan de valer).
//! - **Fotos**: solo JPEG, PNG o WebP, reconocidos por su contenido (no por la extensión ni el `Content-Type`). Se
//!   decodifican con límites de tamaño, se reducen a 1600 px como mucho, se giran según su orientación y se vuelven a
//!   codificar en JPEG. El JPEG nuevo no lleva EXIF (ni ubicación, ni modelo de móvil, ni fecha).

use std::io::Cursor;
use std::path::{Path, PathBuf};
use std::sync::Arc;

use axum::body::{Body, Bytes};
use axum::extract::{Path as RutaUrl, Query, State};
use axum::http::{HeaderValue, StatusCode, header};
use axum::response::{IntoResponse, Response};
use chrono::{DateTime, Duration, Utc};
use hmac::{KeyInit, Mac};
use image::{DynamicImage, ImageDecoder, ImageFormat, ImageReader, Limits};
use serde::Deserialize;
use sqlx::PgPool;
use tokio::sync::{OwnedSemaphorePermit, Semaphore};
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
/// Memoria máxima de los píxeles decodificados de una foto. Una de 48 Mpx en RGB de 8 bits son unos 145 MB; una de
/// 16 bits o con transparencia de ese tamaño se rechaza. Se comprueba antes de decodificar (`total_bytes`).
const MEMORIA_MAX_PIXELES: u64 = 200 * 1024 * 1024;
/// Memoria máxima para el resto de lo que reserve el decodificador.
const MEMORIA_MAX_DECODIFICADOR: u64 = 64 * 1024 * 1024;
const CALIDAD_JPEG: u8 = 85;

/// Almacén, clave de firma y límites. Se comparte entre todas las peticiones.
#[derive(Clone)]
pub struct Archivos {
    /// Carpeta del almacén. Sin ella, no se pueden subir archivos (las rutas responden 503).
    carpeta: Option<Arc<PathBuf>>,
    clave: Arc<[u8; 32]>,
    /// Tamaño máximo de una subida, en bytes.
    pub max_subida: usize,
    /// Subidas que se leen y procesan a la vez. Una sola: decodificar una foto grande ocupa unos 200 MB, y así el pico
    /// de memoria no crece con las peticiones (las demás esperan sin haber leído su cuerpo).
    procesando: Arc<Semaphore>,
}

/// Turno para leer y procesar una subida. Se suelta al terminar de procesarla, aunque la petición se cancele antes.
pub struct Turno {
    _permiso: OwnedSemaphorePermit,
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
            procesando: Arc::new(Semaphore::new(1)),
        }
    }

    /// Usa esta carpeta como almacén. La crea si no existe (solo para el usuario del servidor, `0700`), intenta
    /// cerrar sus permisos si ya existía y comprueba que se puede escribir en ella.
    pub fn con_carpeta(mut self, carpeta: PathBuf) -> std::io::Result<Self> {
        crear_carpeta_privada(&carpeta)?;
        #[cfg(unix)]
        {
            use std::os::unix::fs::PermissionsExt;
            if let Err(e) = std::fs::set_permissions(&carpeta, std::fs::Permissions::from_mode(0o700)) {
                tracing::warn!(error = %e, "no se pudieron cerrar los permisos del almacén (deberían ser 0700)");
            }
        }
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

    /// Error 503 si no hay almacén. Se comprueba antes de leer o procesar nada.
    pub fn disponible(&self) -> Result<(), ErrorApi> {
        self.carpeta().map(|_| ())
    }

    /// Espera turno para leer y procesar una subida.
    pub async fn turno(&self) -> Result<Turno, ErrorApi> {
        Arc::clone(&self.procesando)
            .acquire_owned()
            .await
            .map(|p| Turno { _permiso: p })
            .map_err(|_| ErrorApi::Interno)
    }

    /// Guarda una foto ya preparada en la carpeta del usuario y devuelve su clave. Archivo `0600` y carpetas `0700`;
    /// el archivo y las carpetas se sincronizan con el disco antes de devolver la clave, para que un corte de luz no
    /// deje en la base una clave sin archivo.
    pub async fn guardar(&self, usuario_id: Uuid, contenido: Vec<u8>) -> Result<String, ErrorApi> {
        let carpeta = self.carpeta()?.to_path_buf();
        // UUID v4 en 32 hex: 122 bits aleatorios del generador seguro del sistema.
        let clave = format!("{usuario_id}/{}.jpg", Uuid::new_v4().simple());
        let ruta = carpeta.join(&clave);
        let ruta_hilo = ruta.clone();
        let escribir = tokio::task::spawn_blocking(move || -> std::io::Result<()> {
            use std::io::Write;
            let del_usuario = carpeta.join(usuario_id.to_string());
            crear_carpeta_privada(&del_usuario)?;
            let mut opciones = std::fs::OpenOptions::new();
            // `create_new`: nunca pisa un archivo que ya exista.
            opciones.write(true).create_new(true);
            #[cfg(unix)]
            std::os::unix::fs::OpenOptionsExt::mode(&mut opciones, 0o600);
            // La limpieza de borrados quita la carpeta del usuario si se queda vacía; si lo hace justo entre crearla
            // y abrir el archivo, se vuelve a crear una vez (dentro, el archivo ya impide que se borre).
            let mut f = match opciones.open(&ruta_hilo) {
                Err(e) if e.kind() == std::io::ErrorKind::NotFound => {
                    crear_carpeta_privada(&del_usuario)?;
                    opciones.open(&ruta_hilo)?
                }
                otro => otro?,
            };
            f.write_all(&contenido)?;
            f.sync_all()?;
            // La entrada del archivo en su carpeta, y la de la carpeta del usuario por si se acaba de crear.
            sincronizar_carpeta(&del_usuario)?;
            sincronizar_carpeta(&carpeta)
        });
        let resultado = escribir.await.unwrap_or_else(|e| Err(std::io::Error::other(e)));
        if let Err(e) = resultado {
            tracing::error!(error = %e, "no se pudo guardar un archivo en el almacén");
            let _ = tokio::fs::remove_file(&ruta).await;
            return Err(ErrorApi::Interno);
        }
        Ok(clave)
    }

    /// Borra del disco un archivo que nunca llegó a estar en la base. Si falla, queda huérfano: no se puede descargar,
    /// porque la descarga comprueba que la clave está en uso.
    pub async fn borrar_sin_usar(&self, clave: &str) {
        if let (Ok(carpeta), true) = (self.carpeta(), clave_valida(clave))
            && let Err(e) = tokio::fs::remove_file(carpeta.join(clave)).await
            && e.kind() != std::io::ErrorKind::NotFound
        {
            tracing::warn!(error = %e, "no se pudo borrar un archivo del almacén");
        }
    }

    /// Borra del disco los archivos apuntados en `archivos_por_borrar` (los que han dejado de usarse) y quita de la
    /// lista los que ya no están. Lo que falle se queda en la lista y se reintenta la próxima vez (al arrancar, cada
    /// hora y en cada cambio de foto). Va por tandas y sigue después de lo que falla, para que unos pocos archivos
    /// que no se pueden borrar no atasquen a los demás. Nunca falla: es limpieza.
    pub async fn borrar_pendientes(&self, pool: &PgPool) {
        let Ok(carpeta) = self.carpeta() else {
            return;
        };
        const TANDA: i64 = 100;
        let mut despues_de = String::new();
        loop {
            let claves: Vec<String> = match sqlx::query_scalar(
                "SELECT clave FROM archivos_por_borrar WHERE clave > $1 ORDER BY clave LIMIT $2",
            )
            .bind(&despues_de)
            .bind(TANDA)
            .fetch_all(pool)
            .await
            {
                Ok(c) => c,
                Err(e) => {
                    tracing::warn!(error = %e, "no se pudo leer la lista de archivos por borrar");
                    return;
                }
            };
            let ultima_tanda = (claves.len() as i64) < TANDA;
            for clave in claves {
                despues_de.clone_from(&clave);
                if clave_valida(&clave) {
                    let ruta = carpeta.join(&clave);
                    match tokio::fs::remove_file(&ruta).await {
                        Ok(()) => {
                            // La carpeta del usuario, si se ha quedado vacía (si no, no se borra).
                            if let Some(del_usuario) = ruta.parent() {
                                let _ = tokio::fs::remove_dir(del_usuario).await;
                            }
                        }
                        Err(e) if e.kind() == std::io::ErrorKind::NotFound => {}
                        Err(e) => {
                            tracing::warn!(error = %e, "no se pudo borrar un archivo del almacén; se reintentará");
                            continue;
                        }
                    }
                }
                if let Err(e) = sqlx::query("DELETE FROM archivos_por_borrar WHERE clave = $1")
                    .bind(&clave)
                    .execute(pool)
                    .await
                {
                    tracing::warn!(error = %e, "no se pudo quitar un archivo de la lista de borrados");
                }
            }
            if ultima_tanda {
                return;
            }
        }
    }

    fn firma(&self, clave: &str, caduca: i64) -> HmacSha256 {
        let mut mac = HmacSha256::new_from_slice(self.clave.as_slice()).expect("HMAC admite cualquier clave");
        mac.update(format!("v1\n{clave}\n{caduca}").as_bytes());
        mac
    }

    /// URL firmada para descargar un archivo, válida `MINUTOS_URL` minutos.
    ///
    /// Es **relativa a la dirección base del servidor** y no empieza por `/` (`api/archivos/...`): el cliente la une a
    /// la base que ya usa para la API (`https://casa.ejemplo/` o `https://ejemplo/systauto/`), así funciona también
    /// detrás de un proxy con prefijo o del ingress de Home Assistant.
    pub fn url_firmada(&self, clave: &str) -> String {
        self.url_firmada_hasta(clave, Utc::now() + Duration::minutes(MINUTOS_URL))
    }

    pub fn url_firmada_hasta(&self, clave: &str, caduca: DateTime<Utc>) -> String {
        let caduca = caduca.timestamp();
        let firma = hex(&self.firma(clave, caduca).finalize().into_bytes());
        format!("api/archivos/{clave}?caduca={caduca}&firma={firma}")
    }

    /// Si la firma es de esta clave y este momento, y aún no ha caducado. Compara en tiempo constante.
    fn firma_valida(&self, clave: &str, caduca: i64, firma: &str) -> bool {
        let Some(firma) = desde_hex(firma) else {
            return false;
        };
        caduca > Utc::now().timestamp() && self.firma(clave, caduca).verify_slice(&firma).is_ok()
    }

    /// Comprueba, reduce, gira y vuelve a codificar una foto subida (ver `preparar_foto`). El turno se suelta cuando
    /// termina el trabajo, no cuando se cancela la petición.
    pub async fn preparar_foto(&self, turno: Turno, contenido: Bytes) -> Result<Vec<u8>, ErrorApi> {
        tokio::task::spawn_blocking(move || {
            let resultado = preparar_foto(&contenido);
            drop(turno);
            resultado
        })
        .await
        .map_err(|_| ErrorApi::Interno)?
    }
}

/// Lee el cuerpo de una subida con un máximo de bytes: 413 si se pasa, 400 si se corta.
pub async fn leer_subida(cuerpo: Body, max: usize) -> Result<Bytes, ErrorApi> {
    con_plazo(axum::body::to_bytes(cuerpo, max), PLAZO_SUBIDA).await
}

/// Lo más que puede tardar en llegar el cuerpo de una subida. Se lee con el turno de fotos cogido, así que una
/// conexión lenta o colgada no puede quedárselo más que esto.
pub const PLAZO_SUBIDA: std::time::Duration = std::time::Duration::from_secs(60);

async fn con_plazo(
    lectura: impl std::future::Future<Output = Result<Bytes, axum::Error>>,
    plazo: std::time::Duration,
) -> Result<Bytes, ErrorApi> {
    let Ok(leido) = tokio::time::timeout(plazo, lectura).await else {
        return Err(ErrorApi::NoValida("la subida tardó demasiado"));
    };
    match leido {
        Ok(b) => Ok(b),
        Err(e) => {
            let demasiado = std::error::Error::source(&e).is_some_and(|f| f.is::<http_body_util::LengthLimitError>());
            Err(if demasiado {
                ErrorApi::DemasiadoGrande("el archivo supera el tamaño máximo")
            } else {
                ErrorApi::NoValida("no se pudo leer el archivo")
            })
        }
    }
}

/// Crea una carpeta (y las que falten) solo para el usuario del servidor: `0700` en Unix.
fn crear_carpeta_privada(carpeta: &Path) -> std::io::Result<()> {
    let mut b = std::fs::DirBuilder::new();
    b.recursive(true);
    #[cfg(unix)]
    std::os::unix::fs::DirBuilderExt::mode(&mut b, 0o700);
    b.create(carpeta)
}

/// Lleva al disco la lista de archivos de una carpeta (en Unix; en otros sistemas no hace nada).
fn sincronizar_carpeta(carpeta: &Path) -> std::io::Result<()> {
    #[cfg(unix)]
    std::fs::File::open(carpeta)?.sync_all()?;
    #[cfg(not(unix))]
    let _ = carpeta;
    Ok(())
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
    limites.max_alloc = Some(MEMORIA_MAX_DECODIFICADOR);
    lector.limits(limites);
    let mut decodificador = lector.into_decoder().map_err(|_| NO_SE_LEE)?;
    // `from_decoder` reserva los píxeles sin mirar `max_alloc`: se comprueba aquí, antes de reservar nada.
    if decodificador.total_bytes() > MEMORIA_MAX_PIXELES {
        return Err(NO_SE_LEE);
    }
    // Sin orientación legible, la foto se deja como viene.
    let orientacion = decodificador.orientation().ok();
    let mut foto = DynamicImage::from_decoder(decodificador).map_err(|_| NO_SE_LEE)?;
    // Primero se reduce y después se gira: girar la foto entera duplicaría el pico de memoria. Como el límite es
    // igual de ancho que de alto, el tamaño final es el mismo en cualquier orden.
    if foto.width() > LADO_MAX_FOTO || foto.height() > LADO_MAX_FOTO {
        foto = foto.resize(LADO_MAX_FOTO, LADO_MAX_FOTO, image::imageops::FilterType::Triangle);
    }
    if let Some(o) = orientacion {
        foto.apply_orientation(o);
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
    // Una URL dada antes de cambiar o quitar la foto deja de servir aunque el archivo aún no se haya borrado.
    // (Cuando haya documentos, se mirará también su tabla.)
    let en_uso: bool = sqlx::query_scalar("SELECT EXISTS (SELECT 1 FROM vehiculos WHERE foto = $1)")
        .bind(&clave)
        .fetch_one(&estado.pool)
        .await?;
    if !en_uso {
        return Err(ErrorApi::NoEncontrado);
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

    #[tokio::test]
    async fn una_subida_colgada_suelta_el_turno() {
        // Un cuerpo que no llega nunca (una conexión colgada).
        let r = con_plazo(std::future::pending(), std::time::Duration::from_millis(50)).await;
        assert!(matches!(r, Err(ErrorApi::NoValida(_))));
    }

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
