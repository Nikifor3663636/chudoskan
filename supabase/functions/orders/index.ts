// orders: 1С надсилає інтернет-замовлення для збирання в магазині.
// POST /functions/v1/orders, Authorization: Bearer <ORDERS_KEY>, тіло — order.upsert / order.closed (docs/ORDER-TERMINAL.md).
// Відповідь: 200 {"ok":true,"result":"created|updated|closed|stale|unknown"}; 400 — помилка в даних; 401 — ключ; 5xx — надіслати ще раз.
import { receive } from "./receive.ts";

const URL_ = Deno.env.get("SUPABASE_URL") ?? "";
const SERVICE_KEY = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
const ORDERS_KEY = Deno.env.get("ORDERS_KEY") ?? "";

Deno.serve(async (req) => {
  const r = await receive(
    { method: req.method, authorization: req.headers.get("authorization"), text: () => req.text() },
    ORDERS_KEY,
    async (payload) => {
      const res = await fetch(`${URL_}/rest/v1/rpc/store_order_receive`, {
        method: "POST",
        headers: { apikey: SERVICE_KEY, authorization: `Bearer ${SERVICE_KEY}`, "content-type": "application/json" },
        body: JSON.stringify({ p: payload }),
        signal: AbortSignal.timeout(15000),
      });
      return { status: res.status, body: await res.text() };
    },
  );
  if (r.status >= 500) console.error("orders", r.status);
  return new Response(JSON.stringify(r.body), { status: r.status, headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" } });
});
