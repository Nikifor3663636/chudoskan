import assert from 'node:assert/strict';
import test from 'node:test';
import {
  adminQuery, adminSections, AGENT_STALE_MS, canOpenTeamReport, canViewSection, commandMatches, enrichRows, importDrop, navCount, PAGE_SIZE,
  lastSeenText, periodText, printerState, sectionKey, shopLines, shopStats, staffActions, staffPatch, toCsv,
} from '../src/admin.js';

test('admin navigation follows the employee roles', () => {
  const stock = { canImport: true, shopAdmin: false, superAdmin: false };
  const shop = { canImport: false, shopAdmin: true, superAdmin: false };
  const network = { ...stock, superAdmin: true };

  assert.equal(canViewSection('stock', stock), true);
  assert.equal(canViewSection('staff', stock), false);
  assert.equal(canViewSection('staff', shop), true);
  assert.equal(canViewSection('history', shop), false);
  assert.equal(canViewSection('audit', shop), false);
  assert.equal(canViewSection('audit', network), true);
  assert.equal(canViewSection('security', shop), false);
  assert.equal(canViewSection('security', stock), false);
  assert.equal(canViewSection('security', network), true);
  assert.equal(canViewSection('deviceAccess', shop), false);
  assert.equal(canViewSection('deviceAccess', stock), false);
  assert.equal(canViewSection('deviceAccess', network), true);
  assert.equal(canViewSection('team', network), true);
  assert.equal(canViewSection('team', shop), false);
  assert.equal(canViewSection('team', stock), false);
});

test('web admin links to /team/ and leaves the report login alone', async () => {
  const { readFileSync } = await import('node:fs');
  const main = readFileSync(new URL('../src/main.js', import.meta.url), 'utf8');
  const team = readFileSync(new URL('../src/teamPage.js', import.meta.url), 'utf8');
  assert.match(main, /href: '\.\.\/team\/'/);
  assert.match(main, /Звіт для керівництва/);
  assert.match(main, /team_access/);
  assert.match(team, /TEAM_STORAGE_KEY/);
  assert.match(team, /Номер і пароль — ті самі, що в застосунку й адмінці/);
});

test('team report link is shown to people who can open /team/', () => {
  assert.equal(canOpenTeamReport({ superAdmin: true }), true);
  assert.equal(canOpenTeamReport({ leadership: true }), true);
  assert.equal(canOpenTeamReport({ auditAccess: true, jobTitle: 'manager', shopId: '22' }), true);
  assert.equal(canOpenTeamReport({ auditAccess: true, jobTitle: 'senior', shopId: '22' }), true);
  assert.equal(canOpenTeamReport({ shopAdmin: true, jobTitle: 'manager', shopId: '22' }), false);
  assert.equal(canOpenTeamReport({ canImport: true }), false);
  assert.equal(canOpenTeamReport({ teamAccess: 'network' }), true);
  assert.equal(canOpenTeamReport({ teamAccess: 'shop' }), true);
  assert.equal(canOpenTeamReport({ teamAccess: 'none', superAdmin: true }), false);
});

test('admin search uses one whitelisted field, escaped text and stable pagination', () => {
  const calls = [];
  const client = {};
  for (const method of ['from', 'select', 'ilike', 'order', 'range']) {
    client[method] = (...args) => { calls.push([method, ...args]); return client; };
  }
  adminQuery(client, 'printers', '100%_test', PAGE_SIZE);
  assert.deepEqual(calls, [
    ['from', 'printers'],
    ['select', 'name,model,shop_id,kind,transport,id,agent_id,last_seen', { count: 'exact' }],
    ['ilike', 'model', '%100\\%\\_test%'],
    ['order', 'shop_id', { ascending: true }],
    ['order', 'id'],
    ['range', PAGE_SIZE, PAGE_SIZE * 2 - 1],
  ]);
  assert.equal(adminSections.products.columns.at(-1).get({ q: { 21: 3, 31: 7 } }), 10);
});

test('staff search covers name, phone and shop while device filters match a specific status', () => {
  const calls = [];
  const client = {};
  for (const method of ['from', 'select', 'or', 'eq', 'order', 'range']) {
    client[method] = (...args) => { calls.push([method, ...args]); return client; };
  }
  adminQuery(client, 'staff', 'Одеса, ЧО 22', 0, 'pending');
  assert.deepEqual(calls[2], ['or',
    'name.ilike."%Одеса, ЧО 22%",phone.ilike."%Одеса, ЧО 22%",shop.ilike."%Одеса, ЧО 22%"']);
  assert.deepEqual(calls[3], ['eq', 'super_admin', false], 'адмінів мережі в «Співробітники» немає');
  assert.deepEqual(calls[4], ['eq', 'approved', false]);
  calls.length = 0;
  adminQuery(client, 'deviceAccess', '', 0, 'blocked');
  assert.deepEqual(calls[2], ['eq', 'status', 'blocked']);
});

test('sidebar counts highlight pending staff only', () => {
  const counts = { products: 21870, shops: 46, printers: 15, pending: 2 };
  assert.deepEqual(navCount('products', counts), { text: '21 870', attention: false });
  assert.deepEqual(navCount('staff', counts), { text: '2', attention: true });
  assert.equal(navCount('staff', { pending: 0 }), null);
  assert.equal(navCount('audit', counts), null);
});

test('shop splits into number and mall', () => {
  assert.deepEqual(shopLines('ЧО 22 Одеса · ТРЦ Gagarin Plaza'), ['ЧО 22 Одеса', 'ТРЦ Gagarin Plaza']);
  assert.deepEqual(shopLines('ЧО 1 Київ'), ['ЧО 1 Київ', '']);
  assert.deepEqual(shopLines(null), ['', '']);
});

test('csv export quotes separators and keeps cyrillic', () => {
  const columns = [{ label: 'Товар', get: row => row.name }, { label: 'Кількість', get: row => row.q }];
  const csv = toCsv(columns, [{ name: 'Потяг; LEGO "DUPLO"', q: 3 }, { name: 'М’яч', q: null }]);
  assert.equal(csv, '﻿Товар;Кількість\r\n"Потяг; LEGO ""DUPLO""";3\r\nМ’яч;');
});

test('command palette filters sections by name', () => {
  const items = [{ key: 'staff', label: 'Співробітники' }, { key: 'shops', label: 'Магазини' }];
  assert.deepEqual(commandMatches(items, 'маг').map(item => item.key), ['shops']);
  assert.equal(commandMatches(items, '').length, 2);
});

test('virtual columns are not requested from the database', () => {
  const calls = [];
  const client = {};
  for (const method of ['from', 'select', 'order', 'range']) {
    client[method] = (...args) => { calls.push([method, ...args]); return client; };
  }
  adminQuery(client, 'shops', '', 0);
  assert.deepEqual(calls[1], ['select', 'address,code1c,id,region', { count: 'exact' }]);
});

test('printer state: Godex computer online, stale, missing; network printer by last print', () => {
  const now = Date.parse('2026-11-29T10:00:00Z');
  const agentPrinter = { transport: 'agent', agent_id: 'pc1' };
  const beat = at => new Date(now - at).toISOString();
  assert.deepEqual(printerState(agentPrinter, { online: true, last_seen: beat(60_000), queue: 2 }, now),
    { kind: 'online', text: 'Онлайн', queue: 2 });
  assert.equal(printerState(agentPrinter, { online: true, last_seen: beat(AGENT_STALE_MS + 1), queue: 0 }, now).text, 'Офлайн · 3 хв тому');
  assert.equal(printerState(agentPrinter, { online: false, last_seen: beat(5 * 3600_000), queue: 0 }, now).text, 'Офлайн · 5 год тому');
  assert.equal(printerState(agentPrinter, { online: true, last_seen: beat(1000), queue: 0, last_error: 'Немає паперу' }, now).kind, 'error');
  assert.equal(printerState(agentPrinter, undefined, now).text, 'Комп’ютер не підключено');
  assert.equal(printerState({ transport: 'tcp', last_seen: beat(3 * 86400_000) }, undefined, now).text, 'Друкував 3 дн тому');
  assert.equal(printerState({ transport: 'tcp' }, undefined, now).text, '—');
});

test('shop stats count approved staff and printers, city comes from the linked 1C store', () => {
  const rows = shopStats(
    [{ id: 's1', region: 'Одеська' }, { id: 's2', region: 'Київ' }],
    [{ shop_id: 's1', approved: true }, { shop_id: 's1', approved: true }, { shop_id: 's1', approved: false }],
    [{ shop_id: 's2' }],
    [{ shop_id: 's1', city: 'Одеса' }],
  );
  assert.deepEqual(rows.map(row => [row.city, row.staff, row.printers]), [['Одеса', 2, 0], ['Київ', 0, 1]]);
});

test('enrichRows reads extra data only for the current page', async () => {
  const calls = [];
  const tables = {
    users: [{ shop_id: 's1', approved: true }], printers: [], stores: [], shops: [{ id: 's1', address: 'ЧО 22 Одеса · ТРЦ' }],
    agents: [{ uid: 'pc1', online: true, last_seen: new Date().toISOString(), queue: 4 }],
  };
  const client = {
    from(table) {
      const q = {
        select: () => q,
        in: (field, values) => { calls.push([table, field, values]); return Promise.resolve({ data: tables[table], error: null }); },
      };
      return q;
    },
  };
  const shops = await enrichRows(client, 'shops', [{ id: 's1', region: '' }]);
  assert.equal(shops[0].staff, 1);
  assert.deepEqual(calls.map(call => call[0]), ['users', 'printers', 'stores']);
  calls.length = 0;
  const printers = await enrichRows(client, 'printers', [
    { shop_id: 's1', transport: 'agent', agent_id: 'pc1' }, { shop_id: 's1', transport: 'agent', agent_id: 'pc1' }, { shop_id: 's2', transport: 'tcp' }]);
  assert.deepEqual(calls, [['agents', 'uid', ['pc1']], ['shops', 'id', ['s1', 's2']]]);
  const shopColumn = adminSections.printers.columns.find(column => column.key === 'shop_id');
  assert.deepEqual(printers.map(row => shopColumn.get(row)), ['ЧО 22 Одеса', 'ЧО 22 Одеса', 's2']);
  assert.equal(adminSections.printers.columns.find(column => column.key === 'queue').get(printers[0]), 4);
  assert.deepEqual(await enrichRows(client, 'products', [{ a: 1 }]), [{ a: 1 }]);
});

test('import warning only when the new report is at least 30% smaller', () => {
  assert.equal(importDrop([{ rows_total: 8000 }, { rows_total: 21000 }]), 62);
  assert.equal(importDrop([{ rows_total: 20000 }, { rows_total: 21000 }]), null);
  assert.equal(importDrop([{ rows_total: 100 }]), null);
  assert.equal(importDrop([{ rows_total: 5 }, { rows_total: 0 }]), null);
});

test('products chips «Акції» / «Новинки» read active highlights of that kind', () => {
  const calls = [];
  const client = {};
  for (const method of ['from', 'select', 'ilike', 'eq', 'order', 'range']) {
    client[method] = (...args) => { calls.push([method, ...args]); return client; };
  }
  assert.equal(sectionKey('products', 'promo'), 'highlights');
  assert.equal(sectionKey('products', ''), 'products');
  assert.equal(sectionKey('staff', 'new'), 'staff');
  adminQuery(client, 'products', 'крем', 0, 'promo');
  assert.deepEqual(calls, [
    ['from', 'product_highlights'],
    ['select', 'name,article,barcode,promo_price,kind,starts_on,ends_on', { count: 'exact' }],
    ['ilike', 'name', '%крем%'],
    ['eq', 'kind', 'promo'],
    ['order', 'name', { ascending: true }],
    ['order', 'barcode'],
    ['range', 0, PAGE_SIZE - 1],
  ]);
});

test('highlight period text and network quantity from stock', async () => {
  assert.equal(periodText({ starts_on: '2026-12-01', ends_on: '2026-12-31' }), 'від 01.12 до 31.12');
  assert.equal(periodText({ ends_on: '2026-12-31' }), 'до 31.12');
  assert.equal(periodText({}), 'Без строку');
  const seen = [];
  const client = { from: () => ({ select: () => ({ in: (field, values) => { seen.push(values); return Promise.resolve({ data: [{ barcode: '4820000000017', q: { 22: 3, 31: 2 } }], error: null }); } }) }) };
  const rows = await enrichRows(client, 'highlights', [{ barcode: '4820000000017' }, { barcode: '', article: 'A1' }]);
  assert.deepEqual(seen, [['4820000000017']]);
  const column = adminSections.highlights.columns.find(item => item.key === 'q');
  assert.equal(column.get(rows[0]), 5);
  assert.equal(column.get(rows[1]), null);
});

test('staff «⋯» actions: never yourself, network admin only by network admin, blocked → unblock only', () => {
  const shopAdmin = { uid: 'a', shopAdmin: true, superAdmin: false };
  const network = { uid: 'n', superAdmin: true };
  assert.deepEqual(staffActions({ uid: 'a', approved: true, admin: true }, shopAdmin), []);
  assert.deepEqual(staffActions({ uid: 'p', approved: false }, shopAdmin), ['approve']);
  assert.deepEqual(staffActions({ uid: 'e', approved: true, admin: false }, shopAdmin), ['makeAdmin']);
  assert.deepEqual(staffActions({ uid: 'e', approved: true, admin: true }, shopAdmin), ['dropAdmin']);
  assert.deepEqual(staffActions({ uid: 'b', approved: false, blocked: true }, shopAdmin), []);
  assert.deepEqual(staffActions({ uid: 's', approved: true, super_admin: true }, shopAdmin), []);
  assert.deepEqual(staffActions({ uid: 's', approved: true, super_admin: true }, network), []);
  const deputy = { uid: 'd', jobTitle: 'senior', shopId: '22' };
  assert.deepEqual(staffActions({ uid: 'e', shop_id: '22', approved: true }, deputy), ['block']);
  assert.deepEqual(staffActions({ uid: 'e', shop_id: '62', approved: true }, deputy), []);
  assert.deepEqual(staffActions({ uid: 'e', shop_id: '22', approved: true, admin: true }, deputy), []);
});

test('staff patches keep blocked and approved apart', () => {
  const at = '2026-11-29T10:00:00.000Z';
  assert.deepEqual(staffPatch('block', 'a', at), { blocked: true, approved: false, admin: false, changed_at: at });
  assert.deepEqual(staffPatch('unblock', 'a', at), { approved: true, approved_by: 'a', changed_at: at, blocked: false });
  assert.deepEqual(staffPatch('makeAdmin', 'a', at), { admin: true, changed_at: at });
  assert.equal(staffPatch('nope', 'a', at), undefined);
  assert.equal(adminSections.staff.columns.find(column => column.key === 'approved').get({ blocked: true }), 'Заблоковано');
});

test('staff filters: pending excludes blocked, blocked has its own chip', () => {
  const calls = [];
  const client = {};
  for (const method of ['from', 'select', 'eq', 'order', 'range']) {
    client[method] = (...args) => { calls.push([method, ...args]); return client; };
  }
  adminQuery(client, 'staff', '', 0, 'pending');
  assert.deepEqual(calls.filter(call => call[0] === 'eq'), [['eq', 'super_admin', false], ['eq', 'approved', false], ['eq', 'blocked', false]]);
  assert.ok(!calls[1][1].includes('seen'), 'virtual «Останній вхід» is not selected');
  calls.length = 0;
  adminQuery(client, 'staff', '', 0, 'blocked');
  assert.deepEqual(calls.filter(call => call[0] === 'eq'), [['eq', 'super_admin', false], ['eq', 'blocked', true]]);
});

test('last seen text in Kyiv time', () => {
  const now = Date.parse('2026-11-29T12:00:00Z'); // 14:00 у Києві
  assert.equal(lastSeenText(null, now), 'Не входив');
  assert.equal(lastSeenText(new Date(now - 20_000).toISOString(), now), 'щойно');
  assert.equal(lastSeenText(new Date(now - 15 * 60_000).toISOString(), now), '15 хв тому');
  assert.equal(lastSeenText('2026-11-29T07:15:00Z', now), 'сьогодні о 09:15');
  assert.equal(lastSeenText('2026-11-28T18:30:00Z', now), 'вчора о 20:30');
  assert.equal(lastSeenText('2026-11-20T10:00:00Z', now), '20.11.2026');
});

test('last seen comes from staff_last_seen and its failure does not break the table', async () => {
  const ok = { rpc: (name, args) => Promise.resolve({ data: [{ uid: 'e1', seen_at: '2026-11-29T07:15:00Z' }], error: null, name, args }) };
  const rows = await enrichRows(ok, 'staff', [{ uid: 'e1' }, { uid: 'e2' }]);
  assert.deepEqual(rows.map(row => row.seen), ['2026-11-29T07:15:00Z', null]);
  const broken = { rpc: () => Promise.resolve({ data: null, error: { message: 'function not found' } }) };
  assert.deepEqual(await enrichRows(broken, 'staff', [{ uid: 'e1' }]), [{ uid: 'e1' }]);
  const column = adminSections.staff.columns.find(item => item.key === 'seen');
  assert.equal(column.get({ uid: 'e1' }), null);
  assert.equal(column.get({ seen: null }), 'Не входив');
});

test('security sections show the phone model and IP', () => {
  const keys = section => adminSections[section].columns.map(column => column.key);
  assert.deepEqual(keys('deviceAccess').slice(0, 4), ['id', 'name', 'uid', 'device']);
  assert.ok(keys('deviceAccess').includes('enforced'));
  assert.equal(keys('security')[keys('security').indexOf('ip') + 1], 'device');
  assert.deepEqual(keys('audit').slice(-2), ['ip', 'device']);
  const enforced = adminSections.deviceAccess.columns.find(column => column.key === 'enforced');
  assert.equal(enforced.get({ enforced: true }), 'Так');
  assert.equal(enforced.get({ enforced: false }), 'Ні');
});

test('«Доступ пристроїв»: тип 4 — iPhone з ключем входу', async () => {
  const { DEVICE_KINDS, adminSections } = await import('../src/admin.js');
  assert.equal(DEVICE_KINDS[4], 'iPhone');
  const column = adminSections.deviceAccess.columns.find(c => c.key === 'purpose');
  assert.equal(column.get({ purpose: 4 }), 'iPhone');
  assert.equal(column.get({ purpose: 1 }), 'Android');
});
