// «Повідомлення співробітникам» у вебадмінці.
import assert from 'node:assert/strict';
import test from 'node:test';
import { deliveredText, noticeError, noticeJobsText, noticeQuestion } from '../src/notices.js';

test('кому адресовано', () => {
  assert.equal(noticeJobsText(['manager', 'senior']), 'Керуючий, Заступник');
  assert.equal(noticeJobsText([]), 'Усім співробітникам');
  assert.equal(noticeJobsText(['boss']), 'Усім співробітникам');
});

test('перевірка форми', () => {
  assert.equal(noticeError(' ', 'текст'), 'Напишіть заголовок.');
  assert.equal(noticeError('Т', '  '), 'Напишіть текст повідомлення.');
  assert.match(noticeError('x'.repeat(81), 'текст'), /до 80/);
  assert.match(noticeError('Т', 'x'.repeat(1001)), /до 1000/);
  assert.equal(noticeError('Список співробітників', 'Надішліть список'), '');
});

test('доставлено і питання перед надсиланням', () => {
  assert.equal(deliveredText({ delivered: 3, recipients: 40 }), 'Доставлено 3 з 40');
  assert.equal(deliveredText(null), 'Доставлено 0 з 0');
  const q = noticeQuestion(' Список ', ['manager']);
  assert.match(q, /^Надіслати «Список»\?/);
  assert.match(q, /Кому: Керуючий\./);
});
