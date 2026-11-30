-- Один телефон — один обліковий запис.
--
-- Застосунок надсилає шлюзу device_id = SHA-256 від Android ID. Android ID однаковий для всіх
-- облікових записів у нашому застосунку на цьому телефоні й не змінюється після перевстановлення
-- (змінюється лише після скидання телефону до заводських). Ключ прив'язки, навпаки, свій для кожного
-- облікового запису, тож без device_id другий обліковий запис на тому ж телефоні не відрізнити.
--
-- Правила:
-- 1. У прив'язках Android (purpose 1) телефон належить щонайбільше одному обліковому запису (унікальний індекс).
-- 2. Адмін мережі не підтвердить телефон, уже прив'язаний до іншого співробітника, — лише «Перенести сюди»,
--    що знімає прив'язку з попереднього (його сеанси завершуються).
-- 3. Перемикач app.device_policy.one_account_per_device (з адмінки): коли ввімкнено, шлюз не пускає з
--    телефону, прив'язаного до іншого облікового запису, і просить оновити застосунок, якщо той не
--    надсилає device_id. Вимкнено — лише видно, де на одному телефоні кілька облікових записів.
-- device_id приходить від застосунку, ключ якого підтверджено апаратною атестацією (змінений APK атестацію
-- не пройде), але сам device_id атестацією не підписаний — це обмеження й записано тут чесно.

alter table app.device_enrollments add column device_id text check (device_id is null or device_id ~ '^[0-9a-f]{64}$');
alter table app.device_bindings add column device_id text check (device_id is null or device_id ~ '^[0-9a-f]{64}$');
create unique index device_bindings_one_account on app.device_bindings (device_id) where purpose = 1 and device_id is not null;
alter table app.device_policy add column one_account_per_device boolean not null default false;

-- Хто вже тримає цей телефон (інший обліковий запис, прив'язка Android).
create function app.device_owner(p_device_id text, p_except text) returns text
language sql stable security definer set search_path = '' as $$
  select b.uid from app.device_bindings b
  where b.purpose = 1 and b.device_id = p_device_id and b.uid is distinct from p_except
  limit 1
$$;
revoke execute on function app.device_owner(text, text) from public, anon, authenticated;

-- ---------- Шлюз ----------

-- Перед відповіддю застосунку: null — можна далі; 'device_taken' — телефон прив'язаний до іншого;
-- 'update_app' — правило ввімкнено, а застосунок старий і не надсилає device_id.
create function app.android_device_gate(p_uid text, p_device_id text) returns text
language plpgsql stable security definer set search_path = '' as $$
begin
  if not coalesce((select one_account_per_device from app.device_policy), false) then return null; end if;
  if exists (select 1 from app.device_exempt where uid = p_uid) then return null; end if;
  if p_device_id is null or p_device_id !~ '^[0-9a-f]{64}$' then return 'update_app'; end if;
  if app.device_owner(p_device_id, p_uid) is not null then return 'device_taken'; end if;
  return null;
end $$;

-- Заявка: запам'ятати телефон (лише заявка, що очікує, лише цей ключ).
create function app.label_enrollment_device_id(p_uid text, p_purpose integer, p_key bytea, p_device_id text)
returns void language sql security definer set search_path = '' as $$
  update app.device_enrollments set device_id = p_device_id
  where uid = p_uid and purpose = p_purpose and public_key = p_key and status = 'pending'
    and p_device_id ~ '^[0-9a-f]{64}$'
$$;

-- Перевірена сесія: прив'язка, створена до оновлення застосунку, дізнається свій телефон.
-- Якщо телефон уже записаний за іншим обліковим записом — не перезаписуємо (видно в адмінці як конфлікт).
create function app.label_session_device_id(p_uid text, p_purpose integer, p_session uuid, p_device_id text)
returns void language plpgsql security definer set search_path = '' as $$
begin
  if p_device_id is null or p_device_id !~ '^[0-9a-f]{64}$' then return; end if;
  if app.device_owner(p_device_id, p_uid) is not null then
    update app.device_enrollments e set device_id = p_device_id
    from app.device_bindings b
    where b.uid = p_uid and b.purpose = p_purpose and e.uid = b.uid and e.purpose = b.purpose
      and e.public_key = b.public_key and e.device_id is null;
    return;
  end if;
  update app.device_bindings b set device_id = p_device_id
  from app.device_sessions s
  where s.id = p_session and s.generation = b.generation and b.uid = p_uid and b.purpose = p_purpose
    and s.expires_at > statement_timestamp() and b.device_id is distinct from p_device_id;
  update app.device_enrollments e set device_id = p_device_id
  from app.device_bindings b
  where b.uid = p_uid and b.purpose = p_purpose and e.uid = b.uid and e.purpose = b.purpose
    and e.public_key = b.public_key and e.device_id is distinct from p_device_id;
end $$;

revoke all on function app.android_device_gate(text, text),
  app.label_enrollment_device_id(text, integer, bytea, text),
  app.label_session_device_id(text, integer, uuid, text) from public, anon, authenticated, service_role;
grant execute on function app.android_device_gate(text, text),
  app.label_enrollment_device_id(text, integer, bytea, text),
  app.label_session_device_id(text, integer, uuid, text) to chudoscan_device_gateway;

-- ---------- Підтвердження в адмінці ----------

-- approve — як раніше, але не для телефону іншого співробітника; move — «Перенести сюди»:
-- зняти прив'язку з попереднього власника телефону й підтвердити цю заявку.
create or replace function public.decide_device_access(p_id uuid, p_action text)
returns boolean language plpgsql security definer set search_path = '' as $$
declare
  target app.device_enrollments%rowtype;
  owner text;
begin
  if not (app.firebase_ok() and app.is_super()) then return false; end if;
  select * into target from app.device_enrollments where id = p_id;
  if not found then return false; end if;
  perform 1 from public.users where uid = target.uid for update;
  select * into target from app.device_enrollments where id = p_id for update;
  if not found then return false; end if;

  if p_action in ('approve', 'move') and target.status = 'pending' then
    if not exists (select 1 from public.users where uid = target.uid and approved) then return false; end if;
    owner := case when target.purpose = 1 and target.device_id is not null then app.device_owner(target.device_id, target.uid) end;
    if owner is not null and p_action = 'approve' then
      raise exception 'device belongs to another account' using errcode = '23505', detail = owner;
    end if;
    if owner is not null then
      update app.device_enrollments set status = 'replaced' where uid = owner and purpose = 1 and status = 'approved';
      delete from app.device_bindings where uid = owner and purpose = 1;
      insert into public.security_events(by_uid, action, target, outcome)
      values (app.uid(), 'session.revoked', owner, 'device_moved_to:' || target.uid);
    end if;
    update app.device_enrollments set status = 'replaced'
    where uid = target.uid and purpose = target.purpose and status = 'approved';
    delete from app.device_bindings where uid = target.uid and purpose = target.purpose;
    insert into app.device_bindings(uid, purpose, public_key, device_id, device)
    values (target.uid, target.purpose, target.public_key, target.device_id, target.device);
    update app.device_enrollments set status = 'approved' where id = p_id;
  elsif p_action = 'block' and target.status in ('approved', 'pending') then
    delete from app.device_bindings where uid = target.uid and purpose = target.purpose and public_key = target.public_key;
    update app.device_enrollments set status = 'blocked' where id = p_id;
  else
    return false;
  end if;

  insert into public.security_events(by_uid, action, target, outcome)
  values (app.uid(), case when p_action = 'block' then 'session.revoked' else 'session.allowed' end,
    target.uid, case when p_action = 'block' then 'device_key_blocked' when owner is not null then 'device_moved' else 'device_key_approved' end);
  return true;
end
$$;
revoke all on function public.decide_device_access(uuid, text) from public, anon;
grant execute on function public.decide_device_access(uuid, text) to authenticated;

-- «Доступ пристроїв»: чий це телефон, якщо він уже прив'язаний до іншого.
create or replace view public.device_access with (security_barrier = true) as
select e.id, e.uid, u.name, e.purpose, e.status, e.requested_at,
  host(e.request_ip) as request_ip, host(b.last_ip) as last_ip, b.last_seen_at as seen_at,
  coalesce(b.device, e.device) as device,
  (exists (select 1 from app.device_required r where r.uid = e.uid)
    or (coalesce((select p.enforce_all from app.device_policy p), false) and u.approved
        and not exists (select 1 from app.device_exempt x where x.uid = e.uid))) as enforced,
  (select o.name from app.device_bindings ob join public.users o on o.uid = ob.uid
   where e.purpose = 1 and e.device_id is not null and ob.purpose = 1 and ob.device_id = e.device_id and ob.uid <> e.uid
   limit 1) as device_owner
from app.device_enrollments e
join public.users u on u.uid = e.uid
left join app.device_bindings b on b.uid = e.uid and b.purpose = e.purpose and b.public_key = e.public_key
where app.firebase_ok() and app.is_super();
revoke all on public.device_access from public, anon, authenticated;
grant select on public.device_access to authenticated;

-- ---------- Стан і перемикач (вебадмінка) ----------

drop function public.security_policy();
create function public.security_policy()
returns table (enforce_all boolean, changed_at timestamptz, required_count integer, exempt_count integer,
  me_exempt boolean, me_device boolean, one_account_per_device boolean, shared_devices integer)
language sql stable security definer set search_path = '' as $$
  select p.enforce_all, p.changed_at,
         (select count(*)::int from app.device_required),
         (select count(*)::int from app.device_exempt),
         exists (select 1 from app.device_exempt where uid = app.uid()),
         coalesce(app.device_session_valid(app.uid(), 1, app.device_session_header()), false),
         p.one_account_per_device,
         -- Телефони, з яких подавали заявки різні облікові записи (видно до ввімкнення правила).
         (select count(*)::int from (
            select device_id from app.device_enrollments
            where purpose = 1 and device_id is not null and status in ('approved', 'pending')
            group by device_id having count(distinct uid) > 1) shared)
  from app.device_policy p
  where app.firebase_ok() and (app.is_super() or app.is_leadership())
$$;
revoke all on function public.security_policy() from public, anon;
grant execute on function public.security_policy() to authenticated;

create function public.set_one_account_per_device(p_on boolean) returns void
language plpgsql volatile security definer set search_path = '' as $$
begin
  perform app.require_super_admin();
  if p_on is null then raise exception 'value is required' using errcode = '22004'; end if;
  update app.device_policy set one_account_per_device = p_on, changed_at = now();
  insert into public.admin_log (by_uid, action, target, details)
  values (app.uid(), 'device.oneAccount', 'network', jsonb_build_object('on', p_on));
end $$;
revoke all on function public.set_one_account_per_device(boolean) from public, anon;
grant execute on function public.set_one_account_per_device(boolean) to authenticated;

-- «Онлайн»: на цьому телефоні є ще інші облікові записи.
drop function public.security_live();
create function public.security_live()
returns table (uid text, name text, shop_id text, shop text, job_title text, approved boolean, blocked boolean,
  super_admin boolean, device text, last_ip text, last_seen_at timestamptz, bound boolean, pending boolean,
  required boolean, exempt boolean, web_seen_at timestamptz, shared_with text)
language sql stable security definer set search_path = '' as $$
  select u.uid, u.name, u.shop_id, u.shop, u.job_title, u.approved, u.blocked, u.super_admin,
         b.device, host(b.last_ip), b.last_seen_at, b.uid is not null,
         exists (select 1 from app.device_enrollments e where e.uid = u.uid and e.purpose = 1 and e.status = 'pending'),
         app.device_required_for(u.uid),
         exists (select 1 from app.device_exempt x where x.uid = u.uid),
         (select max(e.at) from public.security_events e where e.by_uid = u.uid and e.action = 'session.web'),
         (select string_agg(distinct o.name, ', ') from app.device_enrollments mine
            join app.device_enrollments other on other.device_id = mine.device_id and other.uid <> mine.uid
              and other.purpose = 1 and other.status in ('approved', 'pending')
            join public.users o on o.uid = other.uid
          where mine.uid = u.uid and mine.purpose = 1 and mine.device_id is not null and mine.status in ('approved', 'pending'))
  from public.users u
  left join app.device_bindings b on b.uid = u.uid and b.purpose = 1
  where app.firebase_ok() and (app.is_super() or app.is_leadership())
  order by b.last_seen_at desc nulls last, u.name
$$;
revoke all on function public.security_live() from public, anon;
grant execute on function public.security_live() to authenticated;
