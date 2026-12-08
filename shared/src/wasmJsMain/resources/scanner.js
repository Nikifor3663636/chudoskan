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

// Живий скан у браузері (Safari на iPhone): відео з задньої камери поверх області сканера в застосунку,
// розпізнавання ZXing з кожного кадру. Область задає застосунок через place(x, y, w, h) у CSS-пікселях.
globalThis.chudoScan.live = {
  reader: null,
  video: null,
  track: null,
  caps: { maxZoom: 1, minZoom: 1, torch: false },
  // onCaps(json) — що вміє камера (зум, ліхтарик): кнопки показуються лише там, де браузер це дозволяє.
  start(onCode, onError, onCaps) {
    this.stop();
    if (!globalThis.ZXing || !navigator.mediaDevices || typeof navigator.mediaDevices.getUserMedia !== "function") {
      onError("Камера або сканер недоступні. Спробуйте зробити фото чи ввести штрихкод вручну.");
      return;
    }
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
      // Безперервний автофокус, де браузер дозволяє (інакше камера може «застигнути» на тлі).
      if (this.track && Array.isArray(c.focusMode) && c.focusMode.includes("continuous")) {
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
  startZxing(v, onCode, failed) {
    if (this.video !== v) return;
    // Без TRY_HARDER: він перебирає в ~24 рази більше рядків кадру й на старих iPhone гальмує застосунок
    // (є у «Сфотографувати» — там один кадр).
    const hints = new Map([[ZXing.DecodeHintType.POSSIBLE_FORMATS, chudoFormats()]]);
    this.reader = new ZXing.BrowserMultiFormatReader(hints, 150);
    const reader = this.reader;
    let last = null;
    reader
      .decodeFromConstraints({ video: { facingMode: "environment", width: { ideal: 1280 }, height: { ideal: 720 } } }, v, (result) => {
        if (this.video !== v || !result) return;
        const text = result.getText();
        // EAN/UPC/ITF-14 з правильною контрольною — одразу; інше — коли збіглося двічі поспіль.
        if (chudoGtinOk(text) || text === last) onCode(text);
        last = text;
      })
      .then(() => {
        if (this.video !== v) reader.reset();
      })
      .catch(failed);
  },
  startNative(v, have, onCode, failed) {
    if (this.video !== v) return;
    const want = ["ean_13", "ean_8", "upc_a", "upc_e", "code_128", "itf", "code_39", "code_93", "codabar"].filter((f) => have.includes(f));
    const detector = new globalThis.BarcodeDetector({ formats: want });
    navigator.mediaDevices
      .getUserMedia({ video: { facingMode: "environment", width: { ideal: 1920 }, height: { ideal: 1080 } } })
      .then((stream) => {
        if (this.video !== v) { stream.getTracks().forEach((t) => t.stop()); return; }
        this.stream = stream;
        v.srcObject = stream;
        const played = v.play && v.play();
        if (played && played.catch) played.catch(() => {});
        let last = null;
        const tick = () => {
          if (this.video !== v) return;
          const next = () => { if (this.video === v) this.timer = setTimeout(tick, 100); };
          if (!(v.readyState >= 2)) return next();
          detector.detect(v).then((codes) => {
            if (this.video !== v) return;
            const texts = codes.map((c) => String(c.rawValue || "").trim()).filter(Boolean);
            const sure = texts.find(chudoGtinOk);
            const text = sure || texts[0] || null;
            if (sure || (text && text === last)) onCode(text);
            last = text;
          }).catch(() => {}).then(next);
        };
        tick();
      })
      .catch(failed);
  },
  place(x, y, w, h) {
    const v = this.video;
    if (!v) return;
    const show = w > 0 && h > 0;
    // Координати застосунку — відносно #app (він зсунутий на виріз екрана iPhone).
    const app = document.getElementById("app");
    const r = app ? app.getBoundingClientRect() : { left: 0, top: 0 };
    x += r.left;
    y += r.top;
    Object.assign(v.style, { left: x + "px", top: y + "px", width: w + "px", height: h + "px", display: show ? "block" : "none" });
  },
  setZoom(z) {
    if (!this.track) return;
    const c = this.caps;
    const zoom = Math.max(c.minZoom || 1, Math.min(z, c.maxZoom || 1));
    this.track.applyConstraints({ advanced: [{ zoom }] }).catch(() => {});
  },
  setTorch(on) {
    if (this.track && this.caps.torch) this.track.applyConstraints({ advanced: [{ torch: !!on }] }).catch(() => {});
  },
  stop() {
    this.track = null;
    this.caps = { maxZoom: 1, minZoom: 1, torch: false };
    if (this.reader) { try { this.reader.reset(); } catch (e) {} this.reader = null; }
    if (this.timer) { clearTimeout(this.timer); this.timer = null; }
    if (this.stream) { try { this.stream.getTracks().forEach((t) => t.stop()); } catch (e) {} this.stream = null; }
    if (this.video) { this.video.remove(); this.video = null; }
  },
};

// Safari на iPhone вмикає звук лише після дотику: при першому дотику створюємо й «будимо» Web Audio,
// щоб «пік» сканера звучав і далі (вібрації в Safari на iPhone немає — обмеження Apple).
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
