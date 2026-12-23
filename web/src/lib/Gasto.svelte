<script lang="ts">
  // Gasto de los seis últimos meses en la moneda de la cuenta. Al pulsar un mes se ve su reparto.
  import * as c from './calculos.ts';
  import type { Registro } from './modelos.ts';

  let { registros, moneda, hoy }: { registros: Registro[]; moneda: string; hoy: string } = $props();

  let pulsado = $state<string | null>(null);
  const meses = $derived(
    c.ultimosMeses(hoy, 6).map((mes) => ({ mes, gastos: c.gastoDelMes(registros, moneda, mes) }))
  );
  const elegido = $derived(meses.find((m) => m.mes === pulsado) ?? meses.at(-1)!);
  const maximo = $derived(Math.max(1, ...meses.map((m) => m.gastos[0]!.total)));
  const partes = $derived(
    (
      [
        ['Mantenimiento y averías', 'mantenimiento'],
        ['Combustible', 'combustible'],
        ['Otros gastos', 'otros']
      ] as const
    ).map(([nombre, clave]) => ({ nombre, importe: elegido.gastos[0]![clave] }))
  );
</script>

<section class="tarjeta">
  <h2>Gasto en {c.nombreMes(elegido.mes).toLowerCase()}</h2>
  <p class="suave">Todos los vehículos</p>
  <p class="cifra">{c.importe(elegido.gastos[0]!.total, moneda)}</p>
  {#each elegido.gastos.slice(1).filter((g) => g.total) as g (g.moneda)}
    <p class="suave">y {c.importe(g.total, g.moneda)}</p>
  {/each}
  <div class="meses">
    {#each meses as m (m.mes)}
      {const total = $derived(m.gastos[0]!.total)}
      <button
        aria-pressed={m === elegido}
        aria-label="{c.nombreMes(m.mes)}: {c.importe(total, moneda)}"
        title={c.importe(total, moneda)}
        onclick={() => (pulsado = m.mes)}
      >
        <span class="hueco"><span class="columna" style:height="{(Math.max(0, total) / maximo) * 100}%"></span></span>
        {c.nombreMes(m.mes, 'short')}
      </button>
    {/each}
  </div>
  <dl>
    {#each partes as p (p.nombre)}
      <div><dt>{p.nombre}</dt><dd>{c.importe(p.importe, moneda)}</dd></div>
    {/each}
  </dl>
</section>

<style>
  section { padding: 1.1rem 1.25rem; }
  .cifra { margin-top: 0.15rem; font-size: 2rem; }
  .meses { display: grid; grid-template-columns: repeat(6, 1fr); margin: 1rem -0.4rem 0.6rem; }
  button { display: grid; justify-items: center; gap: 0.4rem; padding: 0.4rem 0; border: 0; border-radius: 0.6rem; background: none; color: var(--suave); font: inherit; font-size: 0.85rem; cursor: pointer; }
  button:hover { background: var(--encima); }
  .hueco { display: flex; align-items: end; justify-content: center; width: 100%; height: 6.5rem; border-bottom: 1px solid var(--linea); }
  .columna { width: 1.5rem; min-height: 2px; border-radius: 4px 4px 0 0; background: var(--apagado); }
  button[aria-pressed='true'] { color: var(--texto); font-weight: 600; }
  button[aria-pressed='true'] .columna { background: var(--acento); }
  dl { margin: 0; }
  dl div { display: flex; justify-content: space-between; gap: 1rem; padding: 0.5rem 0; border-top: 1px solid var(--linea); }
  dt { color: var(--suave); }
  dd { margin: 0; font-weight: 600; }
</style>
