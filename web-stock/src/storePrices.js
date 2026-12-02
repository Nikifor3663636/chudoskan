// Ціни магазину → public.store_prices (код 1С → роздрібна ціна).
// Два види файлу:
//  1) звіт 1С «Анализ цен номенклатуры»: рядок шапки «Номенклатура | Код | Розничная A», під ним
//     підшапка «Штрихкод | Цена | Единица измерения | Валюта» — ціну беремо з колонки «Цена»;
//  2) проста таблиця: «Код» (або «BOC») і «Ціна» / «Цена» / «Ціна в магазині».
// Ціна інтернет-магазину сюди не потрапляє — її показує сайт.

const CODE_NAMES = ['код', 'boc', 'бок', 'код 1с', 'код1с'];
const PRICE_NAMES = ['цена', 'ціна', 'ціна в магазині', 'цена в магазине', 'ціна магазин', 'ціна магазину', 'роздрібна ціна', 'розничная цена'];
const CODE = /^[A-Za-z]{3}\d{6}$/;
/** Скільки рядків під шапкою шукати підшапку «Цена». */
const SUBHEADER_ROWS = 3;

const norm = (value) => String(value ?? '').toLowerCase().replace(/\s+/g, ' ').trim();

/** «1 455,50» / «1455.5» / «648» → 1455.5; не ціна — null. */
export function priceOf(value) {
  const s = String(value ?? '').replace(/[\s ]/g, '').replace(/грн\.?$/i, '').replace(',', '.');
  if (!/^\d{1,10}(\.\d+)?$/.test(s)) return null;
  return Math.round(Number(s) * 100) / 100;
}

export function storePricesReport() {
  let code = -1;
  let price = -1;
  let headerAt = -1;
  const byCode = new Map();
  let skipped = 0;
  let conflicts = 0;
  return {
    row(index, cells) {
      const values = cells.map(norm);
      if (price < 0) {
        if (code < 0) {
          if (index > 40) throw new Error('Не знайдено колонки «Код» і «Цена» / «Ціна».');
          code = values.findIndex((v) => CODE_NAMES.includes(v));
          if (code < 0) return;
          headerAt = index;
          price = values.findIndex((v) => PRICE_NAMES.includes(v));
          return;
        }
        // Звіт 1С: «Цена» — у підшапці під типом цін.
        price = values.findIndex((v) => PRICE_NAMES.includes(v));
        if (price < 0 && index - headerAt >= SUBHEADER_ROWS) throw new Error('Не знайдено колонки «Цена» / «Ціна» під шапкою з «Код».');
        return;
      }
      const c = String(cells[code] ?? '').trim().toUpperCase();
      if (!c) return; // підшапка, «Итог», порожній рядок
      if (!CODE.test(c)) { skipped++; return; }
      const p = priceOf(cells[price]);
      if (p == null) { skipped++; return; }
      const old = byCode.get(c);
      if (old != null && old !== p) conflicts++;
      byCode.set(c, p);
    },
    finish() {
      if (code < 0 || price < 0) throw new Error('Не знайдено колонки «Код» і «Цена» / «Ціна».');
      const rows = [...byCode].map(([c, p]) => ({ code: c, price: p }));
      if (!rows.length) throw new Error('У файлі немає цін з кодом 1С (BOC…).');
      return { rows, skipped, conflicts };
    },
  };
}
