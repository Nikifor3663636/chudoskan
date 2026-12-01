// auth-migrate: непомітне перенесення акаунта з Firebase Auth у Supabase Auth.
//
// Співробітник: POST {email, password} (без токена). Застосунок викликає це, коли вхід у Supabase
// не вдався: пароль перевіряє сам Firebase (signInWithPassword), і якщо він правильний —
// створюється користувач Supabase з тим самим паролем і app_metadata.fb_uid = uid Firebase
// (база бачить того самого співробітника, див. міграцію supabase_auth). Відповідь {ok: true} —
// застосунок повторює вхід у Supabase. Уже перенесений акаунт повторно не переноситься.
//
// Реєстрація: POST {check: email} → {exists} — номер є у Firebase (сервісний акаунт, accounts:lookup).
//
// Комп'ютер «ЧудоСкан Друк»: POST {} з Authorization: Bearer <Firebase ID token анонімного входу>.
// Відповідь {email, password} — постійний логін ПК у Supabase (зберігається на ПК).
// Новий ПК (без Firebase): POST {pc: "new"} → {email, password} — власний логін, прав немає до підключення кодом.
//
// Секрети: FIREBASE_WEB_API_KEY (публічний ключ Web API Firebase), SUPABASE_SERVICE_ROLE_KEY (є завжди).
import { createRemoteJWKSet, jwtVerify } from "npm:jose@6.2.17";
import { identity, PROJECT } from "../_shared/google.ts";
import { checkRequest, firebaseError, pcEmail, pcPassword, staffAction, staffRequest } from "./migrate.ts";

const JWKS = createRemoteJWKSet(
  new URL("https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com"),
);
const CORS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, content-type, apikey, x-client-info",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};
const SUPABASE_URL = Deno.env.get("SUPABASE_URL") ?? "";
const SERVICE_KEY = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
const FIREBASE_KEY = Deno.env.get("FIREBASE_WEB_API_KEY") ?? "";

function json(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...CORS, "content-type": "application/json", "cache-control": "no-store" },
  });
}

const admin = { apikey: SERVICE_KEY, authorization: `Bearer ${SERVICE_KEY}`, "content-type": "application/json" };

async function rpc<T>(fn: string, args: Record<string, unknown>): Promise<T> {
  const r = await fetch(`${SUPABASE_URL}/rest/v1/rpc/${fn}`, { method: "POST", headers: admin, body: JSON.stringify(args) });
  if (!r.ok) throw new Error(`rpc ${fn} ${r.status}`);
  const text = await r.text();
  return (text ? JSON.parse(text) : null) as T;
}

async function authAdmin(method: string, path: string, body?: unknown) {
  const r = await fetch(`${SUPABASE_URL}/auth/v1/admin/users${path}`, {
    method, headers: admin, body: body === undefined ? undefined : JSON.stringify(body),
  });
  if (!r.ok) throw new Error(`auth admin ${method} ${r.status}`);
  return r.json();
}

/** Створити або оновити користувача Supabase цього uid Firebase і записати зв'язок. */
async function upsertUser(fbUid: string, email: string, password: string, kind: "staff" | "pc", existingId: string | null) {
  let id = existingId;
  if (id) {
    await authAdmin("PUT", `/${id}`, { password, app_metadata: { fb_uid: fbUid } });
  } else {
    const u = await authAdmin("POST", "", { email, password, email_confirm: true, app_metadata: { fb_uid: fbUid } });
    id = u.id as string;
  }
  await rpc("auth_link_save", { p_fb_uid: fbUid, p_user: id, p_kind: kind });
}

async function existingUser(email: string): Promise<{ id: string; fbUid: string | null } | null> {
  const id = await rpc<string | null>("auth_user_by_email", { p_email: email });
  if (!id) return null;
  const u = await authAdmin("GET", `/${id}`);
  const fb = u?.app_metadata?.fb_uid;
  return { id, fbUid: typeof fb === "string" && fb !== "" ? fb : null };
}

/** Реєстрація: чи є такий номер у Firebase (ще не перенесений) — тоді не створюємо двійника. */
async function checkStaff(email: string): Promise<Response> {
  const e = checkRequest(email);
  if (!e) return json({ error: "bad request" }, 400);
  const found = await identity("accounts:lookup", { email: [e] });
  return json({ exists: Array.isArray(found.users) && found.users.length > 0 });
}

async function migrateStaff(body: unknown): Promise<Response> {
  // Новий ПК «ЧудоСкан Друк» без Firebase: власний логін; прав немає, доки адмін не підключить ПК кодом.
  if ((body as Record<string, unknown> | null)?.pc === "new") return await newPc();
  const check = (body as Record<string, unknown> | null)?.check;
  if (typeof check === "string") return await checkStaff(check);
  const req = staffRequest(body);
  if (!req) return json({ error: "bad request" }, 400);
  if (!FIREBASE_KEY) return json({ error: "not configured" }, 503);

  const r = await fetch(`https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=${FIREBASE_KEY}`, {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ email: req.email, password: req.password, returnSecureToken: false }),
  });
  const fb = await r.json().catch(() => ({}));
  if (!r.ok) {
    const e = firebaseError(fb?.error?.message);
    return json({ error: e.error }, e.status);
  }
  const fbUid = fb.localId as string;
  if (typeof fbUid !== "string" || fbUid === "") return json({ error: "firebase" }, 502);

  const linked = await rpc<string | null>("auth_link_get", { p_fb_uid: fbUid });
  const existing = linked ? null : await existingUser(req.email);
  switch (staffAction(linked, existing, fbUid)) {
    case "linked": return json({ error: "already_migrated" }, 409);
    case "taken": return json({ error: "taken" }, 409);
    case "adopt": await upsertUser(fbUid, req.email, req.password, "staff", existing!.id); break;
    case "create": await upsertUser(fbUid, req.email, req.password, "staff", null); break;
  }
  return json({ ok: true });
}

async function newPc(): Promise<Response> {
  const email = pcEmail(`new-${crypto.randomUUID()}`);
  const password = pcPassword();
  await authAdmin("POST", "", { email, password, email_confirm: true, app_metadata: { kind: "pc" } });
  return json({ email, password });
}

async function migratePc(idToken: string): Promise<Response> {
  let fbUid: string;
  try {
    const { payload } = await jwtVerify(idToken, JWKS, {
      issuer: `https://securetoken.google.com/${PROJECT}`,
      audience: PROJECT,
      algorithms: ["RS256"],
    });
    const provider = (payload.firebase as { sign_in_provider?: string } | undefined)?.sign_in_provider;
    if (typeof payload.sub !== "string" || payload.sub === "" || provider !== "anonymous") throw new Error("pc");
    fbUid = payload.sub;
  } catch {
    return json({ error: "invalid token" }, 401);
  }
  // Пароль ПК щоразу новий: ПК, що перепитує, просто отримує свіжий (старий більше не діє).
  const email = pcEmail(fbUid);
  const password = pcPassword();
  const linked = await rpc<string | null>("auth_link_get", { p_fb_uid: fbUid });
  const existing = linked ?? (await existingUser(email))?.id ?? null;
  await upsertUser(fbUid, email, password, "pc", existing);
  return json({ email, password });
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response(null, { headers: CORS });
  if (req.method !== "POST") return json({ error: "method" }, 405);
  try {
    const bearer = (req.headers.get("authorization") ?? "").replace(/^Bearer\s+/i, "");
    // Firebase ID token — JWT із трьох частин; publishable key Supabase у заголовку — ні.
    if (bearer.split(".").length === 3 && !bearer.startsWith("sb_")) {
      const iss = JSON.parse(atob(bearer.split(".")[1].replace(/-/g, "+").replace(/_/g, "/"))).iss;
      if (iss === `https://securetoken.google.com/${PROJECT}`) return await migratePc(bearer);
    }
    return await migrateStaff(await req.json().catch(() => null));
  } catch (e) {
    console.error("auth-migrate", (e as Error).message);
    return json({ error: "failed" }, 502);
  }
});
