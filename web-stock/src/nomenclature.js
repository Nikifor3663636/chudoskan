// Довідник номенклатури 1С (усі товари, зокрема без залишку) → public.nomenclature.
// Два види файлу:
//  1) таблиця з колонками «Код» (або «BOC», «Бок», «Код 1С»), «Артикул», «Наименование» / «Назва», «Штрихкод»;
//  2) звіт 1С як для залишків: колонка «Номенклатура, Код, Артикул» («Назва, BOC123456, 42233»),
//     штрихкоди — у колонках складів «Штрих код» (беремо всі різні з рядка).
// Штрихкоди — необов'язкові: файл без них не стирає вже завантажені штрихкоди.

const aliases = {
  code: ['код', 'boc', 'бок', 'код 1с', 'код1с'],
  article: ['артикул'],
  name: ['наименование', 'найменування', 'назва', 'номенклатура', 'товар'],
  name_uk: ['наименование укр', 'найменування укр', 'назва укр'],
  on_site: ['выгружать на сайт', 'вивантажувати на сайт'],
  barcode: ['штрихкод', 'штрих код', 'штрих-код', 'штрихкоды', 'штрихкоди'],
};

const CODE = /^[A-Za-z]{3}\d{6}$/;
/** «Назва, BOC123456, 42233» / «Назва, BOC123456» — назва може містити коми. */
const COMBINED = /^(.*?),\s*([A-Za-z]{3}\d{6})\s*(?:,\s*(.*))?$/;

/** «Да » / «Так» / «1» → true. */
const yes = (value) => /^(да|так|1|true|yes)$/i.test(value.trim());

/** Штрихкоди з клітинки: «4820…, 2000…» → лише цифрові 8–14 знаків. */
export function barcodesOf(value) {
  return [...new Set(String(value ?? '').split(/[\s,;]+/).filter((b) => /^\d{8,14}$/.test(b)))];
}

const norm = (value) => value.toLowerCase().replace(/\s+/g, ' ').trim();

function findHeader(values) {
  const normalized = values.map(norm);
  // Звіт 1С: одна колонка «Номенклатура, Код, Артикул».
  const combined = normalized.findIndex((v) => v.startsWith('номенклатура') && v.includes('код'));
  if (combined >= 0) return { combined, barcodeFrom: combined + 1 };
  const positions = Object.fromEntries(Object.entries(aliases).map(([key, names]) => [
    key, normalized.findIndex((value) => names.includes(value)),
  ]));
  return positions.code >= 0 && positions.name >= 0 ? positions : null;
}

export function nomenclatureReport() {
  let header;
  const byCode = new Map();
  let skipped = 0;
  const put = (row) => {
    const old = byCode.get(row.code);
    if (row.barcodes) row.barcodes = [...new Set([...(old?.barcodes ?? []), ...row.barcodes])];
    // Один товар кількома рядками (по рядку на штрихкод) — один запис.
    byCode.set(row.code, old ? { ...old, ...row, name_uk: row.name_uk || old.name_uk } : row);
  };
  return {
    row(index, cells) {
      const values = cells.map((value) => String(value ?? '').trim());
      if (!header) {
        if (index > 40) throw new Error('Не знайдено заголовки «Код» (або «BOC») і «Назва» / «Наименование».');
        header = findHeader(values);
        return;
      }
      if (header.combined != null) {
        const m = COMBINED.exec(values[header.combined] ?? '');
        if (!m) return; // підшапка «Штрих код», «Итог», порожні рядки
        put({
          code: m[2].toUpperCase(),
          article: (m[3] ?? '').trim().slice(0, 100),
          name: m[1].trim().slice(0, 300),
          name_uk: '',
          on_site: false,
          barcodes: barcodesOf(values.slice(header.barcodeFrom).join(' ')),
        });
        return;
      }
      const get = (key) => (header[key] >= 0 ? values[header[key]] ?? '' : '');
      const code = get('code').toUpperCase();
      // Порожній код — папка каталогу («2D пазли»); дивний код — пропускаємо, але рахуємо.
      if (!code) return;
      if (!CODE.test(code)) { skipped++; return; }
      const row = {
        code,
        article: get('article').slice(0, 100),
        name: get('name').slice(0, 300),
        name_uk: get('name_uk').slice(0, 300),
        on_site: yes(get('on_site')),
      };
      if (header.barcode >= 0) row.barcodes = barcodesOf(get('barcode'));
      put(row);
    },
    finish() {
      if (!header) throw new Error('Не знайдено заголовки «Код» (або «BOC») і «Назва» / «Наименование».');
      const rows = [...byCode.values()];
      if (!rows.length) throw new Error('У файлі немає товарів з кодом 1С (BOC…).');
      const withBarcodes = header.combined != null || header.barcode >= 0;
      return {
        rows,
        skipped,
        withBarcodes,
        barcodes: rows.reduce((n, row) => n + (row.barcodes?.length ?? 0), 0),
        onSite: rows.filter((row) => row.on_site).length,
      };
    },
  };
}
