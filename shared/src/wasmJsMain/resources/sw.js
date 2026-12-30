// ЧудоСкан у браузері без мережі й без очікування: файли застосунку й фото товарів — у кеші браузера.
// Сторінка (index.html) — спершу мережа, але не довше 1,5 с: так помічаємо нову версію.
// Файли з хешем (8f3a….wasm) чи версією (zxing-0.21.3.js) у назві — не змінюються: лише з кешу, мережа — один раз.
// Решта файлів: index.html несе список «файл → хеш вмісту» своєї збірки (filesOf). Копія в кеші з тим самим хешем —
// теж лише з кешу; після оновлення сайту завантажуються тільки файли, які справді змінилися (adoptBuild).
// Нову збірку застосунок готує заздалегідь, поки ним користуються (prepareNext), — після оновлення він
// відкривається одразу новим і без очікування. Без списку (локальна збірка) — кеш і оновлення у фоні.
// «Перевірити оновлення» в «Профілі» очищає кеш і бере нову версію одразу.
// Фото товарів — спершу кеш (не змінюються), щоб товар було видно без інтернету.
// Запити до сайту (POST GraphQL), Supabase і входу не кешуємо — їх зберігає сам застосунок.

// v5: перехід на збірку в index.html (buildOf) — у всіх старий код прибирається одразу.
const SHELL = "chudoskan-shell-v5";
const IMAGES = "chudoskan-images-v1";
/** Файли наступної збірки, завантажені заздалегідь (prepareNext). */
const NEXT = "chudoskan-next-v1";
const IMAGE_LIMIT = 2000;
/** Зайві старі фото прибираємо не після кожного нового, а раз на стільки: перелік 2000 фото — теж робота. */
const IMAGE_SWEEP = 50;
const PAGE_TIMEOUT_MS = 1500;
const SHELL_FILES = ["./", "index.html", "chudoscan.js", "bridge.js", "manifest.webmanifest", "apple-touch-icon.png", "scanner.js", "zxing-0.21.3.js", "zxing-cpp-3.1.9.js", "zxing-cpp-3.1.9.wasm", "keyboard.js", "startup-guard.js", "resource-fetch.js", "install-hint.js", "core-loader.js", "chudo_core.wasm"];
const LIBRARY_HOSTS = ["cdn.jsdelivr.net"];
/** Службові записи в кеші застосунку: збірка й {build, files, ok} — хеші її файлів і які копії вже звірено. */
const BUILD_MARK = "__chudo_build__";
const FILES_MARK = "__chudo_files__";

/** Як обробляти запит: "shell" — файли застосунку, "image" — фото товару, "pass" — не чіпати. */
function route(url, method, origin) {
  if (method !== "GET") return "pass";
  let u;
  try { u = new URL(url); } catch { return "pass"; }
  // Повтор повз кеш (resource-fetch.js): копія в кеші зіпсована.
  if (u.searchParams.has("chudo-retry")) return "pass";
  // Посередник сайту на тому ж адресі (/proxy/<хост>/…, Cloudflare Pages) — це фото й дані сайту, а не файли
  // застосунку: фото — у кеш фото (раніше кожне щоразу перевірялось у мережі й зникало після оновлення сайту),
  // дані (наявність у магазинах) — завжди свіжі.
  const proxied = u.origin === origin && u.pathname.startsWith("/proxy/");
  if (u.origin === origin && !proxied) return "shell";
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
  // Webpack Kotlin/Wasm дає wasm-файлам назву з хешу вмісту; бібліотеки — з версією в адресі чи назві (zxing-0.21.3.js).
  if (/\/[0-9a-f]{16,}\.wasm$/i.test(u.pathname) || /@\d+\.\d+\.\d+\/|-\d+\.\d+\.\d+\.(js|wasm)$/.test(u.pathname)) return "immutable";
  // Код застосунку без хешу в назві (chudoscan.js, chudo_core.wasm…) — одразу з кешу: запуск не чекає мережі
  // (раніше — до 3 с на кожен файл). Копію, звірену зі списком збірки, у мережі не перевіряємо зовсім.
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

/** Збірка з index.html (<meta name="chudo-build">; підставляє .github/workflows/pages.yml) або null. */
function buildOf(html) {
  const m = /<meta name="chudo-build" content="([0-9a-f]{7,40})">/i.exec(String(html));
  return m ? m[1] : null;
}

/** Файл, який не змінюється між збірками і лишається в кеші: wasm з хешем, бібліотека з версією, шрифти, фото. */
function keepsAcrossBuilds(url) {
  try { return strategy(url, "") === "immutable" || /\.(ttf|otf|woff2?|png)$/i.test(new URL(url).pathname); } catch { return false; }
}

/** Хеші файлів збірки з index.html ({"chudoscan.js":"…"}; підставляє web-host/preload.mjs) або null. */
function filesOf(html) {
  const m = /<script type="application\/json" id="chudo-files">([\s\S]*?)<\/script>/.exec(String(html));
  try {
    const files = m && JSON.parse(m[1]);
    return files && Object.keys(files).length ? files : null;
  } catch { return null; }
}

/** Адреса каталогу застосунку: від неї рахуємо файли зі списку збірки. */
function appBase() {
  return typeof self !== "undefined" && self.registration ? self.registration.scope : "http://localhost/";
}

/** Той самий список, але за повними адресами. */
function byUrl(files, base) {
  const out = {};
  for (const [name, hash] of Object.entries(files)) out[new URL(name, base).href] = hash;
  return out;
}

/** Хеш вмісту — як у списку збірки: SHA-256, перші 16 шістнадцяткових знаків. */
async function hashOf(response) {
  const sum = new Uint8Array(await crypto.subtle.digest("SHA-256", await response.arrayBuffer()));
  return [...sum.subarray(0, 8)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

const isMark = (url) => url.endsWith(BUILD_MARK) || url.endsWith(FILES_MARK);

/** Сама сторінка застосунку: «…/app/», «…/app/?compat=js», «…/app/index.html». */
function isPage(url, base) {
  const u = new URL(url);
  return [new URL(base).pathname, new URL("index.html", base).pathname].includes(u.pathname);
}

const htmlResponse = (html) => new Response(html, { headers: { "Content-Type": "text/html; charset=utf-8" } });

/** Запис FILES_MARK; у пам'яті — поки працює service worker (його питаємо на кожен файл запуску). */
let remembered = null;

async function loadState(cache) {
  try {
    const saved = await cache.match(FILES_MARK);
    const state = saved && await saved.json();
    if (state && state.files && state.ok) return state;
  } catch {}
  return { build: null, files: {}, ok: {} };
}

function readState(cache) {
  return remembered || (remembered = loadState(cache));
}

/** Зберегти звірене — одним записом на пачку файлів, а не на кожен. */
let saving = null;
function saveState(cache) {
  if (!saving) {
    saving = new Promise((done) => setTimeout(done, 300)).then(async () => {
      saving = null;
      await cache.put(FILES_MARK, new Response(JSON.stringify(await readState(cache))));
    }).catch(() => {});
  }
  return saving;
}

/** Файл щойно ліг у кеш: збігається зі списком збірки — далі віддаємо його без перевірки в мережі. */
async function confirm(cache, url) {
  const want = (await readState(cache)).files[url];
  if (!want) return;
  const saved = await cache.match(url).catch(() => undefined);
  if (!saved || await hashOf(saved) !== want) return;
  const state = await readState(cache);
  if (state.files[url] !== want) return; // тим часом відкрили іншу збірку
  state.ok[url] = want;
  await saveState(cache);
}

/** Під якою адресою лежить у NEXT файл наступної збірки: разом із хешем — він міг змінитися ще раз. */
const nextKey = (url, hash) => `${url}?chudo-hash=${hash}`;

/**
 * Нова сторінка з іншою збіркою — прибираємо з кешу старий код застосунку до того, як сторінка його попросить.
 * Без цього після оновлення сайту перший запуск брав старий код із кешу (а новий — лише з наступного):
 * виправлення доходили до iPhone з запізненням, і людина бачила стару помилку.
 * Сторінка зі списком файлів: лишаємо все, що в новій збірці таке саме (раніше кожне оновлення сайту змушувало
 * iPhone завантажувати застосунок заново), а змінене беремо з підготовленого заздалегідь (prepareNext).
 * Збережена сторінка (для запуску без мережі) — завжди тієї ж збірки, що й файли.
 */
async function adoptBuild(cache, html, base = appBase()) {
  const build = buildOf(html);
  if (!build) return false;
  const files = filesOf(html);
  const known = await cache.match(BUILD_MARK).then((r) => r && r.text()).catch(() => null);
  const old = await loadState(cache);
  if (known === build && (!files || old.build === build)) return false;
  const want = files ? byUrl(files, base) : {};
  const ok = {};
  await Promise.all((await cache.keys()).map(async ({ url }) => {
    if (isMark(url)) return;
    if (isPage(url, base)) return cache.put(url, htmlResponse(html)).catch(() => {});
    const hash = want[url];
    if (hash) {
      if (old.ok[url] === hash || await cache.match(url).then(hashOf).catch(() => null) === hash) { ok[url] = hash; return; }
    } else if (keepsAcrossBuilds(url)) return;
    await cache.delete(url).catch(() => {});
  }));
  if (files) await takePrepared(cache, want, ok).catch(() => {});
  remembered = Promise.resolve({ build, files: want, ok });
  await (files ? cache.put(FILES_MARK, new Response(JSON.stringify({ build, files: want, ok }))) : cache.delete(FILES_MARK)).catch(() => {});
  await cache.put(BUILD_MARK, new Response(build)).catch(() => {});
  return true;
}

/** Перекласти в кеш застосунку підготовлені файли цієї збірки; решта підготовленого вже не потрібна. */
async function takePrepared(cache, want, ok) {
  if (typeof caches === "undefined" || !(await caches.has(NEXT))) return;
  const next = await caches.open(NEXT);
  await Promise.all((await next.keys()).map(async ({ url }) => {
    const [file, hash] = url.split("?chudo-hash=");
    if (hash ? want[file] !== hash || ok[file] : !isHashedWasm(file)) return;
    const prepared = await next.match(url);
    if (!prepared) return;
    await cache.put(file, prepared);
    if (hash) ok[file] = hash;
  }));
  await caches.delete(NEXT);
}

/**
 * Поки застосунком користуються — тихо перевірити, чи вийшла нова збірка, і завантажити з неї лише змінене
 * (по черзі, щоб не заважати роботі). Працює далі стара версія; нова — з наступного запуску, уже з телефона.
 */
async function prepareNext(base = appBase()) {
  const cache = await caches.open(SHELL);
  const page = await fetch(base, { cache: "no-cache" });
  if (!page.ok) return false;
  const html = await page.text();
  const build = buildOf(html);
  const files = filesOf(html);
  const state = await readState(cache);
  if (!build || !files || !state.build || state.build === build) return false;
  const want = byUrl(files, base);
  const next = await caches.open(NEXT);
  const needed = new Set();
  /** Завантажити файл у NEXT під [key], якщо його там ще немає. */
  const prepare = async (url, key, hash) => {
    needed.add(key);
    const have = await next.match(key);
    if (have) return have;
    const response = await fetch(url, { cache: "no-cache" });
    if (!response.ok) return null;
    if (hash && await hashOf(response.clone()) !== hash) return null; // сайт саме оновлюється — спробуємо згодом
    await next.put(key, response);
    return next.match(key);
  };
  for (const { url } of await cache.keys()) {
    const hash = want[url];
    if (!hash || state.ok[url] === hash) continue;
    const response = await prepare(url, nextKey(url, hash), hash);
    if (!response || !isGlue(url)) continue;
    for (const name of wasmRefs(await response.text())) {
      const wasm = new URL(name, url).href;
      if (!(await cache.match(wasm))) await prepare(wasm, wasm);
    }
  }
  for (const { url } of await next.keys()) if (!needed.has(url)) await next.delete(url);
  return true;
}

async function page(request, event) {
  const cache = await openCache(SHELL);
  // Браузер уже почав завантажувати сторінку, поки прокидався service worker (navigationPreload).
  const preloaded = event && event.preloadResponse;
  const fresh = preloaded ? Promise.resolve(preloaded).then((r) => r || fetch(request)) : fetch(request);
  if (!cache) return fresh;
  let response;
  try {
    response = await withTimeout(fresh, PAGE_TIMEOUT_MS);
  } catch (e) {
    fresh.catch(() => {});
    const cached = await cache.match(request, { ignoreSearch: true }).catch(() => undefined)
      || (request.mode === "navigate" ? await cache.match("index.html").catch(() => undefined) || await cache.match("./").catch(() => undefined) : undefined);
    // Повільна мережа: стара сторінка зі старим кодом із кешу — разом, без змішування версій.
    // Нову сторінку не зберігаємо — її візьме наступний запуск, коли мережа встигне.
    if (cached) return cached;
    response = await fresh;
  }
  if (response.ok) {
    // Нова збірка — спершу прибрати старий код із кешу, потім віддати сторінку.
    let html = null;
    try { html = await response.clone().text(); } catch {}
    const changed = html != null && await adoptBuild(cache, html, new URL(".", request.url).href).catch(() => false);
    await remember(cache, request, response);
    // Wasm попередньої збірки (~8 МБ) — прибрати у фоні.
    if (changed && event) event.waitUntil(pruneWasm(cache).catch(() => {}));
  }
  return response;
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
  // Копія звірена зі списком збірки — мережа не потрібна (раніше кожен запуск перевіряв усі файли й наново
  // записував у кеш мегабайти коду — саме тоді, коли телефон зайнятий стартом).
  const state = await readState(cache);
  if (cached && state.ok[request.url]) return cached;
  const glue = isGlue(request.url);
  // Файл зі списку збірки — повз HTTP-кеш браузера: одразу після оновлення сайту там ще лежить попередній.
  const fresh = state.files[request.url] ? fetch(request, { cache: "no-cache" }) : fetch(request);
  // Запис у кеш — у фоні; код застосунку — лише разом зі своїми wasm (commitGlue).
  const saved = fresh.then(async (r) => {
    if (!r.ok) return;
    await (glue ? commitGlue(cache, request, r.clone()) : remember(cache, request, r));
    await confirm(cache, request.url);
  }).catch(() => {});
  event.waitUntil(saved);
  return cached || fresh;
}

/** Код застосунку зі збірки (originWasmChudoscan.js, originJsChudoscan.js): у ньому — назви wasm-файлів з хешем. */
function isGlue(url) {
  try { return /\/origin\w+\.js$/.test(new URL(url).pathname); } catch { return false; }
}

/** Назви wasm-файлів з хешем, на які посилається код застосунку. */
function wasmRefs(text) {
  return [...new Set(String(text).match(/[0-9a-f]{16,}\.wasm/gi) || [])];
}

/** Wasm-файл з хешем у назві (такі не змінюються). */
function isHashedWasm(url) {
  try { return /\/[0-9a-f]{16,}\.wasm$/i.test(new URL(url).pathname); } catch { return false; }
}

/**
 * Нова версія коду застосунку — у кеш лише разом зі своїми wasm. Інакше після оновлення сайту в кеші лишався
 * старий код, а його wasm на сервері вже немає: «Failed to execute 'compile' on 'WebAssembly': HTTP status code is not ok».
 * Після заміни — прибираємо wasm, на які вже не посилається жоден код у кеші (кожна версія — ~15 МБ).
 */
async function commitGlue(cache, request, response) {
  try {
    const text = await response.clone().text();
    for (const name of wasmRefs(text)) {
      const url = new URL(name, request.url).href;
      if (await cache.match(url).catch(() => undefined)) continue;
      const w = await fetch(url);
      if (!w.ok) return false;
      await cache.put(url, w);
    }
    await cache.put(request, response);
    await pruneWasm(cache);
    return true;
  } catch {
    return false;
  }
}

/** Прибрати wasm, на які не посилається жоден код у кеші. Коду в кеші ще немає — нічого не чіпаємо. */
async function pruneWasm(cache) {
  const keys = await cache.keys();
  const glue = keys.filter((k) => isGlue(k.url));
  if (!glue.length) return;
  const used = new Set();
  for (const k of glue) {
    const r = await cache.match(k);
    if (r) for (const name of wasmRefs(await r.text())) used.add(new URL(name, k.url).href);
  }
  for (const k of keys) if (isHashedWasm(k.url) && !used.has(k.url)) await cache.delete(k);
}

let newImages = 0;

async function cacheFirst(request) {
  const cache = await openCache(IMAGES);
  if (!cache) return fetch(request);
  const cached = await cache.match(request).catch(() => undefined);
  if (cached) return cached;
  const response = await fetch(request);
  if (response.ok) {
    // Прибирання старих фото — у фоні, після відповіді: не тримає показ фото.
    remember(cache, request, response).then(async () => {
      if (newImages++ % IMAGE_SWEEP) return;
      const keys = await cache.keys();
      for (const old of keys.slice(0, Math.max(0, keys.length - IMAGE_LIMIT))) await cache.delete(old);
    }).catch(() => {});
  }
  return response;
}

if (typeof self !== "undefined" && typeof self.addEventListener === "function" && typeof caches !== "undefined") {
  self.addEventListener("install", (event) => {
    // Те, що вже є в кеші, не завантажуємо вдруге — і не змішуємо файли різних збірок.
    event.waitUntil(caches.open(SHELL)
      .then((c) => Promise.allSettled(SHELL_FILES.map((f) => c.match(f).then((hit) => hit || c.add(f)))))
      .then(() => self.skipWaiting()));
  });

  self.addEventListener("activate", (event) => {
    event.waitUntil(
      caches.keys()
        .then((keys) => Promise.all(keys.filter((k) => k.startsWith("chudoskan-") && ![SHELL, IMAGES, NEXT].includes(k)).map((k) => caches.delete(k))))
        .then(() => self.registration.navigationPreload && self.registration.navigationPreload.enable().catch(() => {}))
        .then(() => self.clients.claim()),
    );
  });

  let preparing = null;
  self.addEventListener("message", (event) => {
    const data = event.data || {};
    // Сторінка надсилає файли, завантажені ще до появи service worker (wasm, шрифти), — кладемо їх у кеш.
    if (data.type === "cache" && Array.isArray(data.urls)) event.waitUntil(cacheLoaded(data.urls));
    // Застосунок відкрито й нічим не зайнято — підготувати наступну збірку.
    if (data.type === "next" && !preparing) {
      preparing = prepareNext().catch(() => false).then(() => { preparing = null; });
    }
    if (data.type === "next") event.waitUntil(preparing);
  });

  /** Покласти в кеш файли відкритої сторінки; перший запуск — ще й запам'ятати список файлів її збірки. */
  async function cacheLoaded(urls) {
    const cache = await caches.open(SHELL);
    const ours = urls.filter((u) => route(u, "GET", self.location.origin) === "shell");
    await Promise.allSettled(ours.map((u) => cache.match(u).then((hit) => hit || cache.add(u))));
    const shown = await cache.match(ours.find((u) => strategy(u) === "page") || "./", { ignoreSearch: true });
    if (shown) await adoptBuild(cache, await shown.text());
  }

  self.addEventListener("fetch", (event) => {
    const request = event.request;
    const kind = route(request.url, request.method, self.location.origin);
    if (kind === "image") return event.respondWith(cacheFirst(request));
    if (kind !== "shell") return;
    const how = strategy(request.url, request.mode);
    if (how === "page") event.respondWith(page(request, event));
    else if (how === "immutable") event.respondWith(immutable(request));
    else event.respondWith(staleWhileRevalidate(event));
  });
}

if (typeof module !== "undefined") module.exports = { route, strategy, buildOf, filesOf, hashOf, adoptBuild, prepareNext, pruneWasm, confirm, SHELL_NEXT: NEXT, keepsAcrossBuilds, SHELL_FILES, SHELL, remember, page, immutable, staleWhileRevalidate, cacheFirst, isGlue, wasmRefs, commitGlue };
