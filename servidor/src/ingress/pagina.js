// Rutas relativas: dentro de Home Assistant la página vive bajo una ruta que cambia.
const el = (id) => document.getElementById(id);

function mostrarError(texto) {
  el("error").textContent = texto;
  el("error").hidden = !texto;
}

// Home Assistant deja de dar paso a la página si lleva un rato abierta: responde 401 él mismo, sin llegar al servidor.
const CADUCADA = "La página llevaba demasiado tiempo abierta. Recárgala y vuelve a intentarlo.";

function mostrar(hayCuentas) {
  el("alta").hidden = hayCuentas;
  el("lista").hidden = !hayCuentas;
}

async function cargar() {
  try {
    const respuesta = await fetch("estado");
    if (respuesta.status === 401) {
      mostrarError(CADUCADA);
      return;
    }
    if (!respuesta.ok) throw new Error();
    mostrar((await respuesta.json()).hay_cuentas);
  } catch {
    mostrarError("El servidor no responde. Espera unos segundos y recarga la página.");
  }
}

el("alta").addEventListener("submit", async (evento) => {
  evento.preventDefault();
  mostrarError("");
  const contrasena = el("contrasena").value;
  if (contrasena !== el("repetida").value) {
    mostrarError("Las dos contraseñas no son iguales.");
    return;
  }
  el("crear").disabled = true;
  try {
    const respuesta = await fetch("cuentas", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ email: el("email").value, contrasena }),
    });
    if (respuesta.ok) {
      el("alta").reset();
      mostrar(true);
    } else if (respuesta.status === 401) {
      mostrarError(CADUCADA);
    } else {
      const { error } = await respuesta.json().catch(() => ({}));
      mostrarError(error ? `No se pudo crear la cuenta: ${error}.` : "No se pudo crear la cuenta.");
    }
  } catch {
    mostrarError("El servidor no responde. Prueba otra vez.");
  } finally {
    el("crear").disabled = false;
  }
});

cargar();
