// Безпека у вебадмінці: «Онлайн зараз», прив'язка, браузер, події.
import assert from 'node:assert/strict';
import test from 'node:test';
import { auditTitle } from '../src/admin.js';
import { appLogin, bindingState, browserLabel, deviceOf, liveCounts, liveFilter, onlineState, outcomeText, securityTitle } from '../src/security.js';

const now = Date.parse('2026-11-30T12:00:00Z');

test('в мережі — якщо телефон підтвердився за останні 2 хв', () => {
  assert.deepEqual(onlineState('2026-11-30T11:59:20Z', now), { online: true, text: 'В мережі' });
  assert.equal(onlineState('2026-11-30T11:50:00Z', now).text, '10 хв тому');
  assert.deepEqual(onlineState(null, now), { online: false, text: 'Не входив' });
});

test('назва браузера для журналу входів', () => {
  assert.equal(browserLabel('Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36'), 'Chrome 131, Windows');
  assert.equal(browserLabel('Mozilla/5.0 (Windows NT 10.0) AppleWebKit/537.36 Chrome/131.0.0.0 Safari/537.36 Edg/131.0.2903.70'), 'Edge 131, Windows');
  assert.equal(browserLabel('Mozilla/5.0 (iPhone; CPU iPhone OS 18_1 like Mac OS X) AppleWebKit/605.1.15 Version/18.1 Mobile/15E148 Safari/604.1'), 'Safari 18, iOS');
  assert.equal(browserLabel(''), 'Браузер');
});

test('стан прив’язки людини', () => {
  assert.deepEqual(bindingState({ exempt: true, required: true }), ['replaced', 'Виняток: браузер']);
  assert.deepEqual(bindingState({ required: true, bound: true }), ['approved', 'Лише з цього телефону']);
  assert.deepEqual(bindingState({ approved: true, bound: false }, true), ['blocked', 'Обов’язкова, телефону немає']);
  assert.deepEqual(bindingState({ pending: true }), ['pending', 'Новий телефон чекає']);
  assert.deepEqual(bindingState({ bound: false }), ['', 'Не входив з телефону']);
  assert.deepEqual(bindingState({ bound: false, app_seen_at: '2026-12-09T10:00:00Z' }), ['replaced', 'Веб-версія']);
  assert.deepEqual(bindingState({ bound: false, seen_at: '2026-12-09T10:00:00Z' }), ['', 'Без прив’язки']);
});

test('«Онлайн»: пристрій і IP — з прив’язаного телефону, інакше з веб-версії', () => {
  assert.deepEqual(deviceOf({ device: 'Samsung A15', last_ip: '203.0.113.7', app_device: 'iPhone', app_ip: '198.51.100.4' }),
    { device: 'Samsung A15', ip: '203.0.113.7', web: false });
  assert.deepEqual(deviceOf({ app_device: 'iPhone · iOS 18.1 · Safari', app_ip: '198.51.100.4' }),
    { device: 'iPhone · iOS 18.1 · Safari', ip: '198.51.100.4', web: true });
  assert.deepEqual(deviceOf({ seen_device: 'Android 14 · Chrome', seen_ip: '192.0.2.5' }), { device: 'Android 14 · Chrome', ip: '192.0.2.5', web: true });
  assert.deepEqual(deviceOf({}), { device: '', ip: '', web: false });
});

test('відбір «Онлайн» і лічильники', () => {
  const rows = [
    { name: 'Оля', approved: true, bound: true, last_seen_at: '2026-11-30T11:59:40Z', device: 'Samsung A52' },
    { name: 'Іра', approved: true, bound: false, pending: true, web_seen_at: '2026-11-30T11:55:00Z' },
    { name: 'Петро', approved: true, bound: true, last_seen_at: '2026-11-29T10:00:00Z', required: true },
    { name: 'Новенька', approved: false, bound: false },
  ];
  assert.deepEqual(liveFilter(rows, 'online', '', now).map(r => r.name), ['Оля', 'Іра']);
  assert.deepEqual(liveFilter(rows, 'nophone', '', now).map(r => r.name), ['Іра']);
  assert.deepEqual(liveFilter(rows, 'pending', '', now).map(r => r.name), ['Іра']);
  assert.deepEqual(liveFilter(rows, 'required', '', now).map(r => r.name), ['Петро']);
  assert.deepEqual(liveFilter(rows, '', 'samsung', now).map(r => r.name), ['Оля']);
  assert.deepEqual(liveCounts(rows, now), { online: 2, nophone: 1, pending: 1, required: 1, all: 4 });
});

test('назви подій і журналу безпеки', () => {
  assert.equal(securityTitle('session.web'), 'Вхід у вебадмінку');
  assert.equal(outcomeText('device_verified:abc'), 'телефон перевірено');
  assert.equal(outcomeText('awaiting_device_approval'), 'чекає підтвердження телефону');
  assert.equal(auditTitle('device.policy'), 'Прив’язка телефонів для мережі');
  assert.equal(auditTitle('device.required'), 'Лише з прив’язаного телефону');
});

test('«Онлайн»: вхід з iPhone / вебу — час, пристрій і IP; пошук за ними', () => {
  const now = Date.parse('2026-12-08T12:00:00Z');
  const row = { name: 'Оля', app_seen_at: '2026-12-08T11:30:00Z', app_device: 'iPhone · iOS 18.1 · Safari', app_ip: '198.51.100.4' };
  const web = appLogin(row, now);
  assert.equal(web.device, 'iPhone · iOS 18.1 · Safari');
  assert.equal(web.ip, '198.51.100.4');
  assert.ok(web.when.length > 0);
  assert.equal(appLogin({ name: 'Іра' }, now), null);
  assert.deepEqual(liveFilter([row, { name: 'Іра' }], '', '198.51', now).map(r => r.name), ['Оля']);
  assert.deepEqual(liveFilter([row, { name: 'Іра' }], '', 'safari', now).map(r => r.name), ['Оля']);
});
