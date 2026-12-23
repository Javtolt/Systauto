#!/bin/bash
# Comprueba que una etiqueta de imagen no está publicada: `etiqueta-libre.sh ghcr.io/javtolt/systauto-ha:1.2.3`.
# Solo la da por libre si el registro dice que no existe. Cualquier otro error (sin red, sin permiso) también para:
# con la duda no se publica, porque se podría pisar una versión ya instalada.
set -uo pipefail

if salida=$(docker manifest inspect "$1" 2>&1); then
    echo "::error::$1 ya está publicada: sube la versión en config.yaml"
    exit 1
fi
if ! grep -qiE 'manifest unknown|no such manifest' <<<"$salida"; then
    echo "::error::No se ha podido saber si $1 está publicada: $salida"
    exit 1
fi
