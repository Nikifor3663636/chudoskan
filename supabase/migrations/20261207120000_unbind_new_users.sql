-- Скасування правила від 04.12 (рішення власника 07.12): нові співробітники більше не отримують
-- обов'язкову прив'язку телефону при реєстрації. Підтверджені без прив'язаного телефону не могли увійти:
-- RLS ховав їхній рядок, веб показував анкету знову, а «Зберегти» падало з firebase_only.
--
-- Знімаємо й те, що правило вже поставило: зареєстровані з 04.12, кому прив'язку не вмикав адмін
-- (у журналі немає device.required). Вручну ввімкнене адміном лишається; вмикати окремим людям —
-- як і раніше, з вебадмінки (set_device_required).

drop trigger users_bind_new_user on public.users;
drop function app.bind_new_user();

delete from app.device_required r
  using public.users u
  where u.uid = r.uid
    and u.created_at >= '2026-12-04'
    and not exists (select 1 from public.admin_log l where l.action = 'device.required' and l.target = r.uid);