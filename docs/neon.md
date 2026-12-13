# Base de pruebas en Neon

Una base Postgres alojada y gratis para comprobar que lo que hay en `main` funciona fuera de Docker. **No guarda
datos reales**: solo lo que crean las migraciones.

- **Proyecto de Neon**: `systauto-pruebas`, en Frankfurt (AWS `eu-central-1`), Postgres 17, plan gratis.
- **Base y usuario**: `systauto` / `systauto`. El proyecto solo tiene esta base, así que la clave no da acceso a nada
  más.
- **Límites del plan gratis** (13-dic-2026, según la [página del plan](https://neon.com/docs/introduction/free-plan)):
  1 GB por proyecto, 100 horas de cómputo al mes y la base se apaga sola tras 5 minutos sin uso (la primera conexión
  después tarda unos segundos).
- **Cuándo se usa**: el workflow «Prueba en Neon» (`.github/workflows/neon.yml`) al fusionar en `main` cambios del
  servidor, o a mano desde *Actions*. Arranca el servidor, aplica las migraciones y pide `/health`.

## Cómo se protege la clave (el repositorio es público)

- La cadena de conexión (lleva la contraseña) **solo está como secreto de GitHub**, nunca en el código ni en un
  archivo del repositorio. Si alguien la sube por error, GitHub la bloquea antes (protección de secretos activada).
- El secreto vive en un **entorno** (`neon-pruebas`) que **solo puede usar la rama `main`**. El código de una PR o de
  un fork nunca llega a verlo: el workflow no corre en PR y nunca se usa `pull_request_target`.
- En los logs, GitHub tapa el secreto con `***`; la versión retocada que usa el workflow se tapa igual.
- Si algún día se filtra: en Neon, *Roles* → `systauto` → *Reset password*, y se cambia el secreto en GitHub.

## Ponerla en marcha (lo hace Javier, una vez)

1. En [Neon](https://console.neon.tech), abre el proyecto `systauto-pruebas` y pulsa **Connect**. Elige la base
   `systauto` y el rol `systauto`, y copia la cadena de conexión (empieza por `postgresql://`). No la pegues en
   ningún chat.
2. En GitHub, en el repositorio: **Settings → Environments → New environment**, nombre `neon-pruebas`.
3. En ese entorno, en **Deployment branches and tags**, elige **Selected branches and tags** y añade `main`.
4. En el mismo entorno, **Add environment secret**: nombre `NEON_DATABASE_URL`, valor la cadena del paso 1.
5. En **Actions → Prueba en Neon → Run workflow** (rama `main`). Si sale en verde, la base está bien conectada.

El workflow ya adapta la cadena que da Neon: usa la conexión directa (sin `-pooler`, que no respeta el bloqueo de
las migraciones) y exige comprobar el certificado (`verify-full`).
