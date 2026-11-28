// ЧудоСкан у браузері без мережі: файли застосунку й фото товарів зберігаються в кеші браузера.
// Файли застосунку — спершу мережа (завжди свіжа версія), без мережі — з кешу.
// Фото товарів — спершу кеш (не змінюються), щоб товар було видно без інтернету.
// Запити до сайту (POST GraphQL), Supabase і входу не кешуємо — їх зберігає сам застосунок.

const SHELL = "chudoskan-shell-v1";
const IMAGES = "chudoskan-images-v1";
const IMAGE_LIMIT = 400;
const NETWORK_TIMEOUT_MS = 6000;
const SHELL_FILES = ["./", "index.html", "chudoscan.js", "manifest.webmanifest", "apple-touch-icon.png", "scanner.js", "core-loader.js"];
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

async function networkFirst(request) {
  const cache = await caches.open(SHELL);
  try {
    const response = await Promise.race([
      fetch(request),
      new Promise((_, reject) => setTimeout(() => reject(new Error("timeout")), NETWORK_TIMEOUT_MS)),
    ]);
    if (response.ok) cache.put(request, response.clone());
    return response;
  } catch (e) {
    const cached = await cache.match(request, { ignoreSearch: request.mode === "navigate" })
      || (request.mode === "navigate" ? await cache.match("index.html") : undefined);
    if (cached) return cached;
    throw e;
  }
}

async function cacheFirst(request) {
  const cache = await caches.open(IMAGES);
  const cached = await cache.match(request);
  if (cached) return cached;
  const response = await fetch(request);
  if (response.ok) {
    await cache.put(request, response.clone());
    const keys = await cache.keys();
    for (const old of keys.slice(0, Math.max(0, keys.length - IMAGE_LIMIT))) await cache.delete(old);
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

  // Сторінка надсилає файли, завантажені ще до появи service worker (wasm, шрифти), — кладемо їх у кеш.
  self.addEventListener("message", (event) => {
    const urls = event.data && event.data.type === "cache" ? event.data.urls : null;
    if (!Array.isArray(urls)) return;
    event.waitUntil(caches.open(SHELL).then((c) => Promise.allSettled(
      urls.filter((u) => route(u, "GET", self.location.origin) === "shell").map((u) => c.match(u).then((hit) => hit || c.add(u))),
    )));
  });

  self.addEventListener("fetch", (event) => {
    const kind = route(event.request.url, event.request.method, self.location.origin);
    if (kind === "shell") event.respondWith(networkFirst(event.request));
    else if (kind === "image") event.respondWith(cacheFirst(event.request));
  });
}

if (typeof module !== "undefined") module.exports = { route, SHELL_FILES };
