// Значок приложения: ступени и точка на верхней. node tools/build_app_icon.cjs, потом python3 tools/build_app_icon.py
const { chromium } = require('playwright');
const { mkdirSync } = require('fs');
const { resolve } = require('path');

const steps = `<path d="M248 768H424V616H600V464H776" fill="none" stroke="#fff" stroke-width="92" stroke-linecap="round" stroke-linejoin="round"/>
<circle cx="688" cy="300" r="66" fill="#fff"/>`;
const art = `<rect width="1024" height="1024" rx="200" fill="#566BE4"/>${steps}`;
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
