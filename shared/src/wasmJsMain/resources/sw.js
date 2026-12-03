// ЧудоСкан у браузері без мережі й без очікування: файли застосунку й фото товарів — у кеші браузера.
// Сторінка (index.html) — спершу мережа, але не довше 1,5 с: так помічаємо нову версію.
// Файли з хешем у назві (8f3a….wasm) — не змінюються: лише з кешу, мережа — один раз.
// Код застосунку й решта файлів — одразу з кешу (швидкий запуск), свіжа копія тихо завантажується для
// наступного запуску; «Перевірити оновлення» в «Профілі» очищає кеш і бере нову версію одразу.
// Фото товарів — спершу кеш (не змінюються), щоб товар було видно без інтернету.
// Запити до сайту (POST GraphQL), Supabase і входу не кешуємо — їх зберігає сам застосунок.

const SHELL = "chudoskan-shell-v3";
const IMAGES = "chudoskan-images-v1";
const IMAGE_LIMIT = 2000;
const PAGE_TIMEOUT_MS = 1500;
const SHELL_FILES = ["./", "index.html", "chudoscan.js", "bridge.js", "manifest.webmanifest", "apple-touch-icon.png", "scanner.js", "keyboard.js", "startup-guard.js", "core-loader.js", "chudo_core.wasm"];
const LIBRARY_HOSTS = ["cdn.jsdelivr.net"];

/** Як обробляти запит: "shell" — файли застосунку, "image" — фото товару, "pass" — не чіпати. */
function route(url, method, origin) {
  if (method !== "GET") return "pass";
  let u;
  try { u = new URL(url); } catch { return "pass"; }
  if (u.origin === origin) return "shell";
  if (LIBRARY_HOSTS.includes(u.hostname)) return "shell";
  const picture = /\.(jpe?g|png|webp|gif)$/i.test(u.pathname) && /chudo-ostriv/.test(u.href);
  if (/\/media\/catalog\/product\//.test(u.pathname) || picture) return "image";
  return "pass";
}

/** Як брати файл застосунку: "page" — мережа з обмеженням часу, "immutable" — лише кеш, "swr" — кеш і оновлення у фоні. */
function strategy(url, mode) {
  let u;
  try { u = new URL(url); } catch { return "swr"; }
  if (mode === "navigate" || /\/$|\/index\.html$/.test(u.pathname)) return "page";
  // Webpack Kotlin/Wasm дає wasm-файлам назву з хешу вмісту; бібліотека з CDN — з версією в адресі.
  if (/\/[0-9a-f]{16,}\.wasm$/i.test(u.pathname) || /@\d+\.\d+\.\d+\//.test(u.pathname)) return "immutable";
  // Код застосунку без хешу в назві (chudoscan.js, chudo_core.wasm…) — одразу з кешу: запуск не чекає мережі
  // (раніше — до 3 с на кожен файл). Нова версія — з наступного запуску або одразу через «Перевірити оновлення».
  return "swr";
}

/** Покласти копію в кеш, якщо вийде. Повний кеш або збій запису (Safari: «Failed writing data to the file system»)
 *  не повинні ламати відповідь: без цього на переповненому iPhone не вантажилися шрифти, іконки й фото. */
function remember(cache, request, response) {
  try {
    return Promise.resolve(cache.put(request, response.clone())).catch(() => {});
  } catch {
    return Promise.resolve();
  }
}

/** Відкрити кеш; якщо сховище недоступне — працюємо без кешу. */
function openCache(name) {
  return caches.open(name).catch(() => null);
}

function withTimeout(promise, ms) {
  return Promise.race([promise, new Promise((_, reject) => setTimeout(() => reject(new Error("timeout")), ms))]);
}

async function page(request) {
  const cache = await openCache(SHELL);
  if (!cache) return fetch(request);
  const fresh = fetch(request).then((r) => { if (r.ok) remember(cache, request, r); return r; });
  try {
    return await withTimeout(fresh, PAGE_TIMEOUT_MS);
  } catch (e) {
    fresh.catch(() => {});
    const cached = await cache.match(request, { ignoreSearch: true }).catch(() => undefined)
      || (request.mode === "navigate" ? await cache.match("index.html").catch(() => undefined) || await cache.match("./").catch(() => undefined) : undefined);
    if (cached) return cached;
    return fresh;
  }
}

async function immutable(request) {
  const cache = await openCache(SHELL);
  if (!cache) return fetch(request);
  const cached = await cache.match(request).catch(() => undefined);
  if (cached) return cached;
  const response = await fetch(request);
  if (response.ok) remember(cache, request, response);
  return response;
}

async function staleWhileRevalidate(event) {
  const request = event.request;
  const cache = await openCache(SHELL);
  if (!cache) return fetch(request);
  const cached = await cache.match(request).catch(() => undefined);
  const fresh = fetch(request).then((r) => { if (r.ok) remember(cache, request, r); return r; });
  if (cached) {
    event.waitUntil(fresh.catch(() => {}));
    return cached;
  }
  return fresh;
}

async function cacheFirst(request) {
  const cache = await openCache(IMAGES);
  if (!cache) return fetch(request);
  const cached = await cache.match(request).catch(() => undefined);
  if (cached) return cached;
  const response = await fetch(request);
  if (response.ok) {
    // Прибирання старих фото — у фоні, після відповіді: не тримає показ фото.
    remember(cache, request, response).then(async () => {
      const keys = await cache.keys();
      for (const old of keys.slice(0, Math.max(0, keys.length - IMAGE_LIMIT))) await cache.delete(old);
    }).catch(() => {});
  }
  return response;
}

if (typeof self !== "undefined" && typeof self.addEventListener === "function" && typeof caches !== "undefined") {
  self.addEventListener("install", (event) => {
    event.waitUntil(caches.open(SHELL).then((c) => Promise.allSettled(SHELL_FILES.map((f) => c.add(f)))).then(() => self.skipWaiting()));
  });

  self.addEventListener("activate", (event) => {
    event.waitUntil(
      caches.keys()
        .then((keys) => Promise.all(keys.filter((k) => k.startsWith("chudoskan-") && k !== SHELL && k !== IMAGES).map((k) => caches.delete(k))))
        .then(() => self.clients.claim()),
    );
  });

  self.addEventListener("message", (event) => {
    const data = event.data || {};
    // Сторінка надсилає файли, завантажені ще до появи service worker (wasm, шрифти), — кладемо їх у кеш.
    if (data.type === "cache" && Array.isArray(data.urls)) {
      event.waitUntil(caches.open(SHELL).then((c) => Promise.allSettled(
        data.urls.filter((u) => route(u, "GET", self.location.origin) === "shell").map((u) => c.match(u).then((hit) => hit || c.add(u))),
      )));
    }
  });

  self.addEventListener("fetch", (event) => {
    const request = event.request;
    const kind = route(request.url, request.method, self.location.origin);
    if (kind === "image") return event.respondWith(cacheFirst(request));
    if (kind !== "shell") return;
    const how = strategy(request.url, request.mode);
    if (how === "page") event.respondWith(page(request));
    else if (how === "immutable") event.respondWith(immutable(request));
    else event.respondWith(staleWhileRevalidate(event));
  });
}

if (typeof module !== "undefined") module.exports = { route, strategy, SHELL_FILES, SHELL, remember, page, immutable, staleWhileRevalidate, cacheFirst };
