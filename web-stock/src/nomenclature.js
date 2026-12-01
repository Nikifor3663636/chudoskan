// Довідник номенклатури 1С (усі товари, зокрема без залишку): «Код, Артикул, Наименование…» → public.nomenclature.
// Штрихкоди — необов'язкова колонка: файл без неї не стирає вже завантажені штрихкоди.

const aliases = {
  code: ['код'],
  article: ['артикул'],
  name: ['наименование', 'найменування', 'назва', 'номенклатура'],
  name_uk: ['наименование укр', 'найменування укр', 'назва укр'],
  on_site: ['выгружать на сайт', 'вивантажувати на сайт'],
  barcode: ['штрихкод', 'штрих код', 'штрих-код', 'штрихкоды', 'штрихкоди'],
};

const CODE = /^[A-Za-z]{3}\d{6}$/;

/** «Да » / «Так» / «1» → true. */
const yes = (value) => /^(да|так|1|true|yes)$/i.test(value.trim());

/** Штрихкоди з клітинки: «4820…, 2000…» → лише цифрові 8–14 знаків. */
export function barcodesOf(value) {
  return [...new Set(String(value ?? '').split(/[\s,;]+/).filter((b) => /^\d{8,14}$/.test(b)))];
}

export function nomenclatureReport() {
  let header;
  const byCode = new Map();
  let skipped = 0;
  return {
    row(index, cells) {
      const values = cells.map((value) => String(value ?? '').trim());
      if (!header) {
        if (index > 40) throw new Error('Не знайдено заголовки «Код», «Артикул» і «Наименование».');
        const normalized = values.map((value) => value.toLowerCase().replace(/\s+/g, ' '));
        const positions = Object.fromEntries(Object.entries(aliases).map(([key, names]) => [
          key, normalized.findIndex((value) => names.includes(value)),
        ]));
        if (positions.code >= 0 && positions.name >= 0) header = positions;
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
      const old = byCode.get(code);
      if (header.barcode >= 0) {
        row.barcodes = [...new Set([...(old?.barcodes ?? []), ...barcodesOf(get('barcode'))])];
      }
      // Один товар кількома рядками (по рядку на штрихкод) — один запис.
      byCode.set(code, old ? { ...old, ...row } : row);
    },
    finish() {
      if (!header) throw new Error('Не знайдено заголовки «Код», «Артикул» і «Наименование».');
      const rows = [...byCode.values()];
      if (!rows.length) throw new Error('У файлі немає товарів з кодом 1С (BOC…).');
      return {
        rows,
        skipped,
        withBarcodes: header.barcode >= 0,
        barcodes: rows.reduce((n, row) => n + (row.barcodes?.length ?? 0), 0),
        onSite: rows.filter((row) => row.on_site).length,
      };
    },
  };
}
