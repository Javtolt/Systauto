# Cómo borrar tu cuenta de Systauto

Última actualización: 22 de diciembre de 2026.

Esta página explica cómo borrar tu cuenta de **Systauto** (apps de iPhone y Android, desarrollador: Javtolt) y qué
pasa con tus datos. Es la página que enlazan las fichas de Google Play y de la App Store.

## Antes de nada: dónde están tus datos

Systauto es un programa libre que cada uno instala en **su propio servidor** (en casa, en Home Assistant o en un
servidor que gestiona otra persona). Tu cuenta y tus datos están **en ese servidor**, no en uno del desarrollador.
Por eso la cuenta se borra en tu servidor, y lo puedes hacer tú mismo de cualquiera de estas formas.

## 1. Desde la app (lo más fácil)

1. Abre Systauto y entra en **Ajustes**.
2. Pulsa **Borrar cuenta**.
3. Lee lo que se va a borrar, escribe tu **contraseña** y confirma.

Hace falta conexión con tu servidor. Si la contraseña no es correcta, no se borra nada; tras varios intentos
fallidos hay que esperar un rato.

## 2. Sin la app

Si ya no tienes la app instalada, puedes borrarla desde un ordenador con Linux o macOS. Las órdenes piden la
contraseña sin mostrarla y no la dejan en el historial (cambia la dirección del servidor y tu correo):

```sh
SERVIDOR=https://tu-servidor
read -r -p 'Correo: ' CORREO
read -r -s -p 'Contraseña: ' CLAVE; echo

# 1. Entrar y obtener una sesión
TOKEN=$(printf '{"email":"%s","contrasena":"%s"}' "$CORREO" "$CLAVE" |
  curl -sS --fail-with-body -X POST "$SERVIDOR/api/sesiones" -H 'Content-Type: application/json' --data @- |
  sed -n 's/.*"token":"\([0-9a-f]*\)".*/\1/p')
[ -n "$TOKEN" ] && echo 'Sesión abierta.' || echo 'No se pudo entrar: revisa el correo, la contraseña y la dirección.'

# 2. (Opcional) Guardar una copia de tus datos y de las fotos de tus vehículos
curl -sS --fail-with-body "$SERVIDOR/api/yo/exportar" -H "Authorization: Bearer $TOKEN" -o systauto-datos.json
grep -o '"foto_url":"[^"]*"' systauto-datos.json | cut -d'"' -f4 | { n=0; while read -r FOTO; do
  n=$((n+1)); curl -sS --fail -o "systauto-foto-$n.jpg" "$SERVIDOR/$FOTO" && echo "Foto $n guardada."; done; }
# Comprueba que se abren antes de seguir: después de borrar la cuenta ya no se pueden descargar.

# 3. Borrar la cuenta (vuelve a pedir la contraseña). Tiene que decir 204.
printf '{"contrasena":"%s"}' "$CLAVE" |
  curl -sS -o /dev/null -w 'Respuesta: %{http_code}\n' -X DELETE "$SERVIDOR/api/yo" \
    -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' --data @-
unset CLAVE TOKEN
```

Qué significa la respuesta:

- **204**: la cuenta está borrada.
- **401** o **403**, la primera vez: la sesión o la contraseña no valen, y no se ha borrado nada.
- **429**: demasiados intentos fallidos. No se ha borrado nada; espera 15 minutos.
- **000, un error de conexión o un 5xx**: **no se sabe**. Puede que el servidor la haya borrado y solo se haya perdido la
  respuesta. Cuando el servidor vuelva a responder, repite el paso 1: si contesta con un error 401 al correo y la
  contraseña de siempre, está borrada; si entra, repite el paso 3.

Si la contraseña lleva comillas dobles o barras invertidas, hazlo desde la app.

Esto borra la cuenta en el servidor, no la copia de tus móviles: en cada uno pulsa **Salir de esta cuenta** o
desinstala la app.

Si no te ves con esto, **pídeselo a quien administre tu servidor**, que puede borrarla por ti. Si el servidor
es tuyo, borrarlo entero (por ejemplo, el contenedor de Docker y su volumen de datos) también borra todo.

¿Quieres guardar una copia antes? El paso 2 descarga en `systauto-datos.json` tu cuenta, tus vehículos, sus
registros, gastos, repostajes y avisos, y los accesos compartidos. Las fotos no van dentro: el archivo lleva un enlace a
cada una, que caduca a los 15 minutos y **deja de valer al borrar la cuenta**. Por eso ese paso las descarga aparte.

## Qué se borra

Al borrar la cuenta se borran **de verdad y al momento** (no se marcan como borrados ni se guardan aparte):

- Tu cuenta: correo, la huella de tu contraseña (la contraseña en sí no se guarda nunca) y preferencias.
- Todas tus sesiones abiertas, en cualquier móvil u ordenador, y los códigos QR para conectar un móvil que aún valieran.
- **Tus vehículos** con todo lo suyo: registros, gastos, repostajes, avisos, consumo, fotos e importaciones. Si compartías alguno
  con otra persona, **también desaparece para ella**. Si el disco del servidor falla justo entonces, las fotos se
  borran en cuanto se pueda (se reintenta cada hora) y ya no se pueden descargar.
- Tus accesos a vehículos que otras personas compartían contigo (esos vehículos siguen siendo de su dueño).
- En el móvil desde el que lo borras: la copia de los datos, las fotos descargadas, los cambios aún sin subir, la sesión
  y la dirección del servidor.

## Qué se queda

- **Copias de seguridad del servidor**: si quien administra tu servidor hace copias de seguridad, tus datos pueden
  seguir en ellas hasta que esas copias se borren o se sustituyan. Depende de cómo las haga; pregúntale.
- Una lista de los identificadores (números aleatorios) de lo que se ha borrado, para que un móvil con cambios
  pendientes no lo vuelva a crear. No lleva ningún dato tuyo ni se puede relacionar contigo.
- **Si se corta la conexión al borrar**: puede que el servidor la haya borrado y el móvil no se haya enterado. Para
  saberlo, intenta entrar: si dice que el correo o la contraseña no son correctos, está borrada. Entonces pulsa
  **Salir de esta cuenta** para borrar también la copia del móvil.
- **Otros móviles** en los que tuvieras la sesión abierta: su sesión deja de valer al momento, pero la copia local
  se queda en ese móvil hasta que pulses **Salir de esta cuenta** en él o desinstales la app.
- El desarrollador de Systauto **no tiene ninguna copia** de tus datos: la app no se conecta a ningún servidor suyo.

## Dudas

Escribe a **javtolt@gmail.com**. Más información en la [política de privacidad](privacidad.md).

---

## In English (summary)

Systauto stores your account on **the server you chose** (usually your own), not on a server run by the developer.
To delete your account: open the app → **Settings (Ajustes)** → **Delete account (Borrar cuenta)** → enter your
password and confirm. Without the app, send `DELETE /api/yo` with your password to your server (commands above), or
ask your server's administrator. Download your vehicle photos first: their links stop working once the account is
deleted. If the connection drops while deleting, the result is unknown: try to sign in again, and if you no longer can,
the account is gone. Deletion is immediate and permanent: your account, sessions, vehicles and all their
records, reminders and expenses are deleted (shared vehicles you own disappear for the people you shared them with),
plus the copy on the phone you delete it from. On any other phone, sign out or uninstall the app.
Your data may remain in your server's backups until they are rotated;
the developer holds no copy. Contact: javtolt@gmail.com.
