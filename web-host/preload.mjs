// Які wasm завантажувати одразу (index.html, /*PRELOAD*/…/*END*/) — без зайвого.
// both — потрібні обом версіям (WebAssembly й запасній JavaScript), wasm — лише версії WebAssembly.
// Файл без хешу в назві (skiko.wasm) жодна з версій не вантажить — пропускаємо; chudo_core.wasm вантажить core-loader.js.
// Запуск: node web-host/preload.mjs site/app
import { readFileSync, readdirSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';

const HASHED = /^[0-9a-f]{16,}\.wasm$/;
const PLACEHOLDER = /\/\*PRELOAD\*\/[\s\S]*?\/\*END\*\//;

/** {both, wasm}: wasm-файли з хешем, розкладені за тим, яка версія застосунку на них посилається. */
export function preloadList(wasmFiles, jsBundle, wasmBundle) {
  const both = [];
  const wasm = [];
  for (const f of [...wasmFiles].sort()) {
    if (!HASHED.test(f)) continue;
    if (jsBundle.includes(f)) both.push(f);
    else if (wasmBundle.includes(f)) wasm.push(f);
  }
  return { both, wasm };
}

/** index.html зі списком замість заглушки; заглушки немає — помилка (щоб збірка не пройшла мовчки). */
export function injectPreload(html, list) {
  if (!PLACEHOLDER.test(html)) throw new Error('index.html: немає /*PRELOAD*/…/*END*/');
  return html.replace(PLACEHOLDER, JSON.stringify(list));
}

const TOUCH_ICON = '<link rel="apple-touch-icon" href="apple-touch-icon.png">';

/**
 * Значок для екрана «Додому» — прямо в index.html (data:), а не окремим файлом. iPhone качає його сам, окремим
 * запитом, у мить «На екран „Додому“»; не встиг (повільна мережа, Приватний вузол iCloud) — замість значка сіра
 * літера «Ч». Зі сторінки, яка вже відкрилась, значок береться завжди.
 */
export function injectTouchIcon(html, png) {
  if (!html.includes(TOUCH_ICON)) throw new Error('index.html: немає <link rel="apple-touch-icon" href="apple-touch-icon.png">');
  return html.replace(TOUCH_ICON, `<link rel="apple-touch-icon" sizes="180x180" href="data:image/png;base64,${Buffer.from(png).toString('base64')}">`);
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const dir = process.argv[2];
  const read = (f) => readFileSync(join(dir, f), 'utf8');
  const list = preloadList(readdirSync(dir).filter((f) => f.endsWith('.wasm')), read('originJsChudoscan.js'), read('originWasmChudoscan.js'));
  if (!list.wasm.length || !list.both.length) throw new Error(`Не знайшов wasm застосунку й skiko: ${JSON.stringify(list)}`);
  const html = injectTouchIcon(injectPreload(read('index.html'), list), readFileSync(join(dir, 'apple-touch-icon.png')));
  writeFileSync(join(dir, 'index.html'), html);
  console.log('preload', JSON.stringify(list));
}
