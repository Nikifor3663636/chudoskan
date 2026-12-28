// Встановлення на iPhone: iOS не дає сайту самому стати застосунком — додати на екран «Додому» може лише людина.
// Тому при першому відкритті посилання в браузері (а не з іконки) один раз показуємо меню з покроковою підказкою.
// Більше воно не з'являється (позначка в localStorage ставиться, щойно меню показано).

/** Як відкрито ЧудоСкан: "app" — з іконки або не iPhone/iPad (нічого не показуємо), "browser" — Safari чи інший
 *  браузер (можна додати на «Додому»), "inapp" — вбудований браузер месенджера (звідти додати не можна). */
function installMode(ua, standalone, platform, touchPoints) {
  ua = ua || "";
  const ios = /iPhone|iPad|iPod/.test(ua) || (platform === "MacIntel" && touchPoints > 1);
  if (!ios || standalone) return "app";
  // Вбудовані браузери: відомі застосунки або WebView без «Safari/» у userAgent (а це не Chrome/Firefox/Edge).
  if (/FBAN|FBAV|FB_IAB|Instagram|Line\/|Telegram|Viber|TikTok|musical_ly|Snapchat|GSA\//.test(ua)) return "inapp";
  if (!/Safari\//.test(ua) && !/CriOS|FxiOS|EdgiOS/.test(ua)) return "inapp";
  return "browser";
}

/**
 * Адреса, що з вбудованого браузера (Telegram, Viber, Instagram…) одразу відкриває цю сторінку в Safari:
 * x-safari-https://… — iOS 17+. Не iPhone/iPad, старіша iOS чи не http(s) — null (кнопку не показуємо).
 */
function safariUrl(href, ua) {
  if (!/^https?:\/\//.test(href || "") || iosMajor(ua) < 17) return null;
  return "x-safari-" + href;
}

/** Версія iOS (лише головна): 26; невідома — 0. Safari 26+ пише в userAgent застиглу «OS 18_7», а справжню
 *  версію видає Version/26. */
function iosMajor(ua) {
  const os = / OS (\d+)_/.exec(ua || "");
  const safari = /Version\/(\d+)/.exec(ua || "");
  if (safari && Number(safari[1]) >= 26) return Number(safari[1]);
  return os ? Number(os[1]) : 0;
}

const SHARE_ICON = '<svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M12 3v12M8 7l4-4 4 4"/><path d="M7 10H5.5A1.5 1.5 0 0 0 4 11.5v8A1.5 1.5 0 0 0 5.5 21h13a1.5 1.5 0 0 0 1.5-1.5v-8a1.5 1.5 0 0 0-1.5-1.5H17"/></svg>';
const ADD_ICON = '<svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><rect x="3.5" y="3.5" width="17" height="17" rx="4"/><path d="M12 8v8M8 12h8"/></svg>';
const MORE_ICON = '<svg viewBox="0 0 24 24" width="22" height="22" fill="currentColor"><circle cx="6" cy="12" r="1.8"/><circle cx="12" cy="12" r="1.8"/><circle cx="18" cy="12" r="1.8"/></svg>';

/** Кроки підказки: [{icon, text}]. */
function installSteps(mode, ua) {
  ua = ua || "";
  if (mode === "inapp") {
    return [
      { icon: MORE_ICON, text: "Натисніть «⋯» або значок браузера вгорі чи внизу екрана." },
      { icon: SHARE_ICON, text: "Оберіть «Відкрити в Safari» (або «Відкрити в браузері»)." },
      { icon: ADD_ICON, text: "У Safari з'явиться це ж меню — додайте ЧудоСкан на екран «Додому»." },
    ];
  }
  const other = /CriOS|FxiOS|EdgiOS/.test(ua);
  const first = other
    ? "Натисніть «Поділитися» у рядку адреси."
    : iosMajor(ua) >= 26
      ? "Натисніть «⋯» внизу праворуч, потім «Поділитися»."
      : "Натисніть «Поділитися» на панелі внизу (на iPad — вгорі).";
  return [
    { icon: other || iosMajor(ua) < 26 ? SHARE_ICON : MORE_ICON, text: first },
    { icon: ADD_ICON, text: "Прокрутіть і оберіть «На екран „Додому“» (якщо немає — «Ще»)." },
    { icon: "<b>✓</b>", text: "Натисніть «Додати» й надалі відкривайте ЧудоСкан з іконки на екрані «Додому»." },
  ];
}

if (typeof module === "object" && module.exports) {
  module.exports = { installMode, installSteps, iosMajor, safariUrl };
}

if (typeof window === "object" && typeof document === "object") (function () {
  const standalone = navigator.standalone === true || (!!window.matchMedia && matchMedia("(display-mode: standalone)").matches);
  const detected = installMode(navigator.userAgent, standalone, navigator.platform, navigator.maxTouchPoints);
  const show = (mode) => {
    const old = document.getElementById("install");
    if (old) old.remove();
    const box = document.createElement("div");
    box.id = "install";
    box.setAttribute("role", "dialog");
    box.setAttribute("aria-modal", "true");
    const title = mode === "inapp" ? "ЧудоСкан працює й тут" : "Встановіть ЧудоСкан на iPhone";
    const lead = mode === "inapp"
      ? "А щоб він відкривався з іконки на екрані «Додому», відкрийте посилання в Safari."
      : "Так він відкриватиметься як застосунок — на весь екран, з іконки, без рядка браузера.";
    const safari = mode === "inapp" && detected === "inapp" ? safariUrl(location.href, navigator.userAgent) : null;
    box.innerHTML =
      '<div class="sheet">' +
        '<div class="head"><img src="apple-touch-icon.png" alt=""><div><b>' + title + '</b><p>' + lead + '</p></div></div>' +
        '<ol>' + installSteps(mode, navigator.userAgent).map((s) => '<li><span class="ic">' + s.icon + '</span><span>' + s.text + '</span></li>').join("") + '</ol>' +
        '<div class="actions">' +
          (mode === "inapp" && safari ? '<a class="safari" href="' + safari + '">Відкрити в Safari</a>' : '') +
          (mode === "inapp" ? '<button type="button" class="copy">Скопіювати посилання</button>' : '') +
          '<button type="button" class="later">' + (mode === "inapp" ? "Продовжити тут" : "Зрозуміло") + '</button>' +
        '</div>' +
      '</div>';
    try { localStorage.setItem("chudo_install_seen", "1"); } catch (e) {}
    box.querySelector(".later").addEventListener("click", () => box.remove());
    const copy = box.querySelector(".copy");
    if (copy) copy.addEventListener("click", () => {
      const done = () => { copy.textContent = "Скопійовано — вставте в Safari"; };
      if (navigator.clipboard && navigator.clipboard.writeText) navigator.clipboard.writeText(location.href).then(done, () => {});
    });
    document.body.appendChild(box);
  };
  // Банер «iPhone: відкрили з месенджера?» на вході й в анкеті — показати підказку ще раз будь-коли.
  // Не на iPhone — як для месенджера: «Відкрити в Safari», потім «На екран „Додому“».
  globalThis.chudoInstallHint = () => show(detected === "app" ? "inapp" : detected);
  if (detected === "app") return;
  let seen = false;
  try { seen = localStorage.getItem("chudo_install_seen") === "1"; } catch (e) {}
  if (seen) return;
  const first = () => show(detected);
  if (document.body) first(); else document.addEventListener("DOMContentLoaded", first);
})();
