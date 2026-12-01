// Чисті функції auth-migrate без Deno API — тести запускаються й у Node (migrate.test.ts).

/** Логін співробітника: номер 380XXXXXXXXX у вигляді email (так було й у Firebase). */
const STAFF_EMAIL = /^380\d{9}@tel\.chudoostriv\.app$/;

export type StaffRequest = { email: string; password: string };

/** Тіло `{email, password}` співробітника; усе інше — null (400). */
export function staffRequest(body: unknown): StaffRequest | null {
  if (typeof body !== "object" || body === null) return null;
  const { email, password } = body as Record<string, unknown>;
  if (typeof email !== "string" || typeof password !== "string") return null;
  const e = email.trim().toLowerCase();
  if (!STAFF_EMAIL.test(e) || password.length < 6 || password.length > 128) return null;
  return { email: e, password };
}

/** Комп'ютер із «ЧудоСкан Друк» (анонімний вхід Firebase) отримує постійний логін. */
export function pcEmail(fbUid: string): string {
  return `pc-${fbUid.toLowerCase()}@pc.chudoostriv.app`;
}

/** Пароль комп'ютера: 40 символів, ніхто його не вводить. */
export function pcPassword(random: (n: number) => Uint8Array = (n) => crypto.getRandomValues(new Uint8Array(n))): string {
  const alphabet = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
  const limit = 256 - (256 % alphabet.length);
  let out = "";
  while (out.length < 40) {
    for (const b of random(64)) if (b < limit && out.length < 40) out += alphabet[b % alphabet.length];
  }
  return out;
}

/**
 * Що робити з акаунтом співробітника, коли Firebase пароль прийняв.
 * - linked: уже перенесений — повторно не переносимо (інакше старий пароль із Firebase
 *   «воскрешав» би акаунт після зміни пароля в Supabase);
 * - taken: такий email у Supabase уже є, але чужий (не з цього uid Firebase);
 * - adopt: є користувач Supabase саме цього uid (обірване перенесення) — дописати зв'язок і пароль;
 * - create: створити.
 */
export function staffAction(
  linked: string | null,
  existing: { id: string; fbUid: string | null } | null,
  fbUid: string,
): "linked" | "taken" | "adopt" | "create" {
  if (linked) return "linked";
  if (existing) return existing.fbUid === fbUid ? "adopt" : "taken";
  return "create";
}

/** Помилки signInWithPassword Firebase → відповідь застосунку. */
export function firebaseError(message: string | undefined): { status: number; error: string } {
  switch (message?.split(" ")[0]) {
    case "INVALID_LOGIN_CREDENTIALS":
    case "INVALID_PASSWORD":
    case "EMAIL_NOT_FOUND":
      return { status: 401, error: "bad_credentials" };
    case "USER_DISABLED":
      return { status: 403, error: "disabled" };
    case "TOO_MANY_ATTEMPTS_TRY_LATER":
      return { status: 429, error: "too_many" };
    default:
      return { status: 502, error: "firebase" };
  }
}

/** Тіло `{check: email}` реєстрації: лише логін-номер. */
export function checkRequest(email: unknown): string | null {
  if (typeof email !== "string") return null;
  const e = email.trim().toLowerCase();
  return STAFF_EMAIL.test(e) ? e : null;
}
