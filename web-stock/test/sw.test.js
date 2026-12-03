// Service worker веб-версії ЧудоСкан (shared/src/wasmJsMain/resources/sw.js): що кешуємо для роботи без мережі.
import { test } from "node:test";
import assert from "node:assert/strict";
import { createRequire } from "node:module";

const require = createRequire(import.meta.url);
const { route, strategy, SHELL_FILES } = require("../../shared/src/wasmJsMain/resources/sw.js");
const origin = "https://example.github.io";

test("файли застосунку й бібліотека сканера — кеш застосунку", () => {
  assert.equal(route(`${origin}/app/`, "GET", origin), "shell");
  assert.equal(route(`${origin}/app/chudoscan.js`, "GET", origin), "shell");
  assert.equal(route(`${origin}/app/8f3a.wasm`, "GET", origin), "shell");
  assert.equal(route("https://cdn.jsdelivr.net/npm/@zxing/library@0.21.3/umd/index.min.js", "GET", origin), "shell");
});

test("фото товарів через посередника — кеш фото", () => {
  const proxy = "https://chudoskan-proxy.chudoskan.workers.dev/chudo-ostriv.com.ua";
  assert.equal(route(`${proxy}/media/catalog/product/b/o/boc354839_1.jpg`, "GET", origin), "image");
  assert.equal(route("https://chudo-ostriv.com.ua/media/catalog/product/x.webp", "GET", origin), "image");
});

test("запити до сайту, бази й входу не кешуємо", () => {
  const proxy = "https://chudoskan-proxy.chudoskan.workers.dev/chudo-ostriv.com.ua";
  assert.equal(route(`${proxy}/graphql`, "POST", origin), "pass");
  assert.equal(route(`${proxy}/ua/shops/ajax`, "GET", origin), "pass");
  assert.equal(route("https://wbboztsxzuxfocdqjyzk.supabase.co/rest/v1/stock?select=*", "GET", origin), "pass");
  assert.equal(route("https://securetoken.googleapis.com/v1/token", "POST", origin), "pass");
  assert.equal(route(`${origin}/app/`, "POST", origin), "pass");
  assert.equal(route("не адреса", "GET", origin), "pass");
});

test("основні файли застосунку беремо в кеш одразу при встановленні", () => {
  for (const f of ["index.html", "chudoscan.js", "scanner.js", "core-loader.js"]) assert.ok(SHELL_FILES.includes(f), f);
});

test("сторінка — мережа з обмеженням часу, щоб помітити нову версію", () => {
  assert.equal(strategy(`${origin}/app/`, "navigate"), "page");
  assert.equal(strategy(`${origin}/app/index.html`, "no-cors"), "page");
});

test("wasm із хешем у назві й бібліотека з версією — лише з кешу, без очікування мережі", () => {
  assert.equal(strategy(`${origin}/app/3b1f0a9c2d4e5f60718293a4b5c6d7e8.wasm`, "cors"), "immutable");
  assert.equal(strategy("https://cdn.jsdelivr.net/npm/@zxing/library@0.21.3/umd/index.min.js", "cors"), "immutable");
});

test("код застосунку без хешу в назві — одразу з кешу, нова версія докачується у фоні (запуск не чекає мережі)", () => {
  for (const f of ["chudoscan.js", "chudo_core.wasm", "skiko.wasm", "core-loader.js"]) {
    assert.equal(strategy(`${origin}/app/${f}`, "cors"), "swr", f);
  }
});

test("решта файлів застосунку — одразу з кешу, оновлення у фоні", () => {
  for (const f of ["composeResources/ua.chudo.shared.res/font/ibm_plex_sans_400.ttf", "logo.svg"]) {
    assert.equal(strategy(`${origin}/app/${f}`, "cors"), "swr", f);
  }
});

test("переповнене сховище не ламає відповідь: файл віддаємо, навіть коли кеш не записується", async () => {
  const sw = require("../../shared/src/wasmJsMain/resources/sw.js");
  const fail = () => Promise.reject(new TypeError("Failed writing data to the file system"));
  const brokenCache = { match: async () => undefined, put: fail, keys: async () => [], delete: async () => true };
  const ok = () => ({ ok: true, status: 200, clone() { return this; }, body: "x" });
  const saved = { caches: globalThis.caches, fetch: globalThis.fetch };
  globalThis.fetch = async () => ok();
  try {
    globalThis.caches = { open: async () => brokenCache };
    const req = { url: `${origin}/app/chudoscan.js`, mode: "no-cors" };
    const waits = [];
    assert.equal((await sw.staleWhileRevalidate({ request: req, waitUntil: (p) => waits.push(p) })).status, 200);
    assert.equal((await sw.immutable(req)).status, 200);
    assert.equal((await sw.cacheFirst({ url: "https://chudo-ostriv.com.ua/media/catalog/product/x.jpg" })).status, 200);
    assert.equal((await sw.page({ url: `${origin}/app/`, mode: "navigate" })).status, 200);
    // Сховище взагалі не відкривається — теж працюємо з мережі.
    globalThis.caches = { open: fail };
    assert.equal((await sw.immutable(req)).status, 200);
    assert.equal((await sw.cacheFirst({ url: "https://chudo-ostriv.com.ua/media/catalog/product/x.jpg" })).status, 200);
    await new Promise((r) => setTimeout(r, 10));
  } finally {
    globalThis.caches = saved.caches; globalThis.fetch = saved.fetch;
  }
});
