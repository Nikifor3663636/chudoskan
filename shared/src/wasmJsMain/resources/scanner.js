// Штрихкод с фото: камера iPhone через <input capture>, распознавание — ZXing (EAN-13/8, UPC, Code128, ITF, Code 39/93, Codabar).

// Формати ZXing: товарні EAN/UPC, Code 128 (наші BOC), ITF-14 на коробках, Code 39/93, Codabar.
function chudoFormats() {
  const F = (globalThis.ZXing && ZXing.BarcodeFormat) || {};
  return [F.EAN_13, F.EAN_8, F.UPC_A, F.UPC_E, F.CODE_128, F.ITF, F.CODE_39, F.CODE_93, F.CODABAR].filter((f) => f !== undefined);
}

// Контрольна цифра GTIN (EAN-8/13, UPC-A, ITF-14).
function chudoGtinOk(code) {
  if (!/^(\d{8}|\d{12,14})$/.test(code)) return false;
  let sum = 0;
  for (let i = code.length - 2, k = 0; i >= 0; i--, k++) sum += (code.charCodeAt(i) - 48) * (k % 2 === 0 ? 3 : 1);
  return (10 - (sum % 10)) % 10 === code.charCodeAt(code.length - 1) - 48;
}
globalThis.chudoGtinOk = chudoGtinOk;

// Розпізнавачі завантажуються після відкриття застосунку (index.html, chudoLibraries). Сканер відкрили раніше — чекаємо
// їх тут; уже є (чи сторінка їх не вантажить) — одразу далі, без паузи.
function chudoLibrariesReady() {
  if (globalThis.ZXing) return null;
  const load = globalThis.chudoLibraries;
  return typeof load === "function" ? load().catch(() => {}) : null;
}

globalThis.chudoScan = {
  photo() {
    return new Promise((resolve, reject) => {
      // Камеру відкриваємо одразу: Safari дозволяє це лише в мить натискання, чекати бібліотеку до неї не можна.
      const loading = chudoLibrariesReady();
      if (!globalThis.ZXing && !loading) return reject(new Error("Розпізнавання фото недоступне."));
      const input = document.createElement("input");
      input.type = "file";
      input.accept = "image/*";
      input.setAttribute("capture", "environment");
      input.oncancel = () => resolve(null);
      input.onchange = async () => {
        const file = input.files && input.files[0];
        if (!file) return resolve(null);
        await loading;
        if (!globalThis.ZXing) return reject(new Error("Розпізнавання фото недоступне."));
        const url = URL.createObjectURL(file);
        try {
          const hints = new Map([[ZXing.DecodeHintType.TRY_HARDER, true]]);
          const reader = new ZXing.BrowserMultiFormatReader(hints);
          const result = await reader.decodeFromImageUrl(url);
          resolve(result.getText());
        } catch (e) {
          resolve(null); // не нашли штрихкод на фото
        } finally {
          URL.revokeObjectURL(url);
        }
      };
      input.click();
    });
  },
};

// Що з кадру камери видно у віконці застосунку (object-fit: cover обрізає краї) — у пікселях відео.
// Штрихкод поза віконцем не читаємо: інакше скан ловить сусідній товар, якого касир не бачить.
function chudoVisibleRect(v) {
  const vw = v.videoWidth, vh = v.videoHeight;
  const W = v.clientWidth, H = v.clientHeight;
  if (!vw || !vh || !W || !H) return { x: 0, y: 0, w: vw || 1, h: vh || 1 };
  const s = Math.max(W / vw, H / vh);
  const w = W / s, h = H / s;
  return { x: (vw - w) / 2, y: (vh - h) / 2, w, h };
}
globalThis.chudoVisibleRect = chudoVisibleRect;

// Із знайдених кодів ({text, x, y} — центр у пікселях відео) — лише видимі, найближчий до центру віконця.
function chudoPickCode(found, r) {
  const pad = 0.04;
  const cx = r.x + r.w / 2, cy = r.y + r.h / 2;
  let best = null, bestD = Infinity;
  for (const f of found) {
    if (!f.text) continue;
    if (f.x < r.x - r.w * pad || f.x > r.x + r.w * (1 + pad) || f.y < r.y - r.h * pad || f.y > r.y + r.h * (1 + pad)) continue;
    const d = (f.x - cx) * (f.x - cx) + (f.y - cy) * (f.y - cy);
    if (d < bestD) { bestD = d; best = f.text; }
  }
  return best;
}
globalThis.chudoPickCode = chudoPickCode;

// Живий скан у браузері: відео з задньої камери поверх області сканера в застосунку.
// Chrome на Android — вбудований BarcodeDetector, Safari на iPhone — ZXing. Область задає застосунок через place(x, y, w, h).
// Як на Android: автозум для дрібних кодів, ліхтарик у темряві, негатив (світлий код на темному), перефокус.
const CHUDO_SCAN = {
  GAP_MS: 60, // не частіше одного розпізнавання на 60 мс
  ZXING_GAP_MS: 90, // Safari (ZXing у JS): пауза між кадрами — щоб не гріти старі iPhone
  ZXING_REST_MS: 35, // і щонайменше стільки відпочинку після кадру — застосунок не гальмує
  HINT_MS: 8000, // стільки без жодного коду — підказка під камерою з даними для підтримки
  ZXING_MAX_W: 1280, // видиму частину кадру зменшуємо до такої ширини перед ZXing
  INVERT_AFTER_MS: 1200, // довго нічого — пробуємо негатив
  TURN_AFTER_MS: 400, // ZXing бачить лише горизонтальний код (±20°): нічого — пробуємо повернутий кадр
  HARD_MAX_MS: 200, // ретельний прохід (весь кадр) — лише якщо телефон встигає його за цей час
  IDLE_ZOOM_MS: 3000, // iPhone Pro зблизька не фокусується: довго нічого — наближаємо, щоб код тримали далі
  FRAME_WAIT_MS: 150, // стільки чекаємо, що браузер повідомить про новий кадр
  STALL_MS: 4000, // камера не дає кадрів (iOS забрала її) — відкриваємо знову
  REFOCUS_MS: 2500, // довго нічого — перефокус
  DARK_LUMA: 40, // середня яскравість кадру (0–255) нижче — темно
  DARK_CHECKS: 6, // скільки перевірок поспіль (раз на ~0,3 с) темно, щоб увімкнути ліхтарик
  SMALL_CODE: 0.28, // код вужчий за цю частку віконця — наближаємо
  AUTO_ZOOM: 2,
};
globalThis.CHUDO_SCAN = CHUDO_SCAN;

// Як читати цей кадр у ZXing. Кожен другий — звичайний; решта, поки коду немає, — повернутий на 90°,
// а довго нічого — ще негатив, нахил 45° / 135° і ретельний прохід (код не по центру).
const CHUDO_PASSES = [{ angle: 90 }, { invert: true }, { angle: 45 }, { angle: 135 }, { hard: true }];
function chudoScanPass(frame, sinceSeenMs) {
  if (frame % 2 || sinceSeenMs <= CHUDO_SCAN.TURN_AFTER_MS) return {};
  if (sinceSeenMs <= CHUDO_SCAN.INVERT_AFTER_MS) return CHUDO_PASSES[0];
  return CHUDO_PASSES[(frame / 2) % CHUDO_PASSES.length];
}
globalThis.chudoScanPass = chudoScanPass;

// Основний розпізнавач там, де немає BarcodeDetector (iPhone): zxing-cpp у WebAssembly. ZXing на JS не бере навіть
// трохи м'який код, який оку здається чітким; він лишається запасним — поки wasm вантажиться чи якщо не завантажився.
const CHUDO_CPP = {
  ready: false,
  loading: null,
  options: { formats: ["EAN-13", "EAN-8", "UPC-A", "UPC-E", "Code128", "ITF", "Code39", "Code93", "Codabar"], maxNumberOfSymbols: 4, tryHarder: true, tryRotate: true, tryInvert: true },
  load() {
    const lib = globalThis.ZXingWASM;
    if (this.loading || !lib) return this.loading || Promise.resolve(false);
    this.loading = Promise.resolve()
      .then(() => lib.prepareZXingModule({
        overrides: { locateFile: (path, prefix) => (/\.wasm$/.test(path) ? "zxing-cpp-3.1.9.wasm" : prefix + path) },
        fireImmediately: true,
      }))
      .then(() => { this.ready = true; return true; })
      .catch(() => { this.loading = null; return false; }); // мережі немає — спробуємо при наступному відкритті сканера
    return this.loading;
  },
};
globalThis.chudoCpp = CHUDO_CPP;

// Кадр (RGBA) → сірий, згладжений 3×3 (шум) і з посиленою різкістю (вікно 9×9, ×4): м'які, дрібні й надруковані
// на етикетці смуги знову розділяються. Результат — у тому самому RGBA.
function chudoSharpen(d, w, h, buf) {
  const n = w * h;
  if (!buf.a || buf.a.length !== n) { buf.a = new Float32Array(n); buf.b = new Float32Array(n); buf.t = new Float32Array(n); }
  const { a, b, t } = buf;
  for (let i = 0, k = 0; i < n; i++, k += 4) a[i] = (d[k] * 77 + d[k + 1] * 150 + d[k + 2] * 29) / 256;
  const box = (src, dst, r) => {
    const m = 1 / (2 * r + 1);
    for (let y = 0; y < h; y++) {
      const o = y * w;
      let s = src[o] * (r + 1);
      for (let x = 0; x < r; x++) s += src[o + Math.min(x, w - 1)];
      for (let x = 0; x < w; x++) {
        s += src[o + Math.min(x + r, w - 1)] - (x ? src[o + Math.max(x - r - 1, 0)] : src[o]);
        t[o + x] = s * m;
      }
    }
    for (let y = 0; y < h; y++) {
      const o = y * w;
      for (let x = 0; x < w; x++) dst[o + x] = 0;
      for (let j = -r; j <= r; j++) {
        const q = Math.max(0, Math.min(h - 1, y + j)) * w;
        for (let x = 0; x < w; x++) dst[o + x] += t[q + x] * m;
      }
    }
  };
  box(a, a, 1);
  box(a, b, 4);
  for (let i = 0, k = 0; i < n; i++, k += 4) {
    const v = a[i] + 4 * (a[i] - b[i]);
    d[k] = d[k + 1] = d[k + 2] = v; // Uint8ClampedArray сам обмежує 0–255
  }
}
globalThis.chudoSharpen = chudoSharpen;

// Поки людина набирає штрихкод у справжньому полі (iPhone), відео камери ховаємо: клавіатура зсуває
// екран, і відео опинялося поверх поля й списку знайденого.
function chudoTyping() {
  const a = typeof document !== "undefined" ? document.activeElement : null;
  return !!(a && a.classList && a.classList.contains("chudo-input"));
}

// Де стоїть #app (position: fixed, відступи — виріз екрана): з його стилю, не залежить від прокрутки.
function chudoAppOrigin() {
  const app = typeof document !== "undefined" ? document.getElementById("app") : null;
  if (!app) return { left: 0, top: 0 };
  if (typeof getComputedStyle === "function") {
    const cs = getComputedStyle(app);
    const left = parseFloat(cs.left), top = parseFloat(cs.top);
    if (isFinite(left) && isFinite(top)) return { left, top };
  }
  return app.getBoundingClientRect();
}

// iPhone / iPad: там читаємо лише своїм розпізнавачем. BarcodeDetector у Safari може бути, але нічого не знаходити.
function chudoApple() {
  const n = typeof navigator !== "undefined" ? navigator : {};
  return /iPhone|iPad|iPod/.test(n.userAgent || "") || (n.platform === "MacIntel" && n.maxTouchPoints > 1);
}

// Наступний кадр відео — або за FRAME_WAIT_MS, якщо браузер про нього не повідомив: Safari інколи не викликає
// requestVideoFrameCallback зовсім, і скан стояв при живій картинці камери.
function chudoNextFrame(v, fn) {
  let done = false;
  const go = () => { if (!done) { done = true; clearTimeout(t); fn(); } };
  const t = setTimeout(go, CHUDO_SCAN.FRAME_WAIT_MS);
  if (v.requestVideoFrameCallback) v.requestVideoFrameCallback(go); else go();
}

const chudoNow = () => (globalThis.performance && performance.now ? performance.now() : Date.now());

globalThis.chudoScan.live = {
  reader: null,
  video: null,
  track: null,
  caps: { maxZoom: 1, minZoom: 1, torch: false },
  zoom: 1,
  torch: false,
  // Людина сама натиснула зум / ліхтарик — автоматика їй не заважає.
  zoomTouched: false,
  torchTouched: false,
  onAuto: null,
  // onCaps(json) — що вміє камера (зум, ліхтарик): кнопки показуються лише там, де браузер це дозволяє.
  // onAuto(json) — автоматика сама змінила зум чи ліхтарик: {"zoom":2,"torch":true}, щоб кнопки показали те саме.
  start(onCode, onError, onCaps, onAuto) {
    this.stop();
    const loading = chudoLibrariesReady();
    if ((!globalThis.ZXing && !loading) || !navigator.mediaDevices || typeof navigator.mediaDevices.getUserMedia !== "function") {
      onError("Камера або сканер недоступні. Спробуйте зробити фото чи ввести штрихкод вручну.");
      return;
    }
    this.onAuto = onAuto || null;
    this.args = [onCode, onError, onCaps, onAuto];
    const v = document.createElement("video");
    v.setAttribute("playsinline", "");
    v.setAttribute("muted", "");
    v.muted = true;
    v.style.cssText = "position:fixed;left:0;top:0;width:0;height:0;object-fit:cover;z-index:10;border-radius:16px;background:#000;display:none";
    // Застосунок малюється в тіньовому DOM усередині <body> (ComposeViewport), звичайні діти body не видно —
    // відео кладемо поруч із body, у <html>.
    document.documentElement.appendChild(v);
    this.video = v;
    v.addEventListener("playing", () => {
      if (this.video !== v) return;
      const s = v.srcObject;
      this.track = s && s.getVideoTracks ? s.getVideoTracks()[0] || null : null;
      let c = {};
      try { c = (this.track && this.track.getCapabilities && this.track.getCapabilities()) || {}; } catch (e) {}
      this.caps = { maxZoom: c.zoom && c.zoom.max ? c.zoom.max : 1, minZoom: c.zoom && c.zoom.min ? c.zoom.min : 1, torch: !!c.torch };
      this.focusModes = Array.isArray(c.focusMode) ? c.focusMode : [];
      // Безперервний автофокус, де браузер дозволяє (інакше камера може «застигнути» на тлі).
      if (this.track && this.focusModes.includes("continuous")) {
        this.track.applyConstraints({ advanced: [{ focusMode: "continuous" }] }).catch(() => {});
      }
      if (onCaps) onCaps(JSON.stringify(this.caps));
    });
    const failed = (error) => {
      if (this.video !== v) return;
      this.stop();
      onError(error && error.name === "NotAllowedError"
        ? "Дозвольте доступ до камери в налаштуваннях браузера або введіть штрихкод вручну."
        : "Не вдалося відкрити камеру. Спробуйте зробити фото або введіть штрихкод вручну.");
    };
    // Вбудований розпізнавач браузера (Chrome на Android) — швидший і надійніший за ZXing; Safari — ZXing.
    if (!chudoApple() && typeof globalThis.BarcodeDetector === "function" && globalThis.BarcodeDetector.getSupportedFormats) {
      globalThis.BarcodeDetector.getSupportedFormats()
        .then((have) => (have.includes("ean_13") ? this.startNative(v, have, onCode, failed) : this.startZxing(v, onCode, failed)))
        .catch(() => this.startZxing(v, onCode, failed));
      return;
    }
    this.startZxing(v, onCode, failed);
  },
  // Safari (iPhone): ZXing, як вбудований розпізнавач на Android. Читаємо лише видиму у віконці частину кадру
  // (швидше, і не ловимо сусідній товар), камера 1920×1080 (дрібні коди), довго нічого — негатив,
  // дрібний код — автозум.
  startZxing(v, onCode, failed) {
    if (this.video !== v) return;
    if (!globalThis.ZXing) {
      const loading = chudoLibrariesReady();
      if (!loading) return failed(null);
      loading.then(() => (globalThis.ZXing ? this.startZxing(v, onCode, failed) : failed(null)));
      return;
    }
    // Без TRY_HARDER: він перебирає в ~24 рази більше рядків кадру й на старих iPhone гальмує застосунок
    // (є у «Сфотографувати» — там один кадр).
    const reader = new ZXing.MultiFormatReader();
    reader.setHints(new Map([[ZXing.DecodeHintType.POSSIBLE_FORMATS, chudoFormats()]]));
    // Ретельний прохід (TRY_HARDER) — зрідка й лише поки телефон встигає.
    const hardReader = new ZXing.MultiFormatReader();
    hardReader.setHints(new Map([[ZXing.DecodeHintType.POSSIBLE_FORMATS, chudoFormats()], [ZXing.DecodeHintType.TRY_HARDER, true]]));
    let hardOk = true;
    this.idleZoom = true;
    CHUDO_CPP.load();
    navigator.mediaDevices
      .getUserMedia({ video: { facingMode: "environment", width: { ideal: 1920 }, height: { ideal: 1080 }, frameRate: { ideal: 30, max: 30 } } })
      .then((stream) => {
        if (this.video !== v) { stream.getTracks().forEach((t) => t.stop()); return; }
        this.stream = stream;
        v.srcObject = stream;
        const played = v.play && v.play();
        if (played && played.catch) played.catch(() => {});
        this.watch(v);
        let last = null;
        let lastAt = 0;
        let frame = 0;
        const next = () => {
          if (this.video !== v) return;
          // ZXing у JS повільніший за вбудований розпізнавач — пауза між кадрами більша.
          const wait = Math.max(CHUDO_SCAN.ZXING_REST_MS, CHUDO_SCAN.ZXING_GAP_MS - (chudoNow() - lastAt));
          this.timer = setTimeout(() => {
            if (this.video !== v) return;
            if (document.hidden) return next();
            chudoNextFrame(v, tick);
          }, wait);
        };
        const tick = () => {
          if (this.video !== v) return;
          lastAt = this.tickAt = chudoNow();
          if (!(v.readyState >= 2)) return next();
          frame++;
          const r = chudoVisibleRect(v);
          if (CHUDO_CPP.ready) {
            // Кожен другий кадр — з посиленою різкістю.
            const sharp = frame % 2 === 0;
            this.cppDecode(v, r, sharp).then((found) => {
              if (this.video !== v) return;
              this.stats = { frames: frame, ms: Math.round(chudoNow() - lastAt), lib: "cpp" };
              const visible = found.filter((f) => chudoPickCode([f], r));
              if (visible.length) this.seenAt = chudoNow();
              const text = chudoPickCode(visible, r);
              const picked = visible.find((f) => f.text === text);
              if (picked && picked.w && picked.w < r.w * CHUDO_SCAN.SMALL_CODE) this.autoZoom();
              // Різкість на дрібному коді зрідка дає чужий номер навіть із правильною контрольною — лише двічі поспіль.
              // UPC-A (13 цифр із нулем попереду) ZXing інколи «бачить» усередині чужого EAN-13 — теж двічі.
              const sure = !sharp && chudoGtinOk(text || "") && ((text.length === 13 && text[0] !== "0") || text.length === 8);
              if (text && (sure || text === last)) onCode(text);
              if (text) last = text;
            }).catch((e) => { this.stats = { frames: frame, lib: "cpp", error: String((e && e.message) || e).slice(0, 80) }; CHUDO_CPP.ready = false; }).then(next);
            return;
          }
          const pass = chudoScanPass(frame, lastAt - (this.seenAt || 0));
          const hard = !!pass.hard && hardOk;
          const hit = this.zxingDecode(hard ? hardReader : reader, v, r, !!pass.invert, pass.angle || 0);
          if (hard && chudoNow() - lastAt > CHUDO_SCAN.HARD_MAX_MS) hardOk = false;
          this.stats = { frames: frame, ms: Math.round(chudoNow() - lastAt), lib: "js", error: (this.stats || {}).error };
          const visible = hit ? [hit].filter((f) => chudoPickCode([f], r)) : [];
          if (visible.length) this.seenAt = chudoNow();
          const text = chudoPickCode(visible, r);
          if (text && visible[0].w && visible[0].w < r.w * CHUDO_SCAN.SMALL_CODE) this.autoZoom();
          // EAN з правильною контрольною — одразу; інше — коли збіглося двічі поспіль (12 і 14 цифр теж:
          // у шумному кадрі ZXing інколи «бачить» такий код усередині чужого EAN-13).
          if (text && ((chudoGtinOk(text) && (text.length === 13 || text.length === 8)) || text === last)) onCode(text);
          // Порожній особливий прохід не збиває «двічі поспіль» звичайних кадрів.
          if (text || !(pass.invert || pass.angle || pass.hard)) last = text;
          next();
        };
        next();
      })
      .catch(failed);
  },
  // Видима частина кадру → zxing-cpp: усі знайдені коди {text, x, y, w} у пікселях відео.
  async cppDecode(v, vis, sharpen) {
    const x0 = Math.floor(vis.x), y0 = Math.floor(vis.y);
    const rw = Math.ceil(vis.x + vis.w) - x0, rh = Math.ceil(vis.y + vis.h) - y0;
    const scale = Math.min(1, CHUDO_SCAN.ZXING_MAX_W / rw);
    const w = Math.max(1, Math.round(rw * scale)), h = Math.max(1, Math.round(rh * scale));
    const c = this.zxCanvas || (this.zxCanvas = document.createElement("canvas"));
    if (c.width !== w) c.width = w;
    if (c.height !== h) c.height = h;
    const g = c.getContext("2d", { willReadFrequently: true });
    g.drawImage(v, x0, y0, rw, rh, 0, 0, w, h);
    const img = g.getImageData(0, 0, w, h);
    if (sharpen) chudoSharpen(img.data, w, h, this.sharpBuf || (this.sharpBuf = {}));
    const codes = await globalThis.ZXingWASM.readBarcodes(img, CHUDO_CPP.options);
    return codes.filter((r) => r.isValid !== false && r.text).map((r) => {
      const p = [r.position.topLeft, r.position.topRight, r.position.bottomRight, r.position.bottomLeft];
      const cx = p.reduce((s, q) => s + q.x, 0) / 4, cy = p.reduce((s, q) => s + q.y, 0) / 4;
      return { text: String(r.text).trim(), x: x0 + cx / scale, y: y0 + cy / scale, w: Math.hypot(p[1].x - p[0].x, p[1].y - p[0].y) / scale };
    });
  },
  // Довго жодного коду — рядок унизу віконця камери: порада й дані, за якими видно причину (на знімку екрана).
  showHint(v, now) {
    const on = this.idleZoom && v.style.display !== "none" && now - (this.seenAt || now) > CHUDO_SCAN.HINT_MS;
    if (!on) { if (this.hintEl) { this.hintEl.remove(); this.hintEl = null; } return; }
    if (!this.hintEl) {
      this.hintEl = document.createElement("div");
      document.documentElement.appendChild(this.hintEl);
    }
    const s = this.stats || {}, st = v.style;
    this.hintEl.textContent = `Тримайте код за 15–20 см, без відблиску · ${v.videoWidth}×${v.videoHeight} · ${s.lib || "—"} · кадр ${s.frames || 0}, ${s.ms || 0} мс · ${this.zoom}×${this.reopened ? ` · перезапусків ${this.reopened}` : ""}${s.error ? " · " + s.error : ""}`;
    this.hintEl.style.cssText = `position:fixed;z-index:11;pointer-events:none;box-sizing:border-box;left:${st.left};width:${st.width};top:calc(${st.top} + ${st.height} - 44px);height:44px;padding:4px 12px;display:flex;align-items:center;justify-content:center;text-align:center;color:#fff;background:rgba(0,0,0,.6);border-radius:0 0 16px 16px;font:12px/1.35 -apple-system,system-ui,sans-serif`;
  },
  // Видима частина кадру → ZXing (полотно до ZXING_MAX_W px завширшки). Знайдене: {text, x, y, w} у пікселях
  // відео (w — ширина коду за крайніми точками ZXing) або null.
  // angle — на скільки градусів повернути кадр перед читанням (0, 45, 90, 135).
  zxingDecode(reader, v, vis, invert, angle = 0) {
    try {
      // Цілі пікселі: дробове зміщення браузер згладжує, і тонкі смуги дрібного коду розмиваються.
      const x0 = Math.floor(vis.x), y0 = Math.floor(vis.y);
      const r = { x: x0, y: y0, w: Math.ceil(vis.x + vis.w) - x0, h: Math.ceil(vis.y + vis.h) - y0 };
      const scale = Math.min(1, CHUDO_SCAN.ZXING_MAX_W / r.w);
      const w = Math.max(1, Math.round(r.w * scale)), h = Math.max(1, Math.round(r.h * scale));
      const c = this.zxCanvas || (this.zxCanvas = document.createElement("canvas"));
      const cw = angle === 90 ? h : w, ch = angle === 90 ? w : h;
      if (c.width !== cw) c.width = cw;
      if (c.height !== ch) c.height = ch;
      const g = c.getContext("2d", { willReadFrequently: true });
      const rad = (angle * Math.PI) / 180, cos = Math.cos(rad), sin = Math.sin(rad);
      if (angle) {
        g.fillStyle = "#808080"; // кути, яких повернутий кадр не закриває
        g.fillRect(0, 0, cw, ch);
        g.save();
        g.translate(cw / 2, ch / 2);
        g.rotate(rad);
        g.drawImage(v, r.x, r.y, r.w, r.h, -w / 2, -h / 2, w, h);
        g.restore();
      } else g.drawImage(v, r.x, r.y, r.w, r.h, 0, 0, w, h);
      let source = new ZXing.HTMLCanvasElementLuminanceSource(c);
      if (invert) source = source.invert();
      let result;
      try {
        result = reader.decodeWithState(new ZXing.BinaryBitmap(new ZXing.HybridBinarizer(source)));
      } finally {
        reader.reset();
      }
      const text = String(result.getText() || "").trim();
      const pts = (result.getResultPoints && result.getResultPoints()) || [];
      if (!pts.length) return { text, x: r.x + r.w / 2, y: r.y + r.h / 2, w: 0 };
      // Точки повернутого кадру — назад у звичайний.
      const back = pts.map((p) => {
        if (!angle) return [p.getX(), p.getY()];
        const dx = p.getX() - cw / 2, dy = p.getY() - ch / 2;
        return [w / 2 + dx * cos + dy * sin, h / 2 - dx * sin + dy * cos];
      });
      const xs = back.map((p) => p[0]), ys = back.map((p) => p[1]);
      const cx = xs.reduce((s, x) => s + x, 0) / xs.length, cy = ys.reduce((s, y) => s + y, 0) / ys.length;
      return { text, x: r.x + cx / scale, y: r.y + cy / scale, w: Math.hypot(Math.max(...xs) - Math.min(...xs), Math.max(...ys) - Math.min(...ys)) / scale };
    } catch (e) {
      return null; // у кадрі коду немає (NotFoundException) чи кадр ще не готовий
    }
  },
  startNative(v, have, onCode, failed) {
    if (this.video !== v) return;
    const want = ["ean_13", "ean_8", "upc_a", "upc_e", "code_128", "itf", "code_39", "code_93", "codabar"].filter((f) => have.includes(f));
    const detector = new globalThis.BarcodeDetector({ formats: want });
    navigator.mediaDevices
      // 30 кадрів на секунду досить для скану; 60 (як дає Chrome) лише гріє телефон і садить батарею.
      .getUserMedia({ video: { facingMode: "environment", width: { ideal: 1920 }, height: { ideal: 1080 }, frameRate: { ideal: 30, max: 30 } } })
      .then((stream) => {
        if (this.video !== v) { stream.getTracks().forEach((t) => t.stop()); return; }
        this.stream = stream;
        v.srcObject = stream;
        const played = v.play && v.play();
        if (played && played.catch) played.catch(() => {});
        this.watch(v);
        let last = null;
        let lastAt = 0;
        let frame = 0;
        // Наступний кадр: щойно камера дала новий (requestVideoFrameCallback), але не частіше ніж раз на GAP_MS;
        // поки вкладка схована — не розпізнаємо зовсім.
        const next = () => {
          if (this.video !== v) return;
          const wait = Math.max(0, CHUDO_SCAN.GAP_MS - (chudoNow() - lastAt));
          this.timer = setTimeout(() => {
            if (this.video !== v) return;
            if (document.hidden) return next();
            chudoNextFrame(v, tick);
          }, wait);
        };
        const tick = () => {
          if (this.video !== v) return;
          lastAt = this.tickAt = chudoNow();
          if (!(v.readyState >= 2)) return next();
          frame++;
          const r = chudoVisibleRect(v);
          // Довго нічого — кожен 3-й кадр шукаємо світлий код на темному тлі (негатив видимої частини).
          const invert = lastAt - this.seenAt > CHUDO_SCAN.INVERT_AFTER_MS && frame % 3 === 0;
          const source = invert ? this.negative(v, r) : v;
          if (!source) return next();
          detector.detect(source).then((codes) => {
            if (this.video !== v) return;
            const found = codes.map((c) => {
              const b = c.boundingBox || { x: 0, y: 0, width: 0, height: 0 };
              // Негатив — це вже обрізана видима частина: повертаємо координати в кадр відео.
              const k = invert ? r.w / source.width : 1;
              const ox = invert ? r.x : 0, oy = invert ? r.y : 0;
              return { text: String(c.rawValue || "").trim(), x: ox + (b.x + b.width / 2) * k, y: oy + (b.y + b.height / 2) * k, w: b.width * k };
            });
            const visible = found.filter((f) => chudoPickCode([f], r));
            if (visible.length) this.seenAt = chudoNow();
            const text = chudoPickCode(visible, r);
            // Код є, але дрібний (далеко) — наближаємо, як автозум на Android.
            const picked = visible.find((f) => f.text === text);
            if (picked && picked.w && picked.w < r.w * CHUDO_SCAN.SMALL_CODE) this.autoZoom();
            // EAN/UPC/ITF-14 з правильною контрольною — одразу; інше — коли збіглося двічі поспіль.
            if (text && (chudoGtinOk(text) || text === last)) onCode(text);
            // Негатив — окрема спроба: порожній результат не збиває «двічі поспіль» звичайних кадрів.
            if (!invert || text) last = text;
          }).catch(() => {}).then(next);
        };
        next();
      })
      .catch(failed);
  },
  // Видима частина кадру в негативі (полотно до 960 px завширшки) — для світлих кодів на темному.
  negative(v, r) {
    try {
      const scale = Math.min(1, 960 / r.w);
      const w = Math.max(1, Math.round(r.w * scale)), h = Math.max(1, Math.round(r.h * scale));
      const c = this.invCanvas || (this.invCanvas = document.createElement("canvas"));
      if (c.width !== w) c.width = w;
      if (c.height !== h) c.height = h;
      const g = c.getContext("2d", { willReadFrequently: true });
      g.drawImage(v, r.x, r.y, r.w, r.h, 0, 0, w, h);
      const img = g.getImageData(0, 0, w, h);
      const d = img.data;
      for (let i = 0; i < d.length; i += 4) { d[i] = 255 - d[i]; d[i + 1] = 255 - d[i + 1]; d[i + 2] = 255 - d[i + 2]; }
      g.putImageData(img, 0, 0);
      return c;
    } catch (e) {
      return null;
    }
  },
  // Камеру забрала iOS (блокування екрана, інша програма, дзвінок) або відео стало на паузу: кадрів немає,
  // і скан мовчки завмирав. Пауза — запускаємо далі; потік закінчився чи завис — відкриваємо камеру знову.
  // true — камеру відкрито наново, цей video уже не наш.
  revive(v, now) {
    const shown = v.style.display !== "none";
    if (document.hidden || !shown) { this.tickAt = now; return false; }
    const track = this.stream && this.stream.getVideoTracks()[0];
    const ended = !!track && track.readyState === "ended";
    if (!ended && v.paused && v.play) {
      const p = v.play();
      if (p && p.catch) p.catch(() => {});
    }
    if (!ended && now - this.tickAt < CHUDO_SCAN.STALL_MS) return false;
    const place = this.lastPlace, seen = this.seenAt;
    this.start(...this.args);
    this.seenBefore = seen; // підказка «довго нічого» рахує час і крізь перезапуски камери
    this.reopened = (this.reopened || 0) + 1;
    if (place) this.place(...place);
    this.report(); // нова камера — без зуму й ліхтарика, кнопки показують те саме
    return true;
  },
  // Раз на ~0,3 с: камера жива; темно — ліхтарик; довго без кодів — перефокус і наближення.
  watch(v) {
    if (typeof setTimeout !== "function") return;
    this.tickAt = chudoNow();
    this.seenAt = this.seenBefore || this.tickAt;
    this.seenBefore = 0;
    this.focusAt = 0;
    let dark = 0;
    const step = () => {
      if (this.video !== v) return;
      this.watchTimer = setTimeout(step, 300);
      // Поле з фокусом прибрали зі сторінки — Safari не надсилає focusout, і відео лишалося схованим.
      if (this.lastPlace) this.place(...this.lastPlace);
      if (this.revive(v, chudoNow())) return;
      this.showHint(v, chudoNow());
      if (document.hidden || !(v.readyState >= 2) || !this.track) return;
      const now = chudoNow();
      if (this.caps.torch && !this.torchTouched && !this.torch) {
        const luma = this.luma(v);
        dark = luma >= 0 && luma < CHUDO_SCAN.DARK_LUMA ? dark + 1 : 0;
        if (dark >= CHUDO_SCAN.DARK_CHECKS) {
          this.torchTouched = true; // один раз, як на Android
          this.applyTorch(true);
          this.report();
        }
      }
      if (this.idleZoom && now - this.seenAt > CHUDO_SCAN.IDLE_ZOOM_MS) this.autoZoom();
      if (now - this.seenAt > CHUDO_SCAN.REFOCUS_MS && now - this.focusAt > CHUDO_SCAN.REFOCUS_MS && (this.focusModes || []).includes("single-shot")) {
        this.focusAt = now;
        const t = this.track;
        t.applyConstraints({ advanced: [{ focusMode: "single-shot" }] })
          .then(() => new Promise((ok) => setTimeout(ok, 400)))
          .then(() => (this.track === t && this.focusModes.includes("continuous") ? t.applyConstraints({ advanced: [{ focusMode: "continuous" }] }) : null))
          .catch(() => {});
      }
    };
    this.watchTimer = setTimeout(step, 300);
  },
  // Середня яскравість кадру (0–255) з мініатюри 32×32; -1 — не вдалося.
  luma(v) {
    try {
      const c = this.lumaCanvas || (this.lumaCanvas = Object.assign(document.createElement("canvas"), { width: 32, height: 32 }));
      const g = c.getContext("2d", { willReadFrequently: true });
      g.drawImage(v, 0, 0, 32, 32);
      const d = g.getImageData(0, 0, 32, 32).data;
      let sum = 0;
      for (let i = 0; i < d.length; i += 4) sum += 0.299 * d[i] + 0.587 * d[i + 1] + 0.114 * d[i + 2];
      return sum / (d.length / 4);
    } catch (e) {
      return -1;
    }
  },
  autoZoom() {
    const target = Math.min(CHUDO_SCAN.AUTO_ZOOM, this.caps.maxZoom || 1);
    if (this.zoomTouched || this.zoom >= target || target < 1.5) return;
    this.zoomTouched = true; // один раз; далі — кнопкою
    this.applyZoom(target);
    this.report();
  },
  report() {
    if (this.onAuto) this.onAuto(JSON.stringify({ zoom: this.zoom, torch: this.torch }));
  },
  place(x, y, w, h) {
    const v = this.video;
    if (!v) return;
    this.lastPlace = [x, y, w, h];
    const show = w > 0 && h > 0 && !chudoTyping();
    // Координати застосунку — відносно #app (він зсунутий на виріз екрана iPhone). Зсув беремо зі стилю #app,
    // а не з getBoundingClientRect(): коли відкрита клавіатура, iOS прокручує сторінку, і прямокутник #app
    // «їде» на прокрутку — відео опинялося вище віконця сканера.
    const r = chudoAppOrigin();
    x += r.left;
    y += r.top;
    // Компонування викликає place на кожному кадрі анімації — стиль чіпаємо лише коли щось змінилося.
    const key = [x, y, w, h, show].map((n) => (typeof n === "number" ? Math.round(n) : n)).join(",");
    if (v.__placed === key) return;
    v.__placed = key;
    Object.assign(v.style, { left: x + "px", top: y + "px", width: w + "px", height: h + "px", display: show ? "block" : "none" });
  },
  applyZoom(z) {
    if (!this.track) return;
    const c = this.caps;
    const zoom = Math.max(c.minZoom || 1, Math.min(z, c.maxZoom || 1));
    this.zoom = zoom;
    this.track.applyConstraints({ advanced: [{ zoom }] }).catch(() => {});
  },
  applyTorch(on) {
    this.torch = !!on;
    if (this.track && this.caps.torch) this.track.applyConstraints({ advanced: [{ torch: !!on }] }).catch(() => {});
  },
  // Кнопки застосунку: людина вирішила сама — автоматика більше не втручається.
  setZoom(z) {
    this.zoomTouched = true;
    this.applyZoom(z);
  },
  setTorch(on) {
    this.torchTouched = true;
    if (this.track && this.caps.torch) this.applyTorch(on);
  },
  stop() {
    this.track = null;
    this.caps = { maxZoom: 1, minZoom: 1, torch: false };
    this.zoom = 1;
    this.torch = false;
    this.zoomTouched = false;
    this.torchTouched = false;
    this.focusModes = [];
    this.idleZoom = false;
    this.onAuto = null;
    if (this.reader) { try { this.reader.reset(); } catch (e) {} this.reader = null; }
    if (this.timer) { clearTimeout(this.timer); this.timer = null; }
    if (this.watchTimer) { clearTimeout(this.watchTimer); this.watchTimer = null; }
    if (this.stream) { try { this.stream.getTracks().forEach((t) => t.stop()); } catch (e) {} this.stream = null; }
    if (this.hintEl) { this.hintEl.remove(); this.hintEl = null; }
    this.stats = null;
    if (this.video) { this.video.remove(); this.video = null; }
  },
};

// Safari на iPhone вмикає звук лише після дотику: при першому дотику створюємо й «будимо» Web Audio,
// щоб «пік» сканера звучав і далі (вібрації в Safari на iPhone немає — обмеження Apple).
if (typeof document !== "undefined") {
  const replace = () => setTimeout(() => {
    const l = globalThis.chudoScan.live;
    if (l.video && l.lastPlace) l.place(...l.lastPlace);
  }, 0);
  document.addEventListener("focusin", replace, true);
  document.addEventListener("focusout", replace, true);
}

(function () {
  const unlock = () => {
    try {
      const Ctx = window.AudioContext || window.webkitAudioContext;
      if (!Ctx) return;
      window.__chudoAudio = window.__chudoAudio || new Ctx();
      if (window.__chudoAudio.state === "suspended") window.__chudoAudio.resume();
    } catch (e) {}
  };
  ["touchend", "click"].forEach((t) => document.addEventListener(t, unlock, { once: false, passive: true }));
})();

// iPhone: розпізнавач (≈1 МБ) завантажуємо заздалегідь, коли застосунок уже відкрито, — сканер одразу читає ним.
if (typeof window !== "undefined" && typeof window.addEventListener === "function" && (chudoApple() || typeof globalThis.BarcodeDetector !== "function")) {
  (window.chudoStarted || Promise.resolve())
    .then(() => new Promise((done) => setTimeout(done, 3000)))
    .then(chudoLibrariesReady)
    .then(() => CHUDO_CPP.load());
}
