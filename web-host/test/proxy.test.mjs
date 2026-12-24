// node --test web-host/test — посередник на Pages: свій сайт пускає, чужий хост і чужий Origin — 403, cookie не віддає.
import { test } from "node:test";
import assert from "node:assert/strict";

const calls = [];
globalThis.fetch = async (u, init) => { calls.push([u, init.method]); return new Response("ok", { status: 200, headers: { "set-cookie": "x" } }); };
const { onRequest } = await import("../functions/proxy/[[path]].js");
const base = "https://chudoskan.pages.dev";

test("graphql зі своєї сторінки", async () => {
  const r = await onRequest({ request: new Request(base + "/proxy/chudo-ostriv.com.ua/graphql?q=1", { method: "POST", headers: { Origin: base }, body: "{}" }) });
  assert.equal(r.status, 200);
  assert.equal(r.headers.get("set-cookie"), null);
  assert.deepEqual(calls.at(-1), ["https://chudo-ostriv.com.ua/graphql?q=1", "POST"]);
});

test("той самий сайт без Origin", async () => {
  const r = await onRequest({ request: new Request(base + "/proxy/chudo-ostriv.com.ua/ua/search_page/?q=lego", { headers: { "Sec-Fetch-Site": "same-origin" } }) });
  assert.equal(r.status, 200);
});

test("чужий хост і чужий Origin — 403", async () => {
  assert.equal((await onRequest({ request: new Request(base + "/proxy/evil.com/x", { headers: { Origin: base } }) })).status, 403);
  assert.equal((await onRequest({ request: new Request(base + "/proxy/chudo-ostriv.com.ua/graphql", { method: "POST", headers: { Origin: "https://evil.com" }, body: "{}" }) })).status, 403);
});

test("головна сайту для меню каталогу — так, інші сторінки — 403", async () => {
  const ok = await onRequest({ request: new Request(base + "/proxy/chudo-ostriv.com.ua/ua/", { headers: { Origin: base } }) });
  assert.equal(ok.status, 200);
  assert.deepEqual(calls.at(-1), ["https://chudo-ostriv.com.ua/ua/", "GET"]);
  assert.equal((await onRequest({ request: new Request(base + "/proxy/chudo-ostriv.com.ua/ua/checkout/", { headers: { Origin: base } }) })).status, 403);
  assert.equal((await onRequest({ request: new Request(base + "/proxy/chudo-ostriv.com.ua/ua/?x=1", { headers: { Origin: base } }) })).status, 403);
});

test("сторінки брендів з акційними мітками — лише вони", async () => {
  const get = async (path) => (await onRequest({ request: new Request(base + "/proxy/chudo-ostriv.com.ua" + path, { headers: { Origin: base } }) })).status;
  for (const b of ["lukky", "trefl", "carioca"]) {
    assert.equal(await get(`/ua/brands/${b}`), 200);
    assert.equal(await get(`/ua/brands/${b}?p=2`), 200);
  }
  assert.deepEqual(calls.at(-1), ["https://chudo-ostriv.com.ua/ua/brands/carioca?p=2", "GET"]);
  assert.equal(await get("/ua/brands/lego"), 403);
  assert.equal(await get("/ua/brands/lukky?p=3"), 403);
  assert.equal(await get("/ua/brands/lukky/x"), 403);
});
