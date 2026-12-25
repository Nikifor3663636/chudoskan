// Вибір сторінки в таблицях: «Назад 1 … 4 [5] 6 … 20 Далі», скільки записів і перехід за номером.
const fmt = n => new Intl.NumberFormat('uk-UA').format(n ?? 0);

/** Рядків на сторінці в таблицях, що вже завантажені цілком. */
export const LIST_SIZE = 30;

/** Скільки сторінок; порожній список — одна. */
export const pageCount = (total, size) => Math.max(1, Math.ceil(total / size));

/** Номер у межах 1…pages: список скоротився чи ввели зайве — найближча наявна сторінка. */
export const clampPage = (page, pages) => Math.min(Math.max(1, Math.trunc(Number(page)) || 1), pages);

/** Номери для кнопок; 0 — «…». Перша, остання й сусідні з поточною видно завжди. */
export function pageNumbers(page, pages) {
  if (pages <= 7) return Array.from({ length: pages }, (_, i) => i + 1);
  const from = page <= 4 ? 2 : page >= pages - 3 ? pages - 4 : page - 1;
  const to = page <= 4 ? 5 : page >= pages - 3 ? pages - 1 : page + 1;
  const middle = Array.from({ length: to - from + 1 }, (_, i) => from + i);
  return [1, ...(from > 2 ? [0] : []), ...middle, ...(to < pages - 1 ? [0] : []), pages];
}

/** Сторінка вже завантаженого списку: самі рядки й номер першого з них ([start]). */
export function pageOf(rows, page, size = LIST_SIZE) {
  const current = clampPage(page, pageCount(rows.length, size));
  const start = (current - 1) * size;
  return { page: current, start, rows: rows.slice(start, start + size) };
}

/** Одна сторінка — порожньо: вибирати нема з чого. */
export function pagerHtml(page, total, size = LIST_SIZE) {
  const pages = pageCount(total, size);
  if (pages < 2) return '';
  const current = clampPage(page, pages);
  const first = (current - 1) * size + 1;
  return `<nav class="pager" aria-label="Сторінки">
    <span class="pager-info">${fmt(first)}–${fmt(Math.min(total, first + size - 1))} з ${fmt(total)}</span>
    <button type="button" data-page="${current - 1}"${current === 1 ? ' disabled' : ''}>Назад</button>
    ${pageNumbers(current, pages).map(n => (n
    ? `<button type="button" class="pager-num" data-page="${n}" aria-label="Сторінка ${n}"${n === current ? ' aria-current="page"' : ''}>${fmt(n)}</button>`
    : '<span aria-hidden="true">…</span>')).join('')}
    <button type="button" data-page="${current + 1}"${current === pages ? ' disabled' : ''}>Далі</button>
    ${pages > 7 ? `<label class="pager-go">Сторінка <input type="number" inputmode="numeric" min="1" max="${pages}" value="${current}"></label>` : ''}
  </nav>`;
}

/** Натискання й номер з поля (Enter або вихід з поля) → [onPage]. */
export function bindPager(root, onPage) {
  const nav = root?.querySelector('.pager');
  if (!nav) return;
  nav.querySelectorAll('[data-page]').forEach(button => { button.onclick = () => onPage(Number(button.dataset.page)); });
  const input = nav.querySelector('input');
  if (input) input.onchange = () => onPage(clampPage(input.value, Number(input.max)));
}
