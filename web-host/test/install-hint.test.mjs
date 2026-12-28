// node --test web-host/test/install-hint.test.mjs — меню «Встановіть ЧудоСкан» на iPhone.
import { test } from "node:test";
import assert from "node:assert/strict";
import { createRequire } from "node:module";
import { readFileSync } from "node:fs";

const require = createRequire(import.meta.url);
const { installMode, installSteps, iosMajor, safariUrl } = require("../../shared/src/wasmJsMain/resources/install-hint.js");
const safari = (v) => `Mozilla/5.0 (iPhone; CPU iPhone OS ${v} like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Mobile/15E148 Safari/604.1`;
const chrome = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_1 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) CriOS/131.0 Mobile/15E148 Safari/604.1";
const instagram = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_1 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Mobile/15E148 Instagram 350.0";
const webview = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_1 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Mobile/15E148";
const android = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36";

test("з іконки на «Додому» і не на iPhone — меню немає", () => {
  assert.equal(installMode(safari("18_1"), true), "app");
  assert.equal(installMode(android, false), "app");
});

test("Safari й інші браузери iPhone — можна встановити", () => {
  assert.equal(installMode(safari("18_1"), false), "browser");
  assert.equal(installMode(chrome, false), "browser");
  // iPad з iPadOS 13+ видає себе за Mac.
  assert.equal(installMode("Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 Version/18.0 Safari/605.1.15", false, "MacIntel", 5), "browser");
});

test("вбудований браузер месенджера — спершу відкрити в Safari", () => {
  assert.equal(installMode(instagram, false), "inapp");
  assert.equal(installMode(webview, false), "inapp");
  assert.match(installSteps("inapp", instagram).map((s) => s.text).join(" "), /Відкрити в Safari/);
});

test("кроки: «Поділитися» → «На екран „Додому“» → «Додати»; на iOS 26 — через «⋯»", () => {
  assert.equal(iosMajor(safari("26_1")), 26);
  const old = installSteps("browser", safari("18_1")).map((s) => s.text);
  assert.match(old[0], /Поділитися/);
  assert.doesNotMatch(old[0], /⋯/);
  assert.match(old[1], /На екран „Додому“/);
  assert.match(old[2], /Додати/);
  assert.match(installSteps("browser", safari("26_1"))[0].text, /«⋯».*Поділитися/);
  assert.match(installSteps("browser", chrome)[0].text, /рядку адреси/);
});

test("Safari 26+ пише застиглу «OS 18_7» — версію iOS беремо з Version/", () => {
  const frozen = (v) => `Mozilla/5.0 (iPhone; CPU iPhone OS 18_7 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/${v} Mobile/15E148 Safari/604.1`;
  assert.equal(iosMajor(frozen("27.0")), 27);
  assert.equal(iosMajor(frozen("26.2")), 26);
  assert.equal(iosMajor(frozen("18.7")), 18);
  assert.match(installSteps("browser", frozen("27.0"))[0].text, /«⋯».*Поділитися/);
  assert.match(installSteps("browser", frozen("18.7"))[0].text, /панелі внизу/);
});

test("вбудований браузер: ЧудоСкан працює й тут, Safari — лише щоб встановити", () => {
  const src = readFileSync(new URL("../../shared/src/wasmJsMain/resources/install-hint.js", import.meta.url), "utf8");
  assert.match(src, /ЧудоСкан працює й тут/);
  assert.match(src, /Продовжити тут/);
  assert.doesNotMatch(src, /звідси ЧудоСкан не встановити/);
  const html = readFileSync(new URL("../../shared/src/wasmJsMain/resources/index.html", import.meta.url), "utf8");
  assert.match(html, /#install \.sheet \{[^}]*max-height:[^}]*overflow-y: auto/);
});

test("меню показується один раз — позначка ставиться, щойно показано; файл у кеші й на сторінці", () => {
  const src = readFileSync(new URL("../../shared/src/wasmJsMain/resources/install-hint.js", import.meta.url), "utf8");
  assert.match(src, /localStorage\.getItem\("chudo_install_seen"\)/);
  assert.match(src, /localStorage\.setItem\("chudo_install_seen", "1"\)/);
  const html = readFileSync(new URL("../../shared/src/wasmJsMain/resources/index.html", import.meta.url), "utf8");
  assert.match(html, /<script src="install-hint\.js"/);
  assert.doesNotMatch(html, /a2hs/);
  const sw = readFileSync(new URL("../../shared/src/wasmJsMain/resources/sw.js", import.meta.url), "utf8");
  assert.match(sw, /"install-hint\.js"/);
});

test("з Telegram/Viber — кнопка, що одразу відкриває Safari (x-safari-https, iOS 17+)", () => {
  const telegram = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_6 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Mobile/15E148 Telegram-iOS/12.0";
  assert.equal(installMode(telegram, false), "inapp");
  assert.equal(safariUrl("https://chudoskan.pages.dev/?a=1", telegram), "x-safari-https://chudoskan.pages.dev/?a=1");
  assert.equal(safariUrl("https://chudoskan.pages.dev/", safari("16_7")), null);
  assert.equal(safariUrl("https://chudoskan.pages.dev/", android), null);
  assert.equal(safariUrl("file:///x", telegram), null);
});
