// Безпека у вебадмінці: «Онлайн зараз», прив'язка телефону, назви подій (міграція security_control).
import { lastSeenText } from './admin.js';

/** Застосунок підтверджує телефон кожні 30 с: без підтвердження 2 хв — уже не в мережі. */
export const ONLINE_MS = 2 * 60 * 1000;
/** Вхід у вебадмінку пишеться раз на 10 хв — стільки вважаємо людину «в браузері». */
export const WEB_ONLINE_MS = 10 * 60 * 1000;

/** {online, text}: «В мережі» / «10 хв тому» / «сьогодні о 09:15» / «Не входив». */
export function onlineState(value, now = Date.now()) {
  const at = Date.parse(value ?? '');
  if (!Number.isFinite(at)) return { online: false, text: 'Не входив' };
  if (now - at <= ONLINE_MS) return { online: true, text: 'В мережі' };
  return { online: false, text: lastSeenText(value, now) };
}

export function webOnline(value, now = Date.now()) {
  const at = Date.parse(value ?? '');
  return Number.isFinite(at) && now - at <= WEB_ONLINE_MS;
}

/** Коротка назва браузера для журналу входів: «Chrome 131, Windows». */
export function browserLabel(ua = globalThis.navigator?.userAgent ?? '') {
  const text = String(ua);
  const browsers = [[/Edg\/(\d+)/, 'Edge'], [/OPR\/(\d+)/, 'Opera'], [/Firefox\/(\d+)/, 'Firefox'],
    [/Chrome\/(\d+)/, 'Chrome'], [/Version\/(\d+)[^]*Safari/, 'Safari']];
  const browser = browsers.map(([re, name]) => { const m = re.exec(text); return m ? `${name} ${m[1]}` : null; }).find(Boolean) ?? 'Браузер';
  const system = [[/Windows/, 'Windows'], [/Android/, 'Android'], [/iPhone|iPad/, 'iOS'], [/Mac OS X/, 'macOS'], [/Linux/, 'Linux']]
    .find(([re]) => re.test(text))?.[1];
  return system ? `${browser}, ${system}` : browser;
}

/** Стан прив'язки людини: [клас пігулки, текст]. */
export function bindingState(row, enforceAll = false) {
  if (row.exempt) return ['replaced', 'Виняток: браузер'];
  if (row.required || (enforceAll && row.approved)) {
    return row.bound ? ['approved', 'Лише з цього телефону'] : ['blocked', 'Обов’язкова, телефону немає'];
  }
  if (row.pending) return ['pending', 'Новий телефон чекає'];
  if (row.bound) return ['approved', 'Телефон прив’язано'];
  if (row.app_seen_at) return ['replaced', 'Веб-версія'];
  return row.seen_at ? ['', 'Без прив’язки'] : ['', 'Не входив з телефону'];
}

/**
 * Пристрій і IP для таблиці «Онлайн»: прив'язаний Android-телефон, а якщо його немає —
 * останній вхід з веб-версії (iPhone / Safari), а якщо й його немає — остання дія (seen_*). web: true — не з прив'язаного телефону.
 */
export function deviceOf(row) {
  if (row?.device || row?.last_ip) return { device: row.device || '', ip: row.last_ip || '', web: false };
  if (row?.app_device || row?.app_ip) return { device: row.app_device || '', ip: row.app_ip || '', web: true };
  if (row?.seen_device || row?.seen_ip) return { device: row.seen_device || '', ip: row.seen_ip || '', web: true };
  return { device: '', ip: '', web: false };
}

/** Відбір: online — зараз (телефон за 2 хв або браузер за 10 хв), nophone, pending, required (обов'язкова чи виняток). */
export function liveFilter(rows, filter = '', query = '', now = Date.now()) {
  const term = String(query).trim().toLowerCase();
  return rows.filter(row => {
    if (filter === 'online' && !(onlineState(row.last_seen_at, now).online || webOnline(row.web_seen_at, now))) return false;
    if (filter === 'nophone' && (row.bound || !row.approved)) return false;
    if (filter === 'pending' && !row.pending) return false;
    if (filter === 'required' && !(row.required || row.exempt)) return false;
    return !term || [row.name, row.shop, row.device, row.last_ip, row.app_device, row.app_ip, row.seen_device, row.seen_ip].some(value => String(value ?? '').toLowerCase().includes(term));
  });
}

/** Лічильники для чипів і «Огляду». */
export function liveCounts(rows, now = Date.now()) {
  return {
    online: liveFilter(rows, 'online', '', now).length,
    nophone: liveFilter(rows, 'nophone', '', now).length,
    pending: liveFilter(rows, 'pending', '', now).length,
    required: liveFilter(rows, 'required', '', now).length,
    all: rows.length,
  };
}

/** Назви подій безпеки (security_events.action). */
export const SECURITY_TITLES = {
  'session.allowed': 'Вхід з телефону', 'session.denied': 'Вхід заборонено', 'session.revoked': 'Сеанс завершено',
  'session.web': 'Вхід у вебадмінку', 'session.app': 'Вхід з iPhone / вебу', 'account.registered': 'Реєстрація', 'account.profile_changed': 'Змінено анкету',
  'account.access_changed': 'Змінено доступ', 'printer.added': 'Додано принтер', 'printer.changed': 'Змінено принтер',
  'printer.removed': 'Видалено принтер', 'device.paired': 'Підключено комп’ютер', 'device.unpaired': 'Відключено комп’ютер',
  'print.queued': 'Друк у черзі', 'print.status_changed': 'Стан друку', 'stock.imported': 'Завантажено залишки',
};
export const securityTitle = action => SECURITY_TITLES[action] ?? action ?? '';

/** Результат події людською мовою. */
export function outcomeText(outcome) {
  const text = String(outcome ?? '');
  if (!text) return '';
  if (text.startsWith('device_verified')) return 'телефон перевірено';
  return ({
    awaiting_device_approval: 'чекає підтвердження телефону', web_admin: 'браузер', web_app: '', blocked: 'заблоковано',
    device_required: 'потрібен прив’язаний телефон', done: 'готово', failed: 'помилка',
  })[text] ?? text;
}

/** Вхід з iPhone / веб-версії для «Онлайн»: час, пристрій і IP; не входив — null. */
export function appLogin(row, now = Date.now()) {
  if (!row?.app_seen_at || !Number.isFinite(Date.parse(row.app_seen_at))) return null;
  return { when: lastSeenText(row.app_seen_at, now), device: row.app_device || '', ip: row.app_ip || '' };
}
