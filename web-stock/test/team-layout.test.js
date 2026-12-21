// Розкладка звіту для керівництва: усі поля на екрані, період / магазин / людина легко обираються.
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';

const html = readFileSync(new URL('../team.html', import.meta.url), 'utf8');
const page = readFileSync(new URL('../src/teamPage.js', import.meta.url), 'utf8');
const phone = html.slice(html.indexOf('@media (max-width: 700px)'));

test('таблиця вміщується у вікно і не ховає колонки за внутрішнім скролом', () => {
  assert.match(html, /table\.staff \{[^}]*table-layout: fixed;/);
  assert.match(html, /\.table-wrap \{ overflow: visible; \}/);
  assert.doesNotMatch(html, /\.table-wrap \{ overflow: auto; max-height:/);
  assert.match(html, /td\.shop, td\.device \{[^}]*white-space: normal;/);
  assert.doesNotMatch(html, /td\.device \{[^}]*text-overflow: ellipsis/);
  assert.match(page, /<th scope="col">IP<\/th><th scope="col">Телефон<\/th>/);
  assert.match(page, /Пристроїв \/ IP/);
  assert.match(page, /Остання активність/);
  assert.doesNotMatch(page, /visitTimes\(row, now, 6\)/);
});

test('фільтри лишаються під рукою, ім’я і Вийти видно в шапці', () => {
  assert.match(html, /\.controls \{[^}]*position: sticky;/);
  assert.match(html, /\.top \{ position: sticky;/);
  assert.doesNotMatch(phone, /\.who \{ display: none; \}/);
  assert.match(phone, /\.who \{ display: inline; \}/);
  assert.match(page, /class="muted who"/);
  assert.match(page, />Вийти</);
});

test('на телефоні чіпи періоду переносяться, фільтри на всю ширину, людина — картка', () => {
  assert.match(html, /\.chips \{ display: flex; gap: 6px; flex-wrap: wrap; \}/);
  assert.match(html, /\.chips button \{ min-height: var\(--tap\);/);
  assert.match(phone, /\.filters \{ flex-direction: column; align-items: stretch; \}/);
  assert.match(phone, /\.filter-actions \{ flex-direction: column; \}/);
  assert.match(phone, /\.staff-table \{ display: none; \}/);
  assert.match(phone, /\.people \{ display: grid;/);
  assert.match(page, /class="person-card \$\{/);
  assert.match(page, /Останній захід/);
  assert.match(page, /Пристроїв \/ IP/);
  assert.match(page, /placeholder="Ім’я, магазин, IP або пристрій"/);
  assert.match(page, /<span>Пошук<\/span>/);
  assert.match(page, /<span>Магазин<\/span>/);
  assert.match(page, /<span>Посада<\/span>/);
});

test('картка людини на телефоні — повна сторінка з Закрити і переходами', () => {
  assert.match(page, /Закрити/);
  assert.match(page, /href="#person-visits">Заходи</);
  assert.match(page, /href="#person-log-title">Журнал дій</);
  assert.match(phone, /\.panel \{ left: 0; width: 100vw;/);
  assert.match(phone, /\.panel header\.person-stick \{ position: sticky;/);
  assert.match(html, /scroll-margin-top: var\(--person-stick-h/);
  assert.match(phone, /#close \{ min-height: var\(--tap\); min-width: 96px;/);
  assert.match(phone, /\.visit-table, \.log-table \{ display: none; \}/);
  assert.match(phone, /\.stack \{ display: block; \}/);
  assert.match(page, /class="stack visit-stack"/);
  assert.match(page, /class="stack log-stack"/);
  assert.match(page, /<td class="device">/);
  assert.match(html, /\.visit-table col\.c-visit-device \{ width: 48%; \}/);
  assert.match(html, /\.visit-table td\.device \{[^}]*white-space: normal;/);
});

test('посада — поруч з ім’ям у таблиці, картці на телефоні й картці людини', () => {
  assert.match(page, /esc\(jobLabel\(row\)\)/);
  assert.match(page, /<td><div class="who-cell">\$\{avatar\(row\)\}<span class="two">\$\{nameWithJob\(row\)\}/);
  assert.match(page, /class="person-card-head">\$\{avatar\(row\)\}<span class="two">\$\{nameWithJob\(row\)\}/);
  assert.match(page, /<header class="person-stick">\$\{avatar\(row\)\}<div class="two">\$\{nameWithJob\(row, 'h2', ' id="person-title"'\)\}/);
  assert.match(html, /\.name-job \{[^}]*flex-wrap: wrap;/);
  assert.match(html, /\.name-job > \* \{[^}]*overflow-wrap: anywhere;/);
});

test('свій період не лишає заголовок від попередніх дат', () => {
  assert.match(page, /periodHeading\(state\.range, \{ customPending: state\.customPending \}\)/);
  assert.match(page, /applyCustom\(false\)/);
  assert.match(page, /id="apply">Показати</);
  assert.match(page, /Оберіть дати «з» і «по»/);
});
