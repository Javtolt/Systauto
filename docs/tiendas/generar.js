const { chromium } = require('playwright');
const fs = require('fs');
const src = process.argv[2]; // carpeta con las capturas del emulador
const out = process.argv[3]; // carpeta de salida
fs.mkdirSync(out, { recursive: true });
const icono = (size, vb="14 14 80 80") => `<svg xmlns="http://www.w3.org/2000/svg" viewBox="${vb}" width="${size}" height="${size}">
<rect x="0" y="0" width="108" height="108" fill="#16171A"/>
<path d="M36.68,68 A20,20 0 1,1 71.32,68" stroke="#fff" stroke-width="5" stroke-linecap="round" fill="none"/>
<path d="M54,58 L66.7,45.3" stroke="#fff" stroke-width="4" stroke-linecap="round"/>
<circle cx="66.7" cy="45.3" r="4.5" fill="#0E7C6B"/></svg>`;
const font = `font-family: Roboto, 'Noto Sans', system-ui, sans-serif;`;
const capturas = [
  ['1-vehiculos.png', 'Todo tu garaje,<br>de un vistazo', false],
  ['2-ficha-oscuro.png', 'Sabe qué toca<br>y cuándo', true],
  ['3-repostaje-ticket.png', 'Una foto al ticket<br>y listo', false],
  ['5-lo-mas-urgente.png', 'Que no se te<br>pase nada', false],
  ['1-vehiculos-oscuro.png', 'También<br>en modo oscuro', true],
];
(async () => {
  const b = await chromium.launch();
  const p = await b.newPage();
  await p.setViewportSize({ width: 512, height: 512 });
  await p.setContent(`<body style="margin:0">${icono(512)}</body>`);
  await p.screenshot({ path: out + 'icono-512.png' });
  await p.setViewportSize({ width: 1024, height: 500 });
  await p.setContent(`<body style="margin:0;width:1024px;height:500px;background:#16171A;display:flex;align-items:center;gap:56px;padding-left:96px;box-sizing:border-box;${font}">
    <div style="width:190px;height:190px;border-radius:44px;overflow:hidden;flex:none;box-shadow:0 0 0 2px #2C2E33">${icono(190)}</div>
    <div style="color:#fff"><div style="font-size:76px;font-weight:700;letter-spacing:-1px">Systauto</div>
    <div style="font-size:34px;color:#B8BBC2;margin-top:10px;line-height:1.3">Revisiones, gastos y consumo<br>de tus vehículos, en un sitio.</div></div></body>`);
  await p.screenshot({ path: out + 'grafico-1024x500.png' });
  await p.setViewportSize({ width: 1080, height: 1920 });
  let i = 1;
  for (const [f, titulo, oscuro] of capturas) {
    const img = 'data:image/png;base64,' + fs.readFileSync(src + f).toString('base64');
    const bg = oscuro ? '#16171A' : '#F2F2F7', fg = oscuro ? '#fff' : '#111';
    await p.setContent(`<body style="margin:0;width:1080px;height:1920px;background:${bg};${font};overflow:hidden;display:flex;flex-direction:column;align-items:center">
      <div style="color:${fg};font-size:84px;font-weight:700;line-height:1.1;text-align:center;letter-spacing:-1.5px;margin-top:120px">${titulo}</div>
      <div style="margin-top:90px;width:760px;height:1351px;border-radius:72px;background:#0B0B0D;padding:18px;box-shadow:0 30px 80px rgba(0,0,0,${oscuro ? .6 : .18})">
        <img src="${img}" style="width:760px;height:1351px;border-radius:56px;display:block;object-fit:cover;object-position:top"></div></body>`);
    await p.screenshot({ path: out + `captura-${i++}.png` });
  }
  await b.close();
})();
