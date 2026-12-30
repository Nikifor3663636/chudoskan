import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { cacheHeaders, contentHash, fileHashes, injectFiles, injectPreload, injectTouchIcon, preloadList } from '../preload.mjs';

const files = ['78671b24f3a978b3f01e.wasm', 'bccfa839aa4b38489c76.wasm', 'skiko.wasm', 'chudo_core.wasm'];
const jsBundle = 'fetch("bccfa839aa4b38489c76.wasm") ... "skiko.wasm"';
const wasmBundle = '"78671b24f3a978b3f01e.wasm" "bccfa839aa4b38489c76.wasm" "skiko.wasm"';

test('skiko — обом версіям, wasm застосунку — лише WebAssembly, без хешу — ніде', () => {
  assert.deepEqual(preloadList(files, jsBundle, wasmBundle), { both: ['bccfa839aa4b38489c76.wasm'], wasm: ['78671b24f3a978b3f01e.wasm'] });
});

test('файл, на який ніхто не посилається, не завантажуємо', () => {
  assert.deepEqual(preloadList(['0123456789abcdef0123.wasm'], '', ''), { both: [], wasm: [] });
});

test('список стає замість заглушки в index.html', () => {
  const html = 'var files = /*PRELOAD*/{ "both": [], "wasm": [] }/*END*/;';
  assert.equal(injectPreload(html, { both: ['a.wasm'], wasm: [] }), 'var files = {"both":["a.wasm"],"wasm":[]};');
});

test('без заглушки — помилка, а не тихо без попереднього завантаження', () => {
  assert.throws(() => injectPreload('<html></html>', { both: [], wasm: [] }), /PRELOAD/);
});

test('хеші — лише файлам, які можуть змінитися під тією самою назвою', () => {
  const names = ['index.html', 'sw.js', '_headers', 'skiko.wasm', 'originJsChudoscan.js.map', '78671b24f3a978b3f01e.wasm', 'zxing-0.21.3.js',
    'composeResources/ua.chudo.shared.res/drawable/ic_x.xml', 'chudo_core.wasm', 'originJsChudoscan.js'];
  const list = fileHashes(names, (f) => f);
  assert.deepEqual(Object.keys(list), ['chudo_core.wasm', 'composeResources/ua.chudo.shared.res/drawable/ic_x.xml', 'originJsChudoscan.js']);
  assert.equal(list['chudo_core.wasm'], contentHash('chudo_core.wasm'));
  assert.match(list['chudo_core.wasm'], /^[0-9a-f]{16}$/);
});

test('список хешів стає на своє місце в index.html; місця немає — помилка', () => {
  const html = readFileSync(new URL('../../shared/src/wasmJsMain/resources/index.html', import.meta.url), 'utf8');
  assert.match(injectFiles(html, { 'a.js': '0123456789abcdef' }), /<script type="application\/json" id="chudo-files">\{"a\.js":"0123456789abcdef"\}<\/script>/);
  assert.throws(() => injectFiles('<html></html>', {}), /chudo-files/);
});

test('Cloudflare: рік у кеші — лише незмінним файлам', () => {
  assert.equal(cacheHeaders(['index.html', 'zxing-0.21.3.js', 'originJsChudoscan.js', '78671b24f3a978b3f01e.wasm']),
    '/78671b24f3a978b3f01e.wasm\n  Cache-Control: public, max-age=31536000, immutable\n' +
    '/zxing-0.21.3.js\n  Cache-Control: public, max-age=31536000, immutable\n');
});

test('значок для «Додому» — у самій сторінці (data:), без окремого запиту', () => {
  const html = readFileSync(new URL('../../shared/src/wasmJsMain/resources/index.html', import.meta.url), 'utf8');
  const png = readFileSync(new URL('../../shared/src/wasmJsMain/resources/apple-touch-icon.png', import.meta.url));
  const out = injectTouchIcon(html, png);
  assert.match(out, /<link rel="apple-touch-icon" sizes="180x180" href="data:image\/png;base64,iVBORw0KGgo[A-Za-z0-9+/=]+">/);
  assert.doesNotMatch(out, /rel="apple-touch-icon" href="apple-touch-icon.png"/);
  assert.throws(() => injectTouchIcon('<html></html>', png), /apple-touch-icon/);
});
