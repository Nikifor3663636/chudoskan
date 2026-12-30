// Які wasm завантажувати одразу (index.html, /*PRELOAD*/…/*END*/) — без зайвого.
// both — потрібні обом версіям (WebAssembly й запасній JavaScript), wasm — лише версії WebAssembly.
// Файл без хешу в назві (skiko.wasm) жодна з версій не вантажить — пропускаємо; chudo_core.wasm — у самому index.html.
// Ще сюди ж: хеші файлів збірки для sw.js (після оновлення сайту завантажуються лише змінені) і _headers для Cloudflare.
// Запуск: node web-host/preload.mjs site/app — останнім, коли решта файлів уже готова.
import { createHash } from 'node:crypto';
import { readFileSync, readdirSync, writeFileSync } from 'node:fs';
import { join, relative, sep } from 'node:path';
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

const FILES = /<script type="application\/json" id="chudo-files">[\s\S]*?<\/script>/;
/** Назва з версією (zxing-0.21.3.js) — вміст не змінюється, як і у wasm з хешем. */
const VERSIONED = /-\d+\.\d+\.\d+\.(js|wasm)$/;
/** Без хешу в списку: сторінка й service worker (їх перевіряє браузер), карти коду, skiko.wasm (його не вантажить ніхто). */
const UNLISTED = /^(index\.html|sw\.js|skiko\.wasm|_headers)$|\.map$/;

/** Чи не змінюється файл з такою назвою ніколи (те саме правило — strategy() у sw.js). */
export const frozen = (name) => HASHED.test(name) || VERSIONED.test(name);

/** Хеш вмісту, як його рахує sw.js (hashOf): SHA-256, перші 16 знаків. */
export function contentHash(bytes) {
  return createHash('sha256').update(bytes).digest('hex').slice(0, 16);
}

/** {файл: хеш} для всіх файлів збірки, які можуть змінитися під тією самою назвою. [read](назва) — вміст. */
export function fileHashes(names, read) {
  return Object.fromEntries([...names].sort()
    .filter((f) => !UNLISTED.test(f) && !frozen(f))
    .map((f) => [f, contentHash(read(f))]));
}

/** index.html зі списком хешів; місця для нього немає — помилка. */
export function injectFiles(html, files) {
  if (!FILES.test(html)) throw new Error('index.html: немає <script type="application/json" id="chudo-files">');
  return html.replace(FILES, () => `<script type="application/json" id="chudo-files">${JSON.stringify(files)}</script>`);
}

/** _headers для Cloudflare Pages: файли, які не змінюються, браузер тримає рік і не перевіряє щоразу. */
export function cacheHeaders(names) {
  return [...names].sort().filter(frozen).map((f) => `/${f}\n  Cache-Control: public, max-age=31536000, immutable\n`).join('');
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
  const names = readdirSync(dir, { recursive: true, withFileTypes: true }).filter((e) => e.isFile())
    .map((e) => relative(dir, join(e.parentPath ?? e.path, e.name)).split(sep).join('/'));
  const files = fileHashes(names, (f) => readFileSync(join(dir, f)));
  if (!files['originJsChudoscan.js'] || !files['chudo_core.wasm']) throw new Error('Не знайшов файлів застосунку для списку хешів');
  const page = injectFiles(injectPreload(read('index.html'), list), files);
  writeFileSync(join(dir, 'index.html'), injectTouchIcon(page, readFileSync(join(dir, 'apple-touch-icon.png'))));
  writeFileSync(join(dir, '_headers'), cacheHeaders(names));
  console.log('preload', JSON.stringify(list), 'files', Object.keys(files).length);
}
