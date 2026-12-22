#!/bin/bash
# Arranca Postgres y el servidor en el mismo contenedor y los para en orden. Si uno se cae, para el otro y termina con
# error, para que Home Assistant se entere.
set -Eeuo pipefail

VERSION_PG=17
BIN=/usr/lib/postgresql/$VERSION_PG/bin
BASE=/data/postgres
NUEVA=/data/postgres.nueva
ARCHIVOS=/data/archivos
OPCIONES=/data/options.json

aviso() { echo "[systauto] $*"; }
fallo() {
    aviso "ERROR: $*" >&2
    exit 1
}

# Los procesos no heredan el entorno del contenedor: ahí va la clave con la que Home Assistant identifica a la app.
LIMPIO=(env -i PATH=/usr/local/bin:/usr/bin:/bin LANG=C.UTF-8 "TZ=${TZ:-UTC}")
COMO_POSTGRES=("${LIMPIO[@]}" gosu postgres)
COMO_SYSTAUTO=("${LIMPIO[@]}" gosu systauto)

# Las opciones las valida Home Assistant con el esquema de config.yaml. Aquí solo hay textos simples y sí/no.
opcion() {
    [ -f "$OPCIONES" ] || return 0
    grep -oE "\"$1\"[[:space:]]*:[[:space:]]*(\"[a-z]*\"|true|false)" "$OPCIONES" | sed -E 's/^[^:]*:[[:space:]]*//; s/"//g' || true
}

preparar_datos() {
    # Un primer arranque cortado a medias no deja una base a medio crear: se crea aparte y se pone en su sitio al final.
    rm -rf "$NUEVA"
    if [ ! -e "$BASE" ]; then
        aviso "primer arranque: creando la base de datos"
        install -d -m 700 -o postgres -g postgres "$NUEVA"
        "${COMO_POSTGRES[@]}" "$BIN/initdb" --pgdata="$NUEVA" --username=postgres --encoding=UTF8 --locale=C.UTF-8 \
            --auth=peer --data-checksums >/dev/null
        sync
        mv "$NUEVA" "$BASE"
    fi
    local version
    version=$(cat "$BASE/PG_VERSION" 2>/dev/null) || fallo "la carpeta de la base de datos está dañada; restaura una copia"
    [ "$version" = "$VERSION_PG" ] || fallo "los datos son de Postgres $version y esta versión usa $VERSION_PG"

    install -d -m 700 "$ARCHIVOS"
    # Al restaurar una copia, los dueños pueden no ser los mismos.
    chown -hR postgres:postgres "$BASE"
    chown -hR systauto:systauto "$ARCHIVOS"
    chmod 700 "$BASE"
    # De una parada brusca. En este contenedor recién arrancado no puede haber otro Postgres usando la carpeta.
    rm -f "$BASE/postmaster.pid"
}

arrancar_postgres() {
    # Poca memoria (pensado para una Raspberry) y sin escuchar en la red. `terse`: los errores no llevan al registro los
    # valores de la fila, que pueden ser datos personales.
    "${COMO_POSTGRES[@]}" "$BIN/postgres" -D "$BASE" \
        -c hba_file=/etc/systauto/pg_hba.conf \
        -c listen_addresses= \
        -c unix_socket_directories=/var/run/postgresql \
        -c max_connections=20 \
        -c shared_buffers=32MB \
        -c jit=off \
        -c log_error_verbosity=terse \
        -c log_min_error_statement=panic &
    PID_PG=$!
    # Tras un corte de luz, Postgres puede tardar en recuperarse.
    for _ in $(seq 1 300); do
        "${COMO_POSTGRES[@]}" "$BIN/pg_isready" -q && return 0
        kill -0 "$PID_PG" 2>/dev/null || fallo "Postgres no arranca"
        [ -z "$PARANDO" ] || return 0
        sleep 0.2
    done
    fallo "Postgres no responde"
}

sql() { "${COMO_POSTGRES[@]}" psql -X -q -At -v ON_ERROR_STOP=1 -d postgres -c "$1"; }

preparar_base() {
    [ -n "$(sql "SELECT 1 FROM pg_roles WHERE rolname = 'systauto'")" ] || sql "CREATE ROLE systauto LOGIN"
    [ -n "$(sql "SELECT 1 FROM pg_database WHERE datname = 'systauto'")" ] || sql "CREATE DATABASE systauto OWNER systauto"
}

arrancar_servidor() {
    local abierto nivel
    abierto=$(opcion registro_abierto)
    nivel=$(opcion nivel_log)
    "${COMO_SYSTAUTO[@]}" env \
        SYSTAUTO_DATABASE_URL="postgres://systauto@localhost/systauto?host=/var/run/postgresql" \
        SYSTAUTO_ADDRESS="$SYSTAUTO_ADDRESS" \
        SYSTAUTO_ADDRESS_INGRESS=0.0.0.0:8099 \
        SYSTAUTO_WEB=/usr/local/share/systauto/index.html \
        SYSTAUTO_DB_MAX_CONNECTIONS=5 \
        SYSTAUTO_ALMACEN="$ARCHIVOS" \
        SYSTAUTO_LOG="${nivel:-info}" \
        SYSTAUTO_REGISTRO_ABIERTO="${abierto:-false}" \
        /usr/local/bin/systauto &
    PID_SERVIDOR=$!
}

# Primero el servidor (termina lo que esté atendiendo) y después Postgres, con un cierre limpio.
parar_todo() {
    trap - EXIT
    trap '' TERM INT
    if [ -n "$PID_SERVIDOR" ]; then
        kill -TERM "$PID_SERVIDOR" 2>/dev/null || true
        # Una conexión que no se cierra no puede impedir que Postgres pare bien.
        for _ in $(seq 1 100); do
            kill -0 "$PID_SERVIDOR" 2>/dev/null || break
            sleep 0.1
        done
        kill -KILL "$PID_SERVIDOR" 2>/dev/null || true
        wait "$PID_SERVIDOR" 2>/dev/null || true
    fi
    if [ -n "$PID_PG" ]; then
        kill -INT "$PID_PG" 2>/dev/null || true
        wait "$PID_PG" 2>/dev/null || true
    fi
    aviso "parado"
}

PARANDO=""
PID_PG=""
PID_SERVIDOR=""
trap 'PARANDO=1' TERM INT
trap parar_todo EXIT

preparar_datos
[ -n "$PARANDO" ] || arrancar_postgres
[ -n "$PARANDO" ] || preparar_base
[ -n "$PARANDO" ] || arrancar_servidor

codigo=0
[ -n "$PARANDO" ] || wait -n || codigo=$?
if [ -z "$PARANDO" ]; then
    aviso "ERROR: un proceso ha terminado solo (código $codigo)" >&2
    exit 1
fi
