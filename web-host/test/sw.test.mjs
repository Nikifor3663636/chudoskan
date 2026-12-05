// node --test web-host/test/sw.test.mjs — як service worker бере файли застосунку.
import { test } from "node:test";
import assert from "node:assert/strict";
import { createRequire } from "node:module";

const require = createRequire(import.meta.url);
const { strategy, route, isGlue, wasmRefs, commitGlue, buildOf, adoptBuild } = require("../../shared/src/wasmJsMain/resources/sw.js");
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
});

test("решта файлів — з кешу з оновленням у фоні", () => {
  assert.equal(strategy(`${host}/manifest.webmanifest`, "no-cors"), "swr");
  assert.equal(strategy(`${host}/apple-touch-icon.png`, "no-cors"), "swr");
});

test("Supabase і POST не кешуємо", () => {
  assert.equal(route("https://x.supabase.co/rest/v1/rpc/stock_offline_page", "POST", host), "pass");
  assert.equal(route("https://x.supabase.co/rest/v1/stores", "GET", host), "pass");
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
