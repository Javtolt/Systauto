# Servidor

Servidor de Systauto en Rust (Axum + SQLx) con Postgres. Por ahora tiene cuentas, sesiones, vehículos con
permisos, registros y avisos; el resto de funciones llegan cuando se cierre el alcance de la primera versión.

## La API hasta ahora

Todo en JSON. Las rutas privadas piden la cabecera `Authorization: Bearer <token>`; sin ella, o con un token
caducado, responden 401. Los errores llevan `{"error": "texto"}`.

| Ruta | Qué hace |
| --- | --- |
| `POST /api/cuentas` `{email, contrasena}` | Crea una cuenta. **La primera de la instalación es la de administración**; las demás, solo con `SYSTAUTO_REGISTRO_ABIERTO=true`. Contraseña de 12 caracteres o más |
| `POST /api/sesiones` `{email, contrasena}` | Inicia sesión: devuelve `{token, caduca_en}` (30 días) |
| `DELETE /api/sesiones/actual` | Cierra la sesión del token usado |
| `GET /api/yo` | La cuenta de la sesión |
| `DELETE /api/yo` `{contrasena}` | Borra la cuenta y todo lo suyo, de verdad |
| `GET /api/yo/exportar` | Todos tus datos en JSON |
| `GET /api/vehiculos` | Tus vehículos y los compartidos contigo, cada uno con tu `permiso` |
| `POST /api/vehiculos` | Crea uno. Admite un `id` (UUID) puesto por el móvil: repetir la petición no lo duplica |
| `GET`, `PUT`, `DELETE /api/vehiculos/{id}` | Ver (cualquier permiso), cambiar (propietario o edición) y borrar (solo el propietario) |
| `POST /api/vehiculos/{id}/invitaciones` `{permiso}` | El propietario crea una invitación de un solo uso (`lectura` o `edicion`, 7 días) y manda el `token` a quien quiera |
| `DELETE /api/vehiculos/{id}/invitaciones` | Anula las invitaciones pendientes |
| `POST /api/invitaciones/aceptar` `{token}` | Acepta una invitación con tu sesión |
| `GET /api/vehiculos/{id}/accesos` | Quién más tiene acceso (solo el propietario) |
| `DELETE /api/vehiculos/{id}/accesos/{usuario_id}` | Quitar un acceso (el propietario) o salirte (tú mismo) |
| `GET`, `POST /api/vehiculos/{id}/registros` | Registros del vehículo (del más nuevo al más viejo) y crear uno. `tipo`: `mantenimiento`, `reparacion`, `repostaje`, `gasto` o `lectura`; `fecha` (`AAAA-MM-DD`); `importe_centimos` y `moneda` (si falta, la de la cuenta); `odometro` y `unidad_distancia` (si falta, la del vehículo); `cantidad_milesimas` y `unidad_cantidad` (`l`, `gal_us`, `gal_uk`, `kwh`) |
| `GET`, `PUT`, `DELETE /api/registros/{id}` | Ver, cambiar y borrar un registro. No se puede mover a otro vehículo |
| `GET /api/vehiculos/{id}/consumo` | Consumo de lleno a lleno a partir de los repostajes con `deposito_lleno`: `tramos` y `medias` en l/100 km o kWh/100 km (cualquier permiso) |
| `GET /api/avisos` | Los avisos de todos tus vehículos, primero los vencidos |
| `GET`, `POST /api/vehiculos/{id}/avisos` | Avisos del vehículo y crear uno. `tipo`: `mantenimiento`, `itv`, `seguro`, `impuesto` u `otro`; `proxima_fecha` y/o `proximo_odometro`; repetición opcional `cada_meses` y `cada_distancia`; `antelacion_dias` (30) y `antelacion_distancia` (1000) |
| `GET`, `PUT`, `DELETE /api/avisos/{id}` | Ver, cambiar y borrar un aviso |
| `POST /api/avisos/{id}/hecho` `{fecha, odometro, unidad_distancia}` | Apunta que se ha hecho y calcula el siguiente con la repetición. Si la unidad no es la del aviso, se convierte (sin ella, se entiende la del aviso) |

Repetir un alta con un `id` que ya se borró responde 409 y no lo vuelve a crear.

Un vehículo de otra persona al que no tienes acceso responde 404, igual que uno que no existe; lo mismo sus
registros y avisos, que tienen los permisos de su vehículo (crear, cambiar y borrar piden propietario o edición).
Los avisos llevan `estado` (`vencido`, `pronto` o `al_dia`) y `odometro_actual`; manda tu fecha local en `?hoy=AAAA-MM-DD`
(si no, se usa la fecha UTC del servidor). Tras 5 contraseñas fallidas en 15 minutos, esa cuenta responde 429
hasta que pase la ventana.

**Al instalarlo, crea tu cuenta enseguida**: hasta entonces, cualquiera que llegue al servidor podría crear la de
administración. Por eso escucha solo en el propio equipo hasta que lo cambies.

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
| `SYSTAUTO_ADDRESS_INGRESS` | (ninguna) | Solo para la app de Home Assistant: dónde escucha la página que se abre dentro de él. Con ella, la primera cuenta solo se crea desde esa página, no por la API |
| `SYSTAUTO_WEB` | (ninguna) | El `index.html` de la web compilada ([`web/`](../web/README.md)). Obligatoria con la anterior, que es donde se sirve por ahora |
| `SYSTAUTO_DB_MAX_CONNECTIONS` | `10` | Conexiones a la vez con la base (1-100) |
| `SYSTAUTO_LOG` | `info` | Nivel de logs (`error`, `warn`, `info`, `debug` o por módulo: `systauto=debug`) |
| `SYSTAUTO_LOG_FORMAT` | `texto` | `texto` o `json` |
| `SYSTAUTO_REGISTRO_ABIERTO` | `false` | Si cualquiera puede crearse una cuenta. La primera se puede crear siempre |
| `SYSTAUTO_ALMACEN` | (ninguna; en Docker, `/datos`) | Carpeta (ruta absoluta) de fotos y documentos. Sin ella no se pueden subir. Haz copia de ella junto con la base |
| `SYSTAUTO_MAX_SUBIDA_MB` | `15` | Tamaño máximo de una subida, en MB (1-100) |

## Migraciones

En `migrations/`, numeradas (`0002_algo.sql`…). Van dentro del binario y se aplican solas al arrancar. **Una
migración publicada no se edita nunca**: se corrige con otra nueva.
