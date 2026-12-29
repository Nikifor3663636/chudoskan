import assert from "node:assert/strict";
import { test } from "node:test";
import { CASH_AND_CARRY, DEPARTMENTS } from "./departments.ts";
import { MAX_BODY, receive, withStoreCode } from "./receive.ts";

const KEY = "k".repeat(40);
const req = (text: string, authorization: string | null = `Bearer ${KEY}`, method = "POST") => ({ method, authorization, text: async () => text });
const ok = async () => ({ status: 200, body: '"created"' });

test("приймає і передає тіло в базу; BOM з 1С не заважає", async () => {
  let sent: unknown;
  const r = await receive(req('\uFEFF{"event_type":"order.upsert"}'), KEY, async (p) => { sent = p; return ok(); });
  assert.deepEqual(r, { status: 200, body: { ok: true, result: "created" } });
  assert.deepEqual(sent, { event_type: "order.upsert" });
});

test("без правильного ключа — 401, база не викликається", async () => {
  const rpc = async () => { throw new Error("rpc"); };
  for (const h of [null, "", "Bearer ", `Bearer ${KEY}x`, KEY]) assert.equal((await receive(req("{}", h), KEY, rpc)).status, 401);
  assert.equal((await receive(req("{}", "Bearer "), "", rpc)).status, 401, "ключ на сервері не задано");
  assert.equal((await receive(req("{}", "Bearer short"), "short", rpc)).status, 401, "закороткий ключ");
});

test("погане тіло — 400/413, не POST — 405", async () => {
  assert.equal((await receive(req("{"), KEY, ok)).status, 400);
  assert.equal((await receive(req("[]"), KEY, ok)).status, 400);
  assert.equal((await receive(req("x".repeat(MAX_BODY + 1)), KEY, ok)).status, 413);
  assert.equal((await receive(req("{}", `Bearer ${KEY}`, "GET"), KEY, ok)).status, 405);
});

test("помилка в даних — 400 з поясненням; збій бази — 503 без подробиць", async () => {
  const db = (code: string, message: string) => async () => ({ status: 400, body: JSON.stringify({ code, message }) });
  assert.deepEqual(await receive(req("{}"), KEY, db("P0002", "store 99 is unknown")), { status: 400, body: { ok: false, error: "store 99 is unknown" } });
  assert.equal((await receive(req("{}"), KEY, db("22023", "items"))).status, 400);
  for (const rpc of [db("57014", "secret"), async () => ({ status: 502, body: "<html>" }), async () => { throw new Error("net"); }]) {
    const r = await receive(req("{}"), KEY, rpc);
    assert.equal(r.status, 503);
    assert.doesNotMatch(JSON.stringify(r.body), /secret|html/);
  }
});

const upsert = (store_code: unknown) => ({ event_type: "order.upsert", order: { number: "1", store_code } });

test("код підрозділу 1С замінюється кодом ЧО", async () => {
  assert.equal(DEPARTMENTS.size, 47);
  assert.equal(new Set(DEPARTMENTS.values()).size, 47, "кожен магазин один раз");
  for (const [boc, store] of DEPARTMENTS) {
    assert.match(boc, /^BOC\d{6}$/);
    assert.match(store, /^\d{2}$/);
    assert.deepEqual(withStoreCode(upsert(boc)), upsert(store));
  }
  assert.deepEqual(withStoreCode(upsert("BOC000112")), upsert("25"));
  assert.deepEqual(withStoreCode(upsert("BOC000195")), upsert("84"));
  let sent: unknown;
  const r = await receive(req(JSON.stringify(upsert(" BOC000110 "))), KEY, async (p) => { sent = p; return ok(); });
  assert.equal(r.status, 200);
  assert.deepEqual(sent, upsert("22"));
});

test("двозначні й невідомі коди передаються в базу як є", () => {
  for (const code of ["09", "22", "85", 22, "BOC000018", "constructor", null]) {
    const p = upsert(code);
    assert.equal(withStoreCode(p), p);
  }
  for (const p of [{}, { order: null }, { order: [] }, { order: "x" }]) assert.equal(withStoreCode(p), p);
});

test("Кеш&Керрі відхиляється без звернення до бази", async () => {
  assert.deepEqual([...CASH_AND_CARRY].sort(), ["BOC000175", "BOC000176", "BOC000177"]);
  let calls = 0;
  for (const code of CASH_AND_CARRY) {
    assert.equal(DEPARTMENTS.has(code), false);
    const r = await receive(req(JSON.stringify(upsert(code))), KEY, async () => { calls++; return ok(); });
    assert.equal(r.status, 400);
  }
  assert.equal(calls, 0);
  const closed = { event_type: "order.closed", order: { store_code: "BOC000175" } };
  assert.equal(withStoreCode(closed), closed, "закриття не залежить від магазину");
});
