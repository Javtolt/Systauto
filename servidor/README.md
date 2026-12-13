# Servidor

Servidor de Systauto en Rust (Axum + SQLx) con Postgres. Por ahora solo arranca, aplica las migraciones y responde
a `GET /health`; las funciones de producto llegan cuando se cierre el alcance de la primera versión.

## Probarlo con Docker

Desde la raíz del repositorio:

```sh
cp .env.example .env        # y pon una contraseña larga en POSTGRES_PASSWORD
docker compose up -d --build
curl http://localhost:8080/health   # {"estado":"ok","base_de_datos":"ok","version":"0.1.0"}
```

## Desarrollar

Hace falta Rust (la versión la fija `rust-toolchain.toml`) y un Postgres de pruebas al que se pueda conectar un
usuario con permiso para crear bases (las pruebas crean una por prueba y la borran).

```sh
export DATABASE_URL=postgres://usuario:contraseña@localhost:5432/postgres   # para las pruebas
cargo fmt --check && cargo clippy --all-targets -- -D warnings && cargo test

SYSTAUTO_DATABASE_URL=postgres://usuario:contraseña@localhost:5432/systauto cargo run
```

## Configuración

| Variable | Por defecto | Qué es |
| --- | --- | --- |
| `SYSTAUTO_DATABASE_URL` | (obligatoria) | Cadena de conexión de Postgres. Nunca sale en los logs |
| `SYSTAUTO_DATABASE_PASSWORD` | (ninguna) | Contraseña de Postgres aparte de la URL; si está, manda sobre la de la URL. Admite cualquier carácter |
| `SYSTAUTO_ADDRESS` | `127.0.0.1:8080` (en Docker, `0.0.0.0:8080`) | Dónde escucha |
| `SYSTAUTO_DB_MAX_CONNECTIONS` | `10` | Conexiones a la vez con la base (1-100) |
| `SYSTAUTO_LOG` | `info` | Nivel de logs (`error`, `warn`, `info`, `debug` o por módulo: `systauto=debug`) |
| `SYSTAUTO_LOG_FORMAT` | `texto` | `texto` o `json` |

## Migraciones

En `migrations/`, numeradas (`0002_algo.sql`…). Van dentro del binario y se aplican solas al arrancar. **Una
migración publicada no se edita nunca**: se corrige con otra nueva.
