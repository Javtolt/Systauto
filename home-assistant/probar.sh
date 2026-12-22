#!/bin/bash
# Prueba la imagen de la app como la usaría Home Assistant: primer arranque, primera cuenta, reinicio, copia en frío
# restaurada en otra instalación, corte brusco y caída de un proceso. Necesita Docker, curl y jq.
#   home-assistant/probar.sh <imagen>
set -Eeuo pipefail

IMAGEN=${1:?uso: probar.sh <imagen>}
P=systauto-prueba-$$
PUERTO=${PUERTO:-18480}
API=http://127.0.0.1:$PUERTO
TRABAJO=$(mktemp -d)
CLAVE='contraseña de prueba larga'

limpiar() {
    local codigo=$?
    [ "$codigo" = 0 ] || docker logs --tail 40 "$P" 2>&1 || true
    docker rm -f "$P" >/dev/null 2>&1 || true
    docker volume rm -f "$P-a" "$P-b" >/dev/null 2>&1 || true
    docker network rm "$P" >/dev/null 2>&1 || true
    rm -rf "$TRABAJO"
}
trap limpiar EXIT
mal() { echo "MAL: $*" >&2; exit 1; }
bien() { echo "bien: $*"; }

# La misma red que usa Home Assistant, para que su proxy tenga la dirección de verdad (172.30.32.2).
docker network create --subnet 172.30.32.0/23 "$P" >/dev/null

en_volumen() { docker run --rm -i -v "$1:/data" --entrypoint bash "$IMAGEN" -c "$2"; }
arrancar() {
    docker run -d --init --name "$P" --network "$P" --ip 172.30.33.5 -p "127.0.0.1:$PUERTO:8080" \
        -e SUPERVISOR_TOKEN=clave-de-mentira -v "$1:/data" "$IMAGEN" >/dev/null
    esperar
}
esperar() {
    for _ in $(seq 1 120); do
        curl -fs -o /dev/null "$API/health" && return 0
        [ "$(docker inspect -f '{{.State.Running}}' "$P")" = true ] || mal "el contenedor se ha parado solo"
        sleep 0.5
    done
    mal "no arranca"
}
parar() { docker stop -t 60 "$P" >/dev/null; }
# Pide algo a la página del ingress desde la dirección $1; escribe solo el código de la respuesta.
ingress() {
    docker run --rm -i --network "$P" --ip "$1" --entrypoint bash "$IMAGEN" -c '
        exec 3<>/dev/tcp/172.30.33.5/8099
        printf "%s %s HTTP/1.0\r\nHost: x\r\nContent-Type: application/json\r\nContent-Length: %s\r\n\r\n%s" \
            "$0" "$1" "$(printf %s "$2" | wc -c)" "$2" >&3
        read -r _ codigo _ <&3; echo "$codigo"' "$2" "$3" "${4:-}"
}
codigo() { curl -s -o /dev/null -w '%{http_code}' -H 'Content-Type: application/json' "$@"; }
credenciales() { jq -cn --arg e "$1" --arg c "$CLAVE" '{email: $e, contrasena: $c}'; }
entrar() { curl -fsS -H 'Content-Type: application/json' -d "$(credenciales ana@ejemplo.test)" "$API/api/sesiones" | jq -r .token; }
comprobar_datos() {
    local token
    token=$(entrar)
    [ "$(curl -fsS -H "Authorization: Bearer $token" "$API/api/vehiculos" | jq -r '.[0].nombre')" = "Coche de prueba" ] ||
        mal "$1: no está el vehículo"
    local foto
    foto=$(curl -fsS -H "Authorization: Bearer $token" "$API/api/vehiculos" | jq -r '.[0].foto_url')
    curl -fsS -o /dev/null "$API/$foto" || mal "$1: no está la foto"
    bien "$1"
}

echo '{"registro_abierto": false, "nivel_log": "info"}' | en_volumen "$P-a" 'cat > /data/options.json; chmod 600 /data/options.json'
arrancar "$P-a"
bien "primer arranque"

[ "$(codigo -d "$(credenciales intruso@ejemplo.test)" "$API/api/cuentas")" = 403 ] || mal "la API deja crear la primera cuenta"
[ "$(ingress 172.30.33.9 POST /cuentas "$(credenciales intruso@ejemplo.test)")" = 403 ] || mal "la página atiende a otro contenedor"
[ "$(ingress 172.30.32.2 GET /)" = 200 ] || mal "la página no se abre desde Home Assistant"
[ "$(ingress 172.30.32.2 GET /api/vehiculos)" = 401 ] || mal "la web da datos sin entrar con la cuenta de Systauto"
[ "$(ingress 172.30.33.9 GET /api/vehiculos)" = 403 ] || mal "la API de la web atiende a otro contenedor"
[ "$(ingress 172.30.32.2 POST /cuentas "$(credenciales ana@ejemplo.test)")" = 201 ] || mal "no se crea la primera cuenta"
bien "la primera cuenta solo se crea desde Home Assistant"

token=$(entrar)
id=$(curl -fsS -H "Authorization: Bearer $token" -H 'Content-Type: application/json' \
    -d '{"nombre": "Coche de prueba"}' "$API/api/vehiculos" | jq -r .id)
curl -fsS -o /dev/null -X PUT -H "Authorization: Bearer $token" --data-binary "@$(dirname "$0")/systauto/icon.png" \
    "$API/api/vehiculos/$id/foto"
comprobar_datos "vehículo y foto guardados"

# Se mira con el usuario de cada proceso: sin permisos de más, ni root puede leer el entorno de otro.
for proceso in systauto postgres; do
    docker exec -u "$proceso" "$P" bash -c '
        for p in /proc/[0-9]*; do
            [ "$(cat "$p/comm" 2>/dev/null)" = "$0" ] && [ "$(stat -c %U "$p")" = "$0" ] || continue
            entorno=$(tr "\0" "\n" < "$p/environ") && [ -n "$entorno" ] || continue
            case $entorno in *SUPERVISOR_TOKEN*) exit 1 ;; esac
            hay=1
        done
        [ -n "${hay:-}" ]' "$proceso" || mal "$proceso no corre con su usuario o ve la clave de Home Assistant"
done
bien "procesos sin root y sin la clave de Home Assistant"
docker stats --no-stream --format 'memoria en reposo: {{.MemUsage}}' "$P"

parar
docker logs "$P" >"$TRABAJO/registro" 2>&1
grep -q 'database system is shut down' "$TRABAJO/registro" || mal "Postgres no cerró bien"
docker start "$P" >/dev/null; esperar
comprobar_datos "parar y volver a arrancar"

# Copia en frío, como la hace Home Assistant, restaurada en una instalación nueva y con los dueños cambiados.
parar
en_volumen "$P-a" 'tar -C /data -cz .' > "$TRABAJO/copia.tar.gz"
docker rm "$P" >/dev/null
en_volumen "$P-b" 'tar -C /data -xz --no-same-owner' < "$TRABAJO/copia.tar.gz"
arrancar "$P-b"
comprobar_datos "copia restaurada en otra instalación"

docker kill "$P" >/dev/null; docker start "$P" >/dev/null; esperar
comprobar_datos "corte brusco"

docker exec "$P" bash -c 'kill -INT "$(head -1 /data/postgres/postmaster.pid)"'
[ "$(timeout 40 docker wait "$P")" = 1 ] || mal "si Postgres se cae, la app no termina con error"
bien "si un proceso se cae, la app termina con error"

docker rm "$P" >/dev/null
echo 16 | en_volumen "$P-b" 'cat > /data/postgres/PG_VERSION'
docker run --name "$P" -v "$P-b:/data" "$IMAGEN" >"$TRABAJO/salida" 2>&1 && mal "arranca con datos de otro Postgres"
grep -q 'los datos son de Postgres 16' "$TRABAJO/salida" || mal "no explica el cambio de versión de Postgres"
bien "no toca datos de otra versión de Postgres"
echo "TODO BIEN"
