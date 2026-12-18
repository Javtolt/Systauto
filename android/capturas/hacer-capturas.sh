#!/usr/bin/env bash
# Con el emulador ya arrancado: instala la app, pone la barra de estado de demostración y hace las capturas en claro y
# en oscuro. Las deja en android/capturas/salida/. Lo lanza el workflow capturas.yml desde android/.
set -euo pipefail
SERVIDOR="${SERVIDOR:-http://10.0.2.2:8080}"
APP=io.github.javtolt.systauto
RUNNER="$APP.test/androidx.test.runner.AndroidJUnitRunner"
SALIDA=capturas/salida

adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk

# La app en español (fechas y miles a la española) y sin diálogos de «no responde» del emulador lento.
adb shell cmd locale set-app-locales "$APP" --locales es-ES
adb shell settings put global hide_error_dialogs 1

# Barra de estado limpia: 9:41, batería llena, wifi y sin notificaciones.
adb shell settings put global sysui_demo_allowed 1
demo() { adb shell am broadcast -a com.android.systemui.demo -e command "$@" >/dev/null; }
demo enter
demo clock -e hhmm 0941
demo battery -e level 100 -e plugged false
demo network -e wifi show -e level 4 -e fully true
demo network -e mobile hide
demo notifications -e visible false

capturas() { # tema
  adb shell cmd uimode night "$([ "$1" = oscuro ] && echo yes || echo no)"
  sleep 2
  adb shell am instrument -w -e servidor "$SERVIDOR" -e tema "$1" -e class "$APP.Capturas" "$RUNNER" | tee /tmp/instrumentacion.txt
  # am instrument no devuelve error si falla la prueba: se mira su salida.
  grep -q "^OK (" /tmp/instrumentacion.txt
}
bien=0
capturas claro && capturas oscuro || bien=1

mkdir -p "$SALIDA"
adb pull "/sdcard/Android/data/$APP/files/capturas/." "$SALIDA/" || true
ls -l "$SALIDA"
# También en el registro del trabajo, en base64: el entorno de Claude no puede bajar artefactos, pero sí registros.
for f in "$SALIDA"/*.png; do
  [ -e "$f" ] || continue
  echo "=== CAPTURA $(basename "$f") ==="
  base64 -w 0 "$f"; echo
  echo "=== FIN ==="
done
exit $bien
