// node --test web-host/test/fonts.test.mjs — кожен символ у текстах застосунку є в шрифтах веб-версії
// (IBM Plex або резервні Noto), інакше в браузері — квадратик.
import { test } from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "../..");
const fontDir = path.join(root, "shared/src/commonMain/composeResources/font");

// Таблиця cmap TrueType (формати 4 і 12) → множина кодів символів.
function cmap(file) {
  const b = fs.readFileSync(file);
  let off = 0;
  for (let i = 0; i < b.readUInt16BE(4); i++) { const r = 12 + i * 16; if (b.toString("latin1", r, r + 4) === "cmap") off = b.readUInt32BE(r + 8); }
  const set = new Set();
  for (let i = 0; i < b.readUInt16BE(off + 2); i++) {
    const so = off + b.readUInt32BE(off + 8 + i * 8);
    const fmt = b.readUInt16BE(so);
    if (fmt === 4) {
      const seg = b.readUInt16BE(so + 6) / 2, ends = so + 14, starts = ends + seg * 2 + 2, deltas = starts + seg * 2, ros = deltas + seg * 2;
      for (let s = 0; s < seg; s++) {
        const e = b.readUInt16BE(ends + s * 2), st = b.readUInt16BE(starts + s * 2), d = b.readInt16BE(deltas + s * 2), ro = b.readUInt16BE(ros + s * 2);
        for (let c = st; c <= e && c !== 0xffff; c++) {
          let g = ro === 0 ? (c + d) & 0xffff : b.readUInt16BE(ros + s * 2 + ro + (c - st) * 2);
          if (ro !== 0 && g) g = (g + d) & 0xffff;
          if (g) set.add(c);
        }
      }
    } else if (fmt === 12) {
      for (let g = 0; g < b.readUInt32BE(so + 12); g++) { const p = so + 16 + g * 12; for (let c = b.readUInt32BE(p); c <= b.readUInt32BE(p + 4); c++) set.add(c); }
    }
  }
  return set;
}

const plex = cmap(path.join(fontDir, "ibm_plex_sans_400.ttf"));
const fallback = ["noto_sans_fallback.ttf", "noto_symbols_fallback.ttf", "noto_math_fallback.ttf"].map((f) => cmap(path.join(fontDir, f)));
const shown = (c) => plex.has(c) || fallback.some((s) => s.has(c));

test("резервні шрифти: літери брендів, гривня, стрілки, знаки, галочки", () => {
  for (const ch of "ŁłŚśŻżĘęĄąČčŠšŽžŘřĚěŮůΩαβπ₴‰†←→↑↓≈≠≤≥∞✓✔✕★☆♥●○■□▲▼◆⌫") assert.ok(shown(ch.codePointAt(0)), "немає «" + ch + "»");
});

test("усі символи в текстах застосунку є в шрифтах веб-версії", () => {
  const bad = [];
  const walk = (d) => {
    for (const f of fs.readdirSync(d)) {
      const p = path.join(d, f);
      if (fs.statSync(p).isDirectory()) walk(p);
      else if (p.endsWith(".kt")) fs.readFileSync(p, "utf8").split("\n").forEach((l, i) => {
        const t = l.trim();
        if (t.startsWith("//") || t.startsWith("*") || t.startsWith("/*")) return;
        for (const m of l.replace(/\/\/.*$/, "").matchAll(/"((?:[^"\\]|\\.)*)"/g)) for (const ch of m[1]) {
          const c = ch.codePointAt(0);
          if (c > 0x7e && c !== 0xfeff && !shown(c)) bad.push(`${path.basename(p)}:${i + 1} «${ch}» U+${c.toString(16)}`);
        }
      });
    }
  };
  walk(path.join(root, "shared/src/commonMain/kotlin"));
  assert.deepEqual(bad, []);
});

test("веб-версія попередньо завантажує резервні шрифти", () => {
  const main = fs.readFileSync(path.join(root, "shared/src/webMain/kotlin/main.kt"), "utf8");
  // Байти шрифту, а не Font(Res.font.…): той у вебі спершу заглушка, і preload реєстрував порожнє місце.
  assert.match(main, /Res\.readBytes\("font\/\$name\.ttf"\)/);
  assert.match(main, /resolver\.preload\(FontFamily\(androidx\.compose\.ui\.text\.platform\.Font\(name, bytes\)\)\)/);
  for (const f of ["noto_sans_fallback", "noto_symbols_fallback", "noto_math_fallback"]) assert.match(main, new RegExp('"' + f + '"'));
});
