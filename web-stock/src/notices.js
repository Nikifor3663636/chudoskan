// «Повідомлення співробітникам»: адмін мережі розсилає текст за посадами; Android показує системне сповіщення.
import { JOB_TITLES } from './admin.js';

export const NOTICE_TITLE_MAX = 80;
export const NOTICE_BODY_MAX = 1000;
/** Порядок посад у формі. */
export const NOTICE_JOBS = ['manager', 'senior', 'seller', 'cashier'];

/** Кому: «Керуючий, Заступник» або «Усім співробітникам». */
export function noticeJobsText(jobs) {
  const list = (jobs ?? []).filter(job => JOB_TITLES[job]);
  return list.length ? list.map(job => JOB_TITLES[job]).join(', ') : 'Усім співробітникам';
}

/** Що не так у формі; '' — можна надсилати. */
export function noticeError(title, body) {
  const t = String(title ?? '').trim();
  const b = String(body ?? '').trim();
  if (!t) return 'Напишіть заголовок.';
  if (t.length > NOTICE_TITLE_MAX) return `Заголовок — до ${NOTICE_TITLE_MAX} символів.`;
  if (!b) return 'Напишіть текст повідомлення.';
  if (b.length > NOTICE_BODY_MAX) return `Текст — до ${NOTICE_BODY_MAX} символів.`;
  return '';
}

/** «Доставлено 12 з 40». */
export function deliveredText(row) {
  return `Доставлено ${row?.delivered ?? 0} з ${row?.recipients ?? 0}`;
}

/** Питання перед надсиланням. */
export function noticeQuestion(title, jobs) {
  return `Надіслати «${String(title).trim()}»?\n\n• Кому: ${noticeJobsText(jobs)}.\n• На Android — сповіщення на телефоні (до 15 хв), у веб-версії — вікно при відкритті.\n• Скасувати розсилку не можна.`;
}
