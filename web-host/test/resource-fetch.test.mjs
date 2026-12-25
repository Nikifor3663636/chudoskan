// node --test web-host/test/resource-fetch.test.mjs — шрифти й іконки: зіпсований кеш і зависле читання не дають квадратиків.
import { test } from "node:test";
import assert from "node:assert/strict";
import { createRequire } from "node:module";
import { readFileSync, readdirSync } from "node:fs";

const require = createRequire(import.meta.url);
const res = "../../shared/src/wasmJsMain/resources/";
const { isResource, intact, responseOf, readIntact, RETRY_PARAM, ATTEMPTS, PATIENCE_MS } = require(res + "resource-fetch.js");
const sw = require(res + "sw.js");
const root = new URL("../../shared/src/commonMain/composeResources/", import.meta.url);
const bytes = (p) => { const b = readFileSync(new URL(p, root)); return b.buffer.slice(b.byteOffset, b.byteOffset + b.byteLength); };
const url = "https://chudoskan.pages.dev/composeResources/ua.chudo.shared.res/font/ibm_plex_sans_400.ttf";
const font = bytes("font/ibm_plex_sans_400.ttf");

test("усі справжні шрифти й іконки проходять перевірку", () => {
  for (const dir of readdirSync(root).filter((d) => /^(font|drawable)/.test(d)))
    for (const f of readdirSync(new URL(dir + "/", root))) assert.equal(intact("https://x/" + f, bytes(`${dir}/${f}`)), true, f);
});

test("порожній, обірваний файл і HTML замість файлу — зіпсовані", () => {
  const html = new TextEncoder().encode("<!doctype html><html></html>").buffer;
  assert.equal(intact(url, new ArrayBuffer(0)), false);
  assert.equal(intact(url, font.slice(0, font.byteLength - 5000)), false);
  assert.equal(intact(url, html), false);
  assert.equal(intact("https://x/a.xml", html), false);
  assert.equal(intact("https://x/a.xml", new TextEncoder().encode("<vector><path").buffer), false);
});

test("зіпсована копія в кеші — беремо з мережі повз кеш і прибираємо її", async () => {
  const asked = [], forgotten = [];
  const load = async (u) => { asked.push(u); return new Response(u.includes(RETRY_PARAM) ? font : ""); };
  const got = await readIntact(url, load, (u) => forgotten.push(u), 1000);
  assert.equal(got.byteLength, font.byteLength);
  assert.equal(asked.length, 2);
  assert.deepEqual(forgotten, [url]);
  assert.equal(sw.route(asked[1], "GET", "https://chudoskan.pages.dev"), "pass");
});

test("читання зависло — друга спроба, не чекаючи першої", async () => {
  const load = async (u) => u.includes(RETRY_PARAM) ? new Response(font) : { ok: true, arrayBuffer: () => new Promise(() => {}) };
  assert.equal((await readIntact(url, load, () => {}, 20)).byteLength, font.byteLength);
});

test("мережі немає — помилка після всіх спроб, цілий кеш не чіпаємо", async () => {
  let n = 0;
  const forgotten = [];
  await assert.rejects(readIntact(url, async () => { n++; throw new TypeError("offline"); }, (u) => forgotten.push(u), 1000), /Load failed/);
  assert.equal(n, ATTEMPTS);
  assert.deepEqual(forgotten, []);
});

test("blob() не потребує сховища Blob; slice — частина файлу", async () => {
  const blob = await responseOf(font, true).blob();
  assert.equal((await blob.arrayBuffer()).byteLength, font.byteLength);
  assert.equal((await blob.slice(0, 4).arrayBuffer()).byteLength, 4);
});

test("підключено в index.html після попереднього завантаження і є в кеші застосунку", () => {
  const html = readFileSync(new URL(res + "index.html", import.meta.url), "utf8");
  assert.ok(html.indexOf('src="resource-fetch.js"') > html.indexOf("/*PRELOAD*/"));
  assert.ok(html.indexOf('src="resource-fetch.js"') < html.indexOf('src="startup-guard.js"'));
  assert.ok(sw.SHELL_FILES.includes("resource-fetch.js"));
  assert.equal(isResource(url), true);
  assert.equal(isResource("https://chudoskan.pages.dev/chudo_core.wasm"), false);
});

test("мережа повернулась — іконка дозавантажується, а не лишається порожньою", async () => {
  let online = false, n = 0;
  const waits = [];
  const load = async () => { n++; if (!online) throw new TypeError("offline"); return new Response(font); };
  const later = (ms) => { waits.push(ms); online = true; return Promise.resolve(); };
  const got = await readIntact(url, load, () => {}, 1000, 60000, later);
  assert.equal(got.byteLength, font.byteLength);
  assert.equal(waits.length, 1);
  assert.equal(n, ATTEMPTS + 1);
  assert.ok(PATIENCE_MS >= 60000);
});

test("мережі так і немає — паузи ростуть, і зрештою помилка", async () => {
  const waits = [];
  let clock = 0;
  const realNow = Date.now;
  Date.now = () => clock;
  try {
    const later = (ms) => { waits.push(ms); clock += ms; return Promise.resolve(); };
    await assert.rejects(readIntact(url, async () => { throw new TypeError("offline"); }, () => {}, 1000, 20000, later), /Load failed/);
  } finally { Date.now = realNow; }
  assert.deepEqual(waits, [3000, 6000]);
});
