// /stock/ і /team/ — на одному домені: адмін мережі й керівник в одному браузері не витісняють один одного.
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import { SUPABASE_KEY, TEAM_STORAGE_KEY, signOutHere, supabaseClient } from '../src/supabase.js';

const b64 = value => Buffer.from(JSON.stringify(value)).toString('base64url');
const exp = Math.floor(Date.now() / 1000) + 3600;
const session = id => ({
  access_token: `${b64({ alg: 'HS256', typ: 'JWT' })}.${b64({ sub: id, exp })}.x`, refresh_token: `r-${id}`, token_type: 'bearer',
  expires_in: 3600, expires_at: exp, user: { id, aud: 'authenticated', app_metadata: {}, user_metadata: {} },
});

test('два акаунти в одному браузері: вхід і вихід одного не чіпає іншого', async t => {
  const data = new Map();
  const storage = { getItem: k => data.get(k) ?? null, setItem: (k, v) => data.set(k, String(v)), removeItem: k => data.delete(k) };
  const before = { storage: Object.getOwnPropertyDescriptor(globalThis, 'localStorage'), fetch: globalThis.fetch,
    window: globalThis.window, document: globalThis.document };
  Object.defineProperty(globalThis, 'localStorage', { value: storage, configurable: true, writable: true });
  globalThis.window = { addEventListener() {}, removeEventListener() {} };
  globalThis.document = { visibilityState: 'hidden' };
  const logouts = [];
  globalThis.fetch = async (url, init) => {
    if (String(url).includes('/logout')) { logouts.push(String(url)); return new Response(null, { status: 204 }); }
    return new Response(JSON.stringify(session(JSON.parse(init.body).email)), { status: 200, headers: { 'content-type': 'application/json' } });
  };
  const url = 'https://test.supabase.co';
  const admin = supabaseClient(url, SUPABASE_KEY);
  const team = supabaseClient(url, SUPABASE_KEY, { storageKey: TEAM_STORAGE_KEY });
  t.after(async () => {
    await Promise.all([admin.auth.dispose(), team.auth.dispose()]);
    if (before.storage) Object.defineProperty(globalThis, 'localStorage', before.storage); else delete globalThis.localStorage;
    globalThis.fetch = before.fetch;
    for (const key of ['window', 'document']) if (before[key] === undefined) delete globalThis[key]; else globalThis[key] = before[key];
  });
  const who = async client => (await client.auth.getSession()).data.session?.user.id ?? null;
  assert.equal((await admin.auth.signInWithPassword({ email: 'admin', password: 'x' })).error, null);
  assert.equal((await team.auth.signInWithPassword({ email: 'leader', password: 'x' })).error, null);
  assert.deepEqual([await who(admin), await who(team)], ['admin', 'leader']);
  await signOutHere(team);
  assert.deepEqual([await who(admin), await who(team)], ['admin', null]);
  assert.match(logouts[0], /scope=local/);
});

test('сторінки справді користуються окремим входом і локальним виходом', () => {
  const page = readFileSync(new URL('../src/teamPage.js', import.meta.url), 'utf8');
  const main = readFileSync(new URL('../src/main.js', import.meta.url), 'utf8');
  assert.match(page, /storageKey: TEAM_STORAGE_KEY/);
  assert.doesNotMatch(page + main, /auth\.signOut\(\)/);
});
