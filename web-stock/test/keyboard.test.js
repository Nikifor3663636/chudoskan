// Клавіатура iPhone з першого дотику (shared/src/wasmJsMain/resources/keyboard.js).
import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import vm from "node:vm";

const code = readFileSync(new URL("../../shared/src/wasmJsMain/resources/keyboard.js", import.meta.url), "utf8");

/** Сторінка-заглушка: #app зсунутий на виріз (top 47), фокус і дотики записуються. */
function page(userAgent) {
  const listeners = {};
  const focused = [];
  const app = { shadowRoot: { activeElement: null }, getBoundingClientRect: () => ({ left: 0, top: 47 }) };
  const document = {
    activeElement: null,
    getElementById: (id) => (id === "app" ? app : null),
    createElement: () => {
      const el = { style: {}, setAttribute() {}, value: "", focus() { focused.push(el); document.activeElement = el; }, blur() { document.activeElement = null; } };
      return el;
    },
    body: { appendChild() {} },
    addEventListener: (type, fn) => { listeners[type] = fn; },
  };
  const ctx = { navigator: { userAgent, platform: "iPhone", maxTouchPoints: 5 }, document, setTimeout: () => 0, clearTimeout() {} };
  ctx.globalThis = ctx;
  vm.runInNewContext(code, ctx);
  const touch = (x, y) => listeners.touchend && listeners.touchend({ changedTouches: [{ clientX: x, clientY: y }] });
  return { ctx, app, focused, touch, listeners };
}

const IPHONE = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_2 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.2 Mobile/15E148 Safari/604.1";

test("дотик по полю на iPhone одразу ставить фокус (клавіатура відкривається)", () => {
  const p = page(IPHONE);
  p.ctx.chudoKeyboard.targets.set(1, [20, 100, 300, 24]); // поле: x 20…320, y 100…124 відносно #app
  p.touch(50, 147 + 10); // 147 = 100 + 47 (виріз)
  assert.equal(p.focused.length, 1);
});

test("дотик повз поле нічого не робить", () => {
  const p = page(IPHONE);
  p.ctx.chudoKeyboard.targets.set(1, [20, 100, 300, 24]);
  p.touch(50, 400);
  assert.equal(p.focused.length, 0);
});

test("поле вже редагується — не заважаємо Compose", () => {
  const p = page(IPHONE);
  p.ctx.chudoKeyboard.targets.set(1, [20, 100, 300, 24]);
  p.app.shadowRoot.activeElement = { tagName: "TEXTAREA" };
  p.touch(50, 157);
  assert.equal(p.focused.length, 0);
});

test("Android — обхід вимкнено", () => {
  const p = page("Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36");
  p.ctx.navigator.platform = "Linux";
  assert.equal(p.listeners.touchend, undefined);
  assert.equal(p.ctx.chudoKeyboard.ios, false);
});
