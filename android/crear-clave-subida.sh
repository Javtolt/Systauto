#!/usr/bin/env bash
# Crea la clave con la que se firman las versiones que se suben a Google Play. Se ejecuta UNA vez, en el ordenador del
# mantenedor; solo necesita openssl y no manda nada a ningún sitio. La clave y su contraseña quedan en
# ~/systauto-firma (fuera del repositorio): guarda una copia en tu gestor de contraseñas. Si se pierden, se le puede
# pedir a Google cambiar la clave de subida.
set -euo pipefail
umask 077
carpeta="${1:-$HOME/systauto-firma}"
if [ -e "$carpeta/subida.p12" ]; then
  echo "Ya hay una clave en $carpeta. No la toco." >&2
  exit 1
fi
mkdir -p "$carpeta"
cd "$carpeta"
printf '%s' "$(openssl rand -hex 24)" > contrasena.txt
# La clave sin cifrar solo existe en la tubería, nunca en el disco.
openssl req -x509 -newkey rsa:4096 -sha256 -days 10950 -nodes -subj "/CN=Systauto" -keyout - 2>/dev/null |
  openssl pkcs12 -export -name subida -out subida.p12 -passout file:contrasena.txt
base64 < subida.p12 | tr -d '\n' > subida.p12.base64.txt

echo "Clave creada en $carpeta. Guarda estos dos secretos en el entorno «tiendas» de GitHub (no en los del"
echo "repositorio): https://github.com/Javtolt/Systauto/settings/environments"
echo "  ANDROID_CLAVE_SUBIDA             el contenido de subida.p12.base64.txt"
echo "  ANDROID_CLAVE_SUBIDA_CONTRASENA  el contenido de contrasena.txt"
