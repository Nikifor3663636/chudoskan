import { outcomeText, securityTitle } from './security.js';

const by = (key, label, get = row => row[key]) => ({ key, label, get });
/** Колонка, якої немає в таблиці бази: значення додає enrichRows. */
const extra = (key, label, get) => ({ ...by(key, label, get), virtual: true });
const total = row => Object.values(row.q ?? {}).reduce((sum, qty) => sum + qty, 0);

/** Тип пристрою в «Доступ пристроїв» (device_enrollments.purpose); 4 — iPhone з ключем входу (Face ID). */
export const DEVICE_KINDS = { 1: 'Android', 2: 'Адмінка', 3: 'Принтер', 4: 'iPhone' };

export const adminSections = {
  products: {
    title: 'Товари', sub: 'Назви й коди — з 1С, кількість — по всій мережі', placeholder: 'Назва товару', table: 'stock', search: 'name', order: 'barcode',
    columns: [by('name', 'Товар'), by('article', 'Артикул'), by('barcode', 'Штрихкод'), by('code', 'Код 1С'), by('q', 'У мережі', total)],
  },
  // «Товари» з чипом «Акції» / «Новинки»: чинні списки з імпорту (product_highlights); у меню не показується.
  highlights: {
    title: 'Товари', sub: 'Чинні акції й новинки з імпорту 1С', placeholder: 'Назва товару', table: 'product_highlights',
    search: 'name', order: 'name', tie: 'barcode', hidden: true,
    columns: [by('name', 'Товар'), by('article', 'Артикул'), by('barcode', 'Штрихкод'), by('promo_price', 'Акційна ціна'),
      extra('period', 'Період', periodText), extra('q', 'У мережі', row => (row.q == null ? null : total(row)))],
    fields: ['kind', 'starts_on', 'ends_on'],
  },
  shops: {
    title: 'Магазини', sub: 'Магазини мережі й склади 1С', placeholder: 'Адреса магазину', table: 'shops', search: 'address', order: 'id',
    columns: [by('address', 'Адреса'), extra('city', 'Місто'), by('code1c', 'Склад 1С'),
      extra('staff', 'Співробітники'), extra('printers', 'Принтери')],
    fields: ['id', 'region'],
  },
  staff: {
    title: 'Співробітники', placeholder: 'Ім’я, телефон, магазин', table: 'users', search: 'name', order: 'uid',
    columns: [by('name', 'Співробітник'), by('shop', 'Магазин'), by('job_title', 'Посада', row =>
      JOB_TITLES[row.job_title] ?? (JOB_TITLES[row.requested_job_title] ? `В анкеті: ${JOB_TITLES[row.requested_job_title]}` : null)),
      by('admin', 'Роль', staffRole), by('approved', 'Статус', staffStatus),
      extra('seen', 'Останній вхід', row => (row.seen === undefined ? null : lastSeenText(row.seen)))],
    fields: ['uid', 'phone', 'shop_id', 'stock_admin', 'super_admin', 'blocked', 'requested_job_title'],
    shopField: 'shop_id',
  },
  passwords: {
    title: 'Запити пароля', sub: 'Співробітник забув пароль і лишив запит на екрані входу', placeholder: 'Телефон',
    table: 'password_requests', search: 'phone', order: 'created_at', tie: 'id', descending: true,
    columns: [extra('who', 'Співробітник', row => row.who), by('phone', 'Телефон'),
      by('shop_id', 'Магазин', row => row.shop ?? row.shop_id), by('created_at', 'Надіслано'),
      by('status', 'Стан', row => ({ new: 'Новий', allowed: 'Чекає новий пароль', done: 'Скинуто', rejected: 'Відхилено' })[row.status])],
    fields: ['id', 'self_service'],
    shopField: 'shop_id',
  },
  printers: {
    title: 'Принтери', sub: 'Мережеві принтери магазинів і Godex через комп’ютер', placeholder: 'Модель принтера', table: 'printers', search: 'model', order: 'shop_id', tie: 'id',
    columns: [by('name', 'Назва'), by('model', 'Модель'), by('shop_id', 'Магазин', row => row.shop ?? row.shop_id),
      by('kind', 'Формат', row => row.kind === 'a4' ? 'A4' : '40×24'),
      by('transport', 'Підключення', row => TRANSPORTS[row.transport] ?? row.transport),
      extra('state', 'Стан', row => row.state?.text), extra('queue', 'Черга', row => row.state?.queue)],
    fields: ['id', 'agent_id', 'last_seen'],
    shopField: 'shop_id',
  },
  devices: {
    title: "Комп'ютери", sub: 'Комп’ютери з програмою «ЧудоСкан Друк» для Godex', placeholder: 'Назва комп’ютера', table: 'devices', search: 'name', order: 'uid',
    columns: [by('name', 'Назва'), by('shop_id', 'Магазин', row => row.shop ?? row.shop_id), by('paired_at', 'Підключено')],
    fields: ['uid'],
    shopField: 'shop_id',
  },
  deviceAccess: {
    title: 'Доступ пристроїв', table: 'device_access', search: 'name', order: 'requested_at', tie: 'id', descending: true,
    columns: [by('id', 'Запит'), by('name', "Ім’я"), by('uid', 'Обліковий запис'),
      by('purpose', 'Тип', row => DEVICE_KINDS[row.purpose]),
      by('status', 'Стан', row => ({ pending: 'Очікує', approved: 'Підтверджено', blocked: 'Заблоковано', replaced: 'Замінено' })[row.status]),
      by('requested_at', 'Подано'), by('request_ip', 'IP запиту'), by('last_ip', 'IP останнього входу'), by('seen_at', 'Останній вхід')],
  },
  security: {
    title: 'Події безпеки', sub: 'Входи, реєстрації, зміни доступу — записує сама база', placeholder: 'Код події, напр. session',
    table: 'security_events', search: 'action', order: 'id', descending: true,
    columns: [by('at', 'Час'), extra('who', 'Хто', row => row.who ?? row.by_uid), by('action', 'Подія', row => securityTitle(row.action)),
      extra('whom', 'Кого / що', row => row.whom ?? row.target), by('shop_id', 'Магазин', row => row.shop ?? row.shop_id),
      by('ip', 'IP'), by('outcome', 'Результат', row => outcomeText(row.outcome))],
    fields: ['by_uid', 'target'],
    shopField: 'shop_id',
  },
  audit: {
    title: 'Журнал дій', sub: 'Хто й що змінив в адмінці та застосунку', placeholder: 'Код дії, напр. approve', table: 'admin_log', search: 'action', order: 'id', descending: true,
    columns: [by('at', 'Час'), extra('who', 'Хто', row => row.who ?? row.by_uid), by('action', 'Дія', row => auditTitle(row.action)),
      extra('whom', 'Кого', row => row.whom ?? row.target), by('details', 'Подробиці', row => detailsText(row.details)),
      by('shop_id', 'Магазин', row => row.shop ?? row.shop_id)],
    fields: ['by_uid', 'target'],
    shopField: 'shop_id',
  },
};

// Телефон і IP (міграція device_trust): модель — із застосунку з підтвердженим ключем, IP — із сесії телефону.
{
  const { deviceAccess, security, audit } = adminSections;
  deviceAccess.columns.splice(3, 0, by('device', 'Телефон'));
  deviceAccess.columns.push(by('enforced', 'Лише з телефону', row => row.enforced ? 'Так' : 'Ні'),
    by('device_owner', 'Телефон уже в', row => row.device_owner || null));
  security.columns.splice(security.columns.findIndex(column => column.key === 'ip') + 1, 0, by('device', 'Телефон'));
  audit.columns.push(by('ip', 'IP'), by('device', 'Телефон'));
}

export const PAGE_SIZE = 30;

const TRANSPORTS = { tcp: 'Мережа', agent: 'Через комп’ютер', usb: 'USB' };

function staffStatus(row) {
  if (row.blocked) return 'Заблоковано';
  return row.approved ? 'Активний' : 'Очікує';
}

/**
 * Дії меню «⋯» для рядка «Співробітники». me — {uid, superAdmin}.
 * Себе не змінюють; адміна мережі змінює лише адмін мережі; роль адміна — лише підтвердженим.
 */
export function staffActions(row, me) {
  if (!row || row.uid === me.uid || (row.super_admin && !me.superAdmin)) return [];
  const manage = me.shopAdmin || me.superAdmin;
  const block = defaultPerms(me.jobTitle).has('block_staff')
    && (me.superAdmin || (me.shopId && me.shopId === row.shop_id))
    && (!row.admin || manage);
  if (row.blocked) return block ? ['unblock'] : [];
  const actions = [];
  if (manage && !row.approved) actions.push('approve');
  else if (manage && !row.super_admin) actions.push(row.admin ? 'dropAdmin' : 'makeAdmin');
  if (block) actions.push('block');
  return actions;
}

/** Що записати в users для дії зі staffActions; changedAt — ISO-час. */
export function staffPatch(action, meUid, changedAt) {
  const approve = { approved: true, approved_by: meUid, changed_at: changedAt };
  return {
    approve,
    unblock: { ...approve, blocked: false },
    block: { blocked: true, approved: false, admin: false, changed_at: changedAt },
    makeAdmin: { admin: true, changed_at: changedAt },
    dropAdmin: { admin: false, changed_at: changedAt },
  }[action];
}

/** «Останній вхід»: «щойно», «N хв тому», «сьогодні о 09:15», «вчора», дата або «Не входив». */
export function lastSeenText(value, now = Date.now()) {
  const at = Date.parse(value ?? '');
  if (!Number.isFinite(at)) return 'Не входив';
  const minutes = Math.floor((now - at) / 60000);
  if (minutes < 1) return 'щойно';
  if (minutes < 60) return `${minutes} хв тому`;
  const day = date => new Date(date).toLocaleDateString('uk-UA', { timeZone: 'Europe/Kyiv' });
  const time = new Date(at).toLocaleTimeString('uk-UA', { timeZone: 'Europe/Kyiv', hour: '2-digit', minute: '2-digit' });
  if (day(at) === day(now)) return `сьогодні о ${time}`;
  if (day(at) === day(now - 86400000)) return `вчора о ${time}`;
  return new Date(at).toLocaleDateString('uk-UA', { timeZone: 'Europe/Kyiv', day: '2-digit', month: '2-digit', year: 'numeric' });
}

function staffRole(row) {
  if (row.super_admin) return 'Адмін мережі';
  if (row.stock_admin) return 'Адмін залишків';
  if (row.admin) return 'Адмін магазину';
  return 'Консультант';
}

/** Посада (users.job_title, міграції staff_position і staff_permissions). */
export const JOB_TITLES = { manager: 'Керуючий', senior: 'Заступник', cashier: 'Касир', seller: 'Продавець-консультант' };

/** Права за функціями (staff_permissions.perm) — у порядку, як у картці співробітника. */
export const PERMISSIONS = [
  ['scan', 'Сканування й пошук товару'],
  ['stock_own', 'Залишки свого магазину'],
  ['stock_network', 'Залишки всієї мережі'],
  ['cart', 'Кошик покупця'],
  ['cashier', 'Каса: «Показати касиру»'],
  ['orders_pick', 'Збирати замовлення'],
  ['orders_issue', 'Видавати замовлення'],
  ['print_single', 'Друк цінника'],
  ['print_batch', 'Пакетний друк цінників'],
  ['offline', 'Робота без інтернету'],
  ['printers', 'Принтери магазину'],
  ['shop_team', 'Колектив магазину'],
  ['block_staff', 'Блокувати співробітників'],
];

export function defaultPerms(job) {
  const common = ['scan', 'cart', 'cashier', 'orders_pick', 'orders_issue', 'print_single', 'offline', 'printers', 'shop_team'];
  return new Set(['manager', 'senior'].includes(job) ? [...common, 'block_staff'] : common);
}

export function permissionRows(job, approved = true) {
  const base = defaultPerms(job);
  return PERMISSIONS.map(([perm, label]) => ({ perm, label, allowed: approved && base.has(perm) }));
}

/** Назви дій журналу — як у застосунку (ShopAdminRules.LOG_TITLES) плюс дії вебадмінки й бази. */
export const AUDIT_TITLES = {
  approve: 'Підтверджено анкету', reject: 'Відхилено анкету', makeAdmin: 'Призначено адміном', removeAdmin: 'Знято адміна',
  transfer: 'Переведено в інший магазин', disable: 'Вимкнено доступ', block: 'Заблоковано', unblock: 'Розблоковано',
  passwordReset: 'Скинуто пароль', passwordResetAllow: 'Дозволено придумати новий пароль', passwordSelfSet: 'Співробітник задав новий пароль', passwordReject: 'Відхилено запит пароля',
  pairPc: 'Підключено комп’ютер', devicePair: 'Підключено комп’ютер', unpairPc: 'Відключено комп’ютер',
  linkStore: 'Прив’язано склад 1С', printerRename: 'Перейменовано принтер', printerDelete: 'Видалено принтер', actAs: 'Адмін мережі працював у магазині', jobTitle: 'Змінено посаду',
  stockImport: 'Завантажено залишки', 'staff.permission': 'Змінено право', 'staff.access': 'Змінено доступ',
  'device.oneAccount': 'Один телефон — один обліковий запис', 'device.required': 'Лише з прив’язаного телефону', 'device.policy': 'Прив’язка телефонів для мережі', 'stock.counts': 'Кількість у залишках для співробітників', 'network.maintenance': 'Технічна перерва', 'staff.notice': 'Повідомлення співробітникам', 'stock.storePrices': 'Ціна магазину для співробітників', 'staff.stockCounts': 'Кількість у залишках співробітнику', 'staff.highlightCounts': 'Кількість новинок і акцій співробітнику', 'device.exempt': 'Виняток для браузера',
  'staff.name': 'Змінено ПІБ', 'team.view': 'Відкрито звіт «Співробітники»',
};

export const auditTitle = action => AUDIT_TITLES[action] ?? action ?? '';

const PERMISSION_LABELS = Object.fromEntries(PERMISSIONS);

/** details журналу: {"text": …}, право, доступ або будь-що інше як текст. */
export function detailsText(details) {
  if (details == null) return '';
  if (typeof details !== 'object') return String(details);
  if (typeof details.text === 'string' && !('on' in details)) return details.text;
  if ('enforce_all' in details) return details.enforce_all ? 'увімкнено для всієї мережі' : 'вимкнено для мережі';
  if ('on' in details && !('perm' in details)) return (details.on ? 'увімкнено' : 'вимкнено') + (details.text ? ` · ${details.text}` : '');
  if ('perm' in details) {
    const state = details.allowed == null ? 'як у посади' : details.allowed ? 'дозволено' : 'заборонено';
    return `${PERMISSION_LABELS[details.perm] ?? details.perm}: ${state}`;
  }
  if ('leadership' in details || 'audit_access' in details) {
    const yes = value => (value ? 'так' : 'ні');
    return [details.leadership != null && `Керівництво: ${yes(details.leadership)}`,
      details.audit_access != null && `журнал магазину: ${yes(details.audit_access)}`].filter(Boolean).join(', ');
  }
  if ('visible' in details) return details.visible ? 'показувати' : 'приховати';
  if ('from' in details && 'to' in details) return `«${details.from || '—'}» → «${details.to}»`;
  return JSON.stringify(details);
}

/** ПІБ з поля вводу: зайві пробіли прибрано (як робить сервер, set_staff_name). */
export const cleanStaffName = value => String(value ?? '').replace(/\s+/gu, ' ').trim();

/** Що не так з ПІБ; '' — можна зберігати. */
export function staffNameError(value) {
  const name = cleanStaffName(value);
  if (name.length < 2) return 'Введіть прізвище та ім’я.';
  if (name.length > 200) return 'Задовге ПІБ — до 200 символів.';
  return '';
}

/** Останній вхід з iPhone / веб-версії серед подій картки: { at, ip, device } або null. */
export function lastAppLogin(sessions) {
  return (sessions ?? []).find(item => item?.action === 'session.app') ?? null;
}

/** Дія з меню «⋯» → код у журналі (як в Android). */
export const STAFF_LOG = { approve: 'approve', unblock: 'unblock', block: 'block', makeAdmin: 'makeAdmin', dropAdmin: 'removeAdmin' };

/** Помилка функції reset-password → зрозумілий текст (як ShopAdminRules.resetError). */
export function resetErrorText(status, error) {
  if (error === 'no_employee' || error === 'no such employee in this shop') return 'Співробітника з цим номером у цьому магазині немає. Відхиліть запит.';
  if (error === 'closed' || error === 'request is closed') return 'Запит уже закрито.';
  if (status === 401 || status === 403 || error === 'forbidden') return 'Немає прав скинути цей пароль.';
  return `Не вдалося скинути пароль (${status || 'немає зв’язку'}). Спробуйте ще раз.`;
}

/** Київський день 'YYYY-MM-DD' — магазинний день мережі. */
export const kyivDay = (ms = Date.now()) => new Date(ms).toLocaleDateString('sv-SE', { timeZone: 'Europe/Kyiv' });

/** Залишки не з поточного дня магазину: попередження адміну мережі на «Огляді». Немає дати — не попереджаємо. */
export function stockStale(updatedAt, now = Date.now()) {
  const at = Date.parse(updatedAt ?? '');
  if (!Number.isFinite(at)) return false;
  return kyivDay(at) !== kyivDay(now);
}

/** Хто відкриває /team/: team_access() = network | shop | none; без відповіді сервера — ті самі поля users. */
export function canOpenTeamReport(account) {
  if (!account) return false;
  if (account.teamAccess === 'network' || account.teamAccess === 'shop') return true;
  if (account.teamAccess === 'none') return false;
  if (account.superAdmin || account.leadership) return true;
  return Boolean(account.auditAccess) && ['manager', 'senior'].includes(account.jobTitle) && Boolean(account.shopId);
}

export function canViewSection(key, account) {
  if (key === 'team') return canOpenTeamReport(account);
  if (['audit', 'security', 'deviceAccess', 'online', 'settings', 'feed', 'notices', 'orders'].includes(key)) return account.superAdmin;
  if (key === 'history' || ['stock', 'new', 'promo', 'nomenclature', 'prices'].includes(key)) return account.canImport;
  if (key === 'staff') return account.superAdmin || account.shopAdmin || defaultPerms(account.jobTitle).has('block_staff');
  if (['printers', 'devices', 'passwords', 'overview'].includes(key)) return account.superAdmin || account.shopAdmin;
  return account.canImport || account.shopAdmin;
}

/** Чип «Акції» / «Новинки» у «Товари» читає іншу таблицю. */
export function sectionKey(key, status = '') {
  return key === 'products' && ['promo', 'new'].includes(status) ? 'highlights' : key;
}

/** «від 01.12 до 31.12», «до 31.12», «від 01.12»; дати з бази — РРРР-ММ-ДД. */
export function periodText(row) {
  const day = value => (/^\d{4}-\d{2}-\d{2}/.test(value ?? '') ? `${value.slice(8, 10)}.${value.slice(5, 7)}` : '');
  const from = day(row.starts_on);
  const to = day(row.ends_on);
  return [from && `від ${from}`, to && `до ${to}`].filter(Boolean).join(' ') || 'Без строку';
}

export function adminQuery(client, key, search, offset, status = '', shop = '', sort = null) {
  const section = adminSections[sectionKey(key, status)];
  const keys = [...section.columns.filter(column => !column.virtual).map(column => column.key), ...(section.fields ?? [])];
  let query = client.from(section.table).select([...new Set(keys)].join(','), { count: 'exact' });
  if (search) {
    const pattern = '%' + search.replace(/[\\%_]/g, '\\$&') + '%';
    if (key === 'staff') {
      const operand = '"' + pattern.replace(/[\\"]/g, '\\$&') + '"';
      query = query.or(['name', 'phone', 'shop'].map(field => field + '.ilike.' + operand).join(','));
    } else query = query.ilike(section.search, pattern);
  }
  // Адмінів мережі в «Співробітники» не показуємо (власник просив) — їх видно в «Онлайн і прив’язка».
  if (key === 'staff') query = query.eq('super_admin', false);
  if (key === 'staff' && status === 'approved') query = query.eq('approved', true);
  if (key === 'staff' && status === 'pending') query = query.eq('approved', false).eq('blocked', false);
  if (key === 'staff' && status === 'blocked') query = query.eq('blocked', true);
  if (key === 'deviceAccess' && ['pending', 'approved', 'blocked'].includes(status)) query = query.eq('status', status);
  if (key === 'passwords') query = query.eq('status', ['allowed', 'done', 'rejected'].includes(status) ? status : 'new');
  if (shop && section.shopField) query = query.eq(section.shopField, shop);
  if (sectionKey(key, status) === 'highlights') query = query.eq('kind', status);
  if (sort && sortable(section, sort.key)) query = query.order(sort.key, { ascending: !sort.desc, nullsFirst: false });
  query = query.order(section.order, { ascending: !section.descending });
  if (section.tie) query = query.order(section.tie);
  return query.range(offset, offset + PAGE_SIZE - 1);
}

/** Лічильник у бічному меню: товари й магазини — сірим, анкети на підтвердження — акцентом. */
export function navCount(key, counts) {
  const value = { products: counts.products, shops: counts.shops, printers: counts.printers, staff: counts.pending, passwords: counts.passwords }[key];
  if (!value) return null;
  return { text: new Intl.NumberFormat('uk-UA').format(value).replace(/\s/g, ' '), attention: key === 'staff' || key === 'passwords' };
}

/** «ЧО 22 Одеса · ТРЦ Gagarin Plaza» → два рядки, як у таблиці дизайну. */
export function shopLines(shop) {
  const text = String(shop ?? '').trim();
  const at = text.indexOf(' · ');
  return at < 0 ? [text, ''] : [text.slice(0, at), text.slice(at + 3)];
}

/** CSV для «Експорт»: розділювач «;» (Excel в українській локалі), лапки за потреби, BOM для кирилиці. */
export function toCsv(columns, rows) {
  const cell = value => {
    const text = value == null ? '' : String(value);
    return /[";\n\r]/.test(text) ? '"' + text.replace(/"/g, '""') + '"' : text;
  };
  const lines = [columns.map(column => cell(column.label)).join(';'),
    ...rows.map(row => columns.map(column => cell(column.get(row))).join(';'))];
  return '﻿' + lines.join('\r\n');
}

/** Палітра «Перейти до…»: розділи, назва яких містить запит (без регістру). */
export function commandMatches(items, query) {
  const q = String(query ?? '').trim().toLocaleLowerCase('uk');
  return q ? items.filter(item => item.label.toLocaleLowerCase('uk').includes(q)) : items;
}

/** Комп’ютер друку шле сигнал щохвилини; без сигналу 3 хв — вважаємо офлайн. */
export const AGENT_STALE_MS = 3 * 60 * 1000;

function ago(ms) {
  const minutes = Math.max(1, Math.round(ms / 60000));
  if (minutes < 60) return `${minutes} хв тому`;
  const hours = Math.round(minutes / 60);
  if (hours < 48) return `${hours} год тому`;
  return `${Math.round(hours / 24)} дн тому`;
}

/**
 * Стан принтера для таблиці. Godex через комп’ютер — за сигналом програми «ЧудоСкан Друк» (agents);
 * мережевий принтер — коли на ньому востаннє друкували з телефона (printers.last_seen).
 */
export function printerState(printer, agent, now = Date.now()) {
  if (printer.transport === 'agent') {
    if (!agent) return { kind: 'offline', text: 'Комп’ютер не підключено', queue: null };
    const seen = Date.parse(agent.last_seen);
    const fresh = agent.online === true && Number.isFinite(seen) && now - seen <= AGENT_STALE_MS;
    const queue = Number.isFinite(agent.queue) ? agent.queue : null;
    if (fresh) return { kind: agent.last_error ? 'error' : 'online', text: agent.last_error ? `Онлайн · ${agent.last_error}` : 'Онлайн', queue };
    return { kind: 'offline', text: Number.isFinite(seen) ? `Офлайн · ${ago(now - seen)}` : 'Офлайн', queue };
  }
  const seen = Date.parse(printer.last_seen);
  return { kind: 'network', text: Number.isFinite(seen) ? `Друкував ${ago(now - seen)}` : '—', queue: null };
}

/** Магазини: місто (зі складу 1С, інакше регіон), кількість активних співробітників і принтерів. */
export function shopStats(shops, users, printers, stores) {
  const tally = (list, ok = () => true) => list.reduce(
    (map, row) => (ok(row) ? map.set(row.shop_id, (map.get(row.shop_id) ?? 0) + 1) : map), new Map());
  const staff = tally(users, user => user.approved === true);
  const devices = tally(printers);
  const city = new Map(stores.filter(store => store.shop_id && store.city).map(store => [store.shop_id, store.city]));
  return shops.map(shop => ({
    ...shop, city: city.get(shop.id) || shop.region || '', staff: staff.get(shop.id) ?? 0, printers: devices.get(shop.id) ?? 0,
  }));
}

/** Дочитує дані для віртуальних колонок розділу — лише для рядків поточної сторінки. */
export async function enrichRows(client, key, rows, now = Date.now()) {
  const data = response => { if (response.error) throw response.error; return response.data ?? []; };
  if (key === 'shops' && rows.length) {
    const ids = rows.map(row => row.id);
    const [users, printers, stores] = await Promise.all([
      client.from('users').select('shop_id,approved').in('shop_id', ids).then(data),
      client.from('printers').select('shop_id').in('shop_id', ids).then(data),
      client.from('stores').select('shop_id,city').in('shop_id', ids).then(data),
    ]);
    return shopStats(rows, users, printers, stores);
  }
  if (key === 'staff' && rows.length) {
    // «Останній вхід» — додаткове: якщо не вдалося, таблиця все одно показується (колонка «—»).
    const seen = await client.rpc('staff_last_seen', { p_uids: rows.map(row => row.uid) })
      .then(data, () => null).catch(() => null);
    if (!Array.isArray(seen)) return rows;
    const byUid = new Map(seen.map(item => [item.uid, item.seen_at]));
    return rows.map(row => ({ ...row, seen: byUid.get(row.uid) ?? null }));
  }
  if ((key === 'audit' || key === 'security') && rows.length) {
    // Імена й магазини — додаткове: не вдалося, то коди (uid, id магазину), як раніше.
    const uids = [...new Set(rows.flatMap(row => [row.by_uid, row.target]).filter(Boolean))];
    const shopIds = [...new Set(rows.map(row => row.shop_id).filter(Boolean))];
    const [users, shops] = await Promise.all([
      client.from('users').select('uid,name').in('uid', uids).then(data, () => []).catch(() => []),
      shopIds.length ? client.from('shops').select('id,address').in('id', shopIds).then(data, () => []).catch(() => []) : [],
    ]);
    const name = new Map(users.filter(user => user.name).map(user => [user.uid, user.name]));
    const shop = new Map(shops.map(item => [item.id, shopLines(item.address)[0]]));
    return rows.map(row => ({ ...row, who: name.get(row.by_uid), whom: name.get(row.target), shop: shop.get(row.shop_id) }));
  }
  if (key === 'passwords' && rows.length) {
    const phones = [...new Set(rows.map(row => row.phone))];
    const users = await client.from('users').select('uid,name,phone,shop_id').in('phone', phones).then(data, () => []).catch(() => []);
    // Магазини запитів і ті, де номер зареєстрований насправді, — щоб назвати «інший магазин».
    const shopIds = [...new Set([...rows.map(row => row.shop_id), ...users.map(user => user.shop_id)].filter(Boolean))];
    const shops = await client.from('shops').select('id,address').in('id', shopIds).then(data, () => []).catch(() => []);
    const shop = new Map(shops.map(item => [item.id, shopLines(item.address)[0]]));
    return rows.map(row => {
      const user = users.find(item => item.phone === row.phone && item.shop_id === row.shop_id);
      if (user) return { ...row, who: user.name || 'Без імені', uid: user.uid, shop: shop.get(row.shop_id) };
      const elsewhere = users.find(item => item.phone === row.phone);
      const hint = elsewhere
        ? `Номер зареєстрований у магазині «${shop.get(elsewhere.shop_id) ?? elsewhere.shop_id ?? '—'}». Пароль скидається лише там: відхиліть запит і попросіть надіслати його, вибравши цей магазин.`
        : 'Номер ще не реєструвався — скидати нічого. Відхиліть запит і попросіть пройти «Реєстрацію» (ім’я, телефон, свій пароль, магазин), потім підтвердіть анкету.';
      return { ...row, who: elsewhere ? `${elsewhere.name || 'Без імені'} · інший магазин` : 'Не зареєстрований', hint, uid: null, shop: shop.get(row.shop_id) };
    });
  }
  if (key === 'devices' && rows.length) {
    const shopIds = [...new Set(rows.map(row => row.shop_id))];
    const shops = await client.from('shops').select('id,address').in('id', shopIds).then(data, () => []).catch(() => []);
    const name = new Map(shops.map(shop => [shop.id, shopLines(shop.address)[0]]));
    return rows.map(row => ({ ...row, shop: name.get(row.shop_id) }));
  }
  if (key === 'highlights' && rows.length) {
    const barcodes = [...new Set(rows.map(row => row.barcode).filter(Boolean))];
    const stock = barcodes.length ? data(await client.from('stock').select('barcode,q').in('barcode', barcodes)) : [];
    const byBarcode = new Map(stock.map(item => [item.barcode, item.q]));
    return rows.map(row => ({ ...row, q: byBarcode.get(row.barcode) ?? null }));
  }
  if (key === 'printers' && rows.length) {
    const ids = [...new Set(rows.filter(row => row.transport === 'agent' && row.agent_id).map(row => row.agent_id))];
    const shopIds = [...new Set(rows.map(row => row.shop_id))];
    const [agents, shops] = await Promise.all([
      ids.length ? client.from('agents').select('uid,online,last_seen,queue,last_error').in('uid', ids).then(data) : [],
      client.from('shops').select('id,address').in('id', shopIds).then(data),
    ]);
    const byUid = new Map(agents.map(agent => [agent.uid, agent]));
    const shopName = new Map(shops.map(shop => [shop.id, shopLines(shop.address)[0]]));
    return rows.map(row => ({ ...row, shop: shopName.get(row.shop_id) || row.shop_id, state: printerState(row, byUid.get(row.agent_id), now) }));
  }
  return rows;
}

/**
 * Підозріло малий звіт: товарів на ≥ 30% менше, ніж у попередньому завершеному завантаженні.
 * uploads — завершені завантаження від нових до старих. Повертає відсоток або null.
 */
export function importDrop(uploads, threshold = 0.3) {
  const [last, previous] = uploads ?? [];
  if (!last || !previous || !(previous.rows_total > 0)) return null;
  const drop = (previous.rows_total - last.rows_total) / previous.rows_total;
  return drop >= threshold ? Math.round(drop * 100) : null;
}

// ---------- Картка товару: фото й ціна з сайту, залишки по магазинах ----------

/** Посередник сайту (proxy/): на Cloudflare Pages — той самий домен, інакше — окремий воркер. */
export function proxyBase(hostname = globalThis.location?.hostname ?? '', origin = globalThis.location?.origin ?? '') {
  return hostname.endsWith('.pages.dev') ? `${origin}/proxy` : 'https://chudoskan-proxy.chudoskan.workers.dev';
}

const SITE_FIELDS = 'id external_id name url_key url_suffix stock_status '
  + 'price_range{minimum_price{regular_price{value} final_price{value} discount{percent_off}}} small_image{url}';

/** Тіло пошуку Magento GraphQL (як core/src/graphql.rs build_search_body). */
export function siteSearchBody(query, pageSize = 5) {
  return JSON.stringify({
    query: `query($q:String!,$n:Int!){products(search:$q,pageSize:$n){items{${SITE_FIELDS}}}}`,
    variables: { q: String(query), n: pageSize },
  });
}

/**
 * Товар сайту для рядка 1С: точний збіг «Артикул» = external_id; інакше, якщо шукали за штрихкодом
 * і сайт знайшов рівно один товар, — він. Повертає {name, url, image, price, oldPrice, discount, inStock} або null.
 */
export function siteProduct(json, { article = '', byBarcode = false } = {}) {
  const items = json?.data?.products?.items ?? [];
  const exact = article && items.find(item => String(item.external_id ?? '').trim() === String(article).trim());
  const item = exact || (byBarcode && items.length === 1 ? items[0] : null);
  if (!item) return null;
  const money = item.price_range?.minimum_price ?? {};
  const price = money.final_price?.value ?? null;
  const regular = money.regular_price?.value ?? null;
  const image = item.small_image?.url;
  return {
    name: item.name ?? '',
    url: item.url_key ? `https://chudo-ostriv.com.ua/ua/${item.url_key}${item.url_suffix ?? '.html'}` : null,
    image: image && !image.includes('/placeholder/') ? image : null,
    price,
    oldPrice: regular != null && price != null && regular > price ? regular : null,
    discount: Math.round(money.discount?.percent_off ?? 0) || null,
    inStock: item.stock_status === 'IN_STOCK',
  };
}

/**
 * Залишки товару по магазинах: q — {"<код складу 1С>": кількість}; stores — {code, name, city, shop_id};
 * shops — {id, address}. Від більшого до меншого, нулі — окремим лічильником.
 */
export function stockByShop(q, stores = [], shops = []) {
  const store = new Map(stores.map(item => [item.code, item]));
  const address = new Map(shops.map(item => [item.id, item.address]));
  const rows = Object.entries(q ?? {}).map(([code, qty]) => {
    const info = store.get(code) ?? {};
    const [name, mall] = shopLines(address.get(info.shop_id) || info.name || `Склад ${code}`);
    return { code, name, mall, city: info.city ?? '', qty: Number(qty) || 0 };
  });
  const present = rows.filter(row => row.qty > 0).sort((a, b) => b.qty - a.qty || a.name.localeCompare(b.name, 'uk'));
  return { rows: present, total: present.reduce((sum, row) => sum + row.qty, 0), empty: rows.length - present.length };
}

/** Чи можна сортувати базою за колонкою: справжня колонка таблиці, не обчислена й не jsonb (залишки q, details). */
export function sortable(section, key) {
  const column = section?.columns.find(item => item.key === key);
  return Boolean(column && !column.virtual && !['q', 'details'].includes(key));
}

/** Клік по заголовку: нова колонка — за зростанням, та сама — навпаки, третій клік — як було. */
export function nextSort(current, key) {
  if (!current || current.key !== key) return { key, desc: false };
  return current.desc ? null : { key, desc: true };
}

/** Перевід співробітника в інший магазин (як TRANSFER в Android): права адміна старого магазину знімаються. */
export function transferPatch(shop, meUid) {
  return { shop_id: shop.id, shop: shop.address ?? '', region: shop.region ?? '', admin: false, approved_by: meUid, changed_at: new Date().toISOString() };
}

/** Цифри номера після +380: вставлене «+380 96 123-45-67» чи «0961234567» → «961234567». */
export function phoneDigits(value) {
  let digits = String(value ?? '').replace(/\D/g, '');
  if (digits.startsWith('380')) digits = digits.slice(3);
  else if (digits.startsWith('0') && digits.length === 10) digits = digits.slice(1);
  return digits.slice(0, 9);
}

/** «961234567» → «96 123 45 67» (як підказка в полі). */
export function formatPhone(value) {
  const d = phoneDigits(value);
  return [d.slice(0, 2), d.slice(2, 5), d.slice(5, 7), d.slice(7, 9)].filter(Boolean).join(' ');
}
