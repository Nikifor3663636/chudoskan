// node --test web-host/test/glyphs.test.mjs — символи, яких немає в шрифті веб-версії (у браузері — квадратик).
import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";

test("сканер у вебі: галочка «Цінник» — значком, а не символом ✓", () => {
  const src = readFileSync(new URL("../../shared/src/commonMain/kotlin/ua/chudo/shared/ui/ScanHub.kt", import.meta.url), "utf8");
  assert.doesNotMatch(src, /"✓/);
  assert.match(src, /Icons\.Rounded\.Check/);
});
