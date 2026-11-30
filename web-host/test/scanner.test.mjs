// node --test web-host/test — відео камери має бути поза <body>: застосунок займає body тіньовим DOM,
// і все, що додано в body, браузер не показує (камера працює, а на екрані порожньо).
import { test } from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import vm from "node:vm";

const src = fs.readFileSync(new URL("../../shared/src/wasmJsMain/resources/scanner.js", import.meta.url), "utf8");

function el(tag) {
  return { tag, style: {}, attrs: {}, setAttribute(k, v) { this.attrs[k] = v; }, remove() { this.removed = true; } };
}

test("живий скан кладе відео в <html>, а не в <body>", async () => {
  const html = { kids: [], appendChild(e) { this.kids.push(e); } };
  const body = { kids: [], appendChild(e) { this.kids.push(e); } };
  // #app зсунутий на виріз екрана iPhone; спершу його немає (null) — тоді без зсуву.
  let app = null;
  class Reader { decodeFromConstraints() { return Promise.resolve(); } reset() {} }
  const ctx = {
    document: { documentElement: html, body, createElement: el, addEventListener() {}, getElementById: () => app },
    ZXing: { BarcodeFormat: {}, DecodeHintType: {}, BrowserMultiFormatReader: Reader },
    window: {},
  };
  ctx.globalThis = ctx;
  vm.runInNewContext(src, ctx);
  ctx.chudoScan.live.start(() => {}, () => {});
  assert.equal(body.kids.length, 0);
  assert.equal(html.kids.length, 1);
  assert.equal(html.kids[0].tag, "video");

  ctx.chudoScan.live.place(0, 100, 400, 500);
  assert.equal(html.kids[0].style.display, "block");
  assert.equal(html.kids[0].style.width, "400px");
  assert.equal(html.kids[0].style.top, "100px");

  app = { getBoundingClientRect: () => ({ left: 0, top: 47 }) };
  ctx.chudoScan.live.place(0, 100, 400, 500);
  assert.equal(html.kids[0].style.top, "147px");
});
