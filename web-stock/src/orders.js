// «Замовлення» в адмінці: те, що 1С надіслала в store_orders (функція admin_store_orders). Лише перегляд.

export const ORDER_FILTERS = [['', 'Усі'], ['open', 'Відкриті'], ['closed', 'Закриті']];

/** Аргументи admin_store_orders для сторінки [page] (з 1). */
export function ordersArgs({ shop = '', status = '', search = '', page = 1 } = {}, size = 30) {
  return {
    p_shop: shop || null,
    p_status: ['open', 'closed'].includes(status) ? status : null,
    p_search: String(search ?? '').trim() || null,
    p_offset: (Math.max(1, page) - 1) * size,
    p_limit: size,
  };
}

/** «ЧО 62 Одеса (ТРЦ Острів)»; без назви складу — «ЧО 62». */
export function orderStore(order) {
  const name = String(order?.store ?? '').trim();
  if (name) return name;
  return order?.store_code ? `ЧО ${order.store_code}` : order?.shop_id || '—';
}

export const orderOpen = order => !order?.closed_at;
export const orderStatus = order => (orderOpen(order) ? 'Відкрите' : 'Закрите');

export function orderMoney(kop) {
  if (kop == null || !Number.isFinite(Number(kop))) return '';
  return new Intl.NumberFormat('uk-UA', { style: 'currency', currency: 'UAH' }).format(Number(kop) / 100);
}

export const orderPaid = paid => (paid === true ? 'Оплачено' : paid === false ? 'Не оплачено' : '');

/** Час за Києвом: «29.12.2026, 13:38». */
export function orderTime(value) {
  const at = Date.parse(value ?? '');
  if (!Number.isFinite(at)) return '—';
  return new Date(at).toLocaleString('uk-UA', {
    timeZone: 'Europe/Kyiv', day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit',
  });
}

export const orderLines = order => (Array.isArray(order?.lines) ? order.lines.filter(Boolean) : []);

/** Скільки штук замовлено разом. */
export const orderUnits = order => orderLines(order).reduce((sum, line) => sum + (Number(line.qty) || 0), 0);

/** Коди товару одним рядком: «BOC307270 · арт. 31007 · 4820…». */
export const lineCodes = line => [line?.code, line?.article && `арт. ${line.article}`, line?.barcode].filter(Boolean).join(' · ');

/** Коротко для таблиці: перший товар і скільки ще. */
export function linesPreview(order) {
  const lines = orderLines(order);
  if (!lines.length) return '';
  const first = String(lines[0].name || lines[0].code || 'Товар');
  return lines.length > 1 ? `${first} і ще ${lines.length - 1}` : first;
}
