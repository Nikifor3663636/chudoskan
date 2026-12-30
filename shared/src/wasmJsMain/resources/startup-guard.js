// Замість білого екрана — пояснення. Якщо ЧудоСкан не запустився (помилка під час завантаження, сторінка
// перезавантажувалась і знову не стартувала, чи завантаження триває надто довго) — показуємо, що сталося,
// версію iOS і кнопку «Очистити й перезапустити» (стара копія застосунку в кеші Safari).
// Застосунок стартував, коли прибрав #loading (main.kt).

/** Версія iOS з userAgent: [17, 5]; не iPhone/iPad — null. */
function iosVersion(ua) {
  const m = /(?:iPhone|iPad|iPod).*? OS (\d+)_(\d+)/.exec(ua || "");
  return m ? [Number(m[1]), Number(m[2])] : null;
}

/** Швидка версія (WebAssembly) потребує iOS 18.2+; старіша — запасна, важка й повільна. */
function needsIosUpdate(ua) {
  const v = iosVersion(ua);
  return v != null && (v[0] < 18 || (v[0] === 18 && v[1] < 2));
}

/**
 * Посилання відкрили не в Safari, а у вбудованому браузері застосунку (Viber, Telegram, Instagram, Facebook,
 * застосунок Google…): там ЧудоСкан часто не запускається. Ознака на iPhone — у userAgent немає «Safari/»
 * (крім ЧудоСкана, встановленого на екран «Додому»: [standalone]).
 */
function inAppBrowser(ua, standalone) {
  const s = String(ua || "");
  if (/FBAN|FBAV|Instagram|Viber|Telegram|Line\/|MicroMessenger|GSA\//.test(s)) return true;
  return iosVersion(s) != null && !standalone && !/Safari\/|CriOS\/|FxiOS\/|EdgiOS\/|OPiOS\//.test(s);
}

/** Збої мережі й чужих скриптів (сканер з CDN): застосунок від них не зупиняється — це не «не відкрився». */
function harmless(message) {
  return /Failed to fetch|Load failed|NetworkError|network connection|timed? ?out|^Script error\.?$|ResizeObserver/i
    .test(String(message || "").trim());
}

/**
 * Помилка не від коду ЧудоСкана: не завантажилась картинка чи інший не-скрипт ([tag]; Compose малює все на полотні,
 * тож від них застосунок не залежить) або скрипт з іншого джерела ([filename]) — вбудований браузер Telegram / Viber
 * додає свої скрипти на сторінку. Через такі помилки екран «не запустився» лягав поверх робочого застосунку.
 */
function foreign(tag, filename, origin) {
  if (tag && tag !== "SCRIPT") return true;
  const f = String(filename || "");
  return f !== "" && f.indexOf(origin + "/") !== 0;
}

/** Не смертельна помилка до старту: скільки чекати, чи застосунок усе одно стартує, перш ніж лікувати чи пояснювати. */
const START_GRACE_MS = 10000;

/** Скільки секунд після старту помилка ще означає «застосунок не відкрився» (білий екран), а не збій у роботі. */
/** Полотна застосунку: Compose кладе canvas у shadow root елемента #app. */
function appCanvases(doc) {
  const app = doc.getElementById("app");
  if (!app) return [];
  const found = [];
  const walk = (root) => {
    root.querySelectorAll("canvas").forEach((c) => found.push(c));
    root.querySelectorAll("*").forEach((el) => { if (el.shadowRoot) walk(el.shadowRoot); });
  };
  if (app.shadowRoot) walk(app.shadowRoot);
  walk(app);
  return found;
}

const EARLY_SECONDS = 15;

/** Скільки запусків поспіль не дійшли до старту, з якого вже підказуємо (Safari сам перезавантажує сторінку, що впала). */
const FAILED_BOOTS = 2;

/** Чи це помилка, після якої застосунок мертвий (і після старту): пастка WebAssembly чи брак пам'яті. */
function fatal(error, message) {
  const text = String(message || (error && error.message) || error || "");
  return (typeof WebAssembly === "object" && WebAssembly.RuntimeError && error instanceof WebAssembly.RuntimeError) ||
    /out of memory|memory access out of bounds|Maximum call stack|unreachable/i.test(text);
}

/**
 * Стара копія застосунку в кеші браузера: код посилається на wasm попередньої версії, якого на сервері вже немає
 * (після оновлення сайту). Лікується очищенням кешу — робимо це самі, один раз.
 */
function staleCopy(message) {
  return /HTTP status code is not ok|Incorrect response MIME type|expected magic word|Failed to execute 'compile' on 'WebAssembly'/i
    .test(String(message || ""));
}

/** Повторний запуск із сумісною збіркою, лише якщо запускалася WebAssembly-збірка. */
function compatibilityUrl(href, startingWasm) {
  const url = new URL(href);
  if (!startingWasm || url.searchParams.has("debug") || url.searchParams.get("compat") === "js") return null;
  url.searchParams.set("compat", "js");
  return url.href;
}

/** Текст пояснення для екрана. */
function explain(ua, reason, standalone) {
  const v = iosVersion(ua);
  const lines = [reason];
  if (inAppBrowser(ua, standalone)) {
    lines.push("Посилання відкрито у вбудованому браузері. Скопіюйте його й відкрийте в окремій вкладці Safari або іншого браузера.");
  } else if (staleCopy(reason)) {
    lines.push("Схоже, у браузері лишилась стара копія ЧудоСкана. Натисніть «Очистити й перезапустити».");
  } else if (needsIosUpdate(ua)) {
    lines.push("На цій версії iOS використовується запасна версія ЧудоСкана. Спробуйте відкрити сторінку в окремій вкладці Safari. Оновлення iOS може покращити сумісність.");
  } else {
    lines.push("Спробуйте «Очистити й перезапустити». Не допомогло — звільніть місце на телефоні та відкрийте ще раз.");
  }
  if (v) lines.push(`iOS ${v[0]}.${v[1]}`);
  return lines;
}

if (typeof module === "object" && module.exports) {
  module.exports = { iosVersion, needsIosUpdate, fatal, explain, staleCopy, compatibilityUrl, inAppBrowser, harmless, appCanvases, foreign, FAILED_BOOTS, EARLY_SECONDS, START_GRACE_MS };
}

if (typeof window === "object" && typeof document === "object") (function () {
  const started = () => !!document.body && !document.getElementById("loading");
  const standalone = navigator.standalone === true ||
    (window.matchMedia && window.matchMedia("(display-mode: standalone)").matches);
  // Коли застосунок стартував (заставку прибрано): помилка в перші секунди — теж «не відкрився».
  let startedAt = 0;
  const early = (message) => !started() ||
    (startedAt > 0 && Date.now() - startedAt < EARLY_SECONDS * 1000 && !harmless(message));
  let boots = 0;
  try {
    boots = Number(sessionStorage.getItem("chudo_boots") || 0) + 1;
    sessionStorage.setItem("chudo_boots", String(boots));
  } catch (e) {}
  let shown = false;

  async function clearAndReload() {
    try {
      const regs = navigator.serviceWorker ? await navigator.serviceWorker.getRegistrations() : [];
      await Promise.all(regs.map((r) => r.unregister()));
      if (window.caches) await Promise.all((await caches.keys()).map((k) => caches.delete(k)));
      sessionStorage.removeItem("chudo_boots");
    } catch (e) {}
    location.reload();
  }

  function show(reason) {
    if (shown) return;
    if (!document.body) {
      document.addEventListener("DOMContentLoaded", () => show(reason), { once: true });
      return;
    }
    shown = true;
    const box = document.createElement("div");
    box.id = "startup-error";
    box.setAttribute("role", "alert");
    box.style.cssText = "position:fixed;inset:0;z-index:40;display:flex;flex-direction:column;align-items:center;justify-content:center;" +
      "gap:14px;padding:24px;text-align:center;font:16px/1.5 -apple-system,system-ui,sans-serif;background:#fff;color:#15171C";
    const img = document.createElement("img");
    img.src = "apple-touch-icon.png";
    img.alt = "";
    img.style.cssText = "width:80px;height:80px;border-radius:18px";
    box.appendChild(img);
    explain(navigator.userAgent, reason, standalone).forEach((t, i, all) => {
      const p = document.createElement("div");
      p.textContent = t;
      if (i === 0) p.style.fontWeight = "600";
      if (i === all.length - 1 && /^iOS /.test(t)) p.style.cssText = "font-size:13px;color:#6B7280";
      box.appendChild(p);
    });
    const button = (label, primary, onClick) => {
      const b = document.createElement("button");
      b.type = "button";
      b.textContent = label;
      b.style.cssText = "min-height:48px;min-width:240px;padding:0 20px;border-radius:24px;font:600 16px -apple-system,system-ui,sans-serif;" +
        (primary ? "border:0;background:#FF7500;color:#1C0D00" : "border:1px solid #C4C7CC;background:#fff;color:#15171C");
      b.addEventListener("click", onClick);
      box.appendChild(b);
    };
    button("Очистити й перезапустити", true, clearAndReload);
    button("Спробувати ще раз", false, () => location.reload());
    document.body.appendChild(box);
  }

  // Не відкрився — один раз самі очищаємо кеш і перезапускаємо (найчастіше це стара чи неповна копія
  // після оновлення сайту); повторилось — показуємо екран з поясненням і кнопкою. Вбудований браузер
  // застосунку (Viber, Telegram…) очищення не лікує — одразу пояснюємо, що відкрити треба в Safari.
  let reloading = false;
  let waiting = false;
  function failed(reason, now) {
    if (reloading || shown) return;
    const fallback = (!started() || startedAt === 0 || Date.now() - startedAt < EARLY_SECONDS * 1000)
      ? compatibilityUrl(location.href, window.chudoStartingWasm) : null;
    if (fallback) {
      reloading = true;
      location.replace(fallback);
      return;
    }
    // Не смертельна помилка до старту (збій мережі, сторонній скрипт): застосунок часто все одно стартує.
    // Чекаємо START_GRACE_MS — у вбудованому браузері екран помилки інакше одразу закривав робочий застосунок.
    if (!now && !started()) {
      if (!waiting) {
        waiting = true;
        setTimeout(() => { waiting = false; if (!started()) failed(reason, true); }, START_GRACE_MS);
      }
      return;
    }
    // У режимі діагностики не перезапускаємо самі — інакше журнал зникне.
    if (!inAppBrowser(navigator.userAgent, standalone) && !/[?&]debug\b/.test(location.search)) {
      let fixed = true;
      try { fixed = sessionStorage.getItem("chudo_autofix") === "1"; if (!fixed) sessionStorage.setItem("chudo_autofix", "1"); } catch (e) {}
      if (!fixed) { reloading = true; clearAndReload(); return; }
    }
    show(reason);
  }

  window.addEventListener("error", (e) => {
    const tag = e.target && e.target.tagName;
    if (tag === "SCRIPT") {
      if (/\/(?:chudoscan|originWasmChudoscan|originJsChudoscan)\.js$/.test(e.target.src)) {
        failed("Не вдалося завантажити ЧудоСкан.", true);
      }
      return;
    }
    const deadly = fatal(e.error, e.message);
    if (!deadly && foreign(tag, e.filename, location.origin)) return;
    if (early(e.message) || deadly) failed("ЧудоСкан не запустився: " + (e.message || "помилка завантаження"), deadly);
  }, true);
  window.addEventListener("unhandledrejection", (e) => {
    const r = e.reason;
    const deadly = fatal(r);
    if (early((r && r.message) || String(r)) || deadly) failed("ЧудоСкан не запустився: " + ((r && r.message) || String(r)), deadly);
  });
  // Сторінка вже перезавантажувалась і жодного разу не стартувала — найчастіше Safari не вистачило пам'яті.
  // Стартував і перші секунди пропрацював — скидаємо лічильники.
  const watch = () => {
    if (started()) {
      if (!startedAt) startedAt = Date.now();
      // WebAssembly-збірка не зависла (таймер ще ходить через 3 с після старту) — знімаємо позначку з index.html.
      if (Date.now() - startedAt >= 3000) { try { localStorage.removeItem("chudo_wasm_boot"); } catch (e) {} }
      if (Date.now() - startedAt >= EARLY_SECONDS * 1000) {
        try { sessionStorage.removeItem("chudo_boots"); sessionStorage.removeItem("chudo_autofix"); } catch (e) {}
        return;
      }
    }
    setTimeout(watch, 1000);
  };
  setTimeout(watch, 1000);
  // Застосунок просто закрили в перші секунди — це не зависання: у сторінки, що зависла, цей код уже не виконається.
  // Раніше такий пристрій назавжди переходив на запасну, важчу JavaScript-версію.
  window.addEventListener("pagehide", () => { try { localStorage.removeItem("chudo_wasm_boot"); } catch (e) {} });
  if (boots > FAILED_BOOTS) {
    document.addEventListener("DOMContentLoaded", () => setTimeout(() => { if (!started()) show("ЧудоСкан кілька разів не зміг запуститися."); }, 8000));
  }
  // Завантаження надто довге (а не просто повільний Wi-Fi).
  setTimeout(() => { if (!started()) failed("Завантаження триває надто довго.", true); }, 60000);

  // iPhone забирає в сторінки WebGL (мало пам'яті, вкладка довго у фоні) — полотно Compose лишається білим
  // назавжди. Помічаємо це й перезапускаємо сторінку (не частіше разу на хвилину, щоб не зациклитись).
  const lostContexts = () => appCanvases(document).some((c) => {
    try { const gl = c.getContext("webgl2") || c.getContext("webgl"); return !!gl && gl.isContextLost(); } catch (e) { return false; }
  });
  const recover = (why) => {
    if (reloading || shown) return;
    let last = 0;
    try { last = Number(sessionStorage.getItem("chudo_gl_reload")) || 0; } catch (e) {}
    if (Date.now() - last < 60000) { show("Екран застосунку не відновився (" + why + ")."); return; }
    try { sessionStorage.setItem("chudo_gl_reload", String(Date.now())); } catch (e) {}
    reloading = true;
    location.reload();
  };
  const watchCanvas = () => {
    const canvases = appCanvases(document);
    if (!canvases.length) { setTimeout(watchCanvas, 1000); return; }
    canvases.forEach((c) => {
      c.addEventListener("webglcontextlost", (e) => {
        e.preventDefault();
        // Safari інколи сам відновлює контекст за мить — чекаємо, і лише тоді перезапускаємо.
        setTimeout(() => { if (lostContexts()) recover("втрачено WebGL"); }, 2500);
      });
    });
    document.addEventListener("visibilitychange", () => {
      if (document.visibilityState === "visible") setTimeout(() => { if (lostContexts()) recover("після повернення"); }, 500);
    });
  };
  document.addEventListener("DOMContentLoaded", () => setTimeout(watchCanvas, 1000));

  // Діагностика: адреса з ?debug=1 — поверх застосунку журнал запуску (iOS, версія збірки, помилки,
  // невдалі завантаження, полотно Compose). Знімок екрана з ним показує, чому білий екран.
  if (/[?&]debug\b/.test(location.search)) diagnostics();

  function diagnostics() {
    const t0 = Date.now();
    const lines = [];
    let panel = null;
    const log = (text) => {
      lines.push(((Date.now() - t0) / 1000).toFixed(1) + "с " + text);
      if (panel) panel.firstChild.textContent = lines.join("\n");
    };
    let gc = false;
    try {
      gc = WebAssembly.validate(new Uint8Array([0, 97, 115, 109, 1, 0, 0, 0, 1, 8, 2, 95, 1, 120, 0, 96, 0, 0, 3, 3, 2, 1, 1, 10,
        14, 2, 6, 0, 6, 64, 25, 11, 11, 5, 0, 208, 112, 26, 11, 0, 45, 4, 110, 97, 109, 101, 1, 15, 2, 0, 5, 102, 117, 110,
        99, 48, 1, 5, 102, 117, 110, 99, 49, 4, 8, 1, 0, 5, 116, 121, 112, 101, 48, 10, 11, 1, 0, 1, 0, 6, 102, 105, 101, 108, 100, 48]));
    } catch (e) {}
    const v = iosVersion(navigator.userAgent);
    log("UA: " + navigator.userAgent);
    log("iOS: " + (v ? v.join(".") : "—") + " · на «Додому»: " + standalone + " · вбудований браузер: " + inAppBrowser(navigator.userAgent, standalone));
    log("WebAssembly: " + (typeof WebAssembly === "object") + " · GC (швидка версія): " + gc + " · service worker: " +
      (navigator.serviceWorker ? (navigator.serviceWorker.controller ? "керує" : "є, не керує") : "немає"));
    log("збірка: " + (window.chudoStartingWasm ? "WebAssembly" : "JavaScript (запасна)") +
      (function () { try { var c = localStorage.getItem("chudo_compat"); return c === "js" ? " · після зависання WebAssembly" : c === "wasm" ? " · обрано вручну (?compat=wasm)" : ""; } catch (e) { return ""; } })());
    log("екран: " + innerWidth + "×" + innerHeight + " · dpr " + devicePixelRatio + " · пам'ять: " + (navigator.deviceMemory || "?"));
    window.addEventListener("error", (e) => {
      const el = e.target;
      if (el && el !== window && (el.src || el.href)) log("НЕ ЗАВАНТАЖИВСЯ: " + (el.src || el.href));
      else log("ПОМИЛКА: " + (e.message || e.error));
    }, true);
    window.addEventListener("unhandledrejection", (e) => log("ВІДХИЛЕНО: " + ((e.reason && (e.reason.stack || e.reason.message)) || e.reason)));
    const origError = console.error.bind(console);
    console.error = (...a) => { log("console.error: " + a.map(String).join(" ").slice(0, 300)); origError(...a); };
    const origFetch = window.fetch.bind(window);
    window.fetch = (input, init) => {
      const url = typeof input === "string" ? input : (input && (input.url || input.href)) || "";
      const short = String(url).replace(location.origin, "").slice(0, 120);
      return origFetch(input, init).then((r) => {
        if (!r.ok) log("HTTP " + r.status + ": " + short);
        else if (/\.(wasm|js)$|font|composeResources/.test(short)) log("ок: " + short);
        return r;
      }, (err) => { log("fetch не вдався: " + short + " — " + (err && err.message)); throw err; });
    };
    const startedWatch = setInterval(() => {
      if (!started()) return;
      clearInterval(startedWatch);
      log("заставку прибрано (застосунок стартував)");
      setTimeout(() => {
        const canvases = appCanvases(document);
        log("полотна Compose: " + canvases.length + " " + canvases.map((c) => c.width + "×" + c.height).join(", "));
        let gl = "—";
        try { const c = document.createElement("canvas"); gl = (c.getContext("webgl2") ? "webgl2" : c.getContext("webgl") ? "webgl" : "НЕМАЄ"); } catch (e) { gl = "помилка"; }
        log("WebGL: " + gl);
      }, 3000);
    }, 200);
    document.addEventListener("DOMContentLoaded", () => {
      panel = document.createElement("div");
      panel.id = "debug-log";
      panel.style.cssText = "position:fixed;left:0;right:0;bottom:0;max-height:45%;overflow:auto;z-index:60;padding:8px;" +
        "background:rgba(0,0,0,.85);color:#9f9;font:11px/1.35 ui-monospace,Menlo,monospace;white-space:pre-wrap;word-break:break-all";
      panel.appendChild(document.createElement("div"));
      const copy = document.createElement("button");
      copy.textContent = "Копіювати журнал";
      copy.style.cssText = "margin-top:6px;min-height:36px;padding:0 12px;border:0;border-radius:18px;background:#FF7500;color:#000;font:600 13px system-ui";
      copy.addEventListener("click", () => { try { navigator.clipboard.writeText(lines.join("\n")); copy.textContent = "Скопійовано"; } catch (e) {} });
      panel.appendChild(copy);
      document.body.appendChild(panel);
      panel.firstChild.textContent = lines.join("\n");
    });
  }
})();
