<script lang="ts">
  // Entrar en la app del móvil escaneando un QR. El QR es una llave de la cuenta: caduca a los pocos minutos, vale una
  // sola vez y se anula al cerrar.
  import { onMount } from 'svelte';
  import { encode } from 'uqr';
  import { ErrorApi } from './api.ts';
  import { sesion } from './sesion.svelte.ts';
  import Ventana from './Ventana.svelte';
  import { cuentaAtras, direccionMovil, textoQr } from './vincular.ts';

  const { alCerrar }: { alCerrar: () => void } = $props();

  const CLAVE = 'systauto.direccion-movil';
  let texto = $state(localStorage.getItem(CLAVE) ?? '');
  let servidor = $state('');
  let codigo = $state('');
  let quedan = $state(0);
  let error = $state('');
  let ocupado = $state(false);
  let caduca = 0;
  /** Sube al pedir otro código, al cambiar la dirección y al cerrar: lo que llegue de uno anterior ya no se enseña. */
  let intento = 0;

  const qr = $derived(codigo && quedan > 0 ? encode(textoQr(servidor, codigo), { ecc: 'M', border: 4 }) : null);
  const trazo = $derived(
    qr?.data.flatMap((fila, y) => fila.map((negro, x) => (negro ? `M${x} ${y}h1v1h-1z` : ''))).join('')
  );

  onMount(() => {
    if (direccionMovil(texto)) void generar();
    const reloj = setInterval(contar, 1000);
    return () => {
      clearInterval(reloj);
      intento++;
      if (codigo) sesion.anularCodigo(codigo);
    };
  });

  function contar() {
    quedan = codigo ? Math.max(0, Math.ceil((caduca - Date.now()) / 1000)) : 0;
  }

  async function generar(evento?: SubmitEvent) {
    evento?.preventDefault();
    const direccion = direccionMovil(texto);
    if (!direccion) {
      error = 'Esa dirección no vale. Tiene que ser https, o la IP de Tailscale (empieza por 100).';
      return;
    }
    const este = ++intento;
    ocupado = true;
    error = '';
    try {
      const vinculo = await sesion.pedirCodigo();
      if (este !== intento) {
        sesion.anularCodigo(vinculo.codigo);
        return;
      }
      localStorage.setItem(CLAVE, texto.trim());
      servidor = direccion;
      codigo = vinculo.codigo;
      caduca = Date.parse(vinculo.caduca_en);
      contar();
    } catch (e) {
      if (este === intento) error = e instanceof ErrorApi ? e.message : 'Algo ha fallado. Recarga la página.';
    } finally {
      if (este === intento) ocupado = false;
    }
  }

  function cambiar() {
    intento++;
    ocupado = false;
    sesion.anularCodigo(codigo);
    codigo = '';
  }
</script>

<Ventana titulo="Conectar un móvil" {alCerrar}>
  {#if codigo}
    {#if qr}
      <svg viewBox="0 0 {qr.size} {qr.size}" role="img" aria-label="Código QR para entrar" shape-rendering="crispEdges">
        <path d={trazo} />
      </svg>
      <p>En la app del móvil, pulsa <strong>Entrar con un QR</strong>.</p>
      <p class="suave">Vale una vez y caduca en {cuentaAtras(quedan)}. No lo enseñes: quien lo escanee entra en tu cuenta.</p>
    {:else}
      <p>El código ha caducado.</p>
      <button class="principal" disabled={ocupado} onclick={() => generar()}>Crear otro</button>
    {/if}
    <p class="suave">
      Servidor: {servidor} · <button class="enlace cambiar" onclick={cambiar}>Cambiar</button>
    </p>
  {:else}
    <form onsubmit={generar}>
      <label for="direccion-movil">Dirección de Systauto para el móvil</label>
      <input
        id="direccion-movil"
        bind:value={texto}
        placeholder="systauto.tu-dominio.com"
        autocapitalize="off"
        autocomplete="off"
        spellcheck="false"
      />
      <p class="suave">Tu dominio o la IP de Tailscale de este servidor. Solo se pide una vez en este navegador.</p>
      <button class="principal" disabled={ocupado || !texto.trim()}>Crear el QR</button>
    </form>
  {/if}
  {#if codigo && servidor.startsWith('http:')}
    <p class="suave">Con esta dirección solo entra la app de pruebas de Android. El iPhone necesita https.</p>
  {/if}
  {#if error}<p class="error" role="alert">{error}</p>{/if}
</Ventana>

<style>
  p { margin: 0.6rem 0; }
  svg { display: block; width: 100%; border-radius: 0.8rem; background: #fff; fill: #000; }
  form { display: grid; gap: 0.6rem; }
  form p { margin: 0; }
  .principal { width: 100%; }
  .cambiar { text-decoration: underline; }
</style>
