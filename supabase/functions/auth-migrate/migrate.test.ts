import { test } from "node:test";
import assert from "node:assert/strict";
import { firebaseError, pcEmail, pcPassword, staffAction, staffRequest } from "./migrate.ts";

test("staffRequest приймає лише логін-номер і пароль", () => {
  assert.deepEqual(staffRequest({ email: " 380501234567@tel.chudoostriv.app ", password: "secret1" }),
    { email: "380501234567@tel.chudoostriv.app", password: "secret1" });
  assert.equal(staffRequest({ email: "a@b.c", password: "secret1" }), null);
  assert.equal(staffRequest({ email: "380501234567@tel.chudoostriv.app", password: "12345" }), null);
  assert.equal(staffRequest({ email: "380501234567@tel.chudoostriv.app" }), null);
  assert.equal(staffRequest(null), null);
});

test("staffAction не переносить повторно і не чіпає чужий email", () => {
  assert.equal(staffAction("u1", null, "fb1"), "linked");
  assert.equal(staffAction(null, { id: "u1", fbUid: "fb1" }, "fb1"), "adopt");
  assert.equal(staffAction(null, { id: "u1", fbUid: null }, "fb1"), "taken");
  assert.equal(staffAction(null, { id: "u1", fbUid: "fb2" }, "fb1"), "taken");
  assert.equal(staffAction(null, null, "fb1"), "create");
});

test("pcEmail і pcPassword", () => {
  assert.equal(pcEmail("AbC123"), "pc-abc123@pc.chudoostriv.app");
  const p = pcPassword();
  assert.equal(p.length, 40);
  assert.match(p, /^[A-Za-z0-9]+$/);
  assert.notEqual(p, pcPassword());
});

test("firebaseError", () => {
  assert.deepEqual(firebaseError("INVALID_LOGIN_CREDENTIALS"), { status: 401, error: "bad_credentials" });
  assert.deepEqual(firebaseError("TOO_MANY_ATTEMPTS_TRY_LATER : Access disabled"), { status: 429, error: "too_many" });
  assert.deepEqual(firebaseError(undefined), { status: 502, error: "firebase" });
});

test("checkRequest", async () => {
  const { checkRequest } = await import("./migrate.ts");
  assert.equal(checkRequest("380501234567@tel.chudoostriv.app"), "380501234567@tel.chudoostriv.app");
  assert.equal(checkRequest("x@y.z"), null);
  assert.equal(checkRequest(1), null);
});
