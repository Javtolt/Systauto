<script lang="ts">
  // Aguja ámbar: último depósito. Punto blanco: la media. Sin datos, apagada.
  let { ultimo, media, tope }: { ultimo?: number; media?: number; tope: number } = $props();

  const punto = (r: number, vuelta: number) =>
    `${100 - r * Math.cos(vuelta * Math.PI)} ${96 - r * Math.sin(vuelta * Math.PI)}`;
  const vuelta = (valor: number) => Math.min(1, Math.max(0, valor / tope));
</script>

<svg viewBox="0 -6 200 134" aria-hidden="true" opacity={ultimo === undefined ? 0.4 : 1}>
  {#each { length: 21 }, k}
    {const larga = k % 5 === 0}
    <path
      d="M{punto(larga ? 70 : 77, k / 20)}L{punto(86, k / 20)}"
      stroke={larga ? '#fff' : '#7C7F87'} stroke-width={larga ? 4 : 2.5} stroke-linecap="round"
    />
  {/each}
  {#if ultimo !== undefined}
    <path d="M{punto(-12, vuelta(ultimo))}L{punto(60, vuelta(ultimo))}" stroke="#F5A524" stroke-width="6" stroke-linecap="round" />
    <text x="22" y="124">0</text>
    <text x="178" y="124">{tope}</text>
  {/if}
  <circle cx="100" cy="96" r="10" fill="#2E3138" stroke="#fff" stroke-width="3" />
  {#if media !== undefined}
    {const [cx, cy] = $derived(punto(93, vuelta(media)).split(' '))}
    <circle {cx} {cy} r="4.5" fill="#fff" />
  {/if}
</svg>

<style>
  svg { display: block; width: 100%; max-width: 13rem; }
  text { fill: #b4b5bb; font-size: 15px; font-weight: 600; text-anchor: middle; }
</style>
