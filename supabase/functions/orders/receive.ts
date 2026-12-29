// Приймання замовлень з 1С — чиста логіка без Deno API (тест у Node: receive.test.ts).
import { CASH_AND_CARRY, DEPARTMENTS } from "./departments.ts";

/** Найбільше тіло запиту: 500 рядків замовлення вміщаються з запасом. */
export const MAX_BODY = 512 * 1024;
/** Коротший ключ не приймаємо: порожня чи випадкова змінна середовища не має відкрити доступ. */
export const MIN_KEY = 32;

export type Reply = { status: number; body: Record<string, unknown> };
/** Виклик store_order_receive: HTTP-статус PostgREST і тіло відповіді. */
export type Rpc = (payload: unknown) => Promise<{ status: number; body: string }>;

async function sha256(s: string): Promise<Uint8Array> {
  return new Uint8Array(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(s)));
}

/** Порівняння без витоку через час: однакова довжина хешів і без дострокового виходу. */
export async function keyOk(header: string | null, key: string): Promise<boolean> {
  if (key.length < MIN_KEY) return false;
  const given = /^Bearer (\S+)$/i.exec(header ?? "")?.[1] ?? "";
  const [a, b] = await Promise.all([sha256(given), sha256(key)]);
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a[i] ^ b[i];
  return diff === 0;
}

/** Помилки даних (їх виправляє 1С, повтор не допоможе) — 400; решта — 503, 1С надішле ще раз. */
export function dbError(text: string): Reply {
  let code = "", message = "";
  try {
    ({ code = "", message = "" } = JSON.parse(text));
  } catch { /* не JSON */ }
  if (/^(22|23)/.test(code) || code === "P0002") return { status: 400, body: { ok: false, error: message } };
  return { status: 503, body: { ok: false, error: "temporarily unavailable, retry" } };
}

/**
 * Код підрозділу 1С («BOC000110») замінюємо кодом ЧО («22»): за ним база знаходить магазин і залишки.
 * Інші коди, зокрема двозначні ЧО, передаємо як є. null — підрозділ Кеш&Керрі, його відхиляємо.
 */
export function withStoreCode(payload: Record<string, unknown>): Record<string, unknown> | null {
  const order = payload.order;
  if (typeof order !== "object" || order === null || Array.isArray(order)) return payload;
  const raw = (order as Record<string, unknown>).store_code;
  if (typeof raw !== "string") return payload;
  let from = 0, to = raw.length; // як btrim у базі: лише пробіли
  while (from < to && raw[from] === " ") from++;
  while (to > from && raw[to - 1] === " ") to--;
  const code = raw.slice(from, to);
  if (payload.event_type === "order.upsert" && CASH_AND_CARRY.has(code)) return null;
  const store = DEPARTMENTS.get(code);
  return store ? { ...payload, order: { ...order, store_code: store } } : payload;
}

export async function receive(req: { method: string; authorization: string | null; text: () => Promise<string> }, key: string, rpc: Rpc): Promise<Reply> {
  if (req.method !== "POST") return { status: 405, body: { ok: false, error: "POST only" } };
  if (!(await keyOk(req.authorization, key))) return { status: 401, body: { ok: false, error: "bad key" } };
  const text = await req.text();
  if (text.length > MAX_BODY) return { status: 413, body: { ok: false, error: "too big" } };
  let payload: unknown;
  try {
    payload = JSON.parse(text.replace(/^\uFEFF/, "")); // 1С часто пише BOM
  } catch {
    return { status: 400, body: { ok: false, error: "invalid JSON" } };
  }
  if (typeof payload !== "object" || payload === null || Array.isArray(payload)) {
    return { status: 400, body: { ok: false, error: "JSON object expected" } };
  }
  const body = withStoreCode(payload as Record<string, unknown>);
  if (!body) return { status: 400, body: { ok: false, error: "order.store_code: Cash & Carry departments are not stores" } };
  try {
    const r = await rpc(body);
    if (r.status < 200 || r.status > 299) return dbError(r.body);
    return { status: 200, body: { ok: true, result: JSON.parse(r.body) } };
  } catch {
    return { status: 503, body: { ok: false, error: "temporarily unavailable, retry" } };
  }
}
