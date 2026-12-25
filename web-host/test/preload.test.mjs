import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { injectPreload, injectTouchIcon, preloadList } from '../preload.mjs';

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

test('значок для «Додому» — у самій сторінці (data:), без окремого запиту', () => {
  const html = readFileSync(new URL('../../shared/src/wasmJsMain/resources/index.html', import.meta.url), 'utf8');
  const png = readFileSync(new URL('../../shared/src/wasmJsMain/resources/apple-touch-icon.png', import.meta.url));
  const out = injectTouchIcon(html, png);
  assert.match(out, /<link rel="apple-touch-icon" sizes="180x180" href="data:image\/png;base64,iVBORw0KGgo[A-Za-z0-9+/=]+">/);
  assert.doesNotMatch(out, /rel="apple-touch-icon" href="apple-touch-icon.png"/);
  assert.throws(() => injectTouchIcon('<html></html>', png), /apple-touch-icon/);
});
