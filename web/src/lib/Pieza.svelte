<script lang="ts">
  // Los mismos dibujos que en las apps, en un cuadro de 100 × 100. El color sale del estado del aviso, no de lo que queda.
  import { pieza, resta } from './calculos.ts';
  import type { Aviso } from './modelos.ts';

  let { aviso, hoy, lado }: { aviso: Aviso; hoy: string; lado: number } = $props();

  const uid = $props.id();
  const cual = $derived(pieza(aviso));
  const parte = $derived(resta(aviso, hoy).parte);
  const q = $derived(parte ?? 1);
  const vencido = $derived(aviso.estado === 'vencido');
  const alerta = $derived(vencido ? '#FF6961' : aviso.estado === 'pronto' ? '#F5A524' : null);
  const borde = $derived(alerta ?? 'var(--trazo)');

  const GOTA = 'M50 6C66 27 80 43 80 62A30 30 0 0 1 20 62C20 43 34 27 50 6z';
  const ESCUDO = 'M50 6l36 13v27c0 23-15 39-36 48-21-9-36-25-36-48V19z';
  const MESES = Array.from({ length: 12 }, (_, i) => i + 1);

  const punto = (cx: number, cy: number, r: number, grados: number) => {
    const a = (grados * Math.PI) / 180;
    return [cx + r * Math.cos(a), cy + r * Math.sin(a)] as const;
  };
  const arco = (r: number, a: number, b: number) =>
    `M${punto(44, 50, r, a).join(' ')}A${r} ${r} 0 0 1 ${punto(44, 50, r, b).join(' ')}`;
  const nivel = $derived(90 - q * 72);
</script>

<svg width={lado} height={lado} viewBox="0 0 100 100" aria-hidden="true" opacity={parte === null ? 0.45 : 1}>
  {#if cual === 'aceite'}
    <defs>
      <clipPath id="{uid}c"><path d={GOTA} /></clipPath>
      <linearGradient id="{uid}g" x1="0" y1="0" x2="0" y2="1">
        <stop offset="0" stop-color="#F7C65B" /><stop offset="1" stop-color="#A8650F" />
      </linearGradient>
    </defs>
    <path d={GOTA} fill="var(--hueco)" />
    {#if !vencido}
      <path
        clip-path="url(#{uid}c)"
        d="M0 {nivel + 4}Q25 {nivel - 4} 50 {nivel + 3}T100 {nivel + 2}V100H0z"
        fill="url(#{uid}g)"
      />
    {/if}
    <path d={GOTA} fill="none" stroke={borde} stroke-width="4.5" />
    <path d="M31 60a19 19 0 0 0 7 15" fill="none" stroke="#fff" stroke-opacity=".55" stroke-width="4" stroke-linecap="round" />
    <path d="M86 34h8M86 80h8" stroke="#8E9199" stroke-width="3.5" stroke-linecap="round" />
  {:else if cual === 'ruedas'}
    {const alto = $derived(2 + q * 12)}
    {#each { length: 22 }, k}
      <rect
        x="45.8" y={16 - alto} width="8.4" height={alto + 3} rx="2"
        fill={alerta ?? 'var(--goma)'} transform="rotate({(k * 360) / 22} 50 50)"
      />
    {/each}
    <circle cx="50" cy="50" r="34" fill="#17191D" stroke="#3E424B" stroke-width="2" />
    <circle cx="50" cy="50" r="22" fill="#30343C" stroke="#C9CCD3" stroke-width="3.5" />
    {#each [-90, -18, 54, 126, 198] as a (a)}
      <path d="M50 50L{punto(50, 50, 21, a - 9).join(' ')}L{punto(50, 50, 21, a + 9).join(' ')}z" fill="#C9CCD3" />
    {/each}
    <circle cx="50" cy="50" r="5.5" fill="#17191D" />
  {:else if cual === 'frenos'}
    {const grosor = $derived(q * 15)}
    <circle cx="44" cy="50" r="39" fill="#B9BDC6" stroke="#E4E6EA" stroke-width="2.5" />
    {#each { length: 9 }, k}
      {const [cx, cy] = punto(44, 50, 29, 75 + k * 25)}
      <circle {cx} {cy} r="2.2" fill="#4A4E57" />
    {/each}
    <circle cx="44" cy="50" r="17" fill="#30343C" stroke="#7D818A" stroke-width="2" />
    <circle cx="44" cy="50" r="5" fill="#B9BDC6" />
    <path d={arco(34, -46, 46)} fill="none" stroke="#22252B" stroke-width="19" />
    {#if !vencido}<path d={arco(27 + grosor / 2, -42, 42)} fill="none" stroke="#F7C65B" stroke-width={grosor} />{/if}
    <path d={arco(46, -46, 46)} fill="none" stroke={alerta ?? '#4C7DF0'} stroke-width="10" stroke-linecap="round" />
  {:else if cual === 'itv'}
    {const mes = $derived(Number(aviso.proxima_fecha?.slice(5, 7)))}
    <rect
      x="4" y="4" width="92" height="92" rx="15" stroke="#fff" stroke-opacity=".35" stroke-width="2"
      fill={vencido ? '#C8372D' : alerta ? '#C77C0A' : '#1F8A5B'}
    />
    {#each MESES as m (m)}
      {const x = m <= 6 ? 15 : 85}
      {const y = 17 + ((m - 1) % 6) * 13.2}
      {#if m === mes}
        <circle cx={x} cy={y} r="7.5" fill="#0F1013" stroke="#fff" stroke-width="2" />
      {:else}
        <text {x} y={y + 3.2} text-anchor="middle" font-size="9" font-weight="700" fill="#fff" fill-opacity=".85">{m}</text>
      {/if}
    {/each}
    <text x="50" y="33" text-anchor="middle" font-size="18" font-weight="800" fill="#fff">ITV</text>
    <text x="50" y="72" text-anchor="middle" font-size="37" font-weight="800" letter-spacing="-2" fill="#fff">
      {aviso.proxima_fecha?.slice(2, 4) ?? ''}
    </text>
  {:else if cual === 'seguro'}
    <defs>
      <clipPath id="{uid}c"><path d={ESCUDO} /></clipPath>
      <linearGradient id="{uid}g" x1="0" y1="0" x2="0" y2="1">
        <stop offset="0" stop-color="#6C9BFF" /><stop offset="1" stop-color="#2B50D8" />
      </linearGradient>
    </defs>
    <path d={ESCUDO} fill="var(--hueco)" />
    {#if !vencido}<rect clip-path="url(#{uid}c)" x="0" y={94 - q * 88} width="100" height="100" fill="url(#{uid}g)" />{/if}
    <path d={ESCUDO} fill="none" stroke={borde} stroke-width="4.5" stroke-linejoin="round" />
    {#if vencido}
      <path d="M55 12L43 37l15 10-13 20 6 20" fill="none" stroke={borde} stroke-width="5" stroke-linejoin="round" stroke-linecap="round" />
    {:else}
      <path d="M34 50l12 12 21-24" fill="none" stroke="#fff" stroke-width="7" stroke-linecap="round" stroke-linejoin="round" />
    {/if}
  {:else if cual === 'bateria'}
    <path d="M23 12h14M63 12h14" stroke="#8E9199" stroke-width="8" stroke-linecap="round" />
    <rect x="8" y="16" width="84" height="78" rx="10" fill="#1B1D22" stroke={borde} stroke-width="4.5" />
    {#each { length: 5 }, k}
      <rect x="17" y={77 - k * 13.5} width="66" height="10" rx="3" fill={k < Math.ceil(q * 5) ? '#3FB56F' : '#30343C'} />
    {/each}
  {:else}
    {#each { length: 7 }, k}
      {const a = 180 + k * 30}
      <path
        d="M{punto(50, 68, 34, a).join(' ')}L{punto(50, 68, 44, a).join(' ')}"
        stroke={k === 6 ? '#F5A524' : 'var(--trazo)'} stroke-width="6" stroke-linecap="round"
      />
    {/each}
    <path d="M50 68L{punto(50, 68, 28, 360 - q * 180).join(' ')}" stroke={borde} stroke-width="6" stroke-linecap="round" />
    <circle cx="50" cy="68" r="6.5" fill={borde} />
  {/if}
</svg>

<style>
  svg { display: block; flex: none; }
</style>
