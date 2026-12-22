// El QR para entrar en un móvil: la dirección del servidor y un código de un solo uso (`servidor/src/vincular.rs`).

/** Red de Tailscale: `*.ts.net` y 100.64.0.0/10. Tailscale ya cifra el camino, así que ahí se admite HTTP. */
function esTailscale(host: string): boolean {
  if (host.endsWith('.ts.net')) return true;
  const ip = /^100\.(\d+)\.\d+\.\d+$/.exec(host);
  return ip !== null && Number(ip[1]) >= 64 && Number(ip[1]) <= 127;
}

/**
 * Dirección con la que el móvil llega al servidor, a partir de lo que escribe el usuario. Una IP de Tailscale sola va
 * por HTTP al puerto de la app (no puede tener certificado); lo demás, por HTTPS. `null` si no vale.
 */
export function direccionMovil(texto: string): string | null {
  const t = texto.trim();
  if (!t) return null;
  let url: URL;
  try {
    url = new URL(t.includes('://') ? t : `https://${t}`);
  } catch {
    return null;
  }
  if (!t.includes('://') && esTailscale(url.hostname) && !url.hostname.endsWith('.ts.net')) {
    url = new URL(`http://${t}`);
    if (!url.port) url.port = '8480';
  }
  if (url.protocol !== 'https:' && !(url.protocol === 'http:' && esTailscale(url.hostname))) return null;
  if (url.username || url.password || url.search || url.hash) return null;
  return url.href.replace(/\/+$/, '');
}

export const textoQr = (servidor: string, codigo: string): string =>
  `systauto://conectar?${new URLSearchParams({ servidor, codigo })}`;

/** «4:05». */
export const cuentaAtras = (segundos: number): string =>
  `${Math.floor(segundos / 60)}:${String(segundos % 60).padStart(2, '0')}`;
