// Тести firestore.rules на емуляторі: npm test (запускає емулятор сам).
// Firestore закрито: ніхто — ні анонім, ні співробітник, ні адмін мережі — не читає й не пише.
import { readFileSync } from 'node:fs';
import { after, before, beforeEach, describe, test } from 'node:test';
import { assertFails, initializeTestEnvironment } from '@firebase/rules-unit-testing';
import { collection, deleteDoc, doc, getDoc, getDocs, setDoc } from 'firebase/firestore';

let env;

before(async () => {
  env = await initializeTestEnvironment({
    projectId: 'demo-chudoskan',
    firestore: { rules: readFileSync(new URL('../firestore.rules', import.meta.url), 'utf8') },
  });
});

after(async () => { await env?.cleanup(); });

beforeEach(async () => {
  await env.clearFirestore();
  await env.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await setDoc(doc(db, 'users/emp22'), { name: 'Оля', approved: true, shopId: '22' });
    await setDoc(doc(db, 'users/sup'), { name: 'Мережа', approved: true, superAdmin: true, shopId: '1' });
    await setDoc(doc(db, 'stock/4820000000001'), { q: { 22: 5 }, name: 'Товар' });
    await setDoc(doc(db, 'shops/22/stock/1'), { qty: 5 });
    await setDoc(doc(db, 'meta/stock'), { updatedAt: 1 });
  });
});

const who = {
  'анонім': () => env.unauthenticatedContext().firestore(),
  'співробітник': () => env.authenticatedContext('emp22').firestore(),
  'адмін мережі': () => env.authenticatedContext('sup').firestore(),
};

describe('Firestore закрито', () => {
  for (const [name, db] of Object.entries(who)) {
    test(`${name}: не читає`, async () => {
      await assertFails(getDoc(doc(db(), 'users/emp22')));
      await assertFails(getDoc(doc(db(), 'stock/4820000000001')));
      await assertFails(getDocs(collection(db(), 'stock')));
      await assertFails(getDoc(doc(db(), 'shops/22/stock/1')));
      await assertFails(getDoc(doc(db(), 'meta/stock')));
    });
    test(`${name}: не пише`, async () => {
      await assertFails(setDoc(doc(db(), 'users/x'), { name: 'Х' }));
      await assertFails(setDoc(doc(db(), 'stock/1'), { q: {} }));
      await assertFails(deleteDoc(doc(db(), 'users/emp22')));
    });
  }
});
