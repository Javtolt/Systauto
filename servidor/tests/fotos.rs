//! Foto de cada vehículo: permisos, tipo y tamaño, metadatos fuera y URL firmadas. Imágenes generadas en la prueba.

mod comun;

use std::io::Cursor;
use std::path::{Path, PathBuf};

use axum::http::{Method, StatusCode};
use comun::Api;
use image::{ImageFormat, RgbImage, RgbaImage};
use serde_json::{Value, json};
use sqlx::PgPool;

const MAX_SUBIDA: usize = 2 * 1024 * 1024;

/// A con un vehículo; B sin acceso; L con lectura; E con edición.
struct Prueba {
    api: Api,
    carpeta: PathBuf,
    a: String,
    b: String,
    l: String,
    e: String,
    vehiculo: String,
}

impl Drop for Prueba {
    fn drop(&mut self) {
        let _ = std::fs::remove_dir_all(&self.carpeta);
    }
}

async fn preparar(pool: PgPool) -> Prueba {
    let (api, carpeta) = Api::con_almacen(pool, MAX_SUBIDA);
    let a = api.cuenta_con_sesion("a@ejemplo.test").await;
    let b = api.cuenta_con_sesion("b@ejemplo.test").await;
    let l = api.cuenta_con_sesion("l@ejemplo.test").await;
    let e = api.cuenta_con_sesion("e@ejemplo.test").await;
    let vehiculo = api.vehiculo(&a, json!({ "nombre": "Coche de A" })).await;
    api.compartir(&vehiculo, "l@ejemplo.test", "lectura").await;
    api.compartir(&vehiculo, "e@ejemplo.test", "edicion").await;
    Prueba {
        api,
        carpeta,
        a,
        b,
        l,
        e,
        vehiculo,
    }
}

fn codificar(img: image::DynamicImage, formato: ImageFormat) -> Vec<u8> {
    let mut salida = Cursor::new(Vec::new());
    img.write_to(&mut salida, formato).unwrap();
    salida.into_inner()
}

/// Foto JPEG de `ancho` × `alto` con un bloque EXIF que dice «girar 90°» y lleva un texto que no debe guardarse.
fn jpeg_con_exif(ancho: u32, alto: u32) -> Vec<u8> {
    let jpeg = codificar(
        RgbImage::from_pixel(ancho, alto, image::Rgb([200, 30, 30])).into(),
        ImageFormat::Jpeg,
    );
    // TIFF little endian con un solo dato: Orientation (0x0112) = 6 (girar 90° a la derecha).
    let mut tiff = b"II*\0\x08\0\0\0\x01\0\x12\x01\x03\0\x01\0\0\0\x06\0\0\0\0\0\0\0".to_vec();
    tiff.extend_from_slice(b"GPS-SECRETO 40.4168N 3.7038W");
    let mut app1 = b"Exif\0\0".to_vec();
    app1.extend_from_slice(&tiff);
    let largo = u16::try_from(app1.len() + 2).unwrap();
    let mut salida = jpeg[..2].to_vec(); // SOI
    salida.extend_from_slice(&[0xFF, 0xE1]);
    salida.extend_from_slice(&largo.to_be_bytes());
    salida.extend_from_slice(&app1);
    salida.extend_from_slice(&jpeg[2..]);
    salida
}

/// CRC-32 de PNG (para fabricar cabeceras válidas).
fn crc32(datos: &[u8]) -> u32 {
    let mut crc = 0xFFFF_FFFFu32;
    for &b in datos {
        crc ^= u32::from(b);
        for _ in 0..8 {
            crc = if crc & 1 != 0 {
                (crc >> 1) ^ 0xEDB8_8320
            } else {
                crc >> 1
            };
        }
    }
    !crc
}

/// Un PNG de 1 × 1 cuya cabecera dice medir `ancho` × `alto`, con esa profundidad y tipo de color (CRC correcto).
fn png_que_dice_medir(ancho: u32, alto: u32, bits: u8, color: u8) -> Vec<u8> {
    let mut png = codificar(RgbImage::new(1, 1).into(), ImageFormat::Png);
    png[16..20].copy_from_slice(&ancho.to_be_bytes());
    png[20..24].copy_from_slice(&alto.to_be_bytes());
    png[24] = bits;
    png[25] = color;
    let crc = crc32(&png[12..29]);
    png[29..33].copy_from_slice(&crc.to_be_bytes());
    png
}

fn contiene(pajar: &[u8], aguja: &[u8]) -> bool {
    pajar.windows(aguja.len()).any(|w| w == aguja)
}

fn archivos_en(carpeta: &Path) -> Vec<PathBuf> {
    let mut todos = Vec::new();
    for usuario in std::fs::read_dir(carpeta).unwrap() {
        for archivo in std::fs::read_dir(usuario.unwrap().path()).unwrap() {
            todos.push(archivo.unwrap().path());
        }
    }
    todos
}

impl Prueba {
    async fn poner(&self, token: &str, foto: Vec<u8>) -> (StatusCode, Value) {
        let (codigo, _, cuerpo) = self
            .api
            .pedir_bytes(
                Method::PUT,
                &format!("/api/vehiculos/{}/foto", self.vehiculo),
                Some(token),
                foto,
            )
            .await;
        (codigo, serde_json::from_slice(&cuerpo).unwrap_or(Value::Null))
    }

    async fn ver(&self, token: &str) -> (StatusCode, Value) {
        self.api
            .pedir(
                Method::GET,
                &format!("/api/vehiculos/{}", self.vehiculo),
                Some(token),
                None,
            )
            .await
    }

    /// Las URL de las fotos son relativas a la base del servidor (aquí, la raíz).
    async fn descargar(&self, url: &str) -> (StatusCode, axum::http::HeaderMap, Vec<u8>) {
        assert!(!url.starts_with('/'), "relativa a la base: {url}");
        self.api
            .pedir_bytes(Method::GET, &format!("/{url}"), None, Vec::new())
            .await
    }
}

#[sqlx::test]
async fn poner_ver_y_descargar_sin_metadatos(pool: PgPool) {
    let p = preparar(pool).await;
    let (codigo, v) = p.ver(&p.a).await;
    assert_eq!(codigo, StatusCode::OK);
    assert_eq!(v["foto_url"], Value::Null);
    assert_eq!(v["foto_cambiada_en"], Value::Null);
    assert!(v.get("foto").is_none(), "la clave del almacén no sale en la API");

    let (codigo, v) = p.poner(&p.a, jpeg_con_exif(40, 20)).await;
    assert_eq!(codigo, StatusCode::OK, "{v}");
    let url = v["foto_url"].as_str().unwrap().to_owned();
    assert!(
        url.starts_with("api/archivos/"),
        "sin / delante, para servidores con prefijo"
    );
    assert!(v["foto_cambiada_en"].is_string());

    // Se descarga sin sesión, solo con la URL firmada.
    let (codigo, cabeceras, foto) = p.descargar(&url).await;
    assert_eq!(codigo, StatusCode::OK);
    assert_eq!(cabeceras["content-type"], "image/jpeg");
    assert_eq!(cabeceras["x-content-type-options"], "nosniff");
    assert!(!contiene(&foto, b"Exif"), "sin EXIF");
    assert!(!contiene(&foto, b"GPS-SECRETO"), "sin la ubicación");
    // Girada según su orientación: 40 × 20 pasa a 20 × 40.
    let img = image::load_from_memory_with_format(&foto, ImageFormat::Jpeg).unwrap();
    assert_eq!((img.width(), img.height()), (20, 40));

    // Quien tiene lectura la ve; en la lista también sale.
    let (_, v) = p.ver(&p.l).await;
    assert!(v["foto_url"].is_string());
    let (_, lista) = p.api.pedir(Method::GET, "/api/vehiculos", Some(&p.a), None).await;
    assert!(lista[0]["foto_url"].is_string());
}

#[sqlx::test]
async fn permisos(pool: PgPool) {
    let p = preparar(pool).await;
    let png = codificar(RgbImage::new(8, 8).into(), ImageFormat::Png);
    // B no sabe ni que existe; quien solo lee no puede cambiarla.
    assert_eq!(p.poner(&p.b, png.clone()).await.0, StatusCode::NOT_FOUND);
    assert_eq!(p.poner(&p.l, png.clone()).await.0, StatusCode::FORBIDDEN);
    let ruta = format!("/api/vehiculos/{}/foto", p.vehiculo);
    let (c, _, _) = p.api.pedir_bytes(Method::DELETE, &ruta, Some(&p.b), vec![]).await;
    assert_eq!(c, StatusCode::NOT_FOUND);
    let (c, _, _) = p.api.pedir_bytes(Method::DELETE, &ruta, Some(&p.l), vec![]).await;
    assert_eq!(c, StatusCode::FORBIDDEN);
    // Sin sesión, nada.
    let (c, _, _) = p.api.pedir_bytes(Method::PUT, &ruta, None, png.clone()).await;
    assert_eq!(c, StatusCode::UNAUTHORIZED);
    assert!(!p.carpeta.join(p.api.id_de("a@ejemplo.test").await.to_string()).exists());

    // Con edición sí, y el archivo va a la carpeta del propietario (A), no a la de quien la sube.
    let (codigo, v) = p.poner(&p.e, png).await;
    assert_eq!(codigo, StatusCode::OK, "{v}");
    let a = p.api.id_de("a@ejemplo.test").await.to_string();
    let archivos = archivos_en(&p.carpeta);
    assert_eq!(archivos.len(), 1);
    assert!(archivos[0].starts_with(p.carpeta.join(&a)));
}

#[sqlx::test]
async fn cambiar_y_quitar_borra_el_archivo_anterior(pool: PgPool) {
    let p = preparar(pool).await;
    let (_, v1) = p
        .poner(&p.a, codificar(RgbImage::new(8, 8).into(), ImageFormat::Png))
        .await;
    let url1 = v1["foto_url"].as_str().unwrap().to_owned();
    let (_, v2) = p
        .poner(&p.a, codificar(RgbImage::new(9, 9).into(), ImageFormat::WebP))
        .await;
    let url2 = v2["foto_url"].as_str().unwrap().to_owned();
    assert_eq!(archivos_en(&p.carpeta).len(), 1, "la foto anterior se borra");
    assert_eq!(p.descargar(&url1).await.0, StatusCode::NOT_FOUND);
    assert_eq!(p.descargar(&url2).await.0, StatusCode::OK);

    let ruta = format!("/api/vehiculos/{}/foto", p.vehiculo);
    let (c, _, _) = p.api.pedir_bytes(Method::DELETE, &ruta, Some(&p.a), vec![]).await;
    assert_eq!(c, StatusCode::NO_CONTENT);
    assert!(archivos_en(&p.carpeta).is_empty());
    let (_, v) = p.ver(&p.a).await;
    assert_eq!(v["foto_url"], Value::Null);
    assert!(v["foto_cambiada_en"].is_string(), "las apps ven que se ha quitado");
    // Quitarla otra vez no es un error.
    let (c, _, _) = p.api.pedir_bytes(Method::DELETE, &ruta, Some(&p.a), vec![]).await;
    assert_eq!(c, StatusCode::NO_CONTENT);
}

#[sqlx::test]
async fn borrar_el_vehiculo_borra_la_foto(pool: PgPool) {
    let p = preparar(pool).await;
    p.poner(&p.a, codificar(RgbImage::new(8, 8).into(), ImageFormat::Png))
        .await;
    assert_eq!(archivos_en(&p.carpeta).len(), 1);
    let (c, _) = p
        .api
        .pedir(
            Method::DELETE,
            &format!("/api/vehiculos/{}", p.vehiculo),
            Some(&p.a),
            None,
        )
        .await;
    assert_eq!(c, StatusCode::NO_CONTENT);
    assert!(archivos_en(&p.carpeta).is_empty());
}

#[sqlx::test]
async fn tipo_y_tamano(pool: PgPool) {
    let p = preparar(pool).await;
    let rechazada = |(c, v): (StatusCode, Value)| {
        assert_eq!(c, StatusCode::BAD_REQUEST, "{v}");
        v["error"].as_str().unwrap().to_owned()
    };
    assert!(rechazada(p.poner(&p.a, b"%PDF-1.7 ...".to_vec()).await).contains("JPEG, PNG o WebP"));
    assert!(
        rechazada(
            p.poner(&p.a, b"<svg xmlns='http://www.w3.org/2000/svg'/>".to_vec())
                .await
        )
        .contains("JPEG")
    );
    assert!(rechazada(p.poner(&p.a, b"\0\0\0\x18ftypheic\0\0\0\0mif1heic".to_vec()).await).contains("HEIC"));
    assert!(rechazada(p.poner(&p.a, Vec::new()).await).contains("falta"));
    // Empieza como un JPEG pero no lo es.
    assert!(rechazada(p.poner(&p.a, b"\xFF\xD8\xFF\xE0basura".to_vec()).await).contains("no se puede leer"));
    // Una cabecera de PNG que dice medir 100.000 × 100.000: se rechaza sin intentar reservar la memoria.
    let enorme = png_que_dice_medir(100_000, 100_000, 8, 2);
    assert!(rechazada(p.poner(&p.a, enorme).await).contains("no se puede leer"));
    // Dentro del límite de lado (8000 px) pero RGBA de 16 bits: 512 MB de píxeles. Se rechaza antes de reservarlos.
    let pesada = png_que_dice_medir(8000, 8000, 16, 6);
    assert!(rechazada(p.poner(&p.a, pesada).await).contains("no se puede leer"));
    // Una foto válida de 5200 × 5200 en RGBA de 16 bits (216 MB de píxeles, 200 KB comprimida): sin la
    // comprobación de `total_bytes` se decodificaría entera.
    let valida_pero_pesada = include_bytes!("datos/rgba16-5200.png").to_vec();
    assert!(rechazada(p.poner(&p.a, valida_pero_pesada).await).contains("no se puede leer"));
    // Más grande que el máximo de subida.
    let (c, _) = p.poner(&p.a, vec![0xFF; MAX_SUBIDA + 1]).await;
    assert_eq!(c, StatusCode::PAYLOAD_TOO_LARGE);
    assert!(!p.carpeta.read_dir().unwrap().any(|_| true), "nada guardado");
}

#[sqlx::test]
async fn se_reduce_y_lo_transparente_queda_blanco(pool: PgPool) {
    let p = preparar(pool).await;
    let (_, v) = p
        .poner(&p.a, codificar(RgbaImage::new(3200, 1000).into(), ImageFormat::Png))
        .await;
    let (_, _, foto) = p.descargar(v["foto_url"].as_str().unwrap()).await;
    let img = image::load_from_memory_with_format(&foto, ImageFormat::Jpeg)
        .unwrap()
        .into_rgb8();
    assert_eq!((img.width(), img.height()), (1600, 500));
    assert!(
        img.get_pixel(10, 10).0.iter().all(|&c| c > 240),
        "transparente sobre blanco"
    );

    // Grande y girada: se reduce primero y se gira después; el tamaño final es el mismo.
    let (_, v) = p.poner(&p.a, jpeg_con_exif(3200, 1000)).await;
    let (_, _, foto) = p.descargar(v["foto_url"].as_str().unwrap()).await;
    let img = image::load_from_memory_with_format(&foto, ImageFormat::Jpeg).unwrap();
    assert_eq!((img.width(), img.height()), (500, 1600));
}

#[sqlx::test]
async fn el_permiso_va_antes_de_leer_el_cuerpo(pool: PgPool) {
    let p = preparar(pool).await;
    // Un cuerpo enorme de quien no puede editar no llega a leerse: 404 o 403, no 413.
    let grande = vec![0xFF; MAX_SUBIDA + 1];
    assert_eq!(p.poner(&p.b, grande.clone()).await.0, StatusCode::NOT_FOUND);
    assert_eq!(p.poner(&p.l, grande).await.0, StatusCode::FORBIDDEN);
}

#[cfg(unix)]
#[sqlx::test]
async fn almacen_privado(pool: PgPool) {
    use std::os::unix::fs::PermissionsExt;
    let p = preparar(pool).await;
    p.poner(&p.a, codificar(RgbImage::new(8, 8).into(), ImageFormat::Png))
        .await;
    let modo = |r: &Path| std::fs::metadata(r).unwrap().permissions().mode() & 0o777;
    let archivo = &archivos_en(&p.carpeta)[0];
    assert_eq!(modo(&p.carpeta), 0o700);
    assert_eq!(modo(archivo.parent().unwrap()), 0o700);
    assert_eq!(modo(archivo), 0o600);
}

#[sqlx::test]
async fn un_borrado_que_falla_se_reintenta(pool: PgPool) {
    let p = preparar(pool).await;
    let (_, v) = p
        .poner(&p.a, codificar(RgbImage::new(8, 8).into(), ImageFormat::Png))
        .await;
    let url = v["foto_url"].as_str().unwrap().to_owned();
    // El disco no deja borrarlo: en su sitio hay una carpeta con algo dentro (falla también como root).
    let archivo = archivos_en(&p.carpeta).remove(0);
    std::fs::remove_file(&archivo).unwrap();
    std::fs::create_dir(&archivo).unwrap();
    std::fs::write(archivo.join("x"), b"x").unwrap();

    let ruta = format!("/api/vehiculos/{}/foto", p.vehiculo);
    let (c, _, _) = p.api.pedir_bytes(Method::DELETE, &ruta, Some(&p.a), vec![]).await;
    assert_eq!(c, StatusCode::NO_CONTENT);
    let pendientes: i64 = sqlx::query_scalar("SELECT count(*) FROM archivos_por_borrar")
        .fetch_one(p.api.pool())
        .await
        .unwrap();
    assert_eq!(pendientes, 1, "queda apuntado para reintentarlo");
    // La URL dada antes ya no sirve, aunque el archivo siga en el disco.
    std::fs::remove_dir_all(&archivo).unwrap();
    std::fs::write(&archivo, b"sigue aqui").unwrap();
    assert_eq!(p.descargar(&url).await.0, StatusCode::NOT_FOUND);

    // Al repetir el DELETE se reintenta y ahora sí se borra.
    let (c, _, _) = p.api.pedir_bytes(Method::DELETE, &ruta, Some(&p.a), vec![]).await;
    assert_eq!(c, StatusCode::NO_CONTENT);
    assert!(archivos_en(&p.carpeta).is_empty());
    let pendientes: i64 = sqlx::query_scalar("SELECT count(*) FROM archivos_por_borrar")
        .fetch_one(p.api.pool())
        .await
        .unwrap();
    assert_eq!(pendientes, 0);
}

#[sqlx::test]
async fn url_firmada_manipulada_o_caducada(pool: PgPool) {
    let p = preparar(pool).await;
    let (_, v) = p
        .poner(&p.a, codificar(RgbImage::new(8, 8).into(), ImageFormat::Png))
        .await;
    let url = v["foto_url"].as_str().unwrap().to_owned();
    let (ruta, consulta) = url.split_once('?').unwrap();

    // Sin firma, con otra firma o alargando la caducidad: no vale.
    assert_eq!(p.descargar(ruta).await.0, StatusCode::BAD_REQUEST);
    let otra_firma = format!(
        "{ruta}?{}",
        consulta.replace("firma=", "firma=0").get(..consulta.len()).unwrap()
    );
    assert_eq!(p.descargar(&otra_firma).await.0, StatusCode::FORBIDDEN);
    let caduca: i64 = consulta
        .split('&')
        .find_map(|x| x.strip_prefix("caduca="))
        .unwrap()
        .parse()
        .unwrap();
    let alargada = url.replace(&format!("caduca={caduca}"), &format!("caduca={}", caduca + 3600));
    assert_eq!(p.descargar(&alargada).await.0, StatusCode::FORBIDDEN);
    // La misma firma para la carpeta de otro usuario no vale.
    let b = p.api.id_de("b@ejemplo.test").await.to_string();
    let a = p.api.id_de("a@ejemplo.test").await.to_string();
    assert_eq!(p.descargar(&url.replace(&a, &b)).await.0, StatusCode::FORBIDDEN);
    // Rutas raras no llegan al disco.
    assert_eq!(
        p.descargar(&format!("api/archivos/..%2F..%2Fetc/passwd?{consulta}"))
            .await
            .0,
        StatusCode::NOT_FOUND
    );

    // Una URL firmada en el pasado ya no sirve.
    let clave = ruta.strip_prefix("api/archivos/").unwrap();
    let vieja = p
        .api
        .estado
        .archivos
        .url_firmada_hasta(clave, chrono::Utc::now() - chrono::Duration::seconds(1));
    assert_eq!(p.descargar(&vieja).await.0, StatusCode::FORBIDDEN);
}

#[sqlx::test]
async fn sin_almacen_responde_503(pool: PgPool) {
    let api = Api::nueva(pool, true);
    let a = api.cuenta_con_sesion("a@ejemplo.test").await;
    let v = api.vehiculo(&a, json!({ "nombre": "Coche" })).await;
    let png = codificar(RgbImage::new(8, 8).into(), ImageFormat::Png);
    let (c, _, _) = api
        .pedir_bytes(Method::PUT, &format!("/api/vehiculos/{v}/foto"), Some(&a), png)
        .await;
    assert_eq!(c, StatusCode::SERVICE_UNAVAILABLE);
}

#[sqlx::test]
async fn borrar_la_cuenta_borra_sus_fotos(pool: PgPool) {
    let p = preparar(pool).await;
    p.poner(&p.a, codificar(RgbImage::new(8, 8).into(), ImageFormat::Png))
        .await;
    assert_eq!(archivos_en(&p.carpeta).len(), 1);
    // `DELETE /api/yo` se lleva sus vehículos en cascada; el disparador apunta la foto y se borra del disco.
    let (codigo, _) = p
        .api
        .pedir(
            Method::DELETE,
            "/api/yo",
            Some(&p.a),
            Some(json!({ "contrasena": comun::CONTRASENA })),
        )
        .await;
    assert_eq!(codigo, StatusCode::NO_CONTENT);
    let pendientes: i64 = sqlx::query_scalar("SELECT count(*) FROM archivos_por_borrar")
        .fetch_one(p.api.pool())
        .await
        .unwrap();
    assert_eq!(pendientes, 0);
    assert!(archivos_en(&p.carpeta).is_empty());
    assert_eq!(std::fs::read_dir(&p.carpeta).unwrap().count(), 0, "ni su carpeta");
}

#[sqlx::test]
async fn los_borrados_que_fallan_no_atascan_a_los_demas(pool: PgPool) {
    let p = preparar(pool).await;
    // 150 archivos que no se dejan borrar (en su sitio hay una carpeta con algo dentro), por delante en la lista.
    let atascado = p.carpeta.join("00000000-0000-0000-0000-000000000000");
    for i in 0..150 {
        let clave = format!("00000000-0000-0000-0000-000000000000/{i:032x}.jpg");
        std::fs::create_dir_all(atascado.join(format!("{i:032x}.jpg"))).unwrap();
        std::fs::write(atascado.join(format!("{i:032x}.jpg")).join("x"), b"x").unwrap();
        sqlx::query("INSERT INTO archivos_por_borrar (clave) VALUES ($1)")
            .bind(clave)
            .execute(p.api.pool())
            .await
            .unwrap();
    }
    p.poner(&p.a, codificar(RgbImage::new(8, 8).into(), ImageFormat::Png))
        .await;
    let ruta = format!("/api/vehiculos/{}/foto", p.vehiculo);
    let (c, _, _) = p.api.pedir_bytes(Method::DELETE, &ruta, Some(&p.a), vec![]).await;
    assert_eq!(c, StatusCode::NO_CONTENT);
    // La foto de verdad se ha borrado (y su carpeta, vacía), y los 150 siguen apuntados para reintentarlos.
    let pendientes: i64 = sqlx::query_scalar("SELECT count(*) FROM archivos_por_borrar")
        .fetch_one(p.api.pool())
        .await
        .unwrap();
    assert_eq!(pendientes, 150);
    let carpetas: Vec<_> = std::fs::read_dir(&p.carpeta).unwrap().collect();
    assert_eq!(carpetas.len(), 1, "solo queda la carpeta de los atascados");
}
