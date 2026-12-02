// Картка співробітника, запити пароля, журнал і «Огляд» у вебадмінці.
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import {
  adminQuery, AUDIT_TITLES, auditTitle, canViewSection, defaultPerms, detailsText, enrichRows, JOB_TITLES, navCount,
  PERMISSIONS, permissionRows, permissionValue, resetErrorText, STAFF_LOG, stockStale,
} from '../src/admin.js';

const recorder = () => {
  const calls = [];
  const client = {};
  for (const method of ['from', 'select', 'ilike', 'or', 'eq', 'order', 'range']) {
    client[method] = (...args) => { calls.push([method, ...args]); return client; };
  }
  return { calls, client };
};

test('типові права посад збігаються з app.default_perms у міграції', () => {
  const sql = readFileSync(new URL('../../supabase/migrations/20261129170000_staff_permissions.sql', import.meta.url), 'utf8');
  const start = sql.indexOf('create function app.default_perms');
  const body = sql.slice(start, sql.indexOf('end', sql.indexOf('else', start)));
  const list = text => [...text.matchAll(/'([a-z_]+)'/g)].map(match => match[1]).sort();
  const branch = (from, to) => list(body.slice(body.indexOf(from) + from.length, to ? body.indexOf(to) : undefined));
  assert.deepEqual([...defaultPerms('manager')].sort(), branch("when 'manager' then", "when 'senior'"));
  assert.deepEqual([...defaultPerms('senior')].sort(), branch("when 'senior'  then", "when 'cashier'"));
  assert.deepEqual([...defaultPerms('cashier')].sort(), branch("when 'cashier' then", 'else'));
  assert.deepEqual([...defaultPerms('')].sort(), branch('else'));
  assert.deepEqual([...defaultPerms('seller')], [...defaultPerms('')]);
  // Усі права з check-обмеження таблиці мають підпис.
  const check = sql.indexOf('perm in (');
  assert.deepEqual(PERMISSIONS.map(([perm]) => perm).sort(), list(sql.slice(check, sql.indexOf('))', check))));
});

test('посади — ті самі коди, що в check-обмеженні users.job_title', () => {
  assert.deepEqual(Object.keys(JOB_TITLES).sort(), ['cashier', 'manager', 'seller', 'senior']);
});

test('права картки: типові за посадою, окремі позначки помічені', () => {
  const rows = permissionRows('seller', [{ perm: 'print_batch', allowed: true }, { perm: 'cart', allowed: false }, { perm: 'scan', allowed: true }]);
  const by = Object.fromEntries(rows.map(row => [row.perm, row]));
  assert.equal(by.print_batch.allowed, true);
  assert.equal(by.print_batch.custom, true);
  assert.equal(by.cart.allowed, false);
  assert.equal(by.cart.custom, true);
  assert.equal(by.scan.custom, false, 'позначка, що збігається з посадою, — не «окремо»');
  assert.equal(by.stock_network.allowed, false);
  assert.equal(rows.length, PERMISSIONS.length);
});

test('збіг із посадою знімає позначку (null), інакше — явне значення', () => {
  assert.equal(permissionValue('seller', 'scan', true), null);
  assert.equal(permissionValue('seller', 'scan', false), false);
  assert.equal(permissionValue('seller', 'print_batch', true), true);
  assert.equal(permissionValue('manager', 'print_batch', true), null);
});

test('журнал: людські назви дій і подробиці', () => {
  assert.equal(auditTitle('approve'), 'Підтверджено анкету');
  assert.equal(auditTitle('staff.permission'), 'Змінено право');
  assert.equal(auditTitle('somethingNew'), 'somethingNew');
  for (const code of Object.values(STAFF_LOG)) assert.ok(AUDIT_TITLES[code], `є назва для ${code}`);
  assert.equal(detailsText({ text: 'Касир' }), 'Касир');
  assert.equal(detailsText({ perm: 'print_batch', allowed: true }), 'Пакетний друк цінників: дозволено');
  assert.equal(detailsText({ perm: 'cart', allowed: null }), 'Кошик покупця: як у посади');
  assert.equal(detailsText({ leadership: true, audit_access: null }), 'Керівництво: так');
  assert.equal(detailsText(null), '');
  assert.equal(detailsText({ a: 1 }), '{"a":1}');
});

test('помилки reset-password — як у застосунку', () => {
  assert.match(resetErrorText(404, 'no_employee'), /немає/);
  assert.equal(resetErrorText(409, 'closed'), 'Запит уже закрито.');
  assert.equal(resetErrorText(403, 'forbidden'), 'Немає прав скинути цей пароль.');
  assert.match(resetErrorText(502, 'db'), /502/);
});

test('запити пароля бачать адмін магазину й мережі; лічильник — акцентом', () => {
  assert.equal(canViewSection('passwords', { shopAdmin: true }), true);
  assert.ok(!canViewSection('passwords', { canImport: true }));
  assert.equal(canViewSection('overview', { superAdmin: true }), true);
  assert.ok(!canViewSection('overview', { canImport: true }));
  assert.deepEqual(navCount('passwords', { passwords: 3 }), { text: '3', attention: true });
});

test('запити пароля: за замовчуванням — нові; фільтр магазину адміна мережі', () => {
  const { calls, client } = recorder();
  adminQuery(client, 'passwords', '', 0, '', 'odesa_1');
  assert.deepEqual(calls.filter(([method]) => method === 'eq'), [['eq', 'status', 'new'], ['eq', 'shop_id', 'odesa_1']]);
  assert.deepEqual(calls.find(([method]) => method === 'order'), ['order', 'created_at', { ascending: false }]);
  const done = recorder();
  adminQuery(done.client, 'passwords', '', 0, 'done');
  assert.deepEqual(done.calls.filter(([method]) => method === 'eq'), [['eq', 'status', 'done']]);
});

test('фільтр магазину лише там, де є shopField; посада й shop_id — у вибірці співробітників', () => {
  const staff = recorder();
  adminQuery(staff.client, 'staff', '', 0, '', 'kyiv_2');
  const select = staff.calls.find(([method]) => method === 'select')[1];
  assert.match(select, /job_title/);
  assert.match(select, /shop_id/);
  assert.deepEqual(staff.calls.filter(([method]) => method === 'eq'), [['eq', 'super_admin', false], ['eq', 'shop_id', 'kyiv_2']]);
  const products = recorder();
  adminQuery(products.client, 'products', '', 0, '', 'kyiv_2');
  assert.equal(products.calls.some(([method]) => method === 'eq'), false);
});

const fakeClient = tables => ({
  from: table => {
    const query = {
      filters: [],
      select() { return query; },
      in(field, values) { query.filters.push([field, values]); return query; },
      then(resolve, reject) {
        const rows = (tables[table] ?? []).filter(row => query.filters.every(([field, values]) => values.includes(row[field])));
        return Promise.resolve({ data: rows, error: null }).then(resolve, reject);
      },
    };
    return query;
  },
});

test('журнал: імена авторів і співробітників, назва магазину', async () => {
  const client = fakeClient({
    users: [{ uid: 'a', name: 'Олена' }, { uid: 'b', name: 'Денис' }],
    shops: [{ id: 's1', address: 'ЧО 22 Одеса · ТРЦ Gagarin Plaza' }],
  });
  const [row] = await enrichRows(client, 'audit', [{ by_uid: 'a', target: 'b', shop_id: 's1', action: 'approve' }]);
  assert.equal(row.who, 'Олена');
  assert.equal(row.whom, 'Денис');
  assert.equal(row.shop, 'ЧО 22 Одеса');
});

test('запит пароля: співробітник — лише з тим самим номером і магазином', async () => {
  const client = fakeClient({
    users: [{ uid: 'u1', name: 'Іра', phone: '+380961234567', shop_id: 's1' }, { uid: 'u2', name: 'Чужа', phone: '+380960000000', shop_id: 's2' }],
    shops: [{ id: 's1', address: 'ЧО 1' }],
  });
  const rows = await enrichRows(client, 'passwords', [
    { id: 'r1', phone: '+380961234567', shop_id: 's1' },
    { id: 'r2', phone: '+380960000000', shop_id: 's1' },
  ]);
  assert.deepEqual([rows[0].who, rows[0].uid, rows[0].shop], ['Іра', 'u1', 'ЧО 1']);
  assert.deepEqual([rows[1].who, rows[1].uid], ['Немає в цьому магазині', null]);
});

test('застарілі залишки — від 2 днів', () => {
  const now = Date.parse('2026-11-30T12:00:00Z');
  assert.equal(stockStale('2026-11-30T08:00:00Z', now), null);
  assert.equal(stockStale('2026-11-27T08:00:00Z', now), 3);
  assert.equal(stockStale(null, now), null);
});

test('ПІБ: пробіли прибираються, порожнє й задовге — ні', async () => {
  const { cleanStaffName, staffNameError, detailsText, auditTitle } = await import('../src/admin.js');
  assert.equal(cleanStaffName('  Петренко   Ольга\tІванівна '), 'Петренко Ольга Іванівна');
  assert.equal(staffNameError('Петренко Ольга'), '');
  assert.match(staffNameError('  '), /прізвище/);
  assert.match(staffNameError('я'.repeat(201)), /до 200/);
  assert.equal(auditTitle('staff.name'), 'Змінено ПІБ');
  assert.equal(detailsText({ from: 'Оля', to: 'Петренко Ольга' }), '«Оля» → «Петренко Ольга»');
});

test('картка: останній вхід з iPhone / вебу', async () => {
  const { lastAppLogin } = await import('../src/admin.js');
  const { securityTitle } = await import('../src/security.js');
  const rows = [
    { action: 'session.allowed', at: '2026-12-02T10:00:00Z' },
    { action: 'session.app', at: '2026-12-02T09:00:00Z', ip: '203.0.113.7', device: 'iPhone · iOS 18.1 · Safari' },
    { action: 'session.app', at: '2026-12-01T09:00:00Z' },
  ];
  assert.equal(lastAppLogin(rows).ip, '203.0.113.7');
  assert.equal(lastAppLogin([]), null);
  assert.equal(lastAppLogin(null), null);
  assert.equal(securityTitle('session.app'), 'Вхід з iPhone / вебу');
});
