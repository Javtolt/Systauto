use std::io::{Read, Write};
use std::net::{IpAddr, Ipv4Addr, Ipv6Addr, SocketAddr, TcpStream};
use std::process::ExitCode;
use std::time::Duration;

use systauto::config::{Config, DIRECCION_POR_DEFECTO, FormatoLog};
use systauto::{Estado, app, db, ingress};
use tracing_subscriber::EnvFilter;

#[tokio::main]
async fn main() -> ExitCode {
    // `systauto comprobar-salud`: lo usa el HEALTHCHECK de Docker, porque la imagen no lleva curl.
    if std::env::args().nth(1).as_deref() == Some("comprobar-salud") {
        return comprobar_salud();
    }

    let config = match Config::desde_entorno() {
        Ok(c) => c,
        Err(e) => {
            eprintln!("error de configuración: {e}");
            return ExitCode::FAILURE;
        }
    };
    iniciar_logs(&config);

    match arrancar(config).await {
        Ok(()) => ExitCode::SUCCESS,
        Err(e) => {
            tracing::error!("{e}");
            ExitCode::FAILURE
        }
    }
}

async fn arrancar(config: Config) -> Result<(), String> {
    tracing::info!(version = env!("CARGO_PKG_VERSION"), "arrancando Systauto");
    // Los errores de sqlx no incluyen la contraseña de la cadena de conexión.
    let pool = db::conectar(&config)
        .await
        .map_err(|e| format!("no se pudo conectar a la base de datos: {e}"))?;
    db::migrar(&pool)
        .await
        .map_err(|e| format!("no se pudieron aplicar las migraciones: {e}"))?;
    tracing::info!("base de datos lista");
    if config.registro_abierto {
        tracing::warn!("registro abierto: cualquiera que llegue al servidor puede crearse una cuenta");
    }

    let mut archivos = systauto::archivos::Archivos::nuevos(config.max_subida_mb * 1024 * 1024);
    match &config.almacen {
        Some(carpeta) => {
            archivos = archivos
                .con_carpeta(carpeta.clone())
                .map_err(|e| format!("no se puede escribir en SYSTAUTO_ALMACEN ({}): {e}", carpeta.display()))?;
            tracing::info!(carpeta = %carpeta.display(), "almacén de archivos listo");
            // Borrados del disco que quedaron pendientes (por un fallo o una parada).
            archivos.borrar_pendientes(&pool).await;
        }
        None => tracing::warn!("sin SYSTAUTO_ALMACEN: no se podrán subir fotos ni documentos"),
    }

    let escucha = tokio::net::TcpListener::bind(config.direccion)
        .await
        .map_err(|e| format!("no se pudo escuchar en {}: {e}", config.direccion))?;
    tracing::info!(direccion = %config.direccion, "escuchando");

    // Una sola señal de parada para los dos servidores: así ninguno se corta con peticiones a medias.
    let (avisar_parada, parada) = tokio::sync::watch::channel(false);
    tokio::spawn(async move {
        senal_de_parada().await;
        let _ = avisar_parada.send(true);
    });

    let mut servidor_ingress = None;
    let mut estado = Estado::nuevo(pool.clone(), config.registro_abierto).con_archivos(archivos);
    if let (Some(direccion), Some(web)) = (config.direccion_ingress, &config.web) {
        let web = std::fs::read(web).map_err(|e| format!("no se pudo leer SYSTAUTO_WEB ({}): {e}", web.display()))?;
        estado = estado.con_primera_cuenta_por_ingress();
        let escucha_ingress = tokio::net::TcpListener::bind(direccion)
            .await
            .map_err(|e| format!("no se pudo escuchar en {direccion}: {e}"))?;
        tracing::info!(%direccion, "página de Home Assistant lista");
        let pagina = ingress::app(estado.clone(), ingress::IP_DE_HOME_ASSISTANT, web.into())
            .into_make_service_with_connect_info::<SocketAddr>();
        servidor_ingress = Some(axum::serve(escucha_ingress, pagina).with_graceful_shutdown(esperar(parada.clone())));
    }
    // Cada hora, lo que no se pudo borrar del disco (por ejemplo, con el volumen caído un rato).
    let limpieza = estado.clone();
    tokio::spawn(async move {
        let mut cada_hora = tokio::time::interval(std::time::Duration::from_secs(60 * 60));
        cada_hora.tick().await;
        loop {
            cada_hora.tick().await;
            limpieza.archivos.borrar_pendientes(&limpieza.pool).await;
        }
    });

    let servidor = axum::serve(escucha, app(estado)).with_graceful_shutdown(esperar(parada));
    tokio::try_join!(async { servidor.await }, async {
        match servidor_ingress {
            Some(s) => s.await,
            None => Ok(()),
        }
    })
    .map_err(|e| format!("error del servidor: {e}"))?;

    pool.close().await;
    tracing::info!("parado");
    Ok(())
}

fn iniciar_logs(config: &Config) {
    let filtro = EnvFilter::try_new(&config.filtro_log).unwrap_or_else(|_| EnvFilter::new("info"));
    let base = tracing_subscriber::fmt().with_env_filter(filtro);
    match config.formato_log {
        FormatoLog::Texto => base.init(),
        FormatoLog::Json => base.json().init(),
    }
}

/// Espera a que se avise de la parada.
async fn esperar(mut parada: tokio::sync::watch::Receiver<bool>) {
    // Si quien avisa desaparece, también hay que parar.
    let _ = parada.wait_for(|parar| *parar).await;
}

/// Para con Ctrl+C o con SIGTERM (lo que manda Docker al parar), terminando antes las peticiones en curso.
async fn senal_de_parada() {
    let ctrl_c = async {
        let _ = tokio::signal::ctrl_c().await;
    };
    #[cfg(unix)]
    let terminar = async {
        match tokio::signal::unix::signal(tokio::signal::unix::SignalKind::terminate()) {
            Ok(mut s) => {
                s.recv().await;
            }
            Err(_) => std::future::pending::<()>().await,
        }
    };
    #[cfg(not(unix))]
    let terminar = std::future::pending::<()>();
    tokio::select! {
        _ = ctrl_c => {},
        _ = terminar => {},
    }
    tracing::info!("parando");
}

/// Pide `GET /health` al propio servidor y termina con 0 si responde 200.
fn comprobar_salud() -> ExitCode {
    let mut destino: SocketAddr = std::env::var("SYSTAUTO_ADDRESS")
        .ok()
        .and_then(|v| v.trim().parse().ok())
        .unwrap_or_else(|| DIRECCION_POR_DEFECTO.parse().expect("dirección por defecto válida"));
    // Si escucha en todas las interfaces, se pregunta por la de bucle local.
    if destino.ip().is_unspecified() {
        destino.set_ip(match destino.ip() {
            IpAddr::V4(_) => IpAddr::V4(Ipv4Addr::LOCALHOST),
            IpAddr::V6(_) => IpAddr::V6(Ipv6Addr::LOCALHOST),
        });
    }
    let respuesta = (|| -> std::io::Result<String> {
        let espera = Duration::from_secs(5);
        let mut s = TcpStream::connect_timeout(&destino, espera)?;
        s.set_read_timeout(Some(espera))?;
        s.set_write_timeout(Some(espera))?;
        s.write_all(b"GET /health HTTP/1.0\r\nHost: localhost\r\n\r\n")?;
        let mut primera = [0u8; 12];
        s.read_exact(&mut primera)?;
        Ok(String::from_utf8_lossy(&primera).into_owned())
    })();
    match respuesta {
        Ok(linea) if linea.starts_with("HTTP/1.") && linea.ends_with(" 200") => ExitCode::SUCCESS,
        _ => ExitCode::FAILURE,
    }
}
