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

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const dir = process.argv[2];
  const read = (f) => readFileSync(join(dir, f), 'utf8');
  const list = preloadList(readdirSync(dir).filter((f) => f.endsWith('.wasm')), read('originJsChudoscan.js'), read('originWasmChudoscan.js'));
  if (!list.wasm.length || !list.both.length) throw new Error(`Не знайшов wasm застосунку й skiko: ${JSON.stringify(list)}`);
  writeFileSync(join(dir, 'index.html'), injectPreload(read('index.html'), list));
  console.log('preload', JSON.stringify(list));
}
