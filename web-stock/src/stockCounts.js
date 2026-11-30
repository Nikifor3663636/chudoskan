// Галочка мережі «Показувати кількість співробітникам» (міграція stock_counts_visibility).

/** Стан для картки в «Залишки мережі»: null — функції ще немає на сервері або немає прав. */
export function stockCountsState(rows) {
  const row = Array.isArray(rows) ? rows[0] : rows;
  if (!row || typeof row.visible !== 'boolean') return null;
  return {
    visible: row.visible,
    text: row.visible
      ? 'Співробітники й адміни магазинів бачать, скільки штук у магазині.'
      : 'Співробітники й адміни магазинів бачать лише «є» / «немає», без цифр. Ви й адмін залишків бачите кількість завжди.',
  };
}

/** Питання перед зміною. */
export function stockCountsQuestion(on) {
  return on
    ? 'Показувати кількість у залишках усім співробітникам мережі?'
    : 'Сховати кількість? Співробітники бачитимуть лише «є» / «немає».';
}
