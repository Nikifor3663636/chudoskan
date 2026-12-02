// node --test web-host/test/sw.test.mjs — як service worker бере файли застосунку.
import { test } from "node:test";
import assert from "node:assert/strict";
import { createRequire } from "node:module";

const require = createRequire(import.meta.url);
const { strategy, route } = require("../../shared/src/wasmJsMain/resources/sw.js");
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
