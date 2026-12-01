// Розбір звіту 1С ядром на Rust (WebAssembly) — той самий, що на Android, у рази швидший за JavaScript.
// Ядро — chudo_core.wasm веб-версії (../app/). Не завантажилось — повертаємо null, і працює розбір на JavaScript.

import { StockFileError } from './report.js';

/** Відповідь ядра `{ok: {stores, items: [{barcode, name, code, article, qty}], noBarcode}}` → як parseReport. */
export function fromCore(json) {
  const answer = typeof json === 'string' ? JSON.parse(json) : json;
  if (answer.err != null) throw new StockFileError(String(answer.err));
  const { stores, items, noBarcode } = answer.ok;
  const map = new Map();
  for (const item of items) {
    // qty — кількість у кожному складі в порядку stores; лишаємо ненульові, як parseReport.
    const q = {};
    item.qty.forEach((v, i) => { if (v > 0) q[stores[i].code] = v; });
    map.set(item.barcode, { name: item.name, code: item.code, article: item.article, q });
  }
  return { stores: stores.map(({ code, name, city }) => ({ code, name, city })), items: map, noBarcode };
}

let core = null;

/** Ядро з [url]; помилка завантаження — null (тоді JavaScript). */
export async function loadCore(url, fetchImpl = globalThis.fetch) {
  if (core) return core;
  try {
    const response = await fetchImpl(url);
    if (!response.ok) return null;
    const { instance } = await WebAssembly.instantiate(await response.arrayBuffer(), {});
    const e = instance.exports;
    if (!e.chudo_stock_report || !e.chudo_bytes) return null; // старе ядро без розбору звіту
    core = e;
    return core;
  } catch {
    return null;
  }
}

/** Розбір [buf] (Uint8Array .xlsx) ядром; ядра немає — null. Помилки звіту — StockFileError, як у parseReport. */
export async function parseReportRust(buf, url = new URL('../app/chudo_core.wasm', location.href).href) {
  const e = await loadCore(url);
  if (!e) return null;
  const p = e.chudo_bytes(buf.length);
  new Uint8Array(e.memory.buffer, p, buf.length).set(buf);
  const r = e.chudo_stock_report(p, buf.length); // буфер звільняє ядро
  try {
    const mem = new Uint8Array(e.memory.buffer);
    let end = r;
    while (mem[end]) end++;
    return fromCore(new TextDecoder().decode(mem.subarray(r, end)));
  } finally {
    e.chudo_free(r);
  }
}
