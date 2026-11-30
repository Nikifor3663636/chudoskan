import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';

const html = readFileSync(new URL('../index.html', import.meta.url), 'utf8');
const m3 = html.slice(html.indexOf('/* ---------- Material Design 3'), html.indexOf('</style>'));

test('палітра лишається фірмовою: помаранчевий #FF7500, білий і графіт', () => {
  assert.match(html, /--accent: #FF7500;/);
  assert.match(html, /--card: #FFFFFF;/);
  assert.match(html, /--text: #15171C;/);
  assert.ok(m3.length > 0, 'є шар Material Design 3');
  assert.doesNotMatch(m3, /--accent:|--card:|--text:|--bg:/, 'шар M3 не перевизначає кольори');
});

test('форми Material Design 3: кнопки-«пігулки», картки 16 px, верхня панель 64 px, пункти меню 56 px', () => {
  assert.match(m3, /--radius-card: 16px;/);
  assert.match(m3, /button \{ border-radius: var\(--radius-full\); min-height: 40px;/);
  assert.match(m3, /button\.primary \{ border-radius: var\(--radius-full\); min-height: 48px;/);
  assert.match(m3, /\.page-head \{ height: 64px;/);
  assert.match(m3, /\.import-nav button\[data-kind\] \{ min-height: 56px;/);
  assert.match(m3, /input, select, \.phone \{ border-radius: var\(--radius-field\); min-height: 56px;/);
});

test('шрифт Roboto, вбудований IBM Plex Sans прибрано', () => {
  assert.match(html, /fonts\.googleapis\.com\/css2\?family=Roboto/);
  assert.match(html, /font: 16px\/1\.5 Roboto/);
  assert.doesNotMatch(html, /font-family:'IBM Plex Sans'/);
});

test('текст не дрібніший за 13 px у шарі M3 (власник не любить дрібне)', () => {
  const sizes = [...m3.matchAll(/font-size: (\d+)px/g)].map(match => Number(match[1]));
  assert.ok(sizes.length > 10);
  assert.ok(Math.min(...sizes) >= 13, `найменший розмір ${Math.min(...sizes)} px`);
});

test('компоненти M3: перемикач 52×32, діалог з кутом 28 px, налаштування 72 px', () => {
  assert.match(m3, /input\[type="checkbox"\]\[role="switch"\] \{ appearance: none;[^}]*width: 52px; height: 32px;/);
  assert.match(m3, /\[role="switch"\]:checked \{ background: var\(--accent\);/);
  assert.match(m3, /\.m3-dialog \{[^}]*border-radius: 28px;/);
  assert.match(m3, /\.m3-setting \{[^}]*min-height: 72px;/);
});
