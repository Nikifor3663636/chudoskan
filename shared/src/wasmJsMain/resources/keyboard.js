// Клавіатура iPhone з першого дотику до поля вводу.
// Compose Web 1.9 ставить фокус у своє приховане поле лише в наступному кадрі після дотику, а iOS
// (особливо застосунок на екрані «Додому») відкриває клавіатуру тільки під час самого дотику.
// Тож у мить дотику до поля (місця полів повідомляє застосунок — Modifier.keyboardTarget) фокус іде
// в невидиме поле-«запал»: клавіатура відкривається, а за кадр Compose забирає фокус собі — клавіатура
// лишається. Дотик повз поля нічого не робить. Лише iPhone / iPad.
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

  document.addEventListener("touchend", (e) => {
    const t = e.changedTouches && e.changedTouches[0];
    if (!t || editing()) return; // клавіатура вже відкрита — Compose сам переведе фокус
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
