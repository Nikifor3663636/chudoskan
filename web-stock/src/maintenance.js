// «Технічна перерва»: адмін мережі вмикає — Android і веб-версія показують екран перерви, дані не віддаються.

/** Текст на екрані перерви, якщо адмін нічого не написав. */
export const MAINTENANCE_DEFAULT = 'Проводимо технічні роботи. Спробуйте трохи пізніше.';
export const MAINTENANCE_MAX = 300;

/** Рядки maintenance_state() → {active, message, since}; немає даних (міграції ще немає) — null. */
export function maintenanceState(rows) {
  const row = Array.isArray(rows) ? rows[0] : rows;
  if (!row || typeof row.active !== 'boolean') return null;
  return { active: row.active, message: row.message || '', since: row.since || null };
}

/** Підпис перемикача в «Налаштуваннях мережі». */
export function maintenanceText(state) {
  if (!state?.active) return 'Вимкнено: застосунок працює як звичайно.';
  return `Увімкнено: співробітники бачать «${state.message || MAINTENANCE_DEFAULT}». Адміни мережі працюють як звичайно.`;
}

/** Питання перед вимкненням (увімкнення питає текст окремо). */
export function maintenanceOffQuestion() {
  return 'Завершити технічну перерву?\n\nСпівробітники знову зможуть працювати на Android і у веб-версії.';
}
