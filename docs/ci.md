# CI y minutos de GitHub Actions

Este repositorio es **público**: los minutos de Actions en los runners estándar no cuentan para el límite de la
cuenta. Aun así se gasta poco, porque las revisiones de IA son de pago y porque la misma disciplina vale para
los repositorios privados.

| workflow | cuándo | minutos aprox. |
| --- | --- | --- |
| Revisión de IA (`revision-ia.yml`): Gemini (Groq de reserva), solo planes gratis | una vez por PR de una rama del repositorio (no de forks): al abrirla, reabrirla o marcarla lista; no si solo toca documentación, pantallas, estilos o tests | ~2-4 |
| Servidor (`servidor.yml`): formato, clippy, pruebas con Postgres e imagen de Docker | una vez por PR que toque `servidor/`, `compose.yaml` o el propio workflow; etiqueta «compilar» para repetir | ~3-6 (con caché) |
| Android (`android.yml`): pruebas del núcleo, compilación de la app, lint y APK de depuración | una vez por PR que toque `android/` o el propio workflow; etiqueta «compilar» para repetir, también en borrador (la app no compila en el entorno de Claude: no llega al SDK de Android) | ~6-10 (con caché) |
| Capturas de Android (`capturas.yml`): servidor con datos inventados + emulador; capturas en claro y oscuro para Google Play | solo a mano: etiqueta «capturas» o «Run workflow» | ~20-30 |
| App de Home Assistant (`app-ha.yml`): imagen en amd64 y arm64, y prueba de instalación, copia y restauración | una vez por PR que toque `home-assistant/`; publicar la imagen, solo a mano desde `main` | ~6-10 |
| Tiendas (`tienda-android.yml`, `tienda-ios.yml`): versión firmada para Google Play y subida a TestFlight | solo a mano, desde `main` | ~10 y ~15 |
| Web (`web.yml`): tipos, pruebas y compilación | una vez por PR que toque `web/`; etiqueta «compilar» para repetir | ~1 |
| Prueba en Neon (`neon.yml`): arranca el servidor contra la base alojada | al fusionar en `main` cambios de `servidor/`, o a mano | ~2-4 |
| Codex | integración de Codex con GitHub: corre en los servidores de OpenAI | 0 |

Reglas para no pasarse:

- **Las pruebas se pasan en el entorno de Claude antes de cada push**, gratis. GitHub Actions no es
  el sitio para ir probando.
- **Cada workflow corre una vez por PR** (`types: [opened, reopened, ready_for_review, labeled]`),
  nunca en cada push. Para repetirlo, una etiqueta: «revisar» (IA), «compilar» (CI de compilación).
- **Filtros de rutas** (`paths` / `paths-ignore`) en cada workflow: solo corre si cambia lo que
  comprueba.
- **No repetir en `main`** lo que ya pasó en la PR.
- **Nada programado (`schedule`) sin necesidad**, y lo programado, lo más espaciado posible: GitHub
  cobra cada trabajo como mínimo un minuto entero.
- **Despliegues y publicaciones solo a mano** (`workflow_dispatch`) o como mucho una vez al día, nunca
  uno por fusión.
- **Acciones fijadas por SHA** (`uses: x/y@<sha> # v1.2.3`), también en los workflows nuevos.
- **`timeout-minutes` ajustado** en cada trabajo y `concurrency` para cancelar ejecuciones viejas
  (salvo la revisión de IA, que no se cancela para no tirar una revisión de pago ya empezada).
- **Las PR en borrador no lanzan nada**: se abre en borrador mientras se trabaja y se marca lista al
  terminar.
- **Una PR por tanda de cambios relacionados**, no una por función; dentro, un commit por función.
- **Juntar los arreglos de una revisión en un solo push**, y poner la rama al día con `main` una sola
  vez, justo antes de fusionar.
- **Las IA reciben poco texto**: diff ordenado por riesgo, sin documentación ni archivos de bloqueo,
  8 líneas de contexto, tope por revisor y respuesta limitada a 12.000 tokens. El log de cada
  revisión enseña los tokens gastados.
