-- Нові співробітники — одразу з обов'язковою прив'язкою телефону (рішення власника 04.12).
--
-- Хто сам зареєструвався в застосунку (анкета: app.uid() = uid), потрапляє в app.device_required.
-- Після підтвердження анкети застосунок прив'язує свій телефон (Android — ключ у Keystore, iPhone —
-- ключ входу з Face ID), адмін мережі підтверджує його в «Доступ пристроїв» — і далі облікового
-- запису без цього телефону не відкрити. Новий телефон — знову лише з дозволу адміна мережі.
-- Наявні співробітники не змінюються; зняти чи поставити обов'язкову прив'язку окремій людині —
-- як і раніше, з вебадмінки (set_device_required).

create function app.bind_new_user() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  if app.uid() = new.uid then
    insert into app.device_required (uid) values (new.uid) on conflict do nothing;
  end if;
  return null;
end $$;
revoke all on function app.bind_new_user() from public, anon, authenticated, service_role;

create trigger users_bind_new_user after insert on public.users
  for each row execute function app.bind_new_user();
