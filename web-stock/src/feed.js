// «Стрічка дій»: усе, що роблять співробітники, у реальному часі (staff_feed: дії в застосунках,
// входи й безпека, дії в адмінці). Тут — лише чисті функції: текст події, злиття нових рядків, фільтр.

import { auditTitle, detailsText } from './admin.js';
import { outcomeText, securityTitle } from './security.js';

/** Скільки рядків тримаємо на сторінці (старіші відкидаються). */
export const FEED_KEEP = 500;

const pick = (d, ...keys) => keys.map(key => d?.[key]).find(value => value != null && value !== '') ?? '';

/** Дія в застосунку людською мовою. */
export function appActionText(kind, d = {}) {
  const item = pick(d, 'name', 'code');
  const qty = d.qty != null ? ` × ${d.qty}` : '';
  switch (kind) {
    case 'scan': return `Скан ${pick(d, 'code')}${d.mode ? ` · ${d.mode}` : ''}`;
    case 'search': return `Пошук «${pick(d, 'query')}»${d.results != null ? ` · ${d.results} знайдено` : ''}`;
    case 'product': return `Відкрив товар ${item}${d.screen && d.screen !== 'Картка товару' ? ` · ${d.screen}` : ''}`;
    case 'stock': return `Залишок товару ${item}`;
    case 'catalog': return `Каталог: ${pick(d, 'category')}`;
    case 'cart_add': return `У кошик: ${item}${qty}`;
    case 'cart_remove': return `З кошика: ${item}`;
    case 'cart_clear': return `Кошик очищено${d.count != null ? ` (${d.count} позицій)` : ''}`;
    case 'order': return [pick(d, 'name') || 'Замовлення', pick(d, 'sum', 'order')].filter(Boolean).join(' · ');
    case 'tag_print': return `Друк цінника: ${pick(d, 'name') || (d.count != null ? `${d.count} товарів` : '')}`;
    case 'screen': return `Екран «${pick(d, 'screen')}»`;
    default: return kind ?? '';
  }
}

/** Група для фільтра й значка. */
export const FEED_GROUPS = [
  ['', 'Усе'],
  ['scan', 'Скани'],
  ['search', 'Пошук і товари'],
  ['cart', 'Кошик і замовлення'],
  ['print', 'Друк'],
  ['screen', 'Екрани'],
  ['security', 'Входи'],
  ['admin', 'Адмінка'],
];

export function feedGroup(row) {
  if (row.source === 'security') return 'security';
  if (row.source === 'admin') return 'admin';
  if (row.kind === 'scan') return 'scan';
  if (['search', 'product', 'stock', 'catalog'].includes(row.kind)) return 'search';
  if (['cart_add', 'cart_remove', 'cart_clear', 'order'].includes(row.kind)) return 'cart';
  if (row.kind === 'tag_print') return 'print';
  return 'screen';
}

/** Текст рядка стрічки з будь-якого журналу. */
export function feedText(row) {
  const d = row.detail ?? {};
  if (row.source === 'security') {
    const outcome = outcomeText(d.outcome);
    return [securityTitle(row.kind), outcome].filter(Boolean).join(' · ');
  }
  if (row.source === 'admin') {
    const details = detailsText(d.details);
    return [auditTitle(row.kind), details].filter(Boolean).join(' · ');
  }
  return appActionText(row.kind, d);
}

/** Нові рядки зверху, без повторів (за key), не більше [keep]. */
export function mergeFeed(current, incoming, keep = FEED_KEEP) {
  const seen = new Set();
  return [...(incoming ?? []), ...(current ?? [])]
    .filter(row => row?.key && !seen.has(row.key) && seen.add(row.key))
    .sort((a, b) => String(b.at).localeCompare(String(a.at)))
    .slice(0, keep);
}

/** Мітка для наступного запиту: найновіший час мінус 2 с (запис міг закомітитись із меншим часом). */
export function feedSince(rows) {
  const newest = rows?.[0]?.at;
  if (!newest) return null;
  const at = new Date(newest);
  return Number.isNaN(at.getTime()) ? null : new Date(at.getTime() - 2000).toISOString();
}

/** Фільтр на сторінці: група й пошук за ім'ям, магазином або текстом дії. */
export function filterFeed(rows, group = '', query = '') {
  const q = query.trim().toLowerCase();
  return rows.filter(row => (!group || feedGroup(row) === group)
    && (!q || [row.name, row.shop_id && `чо ${row.shop_id}`, feedText(row), row.device]
      .some(value => String(value ?? '').toLowerCase().includes(q))));
}

/** «14:05:09» за київським часом; не сьогодні — «01.12 14:05». */
export function feedTime(at, now = new Date()) {
  const date = new Date(at);
  if (Number.isNaN(date.getTime())) return '';
  const day = value => value.toLocaleDateString('uk-UA', { timeZone: 'Europe/Kyiv', day: '2-digit', month: '2-digit' });
  const time = date.toLocaleTimeString('uk-UA', { timeZone: 'Europe/Kyiv', hour: '2-digit', minute: '2-digit', second: '2-digit' });
  return day(date) === day(now) ? time : `${day(date)} ${time.slice(0, 5)}`;
}
