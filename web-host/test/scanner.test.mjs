// node --test web-host/test — відео камери має бути поза <body>: застосунок займає body тіньовим DOM,
// і все, що додано в body, браузер не показує (камера працює, а на екрані порожньо).
import { test } from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import vm from "node:vm";

const src = fs.readFileSync(new URL("../../shared/src/wasmJsMain/resources/scanner.js", import.meta.url), "utf8");

function el(tag) {
  return {
    tag, style: {}, attrs: {}, on: {},
    setAttribute(k, v) { this.attrs[k] = v; }, remove() { this.removed = true; },
    addEventListener(t, f) { this.on[t] = f; },
  };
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
    navigator: { mediaDevices: { getUserMedia() {} } },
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

test("зум і ліхтарик — лише якщо камера їх уміє", async () => {
  const html = { kids: [], appendChild(e) { this.kids.push(e); } };
  class Reader { decodeFromConstraints() { return Promise.resolve(); } reset() {} }
  const ctx = {
    document: { documentElement: html, body: { appendChild() {} }, createElement: el, addEventListener() {}, getElementById: () => null },
    ZXing: { BarcodeFormat: {}, DecodeHintType: {}, BrowserMultiFormatReader: Reader },
    window: {},
    navigator: { mediaDevices: { getUserMedia() {} } },
  };
  ctx.globalThis = ctx;
  vm.runInNewContext(src, ctx);
  let caps = null;
  ctx.chudoScan.live.start(() => {}, () => {}, (json) => { caps = JSON.parse(json); });
  const applied = [];
  const track = {
    getCapabilities: () => ({ zoom: { min: 1, max: 4 }, torch: true }),
    applyConstraints: (c) => { applied.push(c); return Promise.resolve(); },
  };
  const video = html.kids[0];
  video.srcObject = { getVideoTracks: () => [track] };
  video.on.playing();
  assert.deepEqual(caps, { maxZoom: 4, minZoom: 1, torch: true });
  ctx.chudoScan.live.setZoom(9);
  ctx.chudoScan.live.setTorch(true);
  assert.deepEqual(JSON.parse(JSON.stringify(applied)), [{ advanced: [{ zoom: 4 }] }, { advanced: [{ torch: true }] }]);

  // Камера без зуму й ліхтарика (частина iPhone): нічого не застосовуємо.
  ctx.chudoScan.live.stop();
  ctx.chudoScan.live.start(() => {}, () => {}, (json) => { caps = JSON.parse(json); });
  const plain = { getCapabilities: () => ({}), applyConstraints: () => { throw new Error("не має викликатись"); } };
  html.kids[1].srcObject = { getVideoTracks: () => [plain] };
  html.kids[1].on.playing();
  assert.deepEqual(caps, { maxZoom: 1, minZoom: 1, torch: false });
  ctx.chudoScan.live.setTorch(true);
});

test("скасування вибору фото завершує сканування", async () => {
  const input = { setAttribute() {}, click() {} };
  const ctx = { document: { createElement: () => input, addEventListener() {} }, ZXing: {} };
  vm.runInNewContext(src, ctx);
  const result = ctx.chudoScan.photo();
  input.oncancel();
  assert.equal(await result, null);
});

test("відсутня камера залишає ручне введення", () => {
  const ctx = { document: { addEventListener() {} }, navigator: {}, ZXing: {} };
  vm.runInNewContext(src, ctx);
  let message;
  ctx.chudoScan.live.start(() => {}, (error) => { message = error; });
  assert.match(message, /вручну/);
});
