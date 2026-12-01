import assert from 'node:assert/strict';
import test from 'node:test';
import { barcodesOf, nomenclatureReport } from '../src/nomenclature.js';

const HEADER = ['Код', 'Артикул', 'Наименование', 'Наименование укр', 'Наименование сайт', 'Выгружать на сайт', 'Удален с сайта'];

test('файл 1С без штрихкодів: папки пропускаються, коди — великими', () => {
  const r = nomenclatureReport();
  r.row(1, ['', '', '', '', '', '', '']);
  r.row(2, HEADER);
  r.row(3, ['', '', '2D пазли', '', '', 'Да ', '']);
  r.row(4, ['BOC329916', 'KS686102B', 'Ігровий набір', 'Ігровий набір укр', '', 'Нет ', 'Нет ']);
  r.row(5, ['boc296945', ' 486576 ', 'Книга Ранок', 'Книга Ранок укр', 'x', 'Да ', 'Нет ']);
  r.row(6, ['XYZ', '1', 'дивний код', '', '', '', '']);
  const out = r.finish();
  assert.equal(out.withBarcodes, false);
  assert.equal(out.skipped, 1);
  assert.equal(out.onSite, 1);
  assert.deepEqual(out.rows, [
    { code: 'BOC329916', article: 'KS686102B', name: 'Ігровий набір', name_uk: 'Ігровий набір укр', on_site: false },
    { code: 'BOC296945', article: '486576', name: 'Книга Ранок', name_uk: 'Книга Ранок укр', on_site: true },
  ]);
  assert.equal('barcodes' in out.rows[0], false, 'без колонки — штрихкоди не надсилаємо зовсім');
});

test('штрихкоди: рядок на штрихкод або кілька в клітинці — один товар', () => {
  const r = nomenclatureReport();
  r.row(1, ['Код', 'Артикул', 'Штрихкод', 'Наименование']);
  r.row(2, ['BOC000001', '42233', '4820000000001', 'Лялька']);
  r.row(3, ['BOC000001', '42233', '4820000000002, 4820000000001', 'Лялька']);
  r.row(4, ['BOC000002', '', '', 'Парта']);
  const out = r.finish();
  assert.equal(out.withBarcodes, true);
  assert.equal(out.barcodes, 2);
  assert.deepEqual(out.rows[0].barcodes, ['4820000000001', '4820000000002']);
  assert.deepEqual(out.rows[1].barcodes, []);
});

test('без шапки — зрозуміла помилка', () => {
  const r = nomenclatureReport();
  r.row(1, ['Назва', 'Ціна']);
  assert.throws(() => r.finish(), /Код/);
  assert.deepEqual(barcodesOf('12 4820000000001;abc'), ['4820000000001']);
});
