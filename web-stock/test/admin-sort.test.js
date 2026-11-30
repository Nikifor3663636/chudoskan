// Сортування таблиць і перевід співробітника.
import assert from 'node:assert/strict';
import test from 'node:test';
import { adminQuery, adminSections, formatPhone, nextSort, phoneDigits, sortable, transferPatch } from '../src/admin.js';

const recorder = () => {
  const calls = [];
  const client = {};
  for (const method of ['from', 'select', 'ilike', 'or', 'eq', 'order', 'range']) client[method] = (...args) => { calls.push([method, ...args]); return client; };
  return { calls, client };
};

test('сортування — лише за справжніми колонками, спершу вибрана, далі звичний порядок', () => {
  assert.equal(sortable(adminSections.staff, 'name'), true);
  assert.equal(sortable(adminSections.staff, 'seen'), false, 'обчислена колонка');
  assert.equal(sortable(adminSections.products, 'q'), false, 'jsonb');
  assert.equal(sortable(adminSections.staff, 'nope'), false);
  const { calls, client } = recorder();
  adminQuery(client, 'staff', '', 0, '', '', { key: 'name', desc: true });
  assert.deepEqual(calls.filter(([method]) => method === 'order'), [['order', 'name', { ascending: false, nullsFirst: false }], ['order', 'uid', { ascending: true }]]);
  const bad = recorder();
  adminQuery(bad.client, 'products', '', 0, '', '', { key: 'q', desc: false });
  assert.deepEqual(bad.calls.filter(([method]) => method === 'order'), [['order', 'barcode', { ascending: true }]]);
});

test('клік по заголовку: ↑, ↓, як було', () => {
  assert.deepEqual(nextSort(null, 'name'), { key: 'name', desc: false });
  assert.deepEqual(nextSort({ key: 'name', desc: false }, 'name'), { key: 'name', desc: true });
  assert.equal(nextSort({ key: 'name', desc: true }, 'name'), null);
  assert.deepEqual(nextSort({ key: 'name', desc: true }, 'shop'), { key: 'shop', desc: false });
});

test('перевід: новий магазин, без прав адміна старого', () => {
  const patch = transferPatch({ id: 's2', address: 'ЧО 5 Київ', region: 'Київ' }, 'me');
  assert.deepEqual({ ...patch, changed_at: 'x' }, { shop_id: 's2', shop: 'ЧО 5 Київ', region: 'Київ', admin: false, approved_by: 'me', changed_at: 'x' });
});

test('номер для входу: вставлений у будь-якому вигляді, показ із пробілами', () => {
  assert.equal(phoneDigits('+380 96 123-45-67'), '961234567');
  assert.equal(phoneDigits('0961234567'), '961234567');
  assert.equal(phoneDigits('96 123 45 67 89'), '961234567');
  assert.equal(formatPhone('961234567'), '96 123 45 67');
  assert.equal(formatPhone('9612'), '96 12');
  assert.equal(formatPhone(''), '');
});
