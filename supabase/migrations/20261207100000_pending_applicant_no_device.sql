-- Нова анкета не бачила сама себе (07.12, веб): app.bind_new_user одразу ставить обов'язкову
-- прив'язку телефону, а прив'язати телефон можна лише після підтвердження анкети. Поки анкета
-- чекає, firebase_ok() був false — RLS ховав власний рядок, застосунок знову показував анкету,
-- а «Зберегти» падало з «new row violates row-level security policy firebase_only».
--
-- Тепер обов'язкова прив'язка діє з моменту підтвердження (і для заблокованих — як і раніше).
-- Непідтверджений співробітник і так нічого, крім своєї анкети, не бачить (is_approved у політиках).

create or replace function app.firebase_ok() returns boolean
language plpgsql stable security definer set search_path = '' as $$
declare
  subject text := app.uid();
  session uuid;
begin
  if not app.firebase_identity_ok() then return false; end if;
  if not app.device_required_for(subject) then return true; end if;
  if not exists (select 1 from public.users where uid = subject and (approved or blocked)) then return true; end if;
  session := app.device_session_header();
  if session is null then return false; end if;
  return app.device_session_valid(subject, 1, session) or app.device_session_valid(subject, 4, session);
end
$$;
