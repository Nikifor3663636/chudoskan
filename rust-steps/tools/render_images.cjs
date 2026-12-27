// Рисунки книги (SVG/PNG) → PNG для приложения: Compose на Android не показывает SVG.
//   node tools/render_images.cjs <папка rust-lang/book/src/img>
const { chromium } = require('playwright');
const fs = require('fs'), path = require('path');
(async () => {
  const src = path.resolve(process.argv[2]);
  const out = path.resolve(__dirname, '../app/src/commonMain/composeResources/files/img');
  fs.mkdirSync(out, { recursive: true });
  const browser = await chromium.launch();
  const page = await browser.newPage({ deviceScaleFactor: 2, viewport: { width: 1200, height: 1200 } });
  for (const f of fs.readdirSync(src).filter(f => /^trpl.*\.(svg|png)$/.test(f))) {
    const target = path.join(out, f.replace(/\.\w+$/, '.png'));
    if (f.endsWith('.png')) { fs.copyFileSync(path.join(src, f), target); continue; }
    // У части рисунков размер задан в процентах — берём его из viewBox.
    const box = (fs.readFileSync(path.join(src, f), 'utf8').match(/viewBox="([^"]+)"/) || [, '0 0 600 400'])[1].split(/[\s,]+/).map(Number);
    const width = Math.min(560, Math.round(box[2] * 1.33));
    const uri = 'data:image/svg+xml;base64,' + fs.readFileSync(path.join(src, f)).toString('base64');
    await page.setContent(`<body style="margin:0;background:#fff"><div id=b style="display:inline-block;padding:12px"><img src="${uri}" style="display:block;width:${width}px;aspect-ratio:${box[2]}/${box[3]}"></div>`);
    await page.waitForFunction(() => { const i = document.querySelector('img'); return i.complete && i.naturalWidth > 0; });
    await page.locator('#b').screenshot({ path: target });
  }
  await browser.close();
})();
