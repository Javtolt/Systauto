<script lang="ts">
  import { onMount } from 'svelte';
  import * as api from './api.ts';
  import { sesion } from './sesion.svelte.ts';

  // `null` mientras no se sabe.
  let hayCuentas = $state<boolean | null>(null);
  let email = $state('');
  let contrasena = $state('');
  let repetida = $state('');
  let error = $state('');
  let ocupado = $state(false);

  const mensaje = (e: unknown) => (e instanceof api.ErrorApi ? e.message : 'Algo ha fallado. Recarga la página.');

  onMount(async () => {
    try {
      hayCuentas = await api.hayCuentas();
    } catch (e) {
      error = mensaje(e);
    }
  });

  async function enviar(evento: SubmitEvent) {
    evento.preventDefault();
    error = '';
    if (!hayCuentas && contrasena !== repetida) {
      error = 'Las dos contraseñas no son iguales.';
      return;
    }
    ocupado = true;
    try {
      if (!hayCuentas) {
        await api.crearPrimeraCuenta(email, contrasena);
        hayCuentas = true;
      }
      await sesion.entrar(email, contrasena);
    } catch (e) {
      error = mensaje(e);
    } finally {
      ocupado = false;
    }
  }
</script>

<main class="acceso">
  <h1>Systauto</h1>
  {#if hayCuentas !== null}
    <p class="suave">
      {hayCuentas
        ? 'Entra con tu cuenta de Systauto, la misma que en el móvil.'
        : 'Crea tu cuenta. Es la primera de este servidor, así que será la de administración.'}
    </p>
    <form onsubmit={enviar}>
      <label>Correo <input type="email" autocomplete="username" required bind:value={email} /></label>
      <label>
        {hayCuentas ? 'Contraseña' : 'Contraseña (12 caracteres o más)'}
        <input
          type="password"
          autocomplete={hayCuentas ? 'current-password' : 'new-password'}
          minlength={hayCuentas ? undefined : 12}
          required
          bind:value={contrasena}
        />
      </label>
      {#if !hayCuentas}
        <label>
          Repite la contraseña
          <input type="password" autocomplete="new-password" required bind:value={repetida} />
        </label>
      {/if}
      <button class="principal" disabled={ocupado}>{hayCuentas ? 'Entrar' : 'Crear cuenta'}</button>
    </form>
  {/if}
  {#if error || sesion.error}<p class="error" role="alert">{error || sesion.error}</p>{/if}
</main>

<style>
  .acceso { max-width: 25rem; margin: 0 auto; padding: 3rem 1.25rem; }
  form { display: grid; gap: 1rem; margin-top: 1.5rem; }
  label { display: grid; gap: 0.3rem; font-size: 0.9rem; }
  input { padding: 0.7rem 0.8rem; border: 1px solid var(--linea); border-radius: 0.6rem; background: var(--tarjeta); color: inherit; font: inherit; }
</style>
