import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import { canViewSection } from '../src/admin.js';
import { lineCodes, linesPreview, orderMoney, orderOpen, orderPaid, ordersArgs, orderStatus, orderStore, orderTime, orderUnits } from '../src/orders.js';

test('«Замовлення» бачить лише адмін мережі', () => {
  assert.equal(canViewSection('orders', { superAdmin: true, canImport: true }), true);
  for (const account of [
    { jobTitle: 'seller', shopId: 's1' }, { jobTitle: 'cashier', shopId: 's1' }, { jobTitle: 'manager', shopId: 's1' },
    { shopAdmin: true, shopId: 's1' }, { canImport: true }, { leadership: true, auditAccess: true, jobTitle: 'senior' },
  ]) assert.ok(!canViewSection('orders', account), JSON.stringify(account));
});

test('екран і картка замовлення перевіряють права', () => {
  const main = readFileSync(new URL('../src/main.js', import.meta.url), 'utf8');
  assert.match(main, /async function ordersView\(changes = \{\}\) \{\n\s+if \(!me \|\| !sb \|\| !canViewSection\('orders', me\)\) return;/);
  assert.match(main, /function openOrderCard\(order\) \{\n\s+if \(!order \|\| !me \|\| !canViewSection\('orders', me\)\) return;/);
  assert.match(main, /kind === 'orders'\) ordersView\(\)/);
});

test('фільтри й сторінки для admin_store_orders', () => {
  assert.deepEqual(ordersArgs(), { p_shop: null, p_status: null, p_search: null, p_offset: 0, p_limit: 30 });
  assert.deepEqual(ordersArgs({ shop: 's1', status: 'closed', search: ' 100 ', page: 3 }, 30),
    { p_shop: 's1', p_status: 'closed', p_search: '100', p_offset: 60, p_limit: 30 });
  assert.equal(ordersArgs({ status: 'other' }).p_status, null);
});

test('магазин, стан, сума й час замовлення', () => {
  assert.equal(orderStore({ store: 'ЧО 62 Одеса', store_code: '62' }), 'ЧО 62 Одеса');
  assert.equal(orderStore({ store: '', store_code: '62' }), 'ЧО 62');
  assert.equal(orderOpen({ closed_at: null }), true);
  assert.equal(orderStatus({ closed_at: '2026-12-29T12:00:00Z' }), 'Закрите');
  assert.equal(orderStatus({ closed_at: null }), 'Відкрите');
  assert.equal(orderMoney(null), '');
  assert.match(orderMoney(245200), /2\s?452,00/);
  assert.equal(orderPaid(null), '');
  assert.equal(orderPaid(false), 'Не оплачено');
  assert.equal(orderTime('2026-12-29T11:38:06Z'), '29.12.2026, 13:38');
  assert.equal(orderTime(null), '—');
});

test('товари замовлення', () => {
  const order = { lines: [{ code: 'B1', article: 'A1', barcode: '', name: 'Гра', qty: 2 }, { code: 'B2', name: 'Лялька', qty: 1 }] };
  assert.equal(orderUnits(order), 3);
  assert.equal(linesPreview(order), 'Гра і ще 1');
  assert.equal(lineCodes(order.lines[0]), 'B1 · арт. A1');
  assert.equal(linesPreview({}), '');
  assert.equal(orderUnits({ lines: null }), 0);
});
