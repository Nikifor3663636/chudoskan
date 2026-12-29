// Сторінка «Залишки мережі» для ПК: вхід stockAdmin → звіт 1С .xlsx → Firestore.
// Пише те саме й так само, як застосунок (NetworkStockRepository.upload); доступ вирішують firestore.rules.
import { initializeApp } from 'firebase/app';
import { getAuth, onAuthStateChanged, signInWithEmailAndPassword, signOut } from 'firebase/auth';
import {
  addDoc, collection, doc, documentId, getDoc, getDocs, getFirestore, limit, orderBy, query, serverTimestamp,
  setDoc, startAfter, writeBatch,
} from 'firebase/firestore';
import { match, parseReport, plan, storesToWrite, StockFileError } from './report.js';
import {
  adminQuery, adminSections, auditTitle, canOpenTeamReport, canViewSection, detailsText, JOB_TITLES, lastSeenText, permissionRows, defaultPerms, resetErrorText, sectionKey,
  formatPhone, phoneDigits, nextSort, sortable, transferPatch, proxyBase, siteProduct, siteSearchBody, stockByShop, STAFF_LOG, staffActions, staffPatch, stockStale, commandMatches, enrichRows, importDrop, navCount, PAGE_SIZE, shopLines, toCsv,
  cleanStaffName, lastAppLogin, staffNameError,
} from './admin.js';
import { nomenclatureReport } from './nomenclature.js';
import { storePricesReport } from './storePrices.js';
import { dayText, highlightReport, highlightSummary } from './highlights.js';
import { readXlsx } from './xlsx.js';
import { appLogin as appLoginOf, bindingState, browserLabel, deviceOf, liveCounts, liveFilter, onlineState, outcomeText, securityTitle } from './security.js';
import { FEED_GROUPS, feedGroup, feedSince, feedText, feedTime, filterFeed, mergeFeed } from './feed.js';
import {
  filterPromos, kyivToday, normalizeStoreCode, parsePromoRows, parsePromoSheet, promoCounts, PROMO_SHEET_CSV, PROMO_SHEET_TAB, PROMO_SHEET_URL,
} from './promos.js';
import { loadSiteShops } from './siteShops.js';
import { stockCountsQuestion, stockCountsState, storePricesQuestion, storePricesVisibleState } from './stockCounts.js';
import { confirmDialog, settingHtml } from './ui.js';
import { bindPager, pageCount, pageOf, pagerHtml } from './pager.js';
import { deliveredText, NOTICE_BODY_MAX, NOTICE_JOBS, NOTICE_TITLE_MAX, noticeError, noticeJobsText, noticeQuestion } from './notices.js';
import { MAINTENANCE_DEFAULT, MAINTENANCE_MAX, maintenanceOffQuestion, maintenanceState, maintenanceText } from './maintenance.js';
import { activityChartHtml, activityDays, activitySince } from './activity.js';
import { lineCodes, linesPreview, ORDER_FILTERS, orderLines, orderMoney, orderOpen, orderPaid, ordersArgs, orderStatus, orderStore, orderTime, orderUnits } from './orders.js';
import { parseReportRust } from './rustReport.js';
import { loadSnapshot, saveSnapshot, useSnapshot } from './snapshot.js';
import { asError, backend, commitStock, ensureRole, signIn, signOutHere, staffUid, supabaseClient, uploadStock } from './supabase.js';

const BATCH = 450; // Firestore — до 500 операцій у пачці
const PAGE = 2000;
const FREE_WRITES = 20000;
// Firestore при вичерпаному ліміті чи без зв'язку не падає, а повторює запит без кінця — тому кожен запит обмежуємо.
const READ_TIMEOUT = 45_000;
const WRITE_TIMEOUT = 120_000;

class TimeoutError extends Error {
  constructor(what) { super(what); this.code = 'timeout'; this.what = what; }
}

/** Проміс, який не чекає вічно: за [ms] — TimeoutError з описом кроку. */
function timed(promise, ms, what) {
  let t;
  return Promise.race([
    promise,
    new Promise((_, reject) => { t = setTimeout(() => reject(new TimeoutError(what)), ms); }),
  ]).finally(() => clearTimeout(t));
}

const $ = (sel) => document.querySelector(sel);
const app = $('#app');
const fmt = (n) => new Intl.NumberFormat('uk-UA').format(n);
const when = (ts) => (ts ? (ts.toDate ? ts.toDate() : new Date(ts)).toLocaleString('uk-UA', { dateStyle: 'medium', timeStyle: 'short' }) : '—');
const esc = (s) => String(s).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));

const cfg = window.CHUDO_FIREBASE;
// Дані в Supabase — вхід Supabase Auth, Firebase не потрібен. Резерв Firestore — потрібен config.js.
const sbMode = backend() === 'supabase';
if (!sbMode && (!cfg?.apiKey || !cfg?.projectId)) {
  render(`<div class="card"><h2>Firebase не налаштовано</h2><p class="muted">Немає config.js із ключем проєкту. Його створює збірка сайту (pages.yml) з секрету GOOGLE_SERVICES_JSON.</p></div>`);
  throw new Error('no firebase config');
}
const fb = sbMode ? null : initializeApp({ apiKey: cfg.apiKey, projectId: cfg.projectId, authDomain: `${cfg.projectId}.firebaseapp.com` });
const auth = fb ? getAuth(fb) : null;
const db = fb ? getFirestore(fb) : null;
const SNAP_KEY = `stock:${cfg?.projectId ?? 'chudoostriv'}`;
// BACKEND = supabase: дані в Postgres, вхід — Supabase Auth.
const sb = sbMode ? supabaseClient() : null;
const logout = () => (sb ? signOutHere(sb) : signOut(auth));

/** {data, error} від supabase-js → data або виняток. */
function must(r) { if (r.error) throw asError(r.error); return r.data; }

let me = null; // {uid, name}

function render(html) { app.innerHTML = html; }

// Лічильник секунд на екрані прогресу — видно, що сторінка працює, а не зависла.
let stepTitle = '';
let stepStart = 0;
setInterval(() => {
  const el = document.getElementById('elapsed');
  if (el) el.textContent = `${Math.round((Date.now() - stepStart) / 1000)} с`;
}, 1000);

function errorText(e) {
  if (e instanceof StockFileError) return e.message;
  if (e?.code === 'timeout') {
    return `Firestore не відповідає (${e.what}). Найчастіше — вичерпано безкоштовний добовий ліміт `
      + '(50 000 читань / 20 000 записів); він оновлюється щодня близько 10:00 за Києвом. Або пропав інтернет. '
      + 'Нічого не зламалось — спробуй пізніше.';
  }
  const code = e?.code ?? '';
  if (code.includes('invalid-credential') || code.includes('wrong-password') || code.includes('user-not-found') || code.includes('invalid-email')) return 'Невірний номер або пароль.';
  if (code.includes('too-many-requests')) return 'Забагато спроб. Спробуй за кілька хвилин.';
  if (code.includes('network-request-failed') || code.includes('unavailable')) return 'Немає зʼєднання з інтернетом.';
  if (code.includes('permission-denied')) return 'Немає прав на це (потрібен адмін залишків).';
  if (code.includes('resource-exhausted')) return 'Вичерпано добовий безкоштовний ліміт Firestore. Спробуй завтра.';
  if (e instanceof RangeError) return 'Забракло памʼяті для розбору файлу.';
  if (String(e?.message ?? '').includes('would lock yourself out')) return 'Так ви втратите доступ з браузера. Спершу додайте собі «Виняток для браузера» або зайдіть з прив’язаного телефону.';
  if (String(e?.message ?? '').includes('network admin only')) return 'Це може лише адмін мережі.';
  if (String(e?.message ?? '').includes('only the network owner')) return 'Адміна мережі призначає лише власник мережі.';
  if (String(e?.message ?? '').includes('network owner')) return 'Власника мережі з адмінки не змінити й не заблокувати.';
  if (String(e?.message ?? '').includes('only approved, not blocked')) return 'Роль можна дати лише підтвердженому, не заблокованому співробітнику.';
  if (String(e?.message ?? '').includes('device belongs to another account')) return `Цей телефон уже прив’язаний до іншого співробітника${e?.details ? ` (${e.details})` : ''}. Скористайтеся «Перенести сюди».`;
  return e?.message || String(e);
}

// ---------- Вхід ----------

/**
 * Вхід: бренд-панель зліва, форма справа. Номер форматується під час введення («96 123 45 67»),
 * пароль можна показати, Caps Lock підказує, помилки — біля поля, якого вони стосуються.
 */
function loginView(message = '', phone = '', field = '') {
  render(`
    <div class="login-shell">
      <aside class="login-brand" aria-hidden="true">
        <img src="../logo.svg" alt="">
        <h2>Адмінка ЧудоСкан</h2>
        <ul>
          <li>Співробітники, посади й права</li>
          <li>Залишки, новинки й акції мережі</li>
          <li>Магазини, принтери й журнал дій</li>
        </ul>
      </aside>
      <form class="card" id="login" novalidate>
        <div class="login-heading">
          <h1>Вхід</h1>
          <p class="muted">Номер і пароль — ті самі, що в застосунку ЧудоСкан.</p>
        </div>
        <label for="phone">Телефон</label>
        <div class="phone${field === 'phone' ? ' invalid' : ''}"><span aria-hidden="true">+380</span>
          <input id="phone" type="tel" inputmode="numeric" autocomplete="username" placeholder="96 123 45 67" value="${esc(formatPhone(phone))}"
            aria-describedby="phone-hint" aria-invalid="${field === 'phone'}" required></div>
        <small id="phone-hint" class="${field === 'phone' ? 'error' : 'muted'}">${field === 'phone' ? esc(message) : '9 цифр після +380'}</small>
        <label for="password">Пароль</label>
        <div class="password${field === 'password' ? ' invalid' : ''}">
          <input id="password" type="password" autocomplete="current-password" aria-describedby="password-hint" aria-invalid="${field === 'password'}" required>
          <button type="button" class="link" id="toggle-password" aria-pressed="false" aria-controls="password">Показати</button>
        </div>
        <small id="password-hint" class="${field === 'password' ? 'error' : 'muted'}">${field === 'password' ? esc(message) : ''}</small>
        ${message && !field ? `<div class="banner error" role="alert"><span>${esc(message)}</span></div>` : ''}
        <button class="primary" type="submit">Увійти</button>
        <details class="forgot"><summary>Забули пароль?</summary>
          <p>У застосунку ЧудоСкан на екрані входу натисніть «Забули пароль?» — адмін вашого магазину задасть тимчасовий пароль.
          Адміна мережі відновлює власник проєкту.</p></details>
      </form>
    </div>`);
  const phoneInput = $('#phone');
  const password = $('#password');
  const hint = $('#password-hint');
  phoneInput.oninput = () => {
    const at = phoneInput.selectionStart === phoneInput.value.length;
    phoneInput.value = formatPhone(phoneInput.value);
    if (at) phoneInput.setSelectionRange(phoneInput.value.length, phoneInput.value.length);
  };
  $('#toggle-password').onclick = event => {
    const show = password.type === 'password';
    password.type = show ? 'text' : 'password';
    event.currentTarget.textContent = show ? 'Сховати' : 'Показати';
    event.currentTarget.setAttribute('aria-pressed', String(show));
    password.focus();
  };
  const caps = event => {
    if (field === 'password' || typeof event.getModifierState !== 'function') return;
    hint.textContent = event.getModifierState('CapsLock') ? 'Увімкнено Caps Lock' : '';
  };
  password.onkeydown = caps;
  password.onkeyup = caps;
  (field === 'password' ? password : field === 'phone' || !phone ? phoneInput : password).focus();
  $('#login').addEventListener('submit', async (ev) => {
    ev.preventDefault();
    const digits = phoneDigits(phoneInput.value);
    if (digits.length !== 9) { loginView('Введіть 9 цифр після +380.', digits, 'phone'); return; }
    if (!password.value) { loginView('Введіть пароль.', digits, 'password'); return; }
    const btn = ev.submitter; btn.disabled = true; btn.textContent = 'Входжу…';
    try {
      // +380961234567 → 380961234567@tel.chudoostriv.app (як AuthRepository.loginFor)
      const email = `380${digits}@tel.chudoostriv.app`;
      if (sb) await signIn(sb, email, password.value);
      else await signInWithEmailAndPassword(auth, email, password.value);
    } catch (e) {
      const wrong = /invalid-credential|invalid_credentials|wrong-password|user-not-found/.test(e?.code ?? '');
      loginView(wrong ? 'Невірний номер або пароль. Перевірте розкладку й Caps Lock.' : errorText(e), digits, wrong ? 'password' : '');
    }
  });
}

async function onUser(user) {
  if (!user) { me = null; Object.assign(ordersState, { shop: '', status: '', search: '', page: 1, shops: [] }); loginView(); return; }
  const uid = sb ? staffUid(user) : user.uid;
  render('<div class="card"><p class="muted">Перевіряю права…</p></div>');
  try {
    let u;
    if (sb) {
      const r = must(await timed(sb.from('users').select('name, approved, admin, stock_admin, super_admin, job_title, shop_id, leadership, audit_access').eq('uid', uid).maybeSingle(), READ_TIMEOUT, 'перевірка прав')) ?? {};
      u = { name: r.name, approved: r.approved, admin: r.admin, stockAdmin: r.stock_admin, superAdmin: r.super_admin, jobTitle: r.job_title, shopId: r.shop_id, leadership: r.leadership, auditAccess: r.audit_access };
    } else {
      await timed(ensureRole(user), READ_TIMEOUT, 'підготовка входу').catch(() => {});
      u = (await timed(getDoc(doc(db, 'users', uid)), READ_TIMEOUT, 'перевірка прав')).data() ?? {};
    }
    const canImport = u.stockAdmin === true || u.superAdmin === true;
    const shopAdmin = Boolean(sb) && u.admin === true;
    const canBlockStaff = Boolean(sb) && defaultPerms(u.jobTitle).has("block_staff");
    const allowed = u.approved === true && (canImport || shopAdmin || canBlockStaff);
    if (!allowed) {
      render(`<div class="card"><h2>Немає прав</h2><p>Цей розділ доступний адміністраторам магазину, залишків і мережі.</p><button id="out">Вийти</button></div>`);
      $('#out').onclick = logout;
      return;
    }
    // Вхід у вебадмінку — у «Події безпеки» (раз на 10 хв; помилка не заважає працювати).
    if (sb) sb.rpc('note_web_login', { p_agent: browserLabel() }).then(() => {}, () => {});
    me = { uid, name: (u.name || 'Адмін').slice(0, 100), canImport, shopAdmin, superAdmin: u.superAdmin === true, jobTitle: u.jobTitle, shopId: u.shopId,
      leadership: u.leadership === true, auditAccess: u.auditAccess === true };
    // Хто відкриває /team/: відповідь сервера, інакше поля профілю. Вхід на /team/ не змінюємо.
    if (sb) {
      me.teamAccess = await timed(sb.rpc('team_access'), READ_TIMEOUT, 'звіт для керівництва').then(r => (r.error ? undefined : r.data), () => undefined);
    }
    me.canOpenTeam = Boolean(sb) && canOpenTeamReport(me);
    // Власник мережі призначає адмінів мережі (міграція network_roles); немає функції — просто ні.
    if (sb && me.superAdmin) me.owner = await timed(sb.rpc('am_network_owner'), READ_TIMEOUT, 'права').then(r => r.data === true, () => false);
    await loadCounts();
    if (sb && canViewSection('overview', me)) await overviewView();
    else if (canBlockStaff && !canImport) await adminView('staff');
    else await homeView();
  } catch (e) {
    render(`<div class="card"><p class="error">${esc(errorText(e))}</p><button id="out">Вийти</button></div>`);
    $('#out').onclick = logout;
  }
}

// Supabase: сесія з localStorage (INITIAL_SESSION), вхід, вихід; оновлення токена екран не перемальовує.
// Виклики Supabase всередині обробника можуть зависнути — тому через setTimeout.
if (sb) {
  sb.auth.onAuthStateChange((event, session) => {
    if (event === 'INITIAL_SESSION' || event === 'SIGNED_IN' || event === 'SIGNED_OUT') {
      setTimeout(() => onUser(session?.user ?? null), 0);
    }
  });
} else {
  onAuthStateChanged(auth, onUser);
}

// ---------- Головна: стан і вибір файлу ----------

const importKinds = [
  { key: 'stock', label: 'Залишки', path: 'M3 7h18v13H3z M3 7l3-4h12l3 4 M9 11h6' },
  { key: 'new', label: 'Новинки', path: 'M12 2l2.5 7.5L22 12l-7.5 2.5L12 22l-2.5-7.5L2 12l7.5-2.5z' },
  { key: 'promo', label: 'Акції', path: 'M7 17L17 7 M9 8a1.5 1.5 0 1 1-3 0 1.5 1.5 0 0 1 3 0 M18 16a1.5 1.5 0 1 1-3 0 1.5 1.5 0 0 1 3 0' },
  { key: 'prices', label: 'Ціни магазину', path: 'M12 2v20 M17 6H9.5a3.5 3.5 0 0 0 0 7h5a3.5 3.5 0 0 1 0 7H6' },
  { key: 'nomenclature', label: 'Номенклатура', path: 'M4 4h16v16H4z M8 8h8 M8 12h8 M8 16h5' },
  { key: 'history', label: 'Історія залишків', path: 'M3 12a9 9 0 1 0 3-6.7L3 8m0-5v5h5m4 0v5l3 2' },
];

// Іконки — Material Symbols Rounded (шрифт у index.html): ключ розділу → назва символу.
const navIcons = {
  products: 'inventory_2', shops: 'storefront', staff: 'group', printers: 'print', devices: 'computer',
  deviceAccess: 'phonelink_lock', security: 'shield_person', audit: 'receipt_long', feed: 'dynamic_feed', stock: 'warehouse', new: 'new_releases',
  promo: 'sell', prices: 'payments', nomenclature: 'list_alt', history: 'history', search: 'search', out: 'logout', keyboard: 'keyboard',
  download: 'download', clock: 'schedule', overview: 'space_dashboard', online: 'sensors', passwords: 'password', close: 'close',
  settings: 'settings', notices: 'campaign', phone: 'smartphone', eye: 'visibility', lock: 'lock', copy: 'content_copy', menu: 'menu', menuOpen: 'menu_open',
  team: 'groups', orders: 'shopping_bag', refresh: 'refresh',
  themeAuto: 'brightness_auto', themeLight: 'light_mode', themeDark: 'dark_mode', upload: 'upload_file',
};
const navIcon = key => `<span class="icon ms" aria-hidden="true">${navIcons[key] ?? 'circle'}</span>`;

// Вигляд: тема (системна → світла → темна) і згорнуте меню — запам'ятовуються в цьому браузері.
const THEMES = [['', 'themeAuto', 'Тема: як у системі'], ['light', 'themeLight', 'Тема: світла'], ['dark', 'themeDark', 'Тема: темна']];
const stored = key => { try { return localStorage.getItem(key) ?? ''; } catch { return ''; } };
const store = (key, value) => { try { if (value) localStorage.setItem(key, value); else localStorage.removeItem(key); } catch { /* приватний режим */ } };
const currentTheme = () => THEMES.find(([value]) => value === stored('admin-theme')) ?? THEMES[0];
function cycleTheme() {
  const next = THEMES[(THEMES.indexOf(currentTheme()) + 1) % THEMES.length];
  store('admin-theme', next[0]);
  if (next[0]) document.documentElement.dataset.theme = next[0];
  else delete document.documentElement.dataset.theme;
  return next;
}

// Лічильники бічного меню: товари, магазини, принтери, анкети на підтвердження. Оновлюються після входу й дій.
let counts = {};

async function loadCounts() {
  if (!sb || !me) return;
  const count = async (table, filter = q => q) => {
    const r = await timed(filter(sb.from(table).select('*', { count: 'exact', head: true })), READ_TIMEOUT, 'лічильники').catch(() => null);
    return r && !r.error ? r.count ?? 0 : null;
  };
  const meta = (await timed(sb.from('meta_stock').select('items, stores').maybeSingle(), READ_TIMEOUT, 'лічильники').catch(() => null))?.data;
  const staffVisible = canViewSection('staff', me);
  const [shops, printers, pending, staffAll, approved, blocked, passwords] = await Promise.all([
    canViewSection('shops', me) ? count('shops') : null,
    canViewSection('printers', me) ? count('printers') : null,
    staffVisible ? count('users', q => q.eq('super_admin', false).eq('approved', false).eq('blocked', false).neq('shop', '')) : null,
    staffVisible ? count('users', q => q.eq('super_admin', false)) : null,
    staffVisible ? count('users', q => q.eq('super_admin', false).eq('approved', true)) : null,
    staffVisible ? count('users', q => q.eq('super_admin', false).eq('blocked', true)) : null,
    canViewSection('passwords', me) ? count('password_requests', q => q.eq('status', 'new')) : null,
  ]);
  counts = { products: meta?.items ?? null, stores: meta?.stores ?? null, shops, printers, pending, staffAll, approved, blocked, passwords };
}

function navItems() {
  const sections = Object.fromEntries(Object.entries(adminSections).map(([key, item]) =>
    [key, { key, label: item.title }]));
  const imports = Object.fromEntries(importKinds.map(item => [item.key, item]));
  return [
    ['Робота', [{ key: 'overview', label: 'Огляд' }, { key: 'orders', label: 'Замовлення' }, sections.products, imports.stock, imports.new, imports.promo]],
    ['Мережа', [sections.shops, sections.staff, sections.passwords, sections.printers, sections.devices]],
    ['Безпека', [{ key: 'feed', label: 'Стрічка дій' }, { key: 'online', label: 'Онлайн і прив’язка' }, sections.deviceAccess, sections.security, sections.audit]],
    ['Дані', [imports.prices, imports.nomenclature, imports.history]],
    ['Налаштування', [{ key: 'notices', label: 'Повідомлення співробітникам' }, { key: 'settings', label: 'Налаштування мережі' }]],
    ['Звіти', [{ key: 'team', label: 'Звіт для керівництва', href: '../team/' }]],
  ].map(([label, items]) => [label, items.filter(item =>
    (sb || item.key === 'stock') && canViewSection(item.key, me))]);
}

/** Окремий вхід /team/: відкриваємо сторінку, сесію адмінки не чіпаємо. */
function openTeamReport() {
  window.open(new URL('../team/', location.href).href, '_blank', 'noopener');
}

function navigateTo(kind) {
  if (kind === 'team') { openTeamReport(); return; }
  if (kind === 'overview') overviewView();
  else if (kind === 'online') onlineView();
  else if (kind === 'feed') feedView();
  else if (kind === 'orders') ordersView();
  else if (kind === 'settings') settingsView();
  else if (kind === 'notices') noticesView();
  else if (kind === 'stock') homeView();
  else if (kind === 'history') historyView();
  else if (kind === 'nomenclature') nomenclatureView();
  else if (kind === 'prices') pricesView();
  else if (adminSections[kind]) adminView(kind);
  else highlightsView(kind);
}

/** «Перейти до…» (Ctrl+K): пошук розділу за назвою, Enter — перехід. */
function openCommands() {
  if ($('.cmd-wrap')) return;
  const items = navItems().flatMap(([, list]) => list);
  const wrap = document.createElement('div');
  wrap.className = 'cmd-wrap';
  wrap.innerHTML = `<div class="cmd-box" role="dialog" aria-modal="true" aria-label="Перейти до розділу">
    <label class="search-field">${navIcon('search')}<input type="search" placeholder="Перейти до…" aria-label="Перейти до розділу"></label>
    <div class="cmd-list" role="listbox"></div></div>`;
  document.body.append(wrap);
  const input = wrap.querySelector('input');
  const list = wrap.querySelector('.cmd-list');
  let selected = 0;
  const close = () => wrap.remove();
  const draw = () => {
    const found = commandMatches(items, input.value);
    selected = Math.min(selected, Math.max(0, found.length - 1));
    list.innerHTML = found.length ? found.map((item, index) => `<button type="button" role="option" data-go="${item.key}" aria-selected="${index === selected}">${navIcon(item.key)}${esc(item.label)}</button>`).join('')
      : '<p class="muted">Нічого не знайдено</p>';
    list.querySelectorAll('[data-go]').forEach(button => { button.onclick = () => { close(); navigateTo(button.dataset.go); }; });
    return found;
  };
  input.oninput = () => { selected = 0; draw(); };
  input.onkeydown = event => {
    const found = commandMatches(items, input.value);
    if (event.key === 'ArrowDown') { selected = Math.min(selected + 1, found.length - 1); draw(); event.preventDefault(); }
    if (event.key === 'ArrowUp') { selected = Math.max(selected - 1, 0); draw(); event.preventDefault(); }
    if (event.key === 'Enter' && found[selected]) { close(); navigateTo(found[selected].key); }
  };
  wrap.onclick = event => { if (event.target === wrap) close(); };
  wrap.onkeydown = event => { if (event.key === 'Escape') close(); };
  draw();
  input.focus();
}

/** Гарячі клавіші: Ctrl+K — розділи, «/» — пошук у таблиці, Esc — закрити. */
function openShortcuts() {
  if ($('.cmd-wrap')) return;
  const wrap = document.createElement('div');
  wrap.className = 'cmd-wrap';
  wrap.innerHTML = `<div class="cmd-box" role="dialog" aria-modal="true" aria-labelledby="keys-title">
    <h2 id="keys-title">Гарячі клавіші</h2>
    <dl class="keys"><dt><kbd>Ctrl</kbd> <kbd>K</kbd></dt><dd>Перейти до розділу</dd><dt><kbd>/</kbd></dt><dd>Пошук у таблиці</dd><dt><kbd>Esc</kbd></dt><dd>Закрити вікно</dd></dl>
    <button type="button" id="keys-close">Закрити</button></div>`;
  document.body.append(wrap);
  const close = () => wrap.remove();
  wrap.querySelector('#keys-close').onclick = close;
  wrap.onclick = event => { if (event.target === wrap) close(); };
  wrap.onkeydown = event => { if (event.key === 'Escape') close(); };
  wrap.querySelector('#keys-close').focus();
}

document.addEventListener('keydown', event => {
  if (!me || !$('.workspace')) return;
  const typing = /INPUT|TEXTAREA|SELECT/.test(document.activeElement?.tagName ?? '');
  if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'k') { event.preventDefault(); openCommands(); }
  else if (event.key === '/' && !typing) {
    const search = $('#admin-search input');
    if (search) { event.preventDefault(); search.focus(); }
  }
});

function importWorkspace(active, heading, content, actions = '', sub = '') {
  const groups = navItems();
  const role = me.superAdmin ? 'Адмін мережі' : me.shopAdmin ? 'Адмін магазину' : 'Адмін залишків';
  const initials = me.name.trim().split(/\s+/u).slice(0, 2).map(part => Array.from(part)[0] ?? '').join('').toUpperCase();
  const scope = me.superAdmin ? 'Уся мережа' : me.shopAdmin ? 'Мій магазин' : 'Залишки мережі';
  const scopeNote = me.superAdmin && counts.stores ? `${counts.stores} магазинів` : role;
  const crumb = sub || (me.superAdmin && counts.stores ? `${scope} · ${counts.stores} магазинів` : scope);
  const rail = stored('admin-rail') === '1';
  const [, themeIcon, themeLabel] = currentTheme();
  render(`<div class="workspace${rail ? ' rail' : ''}">
    <nav class="import-nav" aria-label="Розділи адміністратора">
      <div class="sidebar-brand"><button type="button" class="icon-btn rail-toggle" id="rail" aria-label="${rail ? 'Розгорнути меню' : 'Згорнути меню'}" title="${rail ? 'Розгорнути меню' : 'Згорнути меню'}" aria-expanded="${!rail}">${navIcon(rail ? 'menu' : 'menuOpen')}</button><img src="../logo.svg" alt=""><strong>ЧудоСкан</strong><span class="tag">Адмін</span></div>
      <div class="sidebar-scope">${navIcon("shops")}<div><strong>${scope}</strong><small>${esc(scopeNote)}</small></div></div>
      <select class="mobile-nav" aria-label="Розділ адміністратора">
        ${groups.filter(([, items]) => items.length).map(([label, items]) => `<optgroup label="${label}">
          ${items.map(item => `<option value="${item.key}" ${item.key === active ? 'selected' : ''}>${item.label}</option>`).join('')}
        </optgroup>`).join('')}
      </select>
      <div class="sidebar-links">
        ${groups.filter(([, items]) => items.length).map(([label, items]) => `<div class="nav-section">
          <span class="nav-group">${label}</span>
          ${items.map(item => {
            const count = navCount(item.key, counts);
            return `<button type="button" data-kind="${item.key}" title="${esc(item.label)}" ${item.key === active ? 'aria-current="page"' : ''}>${navIcon(item.key)}<span class="lbl">${item.label}</span>${count ? `<span class="cnt${count.attention ? ' attn' : ''}">${count.text}</span>` : ''}</button>`;
          }).join('')}
        </div>`).join('')}
      </div>
      <div class="account">
        <span class="initials" aria-hidden="true">${esc(initials)}</span>
        <span class="account-name" title="${esc(me.name)}">Адмін<small>${role}</small></span>
        <button type="button" class="link icon-only" id="theme" aria-label="${themeLabel}" title="${themeLabel}">${navIcon(themeIcon)}</button>
        <button type="button" class="link icon-only" id="keys" aria-label="Гарячі клавіші" title="Гарячі клавіші">${navIcon('keyboard')}</button>
        <button type="button" class="link icon-only" id="out" aria-label="Вийти" title="Вийти">${navIcon('out')}</button>
      </div>
    </nav>
    <section aria-labelledby="import-title">
      <header class="page-head"><div><h1 id="import-title">${esc(heading)}</h1><small>${esc(crumb)}</small></div>
        <button type="button" class="cmd" id="cmd">${navIcon('search')}<span>Перейти до…</span><kbd>Ctrl</kbd><kbd>K</kbd></button>${actions}</header>
      <div class="page-body">${content}</div>
    </section>
  </div>`);
  $('#out').onclick = logout;
  $('#keys').onclick = openShortcuts;
  $('#theme').onclick = event => {
    const [, nextIcon, nextLabel] = cycleTheme();
    event.currentTarget.innerHTML = navIcon(nextIcon);
    event.currentTarget.title = nextLabel;
    event.currentTarget.setAttribute('aria-label', nextLabel);
    toast(nextLabel);
  };
  $('#rail').onclick = event => {
    const folded = app.querySelector('.workspace').classList.toggle('rail');
    store('admin-rail', folded ? '1' : '');
    const label = folded ? 'Розгорнути меню' : 'Згорнути меню';
    Object.assign(event.currentTarget, { title: label, innerHTML: navIcon(folded ? 'menu' : 'menuOpen') });
    event.currentTarget.setAttribute('aria-label', label);
    event.currentTarget.setAttribute('aria-expanded', String(!folded));
  };
  $('#cmd').onclick = openCommands;
  const navigate = kind => { if (kind === 'team' || kind !== active) navigateTo(kind); };
  $('.mobile-nav').onchange = event => {
    const kind = event.currentTarget.value;
    if (kind === 'team') {
      event.currentTarget.value = active;
      openTeamReport();
      return;
    }
    navigate(kind);
  };
  app.querySelectorAll('[data-kind]').forEach(button => {
    button.onclick = () => navigate(button.dataset.kind);
  });
}

async function homeView(note = '') {
  const account = me;
  const meta = sb
    ? (await timed(sb.from('meta_stock').select('updatedAt:updated_at, updatedBy:updated_by, items, stores').maybeSingle(), READ_TIMEOUT, 'стан залишків').catch(() => null))?.data
    : (await timed(getDoc(doc(db, 'meta', 'stock')), READ_TIMEOUT, 'стан залишків').catch(() => null))?.data();
  // Два останні завершені завантаження: чи не став звіт підозріло меншим.
  const uploads = sb
    ? (await timed(sb.from('stock_uploads').select('rows_total, changed, removed').eq('status', 'done')
      .order('at', { ascending: false }).order('id', { ascending: false }).limit(2), READ_TIMEOUT, 'історія залишків').catch(() => null))?.data ?? []
    : [];
  const shrink = importDrop(uploads);
  // Галочка «Показувати кількість співробітникам» — лише адміну мережі.
  const counts = sb && account?.superAdmin
    ? stockCountsState(await timed(sb.rpc('stock_counts_setting'), READ_TIMEOUT, 'кількість').then(must).catch(() => null))
    : null;
  if (!account || me !== account) return;
  importWorkspace('stock', 'Залишки мережі', `
    ${note ? `<div class="card" role="status">${note}</div>` : ''}
    ${counts ? `<div class="card m3-settings">${settingHtml({
      id: 'stock-counts', icon: navIcon('eye'), title: 'Показувати кількість співробітникам', checked: counts.visible, text: counts.text,
    })}</div>` : ''}
    <div class="card">
      <h2>Останній імпорт</h2>
      ${meta
        ? `<p><span class="dot ok"></span>Оновлено <b>${esc(when(meta.updatedAt))}</b>${meta.updatedBy ? `, ${esc(meta.updatedBy)}` : ''}</p>
           <div class="stats"><div><b>${fmt(meta.items ?? 0)}</b><span>Товари</span></div><div><b>${fmt(meta.stores ?? 0)}</b><span>Магазини</span></div>${uploads[0] ? `<div><b>${fmt(uploads[0].changed ?? 0)}</b><span>Змінено</span></div><div><b>${fmt(uploads[0].removed ?? 0)}</b><span>Вилучено</span></div>` : ''}</div>
           ${shrink ? `<div class="banner warn" role="status">${navIcon('clock')}<span><b>Товарів на ${shrink}% менше, ніж минулого разу.</b> Перевірте, чи у звіті 1С вибрані всі склади й повний період.</span></div>` : ''}`
        : '<p class="muted">Залишки ще не завантажувалися.</p>'}
    </div>
    <div class="card"><h2>Завантажити звіт</h2>
      <div class="drop" id="drop">
        ${navIcon('upload')}
        <input type="file" id="file" accept=".xlsx,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" hidden>
        <b>Перетягніть файл .xlsx сюди</b>
        <button type="button" class="primary" id="choose-file">Вибрати файл</button>
        <small>«Ведомость по партиям товаров на складах», склади в колонках, період «по» — сьогодні.</small>
      </div>
    </div>`);
  const countsBox = $('#stock-counts');
  if (countsBox) countsBox.onchange = async () => {
    const on = countsBox.checked;
    if (!await confirmDialog(stockCountsQuestion(on))) { countsBox.checked = !on; return; }
    countsBox.disabled = true;
    try {
      must(await timed(sb.rpc('set_stock_counts_visible', { p_on: on }), WRITE_TIMEOUT, 'кількість'));
      toast(on ? 'Кількість показується співробітникам' : 'Кількість приховано: лише «є» / «немає»');
      await homeView();
    } catch (error) {
      countsBox.checked = !on;
      countsBox.disabled = false;
      toast(errorText(error), 'error');
    }
  };
  $('#choose-file').onclick = () => $('#file').click();
  const input = $('#file');
  const drop = $('#drop');
  input.onchange = () => input.files[0] && start(input.files[0]);
  drop.ondragover = (e) => { e.preventDefault(); drop.classList.add('over'); };
  drop.ondragleave = () => drop.classList.remove('over');
  drop.ondrop = (e) => { e.preventDefault(); drop.classList.remove('over'); const f = e.dataTransfer.files[0]; if (f) start(f); };
}

const STAFF_FILTERS = [['', 'Усі'], ['pending', 'Очікують'], ['approved', 'Активні']];
const PRODUCT_FILTERS = [['', 'Усі'], ['promo', 'Акції'], ['new', 'Новинки']];
const PASSWORD_FILTERS = [['', 'Нові'], ['allowed', 'Чекають нового пароля'], ['done', 'Скинуто'], ['rejected', 'Відхилено']];
const STAFF_ACTION_LABELS = { unblock: 'Розблокувати', block: 'Заблокувати', makeAdmin: 'Зробити адміном магазину', dropAdmin: 'Зняти права адміна' };

// Фільтр «Магазин» адміна мережі: один на всі розділи (співробітники, принтери, журнал, запити пароля).
let shopFilter = '';
let shopOptions = null;
// Сортування за заголовком колонки — своє для кожного розділу, поки сторінка відкрита.
const sortBy = {};

async function loadShopOptions() {
  if (shopOptions || !sb || !me?.superAdmin) return shopOptions ?? [];
  const rows = await timed(sb.from('shops').select('id,address,region').order('region').order('address'), READ_TIMEOUT, 'магазини')
    .then(must).catch(() => null);
  if (rows) shopOptions = rows.map(row => ({ id: row.id, label: shopLines(row.address)[0] || row.id, region: row.region ?? '', address: row.address ?? '' }));
  return shopOptions ?? [];
}

/** Запис у журнал дій від свого імені; журнал — додаткове, тому помилка дію не скасовує. */
async function logAction(action, target, shopId, text = '') {
  try {
    await timed(sb.from('admin_log').insert({
      by_uid: me.uid, action, target: String(target ?? '').slice(0, 200), shop_id: String(shopId ?? '').slice(0, 40),
      ...(text ? { details: { text: text.slice(0, 1000) } } : {}),
    }), WRITE_TIMEOUT, 'журнал');
  } catch (error) { console.warn('admin_log', error); }
}

/** Повідомлення-«тост» унизу екрана: що щойно зроблено. */
function toast(text, kind = 'ok') {
  document.querySelector('.toast')?.remove();
  const box = document.createElement('div');
  box.className = `toast ${kind}`;
  box.setAttribute('role', kind === 'error' ? 'alert' : 'status');
  box.textContent = text;
  document.body.append(box);
  setTimeout(() => box.remove(), kind === 'error' ? 9000 : 4500);
}

/** Сторінки для вже намальованої таблиці: решту рядків ховаємо, вибір сторінки — під таблицею. */
function pageRows(body, number = 1) {
  if (!body) return;
  const all = [...body.rows];
  const { page, start, rows } = pageOf(all, number);
  all.forEach((row, index) => { row.hidden = index < start || index >= start + rows.length; });
  const wrap = body.closest('.table-wrap');
  wrap.parentElement.querySelector('.pager')?.remove();
  wrap.insertAdjacentHTML('afterend', pagerHtml(page, all.length));
  bindPager(wrap.parentElement, next => pageRows(body, next));
}

async function adminView(key, search = '', offset = 0, status = '') {
  const section = adminSections[sectionKey(key, status)];
  if (!me || !canViewSection(key, me)) return;
  const staff = key === 'staff';
  const manageDevices = key === 'deviceAccess';
  const passwords = key === 'passwords';
  const filters = staff || manageDevices ? [...STAFF_FILTERS, ['blocked', 'Заблоковані']]
    : key === 'products' ? PRODUCT_FILTERS : passwords ? PASSWORD_FILTERS : [];
  const shopPicker = me.superAdmin && section.shopField ? await loadShopOptions() : [];
  const shop = shopPicker.length ? shopFilter : '';
  const filterCount = value => staff && !shop ? { '': counts.staffAll, pending: counts.pending, approved: counts.approved, blocked: counts.blocked }[value] : null;
  const pendingWord = n => n % 10 === 1 && n % 100 !== 11 ? 'анкета чекає' : n % 10 >= 2 && n % 10 <= 4 && (n % 100 < 12 || n % 100 > 14) ? 'анкети чекають' : 'анкет чекають';
  const banner = staff && counts.pending && status !== 'pending'
    ? `<div class="banner warn" role="status">${navIcon('clock')}<span><b>${counts.pending} ${pendingWord(counts.pending)} підтвердження.</b> Виберіть рядки й натисніть «Підтвердити».</span><button type="button" class="link" data-filter="pending">Показати</button></div>`
    : '';
  importWorkspace(key, section.title, `${banner}<div class="card admin-panel">
    <div class="admin-toolbar">
      <form id="admin-search" class="row">
        <label class="search-field">${navIcon('search')}
          <input type="search" aria-label="Пошук" name="search" value="${esc(search)}" placeholder="${section.placeholder ?? 'Пошук'}" maxlength="100">
          <kbd aria-hidden="true">/</kbd>
        </label>
      </form>
      ${filters.length ? `<div class="filters" role="group" aria-label="Статус">${filters.map(([value, label]) =>
        `<button type="button" data-filter="${value}" aria-pressed="${value === status}">${label}${filterCount(value) != null ? ` <span class="n">${fmt(filterCount(value))}</span>` : ''}</button>`).join('')}</div>` : ''}
      ${shopPicker.length ? `<select class="shop-filter" id="shop-filter" aria-label="Магазин">
        <option value="">Усі магазини</option>
        ${[...new Set(shopPicker.map(item => item.region))].map(region => `<optgroup label="${esc(region || 'Без регіону')}">${shopPicker.filter(item => item.region === region)
          .map(item => `<option value="${esc(item.id)}"${item.id === shop ? ' selected' : ''}>${esc(item.label)}</option>`).join('')}</optgroup>`).join('')}
      </select>` : ''}
    </div>
    <div id="admin-results" aria-live="polite"><p class="admin-message muted">Завантаження…</p></div>
  </div>`, `<button type="button" class="head-action" id="export" disabled>${navIcon('download')}Експорт</button>`, section.sub ?? '');
  const result = $('#admin-results');
  $('#admin-search').onsubmit = event => {
    event.preventDefault();
    adminView(key, new FormData(event.currentTarget).get('search').trim(), 0, status);
  };
  app.querySelectorAll('[data-filter]').forEach(button => {
    button.onclick = () => adminView(key, search, 0, button.dataset.filter);
  });
  const picker = $('#shop-filter');
  if (picker) picker.onchange = () => { shopFilter = picker.value; adminView(key, search, 0, status); };
  try {
    let total = 0;
    const page = await timed(adminQuery(sb, key, search, offset, status, shop, sortBy[sectionKey(key, status)]).then(answer => {
      // Список скоротився, і такої сторінки вже немає (416 / PGRST103) — нижче відкриємо наявну.
      if (offset && answer.error?.code === 'PGRST103') return [];
      total = answer.count ?? 0;
      return enrichRows(sb, sectionKey(key, status), must(answer));
    }), READ_TIMEOUT, section.title);
    if (!result.isConnected) return;
    if (offset && !page.length) { await adminView(key, search, total ? (pageCount(total, PAGE_SIZE) - 1) * PAGE_SIZE : 0, status); return; }
    const cell = (column, row) => {
      const value = column.get(row);
      if (staff && column.key === 'name') {
        const name = String(row.name || '').trim() || 'Без імені';
        const initials = name.split(/\s+/u).slice(0, 2).map(part => Array.from(part)[0]).join('').toUpperCase();
        return `<button type="button" class="staff-person" data-card="${esc(row.uid)}" title="Відкрити картку"><span class="initials" aria-hidden="true">${esc(initials)}</span>
          <div><strong>${esc(name)}</strong>${row.phone ? `<small>${esc(row.phone)}</small>` : ''}</div></button>`;
      }
      if (passwords && column.key === 'who') {
        return row.uid ? `<strong class="cell-strong">${esc(value)}</strong>`
          : `<div class="cell-2"><span class="muted">${esc(value)}</span>${row.hint ? `<small>${esc(row.hint)}</small>` : ''}</div>`;
      }
      if (passwords && column.key === 'status') {
        return `<span class="status-pill ${{ new: 'pending', done: 'approved', rejected: 'replaced' }[row.status] ?? ''}">${esc(value)}</span>`;
      }
      if (value == null || value === '') return '—';
      if (staff && column.key === 'shop') {
        const [shopName, mall] = shopLines(value);
        return `<div class="cell-2"><span>${esc(shopName)}</span>${mall ? `<small>${esc(mall)}</small>` : ''}</div>`;
      }
      if (staff && column.key === 'approved') {
        return `<span class="status-pill ${row.blocked ? 'blocked' : row.approved ? 'approved' : 'pending'}">${esc(value)}</span>`;
      }
      if (manageDevices && column.key === 'status') {
        const state = ['approved', 'pending', 'blocked', 'replaced'].includes(row.status) ? row.status : '';
        return `<span class="status-pill ${state}">${esc(value)}</span>`;
      }
      if (['at', 'paired_at', 'requested_at', 'seen_at', 'created_at'].includes(column.key)) return esc(when(value));
      if (key === 'audit' && column.key === 'action') return `<span class="cell-strong">${esc(value)}</span>`;
      if (key === 'audit' && column.key === 'details') return `<span class="cell-wrap">${esc(value)}</span>`;
      if (key === 'printers' && column.key === 'state') {
        const pill = { online: 'approved', error: 'pending', offline: 'blocked', network: 'replaced' }[row.state.kind] ?? '';
        return `<span class="status-pill ${pill}">${esc(value)}</span>`;
      }
      if (key === 'shops' && column.key === 'address') {
        const [shopName, mall] = shopLines(value);
        return `<button type="button" class="row-link" data-open="${esc(row.id)}" title="Відкрити картку магазину"><span class="cell-2"><span>${esc(shopName)}</span>${mall ? `<small>${esc(mall)}</small>` : ''}</span></button>`;
      }
      if (key === 'products' && column.key === 'name') {
        return `<button type="button" class="row-link product-cell" data-open="${esc(row.barcode)}" title="Фото, ціна й залишки по магазинах"><span class="thumb" aria-hidden="true">${navIcon('products')}</span><span class="cell-title">${esc(value)}</span></button>`;
      }
      if (column.key === 'promo_price') return esc(new Intl.NumberFormat('uk-UA', { style: 'currency', currency: 'UAH' }).format(value));
      if (key === 'products' && column.key === 'q') return `${esc(fmt(value))} шт`;
      return esc(typeof value === 'number' ? fmt(value) : value);
    };
    const columnClass = column => {
      if (['q', 'staff', 'printers', 'queue', 'promo_price'].includes(column.key)) return 'num';
      if (['barcode', 'code', 'code1c'].includes(column.key)) return 'mono';
      return '';
    };
    const columns = section.columns.filter(column => (!manageDevices || column.key !== 'id')
      && (status !== 'new' || column.key !== 'promo_price'));
    const canApproveStaff = staff && (me.superAdmin || me.shopAdmin);
    const rowButtons = row => {
      if (staff) {
        const actions = staffActions(row, me);
        const more = actions.filter(action => action !== 'approve');
        return (actions.includes('approve') ? '<button type="button" data-decision="staff:approve">Підтвердити</button> ' : '')
          + (more.length ? `<details class="row-menu"><summary aria-label="Ще дії: ${esc(row.name || 'співробітник')}" title="Ще дії">⋯</summary><div class="menu">${more.map(action =>
            `<button type="button" data-decision="staff:${action}"${action === 'block' ? ' class="danger"' : ''}>${STAFF_ACTION_LABELS[action]}</button>`).join('')}</div></details>` : '');
      }
      if (passwords) {
        if (row.status !== 'new') return row.done_at ? `<small>${esc(when(row.done_at))}</small>` : '';
        return (row.uid ? '<button type="button" class="tonal" data-decision="password:reset">Скинути пароль</button> ' : '')
          + '<button type="button" data-decision="password:reject">Відхилити</button>';
      }
      if (key === 'printers') {
        return `<details class="row-menu"><summary aria-label="Дії з принтером ${esc(row.name || row.model || '')}" title="Дії">⋯</summary><div class="menu">
          <button type="button" data-decision="printer:rename">Перейменувати</button>
          <button type="button" class="danger" data-decision="printer:delete">Видалити зі списку</button></div></details>`;
      }
      if (key === 'devices') return '<button type="button" class="danger-outline" data-decision="device:unpair">Відключити</button>';
      if (row.status === 'pending' && row.device_owner) return '<button type="button" class="tonal" data-decision="move">Перенести сюди</button> <button type="button" data-decision="block">Заблокувати</button>';
      if (row.status === 'pending') return '<button type="button" data-decision="approve">Підтвердити</button> <button type="button" data-decision="block">Заблокувати</button>';
      if (row.status === 'approved') return '<button type="button" data-decision="block">Заблокувати</button>';
      return '';
    };
    const sortKey = sectionKey(key, status);
    const headCell = column => {
      if (!sortable(section, column.key)) return `<th scope="col" class="${columnClass(column)}">${column.label}</th>`;
      const current = sortBy[sortKey]?.key === column.key ? sortBy[sortKey] : null;
      return `<th scope="col" class="${columnClass(column)}" aria-sort="${current ? (current.desc ? 'descending' : 'ascending') : 'none'}">
        <button type="button" class="th-sort" data-sort="${column.key}" title="Сортувати">${column.label}<span aria-hidden="true">${current ? (current.desc ? '↓' : '↑') : '↕'}</span></button></th>`;
    };
    const hasActions = manageDevices || staff || passwords || ((key === 'printers' || key === 'devices') && (me.superAdmin || me.shopAdmin));
    const selectable = row => canApproveStaff && staffActions(row, me).includes('approve');
    const bulk = canApproveStaff && page.some(selectable);
    result.innerHTML = `${bulk ? `<div class="bulkbar" hidden><b>Вибрано: <span id="bulk-count">0</span></b>
      <button type="button" id="bulk-approve">Підтвердити</button><button type="button" id="bulk-clear">Скасувати вибір</button></div>` : ''}
    ${page.length ? `<div class="table-wrap" tabindex="0" role="region" aria-label="${section.title}">
      <table><thead><tr>${bulk ? '<th scope="col" class="sel-col"><input type="checkbox" id="select-all" aria-label="Вибрати всі анкети"></th>' : ''}${columns.map(column => headCell(column)).join('')}${hasActions ? '<th scope="col">Дії</th>' : ''}</tr></thead>
      <tbody>${page.map((row, index) => `<tr>${bulk ? `<td class="sel-col">${selectable(row) ? `<input type="checkbox" data-select="${index}" aria-label="Вибрати ${esc(row.name || 'анкету')}">` : ''}</td>` : ''}${columns.map(column => `<td class="${columnClass(column)}">${cell(column, row)}</td>`).join('')}${hasActions ? `<td data-action-row="${index}">${rowButtons(row)}</td>` : ''}</tr>`).join('')}</tbody></table>
    </div>` : `<p class="admin-message muted">${search || status ? 'За цим фільтром нічого не знайдено.' : 'Записів немає.'}</p>`}
    ${pagerHtml(offset / PAGE_SIZE + 1, total, PAGE_SIZE)}`;
    // Відкрите меню «⋯» — лише одне.
    result.querySelectorAll('.row-menu').forEach(menu => {
      menu.ontoggle = () => {
        if (!menu.open) return;
        result.querySelectorAll('.row-menu[open]').forEach(other => { if (other !== menu) other.open = false; });
        // Над таблицею з прокруткою: меню прив'язане до вікна, щоб не обрізалось в останніх рядках.
        const anchor = menu.querySelector('summary').getBoundingClientRect();
        const box = menu.querySelector('.menu');
        box.style.top = `${Math.max(8, Math.min(anchor.bottom + 4, innerHeight - box.offsetHeight - 8))}px`;
        box.style.left = `${Math.max(8, anchor.right - box.offsetWidth)}px`;
        addEventListener('scroll', () => { menu.open = false; }, { once: true, capture: true });
      };
    });
    if (hasActions) {
      result.querySelectorAll('[data-decision]').forEach(button => {
        button.onclick = async () => {
          const cell = button.closest('[data-action-row]');
          const row = page[Number(cell.dataset.actionRow)];
          const action = button.dataset.decision;
          if (action === 'printer:rename') {
            const name = await askText('Назва принтера', 'Як його називають у магазині, напр. «Каса» або «Склад».', row.name || row.model || '');
            if (name == null || name === (row.name ?? '')) return;
            try {
              must(await timed(sb.from('printers').update({ name }).eq('shop_id', row.shop_id).eq('id', row.id).select('id').maybeSingle(), WRITE_TIMEOUT, 'принтер'));
              await logAction('printerRename', row.id, row.shop_id, name);
              toast('Принтер перейменовано');
              await adminView(key, search, offset, status);
            } catch (error) { toast(errorText(error), 'error'); }
            return;
          }
          const question = action === 'printer:delete' ? `Видалити «${row.name || row.model}» зі списку принтерів магазину? Якщо принтер у мережі, телефон знайде його знову.`
            : action === 'device:unpair' ? `Відключити комп’ютер «${row.name || 'без назви'}»? Програма «ЧудоСкан Друк» на ньому перестане друкувати, доки його не підключать знову кодом.`
            : action.startsWith('staff:') ? staffQuestion(action.slice(6), row)
            : action.startsWith('password:') ? passwordQuestion(action.slice(9), row)
              : {
                approve: 'Підтвердити цей пристрій? Попередній пристрій цього типу втратить доступ.',
                move: `Цей телефон зараз прив’язаний до «${row.device_owner}». Перенести його на «${row.name}»? «${row.device_owner}» втратить доступ з цього телефону.`,
                block: 'Заблокувати цей пристрій? Його активні сеанси завершаться.',
              }[action];
          if (!await confirmDialog(question)) return;
          cell.querySelectorAll('button').forEach(control => { control.disabled = true; });
          cell.querySelector('[role="alert"]')?.remove();
          try {
            let changed = true;
            if (action.startsWith('staff:')) await runStaffAction(action.slice(6), row);
            else if (action === 'password:reset' && row.self_service) await allowPassword(row);
            else if (action === 'password:reset') showTempPassword(row, await resetPassword(row));
            else if (action === 'password:reject') await rejectPassword(row);
            else if (action === 'printer:delete') {
              must(await timed(sb.from('printers').delete().eq('shop_id', row.shop_id).eq('id', row.id), WRITE_TIMEOUT, 'принтер'));
              await logAction('printerDelete', row.id, row.shop_id, row.name || row.model || '');
            } else if (action === 'device:unpair') {
              must(await timed(sb.from('devices').delete().eq('uid', row.uid), WRITE_TIMEOUT, 'комп’ютер'));
              await logAction('unpairPc', row.uid, row.shop_id, row.name || '');
            }
            else changed = must(await timed(sb.rpc('decide_device_access', { p_id: row.id, p_action: action }), WRITE_TIMEOUT, 'підтвердження доступу'));
            if (result.isConnected) {
              if (!changed) throw new Error('Запит змінився або у вас немає доступу.');
              await loadCounts();
              await adminView(key, search, Math.max(0, page.length === 1 && status ? offset - PAGE_SIZE : offset), status);
            }
          } catch (error) {
            if (!result.isConnected) return;
            const message = document.createElement('p');
            message.className = 'error';
            message.setAttribute('role', 'alert');
            message.textContent = errorText(error);
            cell.append(message);
            cell.querySelectorAll('button').forEach(control => { control.disabled = false; });
          }
        };
      });
    }
    const exportButton = $('#export');
    if (exportButton && page.length) {
      exportButton.disabled = false;
      exportButton.onclick = () => {
        const blob = new Blob([toCsv(columns, page)], { type: 'text/csv;charset=utf-8' });
        const link = document.createElement('a');
        link.href = URL.createObjectURL(blob);
        link.download = `${section.title}.csv`;
        link.click();
        setTimeout(() => URL.revokeObjectURL(link.href), 1000);
      };
    }
    if (bulk) {
      const boxes = [...result.querySelectorAll('[data-select]')];
      const bar = result.querySelector('.bulkbar');
      const all = $('#select-all');
      const sync = () => {
        const chosen = boxes.filter(box => box.checked).length;
        bar.hidden = chosen === 0;
        $('#bulk-count').textContent = String(chosen);
        all.checked = chosen === boxes.length;
        all.indeterminate = chosen > 0 && chosen < boxes.length;
        boxes.forEach(box => box.closest('tr').classList.toggle('sel', box.checked));
      };
      boxes.forEach(box => { box.onchange = sync; });
      all.onchange = () => { boxes.forEach(box => { box.checked = all.checked; }); sync(); };
      $('#bulk-clear').onclick = () => { boxes.forEach(box => { box.checked = false; }); sync(); };
      $('#bulk-approve').onclick = async () => {
        const rowsToApprove = boxes.filter(box => box.checked).map(box => page[Number(box.dataset.select)]);
        const jobs = rowsToApprove.filter(row => !row.job_title && JOB_TITLES[row.requested_job_title])
          .map(row => `${row.name || 'без імені'} — ${JOB_TITLES[row.requested_job_title]}`);
        if (!rowsToApprove.length || !await confirmDialog(`Підтвердити доступ для ${rowsToApprove.length} співробітників?${jobs.length ? `\n\nПосади з анкет буде призначено:\n${jobs.join('\n')}` : ''}`)) return;
        bar.querySelectorAll('button').forEach(control => { control.disabled = true; });
        const failed = [];
        for (const row of rowsToApprove) {
          try {
            const changed = must(await timed(sb.from('users').update({ approved: true, approved_by: me.uid, changed_at: new Date().toISOString() })
              .eq('uid', row.uid).eq('approved', false).select('uid').maybeSingle(), WRITE_TIMEOUT, 'підтвердження доступу'));
            if (!changed) failed.push(row.name || row.uid);
            else await logAction('approve', row.uid, row.shop_id);
          } catch {
            failed.push(row.name || row.uid);
          }
        }
        await loadCounts();
        if (!result.isConnected) return;
        await adminView(key, search, offset, status);
        if (failed.length) window.alert(`Не вдалося підтвердити: ${failed.join(', ')}`);
      };
    }
    const reload = () => (result.isConnected ? adminView(key, search, offset, status) : null);
    // Магазини без адреси — підтягуємо адреси з сайту (раз за сеанс) і перемальовуємо.
    if (key === 'shops' && me.canImport && page.some(row => !row.address)) {
      fillShopAddresses().then(n => { if (n) reload(); });
    }
    result.querySelectorAll('[data-sort]').forEach(button => {
      button.onclick = () => { sortBy[sortKey] = nextSort(sortBy[sortKey], button.dataset.sort); adminView(key, search, 0, status); };
    });
    result.querySelectorAll('[data-open]').forEach(button => {
      const row = page.find(item => (key === 'shops' ? item.id : item.barcode) === button.dataset.open);
      button.onclick = () => (key === 'shops' ? openShopCard(row, reload) : openProductCard(row));
    });
    result.querySelectorAll('[data-card]').forEach(button => {
      button.onclick = () => openStaffCard(page.find(row => row.uid === button.dataset.card), reload);
    });
    bindPager(result, number => adminView(key, search, (number - 1) * PAGE_SIZE, status));
  } catch (error) {
    if (!result.isConnected) return;
    result.innerHTML = `<p class="error" role="alert">${esc(errorText(error))}</p><button type="button" id="retry-admin">Повторити</button>`;
    $('#retry-admin').onclick = () => adminView(key, search, offset, status);
  }
}

// ---------- Співробітники: дії, картка, запити пароля ----------

function staffQuestion(action, row) {
  const who = row.name || 'співробітника';
  return {
    approve: `Підтвердити доступ для ${who}?${!row.job_title && JOB_TITLES[row.requested_job_title] ? `\nПосада з анкети: ${JOB_TITLES[row.requested_job_title]} — її буде призначено (змінити можна в картці).` : ''}`,
    unblock: `Розблокувати ${who}? Доступ відкриється знову.`,
    block: `Заблокувати ${who}? Вхід закриється на всіх пристроях одразу. Історію дій буде збережено.`,
    makeAdmin: `Зробити ${who} адміном магазину? З’явиться доступ до співробітників і принтерів магазину.`,
    dropAdmin: `Зняти з ${who} права адміна магазину?`,
  }[action];
}

/** Дія з меню «⋯» або картки: запис у users (умова на blocked — щоб не перезаписати чужу зміну) і журнал. */
async function runStaffAction(action, row) {
  if (action === 'block' || action === 'unblock') {
    must(await timed(sb.rpc('set_staff_blocked', { p_uid: row.uid, p_blocked: action === 'block' }), WRITE_TIMEOUT, 'зміна доступу'));
    return;
  }
  const changed = must(await timed(sb.from('users').update(staffPatch(action, me.uid, new Date().toISOString()))
    .eq('uid', row.uid).eq('blocked', false).select('uid').maybeSingle(), WRITE_TIMEOUT, 'зміна доступу'));
  if (!changed) throw new Error('Запис змінився або у вас немає доступу. Оновіть сторінку.');
  await logAction(STAFF_LOG[action], row.uid, row.shop_id);
}

function passwordQuestion(action, row) {
  if (action === 'reset' && row.self_service) {
    return `Скинути пароль для ${row.who} (${row.phone})? Співробітник одразу придумає новий пароль на своєму телефоні — нічого передавати не треба. Дозвіл діє 24 години.`;
  }
  return action === 'reset'
    ? `Скинути пароль для ${row.who} (${row.phone})? Запит зі старої версії застосунку — буде створено тимчасовий пароль, передайте його особисто. Під час входу застосунок попросить придумати новий.`
    : `Відхилити запит з номера ${row.phone}? Співробітник зможе надіслати новий.`;
}

/** Тимчасовий пароль з функції reset-password; показується один раз і ніде не зберігається. */
async function resetPassword(row) {
  const { data, error } = await timed(sb.functions.invoke('reset-password', { body: { request_id: row.id } }), WRITE_TIMEOUT, 'скидання пароля');
  if (error) {
    const response = error.context;
    const body = typeof response?.json === 'function' ? await response.json().catch(() => null) : null;
    throw new Error(resetErrorText(response?.status ?? 0, body?.error));
  }
  if (!data?.password) throw new Error(resetErrorText(0, null));
  return data.password;
}

/** Запит із телефона з секретом: дозволяємо, а пароль співробітник придумає сам (міграція password_self_reset). */
async function allowPassword(row) {
  const { error } = await timed(sb.rpc('password_reset_allow', { p_id: row.id }), WRITE_TIMEOUT, 'скидання пароля');
  if (error) throw new Error(resetErrorText(error.code === '42501' ? 403 : 0, error.message));
  toast(`Готово: ${row.who} придумає новий пароль у застосунку.`);
}

async function rejectPassword(row) {
  const changed = must(await timed(sb.from('password_requests')
    .update({ status: 'rejected', done_by: me.uid, done_at: new Date().toISOString() })
    .eq('id', row.id).eq('status', 'new').select('id').maybeSingle(), WRITE_TIMEOUT, 'запит пароля'));
  if (!changed) throw new Error('Запит уже закрито.');
  await logAction('passwordReject', row.uid ?? row.phone, row.shop_id, row.phone);
}

/** Діалог з тимчасовим паролем: великим шрифтом, «Копіювати», закривається лише кнопкою. */
function showTempPassword(row, password) {
  const wrap = document.createElement('div');
  wrap.className = 'cmd-wrap';
  wrap.innerHTML = `<div class="cmd-box temp-password" role="dialog" aria-modal="true" aria-labelledby="temp-title">
    <h2 id="temp-title">Тимчасовий пароль</h2>
    <p class="muted">${esc(row.who)} · ${esc(row.phone)}</p>
    <output class="secret" id="temp-secret">${esc(password)}</output>
    <p class="muted">Передайте пароль особисто. Він показується лише зараз — після закриття його не буде видно ніде.
      Під час входу застосунок попросить придумати новий.</p>
    <div class="row end"><button type="button" id="temp-copy">${navIcon('copy')}Копіювати</button><button type="button" class="primary" id="temp-close">Готово</button></div>
  </div>`;
  document.body.append(wrap);
  const close = () => wrap.remove();
  wrap.querySelector('#temp-close').onclick = close;
  wrap.onkeydown = event => { if (event.key === 'Escape') close(); };
  wrap.querySelector('#temp-copy').onclick = async () => {
    try { await navigator.clipboard.writeText(password); toast('Пароль скопійовано'); } catch { toast('Не вдалося скопіювати — перепишіть вручну', 'error'); }
  };
  wrap.querySelector('#temp-close').focus();
}

/**
 * Картка співробітника (бічна панель): дані, дії, посада, права за функціями,
 * для адміна мережі — «Керівництво» й журнал свого магазину, останні дії щодо нього.
 * Права, доступ і журнал — окремі запити: якщо щось із них не вдалося, решта картки працює.
 */
async function openStaffCard(row, onChange, changedBefore = false) {
  if (!row) return;
  document.querySelector('.drawer-wrap')?.remove();
  const wrap = document.createElement('div');
  wrap.className = 'drawer-wrap';
  wrap.innerHTML = `<aside class="drawer" role="dialog" aria-modal="true" aria-labelledby="card-title"><p class="muted">Завантаження…</p></aside>`;
  document.body.append(wrap);
  const drawer = wrap.querySelector('.drawer');
  let dirty = changedBefore;
  const close = () => { wrap.remove(); if (dirty) onChange?.(); };
  wrap.onclick = event => { if (event.target === wrap) close(); };
  wrap.onkeydown = event => { if (event.key === 'Escape') close(); };

  const optional = promise => timed(promise, READ_TIMEOUT, 'картка').then(r => (r.error ? null : r.data)).catch(() => null);
  const [fresh, access, history, live, sessions, owners] = await Promise.all([
    optional(sb.from('users').select('uid,name,phone,shop,shop_id,approved,admin,blocked,super_admin,stock_admin,job_title,requested_job_title').eq('uid', row.uid).maybeSingle()),
    me.superAdmin ? optional(sb.from('users').select('*').eq('uid', row.uid).maybeSingle()) : null,
    optional(sb.from('admin_log').select('at,action,by_uid,target,shop_id,details').eq('target', row.uid).order('id', { ascending: false }).limit(8)),
    me.superAdmin ? optional(sb.rpc('security_live')).then(rows => (rows ?? []).find(item => item.uid === row.uid) ?? null) : null,
    me.superAdmin ? optional(sb.from('security_events').select('at,action,ip,device,outcome').eq('by_uid', row.uid)
      .in('action', ['session.allowed', 'session.denied', 'session.revoked', 'session.web', 'session.app']).order('id', { ascending: false }).limit(10)) : null,
    me.superAdmin ? optional(sb.rpc('network_owner_uids')) : null,
  ]);
  if (!wrap.isConnected) return;
  const person = { ...row, ...(fresh ?? {}) };
  const lines = history?.length ? await enrichRows(sb, 'audit', history).catch(() => history) : [];
  if (!wrap.isConnected) return;

  const name = String(person.name || '').trim() || 'Без імені';
  const initials = name.split(/\s+/u).slice(0, 2).map(part => Array.from(part)[0]).join('').toUpperCase();
  const actions = staffActions(person, me);
  const editable = (me.shopAdmin || me.superAdmin) && person.uid !== me.uid && !(person.super_admin && !me.superAdmin);
  const [shopName, mall] = shopLines(person.shop);
  const role = person.super_admin ? 'Адмін мережі' : person.stock_admin ? 'Адмін залишків' : person.admin ? 'Адмін магазину' : 'Консультант';
  const state = person.blocked ? ['blocked', 'Заблоковано'] : person.approved ? ['approved', 'Активний'] : ['pending', 'Очікує'];
  const perms = permissionRows(person.job_title, person.approved && !person.blocked);
  const appLogin = lastAppLogin(sessions);

  drawer.innerHTML = `
    <header class="drawer-head">
      <span class="initials" aria-hidden="true">${esc(initials)}</span>
      <div><h2 id="card-title">${esc(name)}</h2><small>${esc(person.phone || '')}</small></div>
      <button type="button" class="link icon-only" id="card-close" aria-label="Закрити" title="Закрити (Esc)">${navIcon('close')}</button>
    </header>
    <div class="drawer-body">
      <dl class="facts">
        <dt>Магазин</dt><dd>${esc(shopName || '—')}${mall ? `<small>${esc(mall)}</small>` : ''}</dd>
        <dt>Роль</dt><dd>${role}</dd>
        <dt>Статус</dt><dd><span class="status-pill ${state[0]}">${state[1]}</span></dd>
        <dt>Останній вхід</dt><dd>${esc(person.seen === undefined ? '—' : lastSeenText(person.seen))}</dd>
      </dl>
      ${actions.length ? `<div class="row card-actions">${actions.map(action => `<button type="button" data-act="${action}" class="${action === 'approve' || action === 'unblock' ? 'primary' : action === 'block' ? 'danger-outline' : ''}">${action === 'approve' ? 'Підтвердити' : STAFF_ACTION_LABELS[action]}</button>`).join('')}</div>` : ''}
      <p class="error" role="alert" id="card-error" hidden></p>

      ${me.superAdmin ? `<section class="card-section">
        <h3>Входи й пристрій</h3>
        ${live ? `<dl class="facts">
          <dt>Зараз</dt><dd><span class="seen ${onlineState(live.last_seen_at).online ? 'on' : ''}"><span class="dot ${onlineState(live.last_seen_at).online ? 'ok pulse' : 'off'}"></span>${esc(onlineState(live.last_seen_at).text)}</span></dd>
          <dt>Телефон</dt><dd>${esc(live.device || (live.app_device ? 'Не прив’язано — працює з веб-версії' : 'Не прив’язано'))}${live.shared_with ? `<small class="shared">Також на цьому телефоні: ${esc(live.shared_with)}</small>` : ''}</dd>
          <dt>IP телефону</dt><dd class="mono">${esc(live.last_ip || '—')}</dd>
          <dt>iPhone / веб</dt><dd>${appLogin ? `${esc(when(appLogin.at))}${appLogin.device ? `<small>${esc(appLogin.device)}</small>` : ''}${appLogin.ip ? `<small class="mono">IP ${esc(appLogin.ip)}</small>` : ''}` : 'Не входив'}</dd>
          <dt>Вебадмінка</dt><dd>${live.web_seen_at ? esc(when(live.web_seen_at)) : 'Не входив'}</dd>
          <dt>Прив’язка</dt><dd><span class="status-pill ${bindingState(live)[0]}">${esc(bindingState(live)[1])}</span></dd>
        </dl>` : '<p class="muted">Дані про входи з’являться після оновлення бази (міграція security_control).</p>'}
        ${sessions?.length ? `<ol class="timeline">${sessions.map(item => `<li><b>${esc(securityTitle(item.action))}</b>
          <small>${esc(when(item.at))}${item.ip ? ` · IP ${esc(item.ip)}` : ''}${item.device ? ` · ${esc(item.device)}` : ''}${outcomeText(item.outcome) ? ` · ${esc(outcomeText(item.outcome))}` : ''}</small></li>`).join('')}</ol>`
          : sessions ? '<p class="muted">Входів ще не записано.</p>' : ''}
        <small>Телефон підтверджує себе кожні 30 с; у журнал вхід пишеться за новим IP або раз на годину. iPhone і веб-версія — так само, IP визначає сервер.</small>
      </section>
      ${owners?.includes(person.uid) ? '<section class="card-section"><h3>Ролі в мережі</h3><p class="muted">Власник мережі: ролі й доступ з адмінки не змінюються.</p></section>'
        : person.approved && !person.blocked && person.uid !== me.uid ? `<section class="card-section">
        <h3>Ролі в мережі</h3>
        ${me.owner ? `<label class="switch-row"><input type="checkbox" role="switch" data-role="super" ${person.super_admin ? 'checked' : ''}>
          <span>Адмін мережі<small>Усі магазини, співробітники, безпека, журнали — як у вас</small></span></label>` : ''}
        <label class="switch-row"><input type="checkbox" role="switch" data-role="stock" ${person.stock_admin ? 'checked' : ''}>
          <span>Адмін залишків<small>Завантаження залишків, новинок і акцій</small></span></label>
        ${me.owner ? '' : '<small>Адміна мережі призначає лише власник мережі.</small>'}
      </section>` : ''}` : ''}

      ${me.superAdmin ? `<section class="card-section">
        <h3>ПІБ</h3>
        <div class="row link-store"><input id="card-name" type="text" maxlength="200" autocomplete="off" aria-label="Прізвище, ім’я, по батькові" value="${esc(person.name || '')}">
        <button type="button" class="tonal" id="card-name-save" disabled>Зберегти</button></div>
        <small>Співробітник побачить нове ПІБ у застосунку; зміна — у «Журнал дій».</small>
      </section>` : ''}

      ${me.superAdmin && editable && !person.super_admin ? `<section class="card-section">
        <h3>Перевести в інший магазин</h3>
        <div class="row link-store"><select id="card-shop" aria-label="Новий магазин"><option value="">Виберіть магазин…</option>
          ${(await loadShopOptions()).filter(shop => shop.id !== person.shop_id).map(shop => `<option value="${esc(shop.id)}">${esc(shop.label)}${shop.region ? ` · ${esc(shop.region)}` : ''}</option>`).join('')}
        </select><button type="button" class="tonal" id="card-transfer" disabled>Перевести</button></div>
        <small>Права адміна старого магазину знімаються; посада лишається.</small>
      </section>` : ''}

      <section class="card-section">
        <h3>Посада</h3>
        ${JOB_TITLES[person.requested_job_title] ? `<p>Посада в анкеті: ${esc(JOB_TITLES[person.requested_job_title])}</p>` : ''}
        <select id="card-job" aria-label="Посада" ${editable && !person.super_admin ? '' : 'disabled'}>
          <option value="">Не вказано</option>
          ${Object.entries(JOB_TITLES).map(([code, title]) => `<option value="${code}"${code === person.job_title ? ' selected' : ''}>${title}</option>`).join('')}
        </select>
        <small>Керуючий і заступник можуть блокувати співробітників.</small>
      </section>

      <section class="card-section">
        <h3>Права в застосунку</h3>
        <ul class="perm-list">${perms.map(item => `<li><label class="switch-row">
          <input type="checkbox" role="switch" ${item.allowed ? 'checked' : ''} disabled>
          <span>${esc(item.label)}</span>
        </label></li>`).join('')}</ul>
        <small>Права застосовуються автоматично після підтвердження анкети.</small>
      </section>

      ${me.superAdmin && !person.super_admin ? `<section class="card-section">
        <h3>Доступ</h3>
        ${access == null ? '<p class="muted">Ще не ввімкнено на сервері.</p>' : `
          <label class="switch-row"><input type="checkbox" role="switch" id="card-leadership" ${access.leadership ? 'checked' : ''} ${editable ? '' : 'disabled'}>
            <span>Керівництво<small>Бачить усю мережу, лише перегляд</small></span></label>
          <label class="switch-row"><input type="checkbox" role="switch" id="card-audit" ${access.audit_access ? 'checked' : ''} ${editable ? '' : 'disabled'}>
            <span>Журнал дій свого магазину<small>Діє для керуючого й заступника</small></span></label>${'stock_counts' in access ? `
          <label class="switch-row"><input type="checkbox" role="switch" id="card-counts" ${access.stock_counts ? 'checked' : ''} ${editable ? '' : 'disabled'}>
            <span>Бачить кількість у залишках<small>Скільки штук у магазинах, навіть якщо для всієї мережі кількість прихована</small></span></label>` : ''}${'highlight_counts' in access ? `
          <label class="switch-row"><input type="checkbox" role="switch" id="card-highlight-counts" ${access.highlight_counts ? 'checked' : ''} ${editable ? '' : 'disabled'}>
            <span>Бачить кількість новинок і акцій<small>На головній: «625 товарів», «31 акцій». За замовчуванням приховано</small></span></label>` : ''}`}
      </section>` : ''}

      <section class="card-section">
        <h3>Останні дії щодо співробітника</h3>
        ${lines.length ? `<ol class="timeline">${lines.map(line => `<li><b>${esc(auditTitle(line.action))}</b>
            <small>${esc(when(line.at))} · ${esc(line.who ?? 'Адмін')}${detailsText(line.details) ? ` · ${esc(detailsText(line.details))}` : ''}</small></li>`).join('')}</ol>`
          : `<p class="muted">${history == null ? 'Журнал недоступний.' : 'Записів немає.'}</p>`}
      </section>
    </div>`;

  drawer.querySelector('#card-close').onclick = close;
  drawer.querySelector('#card-close').focus();
  const errorBox = drawer.querySelector('#card-error');
  const fail = error => { errorBox.hidden = false; errorBox.textContent = errorText(error); };
  const refresh = async message => { dirty = true; toast(message); await loadCounts(); openStaffCard(person, onChange, true); };

  drawer.querySelectorAll('[data-act]').forEach(button => {
    button.onclick = async () => {
      const action = button.dataset.act;
      if (!await confirmDialog(staffQuestion(action, person))) return;
      button.disabled = true;
      try { await runStaffAction(action, person); await refresh('Збережено'); } catch (error) { button.disabled = false; fail(error); }
    };
  });

  const target = drawer.querySelector('#card-shop');
  const nameInput = drawer.querySelector('#card-name');
  const nameSave = drawer.querySelector('#card-name-save');
  if (nameInput) {
    nameInput.oninput = () => { nameSave.disabled = cleanStaffName(nameInput.value) === cleanStaffName(person.name); };
    nameInput.onkeydown = event => { if (event.key === 'Enter' && !nameSave.disabled) nameSave.click(); };
    nameSave.onclick = async () => {
      const problem = staffNameError(nameInput.value);
      if (problem) { fail(new Error(problem)); return; }
      const next = cleanStaffName(nameInput.value);
      if (!await confirmDialog({ title: 'Змінити ПІБ?', text: `«${name}» → «${next}»`, ok: 'Змінити' })) return;
      nameSave.disabled = true;
      try {
        must(await timed(sb.rpc('set_staff_name', { p_uid: person.uid, p_name: next }), WRITE_TIMEOUT, 'ПІБ'));
        await refresh(`ПІБ змінено: ${next}`);
      } catch (error) { nameSave.disabled = false; fail(error); }
    };
  }
  const transfer = drawer.querySelector('#card-transfer');
  if (target) {
    target.onchange = () => { transfer.disabled = !target.value; };
    transfer.onclick = async () => {
      const shop = shopOptions.find(item => item.id === target.value);
      if (!shop || !await confirmDialog(`Перевести ${name} у «${shop.label}»? Права адміна буде знято, співробітник побачить дані нового магазину.`)) return;
      transfer.disabled = true;
      try {
        const changed = must(await timed(sb.from('users').update(transferPatch(shop, me.uid)).eq('uid', person.uid).select('uid').maybeSingle(), WRITE_TIMEOUT, 'перевід'));
        if (!changed) throw new Error('Немає прав перевести цього співробітника.');
        await logAction('transfer', person.uid, shop.id, `з «${shopLines(person.shop)[0] || person.shop_id}» у «${shop.label}»`);
        await refresh(`Переведено в «${shop.label}»`);
      } catch (error) { transfer.disabled = false; fail(error); }
    };
  }
  const job = drawer.querySelector('#card-job');
  job.onchange = async () => {
    job.disabled = true;
    try {
      const changed = must(await timed(sb.from('users').update({ job_title: job.value }).eq('uid', person.uid).select('uid').maybeSingle(), WRITE_TIMEOUT, 'посада'));
      if (!changed) throw new Error('Немає прав змінити посаду.');
      await logAction('jobTitle', person.uid, person.shop_id, JOB_TITLES[job.value] ?? 'Без посади');
      await refresh(`Посада: ${JOB_TITLES[job.value] ?? 'не вказано'}`);
    } catch (error) { job.disabled = false; job.value = person.job_title ?? ''; fail(error); }
  };

  drawer.querySelectorAll('[data-role]').forEach(box => {
    box.onchange = async () => {
      const role = box.dataset.role;
      const title = role === 'super' ? 'адміна мережі' : 'адміна залишків';
      if (!await confirmDialog(box.checked ? `Дати ${name} права ${title}?${role === 'super' ? ' Людина бачитиме й змінюватиме все в мережі, крім власника.' : ''}` : `Зняти з ${name} права ${title}?`)) {
        box.checked = !box.checked;
        return;
      }
      box.disabled = true;
      try {
        must(await timed(sb.rpc('set_network_role', { p_uid: person.uid, p_role: role, p_on: box.checked }), WRITE_TIMEOUT, 'ролі'));
        await refresh(box.checked ? `Призначено ${title}` : `Права ${title} знято`);
      } catch (error) { box.disabled = false; box.checked = !box.checked; fail(error); }
    };
  });
  const leadership = drawer.querySelector('#card-leadership');
  const audit = drawer.querySelector('#card-audit');
  const counts = drawer.querySelector('#card-counts');
  if (counts) counts.onchange = async () => {
    counts.disabled = true;
    try {
      must(await timed(sb.rpc('set_staff_stock_counts', { p_uid: person.uid, p_on: counts.checked }), WRITE_TIMEOUT, 'кількість'));
      await refresh(counts.checked ? 'Кількість показується' : 'Кількість приховано');
    } catch (error) { counts.disabled = false; counts.checked = !counts.checked; fail(error); }
  };
  const highlightCounts = drawer.querySelector('#card-highlight-counts');
  if (highlightCounts) highlightCounts.onchange = async () => {
    highlightCounts.disabled = true;
    try {
      must(await timed(sb.rpc('set_staff_highlight_counts', { p_uid: person.uid, p_on: highlightCounts.checked }), WRITE_TIMEOUT, 'кількість'));
      await refresh(highlightCounts.checked ? 'Кількість новинок і акцій показується' : 'Кількість новинок і акцій приховано');
    } catch (error) { highlightCounts.disabled = false; highlightCounts.checked = !highlightCounts.checked; fail(error); }
  };
  [leadership, audit].filter(Boolean).forEach(box => {
    box.onchange = async () => {
      box.disabled = true;
      try {
        must(await timed(sb.rpc('set_staff_access', {
          p_uid: person.uid, p_leadership: box === leadership ? box.checked : null, p_audit_access: box === audit ? box.checked : null,
        }), WRITE_TIMEOUT, 'доступ'));
        await refresh('Доступ збережено');
      } catch (error) { box.disabled = false; box.checked = !box.checked; fail(error); }
    };
  });
}

// ---------- Картки товару й магазину ----------

/** Діалог з одним полем (замість window.prompt): Enter — зберегти, Esc — скасувати. Повертає текст або null. */
function askText(title, hint, value = '', max = 60) {
  return new Promise(resolve => {
    const wrap = document.createElement('div');
    wrap.className = 'cmd-wrap';
    wrap.innerHTML = `<form class="cmd-box ask-box" role="dialog" aria-modal="true" aria-labelledby="ask-title">
      <h2 id="ask-title">${esc(title)}</h2>
      <label><span class="muted">${esc(hint)}</span><input id="ask-value" maxlength="${max}" value="${esc(value)}" required autocomplete="off"></label>
      <div class="row end"><button type="button" id="ask-cancel">Скасувати</button><button type="submit" class="primary">Зберегти</button></div>
    </form>`;
    document.body.append(wrap);
    const input = wrap.querySelector('#ask-value');
    const done = result => { wrap.remove(); resolve(result); };
    wrap.querySelector('form').onsubmit = event => { event.preventDefault(); done(input.value.trim().slice(0, max) || null); };
    wrap.querySelector('#ask-cancel').onclick = () => done(null);
    wrap.onkeydown = event => { if (event.key === 'Escape') done(null); };
    wrap.onclick = event => { if (event.target === wrap) done(null); };
    input.focus();
    input.select();
  });
}

/** Бічна панель-картка: шапка з назвою й «Закрити»; тіло заповнює виклик. */
function drawerShell(title, sub, badge) {
  document.querySelector('.drawer-wrap')?.remove();
  const wrap = document.createElement('div');
  wrap.className = 'drawer-wrap';
  wrap.innerHTML = `<aside class="drawer" role="dialog" aria-modal="true" aria-labelledby="drawer-title">
    <header class="drawer-head">${badge}
      <div><h2 id="drawer-title">${esc(title)}</h2><small>${esc(sub)}</small></div>
      <button type="button" class="link icon-only" id="drawer-close" aria-label="Закрити" title="Закрити (Esc)">${navIcon('close')}</button>
    </header>
    <div class="drawer-body"><p class="muted">Завантаження…</p></div></aside>`;
  document.body.append(wrap);
  const handlers = [];
  const close = () => { wrap.remove(); handlers.forEach(fn => fn()); };
  wrap.onclick = event => { if (event.target === wrap) close(); };
  wrap.onkeydown = event => { if (event.key === 'Escape') close(); };
  wrap.querySelector('#drawer-close').onclick = close;
  wrap.querySelector('#drawer-close').focus();
  return { wrap, body: wrap.querySelector('.drawer-body'), onClose: fn => handlers.push(fn) };
}

/** Товар на сайті мережі через посередника: за артикулом, інакше за штрихкодом. */
async function findOnSite(row) {
  const ask = async query => {
    const response = await fetch(`${proxyBase()}/chudo-ostriv.com.ua/graphql`, {
      method: 'POST', headers: { 'content-type': 'application/json', store: 'ua', accept: 'application/json' }, body: siteSearchBody(query),
    });
    if (!response.ok) throw new Error(`Сайт не відповів (${response.status}).`);
    return response.json();
  };
  if (row.article) {
    const found = siteProduct(await ask(row.article), { article: row.article });
    if (found) return found;
  }
  return row.barcode ? siteProduct(await ask(row.barcode), { article: row.article, byBarcode: true }) : null;
}

/** Картка товару: фото й ціна з сайту, дані 1С, залишки по магазинах мережі. */
async function openProductCard(row) {
  if (!row) return;
  const money = value => esc(new Intl.NumberFormat('uk-UA', { style: 'currency', currency: 'UAH' }).format(value));
  const { wrap, body } = drawerShell(row.name || 'Товар', [row.article && `Арт. ${row.article}`, row.barcode].filter(Boolean).join(' · '),
    `<span class="initials" aria-hidden="true">${navIcon('products')}</span>`);
  const optional = promise => timed(promise, READ_TIMEOUT, 'картка товару').then(r => (r.error ? null : r.data)).catch(() => null);
  const [stock, stores, shops, site] = await Promise.all([
    row.q ? row.q : optional(sb.from('stock').select('q').eq('barcode', row.barcode).maybeSingle()).then(r => r?.q ?? {}),
    optional(sb.from('stores').select('code,name,city,shop_id')),
    optional(sb.from('shops').select('id,address')),
    timed(findOnSite(row), 15_000, 'сайт').catch(error => ({ error })),
  ]);
  if (!wrap.isConnected) return;
  const byShop = stockByShop(stock, stores ?? [], shops ?? []);
  const siteBlock = site?.error ? `<p class="muted">Сайт зараз недоступний: ${esc(errorText(site.error))}</p>`
    : !site ? `<p class="muted">На сайті не знайдено${row.article ? ` за артикулом ${esc(row.article)}` : ''}${row.barcode ? ` чи штрихкодом ${esc(row.barcode)}` : ''}.</p>`
      : `<div class="site-product">
          ${site.image ? `<img src="${esc(site.image)}" alt="" loading="lazy">` : `<span class="no-photo">${navIcon('products')}<small>Без фото</small></span>`}
          <div>
            <p class="price">${site.price != null ? money(site.price) : '—'}${site.oldPrice ? ` <s>${money(site.oldPrice)}</s>` : ''}${site.discount ? ` <span class="scope-chip stores">−${site.discount}%</span>` : ''}</p>
            <p><span class="status-pill ${site.inStock ? 'approved' : 'replaced'}">${site.inStock ? 'Є на сайті' : 'Немає на сайті'}</span></p>
            ${site.name && site.name !== row.name ? `<small>На сайті: ${esc(site.name)}</small>` : ''}
            ${site.url ? `<a class="link-out" href="${esc(site.url)}" target="_blank" rel="noopener">Відкрити на сайті ↗</a>` : ''}
          </div>
        </div>`;
  body.innerHTML = `
    <section class="card-section first">${siteBlock}</section>
    <section class="card-section">
      <h3>Дані 1С</h3>
      <dl class="facts">
        <dt>Артикул</dt><dd class="mono">${esc(row.article || '—')}</dd>
        <dt>Штрихкод</dt><dd class="mono">${esc(row.barcode || '—')}</dd>
        <dt>Код 1С</dt><dd class="mono">${esc(row.code || '—')}</dd>
        ${row.promo_price != null ? `<dt>Акційна ціна</dt><dd>${money(row.promo_price)}</dd>` : ''}
      </dl>
    </section>
    <section class="card-section">
      <div class="row between"><h3>Залишки по магазинах</h3><b class="total">${fmt(byShop.total)} шт</b></div>
      ${byShop.rows.length ? `${byShop.rows.length > 8 ? '<label class="search-field mini">' + navIcon('search') + '<input type="search" id="stock-filter" placeholder="Магазин або місто" aria-label="Знайти магазин"></label>' : ''}
        <ul class="stock-list">${byShop.rows.map(item => `<li data-text="${esc(`${item.name} ${item.mall} ${item.city}`.toLowerCase())}">
          <span><b>${esc(item.name)}</b>${item.mall || item.city ? `<small>${esc([item.mall, item.city].filter(Boolean).join(' · '))}</small>` : ''}</span><span class="qty">${fmt(item.qty)}</span></li>`).join('')}</ul>
        ${byShop.empty ? `<small>Ще в ${fmt(byShop.empty)} магазинах — 0 шт.</small>` : ''}`
        : '<p class="muted">У жодному магазині немає (за останнім звітом 1С).</p>'}
    </section>`;
  const filter = body.querySelector('#stock-filter');
  if (filter) filter.oninput = () => {
    const term = filter.value.trim().toLowerCase();
    body.querySelectorAll('.stock-list li').forEach(item => { item.hidden = Boolean(term) && !item.dataset.text.includes(term); });
  };
}

/** Картка магазину: склад 1С (перепривʼязати), співробітники, принтери, комп’ютери. */
async function openShopCard(row, onChange, changedBefore = false) {
  if (!row) return;
  const [shopName, mall] = shopLines(row.address);
  const { wrap, body, onClose } = drawerShell(shopName || row.id, [mall, row.city].filter(Boolean).join(' · '),
    `<span class="initials" aria-hidden="true">${navIcon('shops')}</span>`);
  let dirty = changedBefore;
  onClose(() => { if (dirty) onChange?.(); });
  const optional = promise => timed(promise, READ_TIMEOUT, 'картка магазину').then(r => (r.error ? null : r.data)).catch(() => null);
  const [staff, printers, devices, stores] = await Promise.all([
    optional(sb.from('users').select('uid,name,phone,shop,shop_id,approved,admin,blocked,super_admin,stock_admin,job_title').eq('shop_id', row.id)),
    optional(sb.from('printers').select('id,name,model,shop_id,kind,transport,agent_id,last_seen').eq('shop_id', row.id)),
    optional(sb.from('devices').select('uid,name,shop_id,paired_at').eq('shop_id', row.id)),
    me.canImport ? optional(sb.from('stores').select('code,name,city,shop_id').order('code')) : null,
  ]);
  const printerRows = printers?.length ? await enrichRows(sb, 'printers', printers).catch(() => printers) : [];
  if (!wrap.isConnected) return;
  const people = (staff ?? []).filter(person => !person.super_admin).sort((a, b) => Number(a.approved) - Number(b.approved) || String(a.name).localeCompare(String(b.name), 'uk'));
  const store = (stores ?? []).find(item => item.code === row.code1c);
  const pill = person => (person.blocked ? ['blocked', 'Заблоковано'] : person.approved ? ['approved', 'Активний'] : ['pending', 'Очікує']);
  body.innerHTML = `
    <dl class="facts">
      <dt>Місто</dt><dd>${esc(row.city || row.region || '—')}</dd>
      <dt>Склад 1С</dt><dd>${row.code1c ? `<b class="mono">${esc(row.code1c)}</b>${store?.name ? `<small>${esc(store.name)}</small>` : ''}` : '<span class="status-pill pending">Не прив’язано</span>'}</dd>
      <dt>Код магазину</dt><dd class="mono">${esc(row.id)}</dd>
    </dl>
    ${stores ? `<section class="card-section">
      <h3>Склад 1С для залишків</h3>
      <div class="row link-store"><select id="shop-store" aria-label="Склад 1С">
        <option value="">— не прив’язано —</option>
        ${stores.map(item => `<option value="${esc(item.code)}"${item.code === row.code1c ? ' selected' : ''}>${esc(item.code)} · ${esc(item.name || 'без назви')}${item.city ? ` (${esc(item.city)})` : ''}${item.shop_id && item.shop_id !== row.id ? ' — зайнятий' : ''}</option>`).join('')}
      </select><button type="button" class="tonal" id="shop-store-save" disabled>Зберегти</button></div>
      <small>Від складу залежить «У вашому магазині» в застосунку. Зайнятий склад перейде до цього магазину.</small>
      <p class="error" role="alert" id="shop-error" hidden></p>
    </section>` : ''}
    <section class="card-section">
      <div class="row between"><h3>Співробітники</h3><small>${fmt(people.filter(person => person.approved).length)} активних</small></div>
      ${people.length ? `<ul class="people">${people.map((person, index) => `<li><button type="button" class="row-link" data-person="${index}">
        <span><b>${esc(person.name || 'Без імені')}</b><small>${esc(JOB_TITLES[person.job_title] ?? (person.admin ? 'Адмін магазину' : 'Посада не вказана'))}</small></span>
        <span class="status-pill ${pill(person)[0]}">${pill(person)[1]}</span></button></li>`).join('')}</ul>` : `<p class="muted">${staff == null ? 'Немає доступу до співробітників цього магазину.' : 'Ще ніхто не зареєструвався.'}</p>`}
    </section>
    <section class="card-section">
      <h3>Принтери</h3>
      ${printerRows.length ? `<ul class="people">${printerRows.map(item => `<li><span><b>${esc(item.name || item.model || item.id)}</b><small>${esc([item.model, item.kind === 'a4' ? 'A4' : '40×24'].filter(Boolean).join(' · '))}</small></span>
        <span class="status-pill ${{ online: 'approved', error: 'pending', offline: 'blocked', network: 'replaced' }[item.state?.kind] ?? ''}">${esc(item.state?.text ?? '—')}</span></li>`).join('')}</ul>` : '<p class="muted">Принтерів ще немає — телефон знайде їх у мережі магазину.</p>'}
    </section>
    <section class="card-section">
      <h3>Комп’ютери з «ЧудоСкан Друк»</h3>
      ${devices?.length ? `<ul class="people">${devices.map(item => `<li><span><b>${esc(item.name || 'Без назви')}</b><small>Підключено ${esc(when(item.paired_at))}</small></span></li>`).join('')}</ul>` : '<p class="muted">Не підключено.</p>'}
    </section>`;

  body.querySelectorAll('[data-person]').forEach(button => {
    button.onclick = () => openStaffCard(people[Number(button.dataset.person)], onChange);
  });
  const select = body.querySelector('#shop-store');
  const save = body.querySelector('#shop-store-save');
  if (select) {
    select.onchange = () => { save.disabled = select.value === (row.code1c ?? ''); };
    save.onclick = async () => {
      const code = select.value;
      const taken = stores.find(item => item.code === code && item.shop_id && item.shop_id !== row.id);
      if (!await confirmDialog(code ? `Прив’язати склад 1С ${code} до «${shopName}»?${taken ? ' Зараз він прив’язаний до іншого магазину — там «У вашому магазині» зникне.' : ''}` : `Відв’язати склад 1С від «${shopName}»? Продавці не бачитимуть «У вашому магазині».`)) return;
      save.disabled = true;
      const errorBox = body.querySelector('#shop-error');
      errorBox.hidden = true;
      try {
        if (row.code1c && row.code1c !== code) must(await timed(sb.rpc('store_link', { p_code: row.code1c, p_shop: null }), WRITE_TIMEOUT, 'склад 1С'));
        if (code) must(await timed(sb.rpc('store_link', { p_code: code, p_shop: row.id }), WRITE_TIMEOUT, 'склад 1С'));
        await logAction('linkStore', code || row.code1c, row.id, code ? `склад ${code}` : 'відв’язано');
        dirty = true;
        toast(code ? `Склад ${code} прив’язано` : 'Склад відв’язано');
        openShopCard({ ...row, code1c: code || null }, onChange, true);
      } catch (error) {
        save.disabled = false;
        errorBox.hidden = false;
        errorBox.textContent = errorText(error);
      }
    };
  }
}

// ---------- «Налаштування мережі»: усі перемикачі мережі в одному місці, як у налаштуваннях Google ----------

async function settingsView() {
  if (!me || !canViewSection('settings', me)) return;
  const title = 'Налаштування мережі';
  const sub = 'Що бачать співробітники і як вони входять';
  importWorkspace('settings', title, '<div class="card" role="status">Завантаження…</div>', '', sub);
  const shell = app.querySelector('.workspace');
  const [countsRows, policyRows, liveRows, pricesRows, pauseRows] = await Promise.all([
    timed(sb.rpc('stock_counts_setting'), READ_TIMEOUT, 'кількість').then(must).catch(() => null),
    timed(sb.rpc('security_policy'), READ_TIMEOUT, 'прив’язка').then(must).catch(() => null),
    timed(sb.rpc('security_live'), READ_TIMEOUT, 'онлайн').then(must).catch(() => null),
    timed(sb.rpc('store_prices_setting'), READ_TIMEOUT, 'ціна магазину').then(must).catch(() => null),
    timed(sb.rpc('maintenance_state'), READ_TIMEOUT, 'перерва').then(must).catch(() => null),
  ]);
  if (!shell.isConnected) return;
  const counts = stockCountsState(countsRows);
  const prices = storePricesVisibleState(pricesRows);
  const pause = maintenanceState(pauseRows);
  const policy = (policyRows ?? [])[0] ?? null;
  const unbound = (liveRows ?? []).filter(row => row.approved && !row.blocked && !row.bound && !row.exempt).length;
  const missing = '<p class="muted">Не вдалося завантажити. Оновіть сторінку; якщо не допоможе — на сервері ще немає міграції.</p>';
  const security = policy
    ? settingHtml({
      id: 'set-enforce', icon: navIcon('lock'), title: 'Лише з прив’язаного телефону', checked: policy.enforce_all,
      text: policy.enforce_all
        ? 'Увімкнено для всієї мережі: без підтвердженого телефону доступу до даних немає.'
        : 'Вільний режим: входять як раніше; новий телефон чекає підтвердження в «Доступ пристроїв».',
      note: unbound ? `Без прив’язаного телефону зараз: ${unbound}` : '',
    }) + (policy.one_account_per_device == null ? '' : settingHtml({
      id: 'set-one-account', icon: navIcon('phone'), title: 'Один телефон — один обліковий запис', checked: policy.one_account_per_device,
      text: policy.one_account_per_device
        ? 'З телефону, прив’язаного до іншого співробітника, увійти не можна.'
        : 'Вимкнено: лише видно, де на одному телефоні кілька облікових записів.',
      note: policy.shared_devices ? `Спільних телефонів зараз: ${policy.shared_devices}` : '',
    }))
    : missing;
  importWorkspace('settings', title, `
    ${pause?.active ? '<div class="banner warn" role="status"><span><b>Іде технічна перерва.</b> Співробітники не можуть працювати, доки ви її не завершите.</span></div>' : ''}
    <section class="card m3-settings" aria-labelledby="set-pause">
      <h2 id="set-pause">Технічна перерва</h2>
      ${pause ? settingHtml({
        id: 'set-pause-on', icon: navIcon('lock'), title: 'Технічна перерва на Android і у веб-версії', checked: pause.active, text: maintenanceText(pause),
        note: pause.active && pause.since ? `З ${when(pause.since)}` : '',
      }) : missing}
    </section>
    <section class="card m3-settings" aria-labelledby="set-stock">
      <h2 id="set-stock">Залишки</h2>
      ${counts ? settingHtml({
        id: 'set-counts', icon: navIcon('eye'), title: 'Показувати кількість співробітникам', checked: counts.visible, text: counts.text,
      }) : missing}
      ${prices ? settingHtml({
        id: 'set-store-prices', icon: navIcon('eye'), title: 'Показувати ціну магазину співробітникам', checked: prices.visible, text: prices.text,
      }) : missing}
    </section>
    <section class="card m3-settings" aria-labelledby="set-security">
      <h2 id="set-security">Безпека входу</h2>
      ${security}
    </section>
    <p class="muted m3-settings-note">Кожна зміна записується в «Журнал дій».</p>`, '', sub);

  // Перемикач: питаємо, зберігаємо, показуємо результат; відмова чи помилка — повертаємо як було.
  const bind = (id, question, save, done) => {
    const box = $('#' + id);
    if (!box) return;
    box.onchange = async () => {
      const on = box.checked;
      if (!await confirmDialog(question(on), { ok: on ? 'Увімкнути' : 'Вимкнути', danger: !on })) { box.checked = !on; return; }
      box.disabled = true;
      try {
        must(await timed(save(on), WRITE_TIMEOUT, 'налаштування'));
        toast(done(on));
        await settingsView();
      } catch (error) {
        box.checked = !on;
        box.disabled = false;
        toast(errorText(error), 'error');
      }
    };
  };
  const pauseBox = $('#set-pause-on');
  if (pauseBox) pauseBox.onchange = async () => {
    const on = pauseBox.checked;
    let text = null;
    if (on) {
      text = await askText('Увімкнути технічну перерву?', 'Співробітники на Android і у веб-версії побачать цей текст і не зможуть працювати. Адміни мережі — працюють.', MAINTENANCE_DEFAULT, MAINTENANCE_MAX);
      if (!text) { pauseBox.checked = false; return; }
    } else if (!await confirmDialog(maintenanceOffQuestion(), { ok: 'Завершити' })) { pauseBox.checked = true; return; }
    pauseBox.disabled = true;
    try {
      must(await timed(sb.rpc('set_maintenance', { p_on: on, p_text: text }), WRITE_TIMEOUT, 'перерва'));
      toast(on ? 'Технічну перерву ввімкнено' : 'Технічну перерву завершено');
      await settingsView();
    } catch (error) {
      pauseBox.checked = !on;
      pauseBox.disabled = false;
      toast(errorText(error), 'error');
    }
  };
  bind('set-counts', stockCountsQuestion, on => sb.rpc('set_stock_counts_visible', { p_on: on }),
    on => (on ? 'Кількість показується співробітникам' : 'Кількість приховано: лише «є» / «немає»'));
  bind('set-store-prices', storePricesQuestion, on => sb.rpc('set_store_prices_visible', { p_on: on }),
    on => (on ? 'Ціна магазину показується співробітникам' : 'Ціну магазину приховано: лише ціна сайту'));
  bind('set-enforce', on => (on
    ? `Увімкнути прив’язку до телефону для всієї мережі?\n\n• Співробітник працює лише з підтвердженого телефону; з іншого — доступу немає.\n• Зараз без телефону: ${unbound} — вони втратять доступ, доки не підтвердите їхній телефон.\n• Адмінам, які працюють з ПК, додайте «Виняток для браузера».`
    : 'Вимкнути обов’язкову прив’язку?\n\nСпівробітники знову зможуть входити з будь-якого телефону (нові все одно з’являтимуться в «Доступ пристроїв»).'),
  on => sb.rpc('set_device_policy', { p_enforce: on }), on => (on ? 'Прив’язку ввімкнено для всієї мережі' : 'Прив’язку вимкнено'));
  bind('set-one-account', on => (on
    ? `Увімкнути «Один телефон — один обліковий запис»?\n\n• З телефону, прив’язаного до іншого співробітника, увійти не можна.\n• Старі версії застосунку попросять оновитися.\n• Спільних телефонів зараз: ${policy?.shared_devices ?? 0}. Перенесіть їх на потрібних людей у «Доступ пристроїв».`
    : 'Вимкнути правило?\n\nНа одному телефоні знову зможуть працювати кілька облікових записів.'),
  on => sb.rpc('set_one_account_per_device', { p_on: on }), on => (on ? 'Один телефон — один обліковий запис: увімкнено' : 'Правило вимкнено'));
}

// ---------- «Повідомлення співробітникам»: розсилка за посадами, системне сповіщення на Android ----------

const noticeDraft = { title: '', body: '', jobs: ['manager', 'senior'] };

async function noticesView() {
  if (!me || !canViewSection('notices', me)) return;
  const title = 'Повідомлення співробітникам';
  const sub = 'Android — сповіщення на телефоні, веб-версія — вікно при відкритті';
  importWorkspace('notices', title, '<div class="card" role="status">Завантаження…</div>', '', sub);
  const shell = app.querySelector('.workspace');
  const sent = await timed(sb.rpc('staff_notices_sent'), READ_TIMEOUT, 'повідомлення').then(must).catch(error => ({ error }));
  if (!shell.isConnected) return;
  const rows = Array.isArray(sent) ? sent : [];
  const chip = job => `<button type="button" data-job="${job}" aria-pressed="${noticeDraft.jobs.includes(job)}">${esc(JOB_TITLES[job])}</button>`;
  importWorkspace('notices', title, `
    <form class="card notice-form" id="notice-form">
      <h2>Нове повідомлення</h2>
      <label>Заголовок<input id="notice-title" maxlength="${NOTICE_TITLE_MAX}" value="${esc(noticeDraft.title)}" autocomplete="off"></label>
      <label>Текст<textarea id="notice-body" maxlength="${NOTICE_BODY_MAX}" rows="5">${esc(noticeDraft.body)}</textarea></label>
      <div><span class="muted">Кому (нічого не вибрано — усім)</span>
        <div class="filters" role="group" aria-label="Посади">${NOTICE_JOBS.map(chip).join('')}</div></div>
      <p class="error" role="alert" id="notice-error" hidden></p>
      <div class="row end"><button type="submit" class="primary" id="notice-send">Надіслати</button></div>
    </form>
    <section class="card" id="notices-sent">
      <h2>Надіслані</h2>
      ${sent?.error ? `<p class="error" role="alert">${esc(errorText(sent.error))}</p><p class="muted">Якщо це перший запуск — на сервері ще немає міграції staff_notices.</p>`
        : rows.length ? `<div class="table-wrap" tabindex="0" role="region" aria-label="Надіслані повідомлення"><table>
        <thead><tr><th scope="col">Коли</th><th scope="col">Повідомлення</th><th scope="col">Кому</th><th scope="col">Доставлено</th></tr></thead>
        <tbody id="notice-rows">${rows.map((row, index) => `<tr>
          <td>${esc(when(row.at))}<small>${esc(row.by_name || '')}</small></td>
          <td><span class="cell-2"><b>${esc(row.title)}</b><small>${esc(row.body)}</small></span></td>
          <td>${esc(noticeJobsText(row.jobs))}</td>
          <td><button type="button" class="link" data-notice="${index}">${esc(deliveredText(row))}</button></td>
        </tr>`).join('')}</tbody></table></div>`
        : '<p class="muted">Ще нічого не надсилали.</p>'}
    </section>`, '', sub);

  const form = $('#notice-form');
  const titleInput = $('#notice-title');
  const bodyInput = $('#notice-body');
  titleInput.oninput = () => { noticeDraft.title = titleInput.value; };
  bodyInput.oninput = () => { noticeDraft.body = bodyInput.value; };
  form.querySelectorAll('[data-job]').forEach(button => {
    button.onclick = () => {
      const job = button.dataset.job;
      noticeDraft.jobs = noticeDraft.jobs.includes(job) ? noticeDraft.jobs.filter(item => item !== job) : [...noticeDraft.jobs, job];
      button.setAttribute('aria-pressed', String(noticeDraft.jobs.includes(job)));
    };
  });
  form.onsubmit = async event => {
    event.preventDefault();
    const problem = noticeError(noticeDraft.title, noticeDraft.body);
    const errorBox = $('#notice-error');
    errorBox.hidden = !problem;
    errorBox.textContent = problem;
    if (problem) return;
    const jobs = NOTICE_JOBS.filter(job => noticeDraft.jobs.includes(job));
    if (!await confirmDialog(noticeQuestion(noticeDraft.title, jobs), { ok: 'Надіслати' })) return;
    const send = $('#notice-send');
    send.disabled = true;
    try {
      const count = must(await timed(sb.rpc('send_staff_notice', { p_title: noticeDraft.title.trim(), p_body: noticeDraft.body.trim(), p_jobs: jobs }), WRITE_TIMEOUT, 'повідомлення'));
      toast(`Надіслано: ${fmt(count ?? 0)} співробітникам`);
      noticeDraft.title = '';
      noticeDraft.body = '';
      await noticesView();
    } catch (error) {
      send.disabled = false;
      toast(errorText(error), 'error');
    }
  };
  pageRows($('#notice-rows'));
  app.querySelectorAll('[data-notice]').forEach(button => {
    button.onclick = () => openNoticeRecipients(rows[Number(button.dataset.notice)]);
  });
}

/** Хто отримав і хто ще ні — щоб нагадати тим, у кого телефон не на зв’язку. */
async function openNoticeRecipients(row) {
  const { body } = drawerShell(row.title, `${noticeJobsText(row.jobs)} · ${deliveredText(row)}`, '');
  try {
    const people = must(await timed(sb.rpc('staff_notice_recipients', { p_id: row.id }), READ_TIMEOUT, 'отримувачі')) ?? [];
    const waiting = people.filter(person => !person.delivered_at);
    const item = person => `<li><span class="cell-2"><span>${esc(person.name || 'Без імені')}</span><small>${esc([shopLines(person.shop)[0], JOB_TITLES[person.job]].filter(Boolean).join(' · ') || '—')}</small></span>
      <small>${person.delivered_at ? `Доставлено ${esc(when(person.delivered_at))}` : 'Ще не отримав'}</small></li>`;
    body.innerHTML = people.length
      ? `${waiting.length ? `<p class="muted">Ще не отримали: <b>${fmt(waiting.length)}</b> — телефон вимкнений, без інтернету або давно не відкривали ЧудоСкан.</p>` : '<p class="muted">Отримали всі.</p>'}
        <ul class="people">${people.map(item).join('')}</ul>`
      : '<p class="muted">Нікому не адресовано — немає співробітників з цими посадами.</p>';
  } catch (error) {
    body.innerHTML = `<p class="error" role="alert">${esc(errorText(error))}</p>`;
  }
}

// ---------- «Онлайн і прив'язка»: хто зараз працює, з якого телефону, і керування прив'язкою ----------

const liveState = { filter: 'online', query: '', page: 1, rows: [], policy: null, at: 0, timer: null, error: null };
const LIVE_REFRESH_MS = 15_000;

async function loadLive() {
  const [rows, policy] = await Promise.all([
    timed(sb.rpc('security_live'), READ_TIMEOUT, 'онлайн').then(must),
    timed(sb.rpc('security_policy'), READ_TIMEOUT, 'прив’язка').then(must),
  ]);
  liveState.rows = rows ?? [];
  liveState.policy = (policy ?? [])[0] ?? null;
  liveState.at = Date.now();
  liveState.error = null;
}

async function onlineView() {
  if (!me || !canViewSection('online', me)) return;
  importWorkspace('online', 'Онлайн і прив’язка', '<div class="card" role="status">Завантаження…</div>', '', 'Хто зараз працює, з якого телефону і звідки');
  const shell = app.querySelector('.workspace');
  try { await loadLive(); } catch (error) { liveState.error = error; }
  if (!shell.isConnected) return;
  importWorkspace('online', 'Онлайн і прив’язка', '<div id="live-policy"></div><div class="card" id="live-card"></div>', '', 'Хто зараз працює, з якого телефону і звідки');
  renderPolicy();
  renderLive();
  clearInterval(liveState.timer);
  liveState.timer = setInterval(async () => {
    if (!$('#live-card')) { clearInterval(liveState.timer); return; }
    if (document.hidden || document.querySelector('.drawer-wrap, .cmd-wrap')) return;
    try { await loadLive(); } catch (error) { liveState.error = error; }
    if ($('#live-card')) { renderPolicy(); renderLive(); }
  }, LIVE_REFRESH_MS);
}

// ---------- «Замовлення»: що надіслала 1С, лише перегляд ----------

const ordersState = { shop: '', status: '', search: '', page: 1, shops: [] };
const orderPill = order => `<span class="status-pill ${orderOpen(order) ? 'approved' : 'replaced'}">${orderStatus(order)}</span>`;

async function ordersView(changes = {}) {
  if (!me || !sb || !canViewSection('orders', me)) return;
  Object.assign(ordersState, changes);
  const state = { ...ordersState };
  importWorkspace('orders', 'Замовлення', `<div class="card admin-panel">
    <div class="admin-toolbar">
      <form id="admin-search" class="row">
        <label class="search-field">${navIcon('search')}
          <input type="search" aria-label="Пошук" name="search" value="${esc(state.search)}" placeholder="Номер або UID замовлення" maxlength="100">
          <kbd aria-hidden="true">/</kbd>
        </label>
      </form>
      <div class="filters" role="group" aria-label="Стан замовлення">${ORDER_FILTERS.map(([value, label]) =>
        `<button type="button" data-order-status="${value}" aria-pressed="${value === state.status}">${label}</button>`).join('')}</div>
      <select class="shop-filter" id="orders-shop" aria-label="Магазин"></select>
    </div>
    <div id="orders-results" aria-live="polite"><p class="admin-message muted">Завантаження…</p></div>
  </div>`, `<button type="button" class="head-action" id="orders-refresh">${navIcon('refresh')}Оновити</button>`,
  'Замовлення з 1С · лише перегляд');
  const result = $('#orders-results');
  const picker = $('#orders-shop');
  const drawShops = shops => {
    const known = !state.shop || shops.some(item => item.shop_id === state.shop);
    picker.innerHTML = `<option value="">Усі магазини</option>${known ? '' : `<option value="${esc(state.shop)}" selected>${esc(state.shop)}</option>`}`
      + shops.map(item => `<option value="${esc(item.shop_id)}"${item.shop_id === state.shop ? ' selected' : ''}>${esc(orderStore(item))}</option>`).join('');
  };
  drawShops(ordersState.shops);
  picker.onchange = () => ordersView({ shop: picker.value, page: 1 });
  $('#admin-search').onsubmit = event => {
    event.preventDefault();
    ordersView({ search: new FormData(event.currentTarget).get('search').trim(), page: 1 });
  };
  app.querySelectorAll('[data-order-status]').forEach(button => {
    button.onclick = () => ordersView({ status: button.dataset.orderStatus, page: 1 });
  });
  $('#orders-refresh').onclick = () => ordersView();
  try {
    const answer = must(await timed(sb.rpc('admin_store_orders', ordersArgs(state, PAGE_SIZE)), READ_TIMEOUT, 'замовлення')) ?? {};
    if (!result.isConnected) return;
    const total = Number(answer.total) || 0;
    const rows = Array.isArray(answer.orders) ? answer.orders : [];
    ordersState.shops = Array.isArray(answer.shops) ? answer.shops : [];
    drawShops(ordersState.shops);
    if (!rows.length && state.page > 1) { await ordersView({ page: pageCount(total, PAGE_SIZE) }); return; }
    const filtered = state.shop || state.status || state.search;
    result.innerHTML = rows.length ? `<div class="table-wrap" tabindex="0" role="region" aria-label="Замовлення"><table class="orders-table">
      <thead><tr><th scope="col">Замовлення</th><th scope="col">Магазин</th><th scope="col">Стан</th><th scope="col">Створено</th>
        <th scope="col">Товари</th><th scope="col" class="num">Сума</th></tr></thead>
      <tbody>${rows.map((order, index) => `<tr>
        <td><button type="button" class="row-link" data-order="${index}" title="Відкрити замовлення"><span class="cell-2"><span class="cell-strong">№ ${esc(order.number)}</span><small class="order-uid">UID ${esc(order.uid)}</small></span></button></td>
        <td><span class="cell-2 order-store"><span>${esc(orderStore(order))}</span>${order.address ? `<small>${esc(order.address)}</small>` : ''}</span></td>
        <td><span class="cell-2"><span>${orderPill(order)}</span>${order.closed_at ? `<small>${esc(orderTime(order.closed_at))}</small>` : ''}</span></td>
        <td>${esc(orderTime(order.created_at))}</td>
        <td><button type="button" class="row-link" data-order="${index}" title="Показати товари"><span class="cell-2 order-items"><span>${fmt(orderLines(order).length)} поз. · ${fmt(orderUnits(order))} шт</span><small>${esc(linesPreview(order))}</small></span></button></td>
        <td class="num"><span class="cell-2"><span>${esc(orderMoney(order.total_kop) || '—')}</span>${orderPaid(order.paid) ? `<small>${orderPaid(order.paid)}</small>` : ''}</span></td>
      </tr>`).join('')}</tbody></table></div>${pagerHtml(state.page, total, PAGE_SIZE)}`
      : `<p class="admin-message muted">${filtered ? 'За цим фільтром замовлень немає.' : 'Замовлень ще немає. Щойно 1С надішле замовлення — воно з’явиться тут.'}</p>`;
    result.querySelectorAll('[data-order]').forEach(button => {
      button.onclick = () => openOrderCard(rows[Number(button.dataset.order)]);
    });
    bindPager(result, page => ordersView({ page }));
  } catch (error) {
    if (!result.isConnected) return;
    const missing = ['PGRST202', '42883'].includes(error?.code);
    result.innerHTML = `<p class="error" role="alert">${esc(errorText(error))}</p>
      ${missing ? '<p class="muted">На сервері ще немає міграції admin_store_orders.</p>' : ''}
      <button type="button" id="orders-retry">Повторити</button>`;
    $('#orders-retry').onclick = () => ordersView();
  }
}

function openOrderCard(order) {
  if (!order || !me || !canViewSection('orders', me)) return;
  const { body } = drawerShell(`Замовлення № ${order.number}`, orderStore(order),
    `<span class="initials" aria-hidden="true">${navIcon('orders')}</span>`);
  const lines = orderLines(order);
  const fact = (label, value) => (value ? `<dt>${label}</dt><dd>${value}</dd>` : '');
  body.innerHTML = `
    <dl class="facts">
      ${fact('Стан', orderPill(order))}
      ${fact('Магазин', `${esc(orderStore(order))}${order.address ? `<small>${esc(order.address)}</small>` : ''}<small>Код складу 1С: ${esc(order.store_code || '—')}</small>`)}
      ${fact('UID', `<span class="order-uid">${esc(order.uid)}</span>`)}
      ${fact('Створено', esc(orderTime(order.created_at)))}
      ${fact('Надіслала 1С', esc(orderTime(order.sent_at)))}
      ${fact('Отримано', esc(orderTime(order.received_at)))}
      ${order.closed_at ? fact('Закрито', esc(orderTime(order.closed_at))) : ''}
      ${fact('Сума', esc(orderMoney(order.total_kop)))}
      ${fact('Оплата', orderPaid(order.paid))}
      ${fact('Коментар', esc(order.comment || ''))}
    </dl>
    <section class="card-section">
      <div class="row between"><h3>Товари</h3><small>${fmt(lines.length)} поз. · ${fmt(orderUnits(order))} шт</small></div>
      ${lines.length ? `<ul class="people order-lines">${lines.map(line => `<li><span><b>${esc(line.name || line.code || 'Товар')}</b><small>${esc(lineCodes(line))}</small></span>
        <span class="order-qty">${fmt(Number(line.qty) || 0)} шт</span></li>`).join('')}</ul>` : '<p class="muted">Товарів немає.</p>'}
    </section>`;
}

// ---------- «Стрічка дій»: усе, що роблять співробітники, у реальному часі ----------

const FEED_REFRESH_MS = 3_000;
const feedState = { rows: [], group: '', query: '', page: 1, paused: false, error: null, at: 0, timer: 0, busy: false };

async function loadFeed() {
  if (feedState.busy) return;
  feedState.busy = true;
  try {
    const since = feedSince(feedState.rows);
    const rows = must(await timed(sb.rpc('staff_feed', since ? { p_since: since, p_limit: 500 } : { p_limit: 300 }), READ_TIMEOUT, 'стрічка дій'));
    feedState.rows = mergeFeed(feedState.rows, rows ?? []);
    feedState.error = null;
    feedState.at = Date.now();
  } catch (error) {
    feedState.error = error;
  } finally {
    feedState.busy = false;
  }
}

async function feedView() {
  if (!me || !canViewSection('feed', me)) return;
  const sub = 'Що роблять співробітники зараз: скани, пошук, товари, кошик, друк, екрани, входи';
  importWorkspace('feed', 'Стрічка дій', '<div class="card" id="feed-card" role="status">Завантаження…</div>', '', sub);
  feedState.rows = [];
  await loadFeed();
  renderFeed();
  clearInterval(feedState.timer);
  feedState.timer = setInterval(async () => {
    if (!$('#feed-card')) { clearInterval(feedState.timer); return; }
    if (document.hidden || feedState.paused || document.querySelector('.drawer-wrap, .cmd-wrap')) return;
    const before = feedState.rows[0]?.key;
    await loadFeed();
    if ($('#feed-card') && (feedState.rows[0]?.key !== before || feedState.error)) renderFeed();
    else renderFeedTick();
  }, FEED_REFRESH_MS);
}

function renderFeedTick() {
  const tick = $('#feed-tick');
  if (tick) tick.innerHTML = feedTickHtml();
}

function feedTickHtml() {
  if (feedState.paused) return '<span class="dot off"></span>Пауза';
  if (feedState.error) return `<span class="dot err pulse"></span>Немає зв’язку — показано останнє`;
  return `<span class="dot ok pulse"></span>Наживо · ${esc(new Date(feedState.at || Date.now()).toLocaleTimeString('uk-UA'))}`;
}

function renderFeed() {
  const box = $('#feed-card');
  if (!box) return;
  if (feedState.error && !feedState.rows.length) {
    box.innerHTML = `<p class="error" role="alert">${esc(errorText(feedState.error))}</p>
      <p class="muted">Якщо це перший запуск — на сервері ще немає міграції staff_activity.</p>
      <div class="row"><button type="button" id="feed-retry">Повторити</button></div>`;
    $('#feed-retry').onclick = feedView;
    return;
  }
  const now = new Date();
  const rows = filterFeed(feedState.rows, feedState.group, feedState.query);
  const part = pageOf(rows, feedState.page);
  feedState.page = part.page;
  const count = group => (group ? feedState.rows.filter(row => feedGroup(row) === group).length : feedState.rows.length);
  const chip = ([value, label]) => `<button type="button" data-feed="${value}" aria-pressed="${feedState.group === value}">${label} <span class="n">${fmt(count(value))}</span></button>`;
  const focused = document.activeElement?.id === 'feed-query';
  box.innerHTML = `
    <div class="row between">
      <h2>Стрічка дій</h2>
      <div class="row"><small class="live-tick" id="feed-tick">${feedTickHtml()}</small>
        <button type="button" class="tonal" id="feed-pause">${feedState.paused ? 'Продовжити' : 'Пауза'}</button></div>
    </div>
    <div class="admin-toolbar">
      <label class="search-field">${navIcon('search')}<input type="search" id="feed-query" aria-label="Пошук" placeholder="Ім’я, ЧО 22, штрихкод, запит" value="${esc(feedState.query)}" maxlength="100"></label>
      <div class="filters" role="group" aria-label="Відбір">${FEED_GROUPS.map(chip).join('')}</div>
    </div>
    ${rows.length ? `<div class="table-wrap" tabindex="0" role="region" aria-label="Стрічка дій"><table>
      <thead><tr><th scope="col">Час</th><th scope="col">Співробітник</th><th scope="col">Дія</th><th scope="col">Пристрій</th><th scope="col">IP</th></tr></thead>
      <tbody>${part.rows.map(row => `<tr>
        <td class="mono">${esc(feedTime(row.at, now))}</td>
        <td><span class="cell-2"><span>${esc(row.name || row.uid || '—')}</span><small>${row.shop_id ? `ЧО ${esc(row.shop_id)}` : '—'}</small></span></td>
        <td>${esc(feedText(row))}</td>
        <td>${esc(row.device || '—')}</td>
        <td class="mono">${esc(row.ip || '—')}</td>
      </tr>`).join('')}</tbody></table></div>${pagerHtml(part.page, rows.length)}`
      : `<p class="muted">${feedState.rows.length ? 'За цим відбором нічого.' : 'Поки що дій немає. Щойно співробітник щось зробить у застосунку — з’явиться тут.'}</p>`}
    <p class="muted">Показано до 500 останніх дій. Дії в застосунках зберігаються 30 днів.</p>`;
  box.querySelectorAll('[data-feed]').forEach(button => button.onclick = () => { feedState.group = button.dataset.feed; feedState.page = 1; renderFeed(); });
  bindPager(box, number => { feedState.page = number; renderFeed(); });
  $('#feed-pause').onclick = () => { feedState.paused = !feedState.paused; renderFeed(); };
  const input = $('#feed-query');
  input.oninput = () => { feedState.query = input.value; feedState.page = 1; renderFeed(); };
  if (focused) { const q = $('#feed-query'); q.focus(); q.setSelectionRange(q.value.length, q.value.length); }
}

function renderPolicy() {
  const box = $('#live-policy');
  if (!box) return;
  const policy = liveState.policy;
  if (!policy) {
    box.innerHTML = liveState.error ? `<div class="card"><p class="error" role="alert">${esc(errorText(liveState.error))}</p>
      <p class="muted">Якщо це перший запуск — на сервері ще немає міграції security_control.</p></div>` : '';
    return;
  }
  const counts = liveCounts(liveState.rows);
  const approved = liveState.rows.filter(row => row.approved && !row.blocked);
  const bound = approved.filter(row => row.bound).length;
  const unbound = approved.filter(row => !row.bound && !row.exempt);
  box.innerHTML = `<div class="card policy-card ${policy.enforce_all ? 'on' : ''}">
    <div class="row between">
      <div><h2>Прив’язка до телефону</h2>
        <p class="policy-state">${policy.enforce_all
          ? '<span class="status-pill approved">Увімкнено для всієї мережі</span> Без підтвердженого телефону доступу до даних немає.'
          : '<span class="status-pill replaced">Вільний режим</span> Входять як раніше; новий телефон з’являється в «Доступ пристроїв» і чекає підтвердження.'}</p></div>
      <button type="button" class="${policy.enforce_all ? 'danger-outline' : 'primary'}" id="policy-toggle">${policy.enforce_all ? 'Вимкнути' : 'Увімкнути для всієї мережі'}</button>
    </div>
    <div class="stats">
      <div><b>${fmt(bound)} / ${fmt(approved.length)}</b><span>активних з прив’язаним телефоном</span></div>
      <div class="${unbound.length ? 'warn-stat' : ''}"><b>${fmt(unbound.length)}</b><span>без прив’язаного телефону${policy.enforce_all ? ' — без доступу' : ''}</span></div>
      <button type="button" class="stat-link ${counts.pending ? 'warn-stat' : ''}" id="policy-pending"><b>${fmt(counts.pending)}</b><span>нових телефонів чекають</span></button>
      <div><b>${fmt(policy.exempt_count)}</b><span>винятків для браузера</span></div>
    </div>
    ${policy.one_account_per_device == null ? '' : `<div class="row between one-account">
      <div><b>Один телефон — один обліковий запис</b>
        <small>${policy.one_account_per_device ? 'Увімкнено: з телефону, прив’язаного до іншого співробітника, увійти не можна.' : 'Вимкнено: лише видно, де на одному телефоні кілька облікових записів.'}
          ${policy.shared_devices ? ` Зараз таких телефонів: <b>${fmt(policy.shared_devices)}</b>.` : ' Спільних телефонів не знайдено.'}</small></div>
      <button type="button" class="${policy.one_account_per_device ? 'danger-outline' : 'tonal'}" id="one-account-toggle">${policy.one_account_per_device ? 'Вимкнути' : 'Увімкнути'}</button>
    </div>`}
    ${me.owner ? '<p class="muted">Ви — власник мережі: призначаєте адмінів мережі, вас з адмінки не зняти й не заблокувати.</p>' : '<div class="banner warn" role="status"><span><b>Ви не власник мережі.</b> Адмінів мережі призначає лише власник. Якщо власника ще не призначено — його додають у Supabase Dashboard (app.network_owners).</span></div>'}
    ${!policy.me_device && !policy.me_exempt ? '<p class="muted">Ви працюєте з браузера. Якщо ввімкнути прив’язку, вас автоматично додасть у винятки — доступ до адмінки не зникне.</p>' : ''}
  </div>`;
  $('#policy-pending').onclick = () => adminView('deviceAccess', '', 0, 'pending');
  const oneAccount = $('#one-account-toggle');
  if (oneAccount) oneAccount.onclick = async () => {
    const on = !policy.one_account_per_device;
    if (!await confirmDialog(on
      ? `Увімкнути «Один телефон — один обліковий запис»?\n\n• З телефону, прив’язаного до іншого співробітника, увійти не можна.\n• Старі версії застосунку попросять оновитися.\n• Спільних телефонів зараз: ${policy.shared_devices}. Перенесіть їх на потрібних людей у «Доступ пристроїв».`
      : 'Вимкнути правило? На одному телефоні знову зможуть працювати кілька облікових записів.')) return;
    try {
      must(await timed(sb.rpc('set_one_account_per_device', { p_on: on }), WRITE_TIMEOUT, 'правило'));
      toast(on ? 'Один телефон — один обліковий запис: увімкнено' : 'Правило вимкнено');
      await loadLive();
      renderPolicy();
      renderLive();
    } catch (error) { toast(errorText(error), 'error'); }
  };
  $('#policy-toggle').onclick = async () => {
    const on = !policy.enforce_all;
    const question = on
      ? `Увімкнути прив’язку до телефону для всієї мережі?\n\n• Співробітник працює лише з підтвердженого телефону; з іншого — доступу немає.\n• Зараз без телефону: ${unbound.length} — вони втратять доступ, доки не підтвердите їхній телефон.\n• Адмінам, які працюють з ПК, додайте «Виняток для браузера».`
      : 'Вимкнути обов’язкову прив’язку? Співробітники знову зможуть входити з будь-якого телефону (нові все одно з’являтимуться в «Доступ пристроїв»).';
    if (!await confirmDialog(question)) return;
    try {
      must(await timed(sb.rpc('set_device_policy', { p_enforce: on }), WRITE_TIMEOUT, 'прив’язка'));
      toast(on ? 'Прив’язку ввімкнено для всієї мережі' : 'Прив’язку вимкнено');
      await loadLive();
      renderPolicy();
      renderLive();
    } catch (error) { toast(errorText(error), 'error'); }
  };
}

function renderLive() {
  const box = $('#live-card');
  if (!box) return;
  if (liveState.error && !liveState.rows.length) {
    box.innerHTML = `<p class="error" role="alert">${esc(errorText(liveState.error))}</p><div class="row"><button type="button" id="live-retry">Повторити</button></div>`;
    $('#live-retry').onclick = onlineView;
    return;
  }
  const now = Date.now();
  const enforce = Boolean(liveState.policy?.enforce_all);
  const counts = liveCounts(liveState.rows, now);
  const rows = liveFilter(liveState.rows, liveState.filter, liveState.query, now);
  const part = pageOf(rows, liveState.page);
  liveState.page = part.page;
  const chip = (value, label, count) => `<button type="button" data-live="${value}" aria-pressed="${liveState.filter === value}">${label} <span class="n">${fmt(count)}</span></button>`;
  const focused = document.activeElement?.id === 'live-query';
  box.innerHTML = `
    <div class="row between">
      <h2>Співробітники зараз</h2>
      <small class="live-tick"><span class="dot ${liveState.error ? 'err' : 'ok'} pulse"></span>${liveState.error ? 'Немає зв’язку — показано останнє' : `Оновлюється кожні 15 с · ${esc(new Date(liveState.at).toLocaleTimeString('uk-UA'))}`}</small>
    </div>
    <div class="admin-toolbar">
      <label class="search-field">${navIcon('search')}<input type="search" id="live-query" aria-label="Пошук" placeholder="Ім’я, магазин, телефон, IP" value="${esc(liveState.query)}" maxlength="100"></label>
      <div class="filters" role="group" aria-label="Відбір">
        ${chip('online', 'Онлайн зараз', counts.online)}${chip('', 'Усі', counts.all)}${chip('nophone', 'Без прив’язки', counts.nophone)}
        ${chip('pending', 'Чекають підтвердження', counts.pending)}${chip('required', 'Обов’язкова й винятки', counts.required)}
      </div>
      ${liveState.filter === 'pending' && rows.some(row => row.pending) ? `<button type="button" class="primary" id="approve-all-phones">Підтвердити всіх (${fmt(rows.filter(row => row.pending).length)})</button>` : ''}
    </div>
    ${rows.length ? `<div class="table-wrap" tabindex="0" role="region" aria-label="Співробітники зараз" id="live-table"><table>
      <thead><tr><th scope="col">Співробітник</th><th scope="col">Пристрій</th><th scope="col">IP</th><th scope="col">Телефон на зв’язку</th><th scope="col">iPhone / веб</th><th scope="col">Вебадмінка</th><th scope="col">Прив’язка</th><th scope="col">Дії</th></tr></thead>
      <tbody>${part.rows.map((row, i) => {
        const index = part.start + i;
        const state = onlineState(row.last_seen_at, now);
        const [pill, text] = bindingState(row, enforce);
        const web = appLoginOf(row, now);
        const seen = deviceOf(row);
        return `<tr class="${row.blocked ? 'muted-row' : ''}">
          <td><button type="button" class="row-link" data-person="${index}"><span class="cell-2"><span>${esc(row.name || 'Без імені')}</span><small>${esc(shopLines(row.shop)[0] || '—')}${row.blocked ? ' · заблоковано' : !row.approved ? ' · не підтверджено' : ''}</small></span></button></td>
          <td>${esc(seen.device || '—')}${seen.web ? '<small>без прив’язки</small>' : ''}${row.shared_with ? `<small class="shared">Також на цьому телефоні: ${esc(row.shared_with)}</small>` : ''}</td>
          <td class="mono">${esc(seen.ip || '—')}</td>
          <td><span class="seen ${state.online ? 'on' : ''}"><span class="dot ${state.online ? 'ok pulse' : 'off'}"></span>${esc(state.text)}</span></td>
          <td>${web ? `<span class="cell-2"><span>${esc(web.when)}</span>${web.device ? `<small>${esc(web.device)}</small>` : ''}${web.ip ? `<small class="mono">IP ${esc(web.ip)}</small>` : ''}</span>` : '—'}</td>
          <td>${row.web_seen_at ? esc(lastSeenText(row.web_seen_at, now)) : '—'}</td>
          <td>${pill || text ? `<span class="status-pill ${pill}">${esc(text)}</span>` : ''}</td>
          <td><details class="row-menu"><summary aria-label="Дії: ${esc(row.name || '')}" title="Дії">⋯</summary><div class="menu">
            ${row.pending ? '<button type="button" data-act="approve-phone">Підтвердити новий телефон…</button>' : ''}
            <button type="button" data-act="required">${row.required ? 'Зняти «лише з цього телефону»' : 'Лише з прив’язаного телефону'}</button>
            <button type="button" data-act="exempt">${row.exempt ? 'Прибрати виняток для браузера' : 'Виняток для браузера…'}</button>
            <button type="button" data-act="card">Картка співробітника</button>
          </div></details></td>
        </tr>`;
      }).join('')}</tbody></table></div>${pagerHtml(part.page, rows.length)}`
      : `<p class="admin-message muted">${liveState.filter === 'online' ? 'Зараз ніхто не працює.' : 'За цим відбором нікого немає.'}</p>`}`;

  box.querySelectorAll('[data-live]').forEach(button => { button.onclick = () => { liveState.filter = button.dataset.live; liveState.page = 1; renderLive(); }; });
  bindPager(box, number => { liveState.page = number; renderLive(); });
  const approveAll = $('#approve-all-phones');
  if (approveAll) approveAll.onclick = () => approveAllPhones(rows.filter(row => row.pending), approveAll);
  const query = $('#live-query');
  query.oninput = () => { liveState.query = query.value; liveState.page = 1; renderLive(); };
  if (focused) { const q = $('#live-query'); q.focus(); q.setSelectionRange(q.value.length, q.value.length); }
  box.querySelectorAll('[data-person]').forEach(button => {
    button.onclick = () => openStaffCard(rows[Number(button.dataset.person)], () => onlineView());
  });
  box.querySelectorAll('.row-menu').forEach(menu => {
    menu.ontoggle = () => {
      if (!menu.open) return;
      box.querySelectorAll('.row-menu[open]').forEach(other => { if (other !== menu) other.open = false; });
      const anchor = menu.querySelector('summary').getBoundingClientRect();
      const list = menu.querySelector('.menu');
      list.style.top = `${Math.max(8, Math.min(anchor.bottom + 4, innerHeight - list.offsetHeight - 8))}px`;
      list.style.left = `${Math.max(8, anchor.right - list.offsetWidth)}px`;
    };
  });
  box.querySelectorAll('[data-act]').forEach(button => {
    button.onclick = async () => {
      const row = rows[Number(button.closest('tr').querySelector('[data-person]').dataset.person)];
      const act = button.dataset.act;
      button.closest('details').open = false;
      if (act === 'card') { openStaffCard(row, () => onlineView()); return; }
      if (act === 'approve-phone') { adminView('deviceAccess', row.name ?? '', 0, 'pending'); return; }
      try {
        if (act === 'required') {
          const on = !row.required;
          if (!await confirmDialog(on
            ? `Лише з прив’язаного телефону для ${row.name}?${row.bound ? `\nПрацюватиме тільки з «${row.device || 'поточного телефону'}».` : '\nТелефон ще не прив’язано — доступу не буде, доки не підтвердите його в «Доступ пристроїв».'}`
            : `Зняти обов’язкову прив’язку з ${row.name}?`)) return;
          must(await timed(sb.rpc('set_device_required', { p_uid: row.uid, p_on: on }), WRITE_TIMEOUT, 'прив’язка'));
          toast(on ? `${row.name}: лише з прив’язаного телефону` : `${row.name}: прив’язку знято`);
        } else if (act === 'exempt') {
          if (row.exempt) {
            if (!await confirmDialog(`Прибрати виняток для ${row.name}? Якщо прив’язка обов’язкова, з браузера доступу не буде.`)) return;
            must(await timed(sb.rpc('set_device_exempt', { p_uid: row.uid, p_on: false }), WRITE_TIMEOUT, 'виняток'));
            toast('Виняток прибрано');
          } else {
            const reason = await askText(`Виняток для ${row.name}`, 'Навіщо працювати з браузера без прив’язаного телефону (буде в журналі).', 'Працює з вебадмінки на ПК', 200);
            if (!reason) return;
            must(await timed(sb.rpc('set_device_exempt', { p_uid: row.uid, p_on: true, p_reason: reason }), WRITE_TIMEOUT, 'виняток'));
            toast('Виняток додано');
          }
        }
        await loadLive();
        renderPolicy();
        renderLive();
      } catch (error) { toast(errorText(error), 'error'); }
    };
  });
}

/**
 * «Підтвердити всіх»: нові телефони людей зі списку — та сама decide_device_access, що й «Підтвердити» в «Доступ пристроїв».
 * Телефон, уже прив’язаний до іншого співробітника, пропускаємо: там треба свідомо «Перенести сюди».
 */
async function approveAllPhones(people, button) {
  const uids = [...new Set(people.map(row => row.uid).filter(Boolean))];
  if (!uids.length) return;
  if (!await confirmDialog(`Підтвердити нові телефони для ${uids.length} ${uids.length === 1 ? 'співробітника' : 'співробітників'}?\n\nКожен працюватиме з телефону, з якого подав запит; попередній телефон утратить доступ. Телефони, які вже прив’язані до інших людей, пропущу — їх переносять вручну в «Доступ пристроїв».`)) return;
  button.disabled = true;
  button.textContent = 'Підтверджую…';
  const result = { ok: 0, owner: [], failed: [] };
  try {
    const requests = must(await timed(sb.from('device_access').select('id, uid, name, purpose, requested_at, device_owner')
      .eq('status', 'pending').in('purpose', [1, 4]).in('uid', uids).order('requested_at', { ascending: false }), READ_TIMEOUT, 'запити телефонів')) ?? [];
    // Лише найновіший запит людини на кожен тип телефону.
    const seen = new Set();
    for (const request of requests) {
      const key = `${request.uid}:${request.purpose}`;
      if (seen.has(key)) continue;
      seen.add(key);
      if (request.device_owner) { result.owner.push(request.name || request.uid); continue; }
      try {
        const changed = must(await timed(sb.rpc('decide_device_access', { p_id: request.id, p_action: 'approve' }), WRITE_TIMEOUT, 'підтвердження доступу'));
        if (changed) result.ok++; else result.failed.push(request.name || request.uid);
      } catch { result.failed.push(request.name || request.uid); }
    }
  } catch (error) {
    toast(errorText(error), 'error');
  }
  const notes = [
    result.owner.length ? `пропущено (телефон іншої людини): ${result.owner.join(', ')}` : '',
    result.failed.length ? `не вдалося: ${result.failed.join(', ')}` : '',
  ].filter(Boolean).join('; ');
  toast(`Підтверджено телефонів: ${result.ok}${notes ? ` · ${notes}` : ''}`, result.failed.length ? 'error' : undefined);
  try { await loadCounts(); await loadLive(); } catch { /* показуємо, що є */ }
  renderPolicy();
  renderLive();
}

// ---------- Огляд: усе, що потребує уваги, на одному екрані ----------

async function overviewView() {
  const account = me;
  importWorkspace('overview', 'Огляд', '<div class="card" role="status">Завантаження…</div>');
  const shell = app.querySelector('.workspace');
  const optional = promise => timed(promise, READ_TIMEOUT, 'огляд').then(r => (r.error ? null : r.data)).catch(() => null);
  await loadCounts();
  const promoList = me.canImport ? timed(fetch(PROMO_SHEET_CSV, { cache: 'no-store' }).then(r => (r.ok ? r.text() : Promise.reject(new Error(String(r.status))))), READ_TIMEOUT, 'акції')
    .then(parsePromoSheet).catch(() => null) : Promise.resolve(null);
  const live = me.superAdmin ? timed(sb.rpc('security_live'), READ_TIMEOUT, 'онлайн').then(r => (r.error ? null : r.data)).catch(() => null) : Promise.resolve(null);
  // Графік активності: лише час дій за 14 днів (RLS сам обмежує магазином для адміна магазину).
  const activity = canViewSection('audit', me)
    ? optional(sb.from('admin_log').select('at').gte('at', activitySince()).order('at', { ascending: false }).limit(5000))
    : Promise.resolve(null);
  const [meta, printers, log, promos, liveRows, activityRows] = await Promise.all([
    optional(sb.from('meta_stock').select('updated_at, updated_by, items, stores').maybeSingle()),
    optional(sb.from('printers').select('id,name,model,shop_id,transport,agent_id,last_seen').limit(500)),
    optional(sb.from('admin_log').select('at,action,by_uid,target,shop_id,details').order('id', { ascending: false }).limit(8)),
    promoList,
    live,
    activity,
  ]);
  const liveNow = liveRows ? liveCounts(liveRows) : null;
  const promoNow = promos ? promoCounts(promos) : null;
  const [printerRows, lines] = await Promise.all([
    printers?.length ? enrichRows(sb, 'printers', printers).catch(() => []) : [],
    log?.length ? enrichRows(sb, 'audit', log).catch(() => log) : [],
  ]);
  if (!account || me !== account || !shell.isConnected) return;
  const broken = printerRows.filter(row => ['offline', 'error'].includes(row.state?.kind));
  const stale = stockStale(meta?.updated_at);
  const tile = (go, value, label, note, attention = false) => `<button type="button" class="tile${attention ? ' attn' : ''}" data-go="${go}">
    <span class="tile-icon">${navIcon(go.split(':')[0])}</span><b>${value == null ? '—' : typeof value === 'number' ? fmt(value) : esc(String(value))}</b><span>${label}</span>${note ? `<small>${note}</small>` : ''}</button>`;
  const attention = [
    counts.pending ? `<li><button type="button" class="link" data-go="staff:pending">${fmt(counts.pending)} — анкети чекають підтвердження</button></li>` : '',
    counts.passwords ? `<li><button type="button" class="link" data-go="passwords">${fmt(counts.passwords)} — запити на скидання пароля</button></li>` : '',
    broken.length ? `<li><button type="button" class="link" data-go="printers">${fmt(broken.length)} — принтери Godex без зв’язку: ${esc(broken.slice(0, 3).map(row => `${row.name || row.model} (${row.shop})`).join(', '))}${broken.length > 3 ? '…' : ''}</button></li>` : '',
    stale && me.superAdmin ? `<li><button type="button" class="link" data-go="stock">Залишки не за сьогодні — завантажте свіжий звіт 1С</button></li>` : '',
  ].filter(Boolean);
  // Швидкі дії — чипи M3, як у консолі адміністратора Google.
  const quick = [
    me.canImport ? ['stock', 'Завантажити залишки'] : null,
    me.canImport ? ['new', 'Новинки'] : null,
    canViewSection('staff', me) ? ['staff', 'Співробітники'] : null,
    canViewSection('settings', me) ? ['settings', 'Налаштування мережі'] : null,
    me.canOpenTeam ? ['team', 'Звіт для керівництва'] : null,
  ].filter(Boolean);
  importWorkspace('overview', 'Огляд', `
    ${quick.length ? `<nav class="quick-actions" aria-label="Швидкі дії">${quick.map(([go, label]) => `<button type="button" class="assist-chip" data-go="${go}">${navIcon(go)}${label}</button>`).join('')}</nav>` : ''}
    <div class="tiles">
      ${tile('staff:pending', counts.pending ?? 0, 'Анкети чекають', 'Підтвердити або заблокувати', counts.pending > 0)}
      ${tile('passwords', counts.passwords ?? 0, 'Запити пароля', 'Скинути тимчасовим паролем', counts.passwords > 0)}
      ${tile('staff', counts.approved, 'Активні співробітники', counts.blocked ? `${fmt(counts.blocked)} заблоковано` : '')}
      ${liveNow ? tile('online', liveNow.online, 'Онлайн зараз', `${fmt(liveNow.nophone)} без прив’язки · ${fmt(liveNow.pending)} чекають підтвердження`, liveNow.pending > 0) : ''}
      ${promoNow ? tile('promo', promoNow.active, 'Акції сьогодні', `${fmt(promoNow.network)} для всієї мережі · ${fmt(promoNow.stores)} для окремих ЧО`) : ''}
      ${tile('printers', counts.printers, 'Принтери', broken.length ? `${fmt(broken.length)} без зв’язку` : 'Усі на зв’язку', broken.length > 0)}
      ${!me.canImport ? '' : tile('stock', !meta ? '—' : stale ? 'Не сьогодні' : 'Сьогодні', 'Залишки мережі', meta ? `Оновлено ${esc(when(meta.updated_at))}` : 'Ще не завантажувались', Boolean(stale))}
    </div>
    ${activityRows ? activityChartHtml(activityDays(activityRows)) : ''}
    <div class="card">
      <h2>Потребує уваги</h2>
      ${attention.length ? `<ul class="attention">${attention.join('')}</ul>` : '<p><span class="dot ok"></span>Усе гаразд — нових анкет, запитів і збоїв немає.</p>'}
    </div>
    ${lines.length ? `<div class="card">
      <div class="row between"><h2>Останні дії</h2>${canViewSection('audit', me) ? '<button type="button" class="link" data-go="audit">Увесь журнал</button>' : ''}</div>
      <ol class="timeline">${lines.map(line => `<li><b>${esc(auditTitle(line.action))}</b>${line.whom ? ` — ${esc(line.whom)}` : ''}
        <small>${esc(when(line.at))} · ${esc(line.who ?? 'Адмін')}${line.shop ? ` · ${esc(line.shop)}` : ''}${detailsText(line.details) ? ` · ${esc(detailsText(line.details))}` : ''}</small></li>`).join('')}</ol>
    </div>` : ''}`);
  app.querySelectorAll('.page-body [data-go]').forEach(button => {
    button.onclick = () => {
      const [kind, status] = button.dataset.go.split(':');
      if (status) adminView(kind, '', 0, status);
      else navigateTo(kind);
    };
  });
}

async function historyView() {
  importWorkspace('history', 'Історія залишків', '<div class="card" role="status">Завантаження…</div>');
  const pending = app.querySelector('.workspace');
  let body;
  try {
    const rows = must(await timed(sb.from('stock_uploads')
      .select('at,by_name,file_name,rows_total,changed,removed,status')
      .in('status', ['done', 'failed']).order('at', { ascending: false }).order('id', { ascending: false }).limit(1000),
      READ_TIMEOUT, 'історія залишків'));
    body = rows.length ? `<div class="table-wrap" tabindex="0" role="region" aria-label="Історія імпорту">
      <table><thead><tr><th scope="col">Час</th><th scope="col">Файл і хто імпортував</th><th scope="col">Товари</th><th scope="col">Стан</th></tr></thead><tbody id="history-rows">
      ${rows.map(row => `<tr><td>${esc(when(row.at))}</td><td>${esc(row.file_name || '—')}<br><small>${esc(row.by_name || '—')}</small></td>
        <td>${fmt(row.rows_total)}<br><small>${fmt(row.changed)} змінено · ${fmt(row.removed)} вилучено</small></td>
        <td class="${row.status === 'done' ? 'ok' : 'error'}">${row.status === 'done' ? 'Завершено' : 'Помилка'}</td></tr>`).join('')}
      </tbody></table>
    </div>` : '<p class="muted">Завершених завантажень ще немає.</p>';
  } catch (error) {
    body = `<p class="error" role="alert">${esc(errorText(error))}</p><div class="row"><button type="button" id="retry-history">Повторити</button></div>`;
  }
  if (!me || !pending.isConnected) return;
  importWorkspace('history', 'Історія залишків', `<div class="card"><h2>Останні завантаження</h2>${body}</div>`);
  const retry = $('#retry-history');
  if (retry) retry.onclick = historyView;
  pageRows($('#history-rows'));
}

const HIGHLIGHT_COLUMNS = {
  new: [
    ['Назва', 'обов’язково', 'назва товару, як у 1С'],
    ['Штрихкод або Артикул', 'обов’язково', 'хоча б одне; штрихкод — 8–14 цифр'],
    ['Початок', 'можна не вказувати', 'ДД.ММ.РРРР — з якого дня показувати'],
    ['Кінець', 'можна не вказувати', 'ДД.ММ.РРРР — до якого дня включно'],
  ],
};
HIGHLIGHT_COLUMNS.promo = [...HIGHLIGHT_COLUMNS.new, ['Акційна ціна', 'бажано', 'число, напр. 149,90 — продавець бачить її в картці']];

/**
 * «Новинки» / «Акції»: що зараз у мережі → файл (перетягнути або вибрати) → перевірка → публікація.
 * Усе всередині робочої області: бічне меню не зникає; помилка файлу — над полем, а не окремим екраном.
 */
async function highlightsView(kind, notice = '') {
  if (kind === 'new') return noveltiesView(notice);
  const title = kind === 'new' ? 'Новинки' : 'Акції';
  const what = kind === 'new' ? 'новинок' : 'акційних товарів';
  const account = me;
  importWorkspace(kind, title, '<div class="card" role="status">Завантаження…</div>', '', (kind === 'promo' ? 'Акції мережі й акційні ціни товарів' : 'Список для всієї мережі з файлу 1С'));
  const shell = app.querySelector('.workspace');
  const current = await timed(sb.from('product_highlights').select('*', { count: 'exact', head: true }).eq('kind', kind), READ_TIMEOUT, title)
    .then(r => (r.error ? null : r.count ?? 0)).catch(() => null);
  if (!account || me !== account || !shell.isConnected) return;

  importWorkspace(kind, title, `
    ${notice}
    ${kind === 'promo' ? '<div class="card" id="promo-campaigns"><p class="muted">Завантажую акції з таблиці мережі…</p></div>' : ''}
    <div class="card">
      <div class="row between"><h2>${kind === 'promo' ? 'Акційні ціни по товарах' : 'Зараз у мережі'}</h2>
        ${current ? `<button type="button" class="link" id="show-current">Переглянути в «Товари»</button>` : ''}</div>
      ${current == null ? '<p class="muted">Не вдалося дізнатися, скільки зараз опубліковано.</p>'
        : current ? `<div class="stats"><div><b>${fmt(current)}</b><span>${kind === 'new' ? 'новинок' : 'акційних товарів'} діють сьогодні</span></div></div>`
          : `<p class="muted">Чинних ${what} немає — продавці бачать порожній список.</p>`}
    </div>
    <div class="card">
      <h2>${kind === 'promo' ? 'Завантажити файл' : 'Завантажити звіт'}</h2>
      ${kind === 'promo' ? '<p class="muted">Підходить і перелік товарів з акційними цінами, і таблиця «Акції ЧО» (.xlsx або .csv) — тип файлу визначиться сам.</p>' : ''}
      <p class="error banner-error" role="alert" id="hl-error" hidden></p>
      <div class="drop" id="drop">
        ${navIcon('upload')}
        <input type="file" id="file" accept=".xlsx,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet${kind === 'promo' ? ',.csv,text/csv' : ''}" hidden>
        <b>Перетягніть файл .xlsx сюди</b>
        <button type="button" class="primary" id="choose-file">Вибрати файл</button>
        <small>Повний список ${what} — новий файл замінить поточний. До 10 000 товарів, до 10 МБ.</small>
      </div>
      <details class="columns-help" open>
        <summary>Які колонки потрібні у файлі</summary>
        <div class="table-wrap"><table><thead><tr><th scope="col">Колонка</th><th scope="col">Чи потрібна</th><th scope="col">Що вписати</th></tr></thead><tbody>
          ${HIGHLIGHT_COLUMNS[kind].map(([name, need, hint]) => `<tr><td><b>${name}</b></td><td>${need}</td><td><span class="cell-wrap">${hint}</span></td></tr>`).join('')}
        </tbody></table></div>
        <small>Заголовки шукаються в перших 40 рядках, регістр не важливий. Решту колонок файлу пропускаємо.</small>
      </details>
    </div>`, '', (kind === 'promo' ? 'Акції мережі й акційні ціни товарів' : 'Список для всієї мережі з файлу 1С'));

  const show = $('#show-current');
  if (show) show.onclick = () => adminView('products', '', 0, kind);
  if (kind === 'promo') loadPromoTable();
  const errorBox = $('#hl-error');
  const input = $('#file');
  const drop = $('#drop');
  $('#choose-file').onclick = () => input.click();
  input.onchange = () => input.files[0] && check(input.files[0]);
  drop.ondragover = event => { event.preventDefault(); drop.classList.add('over'); };
  drop.ondragleave = () => drop.classList.remove('over');
  drop.ondrop = event => { event.preventDefault(); drop.classList.remove('over'); const file = event.dataTransfer.files[0]; if (file) check(file); };

  async function check(file) {
    errorBox.hidden = true;
    if (kind === 'promo' && /\.csv$/i.test(file.name) && file.size <= 2 * 1024 * 1024) {
      try { showPromoFile(parsePromoSheet(await file.text()), file.name); } catch (error) { errorBox.hidden = false; errorBox.textContent = errorText(error); }
      input.value = '';
      return;
    }
    if (!/\.xlsx$/i.test(file.name) || file.size > 10 * 1024 * 1024) {
      errorBox.hidden = false;
      errorBox.textContent = 'Потрібен файл Excel .xlsx до 10 МБ (у 1С: Файл → Сохранить как → .xlsx).';
      input.value = '';
      return;
    }
    drop.innerHTML = `<b>Перевіряю ${esc(file.name)}…</b><div class="bar" style="width:min(100%,360px)"><div id="hl-bar" style="width:0%"></div></div>`;
    try {
      // Акції: спершу дивимось, чи це таблиця «Акції ЧО» (вкладка «Акції»), інакше — перелік товарів.
      const sheetRows = [];
      await readXlsx(new Uint8Array(await file.arrayBuffer()), (index, cells) => sheetRows.push([index, cells]),
        p => { const bar = $('#hl-bar'); if (bar) bar.style.width = `${Math.round(p * 100)}%`; }, kind === 'promo' ? { sheet: PROMO_SHEET_TAB } : {});
      if (kind === 'promo' && sheetRows.slice(0, 40).some(([, cells]) => cells.some(cell => String(cell).trim() === 'Тема акції'))) {
        const campaigns = parsePromoRows(sheetRows.map(([, cells]) => cells));
        if (me === account && shell.isConnected) { await highlightsView(kind); showPromoFile(campaigns, file.name); }
        return;
      }
      const report = highlightReport(kind);
      for (const [index, cells] of sheetRows) report.row(index, cells);
      const rows = report.finish();
      if (me === account && shell.isConnected) previewHighlights(kind, title, file, rows, current);
    } catch (error) {
      if (!shell.isConnected) return;
      highlightsView(kind, `<div class="banner error" role="alert">${navIcon('close')}<span><b>Файл не прийнято.</b> ${esc(errorText(error))}</span></div>`);
    }
  }
}

// ---------- «Номенклатура»: усі товари 1С (зокрема без залишку) — для пошуку за кодом і артикулом ----------

const NOMENCLATURE_CHUNK = 2000;
const NOMENCLATURE_SUB = 'Усі товари 1С, навіть без залишку: пошук за кодом BOC… і артикулом';

async function nomenclatureView(notice = '') {
  const account = me;
  importWorkspace('nomenclature', 'Номенклатура', '<div class="card" role="status">Завантаження…</div>', '', NOMENCLATURE_SUB);
  const shell = app.querySelector('.workspace');
  const meta = await timed(sb.from('meta_nomenclature').select('*'), READ_TIMEOUT, 'номенклатура')
    .then(r => (r.error ? undefined : r.data?.[0] ?? null)).catch(() => undefined);
  if (!account || me !== account || !shell.isConnected) return;
  const when = meta ? new Date(meta.updated_at).toLocaleString('uk-UA', { dateStyle: 'short', timeStyle: 'short' }) : '';
  importWorkspace('nomenclature', 'Номенклатура', `
    ${notice}
    <div class="card">
      <h2>Зараз у довіднику</h2>
      ${meta === undefined ? '<p class="muted">Не вдалося прочитати довідник.</p>'
        : meta ? `<div class="stats"><div><b>${fmt(meta.items)}</b><span>товарів</span></div>
            <div><b>${esc(when)}</b><span>${esc(meta.updated_by || 'оновлено')}</span></div></div>`
          : '<p class="muted">Ще не завантажували.</p>'}
    </div>
    <div class="card">
      <h2>Завантажити файл з 1С</h2>
      <p class="error banner-error" role="alert" id="cat-error" hidden></p>
      <div class="drop" id="drop">
        ${navIcon('upload')}
        <input type="file" id="file" accept=".xlsx,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" hidden>
        <b>Перетягніть файл .xlsx сюди</b>
        <button type="button" class="primary" id="choose-file">Вибрати файл</button>
        <small>Повний список номенклатури — новий файл замінить поточний. До 30 МБ.</small>
      </div>
      <details class="columns-help" open>
        <summary>Які колонки потрібні у файлі</summary>
        <div class="table-wrap"><table><thead><tr><th scope="col">Колонка</th><th scope="col">Чи потрібна</th><th scope="col">Що це</th></tr></thead><tbody>
          <tr><td><b>Код</b></td><td>так</td><td><span class="cell-wrap">код 1С: BOC…, BUK…, ODR…</span></td></tr>
          <tr><td><b>Наименование</b></td><td>так</td><td><span class="cell-wrap">назва товару</span></td></tr>
          <tr><td><b>Артикул</b></td><td>бажано</td><td><span class="cell-wrap">артикул</span></td></tr>
          <tr><td><b>Наименование укр</b>, <b>Выгружать на сайт</b></td><td>ні</td><td><span class="cell-wrap">українська назва; «Да» — товар вивантажується на сайт</span></td></tr>
          <tr><td><b>Штрихкод</b></td><td>ні</td><td><span class="cell-wrap">один або кілька через кому, або рядок на кожен штрихкод. Без цієї колонки завантажені раніше штрихкоди лишаються</span></td></tr>
        </tbody></table></div>
        <small>Рядки без коду (папки каталогу) пропускаємо. Заголовки шукаються в перших 40 рядках.</small>
      </details>
    </div>`, '', NOMENCLATURE_SUB);
  const errorBox = $('#cat-error');
  const input = $('#file');
  const drop = $('#drop');
  $('#choose-file').onclick = () => input.click();
  input.onchange = () => input.files[0] && check(input.files[0]);
  drop.ondragover = event => { event.preventDefault(); drop.classList.add('over'); };
  drop.ondragleave = () => drop.classList.remove('over');
  drop.ondrop = event => { event.preventDefault(); drop.classList.remove('over'); const file = event.dataTransfer.files[0]; if (file) check(file); };

  async function check(file) {
    errorBox.hidden = true;
    if (!/\.xlsx$/i.test(file.name) || file.size > 30 * 1024 * 1024) {
      errorBox.hidden = false;
      errorBox.textContent = 'Потрібен файл Excel .xlsx до 30 МБ (у 1С: Файл → Сохранить как → .xlsx).';
      input.value = '';
      return;
    }
    drop.innerHTML = `<b>Перевіряю ${esc(file.name)}…</b><div class="bar" style="width:min(100%,360px)"><div id="cat-bar" style="width:0%"></div></div>`;
    try {
      const report = nomenclatureReport();
      await readXlsx(new Uint8Array(await file.arrayBuffer()), report.row,
        p => { const bar = $('#cat-bar'); if (bar) bar.style.width = `${Math.round(p * 100)}%`; });
      const result = report.finish();
      if (me === account && shell.isConnected) previewNomenclature(file, result, meta?.items ?? 0);
    } catch (error) {
      if (!shell.isConnected) return;
      nomenclatureView(`<div class="banner error" role="alert">${navIcon('close')}<span><b>Файл не прийнято.</b> ${esc(errorText(error))}</span></div>`);
    }
  }
}

function previewNomenclature(file, result, current) {
  const { rows } = result;
  const preview = rows.slice(0, 20);
  const warnings = [
    result.skipped ? `${fmt(result.skipped)} рядків з незвичним кодом пропущено (код має бути як BOC123456).` : '',
    result.withBarcodes ? '' : 'У файлі немає колонки «Штрихкод»: пошук за кодом і артикулом запрацює, а штрихкоди, завантажені раніше, лишаться як були.',
    current && rows.length < current / 2 ? `У файлі ${fmt(rows.length)} товарів — менше половини від чинних (${fmt(current)}). Перевірте, що це повний список.` : '',
  ].filter(Boolean);
  importWorkspace('nomenclature', 'Номенклатура', `<div class="card">
    <h2>Перевірка файлу</h2>
    <p class="muted">${esc(file.name)}</p>
    <div class="stats">
      <div><b>${fmt(rows.length)}</b><span>товарів у файлі</span></div>
      <div><b>${fmt(result.onSite)}</b><span>вивантажуються на сайт</span></div>
      ${result.withBarcodes ? `<div><b>${fmt(result.barcodes)}</b><span>штрихкодів</span></div>` : ''}
      <div><b>${fmt(current)}</b><span>зараз у довіднику — буде замінено</span></div>
    </div>
    ${warnings.map(text => `<div class="banner warn" role="status">${navIcon('clock')}<span>${esc(text)}</span></div>`).join('')}
    <div class="table-wrap" tabindex="0" role="region" aria-label="Попередній перегляд">
      <table><thead><tr><th scope="col">Код</th><th scope="col">Артикул</th><th scope="col">Товар</th>${result.withBarcodes ? '<th scope="col">Штрихкоди</th>' : ''}</tr></thead><tbody>
      ${preview.map(row => `<tr><td class="mono">${esc(row.code)}</td><td class="mono">${esc(row.article || '—')}</td><td><span class="cell-title">${esc(row.name_uk || row.name)}</span></td>
        ${result.withBarcodes ? `<td class="mono">${esc(row.barcodes.join(', ') || '—')}</td>` : ''}</tr>`).join('')}
      </tbody></table>
    </div>
    <p class="muted">Показано перші ${preview.length} з ${fmt(rows.length)} товарів.</p>
    <div class="row"><button class="primary" id="publish">Завантажити ${fmt(rows.length)} товарів</button><button type="button" id="cancel">Вибрати інший файл</button></div>
    <p class="muted" id="publish-progress" role="status" hidden></p>
    <p class="error" role="alert" id="publish-error" hidden></p>
  </div>`, '', 'Перевірка перед завантаженням');
  $('#cancel').onclick = () => nomenclatureView();
  const button = $('#publish');
  const progress = text => { const p = $('#publish-progress'); if (p) { p.hidden = false; p.textContent = text; } };
  button.onclick = async () => {
    button.disabled = true;
    $('#cancel').disabled = true;
    let uploadId = null;
    try {
      uploadId = must(await timed(sb.rpc('nomenclature_upload_begin', { p_file_name: file.name.slice(0, 300) }), WRITE_TIMEOUT, 'початок'));
      for (let i = 0; i < rows.length; i += NOMENCLATURE_CHUNK) {
        progress(`Надсилаю ${fmt(Math.min(i + NOMENCLATURE_CHUNK, rows.length))} з ${fmt(rows.length)}…`);
        must(await timed(sb.rpc('nomenclature_upload_chunk', { p_id: uploadId, p_rows: rows.slice(i, i + NOMENCLATURE_CHUNK) }), WRITE_TIMEOUT, 'пачка'));
      }
      progress('Застосовую…');
      const commit = confirm => timed(sb.rpc('nomenclature_upload_commit', { p_id: uploadId, p_confirm: confirm }), WRITE_TIMEOUT, 'застосування');
      let r = await commit(false);
      if (r.error && String(r.error.message ?? '').includes('confirm_required')) {
        const [inFile, before] = String(r.error.details ?? '').split(',').map(Number);
        const yes = await confirmDialog({
          title: 'Файл менший за довідник',
          text: `У файлі ${fmt(inFile || rows.length)} товарів, а в довіднику ${fmt(before || current)}. Товари, яких немає у файлі, буде прибрано з довідника.`,
          ok: 'Замінити',
        });
        if (!yes) throw new Error('Скасовано — довідник не змінено.');
        r = await commit(true);
      }
      const report = must(r);
      uploadId = null;
      toast(`Номенклатура: ${fmt(report.items)} товарів`);
      await nomenclatureView(`<div class="banner ok-banner" role="status"><span class="dot ok"></span><span><b>Завантажено ${fmt(report.items)} товарів.</b> Нових ${fmt(report.added)}, прибрано ${fmt(report.removed)}. Пошук за кодом і артикулом у застосунку вже бачить їх.</span></div>`);
    } catch (error) {
      if (uploadId) sb.rpc('nomenclature_upload_abort', { p_id: uploadId }).then(() => {}, () => {});
      if (!button.isConnected) return;
      button.disabled = false;
      $('#cancel').disabled = false;
      $('#publish-progress').hidden = true;
      const box = $('#publish-error');
      box.hidden = false;
      box.textContent = errorText(error);
    }
  };
}

// ---------- «Ціни магазину»: роздрібна ціна 1С за кодом BOC — картка товару показує її поруч із ціною сайту ----------

const PRICES_CHUNK = 2000;
const PRICES_SUB = 'Роздрібна ціна 1С на картці товару — поруч із ціною сайту';

async function pricesView(notice = '') {
  const account = me;
  importWorkspace('prices', 'Ціни магазину', '<div class="card" role="status">Завантаження…</div>', '', PRICES_SUB);
  const shell = app.querySelector('.workspace');
  const meta = await timed(sb.from('meta_store_prices').select('*'), READ_TIMEOUT, 'ціни')
    .then(r => (r.error ? undefined : r.data?.[0] ?? null)).catch(() => undefined);
  if (!account || me !== account || !shell.isConnected) return;
  const when = meta ? new Date(meta.updated_at).toLocaleString('uk-UA', { dateStyle: 'short', timeStyle: 'short' }) : '';
  importWorkspace('prices', 'Ціни магазину', `
    ${notice}
    <div class="card">
      <h2>Зараз у застосунку</h2>
      ${meta === undefined ? '<p class="muted">Не вдалося прочитати ціни.</p>'
        : meta ? `<div class="stats"><div><b>${fmt(meta.items)}</b><span>товарів з ціною</span></div>
            <div><b>${esc(when)}</b><span>${esc(meta.updated_by || 'оновлено')}</span></div></div>`
          : '<p class="muted">Ще не завантажували.</p>'}
    </div>
    <div class="card">
      <h2>Завантажити ціни з 1С</h2>
      <p class="error banner-error" role="alert" id="cat-error" hidden></p>
      <div class="drop" id="drop">
        ${navIcon('upload')}
        <input type="file" id="file" accept=".xlsx,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" hidden>
        <b>Перетягніть файл .xlsx сюди</b>
        <button type="button" class="primary" id="choose-file">Вибрати файл</button>
        <small>Усі ціни — новий файл замінить поточні. До 30 МБ.</small>
      </div>
      <details class="columns-help" open>
        <summary>Який файл потрібен</summary>
        <p class="muted">У 1С звіт <b>«Анализ цен номенклатуры»</b>: тип цен «Розничная A», групування рядків «Номенклатура», додаткове поле «Номенклатура.Код». Збережіть як .xlsx.</p>
        <p class="muted">Підійде й проста таблиця з колонками <b>Код</b> (BOC…) і <b>Ціна</b> (або «Цена», «Ціна в магазині»).</p>
        <small>Ціна інтернет-магазину сюди не входить — картка бере її з сайту.</small>
      </details>
    </div>`, '', PRICES_SUB);
  const errorBox = $('#cat-error');
  const input = $('#file');
  const drop = $('#drop');
  $('#choose-file').onclick = () => input.click();
  input.onchange = () => input.files[0] && check(input.files[0]);
  drop.ondragover = event => { event.preventDefault(); drop.classList.add('over'); };
  drop.ondragleave = () => drop.classList.remove('over');
  drop.ondrop = event => { event.preventDefault(); drop.classList.remove('over'); const file = event.dataTransfer.files[0]; if (file) check(file); };

  async function check(file) {
    errorBox.hidden = true;
    if (!/\.xlsx$/i.test(file.name) || file.size > 30 * 1024 * 1024) {
      errorBox.hidden = false;
      errorBox.textContent = 'Потрібен файл Excel .xlsx до 30 МБ (у 1С: Файл → Сохранить как → .xlsx).';
      input.value = '';
      return;
    }
    drop.innerHTML = `<b>Перевіряю ${esc(file.name)}…</b><div class="bar" style="width:min(100%,360px)"><div id="cat-bar" style="width:0%"></div></div>`;
    try {
      const report = storePricesReport();
      await readXlsx(new Uint8Array(await file.arrayBuffer()), report.row,
        p => { const bar = $('#cat-bar'); if (bar) bar.style.width = `${Math.round(p * 100)}%`; });
      const result = report.finish();
      if (me === account && drop.isConnected) previewPrices(file, result, meta?.items ?? 0);
    } catch (error) {
      if (!drop.isConnected) return;
      pricesView(`<div class="banner error" role="alert">${navIcon('close')}<span><b>Файл не прийнято.</b> ${esc(errorText(error))}</span></div>`);
    }
  }
}

function previewPrices(file, result, current) {
  const { rows } = result;
  const preview = rows.slice(0, 20);
  const money = value => `${value.toLocaleString('uk-UA', { maximumFractionDigits: 2 })} грн`;
  const warnings = [
    result.skipped ? `${fmt(result.skipped)} рядків без ціни або з незвичним кодом пропущено.` : '',
    result.conflicts ? `${fmt(result.conflicts)} кодів мають у файлі різні ціни — береться остання.` : '',
    current && rows.length < current / 2 ? `У файлі ${fmt(rows.length)} цін — менше половини від чинних (${fmt(current)}). Перевірте, що це повний звіт.` : '',
  ].filter(Boolean);
  importWorkspace('prices', 'Ціни магазину', `<div class="card">
    <h2>Перевірка файлу</h2>
    <p class="muted">${esc(file.name)}</p>
    <div class="stats">
      <div><b>${fmt(rows.length)}</b><span>товарів з ціною</span></div>
      <div><b>${fmt(current)}</b><span>зараз у застосунку — буде замінено</span></div>
    </div>
    ${warnings.map(text => `<div class="banner warn" role="status">${navIcon('clock')}<span>${esc(text)}</span></div>`).join('')}
    <div class="table-wrap" tabindex="0" role="region" aria-label="Попередній перегляд">
      <table><thead><tr><th scope="col">Код</th><th scope="col">Ціна в магазині</th></tr></thead><tbody>
      ${preview.map(row => `<tr><td class="mono">${esc(row.code)}</td><td class="mono">${esc(money(row.price))}</td></tr>`).join('')}
      </tbody></table>
    </div>
    <p class="muted">Показано перші ${preview.length} з ${fmt(rows.length)}.</p>
    <div class="row"><button class="primary" id="publish">Завантажити ${fmt(rows.length)} цін</button><button type="button" id="cancel">Вибрати інший файл</button></div>
    <p class="muted" id="publish-progress" role="status" hidden></p>
    <p class="error" role="alert" id="publish-error" hidden></p>
  </div>`, '', 'Перевірка перед завантаженням');
  $('#cancel').onclick = () => pricesView();
  const button = $('#publish');
  const progress = text => { const p = $('#publish-progress'); if (p) { p.hidden = false; p.textContent = text; } };
  button.onclick = async () => {
    button.disabled = true;
    $('#cancel').disabled = true;
    let uploadId = null;
    try {
      uploadId = must(await timed(sb.rpc('store_prices_upload_begin', { p_file_name: file.name.slice(0, 300) }), WRITE_TIMEOUT, 'початок'));
      for (let i = 0; i < rows.length; i += PRICES_CHUNK) {
        progress(`Надсилаю ${fmt(Math.min(i + PRICES_CHUNK, rows.length))} з ${fmt(rows.length)}…`);
        must(await timed(sb.rpc('store_prices_upload_chunk', { p_id: uploadId, p_rows: rows.slice(i, i + PRICES_CHUNK) }), WRITE_TIMEOUT, 'пачка'));
      }
      progress('Застосовую…');
      const commit = confirm => timed(sb.rpc('store_prices_upload_commit', { p_id: uploadId, p_confirm: confirm }), WRITE_TIMEOUT, 'застосування');
      let r = await commit(false);
      if (r.error && String(r.error.message ?? '').includes('confirm_required')) {
        const [inFile, before] = String(r.error.details ?? '').split(',').map(Number);
        const yes = await confirmDialog({
          title: 'Файл менший за чинні ціни',
          text: `У файлі ${fmt(inFile || rows.length)} цін, а зараз ${fmt(before || current)}. Ціни товарів, яких немає у файлі, буде прибрано.`,
          ok: 'Замінити',
        });
        if (!yes) throw new Error('Скасовано — ціни не змінено.');
        r = await commit(true);
      }
      const report = must(r);
      uploadId = null;
      toast(`Ціни магазину: ${fmt(report.items)}`);
      await pricesView(`<div class="banner ok-banner" role="status"><span class="dot ok"></span><span><b>Завантажено ${fmt(report.items)} цін.</b> Нових ${fmt(report.added)}, змінилось ${fmt(report.changed)}, прибрано ${fmt(report.removed)}. Картки товарів у застосунку вже показують їх.</span></div>`);
    } catch (error) {
      if (uploadId) sb.rpc('store_prices_upload_abort', { p_id: uploadId }).then(() => {}, () => {});
      if (!button.isConnected) return;
      button.disabled = false;
      $('#cancel').disabled = false;
      $('#publish-progress').hidden = true;
      const box = $('#publish-error');
      box.hidden = false;
      box.textContent = errorText(error);
    }
  };
}

// ---------- «Новинки»: список береться з сайту мережі сам (база, двічі на день) ----------

const NOVELTIES_URL = 'https://chudo-ostriv.com.ua/novinki.html';

/** Новинки з сайту: коли востаннє оновились, кнопка «Оновити з сайту» й сам список, як його бачать продавці. */
async function noveltiesView(notice = '') {
  const account = me;
  const sub = 'Список із сайту мережі — оновлюється сам';
  importWorkspace('new', 'Новинки', '<div class="card" role="status">Завантаження…</div>', '', sub);
  const shell = app.querySelector('.workspace');
  const optional = (promise, what) => timed(promise, READ_TIMEOUT, what).then(r => (r.error ? null : r)).catch(() => null);
  const [status, list] = await Promise.all([
    optional(sb.rpc('site_novelties_status'), 'стан новинок'),
    optional(sb.from('product_highlights').select('article,name', { count: 'exact' }).eq('kind', 'new').order('name').limit(1000), 'новинки'),
  ]);
  if (!account || me !== account || !shell.isConnected) return;
  const last = status?.data?.[0] ?? null;
  const rows = list?.data ?? null;
  const pending = last && !last.finished_at;

  const state = !status ? '<p class="muted">Не вдалося дізнатися стан оновлення.</p>'
    : !last ? '<p class="muted">Ще не оновлювалось з сайту — натисніть «Оновити з сайту».</p>'
      : pending ? '<p class="muted" role="status">Оновлюю з сайту… це займає кілька секунд.</p>'
        : last.error ? `<p class="error" role="alert"><b>Останнє оновлення (${esc(when(last.finished_at))}) не вдалося:</b> ${esc(last.error)}. Продавці бачать попередній список.</p>`
          : `<p class="muted">Оновлено ${esc(when(last.finished_at))} (${esc(last.requested_by)}) — ${fmt(last.published ?? 0)} товарів.</p>`;

  importWorkspace('new', 'Новинки', `
    ${notice}
    <div class="card">
      <div class="row between"><h2>Зараз у мережі</h2>
        <a class="link" href="${NOVELTIES_URL}" target="_blank" rel="noopener">Відкрити на сайті</a></div>
      ${rows ? `<div class="stats"><div><b>${fmt(list.count ?? rows.length)}</b><span>новинок бачать продавці</span></div></div>`
        : '<p class="muted">Не вдалося завантажити список.</p>'}
      ${state}
      <p class="muted">Список береться з розділу «Новинки» на сайті автоматично о 05:00 і 13:00. Кнопка — щоб оновити зараз.</p>
      <div class="row"><button type="button" class="primary" id="refresh-novelties" ${pending ? 'disabled' : ''}>${pending ? 'Оновлюю…' : 'Оновити з сайту'}</button></div>
    </div>
    ${rows && rows.length ? `<div class="card">
      <h2>Перегляд</h2>
      <div class="table-wrap"><table><thead><tr><th scope="col">Товар</th><th scope="col">Артикул</th></tr></thead><tbody id="novelty-rows">
        ${rows.map(row => `<tr><td><span class="cell-wrap">${esc(row.name)}</span></td><td>${esc(row.article)}</td></tr>`).join('')}
      </tbody></table></div>
    </div>` : ''}`, '', sub);

  pageRows($('#novelty-rows'));
  const button = $('#refresh-novelties');
  if (button) button.onclick = async () => {
    button.disabled = true;
    button.textContent = 'Оновлюю…';
    try {
      must(await timed(sb.rpc('refresh_site_novelties'), WRITE_TIMEOUT, 'оновлення новинок'));
      await waitNovelties(account, shell);
    } catch (error) {
      if (me === account && shell.isConnected) noveltiesView(`<div class="banner error" role="alert">${navIcon('close')}<span><b>Не вдалося оновити.</b> ${esc(errorText(error))}</span></div>`);
    }
  };
  if (pending) waitNovelties(account, shell);
}

/** Відповідь сайту приходить за кілька секунд: питаємо стан кожні 2 с (до 2 хв), потім перемальовуємо. */
async function waitNovelties(account, shell) {
  for (let i = 0; i < 60; i++) {
    await new Promise(resolve => setTimeout(resolve, 2000));
    if (me !== account || !shell.isConnected) return;
    const r = await timed(sb.rpc('site_novelties_status'), READ_TIMEOUT, 'стан новинок').catch(() => null);
    const last = r?.data?.[0];
    if (last?.finished_at) {
      const notice = last.error
        ? `<div class="banner error" role="alert">${navIcon('close')}<span><b>Не вдалося оновити.</b> ${esc(last.error)}</span></div>`
        : `<div class="banner ok-banner" role="status"><span class="dot ok"></span><span><b>Оновлено: ${fmt(last.published ?? 0)} новинок.</b> Продавці вже бачать новий список.</span></div>`;
      return noveltiesView(notice);
    }
  }
  if (me === account && shell.isConnected) noveltiesView();
}

// ---------- «Акції мережі»: таблиця «Акції ЧО», як у застосунку ----------

// Що показуємо: таблиця мережі (той самий CSV, що читає застосунок) або завантажений файл того ж формату.
let promoBook = null; // {list, source: 'table' | 'file', name, at}
const promoFilter = { when: 'active', scope: '', code: '', query: '' };
let promoPage = 1;
let promoShops = null; // [{code, label}] — склади 1С з назвами магазинів

async function loadPromoShops() {
  if (promoShops) return promoShops;
  const optional = promise => timed(promise, READ_TIMEOUT, 'магазини').then(r => (r.error ? [] : r.data ?? [])).catch(() => []);
  const [stores, shops] = await Promise.all([
    optional(sb.from('stores').select('code,name,city,shop_id')),
    optional(sb.from('shops').select('id,address')),
  ]);
  const address = new Map(shops.map(shop => [shop.id, shopLines(shop.address)[0]]));
  promoShops = stores.map(store => ({ code: normalizeStoreCode(store.code), label: address.get(store.shop_id) || store.name || `ЧО ${store.code}`, city: store.city ?? '' }))
    .sort((a, b) => Number(a.code) - Number(b.code));
  return promoShops;
}

const shopLabel = code => promoShops?.find(shop => shop.code === code)?.label ?? `ЧО ${code}`;

async function loadPromoTable(force = false) {
  const box = $('#promo-campaigns');
  if (!box) return;
  if (promoBook && (promoBook.source === 'file' || (!force && Date.now() - promoBook.at < 60_000))) { renderCampaigns(); return; }
  box.innerHTML = '<p class="muted">Завантажую акції з таблиці мережі…</p>';
  try {
    const [csv] = await Promise.all([
      timed(fetch(PROMO_SHEET_CSV, { cache: 'no-store' }).then(r => { if (!r.ok) throw new Error(`Таблиця акцій недоступна (${r.status}).`); return r.text(); }), READ_TIMEOUT, 'таблиця акцій'),
      loadPromoShops(),
    ]);
    // Поки вантажили, відкрили файл — його не перезаписуємо.
    if (promoBook?.source !== 'file') promoBook = { list: parsePromoSheet(csv), source: 'table', name: 'Таблиця «Акції ЧО»', at: Date.now() };
  } catch (error) {
    if (!box.isConnected) return;
    box.innerHTML = `<div class="row between"><h2>Акції мережі</h2><a class="link-out" href="${PROMO_SHEET_URL}" target="_blank" rel="noopener">Відкрити таблицю ↗</a></div>
      <p class="error" role="alert">${esc(error?.code === 'timeout' ? 'Таблиця акцій не відповідає. Перевірте інтернет.' : errorText(error))}</p>
      <div class="row"><button type="button" id="promo-retry">Повторити</button></div>`;
    $('#promo-retry').onclick = () => loadPromoTable(true);
    return;
  }
  renderCampaigns();
}

async function showPromoFile(list, name) {
  await loadPromoShops();
  promoBook = { list, source: 'file', name, at: Date.now() };
  Object.assign(promoFilter, { when: '', scope: '', code: '', query: '' });
  renderCampaigns();
  $('#promo-campaigns')?.scrollIntoView({ behavior: 'smooth', block: 'start' });
  toast(`Розпізнано ${fmt(list.length)} акцій з файлу`);
}

const SCOPE_LABEL = { network: 'Уся мережа', stores: 'Окремі ЧО', online: 'Лише онлайн' };
const STATE_PILL = { active: ['approved', 'Діє'], planned: ['pending', 'Заплановано'], ended: ['replaced', 'Завершено'] };

function scopeChip(campaign) {
  if (campaign.scope === 'stores') {
    const codes = campaign.stores;
    const shown = codes.slice(0, 4).map(code => `ЧО ${code}`).join(', ') + (codes.length > 4 ? ` +${codes.length - 4}` : '');
    return `<span class="scope-chip stores" title="${esc(codes.map(shopLabel).join(', '))}">${esc(shown)}</span>`;
  }
  return `<span class="scope-chip ${campaign.scope}">${SCOPE_LABEL[campaign.scope]}</span>`;
}

function renderCampaigns() {
  const box = $('#promo-campaigns');
  if (!box || !promoBook) return;
  const today = kyivToday();
  const counts = promoCounts(promoBook.list, today);
  const list = filterPromos(promoBook.list, promoFilter, today);
  const part = pageOf(list, promoPage);
  promoPage = part.page;
  const chip = (group, value, label, count) => `<button type="button" data-${group}="${value}" aria-pressed="${promoFilter[group] === value}">${label}${count != null ? ` <span class="n">${fmt(count)}</span>` : ''}</button>`;
  const fromFile = promoBook.source === 'file';
  box.innerHTML = `
    <div class="row between">
      <div><h2>Акції мережі</h2>
        <small>${fromFile ? `З файлу ${esc(promoBook.name)} — так їх побачать продавці, коли таблицю оновлять` : `Те саме джерело, що в застосунку · оновлено ${esc(when(promoBook.at))}`}</small></div>
      <div class="row">
        ${fromFile ? '<button type="button" id="promo-back">Показати таблицю мережі</button>' : '<button type="button" class="link" id="promo-refresh">Оновити</button>'}
        <a class="link-out" href="${PROMO_SHEET_URL}" target="_blank" rel="noopener">Відкрити таблицю ↗</a>
      </div>
    </div>
    <div class="stats promo-stats">
      <div><b>${fmt(counts.active)}</b><span>діють сьогодні</span></div>
      <div><b>${fmt(counts.network)}</b><span>для всієї мережі</span></div>
      <div><b>${fmt(counts.stores)}</b><span>лише для окремих ЧО</span></div>
      ${counts.online ? `<div><b>${fmt(counts.online)}</b><span>лише онлайн</span></div>` : ''}
    </div>
    <div class="admin-toolbar">
      <label class="search-field">${navIcon('search')}<input type="search" id="promo-query" aria-label="Пошук акції" placeholder="Назва, ТМ, постачальник" value="${esc(promoFilter.query)}" maxlength="100"></label>
      <div class="filters" role="group" aria-label="Коли">${chip('when', 'active', 'Діють')}${chip('when', 'planned', 'Заплановані')}${chip('when', 'ended', 'Завершені')}${chip('when', '', 'Усі', counts.all)}</div>
      <div class="filters" role="group" aria-label="Для кого">${chip('scope', '', 'Будь-які')}${chip('scope', 'network', 'Уся мережа')}${chip('scope', 'stores', 'Окремі ЧО')}${counts.online ? chip('scope', 'online', 'Лише онлайн') : ''}</div>
      <select class="shop-filter" id="promo-shop" aria-label="Що бачить магазин">
        <option value="">Що бачить магазин: усі</option>
        ${(promoShops ?? []).map(shop => `<option value="${esc(shop.code)}"${shop.code === promoFilter.code ? ' selected' : ''}>ЧО ${esc(shop.code)} · ${esc(shop.label)}</option>`).join('')}
      </select>
    </div>
    ${promoFilter.code ? `<div class="banner ok-banner" role="status"><span>Так «Акції» бачить продавець <b>ЧО ${esc(promoFilter.code)} · ${esc(shopLabel(promoFilter.code))}</b>: акції всієї мережі й ті, де цей магазин названо окремо.</span></div>` : ''}
    ${list.length ? `<div class="table-wrap" tabindex="0" role="region" aria-label="Акції мережі"><table>
      <thead><tr><th scope="col">Акція</th><th scope="col">Для кого</th><th scope="col">Період</th><th scope="col">Стан</th></tr></thead>
      <tbody>${part.rows.map((campaign, i) => `<tr>
        <td><button type="button" class="promo-title" data-promo="${part.start + i}"><strong>${esc(campaign.title)}</strong>${campaign.brand || campaign.supplier ? `<small>${esc([campaign.brand, campaign.supplier].filter(Boolean).join(' · '))}</small>` : ''}</button></td>
        <td>${scopeChip(campaign)}</td>
        <td>${esc([campaign.startsOn, campaign.endsOn || 'до розпродажу'].filter(Boolean).join(' – '))}</td>
        <td><span class="status-pill ${STATE_PILL[campaign.state][0]}">${STATE_PILL[campaign.state][1]}</span></td>
      </tr>`).join('')}</tbody></table></div>${pagerHtml(part.page, list.length)}`
      : '<p class="admin-message muted">За цим відбором акцій немає.</p>'}`;

  box.querySelectorAll('[data-when]').forEach(button => { button.onclick = () => { promoFilter.when = button.dataset.when; promoPage = 1; renderCampaigns(); }; });
  bindPager(box, number => { promoPage = number; renderCampaigns(); });
  box.querySelectorAll('[data-scope]').forEach(button => { button.onclick = () => { promoFilter.scope = button.dataset.scope; promoPage = 1; renderCampaigns(); }; });
  $('#promo-shop').onchange = event => { promoFilter.code = event.currentTarget.value; promoPage = 1; renderCampaigns(); };
  const query = $('#promo-query');
  let timer;
  query.oninput = () => { clearTimeout(timer); timer = setTimeout(() => { promoFilter.query = query.value; promoPage = 1; renderCampaigns(); $('#promo-query')?.focus(); const q = $('#promo-query'); if (q) q.setSelectionRange(q.value.length, q.value.length); }, 250); };
  box.querySelectorAll('[data-promo]').forEach(button => { button.onclick = () => openPromoCard(list[Number(button.dataset.promo)]); });
  const refresh = $('#promo-refresh');
  if (refresh) refresh.onclick = () => loadPromoTable(true);
  const back = $('#promo-back');
  if (back) back.onclick = () => { promoBook = null; Object.assign(promoFilter, { when: 'active', scope: '', code: '', query: '' }); promoPage = 1; loadPromoTable(true); };
}

/** Картка акції: охоплення з назвами магазинів і всі поля таблиці. */
function openPromoCard(campaign) {
  if (!campaign) return;
  document.querySelector('.drawer-wrap')?.remove();
  const wrap = document.createElement('div');
  wrap.className = 'drawer-wrap';
  const [pill, state] = STATE_PILL[campaign.state];
  wrap.innerHTML = `<aside class="drawer" role="dialog" aria-modal="true" aria-labelledby="promo-title">
    <header class="drawer-head">
      <span class="initials" aria-hidden="true">%</span>
      <div><h2 id="promo-title">${esc(campaign.title)}</h2><small>${esc([campaign.brand, campaign.supplier].filter(Boolean).join(' · '))}</small></div>
      <button type="button" class="link icon-only" id="promo-close" aria-label="Закрити" title="Закрити (Esc)">${navIcon('close')}</button>
    </header>
    <div class="drawer-body">
      <dl class="facts">
        <dt>Стан</dt><dd><span class="status-pill ${pill}">${state}</span></dd>
        <dt>Період</dt><dd>${esc(campaign.startsOn || '—')} – ${esc(campaign.endsOn || 'до розпродажу')}</dd>
        <dt>Для кого</dt><dd>${scopeChip(campaign)}</dd>
      </dl>
      ${campaign.scope === 'stores' ? `<section class="card-section"><h3>Магазини (${campaign.stores.length})</h3>
        <ul class="shop-list">${campaign.stores.map(code => `<li><b>ЧО ${esc(code)}</b> ${esc(shopLabel(code))}</li>`).join('')}</ul>
        <small>Продавці інших магазинів цієї акції в застосунку не бачать.</small></section>`
        : campaign.scope === 'online' ? '<section class="card-section"><p class="muted">Лише на сайті — у застосунку продавцям не показується.</p></section>'
          : '<section class="card-section"><p class="muted">Діє в усіх магазинах — її бачать продавці всієї мережі.</p></section>'}
      ${campaign.details.filter(([name]) => name !== 'Канали і магазини').map(([name, value]) => `<section class="card-section"><h3>${esc(name)}</h3><p class="prewrap">${esc(value)}</p></section>`).join('')}
      ${campaign.channels ? `<section class="card-section"><h3>Канали і магазини — як у таблиці</h3><p class="prewrap muted">${esc(campaign.channels)}</p></section>` : ''}
    </div></aside>`;
  document.body.append(wrap);
  const close = () => wrap.remove();
  wrap.onclick = event => { if (event.target === wrap) close(); };
  wrap.onkeydown = event => { if (event.key === 'Escape') close(); };
  wrap.querySelector('#promo-close').onclick = close;
  wrap.querySelector('#promo-close').focus();
}

function previewHighlights(kind, title, file, rows, current) {
  const sum = highlightSummary(rows);
  const preview = rows.slice(0, 20);
  const price = value => esc(new Intl.NumberFormat('uk-UA', { style: 'currency', currency: 'UAH' }).format(value));
  const warnings = [
    sum.expired ? `${fmt(sum.expired)} товарів уже закінчились (дата «Кінець» минула) — продавці їх не побачать.` : '',
    sum.upcoming ? `${fmt(sum.upcoming)} товарів почнуть показуватись пізніше — з дати «Початок».` : '',
    kind === 'promo' && sum.withPrice < sum.total ? `${fmt(sum.total - sum.withPrice)} товарів без акційної ціни — у картці буде лише позначка «Акція».` : '',
    current && rows.length < current / 2 ? `У файлі ${fmt(rows.length)} товарів — менше половини від чинних (${fmt(current)}). Перевірте, що це повний список.` : '',
  ].filter(Boolean);
  importWorkspace(kind, title, `<div class="card">
    <h2>Перевірка звіту</h2>
    <p class="muted">${esc(file.name)}</p>
    <div class="stats">
      <div><b>${fmt(sum.total)}</b><span>товарів у файлі</span></div>
      <div><b>${fmt(sum.withPeriod)}</b><span>з датами</span></div>
      ${kind === 'promo' ? `<div><b>${fmt(sum.withPrice)}</b><span>з акційною ціною</span></div>` : ''}
      <div><b>${current == null ? '—' : fmt(current)}</b><span>чинних зараз — буде замінено</span></div>
    </div>
    ${warnings.map(text => `<div class="banner warn" role="status">${navIcon('clock')}<span>${esc(text)}</span></div>`).join('')}
    <div class="table-wrap" tabindex="0" role="region" aria-label="Попередній перегляд звіту">
      <table><thead><tr><th scope="col">Товар</th><th scope="col">Штрихкод</th><th scope="col">Артикул</th><th scope="col">Початок</th><th scope="col">Кінець</th>${kind === 'promo' ? '<th scope="col" class="num">Акційна ціна</th>' : ''}</tr></thead><tbody>
      ${preview.map(row => `<tr><td><span class="cell-title">${esc(row.name)}</span></td><td class="mono">${esc(row.barcode || '—')}</td><td class="mono">${esc(row.article || '—')}</td>
        <td>${dayText(row.starts_on) || '—'}</td><td>${dayText(row.ends_on) || '—'}</td>
        ${kind === 'promo' ? `<td class="num">${row.promo_price == null ? '—' : price(row.promo_price)}</td>` : ''}</tr>`).join('')}
      </tbody></table>
    </div>
    ${rows.length > preview.length ? `<p class="muted">Показано перші ${preview.length} з ${fmt(rows.length)} товарів.</p>` : ''}
    <p class="muted">Після публікації продавці всієї мережі одразу бачать новий список «${title}»; попередній зникає.</p>
    <div class="row"><button class="primary" id="publish">Опублікувати ${fmt(rows.length)} товарів</button><button type="button" id="cancel">Вибрати інший файл</button></div>
    <p class="error" role="alert" id="publish-error" hidden></p>
  </div>`, '', 'Перевірка перед публікацією');
  $('#cancel').onclick = () => highlightsView(kind);
  const button = $('#publish');
  button.onclick = async () => {
    button.disabled = true;
    button.textContent = 'Публікую…';
    $('#cancel').disabled = true;
    try {
      const count = must(await timed(sb.rpc('publish_product_highlights', { p_kind: kind, p_rows: rows }), WRITE_TIMEOUT, 'публікація'));
      toast(`${title}: опубліковано ${fmt(count)} товарів`);
      await highlightsView(kind, `<div class="banner ok-banner" role="status"><span class="dot ok"></span><span><b>Опубліковано ${fmt(count)} товарів.</b> Продавці вже бачать новий список «${title}».</span></div>`);
    } catch (error) {
      if (!button.isConnected) return;
      button.disabled = false;
      button.textContent = `Опублікувати ${fmt(rows.length)} товарів`;
      $('#cancel').disabled = false;
      const box = $('#publish-error');
      box.hidden = false;
      box.textContent = errorText(error);
    }
  };
}

function progressView(title, frac, detail = '') {
  if (title !== stepTitle) { stepTitle = title; stepStart = Date.now(); }
  const pct = Math.round((frac ?? 0) * 100);
  render(`<div class="card"><h2>${esc(title)}</h2>
    <div class="bar"><div style="width:${frac == null ? 100 : pct}%" class="${frac == null ? 'busy' : ''}"></div></div>
    <p class="muted">${frac == null ? '' : `${pct}%`} ${esc(detail)} · <span id="elapsed">${Math.round((Date.now() - stepStart) / 1000)} с</span></p></div>`);
}

function failView(e) {
  render(`<div class="card"><h2>Не вийшло</h2><p class="error">${esc(errorText(e))}</p><button class="primary" id="back">Назад</button></div>`);
  $('#back').onclick = () => homeView();
}

// ---------- Розбір і порівняння ----------

/** Що зараз лежить у stock/: читаємо сторінками, щоб не тримати тисячі знімків одночасно. */
async function readCurrentStock(onCount) {
  const out = new Map();
  let last = null;
  for (;;) {
    const q = last
      ? query(collection(db, 'stock'), orderBy(documentId()), startAfter(last), limit(PAGE))
      : query(collection(db, 'stock'), orderBy(documentId()), limit(PAGE));
    const snap = await timed(getDocs(q), READ_TIMEOUT, `читання залишків, ${fmt(out.size)} уже прочитано`);
    for (const d of snap.docs) {
      const x = d.data();
      out.set(d.id, { name: x.name ?? '', code: x.code ?? '', article: x.article ?? '', q: x.q ?? {} });
    }
    onCount(out.size);
    if (snap.size < PAGE) break;
    last = snap.docs[snap.docs.length - 1];
  }
  return out;
}

/**
 * З чим порівнювати файл: знімок у браузері, якщо після нього ніхто не завантажував (1 читання meta/stock),
 * інакше — усе stock/ (~22 000 читань).
 */
async function baseline(onCount) {
  const metaAt = (await timed(getDoc(doc(db, 'meta', 'stock')), READ_TIMEOUT, 'стан залишків')).get('updatedAt')?.toMillis() ?? null;
  const snap = await loadSnapshot(SNAP_KEY);
  if (useSnapshot(snap, metaAt)) return snap.items;
  return readCurrentStock(onCount);
}

/** Після запису: знімок = те, що тепер у stock/, з позначкою meta/stock.updatedAt. */
async function rememberUpload(items) {
  try {
    const at = (await timed(getDoc(doc(db, 'meta', 'stock')), READ_TIMEOUT, 'стан залишків')).get('updatedAt')?.toMillis();
    if (at != null) await saveSnapshot(SNAP_KEY, at, items);
  } catch { /* не вийшло — наступного разу просто прочитаємо Firestore */ }
}

async function start(file) {
  const startedAt = Date.now();
  try {
    if (!/\.xlsx$/i.test(file.name)) throw new StockFileError('Потрібен файл Excel .xlsx (у 1С: Файл → Сохранить как → .xlsx).');
    progressView('Читаю файл…', 0, file.name);
    const buf = new Uint8Array(await file.arrayBuffer());
    // Спершу ядро на Rust (WebAssembly) — у рази швидше; не завантажилось — розбір на JavaScript.
    progressView('Розбираю звіт 1С…', null, file.name);
    const fresh = await parseReportRust(buf) ?? await parseReport(buf, (p) => progressView('Розбираю звіт 1С…', p, file.name));
    if (sb) { await startSupabase(file, fresh, startedAt); return; }
    progressView('Порівнюю з тим, що вже завантажено…', null);
    const [old, knownSnap] = await Promise.all([
      baseline((n) => progressView('Порівнюю з тим, що вже завантажено…', null, `прочитано ${fmt(n)} товарів`)),
      timed(getDocs(collection(db, 'stores')), READ_TIMEOUT, 'список складів'),
    ]);
    const known = new Map(knownSnap.docs.map((d) => [d.id, { name: d.get('name') ?? '', city: d.get('city') ?? '', shopId: d.get('shopId') || null }]));
    const p = plan(old, fresh);
    const pending = { file: file.name, fresh, plan: p, known, startedAt, autoLinked: 0 };

    const unknown = fresh.stores.filter((s) => !known.get(s.code)?.shopId);
    if (!unknown.length) { confirmView(pending); return; }
    progressView('Звіряю склади 1С з магазинами…', 0, 'список магазинів із сайту');
    // Магазини з сайту (як у застосунку — з тими самими id) + ті, що вже є у Firestore, але зникли з сайту.
    const [site, fsShops] = await Promise.all([
      loadSiteShops((p) => progressView('Звіряю склади 1С з магазинами…', p, 'список магазинів із сайту')),
      getDocs(collection(db, 'shops')).then((s) => s.docs.map((d) => ({ id: d.id, address: d.get('address') ?? '', region: d.get('region') ?? '' }))),
    ]);
    const byId = new Map(site.map((s) => [s.id, s]));
    for (const s of fsShops) if (!byId.has(s.id) && s.address) byId.set(s.id, s);
    const shops = [...byId.values()]
      .sort((a, b) => a.region.localeCompare(b.region, 'uk') || a.address.localeCompare(b.address, 'uk'));
    const linked = new Set([...known.values()].map((k) => k.shopId).filter(Boolean));
    const matches = match(unknown, shops, linked);
    for (const m of matches.filter((x) => x.shopId)) {
      await link(m.code, m.shopId);
      const st = unknown.find((s) => s.code === m.code);
      known.set(m.code, { ...(known.get(m.code) ?? { name: st.name, city: st.city }), shopId: m.shopId });
      pending.autoLinked++;
    }
    const rest = unknown.filter((s) => !matches.find((m) => m.code === s.code)?.shopId);
    if (!rest.length) confirmView(pending);
    else linkView(pending, rest, shops, new Map(matches.map((m) => [m.code, m.candidates])));
  } catch (e) { console.error(e); failView(e); }
}

/**
 * Supabase: порівнює сервер (stock_upload_commit), тож базового знімка не треба —
 * лише склади й «Який це магазин?», далі ті самі екрани.
 */
async function startSupabase(file, fresh, startedAt) {
  progressView('Звіряю склади 1С з магазинами…', null);
  const rows = must(await timed(sb.from('stores').select('code, name, city, shop_id'), READ_TIMEOUT, 'список складів'));
  const known = new Map(rows.map((r) => [r.code, { name: r.name ?? '', city: r.city ?? '', shopId: r.shop_id || null }]));
  const pending = { file: file.name, fresh, plan: null, known, startedAt, autoLinked: 0 };
  // Нові склади — у stores одразу, щоб їх можна було прив'язати.
  const sw = storesToWrite(fresh.stores, known);
  if (sw.length) {
    must(await sb.rpc('stores_upsert', { p_rows: sw.map((s) => ({ code: s.code, name: s.name.slice(0, 200), city: s.city.slice(0, 100) })) }));
    for (const s of sw) known.set(s.code, { ...(known.get(s.code) ?? {}), name: s.name, city: s.city, shopId: known.get(s.code)?.shopId ?? null });
  }
  const unknown = fresh.stores.filter((s) => !known.get(s.code)?.shopId);
  if (!unknown.length) { confirmView(pending); return; }
  const [site, dbShops] = await Promise.all([
    loadSiteShops((p) => progressView('Звіряю склади 1С з магазинами…', p, 'список магазинів із сайту')),
    sb.from('shops').select('id, address, region').then(must),
  ]);
  saveShopAddresses(site).catch((e) => console.warn('shops_fill_addresses', e));
  const byId = new Map(site.map((s) => [s.id, s]));
  for (const s of dbShops) if (!byId.has(s.id) && s.address) byId.set(s.id, { id: s.id, address: s.address ?? '', region: s.region ?? '' });
  const shops = [...byId.values()].sort((a, b) => a.region.localeCompare(b.region, 'uk') || a.address.localeCompare(b.address, 'uk'));
  const linked = new Set([...known.values()].map((k) => k.shopId).filter(Boolean));
  const matches = match(unknown, shops, linked);
  for (const m of matches.filter((x) => x.shopId)) {
    await link(m.code, m.shopId);
    known.set(m.code, { ...known.get(m.code), shopId: m.shopId });
    pending.autoLinked++;
  }
  const rest = unknown.filter((s) => !matches.find((m) => m.code === s.code)?.shopId);
  if (!rest.length) confirmView(pending);
  else linkView(pending, rest, shops, new Map(matches.map((m) => [m.code, m.candidates])));
}

/** Адреси й міста з сайту → shops (лише порожні). Повертає, скільки магазинів оновлено. */
async function saveShopAddresses(site) {
  const rows = site.filter((x) => x.address).map(({ id, address, region }) => ({ id, address, region }));
  if (!rows.length) return 0;
  return must(await timed(sb.rpc('shops_fill_addresses', { p_rows: rows }), WRITE_TIMEOUT, 'адреси магазинів')) ?? 0;
}

let shopAddressesFilling = null;
/** Для «Магазини»: один раз за сеанс тягнемо список магазинів із сайту й дописуємо адреси. */
function fillShopAddresses() {
  shopAddressesFilling ??= loadSiteShops()
    .then(saveShopAddresses)
    .catch((e) => { console.warn('shops_fill_addresses', e); return 0; });
  return shopAddressesFilling;
}

/** «Який це магазин?»: склад 1С ↔ магазин застосунку (stores/{код}.shopId і shops/{id}.code1C). */
async function link(code, shopId) {
  if (sb) { must(await timed(sb.rpc('store_link', { p_code: code, p_shop: shopId }), WRITE_TIMEOUT, 'привʼязка складу')); return; }
  const b = writeBatch(db);
  b.set(doc(db, 'stores', code), { shopId }, { merge: true });
  b.set(doc(db, 'shops', shopId), { code1C: code }, { merge: true });
  await timed(b.commit(), WRITE_TIMEOUT, 'привʼязка складу');
}

function linkView(pending, rest, shops, candidates) {
  const label = (s) => `${s.region ? s.region + ' — ' : ''}${s.address || s.id}`;
  const options = (code) => {
    const best = candidates.get(code) ?? [];
    const others = shops.filter((s) => !best.some((b) => b.id === s.id));
    return `<option value="">— пропустити (залишки все одно завантажаться) —</option>
      ${best.length ? `<optgroup label="Найімовірніші">${best.map((s) => `<option value="${esc(s.id)}">${esc(label(s))}</option>`).join('')}</optgroup>` : ''}
      <optgroup label="Усі магазини">${others.map((s) => `<option value="${esc(s.id)}">${esc(label(s))}</option>`).join('')}</optgroup>`;
  };
  render(`
    <form class="card" id="links">
      <h2>Який це магазин?</h2>
      <p class="muted">Ці склади 1С ще не привʼязані до магазинів застосунку${pending.autoLinked ? ` (ще ${pending.autoLinked} привʼязано автоматично)` : ''}.
        Без привʼязки продавці цього магазину не бачитимуть «У вашому магазині».</p>
      ${rest.map((s) => `<label><b>${esc(s.name)}</b><select data-code="${esc(s.code)}">${options(s.code)}</select></label>`).join('')}
      <button class="primary" type="submit">Далі</button>
    </form>`);
  $('#links').addEventListener('submit', async (ev) => {
    ev.preventDefault();
    ev.submitter.disabled = true;
    try {
      for (const sel of document.querySelectorAll('select[data-code]')) if (sel.value) await link(sel.dataset.code, sel.value);
      confirmView(pending);
    } catch (e) { failView(e); }
  });
}

function confirmView(pending) {
  if (!pending.plan) { confirmSupabase(pending); return; }
  const p = pending.plan;
  const writes = p.changed.length + p.removed.length;
  const storeCount = new Set([...p.items.values()].flatMap((it) => Object.keys(it.q))).size;
  const warnings = [];
  if (p.first) warnings.push(`Перше завантаження: ~${fmt(writes)} записів.`);
  if (writes > FREE_WRITES) warnings.push(`Це більше за безкоштовний ліміт Firestore (${fmt(FREE_WRITES)} записів на добу) — частина може не записатися до завтра.`);
  if (p.shrunk) warnings.push(`У файлі ${fmt(p.items.size)} товарів — менше половини від попереднього (${fmt(p.previousItems)}). Можливо, це неповний звіт.`);
  if (p.keptStores.length) warnings.push(`Магазини без жодного товару у файлі лишаються як були: ЧО ${p.keptStores.join(', ЧО ')}.`);
  render(`
    <div class="card">
      <h2>Завантажити залишки?</h2>
      <p class="muted">${esc(pending.file)}</p>
      <div class="stats">
        <div><b>${fmt(storeCount)}</b><span>магазинів</span></div>
        <div><b>${fmt(p.items.size)}</b><span>товарів</span></div>
        <div><b>${fmt(p.changed.length)}</b><span>змінено</span></div>
        <div><b>${fmt(p.removed.length)}</b><span>видалено</span></div>
      </div>
      ${pending.fresh.noBarcode ? `<p class="muted">Рядків без штрихкоду (пропущено): ${fmt(pending.fresh.noBarcode)}.</p>` : ''}
      ${warnings.map((w) => `<p class="warn">${esc(w)}</p>`).join('')}
      ${writes === 0 ? '<p><span class="dot ok"></span>Нічого не змінилося з минулого завантаження — записувати нічого.</p>' : ''}
      <div class="row">
        <button class="primary" id="go">${writes === 0 ? 'Готово' : 'Завантажити'}</button>
        <button id="cancel">Скасувати</button>
      </div>
    </div>`);
  $('#cancel').onclick = () => homeView();
  $('#go').onclick = () => upload(pending);
}

// ---------- Supabase: begin → chunk × N → commit ----------

function confirmSupabase(pending, shrunk = null) {
  const items = pending.fresh.items;
  const storeCount = new Set([...items.values()].flatMap((it) => Object.keys(it.q))).size;
  render(`
    <div class="card">
      <h2>Завантажити залишки?</h2>
      <p class="muted">${esc(pending.file)}</p>
      <div class="stats">
        <div><b>${fmt(storeCount)}</b><span>магазинів</span></div>
        <div><b>${fmt(items.size)}</b><span>товарів</span></div>
      </div>
      ${pending.fresh.noBarcode ? `<p class="muted">Рядків без штрихкоду (пропущено): ${fmt(pending.fresh.noBarcode)}.</p>` : ''}
      ${shrunk ? `<p class="warn">${esc(`У файлі ${fmt(shrunk.file)} товарів — менше половини від наявних (${fmt(shrunk.prev)}). Можливо, це неповний звіт.`)}</p>` : ''}
      <p class="muted">Змінюються лише магазини з цього файлу; магазини без жодного товару у файлі лишаються як були.</p>
      <div class="row">
        <button class="primary" id="go">${shrunk ? 'Усе одно завантажити' : 'Завантажити'}</button>
        <button id="cancel">Скасувати</button>
      </div>
    </div>`);
  $('#cancel').onclick = () => { if (pending.uploadId) sb.rpc('stock_upload_abort', { p_id: pending.uploadId }); homeView(); };
  $('#go').onclick = () => uploadSupabase(pending, !!shrunk);
}

async function uploadSupabase(pending, confirm) {
  const { fresh, startedAt } = pending;
  const shops = fresh.stores.map((s) => s.code);
  try {
    let res;
    if (pending.uploadId) {
      progressView('Застосовую…', null);
      res = await timed(commitStock(sb, pending.uploadId, shops, confirm), WRITE_TIMEOUT, 'застосування залишків');
    } else {
      progressView('Завантажую…', 0, `0 з ${fmt(fresh.items.size)}`);
      res = await uploadStock(sb, {
        fileName: pending.file, items: fresh.items, shops, confirm,
        onProgress: (frac, n) => progressView(frac < 1 ? 'Завантажую…' : 'Застосовую…', frac < 1 ? frac : null, `${fmt(n)} з ${fmt(fresh.items.size)}`),
      });
    }
    pending.uploadId = res.id;
    if (res.problem?.kind === 'confirm') { confirmSupabase(pending, res.problem); return; }
    if (res.problem?.kind === 'unknown') throw new StockFileError(`Невідомі склади: ЧО ${res.problem.codes.join(', ЧО ')}. Онови сторінку й спробуй ще раз.`);
    const r = res.report;
    const seconds = Math.round((Date.now() - startedAt) / 1000);
    const kept = r.kept?.length ? `; без товарів у файлі, лишились як були: ЧО ${r.kept.join(', ЧО ')}` : '';
    await homeView(`<p class="ok"><span class="dot ok"></span>Готово за ${seconds} с: магазинів ${fmt(r.stores)}, товарів ${fmt(r.items)}, змінено ${fmt(r.changed)}, видалено ${fmt(r.removed)}${esc(kept)}${pending.autoLinked ? `, складів привʼязано автоматично: ${pending.autoLinked}` : ''}.</p>`);
  } catch (e) { console.error(e); failView(e); }
}

// ---------- Запис (як NetworkStockRepository.upload) ----------

function toDoc(it) {
  return { q: it.q, name: it.name, code: it.code, article: it.article, updatedAt: serverTimestamp() };
}

async function upload(pending) {
  const { plan: p, fresh, known, startedAt } = pending;
  const total = p.changed.length + p.removed.length;
  try {
    progressView('Завантажую…', 0, `0 з ${fmt(total)}`);
    // Серверний час кінця попереднього завантаження — «змінені з минулого завантаження» для пакетного друку цінників.
    const previousEnd = total > 0
      ? (await timed(getDoc(doc(db, 'meta', 'stock')), READ_TIMEOUT, 'стан залишків').catch(() => null))?.get('updatedAt') ?? null
      : null;

    const sw = storesToWrite(fresh.stores, known);
    if (sw.length) {
      const b = writeBatch(db);
      for (const s of sw) b.set(doc(db, 'stores', s.code), { name: s.name.slice(0, 200), city: s.city.slice(0, 100) }, { merge: true });
      await timed(b.commit(), WRITE_TIMEOUT, 'запис складів');
    }

    const ops = [...p.changed.map((bc) => [bc, p.items.get(bc)]), ...p.removed.map((bc) => [bc, null])];
    let done = 0;
    for (let i = 0; i < ops.length; i += BATCH) {
      const b = writeBatch(db);
      for (const [bc, it] of ops.slice(i, i + BATCH)) {
        const ref = doc(db, 'stock', bc);
        if (it) b.set(ref, toDoc(it)); else b.delete(ref);
      }
      await timed(b.commit(), WRITE_TIMEOUT, `запис товарів, ${fmt(done)} з ${fmt(total)} уже записано`);
      done = Math.min(i + BATCH, ops.length);
      progressView('Завантажую…', done / ops.length, `${fmt(done)} з ${fmt(total)}`);
    }

    const storeCount = new Set([...p.items.values()].flatMap((it) => Object.keys(it.q))).size;
    const seconds = Math.round((Date.now() - startedAt) / 1000);
    if (total > 0) {
      const meta = { updatedAt: serverTimestamp(), updatedBy: me.name, items: p.items.size, stores: storeCount };
      if (previousEnd) meta.changedAfter = previousEnd;
      await timed(setDoc(doc(db, 'meta', 'stock'), meta), WRITE_TIMEOUT, 'підсумок завантаження');
      await timed(addDoc(collection(db, 'adminLog'), {
        by: me.uid, at: serverTimestamp(), action: 'stockImport',
        details: `магазинів ${storeCount} · товарів ${p.items.size} · змінено ${p.changed.length} · видалено ${p.removed.length} · ${seconds} с`,
      }), WRITE_TIMEOUT, 'журнал');
    }
    // Наступного разу порівнюємо з цим знімком — без ~22 000 читань.
    await rememberUpload(p.items);
    await homeView(`<p class="ok"><span class="dot ok"></span>Готово за ${seconds} с: змінено ${fmt(p.changed.length)}, видалено ${fmt(p.removed.length)}${pending.autoLinked ? `, складів привʼязано автоматично: ${pending.autoLinked}` : ''}.</p>`);
  } catch (e) { console.error(e); failView(e); }
}
