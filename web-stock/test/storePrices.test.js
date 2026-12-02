import assert from 'node:assert/strict';
import test from 'node:test';
import { priceOf, storePricesReport } from '../src/storePrices.js';

test('звіт 1С «Анализ цен номенклатуры»: ціна з підшапки «Цена»', () => {
  const r = storePricesReport();
  r.row(1, ['', 'Анализ цен номенклатуры']);
  r.row(2, ['', 'Период: на 02.12.2026 15:44:03']);
  r.row(8, ['', 'Номенклатура', 'Код', 'Розничная A', '', '', '']);
  r.row(9, ['', '', '', 'Штрихкод', 'Цена', 'Единица измерения', 'Валюта']);
  r.row(10, ['guid', '"Middle truck" самоскид City', 'BOC085731', '4820159393107', '648', 'шт', 'грн']);
  r.row(11, ['', 'Бомбочка', 'boc302603', '8719668009165,\n8719668009141', '89', 'шт', 'грн']);
  r.row(12, ['', 'Без ціни', 'BOC000001', '', '', '', '']);
  r.row(13, ['', 'Итог', '', '', '', '', '']);
  const out = r.finish();
  assert.deepEqual(out.rows, [{ code: 'BOC085731', price: 648 }, { code: 'BOC302603', price: 89 }]);
  assert.equal(out.skipped, 1);
});

test('проста таблиця «Код | Ціна в магазині»', () => {
  const r = storePricesReport();
  r.row(1, ['Код', 'Артикул', 'Назва', 'Штрихкод', 'Ціна в магазині']);
  r.row(2, ['BOC000002', '0703', 'Мольберт', '2900000000025', '1 455,50']);
  r.row(3, ['BOC000002', '0703', 'Мольберт', '2900000000025', '1460']);
  r.row(4, ['XYZ', '', '', '', '10']);
  const out = r.finish();
  assert.deepEqual(out.rows, [{ code: 'BOC000002', price: 1460 }]);
  assert.equal(out.conflicts, 1);
  assert.equal(out.skipped, 1);
});

test('ціна: пробіли, кома, «грн»; не число — null', () => {
  assert.equal(priceOf('1 455,50'), 1455.5);
  assert.equal(priceOf('648 грн'), 648);
  assert.equal(priceOf(89), 89);
  assert.equal(priceOf('-5'), null);
  assert.equal(priceOf(''), null);
  assert.equal(priceOf('абв'), null);
});

test('без колонки ціни — зрозуміла помилка', () => {
  const r = storePricesReport();
  r.row(1, ['Код', 'Артикул', 'Назва']);
  r.row(2, ['BOC000002', '0703', 'Мольберт']);
  r.row(3, ['BOC000003', '0704', 'Мольберт']);
  assert.throws(() => r.row(4, ['BOC000004', '0705', 'Мольберт']), /Цена/);
});

test('без шапки — зрозуміла помилка', () => {
  const r = storePricesReport();
  assert.throws(() => r.finish(), /Код/);
});
