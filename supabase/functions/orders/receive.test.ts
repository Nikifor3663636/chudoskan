import assert from "node:assert/strict";
import { test } from "node:test";
import { MAX_BODY, receive } from "./receive.ts";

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
