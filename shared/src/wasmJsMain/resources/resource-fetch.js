// Шрифти й іконки застосунку (composeResources) — з перевіркою й повтором.
// Compose читає їх один раз через fetch().blob(): якщо в кеші телефона лежить порожній чи обірваний файл або
// Safari завис на читанні Blob — замість усіх літер лишалися квадратики, а іконок не було, і зміна мережі
// не допомагала (файл щоразу брався з того самого кешу). Тому: читаємо байти самі (arrayBuffer), перевіряємо,
// що файл цілий, інакше беремо його з мережі повз кеш, а зіпсовану копію з кешу прибираємо.

/** Скільки чекати на спробу, перш ніж паралельно почати наступну (повільна не скасовується — раптом встигне). */
const HEDGE_MS = 6000;
const ATTEMPTS = 3;
/** Позначка запиту повз кеш: service worker (sw.js, route) такі не чіпає. */
const RETRY_PARAM = "chudo-retry";
/**
 * Скільки ще пробувати після всіх швидких спроб. Мережа зникла на хвилину (LTE, Приватний вузол iCloud) —
 * раніше іконки лишались порожніми кружечками до перезапуску; тепер дозавантажуються, щойно мережа повернеться.
 */
const PATIENCE_MS = 5 * 60 * 1000;
const PAUSE_MS = 3000;
const MAX_PAUSE_MS = 15000;

function isResource(url) {
  try { return /\/composeResources\//.test(new URL(url).pathname); } catch (e) { return false; }
}

/** Чи цілий файл: шрифт — усі таблиці на місці, XML — від «<» до «>», PNG — підпис; HTML замість файлу — ні. */
function intact(url, buffer) {
  const size = buffer.byteLength;
  if (!size) return false;
  const path = new URL(url).pathname.toLowerCase();
  const view = new DataView(buffer);
  if (/\.(ttf|otf)$/.test(path)) {
    if (size < 12) return false;
    const magic = view.getUint32(0);
    if (magic !== 0x00010000 && magic !== 0x4f54544f && magic !== 0x74727565) return false;
    const tables = view.getUint16(4);
    if (!tables || 12 + tables * 16 > size) return false;
    for (let i = 0; i < tables; i++) {
      const at = 12 + i * 16;
      if (view.getUint32(at + 8) + view.getUint32(at + 12) > size) return false;
    }
    return true;
  }
  if (/\.png$/.test(path)) return size > 8 && view.getUint32(0) === 0x89504e47;
  if (/\.(xml|svg)$/.test(path)) {
    const text = new TextDecoder().decode(buffer).trim();
    return text[0] === "<" && text[text.length - 1] === ">" && !/^<!doctype html|^<html/i.test(text);
  }
  return true;
}

/** Відповідь з уже прочитаних байтів; [plainBlob] — blob() без сховища Blob Safari (Kotlin/JS кличе лише ці методи). */
function responseOf(buffer, plainBlob) {
  const response = new Response(buffer.slice(0), { status: 200 });
  if (plainBlob) {
    const blobOf = (b) => ({ size: b.byteLength, arrayBuffer: () => Promise.resolve(b.slice(0)), slice: (from, to) => blobOf(b.slice(from, to)) });
    response.blob = () => Promise.resolve(blobOf(buffer));
  }
  return response;
}

/**
 * Прочитати цілий файл. [load](адреса, init) — fetch; [forget](адреса) — прибрати зіпсовану копію з кешу.
 * Усі [ATTEMPTS] спроби не вдались — ще одне коло після паузи [later](мс) (вона ж закінчується, коли мережа
 * повернулась), поки не мине [patienceMs]; тоді помилка.
 */
function readIntact(url, load, forget, hedgeMs, patienceMs, later) {
  patienceMs = patienceMs || 0;
  later = later || ((ms) => new Promise((r) => setTimeout(r, ms)));
  const t0 = Date.now();
  let pause = PAUSE_MS;
  return new Promise((resolve, reject) => {
    let started = 0, failed = 0, done = false, timer;
    const attempt = () => {
      clearTimeout(timer);
      if (done || started >= ATTEMPTS) return;
      const n = started++;
      timer = setTimeout(attempt, hedgeMs);
      let target = url, init;
      if (n) {
        const u = new URL(url);
        u.searchParams.set(RETRY_PARAM, Date.now() + "-" + n);
        target = u.href;
        init = { cache: "reload", credentials: "same-origin" };
      }
      Promise.resolve().then(() => load(target, init)).then((r) => {
        if (!r.ok) throw new Error("HTTP " + r.status);
        return r.arrayBuffer();
      }).then((buffer) => {
        if (intact(url, buffer)) {
          if (done) return;
          done = true;
          clearTimeout(timer);
          resolve(buffer);
          return;
        }
        if (!n) forget(url);
        throw new Error("зіпсований файл");
      }).catch((e) => {
        failed++;
        if (done) return;
        // «Load failed» — збій мережі: startup-guard.js не вважає його падінням застосунку.
        if (failed >= ATTEMPTS) {
          clearTimeout(timer);
          if (Date.now() - t0 + pause <= patienceMs) {
            const wait = pause;
            pause = Math.min(pause * 2, MAX_PAUSE_MS);
            started = 0;
            failed = 0;
            later(wait).then(attempt);
            return;
          }
          done = true;
          reject(new TypeError("Load failed: " + url + " — " + (e && e.message)));
          return;
        }
        if (failed === started) { clearTimeout(timer); timer = setTimeout(attempt, 300 * failed); }
      });
    };
    attempt();
  });
}

if (typeof module === "object" && module.exports) {
  module.exports = { isResource, intact, responseOf, readIntact, RETRY_PARAM, ATTEMPTS, PATIENCE_MS };
}

if (typeof window === "object" && typeof document === "object") (function () {
  const load = window.fetch.bind(window);
  const forget = (url) => {
    if (!window.caches) return;
    caches.keys().then((names) => Promise.all(names.map((n) => caches.open(n).then((c) => c.delete(url))))).catch(() => {});
  };
  /** Пауза перед новим колом спроб: [ms] або доки мережа не повернеться (подія online), що раніше. */
  const untilOnline = (ms) => new Promise((resolve) => {
    const done = () => { clearTimeout(t); window.removeEventListener("online", done); resolve(); };
    const t = setTimeout(done, ms);
    window.addEventListener("online", done);
  });
  window.fetch = function (input, init) {
    const raw = typeof input === "string" ? input : input instanceof URL ? input.href : null;
    const url = raw && !init ? new URL(raw, location.href).href : null;
    if (!url || !isResource(url)) return load(input, init);
    return readIntact(url, load, forget, HEDGE_MS, PATIENCE_MS, untilOnline).then((buffer) => responseOf(buffer, window.chudoUseJs));
  };
})();
