import assert from 'node:assert/strict';
import test from 'node:test';
import { actionsWord, activityChartHtml, activityDays, dayLabel } from '../src/activity.js';

const now = new Date('2026-12-02T10:00:00Z'); // 12:00 у Києві

test('14 днів від найстарішого до сьогодні, порожні дні — нулі', () => {
  const days = activityDays([], now);
  assert.equal(days.length, 14);
  assert.equal(days[0].day, '2026-11-19');
  assert.equal(days[13].day, '2026-12-02');
  assert.ok(days.every(item => item.count === 0));
});

test('дії рахуються за київським днем, старі й биті рядки відкидаються', () => {
  const days = activityDays([
    { at: '2026-12-01T22:30:00Z' }, // 00:30 2 грудня в Києві
    { at: '2026-12-02T09:00:00Z' },
    { at: '2026-12-01T12:00:00Z' },
    { at: '2026-11-01T12:00:00Z' }, // поза вікном
    { at: 'не дата' },
    {},
  ], now);
  assert.equal(days[13].count, 2);
  assert.equal(days[12].count, 1);
  assert.equal(days.reduce((sum, item) => sum + item.count, 0), 3);
});

test('підписи дня й відмінки', () => {
  assert.deepEqual(dayLabel('2026-12-02'), { num: '2', weekday: 'ср', long: 'ср, 2 гру' });
  assert.equal(actionsWord(1), 'дія');
  assert.equal(actionsWord(3), 'дії');
  assert.equal(actionsWord(5), 'дій');
  assert.equal(actionsWord(12), 'дій');
  assert.equal(actionsWord(21), 'дія');
});

test('графік: стовпчик на кожен день, максимум на всю висоту, таблиця для читачів екрана', () => {
  const days = activityDays([{ at: '2026-12-02T09:00:00Z' }, { at: '2026-12-02T09:10:00Z' }, { at: '2026-12-01T09:00:00Z' }], now);
  const html = activityChartHtml(days);
  assert.equal((html.match(/class="act-col[ "]/g) ?? []).length, 14);
  assert.match(html, /height:100%/);
  assert.match(html, /height:50%/);
  assert.match(html, /<b>3<\/b><span>дії усього/);
  assert.match(html, /class="sr-only"/);
  assert.match(activityChartHtml(activityDays([], now)), /немає дій/);
});
