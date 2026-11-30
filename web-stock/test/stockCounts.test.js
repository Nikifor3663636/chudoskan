// Галочка «Показувати кількість співробітникам».
import assert from 'node:assert/strict';
import test from 'node:test';
import { auditTitle } from '../src/admin.js';
import { stockCountsQuestion, stockCountsState } from '../src/stockCounts.js';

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
