-- Контроль безпеки з вебадмінки (адмін мережі; «Керівництво» — лише перегляд).
--
-- 1. «Онлайн зараз»: по кожному співробітнику — прив'язаний телефон, остання перевірка (застосунок
--    підтверджує пристрій кожні 30 с, тож це справжній час «в мережі»), IP, чи обов'язкова прив'язка.
-- 2. Обов'язкова прив'язка: для окремої людини (app.device_required) і для всієї мережі
--    (app.device_policy.enforce_all) — тепер з адмінки, а не лише з Dashboard; кожна зміна — у журнал.
-- 3. Винятки для браузера (app.device_exempt): вебадмінка ще не має прив'язки, тож адміни мережі,
--    які працюють з ПК, мають бути у винятках, інакше після ввімкнення втратять доступ.
--    Захист від самоблокування: увімкнути прив'язку «для себе» чи для мережі з браузера без
--    сесії пристрою не можна, поки ти сам не у винятках (для мережі — додаємо тебе автоматично).
-- 4. Входи у вебадмінку: подія session.web (браузер не має перевіреної сесії пристрою, тож
--    назва браузера — зі слів клієнта й так і позначена).

-- ---------- Подія входу у вебадмінку ----------

alter table public.security_events drop constraint if exists security_events_action_check;
alter table public.security_events add constraint security_events_action_check check (action in (
  'account.registered', 'account.profile_changed', 'account.access_changed',
  'printer.added', 'printer.changed', 'printer.removed',
  'device.paired', 'device.unpaired',
  'print.queued', 'print.status_changed', 'stock.imported',
  'session.allowed', 'session.denied', 'session.revoked', 'session.web'
));

-- Не частіше разу на 10 хв на обліковий запис: оновлення сторінки не засмічує журнал.
create function public.note_web_login(p_agent text default null) returns boolean
language plpgsql volatile security definer set search_path = '' as $$
declare
  me text := app.uid();
  v_shop text;
begin
  if not app.firebase_ok() or not app.is_approved() then return false; end if;
  if exists (select 1 from public.security_events
             where by_uid = me and action = 'session.web' and at > statement_timestamp() - interval '10 minutes') then
    return false;
  end if;
  select shop_id into v_shop from public.users where uid = me;
  insert into public.security_events (by_uid, action, target, shop_id, device, outcome)
  values (me, 'session.web', me, nullif(v_shop, ''),
          left('Браузер: ' || coalesce(app.device_label(p_agent), 'невідомий'), 80), 'web_admin');
  return true;
end $$;
revoke all on function public.note_web_login(text) from public, anon;
grant execute on function public.note_web_login(text) to authenticated;

-- ---------- «Онлайн зараз» і стан прив'язки ----------

create function public.security_live()
returns table (uid text, name text, shop_id text, shop text, job_title text, approved boolean, blocked boolean,
  super_admin boolean, device text, last_ip text, last_seen_at timestamptz, bound boolean, pending boolean,
  required boolean, exempt boolean, web_seen_at timestamptz)
language sql stable security definer set search_path = '' as $$
  select u.uid, u.name, u.shop_id, u.shop, u.job_title, u.approved, u.blocked, u.super_admin,
         b.device, host(b.last_ip), b.last_seen_at, b.uid is not null,
         exists (select 1 from app.device_enrollments e where e.uid = u.uid and e.purpose = 1 and e.status = 'pending'),
         app.device_required_for(u.uid),
         exists (select 1 from app.device_exempt x where x.uid = u.uid),
         (select max(e.at) from public.security_events e where e.by_uid = u.uid and e.action = 'session.web')
  from public.users u
  left join app.device_bindings b on b.uid = u.uid and b.purpose = 1
  where app.firebase_ok() and (app.is_super() or app.is_leadership())
  order by b.last_seen_at desc nulls last, u.name
$$;
revoke all on function public.security_live() from public, anon;
grant execute on function public.security_live() to authenticated;

create function public.security_policy()
returns table (enforce_all boolean, changed_at timestamptz, required_count integer, exempt_count integer, me_exempt boolean, me_device boolean)
language sql stable security definer set search_path = '' as $$
  select p.enforce_all, p.changed_at,
         (select count(*)::int from app.device_required),
         (select count(*)::int from app.device_exempt),
         exists (select 1 from app.device_exempt where uid = app.uid()),
         coalesce(app.device_session_valid(app.uid(), 1, app.device_session_header()), false)
  from app.device_policy p
  where app.firebase_ok() and (app.is_super() or app.is_leadership())
$$;
revoke all on function public.security_policy() from public, anon;
grant execute on function public.security_policy() to authenticated;

-- ---------- Керування (лише адмін мережі) ----------

create function app.require_super_admin() returns void
language plpgsql stable set search_path = '' as $$
begin
  if not app.firebase_ok() or not app.is_super() then
    raise exception 'network admin only' using errcode = '42501';
  end if;
end $$;
revoke execute on function app.require_super_admin() from public, anon, authenticated;

-- Чи працює той, хто викликає, з перевіреного телефону (а не з браузера).
create function app.caller_on_device() returns boolean
language sql stable security definer set search_path = '' as $$
  select coalesce(app.device_session_valid(app.uid(), 1, app.device_session_header()), false)
$$;
revoke execute on function app.caller_on_device() from public, anon, authenticated;

create function public.set_device_policy(p_enforce boolean) returns void
language plpgsql volatile security definer set search_path = '' as $$
begin
  perform app.require_super_admin();
  if p_enforce is null then raise exception 'enforce is required' using errcode = '22004'; end if;
  -- Вмикаючи з браузера, не замикаємо себе: адмін, що вмикає, потрапляє у винятки.
  if p_enforce and not app.caller_on_device()
     and not exists (select 1 from app.device_exempt where uid = app.uid()) then
    insert into app.device_exempt (uid, reason) values (app.uid(), 'Вебадмінка: адмін мережі, який увімкнув прив''язку');
    insert into public.admin_log (by_uid, action, target, details)
    values (app.uid(), 'device.exempt', app.uid(), jsonb_build_object('on', true, 'text', 'автоматично — щоб не втратити доступ з браузера'));
  end if;
  update app.device_policy set enforce_all = p_enforce, changed_at = now();
  insert into public.admin_log (by_uid, action, target, details)
  values (app.uid(), 'device.policy', 'network', jsonb_build_object('enforce_all', p_enforce));
end $$;
revoke all on function public.set_device_policy(boolean) from public, anon;
grant execute on function public.set_device_policy(boolean) to authenticated;

create function public.set_device_required(p_uid text, p_on boolean) returns void
language plpgsql volatile security definer set search_path = '' as $$
declare v_shop text;
begin
  perform app.require_super_admin();
  select shop_id into v_shop from public.users where uid = p_uid;
  if not found then raise exception 'no such user' using errcode = 'P0002'; end if;
  if p_on and p_uid = app.uid() and not app.caller_on_device() then
    raise exception 'would lock yourself out of the browser' using errcode = '42501';
  end if;
  if p_on then
    insert into app.device_required (uid) values (p_uid) on conflict do nothing;
  else
    delete from app.device_required where uid = p_uid;
  end if;
  insert into public.admin_log (by_uid, action, target, shop_id, details)
  values (app.uid(), 'device.required', p_uid, v_shop, jsonb_build_object('on', p_on));
end $$;
revoke all on function public.set_device_required(text, boolean) from public, anon;
grant execute on function public.set_device_required(text, boolean) to authenticated;

create function public.set_device_exempt(p_uid text, p_on boolean, p_reason text default null) returns void
language plpgsql volatile security definer set search_path = '' as $$
declare v_shop text;
begin
  perform app.require_super_admin();
  select shop_id into v_shop from public.users where uid = p_uid;
  if not found then raise exception 'no such user' using errcode = 'P0002'; end if;
  -- Зняти виняток із себе, сидячи в браузері при ввімкненій прив'язці, — означало б втратити доступ.
  if not p_on and p_uid = app.uid() and not app.caller_on_device()
     and (coalesce((select enforce_all from app.device_policy), false)
          or exists (select 1 from app.device_required where uid = p_uid)) then
    raise exception 'would lock yourself out of the browser' using errcode = '42501';
  end if;
  if p_on then
    insert into app.device_exempt (uid, reason)
    values (p_uid, coalesce(nullif(left(btrim(coalesce(p_reason, '')), 200), ''), 'Працює з вебадмінки'))
    on conflict (uid) do update set reason = excluded.reason;
  else
    delete from app.device_exempt where uid = p_uid;
  end if;
  insert into public.admin_log (by_uid, action, target, shop_id, details)
  values (app.uid(), 'device.exempt', p_uid, v_shop, jsonb_build_object('on', p_on, 'text', p_reason));
end $$;
revoke all on function public.set_device_exempt(text, boolean, text) from public, anon;
grant execute on function public.set_device_exempt(text, boolean, text) to authenticated;
