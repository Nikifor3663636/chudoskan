// node --test web-host/test/update-check.test.mjs — нова версія веб-застосунку одразу, без старої копії в кеші.
import { test } from "node:test";
import assert from "node:assert/strict";
import { createRequire } from "node:module";

const require = createRequire(import.meta.url);
const { decide, parseVersion, shellCaches } = require("../../shared/src/wasmJsMain/resources/update-check.js");

test("та сама версія — нічого не робимо", () => {
  assert.equal(decide("abc", "abc", true), "none");
});

test("на сервері нова версія — чистимо кеш і перезапускаємо", () => {
  assert.equal(decide("old", "new", true), "reload");
  assert.equal(decide("old", "new", false), "reload");
});

test("перший запуск без кешу — лише запам'ятовуємо; з кешем (стара копія) — перезапуск", () => {
  assert.equal(decide(null, "new", false), "remember");
  assert.equal(decide(null, "new", true), "reload");
});

test("без інтернету або без version.json — нічого", () => {
  assert.equal(decide("old", null, true), "none");
});

test("версію беремо лише з правильної відповіді", () => {
  assert.equal(parseVersion({ v: "7d75389abc" }), "7d75389abc");
  assert.equal(parseVersion({ v: "<script>" }), null);
  assert.equal(parseVersion(null), null);
  assert.equal(parseVersion({ v: 5 }), null);
});

test("прибираємо файли застосунку, фото товарів лишаємо", () => {
  assert.deepEqual(shellCaches(["chudoskan-shell-v4", "chudoskan-images-v1", "other"]), ["chudoskan-shell-v4"]);
});
