import assert from 'node:assert/strict';
import test from 'node:test';
import { appActionText, feedGroup, feedSince, feedText, feedTime, filterFeed, mergeFeed } from '../src/feed.js';

const row = (key, at, extra = {}) => ({ key, at, source: 'app', kind: 'scan', name: 'Іра', shop_id: '22', detail: { code: '4820000000001' }, ...extra });

test('дії в застосунку людською мовою', () => {
  assert.equal(appActionText('scan', { code: '123', mode: 'Цінник' }), 'Скан 123 · Цінник');
  assert.equal(appActionText('search', { query: 'лего', results: 12 }), 'Пошук «лего» · 12 знайдено');
  assert.equal(appActionText('product', { code: '123', screen: 'Картка товару' }), 'Відкрив товар 123');
  assert.equal(appActionText('cart_add', { code: '123', name: 'Лялька', qty: 2 }), 'У кошик: Лялька × 2');
  assert.equal(appActionText('cart_clear', { count: 3 }), 'Кошик очищено (3 позицій)');
  assert.equal(appActionText('order', { name: 'Кошик показано касиру', sum: '3 шт · 250 ₴' }), 'Кошик показано касиру · 3 шт · 250 ₴');
  assert.equal(appActionText('screen', { screen: 'Залишки' }), 'Екран «Залишки»');
  assert.equal(appActionText('tag_print', { name: 'Лялька' }), 'Друк цінника: Лялька');
});

test('входи й дії адмінів — з наявних назв', () => {
  assert.equal(feedText({ source: 'security', kind: 'session.app', detail: { outcome: 'web_app' } }), 'Вхід з iPhone / вебу');
  assert.equal(feedText({ source: 'admin', kind: 'staff.name', detail: { details: { from: 'Іра', to: 'Ірина' } } }), 'Змінено ПІБ · «Іра» → «Ірина»');
});

test('групи для фільтра', () => {
  assert.equal(feedGroup({ source: 'app', kind: 'scan' }), 'scan');
  assert.equal(feedGroup({ source: 'app', kind: 'catalog' }), 'search');
  assert.equal(feedGroup({ source: 'app', kind: 'cart_remove' }), 'cart');
  assert.equal(feedGroup({ source: 'app', kind: 'tag_print' }), 'print');
  assert.equal(feedGroup({ source: 'app', kind: 'screen' }), 'screen');
  assert.equal(feedGroup({ source: 'security', kind: 'session.allowed' }), 'security');
  assert.equal(feedGroup({ source: 'admin', kind: 'staff.name' }), 'admin');
});

test('нові зверху, без повторів, не більше межі', () => {
  const old = [row('a2', '2026-12-02T10:00:02Z'), row('a1', '2026-12-02T10:00:01Z')];
  const merged = mergeFeed(old, [row('a3', '2026-12-02T10:00:03Z'), row('a2', '2026-12-02T10:00:02Z')]);
  assert.deepEqual(merged.map(item => item.key), ['a3', 'a2', 'a1']);
  assert.deepEqual(mergeFeed(old, [row('a3', '2026-12-02T10:00:03Z')], 2).map(item => item.key), ['a3', 'a2']);
  assert.deepEqual(mergeFeed(null, null), []);
});

test('наступний запит — з запасом 2 с від найновішого', () => {
  assert.equal(feedSince([row('a', '2026-12-02T10:00:05.000Z')]), '2026-12-02T10:00:03.000Z');
  assert.equal(feedSince([]), null);
  assert.equal(feedSince([{ at: 'не дата' }]), null);
});

test('фільтр за групою й пошуком', () => {
  const rows = [row('a', '2026-12-02T10:00:00Z'), row('b', '2026-12-02T10:00:00Z', { kind: 'search', detail: { query: 'лего' }, name: 'Оля', shop_id: '62' })];
  assert.deepEqual(filterFeed(rows, 'search').map(item => item.key), ['b']);
  assert.deepEqual(filterFeed(rows, '', 'оля').map(item => item.key), ['b']);
  assert.deepEqual(filterFeed(rows, '', 'чо 22').map(item => item.key), ['a']);
  assert.deepEqual(filterFeed(rows, '', 'ЛЕГО').map(item => item.key), ['b']);
});

test('час за Києвом: сьогодні — з секундами, інакше з датою', () => {
  const now = new Date('2026-12-02T10:00:00Z');
  assert.equal(feedTime('2026-12-02T09:05:09Z', now), '11:05:09');
  assert.equal(feedTime('2026-12-01T09:05:09Z', now), '01.12 11:05');
  assert.equal(feedTime('не дата', now), '');
});
