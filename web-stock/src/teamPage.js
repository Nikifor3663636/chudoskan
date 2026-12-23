// Сторінка для керівництва (/team/): вхід тим самим номером і паролем, що й в адмінку,
// таблиця всіх співробітників за період, картка з журналом дій, експорт в Excel.
// Дані — team_report / team_log (міграція 20261208100000_team_report.sql), права вирішує сервер.

import { formatPhone, phoneDigits, shopLines } from './admin.js';
import { feedText } from './feed.js';
import { SUPABASE_KEY, SUPABASE_URL, TEAM_STORAGE_KEY, asError, signIn, signOutHere, supabaseClient } from './supabase.js';
import {
  ACTIVITY_DAYS, PERIODS, dateTime, deviceList, exportName, filterTeam, ipList, initials, isActive, jobKey, jobLabel, jobOptions, kyivDay, lastDevice, lastIp, lastVisitAt, logKind, logSheet,
  mergeLog, periodHeading, periodRange, setShopNames, shopOptions, shopSheet, shopSummary, shopText, shortTime, sortTeam, statusText, summarySheet, teamTotals, visitCount, visitList,
  visitSheet,
} from './team.js';
import { esc } from './ui.js';
import { workbookBytes } from './xlsxWrite.js';

const READ_TIMEOUT = 45_000;
const LOG_PAGE = 2000;
const LOG_MAX = 100_000;
const CARD_SHOW = 500;

const sb = supabaseClient(SUPABASE_URL, SUPABASE_KEY, { storageKey: TEAM_STORAGE_KEY });
const $ = sel => document.querySelector(sel);
const app = $('#app');
const fmt = n => new Intl.NumberFormat('uk-UA').format(n ?? 0);

const state = {
  access: 'none', me: null, period: 'today', custom: {}, range: null, customPending: false,
  view: 'people', rows: [], shop: '', job: '', query: '', sort: 'last', dir: 'desc', loading: false, error: null,
};

const SORT_CHOICES = [
  ['last', 'Остання активність'],
  ['login', 'Останній захід'],
  ['name', 'Співробітник'],
  ['shop', 'Магазин'],
  ['logins', 'Заходи'],
  ['actions', 'Дії'],
  ['devices', 'Пристрої'],
];

function pinChrome() {
  const top = document.querySelector('.top');
  const controls = document.querySelector('.controls');
  const root = document.documentElement;
  root.style.setProperty('--top-h', `${top?.offsetHeight ?? 58}px`);
  const stickFilters = window.matchMedia('(min-width: 701px)').matches;
  root.style.setProperty('--controls-h', stickFilters ? `${controls?.offsetHeight ?? 0}px` : '0px');
}

function showPeriodHeading() {
  const box = $('#period');
  if (!box) return;
  box.textContent = periodHeading(state.range, { customPending: state.customPending });
}

/** Ім’я і посада поруч; не вміщуються в рядок — посада переноситься нижче. */
function nameWithJob(row, tag = 'b', attrs = '') {
  return `<span class="name-job"><${tag}${attrs}>${esc(row.name || row.uid)}</${tag}><span class="job j-${jobKey(row)}">${esc(jobLabel(row))}</span></span>`;
}

const avatar = row => `<span class="avatar" aria-hidden="true">${esc(initials(row.name || row.uid))}</span>`;

function actionParts(row) {
  return [['скан', row.scans], ['пошук', row.searches], ['кошик', row.carts], ['друк', row.prints], ['адмінка', row.admin_actions]]
    .filter(([, n]) => Number(n) > 0).map(([label, n]) => `${label} ${fmt(n)}`).join(' · ');
}

function actionCount(row) {
  return Number(row.actions) + Number(row.admin_actions ?? 0);
}

function timed(promise, ms, what) {
  let t;
  return Promise.race([
    promise,
    new Promise((_, reject) => { t = setTimeout(() => reject(Object.assign(new Error(`Сервер не відповідає (${what}).`), { code: 'timeout' })), ms); }),
  ]).finally(() => clearTimeout(t));
}

function must(r) { if (r.error) throw asError(r.error); return r.data; }

function errorText(e) {
  const code = e?.code ?? '';
  const message = String(e?.message ?? e ?? '');
  if (code === 'invalid_credentials') return 'Невірний номер або пароль.';
  if (code === 'too_many' || code === 'over_request_rate_limit') return 'Забагато спроб. Спробуйте за кілька хвилин.';
  if (code === 'disabled') return 'Обліковий запис вимкнено.';
  if (code === 'PGRST202' || message.includes('team_report')) return 'На сервері ще немає звіту для керівництва (міграція team_report).';
  if (message.includes('Failed to fetch') || message.includes('NetworkError')) return 'Немає з’єднання з інтернетом.';
  return message || 'Помилка.';
}

// ---------- Вхід ----------

function loginView(message = '', phone = '') {
  app.innerHTML = `<main class="login card">
    <div class="brand"><span class="logo" aria-hidden="true">ЧО</span><div><b>Чудо Острів</b><small>Звіт для керівництва</small></div></div>
    <h1>Вхід</h1>
    <p class="muted">Номер і пароль — ті самі, що в застосунку й адмінці.</p>
    <form id="login" novalidate>
      <label for="phone">Телефон</label>
      <div class="phone"><span aria-hidden="true">+380</span>
        <input id="phone" type="tel" inputmode="numeric" autocomplete="username" placeholder="96 123 45 67" value="${esc(formatPhone(phone))}" required></div>
      <label for="password">Пароль</label>
      <input id="password" type="password" autocomplete="current-password" required>
      ${message ? `<p class="error" role="alert">${esc(message)}</p>` : ''}
      <button type="submit" class="primary" id="login-go">Увійти</button>
    </form>
  </main>`;
  const phoneInput = $('#phone');
  phoneInput.oninput = () => { phoneInput.value = formatPhone(phoneInput.value); };
  (phone ? $('#password') : phoneInput).focus();
  $('#login').onsubmit = async event => {
    event.preventDefault();
    const digits = phoneDigits(phoneInput.value);
    if (digits.length !== 9) { loginView('Введіть 9 цифр після +380.', digits); return; }
    $('#login-go').disabled = true;
    $('#login-go').textContent = 'Входжу…';
    try {
      await signIn(sb, `380${digits}@tel.chudoostriv.app`, $('#password').value);
    } catch (e) {
      loginView(errorText(e), digits);
    }
  };
}

function noAccessView() {
  app.innerHTML = `<main class="login card"><h1>Немає доступу</h1>
    <p>Звіт бачать адмін мережі й співробітники з позначкою «Керівництво». Керуючий і заступник — свій магазин,
      якщо в картці співробітника ввімкнено «Журнал дій свого магазину».</p>
    <button type="button" id="out">Вийти</button></main>`;
  $('#out').onclick = () => signOutHere(sb);
}

async function onSession(session) {
  if (!session) { state.me = null; loginView(); return; }
  app.innerHTML = '<main class="login card"><p class="muted">Перевіряю права…</p></main>';
  try {
    state.access = must(await timed(sb.rpc('team_access'), READ_TIMEOUT, 'права')) ?? 'none';
    if (state.access === 'none') { noAccessView(); return; }
    const uid = session.user?.app_metadata?.fb_uid || session.user?.id;
    const me = must(await timed(sb.from('users').select('name, shop_id').eq('uid', uid).maybeSingle(), READ_TIMEOUT, 'профіль')) ?? {};
    state.me = { name: me.name || 'Керівництво', shopId: me.shop_id };
    sb.rpc('note_team_view').then(() => {}, () => {});
    // Назви магазинів замість кодів; не вийшло — покажемо users.shop або код.
    const shops = await timed(sb.from('shops').select('id,address'), READ_TIMEOUT, 'магазини').then(must).catch(() => null);
    if (shops) setShopNames(shops.map(item => [String(item.id), shopLines(item.address)[0] || '']).filter(([, label]) => label));
    shellView();
    await load();
  } catch (e) {
    app.innerHTML = `<main class="login card"><p class="error" role="alert">${esc(errorText(e))}</p>
      <div class="row"><button type="button" id="again">Повторити</button><button type="button" id="out">Вийти</button></div></main>`;
    $('#again').onclick = () => onSession(session);
    $('#out').onclick = () => signOutHere(sb);
  }
}

sb.auth.onAuthStateChange((event, session) => {
  if (event === 'INITIAL_SESSION' || event === 'SIGNED_IN' || event === 'SIGNED_OUT') setTimeout(() => onSession(session), 0);
});

// ---------- Сторінка ----------

function shellView() {
  const today = kyivDay(new Date());
  app.innerHTML = `<header class="top">
      <div class="brand"><span class="logo" aria-hidden="true">ЧО</span><div><b>Співробітники</b>
        <small>${state.access === 'network' ? 'Уся мережа' : esc(shopText({ shop_id: state.me.shopId }))}</small></div></div>
      <div class="row account"><span class="muted who">${esc(state.me.name)}</span><button type="button" class="text" id="out">Вийти</button></div>
    </header>
    <section class="hero" aria-label="Підсумки">
      <h1 class="period" id="period"></h1>
      <div class="tiles" id="tiles"></div>
    </section>
      <section class="controls" aria-label="Період і відбір">
        <div class="bar"><div class="chips" role="group" aria-label="Період">${PERIODS.map(([key, label]) =>
          `<button type="button" data-period="${key}" aria-pressed="${state.period === key}">${label}</button>`).join('')}</div>
          <div class="filter-actions">
            <button type="button" class="tonal" id="refresh">Оновити</button>
            <button type="button" class="primary" id="export">Експорт в Excel</button>
          </div></div>
        <div class="custom" id="custom" ${state.period === 'custom' ? '' : 'hidden'}>
          <label>з <input type="date" id="from" max="${today}" value="${esc(state.custom.from ?? '')}"></label>
          <label>по <input type="date" id="to" max="${today}" value="${esc(state.custom.to ?? today)}"></label>
          <button type="button" class="tonal" id="apply">Показати</button>
          <p class="muted custom-hint" id="custom-hint">Оберіть дати «з» і «по». Звіт оновиться, коли обидві дати заповнені, або натисніть «Показати».</p>
          <p class="error custom-error" id="custom-error" hidden></p>
        </div>
        <div class="chips" role="group" aria-label="Звіт" ${state.access === 'network' ? '' : 'hidden'}>
          <button type="button" data-view="people" aria-pressed="${state.view === 'people'}">Співробітники</button>
          <button type="button" data-view="shops" aria-pressed="${state.view === 'shops'}">Магазини</button>
        </div>
        <div class="filters">
          <label class="field search-field"><span>Пошук</span>
            <input type="search" id="query" placeholder="Ім’я, магазин, IP або пристрій" aria-label="Пошук" maxlength="100" value="${esc(state.query)}"></label>
          <label class="field shop-field" ${state.access === 'network' ? '' : 'hidden'}><span>Магазин</span>
            <select id="shop" aria-label="Магазин"><option value="">Усі магазини</option></select></label>
          <label class="field job-field"><span>Посада</span>
            <select id="job" aria-label="Посада"><option value="">Усі посади</option></select></label>
          <label class="field sort-field"><span>Сортування</span>
            <select id="sort" aria-label="Сортування">${SORT_CHOICES.map(([key, label]) =>
              `<option value="${key}" ${state.sort === key ? 'selected' : ''}>${label}</option>`).join('')}</select></label>
        </div>
      </section>
    <main>
      <section class="card" id="table" aria-live="polite"><p class="muted">Завантаження…</p></section>
      <p class="muted note">Захід — вхід у застосунок, вебверсію чи адмінку або початок роботи після перерви понад 30 хвилин.
        Якщо за період заходів не було — показано останні відомі час, IP і телефон. Дії в застосунках зберігаються ${ACTIVITY_DAYS} днів. Час — київський.</p>
    </main>
    <div id="drawer"></div>`;
  $('#out').onclick = () => signOutHere(sb);
  app.querySelectorAll('[data-period]').forEach(button => button.onclick = () => {
    state.period = button.dataset.period;
    app.querySelectorAll('[data-period]').forEach(b => b.setAttribute('aria-pressed', String(b === button)));
    $('#custom').hidden = state.period !== 'custom';
    if (state.period === 'custom') {
      prefillCustomDates();
      applyCustom(false);
      $('#from').focus();
    } else {
      state.customPending = false;
      load();
    }
    pinChrome();
  });
  app.querySelectorAll('[data-view]').forEach(button => button.onclick = () => setView(button.dataset.view));
  const onCustomDate = () => applyCustom(false);
  $('#from').onchange = onCustomDate;
  $('#to').onchange = onCustomDate;
  $('#apply').onclick = () => applyCustom(true);
  $('#query').oninput = event => { state.query = event.target.value; renderTable(); };
  $('#shop').onchange = event => { state.shop = event.target.value; renderTable(); };
  $('#job').onchange = event => { state.job = event.target.value; renderTable(); };
  $('#sort').onchange = event => {
    state.sort = event.target.value;
    state.dir = state.sort === 'name' || state.sort === 'shop' ? 'asc' : 'desc';
    renderTable();
  };
  $('#refresh').onclick = () => load();
  $('#export').onclick = () => exportAll();
  window.addEventListener('resize', pinChrome);
  pinChrome();
}

function setView(view) {
  state.view = view;
  app.querySelectorAll('[data-view]').forEach(b => b.setAttribute('aria-pressed', String(b.dataset.view === view)));
  $('.sort-field').classList.toggle('off', view === 'shops');
  if (!state.loading) renderTable();
  pinChrome();
}

function prefillCustomDates() {
  const today = kyivDay(new Date());
  const appliedFrom = state.range ? kyivDay(state.range.from) : today;
  const appliedTo = state.range ? kyivDay(new Date(state.range.to.getTime() - 1)) : today;
  if (!$('#from').value) $('#from').value = state.custom.from || appliedFrom;
  if (!$('#to').value) $('#to').value = state.custom.to || appliedTo;
  state.custom = { from: $('#from').value, to: $('#to').value };
}

function setCustomError(message) {
  const box = $('#custom-error');
  if (!box) return;
  box.hidden = !message;
  box.textContent = message || '';
}

function applyCustom(force) {
  if (state.period !== 'custom') return;
  state.custom = { from: $('#from')?.value ?? '', to: $('#to')?.value ?? '' };
  const range = periodRange('custom', new Date(), state.custom);
  if (range.error) {
    state.customPending = true;
    setCustomError(force || (state.custom.from && state.custom.to) ? range.error : '');
    showPeriodHeading();
    return;
  }
  setCustomError('');
  load();
}

async function load() {
  const range = periodRange(state.period, new Date(), state.custom);
  if (range.error) {
    state.customPending = state.period === 'custom';
    setCustomError(range.error);
    showPeriodHeading();
    return;
  }
  state.range = range;
  state.customPending = false;
  state.loading = true;
  showPeriodHeading();
  $('#table').innerHTML = '<p class="muted">Завантаження…</p>';
  try {
    state.rows = must(await timed(sb.rpc('team_report', { p_from: range.from.toISOString(), p_to: range.to.toISOString() }),
      READ_TIMEOUT, 'зведення')) ?? [];
    state.error = null;
  } catch (e) {
    state.error = e;
  } finally {
    state.loading = false;
  }
  const shop = $('#shop');
  if (shop) {
    const shops = shopOptions(state.rows);
    if (state.shop && !shops.some(item => item.id === state.shop)) state.shop = '';
    shop.innerHTML = `<option value="">Усі магазини</option>${shops.map(item => `<option value="${esc(item.id)}" ${item.id === state.shop ? 'selected' : ''}>${esc(item.label)}</option>`).join('')}`;
  }
  const job = $('#job');
  if (job) {
    const jobs = jobOptions(state.rows);
    if (state.job && !jobs.some(item => item.id === state.job)) state.job = '';
    job.innerHTML = `<option value="">Усі посади</option>${jobs.map(item => `<option value="${item.id}" ${item.id === state.job ? 'selected' : ''}>${esc(item.label)} (${fmt(item.count)})</option>`).join('')}`;
  }
  renderTable();
  pinChrome();
}

const visibleRows = () => sortTeam(filterTeam(state.rows, state), state.sort, state.dir);

function renderTable() {
  const box = $('#table');
  if (!box) return;
  const sort = $('#sort');
  if (sort && sort.value !== state.sort) sort.value = state.sort;
  if (state.error) {
    box.innerHTML = `<p class="error" role="alert">${esc(errorText(state.error))}</p><button type="button" id="retry">Повторити</button>`;
    $('#retry').onclick = () => load();
    $('#tiles').innerHTML = '';
    return;
  }
  const rows = visibleRows();
  const totals = teamTotals(rows);
  $('#tiles').innerHTML = [
    [`${fmt(totals.active)} / ${fmt(totals.people)}`, 'працювали / усього'],
    [fmt(totals.logins), 'заходів'],
    [fmt(totals.actions), 'дій'],
    [fmt(totals.devices), 'пристроїв'],
    [fmt(totals.ips), 'IP-адрес'],
  ].map(([value, label], i) => `<div class="tile"><b>${value}</b><span>${label}</span>${i ? '' : `<div class="meter"><i style="width:${totals.people ? Math.round(totals.active / totals.people * 100) : 0}%"></i></div>`}</div>`).join('');
  if (state.view === 'shops') { renderShops(box, rows); return; }
  const now = new Date();
  const head = (key, label, cls = '') => {
    const sorted = state.sort === key;
    const sortState = sorted ? (state.dir === 'asc' ? 'ascending' : 'descending') : 'none';
    return `<th scope="col" class="${cls}" aria-sort="${sortState}"><button type="button" data-sort="${key}">${label}${sorted ? (state.dir === 'asc' ? ' ↑' : ' ↓') : ''}</button></th>`;
  };
  const status = row => (statusText(row) ? `<span class="state">${esc(statusText(row))}</span>` : '');
  box.innerHTML = rows.length ? `<div class="table-wrap staff-table" tabindex="0" role="region" aria-label="Співробітники"><table class="staff">
    <colgroup>
      <col class="c-name"><col class="c-shop"><col class="c-visit"><col class="c-ip"><col class="c-phone">
      <col class="c-logins"><col class="c-actions"><col class="c-devices"><col class="c-last">
    </colgroup>
    <thead><tr>
      ${head('name', 'Співробітник')}${head('shop', 'Магазин')}${head('login', 'Останній захід')}
      <th scope="col">IP</th><th scope="col">Телефон</th>
      ${head('logins', 'Заходи')}${head('actions', 'Дій', 'num')}${head('devices', 'Пристроїв / IP', 'num')}${head('last', 'Остання активність')}
    </tr></thead>
    <tbody>${rows.map((row, i) => {
      const devices = deviceList(row);
      const ips = ipList(row);
      const parts = actionParts(row);
      return `<tr data-row="${i}" class="${isActive(row) ? '' : 'idle'}" tabindex="0">
        <td><div class="who-cell">${avatar(row)}<span class="two">${nameWithJob(row)}${status(row)}</span></div></td>
        <td class="shop">${esc(shopText(row))}</td>
        <td class="mono" title="${esc(dateTime(lastVisitAt(row)))}">${esc(shortTime(lastVisitAt(row), now) || '—')}</td>
        <td class="mono">${esc(lastIp(row) || '—')}</td>
        <td class="device">${esc(lastDevice(row) || '—')}</td>
        <td class="num">${fmt(visitCount(row))}</td>
        <td class="num"><span class="two"><b>${fmt(actionCount(row))}</b><small>${esc(parts)}</small></span></td>
        <td class="num" title="${esc([...devices, ...ips].join('\n'))}">${fmt(devices.length)} / ${fmt(ips.length)}</td>
        <td class="mono" title="${esc(dateTime(row.last_at))}">${esc(shortTime(row.last_at, now) || '—')}</td>
      </tr>`;
    }).join('')}</tbody></table></div>
    <div class="people">${rows.map((row, i) => {
      const devices = deviceList(row);
      const ips = ipList(row);
      const parts = actionParts(row);
      return `<article class="person-card ${isActive(row) ? '' : 'idle'}" data-row="${i}" tabindex="0" role="button">
        <div class="person-card-head">${avatar(row)}<span class="two">${nameWithJob(row)}${status(row)}<span class="shop">${esc(shopText(row))}</span></span></div>
        <dl class="person-facts">
          <div><dt>Останній захід</dt><dd class="mono">${esc(shortTime(lastVisitAt(row), now) || '—')}</dd></div>
          <div><dt>Остання активність</dt><dd class="mono">${esc(shortTime(row.last_at, now) || '—')}</dd></div>
          <div class="wide"><dt>IP</dt><dd class="mono">${esc(lastIp(row) || '—')}</dd></div>
          <div class="wide"><dt>Телефон</dt><dd>${esc(lastDevice(row) || '—')}</dd></div>
          <div><dt>Заходи</dt><dd>${fmt(visitCount(row))}</dd></div>
          <div class="wide"><dt>Дії</dt><dd>${fmt(actionCount(row))}${parts ? ` · ${esc(parts)}` : ''}</dd></div>
          <div><dt>Пристроїв / IP</dt><dd>${fmt(devices.length)} / ${fmt(ips.length)}</dd></div>
        </dl>
      </article>`;
    }).join('')}</div>`
    : `<p class="muted">${state.rows.length ? 'За цим відбором нікого.' : 'Немає співробітників.'}</p>`;
  box.querySelectorAll('[data-sort]').forEach(button => button.onclick = event => {
    event.stopPropagation();
    const key = button.dataset.sort;
    if (state.sort === key) state.dir = state.dir === 'asc' ? 'desc' : 'asc';
    else { state.sort = key; state.dir = key === 'name' || key === 'shop' ? 'asc' : 'desc'; }
    renderTable();
  });
  box.querySelectorAll('[data-row]').forEach(el => {
    const open = () => openPerson(rows[Number(el.dataset.row)]);
    el.onclick = open;
    el.onkeydown = event => { if (event.key === 'Enter' || event.key === ' ') { event.preventDefault(); open(); } };
  });
}

// ---------- Магазини: скільки людей у кожному ----------

function renderShops(box, people) {
  const shops = shopSummary(people);
  if (!shops.length) { box.innerHTML = `<p class="muted">${state.rows.length ? 'За цим відбором нікого.' : 'Немає співробітників.'}</p>`; return; }
  const totals = teamTotals(people);
  const cells = item => `<td class="num"><b>${fmt(item.people)}</b></td><td class="num">${fmt(item.active)}</td>
    <td class="num extra">${fmt(item.logins)}</td><td class="num extra">${fmt(item.actions)}</td>`;
  box.innerHTML = `<table class="staff shops">
    <thead><tr><th scope="col">Магазин</th><th scope="col" class="num">Людей</th><th scope="col" class="num">Працювали</th>
      <th scope="col" class="num extra">Заходів</th><th scope="col" class="num extra">Дій</th></tr></thead>
    <tbody><tr class="total"><td><b>Магазинів: ${fmt(shops.filter(item => item.id).length)}</b></td>${cells(totals)}</tr>
    ${shops.map(item => `<tr ${item.id ? `data-shop="${esc(item.id)}" tabindex="0" title="Показати співробітників"` : 'class="total"'}>
      <td class="shop"><span class="two"><b>${esc(item.label)}</b><small>${esc(item.jobs)}</small></span></td>${cells(item)}</tr>`).join('')}</tbody></table>`;
  box.querySelectorAll('[data-shop]').forEach(el => {
    const open = () => { state.shop = el.dataset.shop; $('#shop').value = state.shop; setView('people'); };
    el.onclick = open;
    el.onkeydown = event => { if (event.key === 'Enter' || event.key === ' ') { event.preventDefault(); open(); } };
  });
}

// ---------- Журнал: сторінками від нових до старих ----------

async function loadLog(uid, onProgress = () => {}) {
  const range = state.range;
  let rows = [];
  let before = null;
  while (rows.length < LOG_MAX) {
    const page = must(await timed(sb.rpc('team_log', {
      p_from: range.from.toISOString(), p_to: range.to.toISOString(), p_uid: uid ?? null, p_before: before, p_limit: LOG_PAGE,
    }), READ_TIMEOUT * 2, 'журнал дій')) ?? [];
    const merged = mergeLog(rows, page);
    const added = merged.length - rows.length;
    rows = merged;
    onProgress(rows.length);
    if (page.length < LOG_PAGE || !added) break;
    before = page[page.length - 1].at;
  }
  return rows;
}

function download(bytes, name) {
  const blob = new Blob([bytes], { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' });
  const link = document.createElement('a');
  link.href = URL.createObjectURL(blob);
  link.download = name;
  document.body.append(link);
  link.click();
  link.remove();
  setTimeout(() => URL.revokeObjectURL(link.href), 10_000);
}

async function exportAll() {
  if (!state.range || state.loading) return;
  if (state.view === 'shops') { download(workbookBytes([shopSheet(visibleRows())]), exportName('Магазини', state.range)); return; }
  const button = $('#export');
  button.disabled = true;
  try {
    const rows = visibleRows();
    const uids = new Set(rows.map(row => row.uid));
    button.textContent = 'Збираю дії…';
    // Один співробітник у відборі — лише його журнал; інакше — увесь видимий журнал, відібраний за людьми з таблиці.
    const log = (await loadLog(uids.size === 1 ? [...uids][0] : null, n => { button.textContent = `Збираю дії… ${fmt(n)}`; }))
      .filter(row => uids.has(row.uid));
    download(workbookBytes([summarySheet(rows), shopSheet(rows), visitSheet(rows), logSheet(log)]), exportName('Співробітники', state.range));
  } catch (e) {
    alertBox(errorText(e));
  } finally {
    button.disabled = false;
    button.textContent = 'Експорт в Excel';
  }
}

function alertBox(text) {
  const box = $('#period');
  if (box) box.innerHTML = `<span class="error" role="alert">${esc(text)}</span>`;
}

function visitRows(row) {
  return visitList(row).map(item => `<tr><td class="mono">${esc(dateTime(item.at))}</td><td class="mono">${esc(item.ip || '—')}</td><td class="device">${esc(item.device || '—')}</td></tr>`).join('');
}

function visitStack(row) {
  return visitList(row).map(item => `<article class="stack-row">
    <b>${esc(dateTime(item.at))}</b>
    <span class="mono">${esc(item.ip || '—')}</span>
    <span>${esc(item.device || '—')}</span>
  </article>`).join('');
}

function logRows(log) {
  return log.slice(0, CARD_SHOW).map(item => `<tr>
      <td class="mono">${esc(dateTime(item.at, true))}</td>
      <td><span class="two"><span>${esc(feedText(item))}</span><small>${esc(logKind(item))}</small></span></td>
      <td><span class="two"><span>${esc(item.device || '—')}</span><small class="mono">${esc(item.ip || '')}</small></span></td>
    </tr>`).join('');
}

function logStack(log) {
  return log.slice(0, CARD_SHOW).map(item => `<article class="stack-row">
    <b>${esc(dateTime(item.at, true))}</b>
    <span>${esc(feedText(item))}</span>
    <span class="muted">${esc(logKind(item))}</span>
    <span>${esc(item.device || '—')}</span>
    <span class="mono">${esc(item.ip || '—')}</span>
  </article>`).join('');
}

// ---------- Картка співробітника ----------

async function openPerson(row) {
  const drawer = $('#drawer');
  const close = () => { drawer.innerHTML = ''; document.removeEventListener('keydown', onKey); };
  const onKey = event => { if (event.key === 'Escape') close(); };
  document.addEventListener('keydown', onKey);
  const devices = deviceList(row);
  const ips = ipList(row);
  const visits = visitList(row);
  drawer.innerHTML = `<div class="scrim" id="scrim"></div>
    <aside class="panel" role="dialog" aria-modal="true" aria-labelledby="person-title">
      <header class="person-stick">${avatar(row)}<div class="two">${nameWithJob(row, 'h2', ' id="person-title"')}
        <small>${esc([shopText(row), statusText(row)].filter(Boolean).join(' · '))} · ${esc(state.range.label)}</small></div>
        <button type="button" id="close" aria-label="Закрити">Закрити</button></header>
      ${jobKey(row) === 'none' ? '<p class="job-hint">Посаду ще ніхто не поставив. Адміністратор може вибрати її в картці співробітника в <a href="../stock/">адмінці</a>.</p>' : ''}
      <dl class="facts">
        <dt>Останній захід</dt><dd>${esc(dateTime(lastVisitAt(row)) || '—')}</dd>
        <dt>Останній IP</dt><dd class="mono">${esc(lastIp(row) || '—')}</dd>
        <dt>Телефон</dt><dd>${esc(lastDevice(row) || '—')}</dd>
        <dt>Заходів</dt><dd>${fmt(visitCount(row))}</dd>
        <dt>Пристрої за період</dt><dd>${devices.length ? devices.map(esc).join('<br>') : '—'}</dd>
        <dt>IP за період</dt><dd class="mono">${ips.length ? ips.map(esc).join('<br>') : '—'}</dd>
      </dl>
      <nav class="person-jumps" aria-label="Розділи картки">
        <a href="#person-visits">Заходи</a>
        <a href="#person-log-title">Журнал дій</a>
        <button type="button" class="tonal" id="person-export" disabled>Excel</button>
      </nav>
      <h3 id="person-visits">Заходи</h3>
      ${visits.length ? `<table class="log visit-table"><colgroup><col class="c-visit-at"><col class="c-visit-ip"><col class="c-visit-device"></colgroup><thead><tr><th scope="col">Час</th><th scope="col">IP</th><th scope="col">Телефон</th></tr></thead>
        <tbody>${visitRows(row)}</tbody></table>
        <div class="stack visit-stack">${visitStack(row)}</div>`
        : '<p class="muted">За період заходів немає.</p>'}
      <h3 id="person-log-title">Журнал дій</h3>
      <div id="person-log"><p class="muted">Завантаження…</p></div>
    </aside>`;
  $('#scrim').onclick = close;
  $('#close').onclick = close;
  $('#close').focus();
  const stick = drawer.querySelector('.person-stick');
  if (stick) document.documentElement.style.setProperty('--person-stick-h', `${stick.offsetHeight + 8}px`);
  let log = [];
  try {
    log = await loadLog(row.uid);
  } catch (e) {
    if ($('#person-log')) $('#person-log').innerHTML = `<p class="error" role="alert">${esc(errorText(e))}</p>`;
    return;
  }
  const box = $('#person-log');
  if (!box) return;
  box.innerHTML = log.length ? `<table class="log log-table"><thead><tr><th scope="col">Час</th><th scope="col">Дія</th><th scope="col">Пристрій · IP</th></tr></thead>
    <tbody>${logRows(log)}</tbody></table>
    <div class="stack log-stack">${logStack(log)}</div>
    ${log.length > CARD_SHOW ? `<p class="muted">Показано ${fmt(CARD_SHOW)} з ${fmt(log.length)} — усі в Excel.</p>` : ''}`
    : '<p class="muted">За період дій немає.</p>';
  const button = $('#person-export');
  button.disabled = false;
  button.onclick = () => download(workbookBytes([summarySheet([row]), visitSheet([row]), logSheet(log)]), exportName(row.name || 'Співробітник', state.range));
}
