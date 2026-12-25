import assert from 'node:assert/strict';
import test from 'node:test';
import { clampPage, pageCount, pageNumbers, pageOf, pagerHtml } from '../src/pager.js';

test('номери сторінок: перша, остання й сусідні з поточною видно завжди', () => {
  assert.deepEqual(pageNumbers(1, 3), [1, 2, 3]);
  assert.deepEqual(pageNumbers(1, 733), [1, 2, 3, 4, 5, 0, 733]);
  assert.deepEqual(pageNumbers(5, 733), [1, 0, 4, 5, 6, 0, 733]);
  assert.deepEqual(pageNumbers(733, 733), [1, 0, 729, 730, 731, 732, 733]);
  for (let pages = 1; pages < 30; pages++) {
    for (let page = 1; page <= pages; page++) {
      const list = pageNumbers(page, pages);
      const real = list.filter(Boolean);
      assert.ok(real.includes(1) && real.includes(pages) && real.includes(page), `${page}/${pages}`);
      assert.deepEqual(real, [...new Set(real)].sort((a, b) => a - b), `${page}/${pages}`);
    }
  }
});

test('рядки сторінки; список скоротився — остання наявна', () => {
  const rows = Array.from({ length: 65 }, (_, i) => i);
  assert.deepEqual(pageOf(rows, 3), { page: 3, start: 60, rows: [60, 61, 62, 63, 64] });
  assert.equal(pageOf(rows.slice(0, 31), 3).page, 2);
  assert.deepEqual(pageOf([], 4), { page: 1, start: 0, rows: [] });
  assert.equal(pageCount(60, 30), 2);
  assert.equal(clampPage('abc', 5), 1);
  assert.equal(clampPage('99', 5), 5);
});

test('розмітка: одна сторінка — без вибору; поле номера — коли сторінок багато', () => {
  assert.equal(pagerHtml(1, 30), '');
  const short = pagerHtml(1, 65);
  assert.match(short, /1–30 з 65/);
  assert.match(short, /data-page="0" disabled>Назад/);
  assert.match(short, /data-page="1" aria-label="Сторінка 1" aria-current="page"/);
  assert.doesNotMatch(short, /<input/);
  assert.match(pagerHtml(3, 65), /data-page="4" disabled>Далі/);
  assert.match(pagerHtml(2, 21966), /max="733" value="2"/);
});
