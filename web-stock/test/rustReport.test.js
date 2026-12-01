// Розбір звіту 1С ядром на Rust (WebAssembly) — той самий результат, що parseReport на JavaScript, і швидше.
// Потрібне зібране ядро: cd core && cargo build --release --lib --target wasm32-unknown-unknown
import { existsSync, readFileSync } from 'node:fs';
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { zipSync, strToU8 } from 'fflate';
import { parseReport } from '../src/report.js';
import { StockFileError } from '../src/xlsx.js';
import { fromCore, loadCore, parseReportRust } from '../src/rustReport.js';

const wasm = new URL('../../core/target/wasm32-unknown-unknown/release/chudo_core.wasm', import.meta.url);
const fileFetch = async () => ({ ok: true, arrayBuffer: async () => readFileSync(wasm) });
const built = existsSync(wasm);

test('відповідь ядра → як parseReport: лише ненульові кількості', () => {
  const r = fromCore({ ok: { stores: [{ code: '22', name: 'ЧО 22 Київ', city: 'Київ' }, { code: '62', name: 'ЧО 62 Одеса', city: 'Одеса' }],
    items: [{ barcode: '4820000000001', name: 'Лялька', code: 'BOC000001', article: '42233', qty: [4, 0] }], noBarcode: 1 } });
  assert.deepEqual(r.items.get('4820000000001'), { name: 'Лялька', code: 'BOC000001', article: '42233', q: { 22: 4 } });
  assert.equal(r.noBarcode, 1);
  assert.throws(() => fromCore('{"err":"Не знайшли шапку звіту"}'), (e) => e instanceof StockFileError && /шапку/.test(e.message));
});

const esc = (s) => s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
const col = (i) => { let n = i + 1; let s = ''; while (n > 0) { const m = (n - 1) % 26; s = String.fromCharCode(65 + m) + s; n = Math.floor((n - 1) / 26); } return s; };
function xlsx(rows) {
  const strings = new Map();
  const parts = ['﻿<?xml version="1.0" encoding="UTF-8"?><worksheet><sheetData>'];
  rows.forEach((row, i) => {
    const r = i + 1;
    let line = `<row r="${r}">`;
    row.forEach((v, c) => {
      if (v == null) return;
      const ref = col(c) + r;
      if (typeof v === 'number') line += `<c r="${ref}"><v>${v}</v></c>`;
      else { if (!strings.has(v)) strings.set(v, strings.size); line += `<c r="${ref}" t="s"><v>${strings.get(v)}</v></c>`; }
    });
    parts.push(line + '</row>');
  });
  parts.push('</sheetData></worksheet>');
  const sst = ['﻿<?xml version="1.0" encoding="UTF-8"?><sst>', ...[...strings.keys()].map((s) => `<si><t xml:space="preserve">${esc(s)}</t></si>`), '</sst>'];
  return zipSync({ '[Content_Types].xml': strToU8('<Types/>'), 'xl/worksheets/sheet1.xml': strToU8(parts.join('')), 'xl/SharedStrings.xml': strToU8(sst.join('')) });
}
function report(stores, products) {
  return [
    [null, 'Ведомость по партиям товаров на складах'], [],
    [null, 'Номенклатура, Код, Артикул', ...stores.flatMap((s) => [s, null])],
    [null, null, ...stores.flatMap(() => ['Штрих код', 'Конечный остаток'])],
    [null, null, ...stores.flatMap(() => [null, 'Количество'])],
    ...products.map(([b, bcs, qs], i) => [1000 + i, b, ...stores.flatMap((_, k) => [bcs[k] ?? null, qs[k] ?? null])]),
    [null, 'Итого', ...stores.flatMap(() => [null, 999])],
  ];
}
const plain = (r) => ({ stores: r.stores, noBarcode: r.noBarcode, items: [...r.items.entries()].sort(([a], [b]) => a.localeCompare(b)) });

test('ядро на Rust дає те саме, що JavaScript', { skip: !built && 'ядро wasm не зібране' }, async () => {
  assert.ok(await loadCore('core', fileFetch));
  const buf = xlsx(report(['ЧО 22 Київ (ТЦ «Ocean Plaza»)', 'ЧО 62 Одеса (ТРЦ Острів)', 'ЧО 22 Київ дубль'], [
    ['Лялька "Барбі", рожева & біла, BOC000001, 42233', ['4820000000001', '4820000000001'], [3, '2,5']],
    ["М'яч <гумовий>, BOC000002", [null, 4.820000000002e12], [null, 1]],
    ['Без штрихкоду, BOC000003', [null, null], [5, null]],
    ['Нуль, BOC000004', ['4820000000004'], [0, 0]],
    ['Лялька "Барбі", рожева & біла, BOC000001, 42233', ['4820000000001'], [1]],
    ['Пазл, ODR000005,', [null, null, '4820000000005'], [null, null, '1 000']],
  ]));
  assert.deepEqual(plain(await parseReportRust(buf, 'core')), plain(await parseReport(buf)));
  await assert.rejects(parseReportRust(xlsx([['Щось інше']]), 'core'), (e) => e instanceof StockFileError && /шапку/.test(e.message));
});

test('замір на звіті розміру реального (46 складів, 23 780 товарів)', { skip: (!built || !process.env.CHUDO_BENCH) && 'CHUDO_BENCH=1' }, async () => {
  await loadCore('core', fileFetch);
  const stores = Array.from({ length: 46 }, (_, k) => `ЧО ${String(k + 1).padStart(2, '0')} Місто${k + 1} (ТЦ «Центр ${k + 1}»)`);
  const products = Array.from({ length: 23780 }, (_, n) => {
    const i = n + 1; const bc = String(4820000000000 + i);
    return [`Товар ${i}, з комою, "лапки", BOC${String(i).padStart(6, '0')}, ${10000 + i}`, stores.map(() => bc), stores.map((_, k) => ((i + k) % 3 === 0 ? null : (i + k) % 7))];
  });
  const buf = xlsx(report(stores, products));
  const time = async (run) => { let best = Infinity; let r; for (let k = 0; k < 3; k++) { const t = performance.now(); r = await run(); best = Math.min(best, performance.now() - t); } return [Math.round(best), r]; };
  const [js, a] = await time(() => parseReport(buf));
  const [rs, b] = await time(() => parseReportRust(buf, 'core'));
  assert.equal(b.items.size, a.items.size);
  console.log(`BENCH ${(buf.length / 1048576).toFixed(1)} MB: JavaScript ${js} ms, Rust ${rs} ms (×${(js / rs).toFixed(1)})`);
});
