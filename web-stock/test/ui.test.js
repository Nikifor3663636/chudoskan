// Компоненти M3 вебадмінки: діалог підтвердження і рядок налаштування з перемикачем.
import assert from 'node:assert/strict';
import test from 'node:test';
import { dialogHtml, isDanger, questionParts, settingHtml } from '../src/ui.js';

test('текст підтвердження → заголовок, пояснення і список', () => {
  const parts = questionParts('Увімкнути прив’язку до телефону для всієї мережі?\n\n• Співробітник працює лише з підтвердженого телефону.\n• Зараз без телефону: 3.');
  assert.equal(parts.title, 'Увімкнути прив’язку до телефону для всієї мережі?');
  assert.deepEqual(parts.bullets, ['Співробітник працює лише з підтвердженого телефону.', 'Зараз без телефону: 3.']);
  assert.equal(parts.text, '');
});

test('одне речення з поясненням: питання — заголовок, решта — текст', () => {
  assert.deepEqual(questionParts('Перевести Олю у «ЧО 22»? Права адміна буде знято.'),
    { title: 'Перевести Олю у «ЧО 22»?', text: 'Права адміна буде знято.', bullets: [] });
  assert.deepEqual(questionParts('Заблокувати цей пристрій?'), { title: 'Заблокувати цей пристрій?', text: '', bullets: [] });
});

test('небезпечні дії — червона кнопка', () => {
  assert.equal(isDanger('Видалити «Godex» зі списку принтерів?'), true);
  assert.equal(isDanger('Заблокувати цей пристрій?'), true);
  assert.equal(isDanger('Вимкнути правило?'), true);
  assert.equal(isDanger('Підтвердити доступ для 3 співробітників?'), false);
});

test('діалог: заголовок, екранування, кнопки', () => {
  const html = dialogHtml({ title: 'Видалити <b>?', text: 'Текст', bullets: ['Один'], danger: true, ok: 'Видалити' });
  assert.match(html, /role="alertdialog"/);
  assert.match(html, /Видалити &lt;b&gt;\?/);
  assert.match(html, /<li>Один<\/li>/);
  assert.match(html, /class="danger" data-answer="yes">Видалити</);
  assert.match(html, /data-answer="no">Скасувати</);
});

test('налаштування: увесь рядок — перемикач', () => {
  const html = settingHtml({ id: 'stock-counts', title: 'Показувати кількість', text: 'Лише «є / немає»', checked: true });
  assert.match(html, /<label class="m3-setting" for="stock-counts">/);
  assert.match(html, /role="switch" id="stock-counts" checked/);
  assert.match(settingHtml({ id: 'x', title: 'Т', disabled: true }), /m3-setting disabled[\s\S]*disabled>/);
});
