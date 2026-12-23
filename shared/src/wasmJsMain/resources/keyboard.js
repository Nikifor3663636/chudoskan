// Клавіатура iPhone з першого дотику до поля вводу.
// Compose Web 1.9 ставить фокус у своє приховане поле лише в наступному кадрі після дотику, а iOS
// (особливо застосунок на екрані «Додому») відкриває клавіатуру тільки під час самого дотику.
// Тож у мить дотику до поля (місця полів повідомляє застосунок — Modifier.keyboardTarget) фокус іде
// в невидиме поле-«запал»: клавіатура відкривається, а за кадр Compose забирає фокус собі — клавіатура
// лишається. Дотик повз поля нічого не робить. Лише iPhone / iPad.
// Поля входу й анкети надійніше: це справжні <input> поверх Compose (nativeCreate… нижче) —
// клавіатура відкривається в будь-якому браузері iPhone, бо дотик іде просто в поле.
/**
 * Чи лишити в полі те, що набрано, замість значення від застосунку. Застосунок відповідає на кожну букву
 * із запізненням: якщо його значення — одне з уже відданих нами раніше, а людина тим часом набрала далі,
 * це відлуння; записати його в поле — стерти щойно набрані букви. Інше значення (очищення, фільтр) — правка.
 */
function keepTyped(current, incoming, focused, sent, sinceTyped) {
  if (current === incoming) return true;
  // Відлуння приходить за кадр-два; пізніше — це вже дія людини (✕ «Очистити»).
  if (!focused || !(sinceTyped < 500)) return false;
  const i = sent.lastIndexOf(incoming);
  return i >= 0 && i < sent.length - 1 && sent[sent.length - 1] === current;
}
/**
 * Текст кнопки «копіювати» під пальцем: [copies] — Map id → {text, r: [x, y, w, h]} відносно #app.
 * Лише справжній дотик: палець зрушив більше ніж на 12 px (прокрутка) чи тримали довше 800 мс — не копіюємо.
 */
function copyHit(copies, x, y, moved, heldMs) {
  if (moved > 12 || heldMs > 800) return null;
  for (const c of copies.values()) {
    const r = c.r;
    if (c.text && x >= r[0] && x <= r[0] + r[2] && y >= r[1] && y <= r[1] + r[3]) return c.text;
  }
  return null;
}
if (typeof module === "object" && module.exports) module.exports = { keepTyped, copyHit };

(function () {
  if (typeof document === "undefined") return;
  const k = (globalThis.chudoKeyboard = globalThis.chudoKeyboard || { targets: new Map() });
  k.copies = k.copies || new Map();
  k.prints = k.prints || new Map();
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
    { type: "text", mode: "decimal", auto: "off", cap: "off" },                 // DECIMAL (IP принтера)
  ];
  k.kinds = KINDS;

  // Шар для справжніх полів — там само, де #app (ті самі відступи від країв). Координати поля від застосунку
  // (відносно #app) ставимо в шар як є. Не через getBoundingClientRect(): коли відкрита клавіатура, iOS
  // прокручує сторінку, і #app «їде» на прокрутку — поле на кожній букві стрибало вгору.
  let layer = null;
  function inputLayer() {
    if (layer && layer.isConnected) return layer;
    layer = document.createElement("div");
    layer.id = "chudo-inputs";
    document.body.appendChild(layer);
    return layer;
  }

  k.nativeCreate = (id, onValue, onFocus, onEnter) => {
    const el = document.createElement("input");
    el.className = "chudo-input";
    el.setAttribute("autocorrect", "off");
    el.spellcheck = false;
    el.style.display = "none";
    // Що вже віддали застосунку: його відповідь із цим самим значенням — запізніле відлуння, не правка.
    el.chudoSent = [];
    el.addEventListener("input", () => {
      el.chudoSent.push(el.value);
      el.chudoTypedAt = performance.now();
      if (el.chudoSent.length > 50) el.chudoSent.shift();
      onValue(el.value);
    });
    el.addEventListener("focus", () => { onFocus(true); showHide(); });
    el.addEventListener("blur", () => { onFocus(false); setTimeout(showHide, 0); });
    el.addEventListener("keydown", (e) => {
      if (e.key === "Enter") { e.preventDefault(); onEnter(); }
    });
    inputLayer().appendChild(el);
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
    if (keepTyped(el.value, value, document.activeElement === el, el.chudoSent, performance.now() - (el.chudoTypedAt || -1e9))) return;
    el.value = value;
    el.chudoSent.length = 0;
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
    // Рамка поля — 56 dp, а рядок тексту ~24: розтягуємо справжнє поле на всю рамку, щоб дотик
    // біля краю рамки теж влучав у нього (текст у <input> і так по центру).
    const extra = Math.max(0, (52 - h) / 2);
    el.style.display = "block";
    el.style.left = x + "px";
    el.style.top = (y - extra) + "px";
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
    setTimeout(showHide, 0);
  };

  // ---- Кнопка «Сховати клавіатуру» над клавіатурою iPhone ----
  // На екрані «Додому» й на цифровій клавіатурі iPhone немає кнопки, що ховає клавіатуру, а вона закриває
  // половину екрана (і сканер). Кнопка стоїть над клавіатурою, поки фокус у справжньому полі.
  let hideBtn = null;
  function ensureHide() {
    if (hideBtn) return hideBtn;
    hideBtn = document.createElement("button");
    hideBtn.type = "button";
    hideBtn.className = "chudo-hide-kb";
    hideBtn.textContent = "Сховати клавіатуру";
    hideBtn.setAttribute("aria-label", "Сховати клавіатуру");
    // mousedown/touchstart з preventDefault — щоб натискання не забрало фокус раніше, ніж ми його знімемо.
    const hide = (e) => {
      e.preventDefault();
      const a = document.activeElement;
      if (a && a.blur) a.blur();
      hideBtn.style.display = "none";
    };
    hideBtn.addEventListener("touchend", hide);
    hideBtn.addEventListener("mousedown", (e) => e.preventDefault());
    hideBtn.addEventListener("click", hide);
    document.body.appendChild(hideBtn);
    return hideBtn;
  }
  function showHide() {
    const a = document.activeElement;
    const typing = !!(a && a.classList && a.classList.contains("chudo-input"));
    if (!typing) { if (hideBtn) hideBtn.style.display = "none"; return; }
    const b = ensureHide();
    const vv = globalThis.visualViewport;
    const bottom = vv ? vv.offsetTop + vv.height : innerHeight;
    b.style.display = "block";
    b.style.top = Math.max(0, bottom - 44) + "px";
  }
  k.showHide = showHide;
  if (globalThis.visualViewport) {
    visualViewport.addEventListener("resize", showHide);
    visualViewport.addEventListener("scroll", showHide);
  }

  // ---- Копіювання (Modifier.copyOnTap): у буфер — прямо в touchend, поки iOS вважає це дотиком людини ----
  let downAt = null;
  document.addEventListener("touchstart", (e) => {
    const t = e.touches && e.touches[0];
    downAt = t ? { x: t.clientX, y: t.clientY, at: performance.now() } : null;
  }, { capture: true, passive: true });
  function legacyCopy(text) {
    const ta = document.createElement("textarea");
    ta.value = text;
    ta.setAttribute("readonly", "");
    ta.style.cssText = "position:fixed;left:0;top:0;opacity:0;font-size:16px";
    document.body.appendChild(ta);
    ta.select();
    ta.setSelectionRange(0, text.length);
    let ok = false;
    try { ok = document.execCommand("copy"); } catch (_) {}
    ta.remove();
    return ok;
  }
  let toast = null, toastTimer = 0;
  function copied(ok) {
    toast = toast || Object.assign(document.createElement("div"), { className: "chudo-toast" });
    if (!toast.isConnected) document.body.appendChild(toast);
    toast.textContent = ok ? "Скопійовано" : "Не вдалося скопіювати";
    toast.style.display = "block";
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => { toast.style.display = "none"; }, 1500);
  }
  k.copy = (text) => {
    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard.writeText(text).then(() => copied(true), () => copied(legacyCopy(text)));
    } else copied(legacyCopy(text));
  };
  document.addEventListener("touchend", (e) => {
    const t = e.changedTouches && e.changedTouches[0];
    if (!t || !downAt || (!k.copies.size && !k.prints.size)) return;
    const app = document.getElementById("app");
    const box = app ? app.getBoundingClientRect() : { left: 0, top: 0 };
    const moved = Math.hypot(t.clientX - downAt.x, t.clientY - downAt.y);
    const x = t.clientX - box.left, y = t.clientY - box.top, held = performance.now() - downAt.at;
    // «Відкрити друк» (Modifier.printOnTap): вікно друку — саме з дотику, інакше Safari його не покаже.
    if (copyHit(k.prints, x, y, moved, held)) { try { window.print(); } catch (_) {} return; }
    const text = copyHit(k.copies, x, y, moved, held);
    if (text) k.copy(text);
  }, { capture: true, passive: true });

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
