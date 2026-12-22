//! Configuración por variables de entorno, con valores por defecto seguros.

use std::fmt;
use std::net::SocketAddr;
use std::path::PathBuf;

/// Dirección por defecto: solo el propio equipo. La imagen de Docker la cambia a `0.0.0.0:8080`, porque dentro de un
/// contenedor hace falta escuchar en todas las interfaces y es Docker quien decide qué puerto se publica.
pub const DIRECCION_POR_DEFECTO: &str = "127.0.0.1:8080";
const MAX_CONEXIONES_POR_DEFECTO: u32 = 10;
/// Tamaño máximo de una subida (foto o documento), en MB.
pub const MAX_SUBIDA_MB_POR_DEFECTO: usize = 15;

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum FormatoLog {
    Texto,
    Json,
}

#[derive(Clone)]
pub struct Config {
    /// Dirección y puerto donde escucha el servidor.
    pub direccion: SocketAddr,
    /// Cadena de conexión de Postgres. Lleva la contraseña: nunca se imprime (ver `Debug`).
    pub url_base_de_datos: String,
    /// Contraseña de Postgres aparte de la URL (opcional). Así puede llevar cualquier carácter (`/`, `@`, `%`…) sin
    /// tener que codificarla para una URL. Si está, sustituye a la de la URL.
    pub contrasena_base_de_datos: Option<String>,
    pub max_conexiones: u32,
    /// Dirección de la página que se abre dentro de Home Assistant (ingress). Solo la pone la app de Home Assistant;
    /// con ella, la primera cuenta se crea solo desde esa página (ver `ingress.rs`).
    pub direccion_ingress: Option<SocketAddr>,
    /// Archivo `index.html` de la web compilada. Obligatorio con `direccion_ingress`, que es quien la sirve por ahora.
    pub web: Option<PathBuf>,
    /// Filtro de logs al estilo de `RUST_LOG` (por ejemplo `info` o `systauto=debug`).
    pub filtro_log: String,
    pub formato_log: FormatoLog,
    /// Si cualquiera puede crearse una cuenta. La primera cuenta (la de administración) se puede crear siempre.
    pub registro_abierto: bool,
    /// Carpeta donde se guardan fotos y documentos. Sin ella, no se pueden subir.
    pub almacen: Option<PathBuf>,
    /// Tamaño máximo de una subida, en MB.
    pub max_subida_mb: usize,
}

// A mano, para que la cadena de conexión (con su contraseña) no salga nunca en un log ni en un error.
impl fmt::Debug for Config {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.debug_struct("Config")
            .field("direccion", &self.direccion)
            .field("url_base_de_datos", &"<oculta>")
            .field(
                "contrasena_base_de_datos",
                &self.contrasena_base_de_datos.as_ref().map(|_| "<oculta>"),
            )
            .field("max_conexiones", &self.max_conexiones)
            .field("direccion_ingress", &self.direccion_ingress)
            .field("web", &self.web)
            .field("filtro_log", &self.filtro_log)
            .field("formato_log", &self.formato_log)
            .field("registro_abierto", &self.registro_abierto)
            .field("almacen", &self.almacen)
            .field("max_subida_mb", &self.max_subida_mb)
            .finish()
    }
}

#[derive(Debug, PartialEq, Eq)]
pub enum ErrorConfig {
    Falta(&'static str),
    NoValida { variable: &'static str, motivo: String },
}

impl fmt::Display for ErrorConfig {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            ErrorConfig::Falta(v) => write!(f, "falta la variable de entorno {v}"),
            // El motivo nunca incluye el valor: podría ser un secreto.
            ErrorConfig::NoValida { variable, motivo } => write!(f, "{variable} no es válida: {motivo}"),
        }
    }
}

impl std::error::Error for ErrorConfig {}

impl Config {
    /// Lee la configuración de las variables de entorno del proceso.
    pub fn desde_entorno() -> Result<Self, ErrorConfig> {
        Self::desde(|nombre| std::env::var(nombre).ok())
    }

    /// Lee la configuración con una función de consulta (para poder probarla sin tocar el entorno).
    pub fn desde(leer: impl Fn(&str) -> Option<String>) -> Result<Self, ErrorConfig> {
        let leer_tal_cual = |nombre: &str| leer(nombre).filter(|v| !v.is_empty());
        let leer = |nombre: &str| leer(nombre).map(|v| v.trim().to_owned()).filter(|v| !v.is_empty());

        let url_base_de_datos = leer("SYSTAUTO_DATABASE_URL").ok_or(ErrorConfig::Falta("SYSTAUTO_DATABASE_URL"))?;
        if !(url_base_de_datos.starts_with("postgres://") || url_base_de_datos.starts_with("postgresql://")) {
            return Err(ErrorConfig::NoValida {
                variable: "SYSTAUTO_DATABASE_URL",
                motivo: "tiene que empezar por postgres:// o postgresql://".into(),
            });
        }

        let direccion = leer("SYSTAUTO_ADDRESS")
            .unwrap_or_else(|| DIRECCION_POR_DEFECTO.into())
            .parse()
            .map_err(|_| ErrorConfig::NoValida {
                variable: "SYSTAUTO_ADDRESS",
                motivo: "se espera IP:puerto, por ejemplo 127.0.0.1:8080".into(),
            })?;

        let direccion_ingress = leer("SYSTAUTO_ADDRESS_INGRESS")
            .map(|v| {
                v.parse().map_err(|_| ErrorConfig::NoValida {
                    variable: "SYSTAUTO_ADDRESS_INGRESS",
                    motivo: "se espera IP:puerto, por ejemplo 0.0.0.0:8099".into(),
                })
            })
            .transpose()?;
        let web = leer("SYSTAUTO_WEB").map(PathBuf::from);
        if direccion_ingress.is_some() && web.is_none() {
            return Err(ErrorConfig::NoValida {
                variable: "SYSTAUTO_WEB",
                motivo: "hace falta con SYSTAUTO_ADDRESS_INGRESS: el index.html de la web compilada".into(),
            });
        }

        let max_conexiones = match leer("SYSTAUTO_DB_MAX_CONNECTIONS") {
            None => MAX_CONEXIONES_POR_DEFECTO,
            Some(v) => v
                .parse()
                .ok()
                .filter(|n| (1..=100).contains(n))
                .ok_or(ErrorConfig::NoValida {
                    variable: "SYSTAUTO_DB_MAX_CONNECTIONS",
                    motivo: "se espera un número entre 1 y 100".into(),
                })?,
        };

        let formato_log = match leer("SYSTAUTO_LOG_FORMAT").as_deref() {
            None | Some("texto") | Some("text") => FormatoLog::Texto,
            Some("json") => FormatoLog::Json,
            Some(_) => {
                return Err(ErrorConfig::NoValida {
                    variable: "SYSTAUTO_LOG_FORMAT",
                    motivo: "se espera texto o json".into(),
                });
            }
        };

        let registro_abierto = match leer("SYSTAUTO_REGISTRO_ABIERTO").map(|v| v.to_lowercase()).as_deref() {
            None | Some("false") | Some("no") | Some("0") => false,
            Some("true") | Some("si") | Some("sí") | Some("1") => true,
            Some(_) => {
                return Err(ErrorConfig::NoValida {
                    variable: "SYSTAUTO_REGISTRO_ABIERTO",
                    motivo: "se espera true o false".into(),
                });
            }
        };

        let almacen = leer("SYSTAUTO_ALMACEN").map(PathBuf::from);
        if almacen.as_ref().is_some_and(|c| !c.is_absolute()) {
            return Err(ErrorConfig::NoValida {
                variable: "SYSTAUTO_ALMACEN",
                motivo: "se espera una ruta absoluta, por ejemplo /datos".into(),
            });
        }
        let max_subida_mb = match leer("SYSTAUTO_MAX_SUBIDA_MB") {
            None => MAX_SUBIDA_MB_POR_DEFECTO,
            Some(v) => v
                .parse()
                .ok()
                .filter(|n| (1..=100).contains(n))
                .ok_or(ErrorConfig::NoValida {
                    variable: "SYSTAUTO_MAX_SUBIDA_MB",
                    motivo: "se espera un número entre 1 y 100".into(),
                })?,
        };

        Ok(Config {
            direccion,
            url_base_de_datos,
            // Sin recortar espacios: son parte válida de una contraseña.
            contrasena_base_de_datos: leer_tal_cual("SYSTAUTO_DATABASE_PASSWORD"),
            max_conexiones,
            direccion_ingress,
            web,
            filtro_log: leer("SYSTAUTO_LOG").unwrap_or_else(|| "info".into()),
            formato_log,
            registro_abierto,
            almacen,
            max_subida_mb,
        })
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::collections::HashMap;

    fn con(pares: &[(&str, &str)]) -> Result<Config, ErrorConfig> {
        let mapa: HashMap<String, String> = pares.iter().map(|(k, v)| (k.to_string(), v.to_string())).collect();
        Config::desde(|k| mapa.get(k).cloned())
    }

    const URL: &str = "postgres://usuario:secreto@localhost/systauto";

    #[test]
    fn valores_por_defecto_seguros() {
        let c = con(&[("SYSTAUTO_DATABASE_URL", URL)]).unwrap();
        assert_eq!(c.direccion.to_string(), "127.0.0.1:8080");
        assert_eq!(c.max_conexiones, 10);
        assert_eq!(c.direccion_ingress, None);
        assert_eq!(c.web, None);
        assert_eq!(c.filtro_log, "info");
        assert_eq!(c.formato_log, FormatoLog::Texto);
        assert!(!c.registro_abierto);
        assert_eq!(c.almacen, None);
        assert_eq!(c.max_subida_mb, 15);
    }

    #[test]
    fn almacen_y_tamano_de_subida() {
        let c = con(&[
            ("SYSTAUTO_DATABASE_URL", URL),
            ("SYSTAUTO_ALMACEN", "/datos"),
            ("SYSTAUTO_MAX_SUBIDA_MB", "20"),
        ])
        .unwrap();
        assert_eq!(c.almacen.as_deref(), Some(std::path::Path::new("/datos")));
        assert_eq!(c.max_subida_mb, 20);
        assert!(con(&[("SYSTAUTO_DATABASE_URL", URL), ("SYSTAUTO_ALMACEN", "datos")]).is_err());
        assert!(con(&[("SYSTAUTO_DATABASE_URL", URL), ("SYSTAUTO_MAX_SUBIDA_MB", "0")]).is_err());
        assert!(con(&[("SYSTAUTO_DATABASE_URL", URL), ("SYSTAUTO_MAX_SUBIDA_MB", "500")]).is_err());
    }

    #[test]
    fn sin_base_de_datos_no_arranca() {
        assert_eq!(con(&[]).unwrap_err(), ErrorConfig::Falta("SYSTAUTO_DATABASE_URL"));
        assert_eq!(
            con(&[("SYSTAUTO_DATABASE_URL", "  ")]).unwrap_err(),
            ErrorConfig::Falta("SYSTAUTO_DATABASE_URL")
        );
    }

    #[test]
    fn rechaza_valores_no_validos() {
        assert!(con(&[("SYSTAUTO_DATABASE_URL", "mysql://x")]).is_err());
        assert!(con(&[("SYSTAUTO_DATABASE_URL", URL), ("SYSTAUTO_ADDRESS", "8080")]).is_err());
        assert!(con(&[("SYSTAUTO_DATABASE_URL", URL), ("SYSTAUTO_ADDRESS_INGRESS", "8099")]).is_err());
        assert!(
            con(&[
                ("SYSTAUTO_DATABASE_URL", URL),
                ("SYSTAUTO_ADDRESS_INGRESS", "0.0.0.0:8099")
            ])
            .is_err()
        );
        assert!(con(&[("SYSTAUTO_DATABASE_URL", URL), ("SYSTAUTO_DB_MAX_CONNECTIONS", "0")]).is_err());
        assert!(con(&[("SYSTAUTO_DATABASE_URL", URL), ("SYSTAUTO_LOG_FORMAT", "xml")]).is_err());
        assert!(con(&[("SYSTAUTO_DATABASE_URL", URL), ("SYSTAUTO_REGISTRO_ABIERTO", "quizá")]).is_err());
    }

    #[test]
    fn lee_valores_propios() {
        let c = con(&[
            ("SYSTAUTO_DATABASE_URL", URL),
            ("SYSTAUTO_ADDRESS", "0.0.0.0:9000"),
            ("SYSTAUTO_ADDRESS_INGRESS", "0.0.0.0:8099"),
            ("SYSTAUTO_WEB", "/web/index.html"),
            ("SYSTAUTO_DB_MAX_CONNECTIONS", "5"),
            ("SYSTAUTO_LOG", "systauto=debug"),
            ("SYSTAUTO_LOG_FORMAT", "json"),
            ("SYSTAUTO_REGISTRO_ABIERTO", "TRUE"),
        ])
        .unwrap();
        assert_eq!(c.direccion.port(), 9000);
        assert_eq!(c.direccion_ingress.unwrap().port(), 8099);
        assert_eq!(c.max_conexiones, 5);
        assert_eq!(c.filtro_log, "systauto=debug");
        assert_eq!(c.formato_log, FormatoLog::Json);
        assert!(c.registro_abierto);
    }

    #[test]
    fn contrasena_aparte_tal_cual() {
        let c = con(&[("SYSTAUTO_DATABASE_URL", URL)]).unwrap();
        assert_eq!(c.contrasena_base_de_datos, None);
        let c = con(&[
            ("SYSTAUTO_DATABASE_URL", URL),
            ("SYSTAUTO_DATABASE_PASSWORD", " a/b@c%20 "),
        ])
        .unwrap();
        assert_eq!(c.contrasena_base_de_datos.as_deref(), Some(" a/b@c%20 "));
        assert!(!format!("{c:?}").contains("a/b"));
    }

    #[test]
    fn la_contrasena_no_sale_en_debug_ni_en_errores() {
        let c = con(&[("SYSTAUTO_DATABASE_URL", URL)]).unwrap();
        assert!(!format!("{c:?}").contains("secreto"));
        let e = con(&[("SYSTAUTO_DATABASE_URL", "mysql://u:secreto@h/db")]).unwrap_err();
        assert!(!e.to_string().contains("secreto"));
    }
}
