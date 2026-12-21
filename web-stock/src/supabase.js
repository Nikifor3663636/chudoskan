// Supabase для вебадмінки: вхід — Supabase Auth, дані — Postgres (RLS).
// Акаунт, що ще живе лише у Firebase, переноситься непомітно (функція auth-migrate) — див. signIn.
import { createClient } from '@supabase/supabase-js';

// Публічні: URL проєкту й publishable key (доступ вирішують RLS-політики, supabase/migrations).
export const SUPABASE_URL = 'https://wbboztsxzuxfocdqjyzk.supabase.co';
export const SUPABASE_KEY = 'sb_publishable_pXZn08SVg5og-I9_PuX5LA_qdTmydyk';

/** supabase | firestore — з config.js (window.CHUDO_BACKEND); за замовчуванням supabase (відкат — 'firestore'). */
export function backend() {
  const b = globalThis.window?.CHUDO_BACKEND;
  return b === 'firestore' ? 'firestore' : 'supabase';
}

/**
 * Supabase приймає Firebase ID token лише з claim role = "authenticated".
 * Якщо його ще немає — ensure-role ставить, і токен оновлюється.
 */
export async function ensureRole(user, url = SUPABASE_URL) {
  const t = await user.getIdTokenResult();
  if (t.claims.role === 'authenticated') return false;
  const r = await fetch(`${url}/functions/v1/ensure-role`, {
    method: 'POST',
    headers: { authorization: `Bearer ${t.token}` },
  });
  if (!r.ok) throw Object.assign(new Error(`ensure-role ${r.status}`), { code: 'ensure-role' });
  await user.getIdToken(true);
  return true;
}

/**
 * Клієнт із власним входом Supabase Auth (сесія — у localStorage браузера).
 * /stock/ і /team/ — на одному домені: без окремого storageKey вхід одного акаунта витісняв би іншого.
 */
export function supabaseClient(url = SUPABASE_URL, key = SUPABASE_KEY, { storageKey } = {}) {
  return createClient(url, key, storageKey ? { auth: { storageKey } } : undefined);
}
/** Вхід у звіт для керівництва (/team/) — окремо від адмінки. */
export const TEAM_STORAGE_KEY = 'chudo-team-auth';
/** Вийти лише тут: інші сторінки й пристрої цього акаунта лишаються у вході. */
export const signOutHere = client => client.auth.signOut({ scope: 'local' });

/** uid співробітника в базі: перенесений із Firebase — його старий uid (app_metadata.fb_uid), новий — id Supabase. */
export function staffUid(user) {
  const fb = user?.app_metadata?.fb_uid;
  return typeof fb === 'string' && fb !== '' ? fb : user?.id ?? null;
}

/** Відповідь auth-migrate: null — перенесено, повторюємо вхід; інакше — код помилки входу. */
export function migrateFailure(status) {
  if (status >= 200 && status < 300) return null;
  if (status === 429) return 'too_many';
  if (status === 403) return 'disabled';
  return 'invalid_credentials';
}

/**
 * Вхід паролем: спершу Supabase; не вийшло (невірні дані) — auth-migrate перевіряє пароль у Firebase
 * і створює користувача Supabase з тим самим паролем, потім вхід повторюється.
 * Помилка — Error з code: invalid_credentials | too_many | disabled | …
 */
export async function signIn(client, email, password, { url = SUPABASE_URL, key = SUPABASE_KEY, fetchImpl = fetch } = {}) {
  const first = await client.auth.signInWithPassword({ email, password });
  if (!first.error) return first.data;
  if (first.error.code !== 'invalid_credentials') throw Object.assign(new Error(first.error.message), { code: first.error.code ?? 'auth' });
  const r = await fetchImpl(`${url}/functions/v1/auth-migrate`, {
    method: 'POST',
    headers: { apikey: key, authorization: `Bearer ${key}`, 'content-type': 'application/json' },
    body: JSON.stringify({ email, password }),
  });
  const failure = migrateFailure(r.status);
  if (failure) throw Object.assign(new Error(failure), { code: failure });
  const again = await client.auth.signInWithPassword({ email, password });
  if (again.error) throw Object.assign(new Error(again.error.message), { code: again.error.code ?? 'auth' });
  return again.data;
}

/** Помилка PostgREST ({message, code, details}) → Error з тими самими полями. */
export function asError(e) { return e instanceof Error ? e : Object.assign(new Error(e?.message ?? String(e)), e); }

/** Пачки рядків для stock_upload_chunk. */
export const CHUNK = 2000;

export function chunkRows(items, size = CHUNK) {
  const rows = [...items].map(([barcode, it]) => ({ barcode, name: it.name, code: it.code, article: it.article, q: it.q }));
  const out = [];
  for (let i = 0; i < rows.length; i += size) out.push(rows.slice(i, i + size));
  return out;
}

/** Помилка commit: що від нас хоче сервер. */
export function commitProblem(error) {
  const m = error?.message ?? '';
  if (m.includes('confirm_required')) {
    const [file, prev] = String(error.details ?? '').split(',').map(Number);
    return { kind: 'confirm', file, prev };
  }
  if (m.includes('unknown_stores')) return { kind: 'unknown', codes: String(error.details ?? '').split(',').filter(Boolean) };
  return null;
}

/**
 * begin → chunk × N (з прогресом) → commit. Повертає звіт commit або {needConfirm} / {unknown}.
 * sb.rpc повертає {data, error}; помилки PostgREST кидаємо далі.
 */
export async function uploadStock(sb, { fileName, items, shops, confirm = false, onProgress = () => {} }) {
  const begin = await sb.rpc('stock_upload_begin', { p_file_name: fileName, p_source: 'web' });
  if (begin.error) throw asError(begin.error);
  const id = begin.data;
  const chunks = chunkRows(items);
  let sent = 0;
  try {
    for (const rows of chunks) {
      const r = await sb.rpc('stock_upload_chunk', { p_id: id, p_rows: rows });
      if (r.error) throw asError(r.error);
      sent += rows.length;
      onProgress(sent / Math.max(1, items.size), sent);
    }
  } catch (e) {
    await sb.rpc('stock_upload_abort', { p_id: id }).catch(() => {});
    throw e;
  }
  return commitStock(sb, id, shops, confirm);
}

/**
 * commit. Якщо сервер просить підтвердження чи прив'язку складів — сеанс лишається відкритим
 * (staging не чіпається), і commitStock(…, true) можна викликати знову без повторної відправки.
 */
export async function commitStock(sb, id, shops, confirm = false) {
  const c = await sb.rpc('stock_upload_commit', { p_id: id, p_shops: shops, p_confirm: confirm });
  if (c.error) {
    const p = commitProblem(c.error);
    if (p) return { id, problem: p };
    await sb.rpc('stock_upload_abort', { p_id: id }).catch(() => {});
    throw asError(c.error);
  }
  return { id, report: c.data };
}

export const abortStock = (sb, id) => sb.rpc('stock_upload_abort', { p_id: id });
