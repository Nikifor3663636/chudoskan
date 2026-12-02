// «Огляд» → «Активність за 14 днів»: скільки дій адмінів (журнал admin_log) було кожного дня за київським часом.
// Один ряд даних — стовпчики одного кольору без легенди; точні числа — у підказці й прихованій таблиці.

import { esc } from './ui.js';

const kyivDay = (date) => date.toLocaleDateString('sv-SE', { timeZone: 'Europe/Kyiv' }); // 'YYYY-MM-DD'

/** Початок вікна для запиту: [days] днів тому (з запасом на часовий пояс — зайве відкине activityDays). */
export function activitySince(now = new Date(), days = 14) {
  return new Date(now.getTime() - (days + 1) * 86_400_000).toISOString();
}

/**
 * Рядки журналу { at } → [{ day: 'YYYY-MM-DD', count }] за останні [days] днів, від найстарішого до сьогодні.
 * Дні без дій — з нулем, щоб вісь часу не мала дірок.
 */
export function activityDays(rows, now = new Date(), days = 14) {
  const list = [];
  for (let back = days - 1; back >= 0; back--) {
    // Полудень за UTC мінус N діб — завжди той самий київський день, навіть на зміні часу.
    const noon = new Date(now.getTime() - back * 86_400_000);
    list.push({ day: kyivDay(noon), count: 0 });
  }
  const index = new Map(list.map((item, i) => [item.day, i]));
  for (const row of rows ?? []) {
    if (!row?.at) continue;
    const at = new Date(row.at);
    if (Number.isNaN(at.getTime())) continue;
    const i = index.get(kyivDay(at));
    if (i != null) list[i].count++;
  }
  return list;
}

const WEEKDAYS = ['нд', 'пн', 'вт', 'ср', 'чт', 'пт', 'сб'];
const MONTHS = ['січ', 'лют', 'бер', 'кві', 'тра', 'чер', 'лип', 'сер', 'вер', 'жов', 'лис', 'гру'];

/** '2026-12-02' → { num: '2', weekday: 'ср', long: 'ср, 2 гру' } (без часових поясів: дата вже київська). */
export function dayLabel(day) {
  const [y, m, d] = day.split('-').map(Number);
  const weekday = WEEKDAYS[new Date(Date.UTC(y, m - 1, d)).getUTCDay()];
  return { num: String(d), weekday, long: `${weekday}, ${d} ${MONTHS[m - 1]}` };
}

/** Відмінок «дія / дії / дій». */
export function actionsWord(n) {
  const tens = n % 100;
  const ones = n % 10;
  if (tens >= 11 && tens <= 14) return 'дій';
  if (ones === 1) return 'дія';
  if (ones >= 2 && ones <= 4) return 'дії';
  return 'дій';
}

/** Розмітка картки з графіком. Висота стовпчика — частка від максимуму; нуль — тонка риска на базовій лінії. */
export function activityChartHtml(list) {
  const total = list.reduce((sum, item) => sum + item.count, 0);
  const max = Math.max(1, ...list.map(item => item.count));
  const busiest = list.reduce((best, item) => (item.count > best.count ? item : best), list[0] ?? { count: 0 });
  const today = list[list.length - 1];
  const cols = list.map((item, i) => {
    const label = dayLabel(item.day);
    const pct = item.count ? Math.max(4, Math.round((item.count / max) * 100)) : 0;
    const tip = `${label.long}: ${item.count} ${actionsWord(item.count)}`;
    return `<div class="act-col${i === list.length - 1 ? ' today' : ''}" role="listitem" tabindex="0" aria-label="${esc(tip)}">
      <span class="act-tip" aria-hidden="true"><b>${item.count}</b> ${actionsWord(item.count)}<small>${esc(label.long)}</small></span>
      <span class="act-bar${item.count ? '' : ' zero'}" style="height:${pct}%"></span>
      <span class="act-day" aria-hidden="true">${esc(label.num)}<small>${esc(label.weekday)}</small></span>
    </div>`;
  }).join('');
  return `<div class="card act-card">
    <div class="act-head">
      <div><h2>Активність за 14 днів</h2><small>Дії адмінів із журналу: підтвердження, блокування, імпорт, налаштування</small></div>
      <div class="act-total"><b>${total}</b><span>${actionsWord(total)} усього</span></div>
    </div>
    ${total ? `<div class="act-plot">
      <div class="act-grid" aria-hidden="true"><span>${max}</span><span>0</span></div>
      <div class="act-cols" role="list" aria-label="Дії адмінів по днях">${cols}</div>
    </div>
    <p class="act-note">Найбільше — ${esc(dayLabel(busiest.day).long)} (${busiest.count} ${actionsWord(busiest.count)}). Сьогодні — ${today.count}.</p>`
      : '<p class="muted">За два тижні в журналі немає дій.</p>'}
    <table class="sr-only"><caption>Дії адмінів по днях</caption><thead><tr><th scope="col">День</th><th scope="col">Дій</th></tr></thead>
      <tbody>${list.map(item => `<tr><td>${esc(dayLabel(item.day).long)}</td><td>${item.count}</td></tr>`).join('')}</tbody></table>
  </div>`;
}
