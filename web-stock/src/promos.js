// Акції мережі з Google-таблиці «Акції ЧО» — те саме джерело й ті самі правила, що в застосунку
// (shared/.../data/Promo.kt, app/.../data/PromoSheet.kt): для всієї мережі, лише для окремих ЧО чи лише онлайн.

/** Вкладка «Акції» таблиці як CSV (застосунок читає ту саму адресу). */
export const PROMO_SHEET_CSV = 'https://docs.google.com/spreadsheets/d/1G2AuB_eOTTqbe8Jp0X-sZvVjeXwwVmtGzfU6gEACC3I/export?format=csv&gid=0';
export const PROMO_SHEET_URL = 'https://docs.google.com/spreadsheets/d/1G2AuB_eOTTqbe8Jp0X-sZvVjeXwwVmtGzfU6gEACC3I/edit#gid=0';
/** Назва вкладки, якщо таблицю завантажили як .xlsx (Файл → Завантажити → Microsoft Excel). */
export const PROMO_SHEET_TAB = 'Акції';

const REQUIRED = ['Тема акції', 'Початок', 'Кінець', 'Статус'];
export const PROMO_DETAILS = ['Період у механіці', 'Днів до старту / кінця', 'Пріоритет', 'Умови',
  'Канали і магазини', 'Інші особливості', 'Артикулів', 'Дата листа'];
const DATE_COLUMNS = new Set(['Початок', 'Кінець', 'Дата листа']);

/** CSV як у застосунку: лапки, подвоєні лапки, \r\n. */
export function readCsv(text) {
  const csv = String(text).replace(/^﻿/, '');
  const records = [];
  let fields = [];
  let field = '';
  let quoted = false;
  const endField = () => { fields.push(field); field = ''; };
  const endRecord = () => { endField(); records.push(fields); fields = []; };
  for (let i = 0; i < csv.length; i++) {
    const c = csv[i];
    if (c === '"' && quoted) {
      if (csv[i + 1] === '"') { field += '"'; i++; } else quoted = false;
    } else if (c === '"' && field === '') quoted = true;
    else if (quoted) field += c;
    else if (c === ',') endField();
    else if (c === '\n') endRecord();
    else if (c === '\r') { if (csv[i + 1] === '\n') i++; endRecord(); }
    else field += c;
  }
  if (quoted) throw new Error('Незавершене поле CSV.');
  if (fields.length || field) endRecord();
  return records;
}

export const normalizeStoreCode = code => String(code).trim().replace(/^0+/, '') || '0';

const STORE_LIST = /Ч[ОO]\s*(\d{1,4}(?:\s*,\s*(?:Ч[ОO]\s*)?\d{1,4}(?!\d))*)/giu;

/** «лише магазини ЧО 13, 14» → ['13','14']; «10 магазинів ЧО (… ЧО 17, 74)» → ['17','74']; без номерів — null. */
export function promoStores(channels) {
  const codes = new Set();
  for (const match of String(channels ?? '').matchAll(STORE_LIST)) {
    for (const number of match[1].matchAll(/\d{1,4}/g)) codes.add(normalizeStoreCode(number[0]));
  }
  return codes.size ? [...codes] : null;
}

/** «Онлайн» без «офлайн» і без магазинів — акція лише на сайті. */
export function promoOnlineOnly(channels) {
  const t = String(channels ?? '').toLowerCase();
  return t.includes('онлайн') && !t.includes('офлайн') && !t.includes('магазин') && !t.includes('чо ');
}

/** Дата Excel (серійне число) → ДД.ММ.РРРР; текст лишається як є. */
function dateCell(value) {
  const text = String(value ?? '').trim();
  if (!/^\d{4,5}(?:\.0+)?$/.test(text)) return text;
  const day = new Date(Date.UTC(1899, 11, 30) + Math.round(Number(text)) * 86400000);
  const pad = n => String(n).padStart(2, '0');
  return `${pad(day.getUTCDate())}.${pad(day.getUTCMonth() + 1)}.${day.getUTCFullYear()}`;
}

/** «15.10.2026» → 20261015; інше — null. */
export function promoDate(text) {
  const m = /^(\d{2})\.(\d{2})\.(\d{4})$/.exec(String(text ?? '').trim());
  if (!m || +m[2] < 1 || +m[2] > 12 || +m[1] < 1 || +m[1] > 31) return null;
  return +m[3] * 10000 + +m[2] * 100 + +m[1];
}

/** Рядки таблиці (CSV або аркуш xlsx) → кампанії; заголовок — перший рядок з «Тема акції». */
export function parsePromoRows(rows) {
  const at = rows.findIndex(row => row.map(cell => String(cell ?? '').trim()).includes('Тема акції'));
  const columns = (rows[at] ?? []).map(cell => String(cell ?? '').trim());
  if (at < 0 || !REQUIRED.every(name => columns.includes(name))) {
    throw new Error('Це не таблиця акцій: потрібні колонки «Тема акції», «Початок», «Кінець», «Статус».');
  }
  return rows.slice(at + 1).flatMap(row => {
    const cell = name => {
      const value = String(row[columns.indexOf(name)] ?? '').trim();
      return DATE_COLUMNS.has(name) ? dateCell(value) : value;
    };
    const title = cell('Тема акції');
    if (!title) return [];
    const channels = cell('Канали і магазини');
    const stores = promoStores(channels);
    const onlineOnly = promoOnlineOnly(channels);
    return [{
      title, brand: cell('ТМ'), supplier: cell('Постачальник'), startsOn: cell('Початок'), endsOn: cell('Кінець'), status: cell('Статус'),
      details: PROMO_DETAILS.map(name => [name, cell(name)]).filter(([, value]) => value),
      channels, stores, onlineOnly, scope: onlineOnly ? 'online' : stores ? 'stores' : 'network',
    }];
  });
}

export const parsePromoSheet = csv => parsePromoRows(readCsv(csv));

/** «Діє» і сьогодні між початком і кінцем (today — РРРРММДД); без кінця — до розпродажу. */
export function promoActive(campaign, today) {
  if (campaign.status !== 'Діє') return false;
  const start = promoDate(campaign.startsOn);
  const end = promoDate(campaign.endsOn);
  return (start == null || start <= today) && (end == null || end >= today);
}

/** Чи діє акція в магазині ЧО [code]; код невідомий — лише акції для всієї мережі (як appliesTo). */
export function promoAppliesTo(campaign, code) {
  if (campaign.onlineOnly) return false;
  if (!campaign.stores) return true;
  return code != null && campaign.stores.includes(normalizeStoreCode(code));
}

/** Сьогодні за Києвом як РРРРММДД. */
export function kyivToday(now = new Date()) {
  return Number(now.toLocaleDateString('sv-SE', { timeZone: 'Europe/Kyiv' }).replace(/-/g, ''));
}

/**
 * Відбір для екрана: scope — '' | 'network' | 'stores' | 'online'; when — '' | 'active' | 'planned' | 'ended';
 * code — «що бачить ЧО NN»; query — у назві, ТМ, постачальнику. Чинні — першими, далі за кінцем.
 */
export function filterPromos(list, { scope = '', when = '', code = '', query = '' } = {}, today = kyivToday()) {
  const term = query.trim().toLowerCase();
  const state = campaign => (promoActive(campaign, today) ? 'active' : campaign.status === 'Заплановано' ? 'planned' : 'ended');
  return list
    .filter(campaign => !scope || campaign.scope === scope)
    .filter(campaign => !when || state(campaign) === when)
    .filter(campaign => !code || promoAppliesTo(campaign, code))
    .filter(campaign => !term || [campaign.title, campaign.brand, campaign.supplier].some(text => text.toLowerCase().includes(term)))
    .map(campaign => ({ ...campaign, state: state(campaign) }))
    .sort((a, b) => ['active', 'planned', 'ended'].indexOf(a.state) - ['active', 'planned', 'ended'].indexOf(b.state)
      || (promoDate(a.endsOn) ?? 99999999) - (promoDate(b.endsOn) ?? 99999999));
}

/** Лічильники для чипів: уся мережа / окремі ЧО / лише онлайн — серед чинних. */
export function promoCounts(list, today = kyivToday()) {
  const active = list.filter(campaign => promoActive(campaign, today));
  return {
    all: list.length, active: active.length,
    network: active.filter(c => c.scope === 'network').length,
    stores: active.filter(c => c.scope === 'stores').length,
    online: active.filter(c => c.scope === 'online').length,
  };
}
