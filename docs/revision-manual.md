# Revisión a mano (ChatGPT, Gemini Argon u otra IA de chat)

Además de las revisiones automáticas (Codex, Gemini, DeepSeek), el mantenedor pasa algunas PR a una IA de
chat con su suscripción: le pega un prompt y trae la respuesta al chat del agente.

## Cuándo

- PR que toca datos, permisos, sincronización, la base de datos o la privacidad: **dos** revisores.
- PR pequeña o solo de pantalla: **uno** basta.
- PR solo de documentación: **ninguno**.
- Si tras la revisión hay arreglos grandes, una segunda pasada es opcional.

**Regla para el agente:** cada vez que proponga una revisión a mano, escribe en el chat el prompt
completo, listo para copiar, a partir de esta plantilla. No vale decir «pásale la PR».

## Plantilla

```text
Revisa el diff de https://github.com/<dueño>/<repo>/pull/<N>.diff siguiendo las «Review guidelines»
de AGENTS.md. Dónde está cada cosa: docs/mapa.md; decisiones ya tomadas (no las propongas
deshacer): docs/decisiones.md.

Qué hace la PR: <dos o tres frases: qué cambia y por qué>.

Fíjate sobre todo en:
1) <riesgo principal, p. ej. que un usuario no pueda leer ni modificar datos de otro>
2) <segundo riesgo, p. ej. pérdida o duplicado de datos>
3) cualquier regresión respecto a main.

Para cada hallazgo real: prioridad (P0-P3), archivo:línea, la situación concreta en la que falla
y cómo arreglarlo. No comentes estilo. Si no hay nada, di «Sin hallazgos».
```

## Después

- El mantenedor pega la respuesta en el chat.
- El agente comprueba cada hallazgo contra el código (no se arregla nada sin verificarlo), corrige
  lo que sea real con una prueba que lo cubra y explica lo que descarta.
- Si la IA revisó una versión anterior, el enlace `.diff` ya apunta a la última: basta con pedirle
  que lo vuelva a mirar.

## Consejo de cinco puntos de vista

Para decisiones grandes o ideas nuevas, en vez de preguntar «¿es buena idea?» (la IA tiende a darte la razón). En
un solo chat (Claude, ChatGPT o Gemini), sin gastar minutos de GitHub. Idea de Andrej Karpathy.

```
Quiero que analices esta propuesta como un consejo de cinco personas distintas. No me des la razón por defecto.

PROPUESTA:
<pega aquí la idea, el precio, la cláusula o el plan, con el contexto que haga falta>

1. El escéptico: solo busca lo que puede salir mal (dinero, ley, clientes, seguridad, plazos).
2. El que rompe suposiciones: lista lo que doy por hecho sin pruebas y cómo comprobar cada cosa.
3. El que busca oportunidades: qué estoy dejando pasar y cómo ir más lejos con lo mismo.
4. Alguien de fuera: no sabe nada del sector; dice qué no se entiende o qué le parecería raro a un cliente.
5. El del lunes por la mañana: solo le importa qué se hace primero, quién y cuánto cuesta.

Después, cada uno lee lo que han dicho los otros cuatro (sin saber quién lo dijo) y señala en qué no está de
acuerdo. Por último, un presidente decide: hacerlo, cambiarlo o descartarlo, con el motivo en tres líneas y el
primer paso concreto.
```

La decisión final va a `docs/decisiones.md`.
