// Штрихкод с фото: камера iPhone через <input capture>, распознавание — ZXing (EAN-13/8, UPC, Code128).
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
      if (onCaps) onCaps(JSON.stringify(this.caps));
    });
    const F = ZXing.BarcodeFormat;
    const hints = new Map([[ZXing.DecodeHintType.POSSIBLE_FORMATS, [F.EAN_13, F.EAN_8, F.UPC_A, F.UPC_E, F.CODE_128]]]);
    this.reader = new ZXing.BrowserMultiFormatReader(hints, 150);
    const reader = this.reader;
    reader
      .decodeFromConstraints({ video: { facingMode: "environment", width: { ideal: 1280 }, height: { ideal: 720 } } }, v, (result) => {
        if (this.video === v && result) onCode(result.getText());
      })
      .then(() => {
        if (this.video !== v) reader.reset();
      })
      .catch((error) => {
        if (this.video !== v) return;
        this.stop();
        onError(error && error.name === "NotAllowedError"
          ? "Дозвольте доступ до камери в налаштуваннях браузера або введіть штрихкод вручну."
          : "Не вдалося відкрити камеру. Спробуйте зробити фото або введіть штрихкод вручну.");
      });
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
