// Нова версія ЧудоСкан у браузері — одразу, без старої копії в кеші.
// Збірка кладе поруч version.json ({"v": "<коміт>"}). Під час запуску й щоразу, коли застосунок
// повертається на екран, питаємо його напряму з сервера (повз кеш). Версія змінилась — прибираємо
// збережені файли застосунку (фото товарів лишаються) і перезапускаємо сторінку: вона бере все нове.

/** Ключ у localStorage: версія, з якою застосунок востаннє завантажено. */
const SEEN_KEY = "chudo_build";
/** Не перезапускати частіше ніж раз на хвилину (захист від циклу, якщо щось піде не так). */
const RELOAD_GUARD_MS = 60 * 1000;

/**
 * Що робити: "none" — нічого, "remember" — запам'ятати версію, "reload" — очистити кеш і перезапустити.
 * [seen] — запам'ятована версія, [latest] — версія на сервері (null — не вдалося дізнатись),
 * [controlled] — сторінку віддав service worker (тобто могла прийти з кешу).
 */
function decide(seen, latest, controlled) {
  if (!latest) return "none";
  if (seen === latest) return "none";
  if (!seen && !controlled) return "remember";
  return "reload";
}

/** Версія з відповіді version.json; щось не те — null. */
function parseVersion(json) {
  const v = json && typeof json === "object" ? json.v : null;
  return typeof v === "string" && /^[0-9A-Za-z._-]{1,64}$/.test(v) ? v : null;
}

/** Кеші, які треба прибрати при оновленні: файли застосунку, але не фото товарів. */
function shellCaches(keys) {
  return keys.filter((k) => k.startsWith("chudoskan-") && !k.startsWith("chudoskan-images"));
}

if (typeof module === "object" && module.exports) {
  module.exports = { decide, parseVersion, shellCaches, SEEN_KEY, RELOAD_GUARD_MS };
}

if (typeof window === "object" && typeof document === "object" && typeof fetch === "function") (function () {
  let busy = false;

  async function latest() {
    try {
      const url = new URL("version.json", location.href);
      url.searchParams.set("t", String(Date.now()));
      const r = await fetch(url.href, { cache: "no-store", credentials: "same-origin" });
      if (!r.ok) return null;
      return parseVersion(await r.json());
    } catch (e) {
      return null;
    }
  }

  async function check() {
    if (busy || !navigator.onLine) return;
    busy = true;
    try {
      const v = await latest();
      let seen = null;
      try { seen = localStorage.getItem(SEEN_KEY); } catch (e) {}
      const controlled = !!(navigator.serviceWorker && navigator.serviceWorker.controller);
      const what = decide(seen, v, controlled);
      if (what === "none") return;
      try { localStorage.setItem(SEEN_KEY, v); } catch (e) {}
      if (what === "remember") return;
      let last = 0;
      try { last = Number(sessionStorage.getItem("chudo_update_reload") || 0); } catch (e) {}
      if (Date.now() - last < RELOAD_GUARD_MS) return;
      try { sessionStorage.setItem("chudo_update_reload", String(Date.now())); } catch (e) {}
      try {
        if (window.caches) await Promise.all(shellCaches(await caches.keys()).map((k) => caches.delete(k)));
        const regs = navigator.serviceWorker ? await navigator.serviceWorker.getRegistrations() : [];
        await Promise.all(regs.map((r) => r.update().catch(() => {})));
      } catch (e) {}
      location.reload();
    } finally {
      busy = false;
    }
  }

  check();
  document.addEventListener("visibilitychange", () => { if (document.visibilityState === "visible") check(); });
  window.addEventListener("pageshow", (e) => { if (e.persisted) check(); });
})();
