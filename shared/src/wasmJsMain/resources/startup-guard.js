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
  return iosVersion(s) != null && !standalone && !/Safari\//.test(s);
}

/** Збої мережі й чужих скриптів (сканер з CDN): застосунок від них не зупиняється — це не «не відкрився». */
function harmless(message) {
  return /Failed to fetch|Load failed|NetworkError|network connection|timed? ?out|^Script error\.?$|ResizeObserver/i
    .test(String(message || "").trim());
}

/** Скільки секунд після старту помилка ще означає «застосунок не відкрився» (білий екран), а не збій у роботі. */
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

/** Текст пояснення для екрана. */
function explain(ua, reason, standalone) {
  const v = iosVersion(ua);
  const lines = [reason];
  if (inAppBrowser(ua, standalone)) {
    lines.push("Посилання відкрито не в Safari. Скопіюйте його й відкрийте в Safari — там ЧудоСкан працює.");
  } else if (staleCopy(reason)) {
    lines.push("Схоже, у браузері лишилась стара копія ЧудоСкана. Натисніть «Очистити й перезапустити».");
  } else if (needsIosUpdate(ua)) {
    lines.push(`На цьому iPhone iOS ${v[0]}.${v[1]}. ЧудоСкан потребує iOS 18.2 або новішої: Параметри → Загальні → Оновлення ПЗ.`);
  } else {
    lines.push("Спробуйте «Очистити й перезапустити». Не допомогло — звільніть місце на телефоні та відкрийте ще раз.");
  }
  if (v) lines.push(`iOS ${v[0]}.${v[1]}`);
  return lines;
}

if (typeof module === "object" && module.exports) {
  module.exports = { iosVersion, needsIosUpdate, fatal, explain, staleCopy, inAppBrowser, harmless, FAILED_BOOTS, EARLY_SECONDS };
}

if (typeof window === "object" && typeof document === "object") (function () {
  const started = () => !document.getElementById("loading");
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
  function failed(reason) {
    if (reloading || shown) return;
    if (!inAppBrowser(navigator.userAgent, standalone)) {
      let fixed = true;
      try { fixed = sessionStorage.getItem("chudo_autofix") === "1"; if (!fixed) sessionStorage.setItem("chudo_autofix", "1"); } catch (e) {}
      if (!fixed) { reloading = true; clearAndReload(); return; }
    }
    show(reason);
  }

  window.addEventListener("error", (e) => {
    if (early(e.message) || fatal(e.error, e.message)) failed("ЧудоСкан не запустився: " + (e.message || "помилка завантаження"));
  });
  window.addEventListener("unhandledrejection", (e) => {
    const r = e.reason;
    if (early((r && r.message) || String(r)) || fatal(r)) failed("ЧудоСкан не запустився: " + ((r && r.message) || String(r)));
  });
  // Сторінка вже перезавантажувалась і жодного разу не стартувала — найчастіше Safari не вистачило пам'яті.
  // Стартував і перші секунди пропрацював — скидаємо лічильники.
  const watch = () => {
    if (started()) {
      if (!startedAt) startedAt = Date.now();
      if (Date.now() - startedAt >= EARLY_SECONDS * 1000) {
        try { sessionStorage.removeItem("chudo_boots"); sessionStorage.removeItem("chudo_autofix"); } catch (e) {}
        return;
      }
    }
    setTimeout(watch, 1000);
  };
  setTimeout(watch, 1000);
  if (boots > FAILED_BOOTS) {
    document.addEventListener("DOMContentLoaded", () => setTimeout(() => { if (!started()) show("ЧудоСкан кілька разів не зміг запуститися."); }, 8000));
  }
  // Завантаження надто довге (а не просто повільний Wi-Fi).
  setTimeout(() => { if (!started()) show("Завантаження триває надто довго."); }, 60000);
})();
