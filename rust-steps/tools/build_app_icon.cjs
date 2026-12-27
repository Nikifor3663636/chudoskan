// Значок приложения: ступени и точка на верхней. node tools/build_app_icon.cjs, потом python3 tools/build_app_icon.py
const { chromium } = require('playwright');
const { mkdirSync } = require('fs');
const { resolve } = require('path');

const steps = `<path d="M248 768H424V616H600V464H776" fill="none" stroke="#fff" stroke-width="92" stroke-linecap="round" stroke-linejoin="round"/>
<circle cx="688" cy="300" r="66" fill="#fff"/>`;
// Суперэллипс — та самая форма значков Apple.
const squircle = (() => {
  const n = 5, r = 512, pts = [];
  for (let i = 0; i < 360; i++) {
    const a = (i * Math.PI) / 180, c = Math.cos(a), s = Math.sin(a);
    pts.push(`${(r + r * Math.sign(c) * Math.abs(c) ** (2 / n)).toFixed(1)} ${(r + r * Math.sign(s) * Math.abs(s) ** (2 / n)).toFixed(1)}`);
  }
  return `M${pts.join('L')}Z`;
})();
const art = `<defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#F58A4B"/><stop offset=".5" stop-color="#E05F27"/><stop offset="1" stop-color="#A9330B"/></linearGradient>
<linearGradient id="s" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#fff" stop-opacity=".38"/><stop offset=".45" stop-color="#fff" stop-opacity="0"/></linearGradient></defs>
<path d="${squircle}" fill="url(#g)"/><path d="${squircle}" fill="none" stroke="url(#s)" stroke-width="10"/>${steps}`;
const svg = (size, pad) => {
  const k = (1024 - pad * 2) / 1024;
  return `<svg xmlns="http://www.w3.org/2000/svg" width="${size}" height="${size}" viewBox="0 0 1024 1024"><g transform="translate(${pad} ${pad}) scale(${k})">${art}</g></svg>`;
};

(async () => {
  const root = resolve(__dirname, '..');
  const browser = await chromium.launch();
  const page = await browser.newPage();
  const shot = async (name, size, pad) => {
    await page.setViewportSize({ width: size, height: size });
    await page.setContent(`<style>*{margin:0}svg{display:block}</style>${svg(size, pad)}`);
    const path = resolve(root, name);
    mkdirSync(resolve(path, '..'), { recursive: true });
    await page.screenshot({ path, omitBackground: true });
  };
  await shot('app/icons/app.png', 512, 12);
  await shot('app/icons/mac.png', 1024, 100); // у значков macOS вокруг пустое поле
  await shot('app/src/commonMain/composeResources/drawable/icon.png', 256, 6);
  await shot('app/src/commonMain/composeResources/drawable/tray.png', 64, 1);
  await browser.close();
})();
