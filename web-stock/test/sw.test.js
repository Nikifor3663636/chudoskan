// Service worker веб-версії ЧудоСкан (shared/src/wasmJsMain/resources/sw.js): що кешуємо для роботи без мережі.
import { test } from "node:test";
import assert from "node:assert/strict";
import { createRequire } from "node:module";

const require = createRequire(import.meta.url);
const { route, SHELL_FILES } = require("../../shared/src/wasmJsMain/resources/sw.js");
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
