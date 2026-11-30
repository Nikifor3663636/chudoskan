// Компоненти Material Design 3 для вебадмінки: діалог підтвердження і рядок налаштування з перемикачем.
// Кольори — фірмові (index.html), форми й поведінка — M3.

export const esc = (s) => String(s ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));

/**
 * Текст старого `window.confirm` → заголовок і пояснення діалогу M3.
 * Перший абзац (до порожнього рядка) або перше речення з «?» — заголовок; решта — пояснення;
 * рядки «• …» стають списком.
 */
export function questionParts(text) {
  const raw = String(text ?? '').trim();
  const [head, ...rest] = raw.split(/\n\s*\n/);
  let title = head.trim();
  let body = rest.join('\n').trim();
  if (!body) {
    // «Перевести Олю в «ЧО 22»? Права адміна буде знято…» — питання в заголовок, решта — пояснення.
    const mark = title.indexOf('?');
    if (mark > 0 && mark < title.length - 1) {
      body = title.slice(mark + 1).trim();
      title = title.slice(0, mark + 1).trim();
    }
  }
  const lines = body ? body.split('\n').map(line => line.trim()).filter(Boolean) : [];
  const bullets = lines.filter(line => line.startsWith('•')).map(line => line.replace(/^•\s*/, ''));
  const plain = lines.filter(line => !line.startsWith('•'));
  return { title, text: plain.join(' '), bullets };
}

/** Небезпечні дії (видалити, заблокувати, вимкнути…) — кнопка підтвердження червона. */
export function isDanger(title) {
  return /видал|заблок|вимкн|відключ|прибра|зняти|скинути|відхил|заверш/iu.test(title);
}

/** Розмітка діалогу M3: заголовок, пояснення, список, кнопки праворуч («Скасувати» — текстова). */
export function dialogHtml({ title, text = '', bullets = [], ok = 'Так', cancel = 'Скасувати', danger = false }) {
  return `<div class="m3-dialog" role="alertdialog" aria-modal="true" aria-labelledby="m3-dialog-title" aria-describedby="m3-dialog-text">
    <h2 id="m3-dialog-title">${esc(title)}</h2>
    <div id="m3-dialog-text">${text ? `<p>${esc(text)}</p>` : ''}${bullets.length ? `<ul>${bullets.map(item => `<li>${esc(item)}</li>`).join('')}</ul>` : ''}</div>
    <div class="m3-dialog__actions">
      <button type="button" class="text" data-answer="no">${esc(cancel)}</button>
      <button type="button" class="${danger ? 'danger' : 'primary'}" data-answer="yes">${esc(ok)}</button>
    </div>
  </div>`;
}

/**
 * Підтвердження діалогом M3 замість системного вікна браузера. Повертає true / false.
 * [question] — текст як для window.confirm або { title, text, bullets, ok, cancel, danger }.
 */
export function confirmDialog(question, options = {}) {
  const parts = typeof question === 'string' ? questionParts(question) : question;
  const spec = { danger: isDanger(parts.title), ...parts, ...options };
  return new Promise(resolve => {
    const wrap = document.createElement('div');
    wrap.className = 'm3-scrim';
    wrap.innerHTML = dialogHtml(spec);
    const before = document.activeElement;
    const done = answer => {
      wrap.classList.add('closing');
      setTimeout(() => wrap.remove(), 150);
      before?.focus?.();
      resolve(answer);
    };
    wrap.querySelector('[data-answer="yes"]').onclick = () => done(true);
    wrap.querySelector('[data-answer="no"]').onclick = () => done(false);
    wrap.onclick = event => { if (event.target === wrap) done(false); };
    wrap.onkeydown = event => {
      if (event.key === 'Escape') done(false);
      if (event.key === 'Tab') {
        // Фокус не виходить з діалогу.
        const buttons = [...wrap.querySelectorAll('button')];
        const index = buttons.indexOf(document.activeElement);
        event.preventDefault();
        buttons[(index + (event.shiftKey ? -1 : 1) + buttons.length) % buttons.length].focus();
      }
    };
    document.body.append(wrap);
    // Небезпечна дія — фокус на «Скасувати», щоб Enter випадково не підтвердив.
    wrap.querySelector(spec.danger ? '[data-answer="no"]' : '[data-answer="yes"]').focus();
  });
}

/**
 * Рядок налаштувань як у Google: іконка, назва, пояснення, перемикач праворуч.
 * Увесь рядок — <label>, тож натиснути можна будь-де.
 */
export function settingHtml({ id, icon = '', title, text = '', checked = false, disabled = false, note = '' }) {
  return `<label class="m3-setting${disabled ? ' disabled' : ''}" for="${esc(id)}">
    ${icon ? `<span class="m3-setting__icon">${icon}</span>` : ''}
    <span class="m3-setting__text"><b>${esc(title)}</b>${text ? `<small>${esc(text)}</small>` : ''}${note ? `<small class="m3-setting__note">${esc(note)}</small>` : ''}</span>
    <input type="checkbox" role="switch" id="${esc(id)}" ${checked ? 'checked' : ''} ${disabled ? 'disabled' : ''}>
  </label>`;
}
