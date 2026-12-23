import assert from 'node:assert/strict';
import test from 'node:test';
import { unzipSync, strFromU8 } from 'fflate';
import {
  addDays, dateTime, exportName, filterTeam, initials, jobKey, jobLabel, jobOf, jobOptions, kyivMidnight, lastDevice, lastIp, lastVisitAt, logSheet, visitCount, visitList, visitSheet, visitTimes, mergeLog, periodHeading, periodRange, setShopNames, shopOptions, shopSheet, shopSummary, shopText, sortTeam, summarySheet, teamTotals,
} from '../src/team.js';
import { columnName, sheetName, workbookBytes, xmlText } from '../src/xlsxWrite.js';

const person = (uid, extra = {}) => ({
  uid, name: uid, shop_id: '22', job_title: 'seller', approved: true, blocked: false, logins: 0, actions: 0, admin_actions: 0, ...extra,
});

test('північ за Києвом — взимку UTC+2, влітку UTC+3', () => {
  assert.equal(kyivMidnight('2026-12-08').toISOString(), '2026-12-07T22:00:00.000Z');
  assert.equal(kyivMidnight('2026-07-01').toISOString(), '2026-06-30T21:00:00.000Z');
  assert.equal(kyivMidnight('2026-03-29').toISOString(), '2026-03-28T22:00:00.000Z', 'день переходу на літній час');
  assert.equal(addDays('2026-12-31', 1), '2027-01-01');
  assert.equal(addDays('2026-03-01', -1), '2026-02-28');
});

test('періоди за київським часом', () => {
  const now = new Date('2026-12-08T10:00:00Z'); // 12:00 у Києві
  const today = periodRange('today', now);
  assert.equal(today.from.toISOString(), '2026-12-07T22:00:00.000Z');
  assert.ok(today.to > now);
  const yesterday = periodRange('yesterday', now);
  assert.equal(yesterday.from.toISOString(), '2026-12-06T22:00:00.000Z');
  assert.equal(yesterday.to.toISOString(), '2026-12-07T22:00:00.000Z');
  assert.equal(periodRange('week', now).from.toISOString(), '2026-12-01T22:00:00.000Z');
  assert.equal(periodRange('month', now).days, 30);
  const late = new Date('2026-12-07T23:30:00Z'); // уже 8 грудня в Києві
  assert.equal(periodRange('today', late).from.toISOString(), '2026-12-07T22:00:00.000Z');
});

test('свій період: включно, перевірки', () => {
  const now = new Date('2026-12-08T10:00:00Z');
  const range = periodRange('custom', now, { from: '2026-12-01', to: '2026-12-03' });
  assert.equal(range.from.toISOString(), '2026-11-30T22:00:00.000Z');
  assert.equal(range.to.toISOString(), '2026-12-03T22:00:00.000Z');
  assert.equal(range.days, 3);
  assert.equal(range.label, '01.12.2026 – 03.12.2026');
  assert.ok(periodRange('custom', now, { from: '2026-12-05', to: '2026-12-01' }).error);
  assert.ok(periodRange('custom', now, { from: '2026-01-01', to: '2026-12-01' }).error, 'понад 93 дні');
  assert.ok(periodRange('custom', now, { from: '', to: '2026-12-01' }).error);
  assert.ok(periodRange('custom', now, { from: '2026-12-01', to: '2026-12-08' }).to > now, 'по сьогодні — до цієї миті');
});

test('підпис періоду завжди про цифри на екрані', () => {
  const now = new Date('2026-12-08T10:00:00Z');
  const yesterday = periodRange('yesterday', now);
  assert.equal(periodHeading(yesterday), yesterday.label);
  assert.equal(periodHeading(yesterday, { customPending: true }), `На екрані: ${yesterday.label}. Свій період ще не застосовано.`);
  assert.equal(periodHeading(null, { customPending: true }), 'Свій період ще не застосовано.');
});

test('відбір і сортування', () => {
  const rows = [
    person('Оля', { shop_id: '5', actions: 3, last_at: '2026-12-08T09:00:00Z', ips: '10.0.0.1', devices: 'iPhone 13' }),
    person('Іра', { shop_id: '22', logins: 1, last_at: '2026-12-08T10:00:00Z', last_login_at: '2026-12-08T10:00:00Z' }),
    person('Тарас', { shop_id: '22' }),
  ];
  assert.deepEqual(filterTeam(rows, { shop: '22' }).map(r => r.uid), ['Іра', 'Тарас']);
  assert.deepEqual(filterTeam(rows, { activeOnly: true }).map(r => r.uid), ['Оля', 'Іра']);
  assert.deepEqual(filterTeam(rows, { query: 'iphone' }).map(r => r.uid), ['Оля']);
  assert.deepEqual(filterTeam(rows, { query: 'чо 5' }).map(r => r.uid), ['Оля']);
  assert.deepEqual(sortTeam(rows, 'last', 'desc').map(r => r.uid), ['Іра', 'Оля', 'Тарас']);
  assert.deepEqual(sortTeam(rows, 'last', 'asc').map(r => r.uid), ['Оля', 'Іра', 'Тарас'], 'без активності — внизу');
  assert.deepEqual(sortTeam(rows, 'login', 'desc').map(r => r.uid)[0], 'Іра');
  assert.deepEqual(sortTeam(rows, 'name', 'asc').map(r => r.uid), ['Іра', 'Оля', 'Тарас']);
  assert.deepEqual(shopOptions([...rows, person('x', { shop_id: '101' })]).map(item => item.id), ['5', '22', '101']);
  setShopNames([['odesa_7a9', 'Одеса, Дерибасівська 1']]);
  assert.equal(shopText({ shop_id: 'odesa_7a9' }), 'Одеса, Дерибасівська 1', 'назва з довідника');
  assert.equal(shopText({ shop_id: 'kyiv_1', shop: 'Київ, Хрещатик 5' }), 'Київ, Хрещатик 5', 'або з анкети');
  assert.equal(shopText({ shop_id: '22' }), 'ЧО 22');
  assert.equal(shopText({}), '—');
  setShopNames([]);
  assert.deepEqual(teamTotals(rows), { people: 3, active: 2, logins: 1, actions: 3, devices: 1, ips: 1 });
});

test('посада: відбір, кількість і «Без посади»', () => {
  const rows = [person('Оля'), person('Іра', { job_title: '', requested_job_title: 'cashier' }), person('Тарас', { job_title: null })];
  assert.deepEqual(rows.map(jobKey), ['seller', 'cashier', 'none']);
  assert.deepEqual(filterTeam(rows, { job: 'none' }).map(r => r.uid), ['Тарас']);
  assert.deepEqual(filterTeam(rows, { job: 'cashier' }).map(r => r.uid), ['Іра'], 'посада з анкети теж рахується');
  assert.deepEqual(jobOptions(rows).map(item => [item.id, item.count]), [['cashier', 1], ['seller', 1], ['none', 1]]);
  assert.equal(initials('Олена  Коваль Іванівна'), 'ОК');
  assert.equal(initials(''), '?');
});

test('звіт по магазинах: кількість людей і посади', () => {
  const rows = [person('Оля', { shop_id: '5' }), person('Іра', { actions: 3 }), person('Тарас', { job_title: 'cashier' }),
    person('Без', { shop_id: null }), person('Ніхто', { shop_id: '' }), person('Ще', { shop_id: null })];
  const shops = shopSummary(rows);
  assert.deepEqual(shops.map(item => [item.label, item.people, item.active]), [['ЧО 22', 2, 1], ['ЧО 5', 1, 0], ['Без магазину', 3, 0]]);
  assert.equal(shops.reduce((sum, item) => sum + item.people, 0), rows.length, 'нікого не загублено');
  assert.match(shops[0].jobs, /Касир — 1/);
  const sheet = shopSheet(rows);
  assert.deepEqual(sheet.columns.map(c => c.get(sheet.rows[0])).slice(0, 5), ['ЧО 22', 2, 1, 0, 3]);
  assert.equal(sheet.rows[0].names, 'Іра, Тарас');
  assert.deepEqual(shopSummary([]), []);
});

test('журнал без повторів між сторінками', () => {
  const a = [{ key: 'a1' }, { key: 's2' }];
  assert.deepEqual(mergeLog(a, [{ key: 's2' }, { key: 'l3' }]).map(r => r.key), ['a1', 's2', 'l3']);
});

test('аркуші Excel', () => {
  const summary = summarySheet([person('Іра', { logins: 2, last_login_at: '2026-12-08T10:05:00Z', last_login_ip: '1.2.3.4' })]);
  const row = summary.columns.map(column => column.get(summary.rows[0]));
  assert.equal(row[0], 'Іра');
  assert.equal(row[1], 'Продавець-консультант');
  assert.equal(row[2], 'ЧО 22');
  assert.equal(row[4], '08.12.2026 12:05');
  assert.equal(row[5], '1.2.3.4');
  assert.equal(row[7], 2);
  const log = logSheet([{ key: 'a1', at: '2026-12-08T10:05:07Z', source: 'app', kind: 'scan', name: 'Іра', shop_id: '22',
    detail: { code: '482' }, ip: '1.2.3.4', device: 'Pixel 7' }]);
  assert.deepEqual(log.columns.map(column => column.get(log.rows[0])),
    ['08.12.2026 12:05:07', 'Іра', 'ЧО 22', 'Застосунок', 'Скан', 'Скан 482', 'Pixel 7', '1.2.3.4']);
  assert.equal(dateTime(null), '');
});

test('назва файлу', () => {
  const now = new Date('2026-12-08T10:00:00Z');
  assert.equal(exportName('Співробітники', periodRange('week', now)), 'Співробітники 02.12.2026–08.12.2026.xlsx');
  assert.equal(exportName('Іра / ЧО', periodRange('yesterday', now)), 'Іра ЧО 07.12.2026.xlsx');
});

test('xlsx: файли книги, рядки й числа', () => {
  assert.equal(columnName(0), 'A');
  assert.equal(columnName(25), 'Z');
  assert.equal(columnName(26), 'AA');
  assert.equal(sheetName('a/b:c', 0), 'a b c');
  assert.equal(xmlText('<a & "b">\u0001'), '&lt;a &amp; &quot;b&quot;&gt;');
  const files = unzipSync(workbookBytes([{ name: 'Зведення', rows: [{ n: 'Іра', k: 5 }],
    columns: [{ label: 'Ім’я', get: r => r.n }, { label: 'Дій', get: r => r.k }] }]));
  assert.ok(files['[Content_Types].xml'] && files['xl/workbook.xml'] && files['xl/styles.xml']);
  const sheet = strFromU8(files['xl/worksheets/sheet1.xml']);
  assert.match(sheet, /<c r="A2" t="inlineStr"><is><t xml:space="preserve">Іра<\/t><\/is><\/c>/);
  assert.match(sheet, /<c r="B2"><v>5<\/v><\/c>/);
  assert.match(sheet, /<autoFilter ref="A1:B2"\/>/);
  assert.match(strFromU8(files['xl/workbook.xml']), /name="Зведення"/);
});

test('посада з анкети й IP/пристрій з останньої дії, якщо входу не записано', () => {
  assert.equal(jobOf({ job_title: 'seller', requested_job_title: 'manager' }), jobOf({ job_title: 'seller' }));
  assert.match(jobOf({ job_title: '', requested_job_title: 'cashier' }), /\(з анкети\)$/);
  assert.equal(jobOf({ job_title: '' }), '');
  assert.equal(jobLabel({ job_title: 'seller' }), 'Продавець-консультант');
  assert.equal(jobLabel({ job_title: '', requested_job_title: 'cashier' }), 'Касир (з анкети)');
  assert.equal(jobLabel({ job_title: null }), 'посада не вказана');
  const android = { last_seen_ip: '10.0.0.5', last_seen_device: 'Xiaomi, Android 13' };
  assert.equal(lastIp(android), '10.0.0.5');
  assert.equal(lastDevice(android), 'Xiaomi, Android 13');
  assert.equal(lastIp({ ...android, last_login_ip: '1.2.3.4' }), '1.2.3.4', 'вхід важливіший');
  assert.equal(filterTeam([{ name: 'Оля', ...android }], { query: 'xiaomi' }).length, 1);
});

test('заходи: час, IP, телефон — і останні відомі, якщо за період нічого', () => {
  const now = new Date('2026-12-09T12:00:00Z');
  const row = { name: 'Оля', shop_id: '22', visit_count: 2, ever_ip: '9.9.9.9', ever_device: 'Pixel 7',
    visits: [{ at: '2026-12-09T11:27:00Z', ip: '1.1.1.1', device: 'Xiaomi' }, { at: '2026-12-09T08:06:00Z', ip: null, device: null }] };
  assert.equal(visitCount(row), 2);
  assert.equal(visitTimes(row, now), '13:27 · 10:06');
  assert.equal(visitList(row)[1].ip, '9.9.9.9', 'порожній IP заходу — останній відомий');
  assert.equal(lastVisitAt(row), '2026-12-09T11:27:00Z');
  const idle = { name: 'Тарас', visits: '[]', ever_at: '2026-12-01T10:00:00Z', ever_ip: '2.2.2.2', ever_device: 'iPhone 13' };
  assert.equal(lastVisitAt(idle), '2026-12-01T10:00:00Z');
  assert.equal(lastIp(idle), '2.2.2.2');
  assert.equal(lastDevice(idle), 'iPhone 13');
  assert.equal(visitCount(idle), 0);
  const sheet = visitSheet([row, idle]);
  assert.equal(sheet.rows.length, 2);
  assert.deepEqual(sheet.columns.map(c => c.get(sheet.rows[0])), ['09.12.2026 13:27', 'Оля', 'ЧО 22', '1.1.1.1', 'Xiaomi']);
});
