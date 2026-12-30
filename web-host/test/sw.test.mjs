// node --test web-host/test/sw.test.mjs — як service worker бере файли застосунку.
import { test } from "node:test";
import assert from "node:assert/strict";
import { createRequire } from "node:module";
import { contentHash, fileHashes, injectFiles } from "../preload.mjs";

const require = createRequire(import.meta.url);
const { strategy, route, isGlue, wasmRefs, commitGlue, buildOf, filesOf, adoptBuild, prepareNext, staleWhileRevalidate, page } =
  require("../../shared/src/wasmJsMain/resources/sw.js");
const host = "https://chudoskan.pages.dev";

test("код застосунку без хешу — одразу з кешу, нова версія докачується у фоні (запуск не чекає мережі)", () => {
  for (const f of ["chudoscan.js", "scanner.js", "keyboard.js", "core-loader.js", "chudo_core.wasm"]) {
    assert.equal(strategy(`${host}/${f}`, "no-cors"), "swr", f);
  }
});

test("сторінка — спершу мережа; wasm з хешем і бібліотеки з версією — лише кеш", () => {
  assert.equal(strategy(`${host}/`, "navigate"), "page");
  assert.equal(strategy(`${host}/dc8bd3edc57ce2b9bcf0.wasm`, "no-cors"), "immutable");
  assert.equal(strategy("https://cdn.jsdelivr.net/npm/zxing@0.21.3/umd/index.min.js", "no-cors"), "immutable");
  for (const f of ["zxing-0.21.3.js", "zxing-cpp-3.1.9.js", "zxing-cpp-3.1.9.wasm"]) assert.equal(strategy(`${host}/${f}`, "no-cors"), "immutable", f);
});

test("решта файлів — з кешу з оновленням у фоні", () => {
  assert.equal(strategy(`${host}/manifest.webmanifest`, "no-cors"), "swr");
  assert.equal(strategy(`${host}/apple-touch-icon.png`, "no-cors"), "swr");
});

test("Supabase і POST не кешуємо", () => {
  assert.equal(route("https://x.supabase.co/rest/v1/rpc/stock_offline_page", "POST", host), "pass");
  assert.equal(route("https://x.supabase.co/rest/v1/stores", "GET", host), "pass");
});

test("посередник на тому ж адресі: фото — у кеш фото, дані сайту — завжди з мережі", () => {
  const proxy = `${host}/proxy/chudo-ostriv.com.ua`;
  assert.equal(route(`${proxy}/media/catalog/product/b/o/boc354839_1.jpg`, "GET", host), "image");
  assert.equal(route(`${proxy}/ua/multiwarehouse/ajax/shops?product=1`, "GET", host), "pass");
  assert.equal(route(`${proxy}/ua/`, "GET", host), "pass");
});

/** Кеш і мережа в пам'яті — як Cache API і fetch у service worker. */
function fakeCache(entries = {}) {
  const map = new Map(Object.entries(entries).map(([u, body]) => [u, body]));
  return {
    map,
    async match(req) { const u = typeof req === "string" ? req : req.url; return map.has(u) ? new Response(map.get(u)) : undefined; },
    async put(req, res) { map.set(typeof req === "string" ? req : req.url, await res.text()); },
    async keys() { return [...map.keys()].map((url) => ({ url })); },
    async delete(req) { return map.delete(req.url ?? req); },
  };
}

test("код застосунку — у кеш лише разом зі своїми wasm; старі wasm прибираємо", async () => {
  const app = `${host}/app/`;
  const cache = fakeCache({
    [`${app}originWasmChudoscan.js`]: "load('aaaaaaaaaaaaaaaaaaaa.wasm')",
    [`${app}aaaaaaaaaaaaaaaaaaaa.wasm`]: "old",
    [`${app}chudo_core.wasm`]: "core",
  });
  const fetched = [];
  globalThis.fetch = async (u) => { fetched.push(u); return new Response("new-wasm"); };
  const ok = await commitGlue(cache, { url: `${app}originWasmChudoscan.js` }, new Response("load('bbbbbbbbbbbbbbbbbbbb.wasm')"));
  assert.equal(ok, true);
  assert.deepEqual(fetched, [`${app}bbbbbbbbbbbbbbbbbbbb.wasm`]);
  assert.equal(cache.map.get(`${app}originWasmChudoscan.js`), "load('bbbbbbbbbbbbbbbbbbbb.wasm')");
  assert.equal(cache.map.has(`${app}bbbbbbbbbbbbbbbbbbbb.wasm`), true);
  assert.equal(cache.map.has(`${app}aaaaaaaaaaaaaaaaaaaa.wasm`), false, "старий wasm прибрано");
  assert.equal(cache.map.has(`${app}chudo_core.wasm`), true, "без хешу — не чіпаємо");
});

test("wasm нової версії не завантажився — старий код лишається в кеші", async () => {
  const app = `${host}/app/`;
  const cache = fakeCache({ [`${app}originJsChudoscan.js`]: "aaaaaaaaaaaaaaaaaaaa.wasm", [`${app}aaaaaaaaaaaaaaaaaaaa.wasm`]: "old" });
  globalThis.fetch = async () => new Response("", { status: 404 });
  assert.equal(await commitGlue(cache, { url: `${app}originJsChudoscan.js` }, new Response("bbbbbbbbbbbbbbbbbbbb.wasm")), false);
  assert.equal(cache.map.get(`${app}originJsChudoscan.js`), "aaaaaaaaaaaaaaaaaaaa.wasm");
  assert.equal(cache.map.has(`${app}aaaaaaaaaaaaaaaaaaaa.wasm`), true);
});

test("код застосунку зі збірки й назви wasm у ньому", () => {
  assert.equal(isGlue(`${host}/app/originWasmChudoscan.js`), true);
  assert.equal(isGlue(`${host}/app/originJsChudoscan.js`), true);
  assert.equal(isGlue(`${host}/app/chudoscan.js`), false);
  assert.deepEqual(wasmRefs('a("5477cc7e3705e6c5dc4b.wasm");b("bccfa839aa4b38489c76.wasm");c("5477cc7e3705e6c5dc4b.wasm")'),
    ["5477cc7e3705e6c5dc4b.wasm", "bccfa839aa4b38489c76.wasm"]);
});
test("збірка з index.html: лише справжній хеш коміту, заглушка — ні", () => {
  assert.equal(buildOf('<meta name="chudo-build" content="b634d7ee12">'), "b634d7ee12");
  assert.equal(buildOf('<meta name="chudo-build" content="__BUILD__">'), null);
  assert.equal(buildOf("<html></html>"), null);
});

test("нова збірка: старий код із кешу прибирається одразу, wasm з хешем і шрифти лишаються", async () => {
  const app = `${host}/app/`;
  const cache = fakeCache({
    "__chudo_build__": "aaaaaaa",
    [`${app}originWasmChudoscan.js`]: "old glue",
    [`${app}chudoscan.js`]: "old",
    [`${app}startup-guard.js`]: "old",
    [`${app}bbbbbbbbbbbbbbbbbbbb.wasm`]: "wasm",
    [`${app}composeResources/ua.chudo.shared.res/font/ibm_plex_sans_400.ttf`]: "font",
  });
  assert.equal(await adoptBuild(cache, '<meta name="chudo-build" content="ccccccc">'), true);
  assert.deepEqual([...cache.map.keys()].sort(), [
    `${app}bbbbbbbbbbbbbbbbbbbb.wasm`,
    `${app}composeResources/ua.chudo.shared.res/font/ibm_plex_sans_400.ttf`,
    "__chudo_build__",
  ].sort());
  assert.equal(cache.map.get("__chudo_build__"), "ccccccc");
  // Та сама збірка вдруге — кеш не чіпаємо.
  cache.map.set(`${app}chudoscan.js`, "new");
  assert.equal(await adoptBuild(cache, '<meta name="chudo-build" content="ccccccc">'), false);
  assert.equal(cache.map.get(`${app}chudoscan.js`), "new");
  // Сторінка без збірки (локальна) — нічого не прибираємо.
  assert.equal(await adoptBuild(cache, "<html></html>"), false);
  assert.equal(cache.map.get(`${app}chudoscan.js`), "new");
});

/** Сховище кешів у пам'яті й «сайт», з якого service worker бере файли; [log] — що завантажувалось. */
function fakeSite(files) {
  const stores = new Map();
  const abs = (u) => new URL(typeof u === "string" ? u : u.url, base).href;
  const open = (name) => {
    if (!stores.has(name)) stores.set(name, new Map());
    const map = stores.get(name);
    return {
      map,
      async match(req) { const u = abs(req); return map.has(u) ? new Response(map.get(u)) : undefined; },
      async put(req, res) { map.set(abs(req), await res.text()); },
      async add(req) { map.set(abs(req), await (await fetch(abs(req))).text()); },
      async keys() { return [...map.keys()].map((url) => ({ url })); },
      async delete(req) { return map.delete(abs(req)); },
    };
  };
  const log = [];
  globalThis.caches = { open: async (n) => open(n), has: async (n) => stores.has(n), delete: async (n) => stores.delete(n) };
  globalThis.fetch = async (u) => {
    const name = abs(u).slice(base.length);
    log.push(name);
    return name in files ? new Response(files[name]) : new Response("", { status: 404 });
  };
  return { files, log, stores, shell: () => open(SHELL), text: (name) => open(SHELL).map.get(base + name) };
}

const base = `${host}/app/`;
const { SHELL } = require("../../shared/src/wasmJsMain/resources/sw.js");
/** Сторінка збірки [build] зі списком хешів, як її робить web-host/preload.mjs. */
function release(build, files) {
  const html = injectFiles('<meta name="chudo-build" content="' + build + '"><script type="application/json" id="chudo-files">{}</script>',
    fileHashes(Object.keys(files), (f) => files[f]));
  return { "": html, ...files };
}
/** Запит файлу запуску через service worker; чекаємо й запис у кеш. */
async function ask(name) {
  const waits = [];
  const response = await staleWhileRevalidate({ request: { url: base + name }, waitUntil: (p) => waits.push(p) });
  const text = await response.text();
  await Promise.all(waits);
  return text;
}

test("список файлів збірки: лише справжній, порожній чи зламаний — як без списку", () => {
  assert.deepEqual(filesOf(release("aaaaaaa", { "a.js": "1" })[""]), { "a.js": contentHash("1") });
  assert.equal(filesOf('<script type="application/json" id="chudo-files">{}</script>'), null);
  assert.equal(filesOf('<script type="application/json" id="chudo-files">{оборвано</script>'), null);
  assert.equal(filesOf("<html></html>"), null);
});

test("звірений файл — лише з кешу: повторний запуск не звертається до мережі", async () => {
  const site = fakeSite(release("aaaaaaa", { "app.js": "v1", "icon.xml": "<i/>" }));
  await adoptBuild(site.shell(), site.files[""], base);
  assert.equal(await ask("app.js"), "v1");
  assert.deepEqual(site.log, ["app.js"]);
  site.log.length = 0;
  assert.equal(await ask("app.js"), "v1");
  assert.deepEqual(site.log, [], "другий раз — без мережі");
});

test("файл із мережі не збігся зі списком (сайт саме оновлюється) — наступного разу перевіряємо знову", async () => {
  const site = fakeSite(release("aaaaaaa", { "app.js": "v2" }));
  await adoptBuild(site.shell(), site.files[""], base);
  site.files["app.js"] = "v1"; // сервер ще віддає попередній файл
  await ask("app.js");
  site.files["app.js"] = "v2";
  await ask("app.js");
  assert.equal(site.log.length, 2);
  site.log.length = 0;
  assert.equal(await ask("app.js"), "v2");
  assert.deepEqual(site.log, []);
});

test("нова збірка: завантажується лише те, що змінилося", async () => {
  const site = fakeSite(release("aaaaaaa", { "app.js": "v1", "core.wasm": "core", "icon.xml": "<i/>", "font.ttf": "f1" }));
  await adoptBuild(site.shell(), site.files[""], base);
  for (const f of ["app.js", "core.wasm", "icon.xml", "font.ttf"]) await ask(f);
  Object.assign(site.files, release("bbbbbbb", { "app.js": "v2", "core.wasm": "core", "icon.xml": "<i/>", "font.ttf": "f2" }));
  site.log.length = 0;
  assert.equal(await adoptBuild(site.shell(), site.files[""], base), true);
  assert.equal(await ask("app.js"), "v2", "новий код — з першого ж запуску");
  assert.equal(await ask("font.ttf"), "f2");
  assert.equal(await ask("core.wasm"), "core");
  assert.equal(await ask("icon.xml"), "<i/>");
  assert.deepEqual(site.log, ["app.js", "font.ttf"]);
});

test("нову збірку підготовлено заздалегідь: перший запуск — новий код і жодного завантаження", async () => {
  const [old, fresh] = ["aaaaaaaaaaaaaaaaaaaa.wasm", "bbbbbbbbbbbbbbbbbbbb.wasm"];
  const site = fakeSite({ ...release("aaaaaaa", { "originWasmChudoscan.js": `load("${old}")`, "core.wasm": "core" }), [old]: "wasm1" });
  const cache = site.shell();
  await adoptBuild(cache, site.files[""], base);
  await ask("originWasmChudoscan.js");
  await ask("core.wasm");
  assert.equal(await prepareNext(base), false, "нової збірки немає — нічого не робимо");

  Object.assign(site.files, release("bbbbbbb", { "originWasmChudoscan.js": `load("${fresh}")`, "core.wasm": "core" }), { [fresh]: "wasm2" });
  site.log.length = 0;
  assert.equal(await prepareNext(base), true);
  assert.deepEqual(site.log, ["", "originWasmChudoscan.js", fresh], "лише змінене; core.wasm той самий");
  assert.equal(site.text("originWasmChudoscan.js"), `load("${old}")`, "відкритий застосунок працює на старій збірці");
  site.log.length = 0;
  await prepareNext(base);
  assert.deepEqual(site.log, [""], "готове вдруге не завантажуємо");

  site.log.length = 0;
  const waits = [];
  await page({ url: base, mode: "navigate" }, { waitUntil: (p) => waits.push(p) });
  await Promise.all(waits);
  assert.equal(await ask("originWasmChudoscan.js"), `load("${fresh}")`);
  assert.equal(site.text(fresh), "wasm2");
  assert.equal(site.text(old), undefined, "wasm попередньої збірки прибрано");
  assert.deepEqual(site.log, [""], "з мережі — лише сторінка");
  assert.equal(site.stores.has("chudoskan-next-v1"), false);
});

test("підготовлений файл застарів (вийшла ще одна збірка) — беремо справжній", async () => {
  const site = fakeSite(release("aaaaaaa", { "app.js": "v1" }));
  await adoptBuild(site.shell(), site.files[""], base);
  await ask("app.js");
  Object.assign(site.files, release("bbbbbbb", { "app.js": "v2" }));
  await prepareNext(base);
  Object.assign(site.files, release("ccccccc", { "app.js": "v3" }));
  await adoptBuild(site.shell(), site.files[""], base);
  assert.equal(await ask("app.js"), "v3");
});

test("збережена сторінка — завжди тієї ж збірки, що й файли: запуск без мережі не змішує версій", async () => {
  const site = fakeSite(release("aaaaaaa", { "app.js": "v1" }));
  const cache = site.shell();
  await cache.put(base, new Response("стара"));
  await cache.put(`${base}index.html`, new Response("стара"));
  await adoptBuild(cache, site.files[""], base);
  assert.equal(site.text(""), site.files[""]);
  assert.equal(site.text("index.html"), site.files[""]);
});
