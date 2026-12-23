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

globalThis.chudoScan = {
  photo() {
    return new Promise((resolve, reject) => {
      if (!globalThis.ZXing) return reject(new Error("Розпізнавання фото недоступне."));
      const input = document.createElement("input");
      input.type = "file";
      input.accept = "image/*";
      input.setAttribute("capture", "environment");
      input.oncancel = () => resolve(null);
      input.onchange = async () => {
        const file = input.files && input.files[0];
        if (!file) return resolve(null);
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
  ZXING_MAX_W: 1280, // видиму частину кадру зменшуємо до такої ширини перед ZXing
  INVERT_AFTER_MS: 1200, // довго нічого — кожен 3-й кадр пробуємо негатив
  REFOCUS_MS: 2500, // довго нічого — перефокус
  DARK_LUMA: 40, // середня яскравість кадру (0–255) нижче — темно
  DARK_CHECKS: 6, // скільки перевірок поспіль (раз на ~0,3 с) темно, щоб увімкнути ліхтарик
  SMALL_CODE: 0.28, // код вужчий за цю частку віконця — наближаємо
  AUTO_ZOOM: 2,
};
globalThis.CHUDO_SCAN = CHUDO_SCAN;

// Чи пробувати цей кадр як негатив: перші INVERT_AFTER_MS без коду — ні, далі кожен 3-й.
function chudoTryInvert(frame, sinceSeenMs) {
  return sinceSeenMs > CHUDO_SCAN.INVERT_AFTER_MS && frame % 3 === 0;
}
globalThis.chudoTryInvert = chudoTryInvert;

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
    if (!globalThis.ZXing || !navigator.mediaDevices || typeof navigator.mediaDevices.getUserMedia !== "function") {
      onError("Камера або сканер недоступні. Спробуйте зробити фото чи ввести штрихкод вручну.");
      return;
    }
    this.onAuto = onAuto || null;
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
    if (typeof globalThis.BarcodeDetector === "function" && globalThis.BarcodeDetector.getSupportedFormats) {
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
    // Без TRY_HARDER: він перебирає в ~24 рази більше рядків кадру й на старих iPhone гальмує застосунок
    // (є у «Сфотографувати» — там один кадр).
    const reader = new ZXing.MultiFormatReader();
    reader.setHints(new Map([[ZXing.DecodeHintType.POSSIBLE_FORMATS, chudoFormats()]]));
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
          const wait = Math.max(0, CHUDO_SCAN.ZXING_GAP_MS - (chudoNow() - lastAt));
          this.timer = setTimeout(() => {
            if (this.video !== v) return;
            if (document.hidden) return next();
            if (v.requestVideoFrameCallback) v.requestVideoFrameCallback(tick); else tick();
          }, wait);
        };
        const tick = () => {
          if (this.video !== v) return;
          lastAt = chudoNow();
          if (!(v.readyState >= 2)) return next();
          frame++;
          const r = chudoVisibleRect(v);
          // Негатив (світлий код на темному) — лише коли довго нічого не знайдено, і то кожен 3-й кадр:
          // інакше звичайні коди читаються вдвічі рідше.
          const invert = chudoTryInvert(frame, chudoNow() - (this.seenAt || 0));
          const hit = this.zxingDecode(reader, v, r, invert);
          const visible = hit ? [hit].filter((f) => chudoPickCode([f], r)) : [];
          if (visible.length) this.seenAt = chudoNow();
          const text = chudoPickCode(visible, r);
          if (text && visible[0].w && visible[0].w < r.w * CHUDO_SCAN.SMALL_CODE) this.autoZoom();
          // EAN/UPC/ITF-14 з правильною контрольною — одразу; інше — коли збіглося двічі поспіль.
          if (text && (chudoGtinOk(text) || text === last)) onCode(text);
          if (!invert || text) last = text;
          next();
        };
        next();
      })
      .catch(failed);
  },
  // Видима частина кадру → ZXing (полотно до ZXING_MAX_W px завширшки). Знайдене: {text, x, y, w} у пікселях
  // відео (w — ширина коду за крайніми точками ZXing) або null.
  zxingDecode(reader, v, vis, invert) {
    try {
      // Цілі пікселі: дробове зміщення браузер згладжує, і тонкі смуги дрібного коду розмиваються.
      const x0 = Math.floor(vis.x), y0 = Math.floor(vis.y);
      const r = { x: x0, y: y0, w: Math.ceil(vis.x + vis.w) - x0, h: Math.ceil(vis.y + vis.h) - y0 };
      const scale = Math.min(1, CHUDO_SCAN.ZXING_MAX_W / r.w);
      const w = Math.max(1, Math.round(r.w * scale)), h = Math.max(1, Math.round(r.h * scale));
      const c = this.zxCanvas || (this.zxCanvas = document.createElement("canvas"));
      if (c.width !== w) c.width = w;
      if (c.height !== h) c.height = h;
      c.getContext("2d", { willReadFrequently: true }).drawImage(v, r.x, r.y, r.w, r.h, 0, 0, w, h);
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
      const xs = pts.map((p) => p.getX()), ys = pts.map((p) => p.getY());
      const cx = xs.reduce((s, x) => s + x, 0) / xs.length, cy = ys.reduce((s, y) => s + y, 0) / ys.length;
      return { text, x: r.x + cx / scale, y: r.y + cy / scale, w: (Math.max(...xs) - Math.min(...xs)) / scale };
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
            if (v.requestVideoFrameCallback) v.requestVideoFrameCallback(tick); else tick();
          }, wait);
        };
        const tick = () => {
          if (this.video !== v) return;
          lastAt = chudoNow();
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
  // Раз на ~0,3 с: темно — ліхтарик; довго без кодів — перефокус.
  watch(v) {
    if (typeof setTimeout !== "function") return;
    this.seenAt = chudoNow();
    this.focusAt = 0;
    let dark = 0;
    const step = () => {
      if (this.video !== v) return;
      this.watchTimer = setTimeout(step, 300);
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
    this.onAuto = null;
    if (this.reader) { try { this.reader.reset(); } catch (e) {} this.reader = null; }
    if (this.timer) { clearTimeout(this.timer); this.timer = null; }
    if (this.watchTimer) { clearTimeout(this.watchTimer); this.watchTimer = null; }
    if (this.stream) { try { this.stream.getTracks().forEach((t) => t.stop()); } catch (e) {} this.stream = null; }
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
