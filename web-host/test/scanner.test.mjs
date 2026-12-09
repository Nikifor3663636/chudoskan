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

function liveCtx(extra = {}) {
  const html = { kids: [], appendChild(e) { this.kids.push(e); } };
  const ctx = {
    document: { documentElement: html, body: { appendChild() {} }, createElement: el, addEventListener() {}, getElementById: () => null },
    ZXing: { BarcodeFormat: { EAN_13: 1, CODE_128: 2, ITF: 3 }, DecodeHintType: { POSSIBLE_FORMATS: "f", TRY_HARDER: "t" }, BrowserMultiFormatReader: class {} },
    window: {},
    navigator: { mediaDevices: { getUserMedia() {} } },
    setTimeout, clearTimeout,
    ...extra,
  };
  ctx.globalThis = ctx;
  return { ctx, html };
}

test("контрольна цифра: EAN-13, EAN-8, ITF-14", () => {
  const { ctx } = liveCtx();
  vm.runInNewContext(src, ctx);
  assert.equal(ctx.chudoGtinOk("4823115906120"), true);
  assert.equal(ctx.chudoGtinOk("4823115906121"), false);
  assert.equal(ctx.chudoGtinOk("96385074"), true);
  assert.equal(ctx.chudoGtinOk("14823115906127"), true);
  assert.equal(ctx.chudoGtinOk("BOC294611"), false);
});

test("ZXing: EAN — з першого кадру, Code 128 — коли прочитано двічі; формати й без TRY_HARDER", async () => {
  let callback; let hints;
  class Reader {
    constructor(h) { hints = h; }
    decodeFromConstraints(_c, _v, cb) { callback = cb; return Promise.resolve(); }
    reset() {}
  }
  const { ctx } = liveCtx();
  ctx.ZXing.BrowserMultiFormatReader = Reader;
  vm.runInNewContext(src, ctx);
  const got = [];
  ctx.chudoScan.live.start((code) => got.push(code), () => {});
  assert.deepEqual([...hints.get("f")], [1, 2, 3]);
  assert.equal(hints.has("t"), false);
  const r = (text) => ({ getText: () => text });
  callback(r("4823115906120"));
  callback(r("BOC294611"));
  assert.deepEqual(got, ["4823115906120"]);
  callback(r("BOC294611"));
  assert.deepEqual(got, ["4823115906120", "BOC294611"]);
  callback(r("4823115906121")); // хибна контрольна, один раз — не приймаємо
  assert.equal(got.length, 2);
  ctx.chudoScan.live.stop();
});

test("є вбудований BarcodeDetector — ним, а не ZXing", async () => {
  let zxing = false;
  const stream = { getTracks: () => [{ stop() {} }] };
  class Detector {
    static getSupportedFormats() { return Promise.resolve(["ean_13", "code_128", "qr_code"]); }
    constructor(o) { this.formats = o.formats; Detector.made = this; }
    detect() { return Promise.resolve([{ rawValue: "4823115906120" }]); }
  }
  const { ctx, html } = liveCtx({ BarcodeDetector: Detector });
  ctx.ZXing.BrowserMultiFormatReader = class { constructor() { zxing = true; } decodeFromConstraints() { return Promise.resolve(); } reset() {} };
  ctx.navigator.mediaDevices.getUserMedia = () => Promise.resolve(stream);
  vm.runInNewContext(src, ctx);
  const got = [];
  ctx.chudoScan.live.start((code) => got.push(code), () => {});
  html.kids[0].readyState = 4;
  html.kids[0].play = () => Promise.resolve();
  await new Promise((done) => setTimeout(done, 30));
  assert.equal(zxing, false);
  assert.deepEqual([...Detector.made.formats], ["ean_13", "code_128"]);
  assert.deepEqual(got, ["4823115906120"]);
  ctx.chudoScan.live.stop();
});

test("скан бере лише код у віконці й найближчий до центру", () => {
  const ctx = { document: { addEventListener() {} }, window: {}, navigator: {} };
  ctx.globalThis = ctx;
  vm.runInNewContext(src, ctx);
  // Кадр 1080×1920 у віконці 400×456: object-fit cover ховає верх і низ кадру.
  const r = ctx.chudoVisibleRect({ videoWidth: 1080, videoHeight: 1920, clientWidth: 400, clientHeight: 456 });
  assert.equal(Math.round(r.w), 1080);
  assert.equal(Math.round(r.h), 1231);
  assert.equal(Math.round(r.y), 344);
  // Код угорі кадру (схований) — не беремо.
  assert.equal(ctx.chudoPickCode([{ text: "4820000000001", x: 540, y: 120 }], r), null);
  // Із двох видимих — ближчий до центру.
  assert.equal(ctx.chudoPickCode([{ text: "far", x: 100, y: 500 }, { text: "mid", x: 560, y: 980 }], r), "mid");
});

test("place не чіпає стиль відео, якщо місце не змінилося", () => {
  const html = { appendChild() {} };
  class Reader { decodeFromConstraints() { return Promise.resolve(); } reset() {} }
  const ctx = {
    document: { documentElement: html, createElement: el, addEventListener() {}, getElementById: () => null },
    ZXing: { BarcodeFormat: {}, DecodeHintType: {}, BrowserMultiFormatReader: Reader },
    window: {}, navigator: { mediaDevices: { getUserMedia() {} } },
  };
  ctx.globalThis = ctx;
  vm.runInNewContext(src, ctx);
  ctx.chudoScan.live.start(() => {}, () => {});
  const v = ctx.chudoScan.live.video;
  ctx.chudoScan.live.place(0, 100, 400, 500);
  v.style.top = "changed";
  ctx.chudoScan.live.place(0, 100.2, 400, 500);
  assert.equal(v.style.top, "changed");
  ctx.chudoScan.live.place(0, 140, 400, 500);
  assert.equal(v.style.top, "140px");
});

test("автозум для дрібного коду й ліхтарик у темряві — один раз і не після кнопки", () => {
  const { ctx } = liveCtx();
  vm.runInNewContext(src, ctx);
  const live = ctx.chudoScan.live;
  const applied = [];
  const reported = [];
  live.track = { applyConstraints: (c) => { applied.push(JSON.parse(JSON.stringify(c))); return Promise.resolve(); } };
  live.caps = { maxZoom: 5, minZoom: 1, torch: true };
  live.onAuto = (json) => reported.push(JSON.parse(json));
  live.autoZoom();
  live.autoZoom();
  assert.deepEqual(applied, [{ advanced: [{ zoom: 2 }] }]);
  assert.deepEqual(reported, [{ zoom: 2, torch: false }]);

  // Людина сама натиснула зум — автоматика вже не наближає.
  live.zoomTouched = false; live.zoom = 1;
  live.setZoom(1);
  live.autoZoom();
  assert.equal(applied.length, 2);
  assert.deepEqual(applied[1], { advanced: [{ zoom: 1 }] });
  live.stop();
});

test("негатив кадру: світлий код на темному стає темним на світлому", () => {
  const data = new Uint8ClampedArray([10, 20, 30, 255, 250, 240, 230, 255]);
  const g = { drawImage() {}, getImageData: () => ({ data }), putImageData() {} };
  const canvas = { width: 0, height: 0, getContext: () => g };
  const { ctx } = liveCtx();
  ctx.document.createElement = () => canvas;
  vm.runInNewContext(src, ctx);
  const out = ctx.chudoScan.live.negative({}, { x: 0, y: 0, w: 2, h: 1 });
  assert.equal(out, canvas);
  assert.deepEqual([...data], [245, 235, 225, 255, 5, 15, 25, 255]);
});
