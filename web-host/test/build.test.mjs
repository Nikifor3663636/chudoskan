// node --test web-host/test/build.test.mjs — запасна JavaScript-версія (iPhone) має бути стиснута й ES2015.
import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";

const read = (p) => readFileSync(new URL("../../" + p, import.meta.url), "utf8");

test("збірка сайту стискає originJsChudoscan.js (esbuild) і перевіряє розмір", () => {
  const yml = read(".github/workflows/pages.yml");
  assert.match(yml, /esbuild@[\d.]+ site\/app\/originJsChudoscan\.js --minify --target=es2015/);
  assert.match(yml, /stat -c %s site\/app\/originJsChudoscan\.js\)" -lt 12000000/);
  // Стискаємо після прибирання .map і до копіювання на хостинг — у тому самому кроці «Site».
  assert.ok(yml.indexOf("rm -f site/app/*.map") < yml.indexOf("esbuild@"));
});

test("хеші файлів рахуються останніми: після них файли збірки вже не змінюються", () => {
  const yml = read(".github/workflows/pages.yml");
  const at = yml.indexOf("node web-host/preload.mjs site/app");
  assert.ok(at > yml.indexOf("esbuild@") && at > yml.indexOf("zxing-cpp-3.1.9.wasm"));
  const after = yml.slice(at).split("\n").slice(1).filter((l) => /site\/app\//.test(l) && !/site\/app\/index\.html/.test(l));
  assert.deepEqual(after.map((l) => l.trim()), ["cp -r site/app/. web-host/public/"]);
});

test("Kotlin/JS збирається в ES2015", () => {
  const gradle = read("shared/build.gradle.kts");
  const js = gradle.slice(gradle.indexOf("    js {"), gradle.indexOf("binaries.executable()", gradle.indexOf("    js {")));
  assert.match(js, /target\.set\("es2015"\)/);
});
