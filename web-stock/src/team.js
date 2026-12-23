// Сторінка для керівництва (/team/): усі співробітники за період — входи, IP, пристрої, дії; експорт в Excel.
// Тут — лише чисті функції (період за київським часом, відбір, сортування, аркуші Excel). Сторінка — teamPage.js.

import { JOB_TITLES } from './admin.js';
import { feedGroup, feedText } from './feed.js';

export const TZ = 'Europe/Kyiv';
/** Сервер не віддає період, довший за 93 дні (team_report / team_log). */
export const MAX_DAYS = 93;
/** Дії в застосунках сервер тримає 30 днів; входи й дії в адмінці — довше. */
export const ACTIVITY_DAYS = 30;

const DAY = 86_400_000;

/** 'YYYY-MM-DD' за київським часом. */
export const kyivDay = (date) => new Date(date).toLocaleDateString('sv-SE', { timeZone: TZ });

/** Зсув Києва від UTC у хвилинах у мить [ms] (+120 взимку, +180 влітку). */
export function kyivOffset(ms) {
  const parts = Object.fromEntries(new Intl.DateTimeFormat('en-US', {
    timeZone: TZ, hourCycle: 'h23', year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', second: '2-digit',
  }).formatToParts(new Date(ms)).map(part => [part.type, part.value]));
  const asUtc = Date.UTC(+parts.year, +parts.month - 1, +parts.day, +parts.hour, +parts.minute, +parts.second);
  return Math.round((asUtc - Math.floor(ms / 1000) * 1000) / 60_000);
}

/** Північ київського дня 'YYYY-MM-DD' → Date (UTC-мить). */
export function kyivMidnight(day) {
  const [y, m, d] = String(day).split('-').map(Number);
  const guess = Date.UTC(y, m - 1, d);
  let at = guess - kyivOffset(guess) * 60_000;
  at = guess - kyivOffset(at) * 60_000;
  return new Date(at);
}

/** 'YYYY-MM-DD' + n днів (календарних). */
export function addDays(day, n) {
  const [y, m, d] = String(day).split('-').map(Number);
  return new Date(Date.UTC(y, m - 1, d + n)).toISOString().slice(0, 10);
}

export const PERIODS = [
  ['today', 'Сьогодні'],
  ['yesterday', 'Вчора'],
  ['week', '7 днів'],
  ['month', '30 днів'],
  ['custom', 'Свій період'],
];

/**
 * Період → { from, to } (Date, to — не включно) і підпис.
 * custom: from/to — 'YYYY-MM-DD' включно. Помилка — { error }.
 */
export function periodRange(kind, now = new Date(), custom = {}) {
  const today = kyivDay(now);
  const end = new Date(now.getTime() + 60_000);
  const label = (a, b) => (a === b ? dayText(a) : `${dayText(a)} – ${dayText(b)}`);
  switch (kind) {
    case 'today': return { from: kyivMidnight(today), to: end, label: `Сьогодні, ${dayText(today)}`, days: 1 };
    case 'yesterday': {
      const day = addDays(today, -1);
      return { from: kyivMidnight(day), to: kyivMidnight(today), label: `Вчора, ${dayText(day)}`, days: 1 };
    }
    case 'week': return { from: kyivMidnight(addDays(today, -6)), to: end, label: label(addDays(today, -6), today), days: 7 };
    case 'month': return { from: kyivMidnight(addDays(today, -29)), to: end, label: label(addDays(today, -29), today), days: 30 };
    case 'custom': {
      const ok = value => /^\d{4}-\d{2}-\d{2}$/.test(value ?? '');
      if (!ok(custom.from) || !ok(custom.to)) return { error: 'Вкажіть дати «з» і «по».' };
      if (custom.from > custom.to) return { error: 'Дата «з» пізніша за «по».' };
      if (custom.from > today) return { error: 'Період ще не настав.' };
      const days = Math.round((Date.parse(custom.to) - Date.parse(custom.from)) / DAY) + 1;
      if (days > MAX_DAYS) return { error: `Найдовший період — ${MAX_DAYS} дні.` };
      const to = custom.to >= today ? end : kyivMidnight(addDays(custom.to, 1));
      return { from: kyivMidnight(custom.from), to, label: label(custom.from, custom.to), days };
    }
    default: return periodRange('today', now);
  }
}

/**
 * Підпис над підсумками завжди про цифри на екрані.
 * Якщо обрано «Свій період», а дати ще не застосовано — це сказано прямо, і лишається попередній період.
 */
export function periodHeading(range, { customPending = false } = {}) {
  const label = range?.label || '';
  if (!customPending) return label;
  return label ? `На екрані: ${label}. Свій період ще не застосовано.` : 'Свій період ще не застосовано.';
}

/** '2026-12-08' → '08.12.2026'. */
export function dayText(day) {
  const [y, m, d] = String(day).split('-');
  return `${d}.${m}.${y}`;
}

/** Дата й час за Києвом: «08.12.2026 14:05»; із секундами — для журналу. */
export function dateTime(at, seconds = false) {
  if (!at) return '';
  const date = new Date(at);
  if (Number.isNaN(date.getTime())) return '';
  const day = date.toLocaleDateString('uk-UA', { timeZone: TZ, day: '2-digit', month: '2-digit', year: 'numeric' });
  const time = date.toLocaleTimeString('uk-UA', { timeZone: TZ, hour: '2-digit', minute: '2-digit', ...(seconds ? { second: '2-digit' } : {}) });
  return `${day} ${time}`;
}

/** Коротко для таблиці: сьогодні — «14:05», цього року — «07.12 14:05», інакше — повна дата. */
export function shortTime(at, now = new Date()) {
  if (!at) return '';
  const date = new Date(at);
  if (Number.isNaN(date.getTime())) return '';
  const time = date.toLocaleTimeString('uk-UA', { timeZone: TZ, hour: '2-digit', minute: '2-digit' });
  if (kyivDay(date) === kyivDay(now)) return time;
  if (kyivDay(date).slice(0, 4) === kyivDay(now).slice(0, 4)) {
    return `${date.toLocaleDateString('uk-UA', { timeZone: TZ, day: '2-digit', month: '2-digit' })} ${time}`;
  }
  return dateTime(at);
}

export const jobText = job => JOB_TITLES[job] ?? '';
/** Посада співробітника; порожня в картці — з анкети, з позначкою. */
export function jobOf(row) {
  const job = jobText(row?.job_title);
  if (job) return job;
  const asked = jobText(row?.requested_job_title);
  return asked ? `${asked} (з анкети)` : '';
}
/** Код посади для відбору й кольору мітки: з картки, інакше — з анкети, інакше — 'none'. */
export const jobKey = row => [row?.job_title, row?.requested_job_title].find(jobText) ?? 'none';
/** Посади для відбору з кількістю людей; «Без посади» — останньою, щоб було видно, кому її ще не поставили. */
export function jobOptions(rows) {
  return [...Object.entries(JOB_TITLES), ['none', 'Без посади']]
    .map(([id, label]) => ({ id, label, count: (rows ?? []).filter(row => jobKey(row) === id).length }))
    .filter(item => item.count);
}
/** Ініціали для аватара: «Олена Коваль» → «ОК». */
export const initials = name => String(name ?? '').trim().split(/\s+/).slice(0, 2).map(part => [...part][0] ?? '').join('').toLocaleUpperCase('uk') || '?';
/** Посада для показу поруч з ім’ям: порожня — сказано прямо. */
export const jobLabel = row => jobOf(row) || 'посада не вказана';
/** IP і пристрій: останнього входу, інакше — останньої дії за період, інакше — останні відомі взагалі. */
export const lastIp = row => row?.last_login_ip || row?.last_seen_ip || row?.ever_ip || '';
export const lastDevice = row => row?.last_login_device || row?.last_seen_device || row?.ever_device || '';

/**
 * Заходи за період, від нових до старих: { at, ip, device }. Захід — записаний вхід або початок роботи після перерви
 * понад 30 хв (сервер, visits). IP/пристрій заходу, якщо порожні, — останні відомі.
 */
export function visitList(row) {
  let list = row?.visits;
  if (typeof list === 'string') { try { list = JSON.parse(list); } catch { list = []; } }
  list = Array.isArray(list) ? list.filter(item => item?.at) : [];
  if (!list.length && row?.last_login_at) list = [{ at: row.last_login_at, ip: row.last_login_ip, device: row.last_login_device }];
  return list.map(item => ({ at: item.at, ip: item.ip || lastIp(row), device: item.device || lastDevice(row) }));
}
/** Кількість заходів за період. */
export const visitCount = row => Math.max(Number(row?.visit_count ?? 0) || 0, Number(row?.logins ?? 0) || 0, visitList(row).length);
/** Час останнього заходу: за період, інакше — останній відомий узагалі. */
export const lastVisitAt = row => visitList(row)[0]?.at || row?.ever_at || '';
/** Час заходів коротко: «13:27 · 12:45 · 10:06». */
export const visitTimes = (row, now = new Date(), max = Infinity) =>
  visitList(row).slice(0, max).map(item => shortTime(item.at, now)).filter(Boolean).join(' · ');
// Назви магазинів (shops: перший рядок адреси) — ставить сторінка після завантаження; у журналі є лише shop_id.
let shopNames = new Map();
export function setShopNames(entries) { shopNames = new Map(entries); }
/** Назва магазину: з довідника, потім users.shop, потім код («ЧО 22» для числового). */
export function shopText(row) {
  const id = row?.shop_id ? String(row.shop_id) : '';
  return shopNames.get(id) || String(row?.shop ?? '').trim() || (id ? (/^\d+$/.test(id) ? `ЧО ${id}` : id) : '—');
}

export function statusText(row) {
  if (row.blocked) return 'Заблоковано';
  if (!row.approved) return 'Не підтверджено';
  return '';
}

const num = value => Number(value ?? 0) || 0;
/** Чи щось робив за період. */
export const isActive = row => num(row.actions) + num(row.logins) + num(row.admin_actions) > 0;
const list = value => String(value ?? '').split(';').map(item => item.trim()).filter(Boolean);
export const deviceList = row => list(row.devices);
export const ipList = row => list(row.ips);

/** Відбір: магазин, посада, пошук (ім'я, ЧО, IP, пристрій), лише активні. */
export function filterTeam(rows, { shop = '', job = '', query = '', activeOnly = false } = {}) {
  const q = String(query).trim().toLocaleLowerCase('uk');
  return (rows ?? []).filter(row => (!shop || row.shop_id === shop)
    && (!job || jobKey(row) === job)
    && (!activeOnly || isActive(row))
    && (!q || [row.name, row.shop_id && `чо ${row.shop_id}`, shopText(row), jobOf(row), row.ips, row.devices, lastIp(row), lastDevice(row)]
      .some(value => String(value ?? '').toLocaleLowerCase('uk').includes(q))));
}

/** Колонки, за якими сортує клік по заголовку. Порожні значення — завжди внизу. */
export const SORTS = {
  name: row => String(row.name ?? '').toLocaleLowerCase('uk'),
  shop: row => shopText(row).toLocaleLowerCase('uk'),
  login: row => (lastVisitAt(row) ? Date.parse(lastVisitAt(row)) : null),
  logins: row => visitCount(row),
  actions: row => num(row.actions),
  devices: row => deviceList(row).length,
  last: row => (row.last_at ? Date.parse(row.last_at) : null),
};

export function sortTeam(rows, key = 'last', dir = 'desc') {
  const get = SORTS[key] ?? SORTS.last;
  const sign = dir === 'asc' ? 1 : -1;
  return [...rows].sort((a, b) => {
    const x = get(a);
    const y = get(b);
    if (x == null && y != null) return 1;
    if (y == null && x != null) return -1;
    const order = typeof x === 'string' ? x.localeCompare(y, 'uk') : (x ?? 0) - (y ?? 0);
    if (order) return order * sign;
    return String(a.name ?? '').localeCompare(String(b.name ?? ''), 'uk');
  });
}

/** Підсумки для плиток над таблицею. */
export function teamTotals(rows) {
  const devices = new Set(rows.flatMap(deviceList));
  const ips = new Set(rows.flatMap(ipList));
  return {
    people: rows.length,
    active: rows.filter(isActive).length,
    logins: rows.reduce((sum, row) => sum + visitCount(row), 0),
    actions: rows.reduce((sum, row) => sum + num(row.actions) + num(row.admin_actions), 0),
    devices: devices.size,
    ips: ips.size,
  };
}

/** Магазини для вибору: «ЧО 5», «ЧО 22» — за номером. */
export function shopOptions(rows) {
  const byId = new Map((rows ?? []).filter(row => row.shop_id).map(row => [String(row.shop_id), shopText(row)]));
  return [...byId].map(([id, label]) => ({ id, label })).sort((a, b) => a.label.localeCompare(b.label, 'uk', { numeric: true }));
}

/** Звіт по магазинах: скільки людей у кожному, хто за посадами, скільки працювали. Спершу найбільші; без магазину — внизу. */
export function shopSummary(rows) {
  const groups = new Map();
  for (const row of rows ?? []) {
    const id = row.shop_id ? String(row.shop_id) : '';
    if (!groups.has(id)) groups.set(id, []);
    groups.get(id).push(row);
  }
  return [...groups].map(([id, people]) => {
    const { active, logins, actions } = teamTotals(people);
    return {
      id, label: id ? shopText(people.find(row => row.shop) ?? people[0]) : 'Без магазину',
      people: people.length, active, logins, actions,
      jobs: jobOptions(people).map(item => `${item.label} — ${item.count}`).join(', '),
      names: people.map(row => String(row.name || row.uid)).sort((a, b) => a.localeCompare(b, 'uk')).join(', '),
    };
  }).sort((a, b) => Number(!a.id) - Number(!b.id) || b.people - a.people || a.label.localeCompare(b.label, 'uk', { numeric: true }));
}

/** Аркуш «Магазини» для Excel. */
export function shopSheet(rows) {
  return {
    name: 'Магазини',
    rows: shopSummary(rows),
    columns: [
      { label: 'Магазин', get: row => row.label, width: 40 },
      { label: 'Людей', get: row => row.people },
      { label: 'Працювали за період', get: row => row.active },
      { label: 'Заходів', get: row => row.logins },
      { label: 'Дій', get: row => row.actions },
      { label: 'Посади', get: row => row.jobs, width: 50 },
      { label: 'Співробітники', get: row => row.names, width: 80 },
    ],
  };
}

/** Рядки журналу без повторів за key, від нових до старих. */
export function mergeLog(current, incoming) {
  const seen = new Set((current ?? []).map(row => row.key));
  return [...(current ?? []), ...(incoming ?? []).filter(row => row?.key && !seen.has(row.key) && seen.add(row.key))];
}

const SOURCE_TEXT = { app: 'Застосунок', security: 'Вхід / безпека', admin: 'Адмінка' };
const GROUP_TEXT = { scan: 'Скан', search: 'Пошук і товари', cart: 'Кошик і замовлення', print: 'Друк', screen: 'Екран', security: 'Вхід', admin: 'Адмінка' };
export const logKind = row => GROUP_TEXT[feedGroup(row)] ?? '';

/** Аркуш «Зведення» для Excel. */
export function summarySheet(rows) {
  return {
    name: 'Зведення',
    rows,
    columns: [
      { label: 'Співробітник', get: row => row.name ?? row.uid },
      { label: 'Посада', get: jobOf },
      { label: 'Магазин', get: shopText },
      { label: 'Стан', get: statusText },
      { label: 'Останній захід', get: row => dateTime(lastVisitAt(row)) },
      { label: 'Останній IP', get: lastIp },
      { label: 'Останній пристрій', get: lastDevice },
      { label: 'Заходів', get: visitCount },
      { label: 'Дій у застосунку', get: row => num(row.actions) },
      { label: 'Скани', get: row => num(row.scans) },
      { label: 'Пошук і товари', get: row => num(row.searches) },
      { label: 'Кошик', get: row => num(row.carts) },
      { label: 'Замовлення', get: row => num(row.orders) },
      { label: 'Друк цінників', get: row => num(row.prints) },
      { label: 'Дій в адмінці', get: row => num(row.admin_actions) },
      { label: 'Перша активність', get: row => dateTime(row.first_at) },
      { label: 'Остання активність', get: row => dateTime(row.last_at) },
      { label: 'Усі пристрої', get: row => row.devices ?? '', width: 50 },
      { label: 'Усі IP', get: row => row.ips ?? '', width: 40 },
      { label: 'Час заходів', get: row => visitList(row).map(item => dateTime(item.at)).join('; '), width: 60 },
    ],
  };
}

/** Аркуш «Заходи» для Excel: кожен захід окремим рядком — час, IP, пристрій. */
export function visitSheet(people) {
  return {
    name: 'Заходи',
    rows: people.flatMap(person => visitList(person).map(item => ({ ...item, person }))),
    columns: [
      { label: 'Дата й час', get: row => dateTime(row.at), width: 18 },
      { label: 'Співробітник', get: row => row.person.name ?? row.person.uid ?? '' },
      { label: 'Магазин', get: row => shopText(row.person) },
      { label: 'IP', get: row => row.ip ?? '', width: 18 },
      { label: 'Пристрій', get: row => row.device ?? '', width: 50 },
    ],
  };
}

/** Аркуш «Дії» для Excel: кожна подія окремим рядком. */
export function logSheet(rows, name = 'Дії') {
  return {
    name,
    rows,
    columns: [
      { label: 'Дата й час', get: row => dateTime(row.at, true), width: 20 },
      { label: 'Співробітник', get: row => row.name ?? row.uid ?? '' },
      { label: 'Магазин', get: shopText },
      { label: 'Джерело', get: row => SOURCE_TEXT[row.source] ?? row.source ?? '' },
      { label: 'Вид', get: logKind },
      { label: 'Дія', get: feedText, width: 60 },
      { label: 'Пристрій', get: row => row.device ?? '', width: 40 },
      { label: 'IP', get: row => row.ip ?? '', width: 18 },
    ],
  };
}

/** Назва файлу: «Співробітники 01.12.2026–08.12.2026.xlsx». */
export function exportName(prefix, range) {
  const from = dayText(kyivDay(range.from));
  const to = dayText(kyivDay(new Date(range.to.getTime() - 1)));
  const safe = String(prefix).replace(/[\\/:*?"<>|]+/g, ' ').replace(/\s+/g, ' ').trim();
  return `${safe} ${from === to ? from : `${from}–${to}`}.xlsx`;
}
