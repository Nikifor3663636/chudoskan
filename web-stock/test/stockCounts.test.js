// Галочка «Показувати кількість співробітникам».
import assert from 'node:assert/strict';
import test from 'node:test';
import { auditTitle } from '../src/admin.js';
import { stockCountsQuestion, stockCountsState, storePricesQuestion, storePricesVisibleState } from '../src/stockCounts.js';

test('стан галочки з відповіді stock_counts_setting', () => {
  assert.equal(stockCountsState([{ visible: false, changed_at: '2026-11-30T12:00:00Z' }]).visible, false);
  assert.match(stockCountsState([{ visible: false }]).text, /лише «є» \/ «немає»/);
  assert.equal(stockCountsState([{ visible: true }]).visible, true);
});

test('немає прав чи міграції — картку не показуємо', () => {
  assert.equal(stockCountsState([]), null);
  assert.equal(stockCountsState(null), null);
  assert.equal(stockCountsState([{}]), null);
});

test('питання й назва в журналі дій', () => {
  assert.match(stockCountsQuestion(true), /Показувати/);
  assert.match(stockCountsQuestion(false), /Сховати/);
  assert.equal(auditTitle('stock.counts'), 'Кількість у залишках для співробітників');
});

test('галочка «Показувати ціну магазину»: стан і питання', () => {
  assert.equal(storePricesVisibleState([{ visible: true }]).visible, true);
  assert.match(storePricesVisibleState([{ visible: true }]).text, /ціну в магазині/);
  assert.equal(storePricesVisibleState([{ visible: false }]).visible, false);
  assert.match(storePricesVisibleState({ visible: false }).text, /лише ціну інтернет-магазину/);
  assert.equal(storePricesVisibleState([]), null);
  assert.equal(storePricesVisibleState(null), null);
  assert.match(storePricesQuestion(true), /Показувати ціну магазину/);
  assert.match(storePricesQuestion(false), /Сховати ціну магазину/);
  assert.equal(auditTitle('stock.storePrices'), 'Ціна магазину для співробітників');
});
