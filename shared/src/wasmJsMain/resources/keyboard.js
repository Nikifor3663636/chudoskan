// Клавіатура iPhone з першого дотику до поля вводу.
// Compose Web 1.9 ставить фокус у своє приховане поле лише в наступному кадрі після дотику, а iOS
// (особливо застосунок на екрані «Додому») відкриває клавіатуру тільки під час самого дотику.
// Тож у мить дотику до поля (місця полів повідомляє застосунок — Modifier.keyboardTarget) фокус іде
// в невидиме поле-«запал»: клавіатура відкривається, а за кадр Compose забирає фокус собі — клавіатура
// лишається. Дотик повз поля нічого не робить. Лише iPhone / iPad.
// Поля входу й анкети надійніше: це справжні <input> поверх Compose (nativeCreate… нижче) —
// клавіатура відкривається в будь-якому браузері iPhone, бо дотик іде просто в поле.
(function () {
  const k = (globalThis.chudoKeyboard = globalThis.chudoKeyboard || { targets: new Map() });
  const ua = navigator.userAgent || "";
  const ios = /iPad|iPhone|iPod/.test(ua) || (navigator.platform === "MacIntel" && navigator.maxTouchPoints > 1);
  k.ios = ios;
  if (!ios) return;

  let primer = null;
  let timer = 0;

  function ensurePrimer() {
    if (primer) return primer;
    primer = document.createElement("input");
    primer.type = "text";
    primer.tabIndex = -1;
    primer.setAttribute("aria-hidden", "true");
    primer.setAttribute("autocomplete", "off");
    primer.setAttribute("autocorrect", "off");
    // 16px — інакше Safari наближає сторінку при фокусі.
    primer.style.cssText = "position:fixed;left:0;top:0;width:1px;height:1px;opacity:0;font-size:16px;" +
      "border:0;padding:0;margin:0;background:transparent;color:transparent;caret-color:transparent;pointer-events:none;z-index:-1";
    document.body.appendChild(primer);
    return primer;
  }

  /** Чи вже йде введення в поле Compose (приховане поле всередині #app). */
  function editing() {
    const app = document.getElementById("app");
    const a = app && app.shadowRoot ? app.shadowRoot.activeElement : null;
    return !!a && (a.tagName === "TEXTAREA" || a.tagName === "INPUT");
  }

  function hit(x, y) {
    for (const r of k.targets.values()) {
      if (x >= r[0] && x <= r[0] + r[2] && y >= r[1] && y <= r[1] + r[3]) return true;
    }
    return false;
  }

  k.hit = hit;

  // ---- Справжні HTML-поля поверх полів Compose (вхід, анкета) — Modifier.nativeTextInput. ----
  // Дотик потрапляє в справжній <input>, і будь-який браузер iPhone відкриває клавіатуру сам.
  // Текст (маску номера, крапки пароля), рамку й підказку малює поле Compose під ним; це поле прозоре, крім курсора.
  const natives = new Map();
  const KINDS = [
    { type: "text", mode: "text", auto: "on", cap: "sentences" },               // TEXT
    { type: "tel", mode: "tel", auto: "username", cap: "off" },                 // PHONE (логін — номер телефону)
    { type: "password", mode: "text", auto: "current-password", cap: "off" },   // PASSWORD
    { type: "text", mode: "text", auto: "current-password", cap: "off" },       // PASSWORD_VISIBLE
  ];

  k.nativeCreate = (id, onValue, onFocus, onEnter) => {
    const el = document.createElement("input");
    el.className = "chudo-input";
    el.setAttribute("autocorrect", "off");
    el.spellcheck = false;
    el.style.display = "none";
    el.addEventListener("input", () => onValue(el.value));
    el.addEventListener("focus", () => onFocus(true));
    el.addEventListener("blur", () => onFocus(false));
    el.addEventListener("keydown", (e) => {
      if (e.key === "Enter") { e.preventDefault(); onEnter(); }
    });
    document.body.appendChild(el);
    natives.set(id, el);
  };

  k.nativeSet = (id, value, kind, enabled, hint, color, caret) => {
    const el = natives.get(id);
    if (!el) return;
    const kd = KINDS[kind] || KINDS[0];
    if (el.type !== kd.type) el.type = kd.type;
    el.inputMode = kd.mode;
    el.autocomplete = kd.auto;
    el.setAttribute("autocapitalize", kd.cap);
    if (hint) el.setAttribute("enterkeyhint", hint); else el.removeAttribute("enterkeyhint");
    el.disabled = !enabled;
    // Текст малює поле Compose під цим полем: Safari на iPhone не завжди перемальовує текст <input> над canvas,
    // і введене було не видно. Тут лише курсор; [color] не потрібен.
    el.style.color = "transparent";
    el.style.webkitTextFillColor = "transparent";
    el.style.caretColor = caret;
    // Не чіпаємо значення, якщо воно те саме: інакше курсор стрибає в кінець посеред введення.
    if (el.value !== value) el.value = value;
  };

  // Розмір і шрифт тексту — як у поля Compose під ним (пошук 16–17, поле коду 26 моноширинним).
  k.nativeFont = (id, px, mono) => {
    const el = natives.get(id);
    if (!el) return;
    el.style.fontSize = px + "px";
    el.style.fontFamily = mono ? '"IBM Plex Mono", ui-monospace, Menlo, monospace' : "";
    el.style.letterSpacing = mono ? "0.06em" : "";
  };

  k.nativePlace = (id, x, y, w, h) => {
    const el = natives.get(id);
    if (!el) return;
    if (!(w > 0 && h > 0)) { el.style.display = "none"; return; }
    const app = document.getElementById("app");
    const box = app ? app.getBoundingClientRect() : { left: 0, top: 0 };
    // Рамка поля — 56 dp, а рядок тексту ~24: розтягуємо справжнє поле на всю рамку, щоб дотик
    // біля краю рамки теж влучав у нього (текст у <input> і так по центру).
    const extra = Math.max(0, (52 - h) / 2);
    el.style.display = "block";
    el.style.left = (box.left + x) + "px";
    el.style.top = (box.top + y - extra) + "px";
    el.style.width = w + "px";
    el.style.height = (h + 2 * extra) + "px";
  };

  k.nativeFocus = (id) => {
    const el = natives.get(id);
    if (!el || document.activeElement === el) return;
    try { el.focus({ preventScroll: true }); } catch (_) { el.focus(); }
  };

  k.nativeRemove = (id) => {
    const el = natives.get(id);
    natives.delete(id);
    if (el) el.remove();
  };

  document.addEventListener("touchend", (e) => {
    const t = e.changedTouches && e.changedTouches[0];
    if (!t || editing()) return; // клавіатура вже відкрита — Compose сам переведе фокус
    if (e.target && e.target.classList && e.target.classList.contains("chudo-input")) return; // справжнє поле — iOS сам
    const app = document.getElementById("app");
    const box = app ? app.getBoundingClientRect() : { left: 0, top: 0 };
    if (!hit(t.clientX - box.left, t.clientY - box.top)) return;
    const p = ensurePrimer();
    p.style.left = t.clientX + "px";
    p.style.top = t.clientY + "px";
    p.value = "";
    try { p.focus({ preventScroll: true }); } catch (_) { p.focus(); }
    // Compose не забрав фокус (дотик був не по полю, а, скажімо, по кнопці поруч) — ховаємо клавіатуру.
    clearTimeout(timer);
    timer = setTimeout(() => { if (document.activeElement === p) p.blur(); }, 1200);
  }, { capture: true, passive: true });
})();
