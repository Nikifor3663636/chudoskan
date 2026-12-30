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
  class Reader { setHints() {} reset() {} }
  const ctx = {
    document: { documentElement: html, body, createElement: el, addEventListener() {}, getElementById: () => app },
    ZXing: { BarcodeFormat: {}, DecodeHintType: {}, MultiFormatReader: Reader },
    window: {},
    navigator: { mediaDevices: { getUserMedia: () => new Promise(() => {}) } },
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
  class Reader { setHints() {} reset() {} }
  const ctx = {
    document: { documentElement: html, body: { appendChild() {} }, createElement: el, addEventListener() {}, getElementById: () => null },
    ZXing: { BarcodeFormat: {}, DecodeHintType: {}, MultiFormatReader: Reader },
    window: {},
    navigator: { mediaDevices: { getUserMedia: () => new Promise(() => {}) } },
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
    ZXing: { BarcodeFormat: { EAN_13: 1, CODE_128: 2, ITF: 3 }, DecodeHintType: { POSSIBLE_FORMATS: "f", TRY_HARDER: "t" }, MultiFormatReader: class { setHints() {} reset() {} } },
    window: {},
    navigator: { mediaDevices: { getUserMedia: () => new Promise(() => {}) } },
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
  const all = [];
  class Reader { setHints(h) { all.push(h); } reset() {} }
  const { ctx, html } = liveCtx();
  ctx.ZXing.MultiFormatReader = Reader;
  ctx.navigator.mediaDevices.getUserMedia = () => Promise.resolve({ getTracks: () => [], getVideoTracks: () => [] });
  vm.runInNewContext(src, ctx);
  const live = ctx.chudoScan.live;
  // Кадри по черзі: EAN, Code 128 двічі, EAN з хибною контрольною, далі порожньо.
  const frames = ["4823115906120", "BOC294611", "BOC294611", "4823115906121"];
  live.zxingDecode = () => { const t = frames.shift(); return t ? { text: t, x: 0.5, y: 0.5, w: 0 } : null; };
  const got = [];
  live.start((code) => got.push(code), () => {});
  html.kids[0].readyState = 4;
  await new Promise((r) => setTimeout(r, 800));
  live.stop();
  assert.deepEqual([...all[0].get("f")], [1, 2, 3]);
  assert.equal(all[0].has("t"), false); // звичайний прохід — швидкий
  assert.equal(all[1].get("t"), true); // ретельний — окремий читач
  assert.deepEqual(got, ["4823115906120", "BOC294611"]);
});

test("ZXing читає лише видиму частину кадру (зменшену) і повертає координати в кадр відео", () => {
  const { ctx } = liveCtx();
  let drawn; let inverted = false;
  ctx.document.createElement = () => ({ getContext: () => ({ drawImage: (...a) => { drawn = a.slice(1); } }) });
  class Source { constructor(c) { this.c = c; } invert() { inverted = true; return this; } }
  Object.assign(ctx.ZXing, {
    HTMLCanvasElementLuminanceSource: Source,
    HybridBinarizer: class { constructor(s) { this.s = s; } },
    BinaryBitmap: class { constructor(b) { this.b = b; } },
  });
  vm.runInNewContext(src, ctx);
  const pt = (x, y) => ({ getX: () => x, getY: () => y });
  let resets = 0;
  const reader = {
    decodeWithState: () => ({ getText: () => " 4823115906120 ", getResultPoints: () => [pt(100, 200), pt(500, 200)] }),
    reset: () => { resets++; },
  };
  // Видима частина 2560×1440 з (100, 50): зменшуємо до 1280 завширшки — масштаб 0,5.
  const hit = ctx.chudoScan.live.zxingDecode(reader, {}, { x: 100, y: 50, w: 2560, h: 1440 }, true);
  assert.deepEqual(drawn, [100, 50, 2560, 1440, 0, 0, 1280, 720]);
  assert.equal(inverted, true);
  assert.equal(resets, 1);
  assert.deepEqual(JSON.parse(JSON.stringify(hit)), { text: "4823115906120", x: 100 + 300 / 0.5, y: 50 + 200 / 0.5, w: 400 / 0.5 });
  // Дробові межі віконця — до цілих пікселів (інакше браузер згладжує й тонкі смуги дрібного коду розмиваються).
  ctx.chudoScan.live.zxingDecode(reader, {}, { x: 307.62, y: 0, w: 664.76, h: 720 }, false);
  assert.deepEqual(drawn, [307, 0, 666, 720, 0, 0, 666, 720]);
  assert.equal(resets, 2);
  // Коду немає — ZXing кидає NotFoundException: null, і читач усе одно скинуто.
  reader.decodeWithState = () => { throw new Error("NotFound"); };
  assert.equal(ctx.chudoScan.live.zxingDecode(reader, {}, { x: 0, y: 0, w: 640, h: 480 }, false), null);
  assert.equal(resets, 3);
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
  class Reader { setHints() {} reset() {} }
  const ctx = {
    document: { documentElement: html, createElement: el, addEventListener() {}, getElementById: () => null },
    ZXing: { BarcodeFormat: {}, DecodeHintType: {}, MultiFormatReader: Reader },
    window: {}, navigator: { mediaDevices: { getUserMedia: () => new Promise(() => {}) } },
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

test("кожен другий кадр — звичайний; решта, поки коду немає, — поворот, негатив, ретельний прохід", () => {
  const { ctx } = liveCtx();
  vm.runInNewContext(src, ctx);
  const passes = (since) => [1, 2, 3, 4, 5, 6, 7, 8, 9, 10].map((f) => JSON.stringify(ctx.chudoScanPass(f, since)));
  assert.ok(passes(300).every((p) => p === "{}")); // щойно почали — лише звичайні
  assert.equal(passes(800).filter((p) => p === '{"angle":90}').length, 5);
  const long = passes(5000);
  assert.equal(long.filter((p) => p === "{}").length, 5);
  assert.equal(new Set(long).size, 6); // усі особливі проходи по разу
});

test("повернутий на 90° кадр: координати коду — назад у кадр відео", () => {
  const { ctx } = liveCtx();
  const g = { drawImage() {}, fillRect() {}, save() {}, restore() {}, translate() {}, rotate() {} };
  const canvas = { getContext: () => g };
  ctx.document.createElement = () => canvas;
  Object.assign(ctx.ZXing, { HTMLCanvasElementLuminanceSource: class {}, HybridBinarizer: class {}, BinaryBitmap: class {} });
  vm.runInNewContext(src, ctx);
  const pt = (x, y) => ({ getX: () => x, getY: () => y });
  // Кадр 800×600 → полотно 600×800; точка (x, y) кадру стає (600 - y, x).
  const reader = { decodeWithState: () => ({ getText: () => "4823115906120", getResultPoints: () => [pt(500, 200), pt(100, 200)] }), reset() {} };
  const hit = ctx.chudoScan.live.zxingDecode(reader, {}, { x: 10, y: 20, w: 800, h: 600 }, false, 90);
  assert.deepEqual([canvas.width, canvas.height], [600, 800]);
  assert.deepEqual([hit.x, hit.y, hit.w].map(Math.round), [10 + 200, 20 + 300, 400]);
});

test("камеру забрала iOS: пауза — запускаємо відео, кінець потоку чи немає кадрів — відкриваємо камеру знову", () => {
  const { ctx, html } = liveCtx();
  vm.runInNewContext(src, ctx);
  const live = ctx.chudoScan.live;
  live.start(() => {}, () => {});
  live.place(0, 100, 400, 500);
  const v = html.kids[0];
  let plays = 0;
  v.play = () => { plays++; return Promise.resolve(); };
  v.paused = true;
  const track = { readyState: "live", stop() {} };
  live.stream = { getTracks: () => [track], getVideoTracks: () => [track] };
  live.tickAt = 1000;
  assert.equal(live.revive(v, 1300), false);
  assert.equal(plays, 1);
  // Вкладка схована — не чіпаємо й відлік кадрів починаємо наново.
  ctx.document.hidden = true;
  assert.equal(live.revive(v, 9000), false);
  ctx.document.hidden = false;
  assert.equal(live.revive(v, 9300), false);
  track.readyState = "ended";
  assert.equal(live.revive(v, 9600), true);
  assert.equal(v.removed, true);
  assert.equal(html.kids.length, 2);
  assert.equal(html.kids[1].style.top, "100px"); // нове відео — на тому самому місці
  // Потік живий, а кадрів немає довше STALL_MS.
  live.stream = { getTracks: () => [], getVideoTracks: () => [{ readyState: "live" }] };
  live.tickAt = 1000;
  assert.equal(live.revive(html.kids[1], 6000), true);
  assert.equal(html.kids.length, 3);
  live.stop();
});

test("поки набирають у справжньому полі, відео камери сховане", () => {
  const html = { kids: [], appendChild(e) { this.kids.push(e); } };
  let active = null;
  const ctx = {
    document: { documentElement: html, body: html, createElement: el, addEventListener() {}, getElementById: () => null, get activeElement() { return active; } },
    ZXing: { BarcodeFormat: {}, DecodeHintType: {}, MultiFormatReader: class { setHints() {} reset() {} } },
    window: {}, setTimeout: () => 0,
    navigator: { mediaDevices: { getUserMedia: () => new Promise(() => {}) } },
  };
  ctx.globalThis = ctx;
  vm.runInNewContext(src, ctx);
  const live = ctx.chudoScan.live;
  live.start(() => {}, () => {});
  const v = html.kids[0];
  live.place(10, 20, 300, 200);
  assert.equal(v.style.display, "block");
  active = { classList: { contains: (c) => c === "chudo-input" } };
  live.place(10, 20, 300, 200);
  assert.equal(v.style.display, "none");
});

test("відео сканера стоїть за стилем #app, а не за його прямокутником (прокрутка під клавіатурою)", () => {
  const html = { kids: [], appendChild(e) { this.kids.push(e); } };
  // Клавіатура відкрита: iOS прокрутив сторінку на 50, прямокутник #app «з'їхав» на -50, а стиль — ні.
  const app = { getBoundingClientRect: () => ({ left: 0, top: -50 }) };
  const ctx = {
    document: { documentElement: html, body: html, createElement: el, addEventListener() {}, getElementById: () => app, activeElement: null },
    getComputedStyle: () => ({ left: "0px", top: "47px" }),
    ZXing: { BarcodeFormat: {}, DecodeHintType: {}, MultiFormatReader: class { setHints() {} reset() {} } },
    window: {}, setTimeout: () => 0,
    navigator: { mediaDevices: { getUserMedia: () => new Promise(() => {}) } },
  };
  ctx.globalThis = ctx;
  vm.runInNewContext(src, ctx);
  ctx.chudoScan.live.start(() => {}, () => {});
  ctx.chudoScan.live.place(0, 100, 400, 500);
  assert.equal(html.kids[0].style.top, "147px");
});

test("zxing-cpp готовий — читає ним; EAN одразу, координати — у кадр відео", async () => {
  const { ctx, html } = liveCtx();
  const data = new Uint8ClampedArray(4 * 4 * 4);
  ctx.navigator.mediaDevices.getUserMedia = () => Promise.resolve({ getTracks: () => [], getVideoTracks: () => [] });
  const pos = { topLeft: { x: 0, y: 1 }, topRight: { x: 4, y: 1 }, bottomRight: { x: 4, y: 3 }, bottomLeft: { x: 0, y: 3 } };
  let prepared = 0;
  ctx.ZXingWASM = {
    prepareZXingModule: (o) => { prepared++; assert.equal(o.overrides.locateFile("zxing_reader.wasm", "x/"), "zxing-cpp-3.1.9.wasm"); return Promise.resolve(); },
    readBarcodes: async () => [{ isValid: true, text: "4823115906120", position: pos }],
  };
  vm.runInNewContext(src, ctx);
  const create = ctx.document.createElement;
  ctx.document.createElement = (t) => (t === "canvas" ? { getContext: () => ({ drawImage() {}, getImageData: () => ({ data }) }) } : create(t));
  assert.equal(await ctx.chudoCpp.load(), true);
  const live = ctx.chudoScan.live, got = [];
  const [hit] = await live.cppDecode({}, { x: 10, y: 20, w: 4, h: 4 }, true);
  assert.deepEqual([hit.x, hit.y, hit.w], [12, 22, 4]);
  live.start((c) => got.push(c), () => {});
  Object.assign(html.kids[0], { readyState: 4, videoWidth: 4, videoHeight: 4, clientWidth: 4, clientHeight: 4 });
  await new Promise((r) => setTimeout(r, 300));
  live.stop();
  assert.equal(prepared, 1);
  assert.equal(got[0], "4823115906120");
});

test("різкість: рівне тло не змінюється, край стає крутішим", () => {
  const { ctx } = liveCtx();
  vm.runInNewContext(src, ctx);
  const w = 40, h = 12, d = new Uint8ClampedArray(w * h * 4);
  for (let i = 0; i < w * h; i++) d[i * 4] = d[i * 4 + 1] = d[i * 4 + 2] = i % w < 20 ? 100 : 140;
  ctx.chudoSharpen(d, w, h, {});
  const at = (x) => d[(6 * w + x) * 4];
  assert.equal(at(2), 100);
  assert.equal(at(37), 140);
  assert.ok(at(18) < 90 && at(21) > 150);
});

test("чужий номер з кадру з різкістю (один раз) не приймаємо; двічі поспіль — так", async () => {
  const { ctx, html } = liveCtx();
  ctx.navigator.mediaDevices.getUserMedia = () => Promise.resolve({ getTracks: () => [], getVideoTracks: () => [] });
  vm.runInNewContext(src, ctx);
  ctx.chudoCpp.ready = true;
  const live = ctx.chudoScan.live, got = [];
  const sharp = ["5824011643101", "4823115906120", "4823115906120"]; // звичайні кадри порожні
  live.cppDecode = async (v, r, s) => { const t = s && sharp.shift(); return t ? [{ text: t, x: 0.5, y: 0.5, w: 0 }] : []; };
  live.start((c) => got.push(c), () => {});
  html.kids[0].readyState = 4;
  await new Promise((r) => setTimeout(r, 1000));
  live.stop();
  assert.deepEqual(got, ["4823115906120"]);
});

test("iPhone: BarcodeDetector не беремо, а кадри йдуть і без requestVideoFrameCallback", async () => {
  let native = false;
  const { ctx, html } = liveCtx({ BarcodeDetector: class { static getSupportedFormats() { native = true; return Promise.resolve(["ean_13"]); } detect() { return Promise.resolve([]); } } });
  Object.assign(ctx.navigator, { userAgent: "Mozilla/5.0 (iPhone; CPU iPhone OS 18_7 like Mac OS X)" });
  ctx.navigator.mediaDevices.getUserMedia = () => Promise.resolve({ getTracks: () => [], getVideoTracks: () => [] });
  vm.runInNewContext(src, ctx);
  ctx.chudoCpp.ready = true;
  const live = ctx.chudoScan.live, got = [];
  live.cppDecode = async () => [{ text: "4823115906120", x: 0.5, y: 0.5, w: 0 }];
  live.start((c) => got.push(c), () => {});
  Object.assign(html.kids[0], { readyState: 4, requestVideoFrameCallback: () => 1 }); // Safari «мовчить»
  await new Promise((r) => setTimeout(r, 700));
  live.stop();
  assert.equal(native, false);
  assert.equal(got[0], "4823115906120");
});

test("сканер відкрили раніше, ніж завантажились розпізнавачі, — чекає їх, а не відмовляє", async () => {
  const { ctx, html } = liveCtx();
  const lib = ctx.ZXing;
  delete ctx.ZXing;
  let loaded;
  ctx.chudoLibraries = () => new Promise((done) => { loaded = () => { ctx.ZXing = lib; done(); }; });
  let camera = 0, error = null;
  ctx.navigator.mediaDevices.getUserMedia = () => { camera++; return new Promise(() => {}); };
  vm.runInNewContext(src, ctx);
  ctx.chudoScan.live.start(() => {}, (e) => { error = e; });
  assert.equal(html.kids[0].tag, "video");
  assert.equal(camera, 0);
  loaded();
  await new Promise((r) => setTimeout(r, 20));
  assert.equal(camera, 1);
  assert.equal(error, null);
  ctx.chudoScan.live.stop();
});

test("розпізнавачі не завантажились (немає мережі) — пояснення, а не порожня камера", async () => {
  const { ctx } = liveCtx();
  delete ctx.ZXing;
  ctx.chudoLibraries = () => Promise.reject(new Error("zxing"));
  vm.runInNewContext(src, ctx);
  let error = null;
  ctx.chudoScan.live.start(() => {}, (e) => { error = e; });
  await new Promise((r) => setTimeout(r, 20));
  assert.match(error, /вручну/);
});

test("розпізнавачі не заважають запуску: у сторінці їх немає окремими скриптами, лише після відкриття", () => {
  const page = fs.readFileSync(new URL("../../shared/src/wasmJsMain/resources/index.html", import.meta.url), "utf8");
  assert.doesNotMatch(page, /<script src="zxing/);
  assert.match(page, /window\.chudoLibraries = /);
  assert.match(src, /window\.chudoStarted \|\| Promise\.resolve\(\)/);
});
