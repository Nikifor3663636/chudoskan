// node --test web-host/test/keyboard.test.mjs — справжні поля вводу на iPhone (keyboard.js).
import { test } from "node:test";
import assert from "node:assert/strict";
import { createRequire } from "node:module";
import { readFileSync } from "node:fs";

const require = createRequire(import.meta.url);
const { keepTyped } = require("../../shared/src/wasmJsMain/resources/keyboard.js");
const src = readFileSync(new URL("../../shared/src/wasmJsMain/resources/keyboard.js", import.meta.url), "utf8");

test("запізніле відлуння застосунку не стирає щойно набрані букви", () => {
  // Набрали «4», «42», «422»; застосунок ще відповідає «42».
  assert.equal(keepTyped("422", "42", true, ["4", "42", "422"], 40), true);
  assert.equal(keepTyped("422", "422", true, ["4", "42", "422"], 40), true);
});

test("правка застосунку (очищення, фільтр, маска) потрапляє в поле", () => {
  // ✕ «Очистити» — значення, якого людина не набирала.
  assert.equal(keepTyped("422", "", true, ["4", "42", "422"], 40), false);
  // Маска номера: «671» → «67 1».
  assert.equal(keepTyped("671", "67 1", true, ["6", "67", "671"], 40), false);
});

test("пізніше за пів секунди після набору — це вже дія людини, не відлуння", () => {
  // Набрали «», «1», «12» і видалили до «»… а потім ✕ через 2 с: «» записується.
  assert.equal(keepTyped("12", "", true, ["1", "", "1", "12"], 2000), false);
});

test("поле без фокуса завжди показує значення застосунку", () => {
  assert.equal(keepTyped("422", "42", false, ["4", "42", "422"], 40), false);
});

test("IP принтера — цифрова клавіатура з крапкою; є кнопка «Сховати клавіатуру»", () => {
  assert.match(src, /mode: "decimal"/);
  assert.match(src, /Сховати клавіатуру/);
});

const { copyHit } = require("../../shared/src/wasmJsMain/resources/keyboard.js");

test("копіювання: дотик по кнопці дає її текст, прокрутка й довге натискання — ні", () => {
  const copies = new Map([[1, { text: "42233", r: [16, 300, 120, 44] }]]);
  assert.equal(copyHit(copies, 60, 320, 2, 120), "42233");
  assert.equal(copyHit(copies, 60, 400, 2, 120), null); // повз кнопку
  assert.equal(copyHit(copies, 60, 320, 40, 120), null); // прокручували
  assert.equal(copyHit(copies, 60, 320, 2, 1500), null); // довге натискання
});

test("друк: вікно друку відкривається прямо в дотику (window.print у touchend)", () => {
  assert.match(src, /copyHit\(k\.prints, x, y, moved, held\)\) \{ try \{ window\.print\(\); \}/);
});

test("справжні поля — у шарі над #app, без getBoundingClientRect (курсор не стрибає вгору під клавіатурою)", () => {
  const place = src.slice(src.indexOf("k.nativePlace"), src.indexOf("k.nativeFocus"));
  assert.doesNotMatch(place, /getBoundingClientRect/);
  assert.match(place, /el\.style\.top = \(y - extra\)/);
  assert.match(src, /inputLayer\(\)\.appendChild\(el\)/);
  const html = readFileSync(new URL("../../shared/src/wasmJsMain/resources/index.html", import.meta.url), "utf8");
  assert.match(html, /#chudo-inputs \{ position: fixed; top: env\(safe-area-inset-top\)/);
  assert.match(html, /\.chudo-input \{ position: absolute;/);
});
