import { test } from 'node:test';
import assert from 'node:assert/strict';
import { injectPreload, preloadList } from '../preload.mjs';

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
