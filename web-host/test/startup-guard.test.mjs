// node --test web-host/test/startup-guard.test.mjs — пояснення замість білого екрана.
import { test } from "node:test";
import assert from "node:assert/strict";
import { createRequire } from "node:module";
import { readFileSync } from "node:fs";

const require = createRequire(import.meta.url);
const { iosVersion, needsIosUpdate, fatal, explain, staleCopy, compatibilityUrl } = require("../../shared/src/wasmJsMain/resources/startup-guard.js");
const ios = (v) => `Mozilla/5.0 (iPhone; CPU iPhone OS ${v} like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Mobile/15E148 Safari/604.1`;

test("після невдалого старту WebAssembly один раз перемикаємо збірку", () => {
  const page = "https://chudoskan.pages.dev/?source=telegram#home";
  const fallback = "https://chudoskan.pages.dev/?source=telegram&compat=js#home";
  assert.equal(compatibilityUrl(page, true), fallback);
  assert.equal(compatibilityUrl(fallback, true), null);
  assert.equal(compatibilityUrl(page, false), null);
  assert.equal(compatibilityUrl("https://chudoskan.pages.dev/?debug", true), null);
});

test("версія iOS з userAgent", () => {
  assert.deepEqual(iosVersion(ios("17_5_1")), [17, 5]);
  assert.deepEqual(iosVersion(ios("26_1")), [26, 1]);
  assert.equal(iosVersion("Mozilla/5.0 (Windows NT 10.0) Chrome/130"), null);
});

test("iOS старіша за 18.2 — пояснюємо запасну версію", () => {
  assert.equal(needsIosUpdate(ios("17_5")), true);
  assert.equal(needsIosUpdate(ios("18_1")), true);
  assert.equal(needsIosUpdate(ios("18_2")), false);
  assert.equal(needsIosUpdate(ios("26_0")), false);
  assert.equal(needsIosUpdate("Mozilla/5.0 (Linux; Android 14) Chrome/130"), false);
  assert.match(explain(ios("17_5"), "x").join("\n"), /запасна версія[\s\S]*iOS 17\.5/);
  assert.match(explain(ios("26_0"), "x").join("\n"), /Очистити й перезапустити/);
});

test("після старту — лише смертельні помилки", () => {
  assert.equal(fatal(new WebAssembly.RuntimeError("unreachable")), true);
  assert.equal(fatal(new RangeError("Out of memory")), true);
  assert.equal(fatal(new Error("Failed to fetch")), false);
  assert.equal(fatal(null, "TypeError: Load failed"), false);
});

test("стара копія в кеші (wasm попередньої версії) — не просимо оновити iOS, а очистити кеш", () => {
  const msg = "ЧудоСкан не запустився: Failed to execute 'compile' on 'WebAssembly': HTTP status code is not ok";
  assert.equal(staleCopy(msg), true);
  assert.equal(staleCopy("ЧудоСкан не запустився: Load failed"), false);
  const text = explain(ios("16_0"), msg).join("\n");
  assert.doesNotMatch(text, /18\.2/);
  assert.match(text, /стара копія/);
});
test("вбудований браузер застосунку (Viber, Telegram…) — просимо відкрити в Safari", () => {
  const { inAppBrowser } = require("../../shared/src/wasmJsMain/resources/startup-guard.js");
  const wk = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_3 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Mobile/15E148";
  assert.equal(inAppBrowser(ios("18_3")), false);
  assert.equal(inAppBrowser(wk), true);
  assert.equal(inAppBrowser(wk, true), false); // встановлено на екран «Додому»
  assert.equal(inAppBrowser(ios("18_3") + " Viber/24.1"), true);
  assert.equal(inAppBrowser("Mozilla/5.0 (Linux; Android 14) Chrome/130 Mobile Safari/537.36"), false);
  assert.match(explain(wk, "x").join("\n"), /Safari/);
  assert.doesNotMatch(explain(wk, "x", true).join("\n"), /не в Safari/);
});

test("збої мережі в перші секунди — не «не відкрився»", () => {
  const { harmless } = require("../../shared/src/wasmJsMain/resources/startup-guard.js");
  assert.equal(harmless("TypeError: Failed to fetch"), true);
  assert.equal(harmless("Load failed"), true);
  assert.equal(harmless("Script error."), true);
  assert.equal(harmless("TypeError: Cannot read properties of undefined"), false);
});

test("картинки й сторонні скрипти (вбудований браузер Telegram) — не «ЧудоСкан не запустився»", () => {
  const { foreign } = require("../../shared/src/wasmJsMain/resources/startup-guard.js");
  const origin = "https://chudoskan.pages.dev";
  assert.equal(foreign("IMG", "", origin), true);
  assert.equal(foreign("LINK", "", origin), true);
  assert.equal(foreign(undefined, "user-script:3", origin), true);
  assert.equal(foreign(undefined, "https://telegram.org/js/x.js", origin), true);
  assert.equal(foreign(undefined, "https://chudoskan.pages.dev.evil.example/x.js", origin), true);
  assert.equal(foreign(undefined, origin + "/originJsChudoscan.js", origin), false);
  assert.equal(foreign(undefined, "", origin), false);
});

test("не смертельна помилка до старту — спершу чекаємо, чи застосунок стартує", () => {
  const { START_GRACE_MS } = require("../../shared/src/wasmJsMain/resources/startup-guard.js");
  assert.ok(START_GRACE_MS >= 5000 && START_GRACE_MS < 60000);
  const src = readFileSync(new URL("../../shared/src/wasmJsMain/resources/startup-guard.js", import.meta.url), "utf8");
  assert.match(src, /if \(!now && !started\(\)\)/);
});

test("полотно Compose шукаємо й у shadow root (інакше втрату WebGL не помітити)", () => {
  const { appCanvases } = require("../../shared/src/wasmJsMain/resources/startup-guard.js");
  const node = (canvases = [], children = [], shadowRoot = null) => ({
    shadowRoot,
    querySelectorAll: (sel) => (sel === "canvas" ? canvases : children),
  });
  const canvas = { tag: "canvas" };
  const host = node([], [], node([canvas]));
  const app = node([], [host]);
  assert.deepEqual(appCanvases({ getElementById: () => app }), [canvas]);
  assert.deepEqual(appCanvases({ getElementById: () => null }), []);
});
