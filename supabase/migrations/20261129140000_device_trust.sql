-- Прив'язка облікового запису до телефону для всіх співробітників, модель телефону й IP
-- у журналах. IP і модель беруться лише з серверної сесії пристрою (шлюз бачить IP
-- з'єднання, модель надсилає застосунок, ключ якого підтверджено апаратною атестацією).
-- Заголовки клієнта (X-Forwarded-For тощо) як і раніше не враховуються.

-- ---------- Назва пристрою ----------

-- «Samsung SM-A525F, Android 14, 3.3.22»: без керівних символів, не довше 80.
create function app.device_label(p text) returns text
language sql immutable set search_path = '' as $$
  select nullif(left(btrim(regexp_replace(coalesce(p, ''), '[[:cntrl:]]+', ' ', 'g')), 80), '')
$$;
revoke execute on function app.device_label(text) from public, anon, authenticated;

alter table app.device_enrollments
  add column device text check (device is null or char_length(device) <= 80);
alter table app.device_bindings
  add column device text check (device is null or char_length(device) <= 80),
  add column last_ip inet,
  add column last_seen_at timestamptz;
alter table app.device_sessions add column ip inet;
alter table public.security_events
  add column device text check (device is null or char_length(device) <= 80);
-- Клієнт пише в admin_log лише перелічені в GRANT колонки; ip і device заповнює тригер.
alter table public.admin_log
  add column ip inet,
  add column device text check (device is null or char_length(device) <= 80);

-- Останній вхід — з подій, записаних до цієї міграції.
update app.device_bindings b set last_ip = s.ip, last_seen_at = s.at
from (
  select distinct on (by_uid, outcome) by_uid, outcome, ip, at from public.security_events
  where action = 'session.allowed' and outcome like 'device_verified:%'
  order by by_uid, outcome, id desc
) s
where s.by_uid = b.uid and s.outcome = 'device_verified:' || b.generation::text;

-- Шлюз: модель телефону для нової заявки (лише заявка, що очікує, лише цей ключ).
create function app.label_device_enrollment(p_uid text, p_purpose integer, p_key bytea, p_device text)
returns void language sql security definer set search_path = '' as $$
  update app.device_enrollments set device = app.device_label(p_device)
  where uid = p_uid and purpose = p_purpose and public_key = p_key and status = 'pending'
$$;

-- Шлюз: модель телефону після перевіреного підпису (сесія має належати цьому запису).
create function app.label_device_session(p_uid text, p_purpose integer, p_session uuid, p_device text)
returns void language sql security definer set search_path = '' as $$
  update app.device_bindings b set device = coalesce(app.device_label(p_device), b.device)
  from app.device_sessions s
  where s.id = p_session and s.generation = b.generation and b.uid = p_uid and b.purpose = p_purpose
    and s.expires_at > statement_timestamp()
$$;

revoke all on function app.label_device_enrollment(text, integer, bytea, text),
  app.label_device_session(text, integer, uuid, text) from public, anon, authenticated, service_role;
grant execute on function app.label_device_enrollment(text, integer, bytea, text),
  app.label_device_session(text, integer, uuid, text) to chudoscan_device_gateway;

-- Застосунок підтверджує пристрій кожні 30 с. Подія «вхід» пишеться лише за нового IP
-- або раз на годину, щоб журнал не ріс на ~3 000 записів на телефон за добу.
create or replace function app.finish_device_challenge(p_uid text, p_purpose integer, p_nonce bytea, p_observed_ip inet)
returns uuid language plpgsql security definer set search_path = '' as $$
declare
  bound app.device_bindings%rowtype;
  new_session uuid;
begin
  select * into bound from app.device_bindings
    where uid = p_uid and purpose = p_purpose for update;
  if not found then return null; end if;
  delete from app.device_challenges where nonce = p_nonce and generation = bound.generation
    and expires_at > extract(epoch from clock_timestamp());
  if not found then return null; end if;
  delete from app.device_sessions where generation = bound.generation and expires_at <= clock_timestamp();
  insert into app.device_sessions(generation, expires_at, ip)
  values (bound.generation, clock_timestamp() + interval '5 minutes', p_observed_ip) returning id into new_session;
  update app.device_bindings set last_ip = p_observed_ip, last_seen_at = clock_timestamp()
    where uid = p_uid and purpose = p_purpose;
  if bound.last_seen_at is null or bound.last_seen_at < clock_timestamp() - interval '1 hour'
     or bound.last_ip is distinct from p_observed_ip then
    insert into public.security_events(by_uid, action, target, ip, device, outcome)
    values (p_uid, 'session.allowed', p_uid, p_observed_ip, bound.device,
      'device_verified:' || bound.generation::text);
  end if;
  return new_session;
end
$$;

-- ---------- Сесія пристрою поточного запиту ----------

create function app.device_session_header() returns uuid
language plpgsql stable set search_path = '' as $$
declare value text;
begin
  value := nullif(current_setting('request.headers', true), '')::jsonb ->> 'x-device-session';
  if value is null or value !~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$' then
    return null;
  end if;
  return value::uuid;
exception when others then
  return null;
end
$$;
revoke execute on function app.device_session_header() from public, anon, authenticated;

-- IP і модель з дійсної сесії пристрою того, хто робить запит; без сесії — порожньо.
create function app.request_device(out ip inet, out device text)
language sql stable security definer set search_path = '' as $$
  select s.ip, b.device from app.device_sessions s
  join app.device_bindings b using (generation)
  where s.id = app.device_session_header() and b.uid = app.uid()
    and s.expires_at > statement_timestamp()
$$;
revoke execute on function app.request_device() from public, anon, authenticated;

-- ---------- Обов'язкова прив'язка ----------

-- Перемикач для всієї мережі. Вмикається лише в Supabase Dashboard (SQL), коли шлюз
-- розгорнуто й випущено APK з ним: update app.device_policy set enforce_all = true;
create table app.device_policy (
  id boolean primary key default true check (id),
  enforce_all boolean not null default false,
  changed_at timestamptz not null default now()
);
insert into app.device_policy default values;

-- Винятки: облікові записи, з якими працюють у браузері (вебадмінка) до появи
-- прив'язки браузера. Лише в Dashboard, з причиною.
create table app.device_exempt (
  uid text primary key references public.users(uid) on delete cascade,
  reason text not null check (char_length(reason) between 3 and 200),
  added_at timestamptz not null default now()
);
revoke all on app.device_policy, app.device_exempt
  from public, anon, authenticated, service_role, chudoscan_device_gateway;

-- Прив'язка потрібна: пілотний список або всі підтверджені співробітники, крім винятків.
-- Непідтверджені й комп'ютери з «ЧудоСкан Друк» (їх немає в users) — без змін.
create function app.device_required_for(p_uid text) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (select 1 from app.device_required where uid = p_uid)
    or (coalesce((select enforce_all from app.device_policy), false)
        and exists (select 1 from public.users where uid = p_uid and approved)
        and not exists (select 1 from app.device_exempt where uid = p_uid))
$$;
revoke execute on function app.device_required_for(text) from public, anon, authenticated;

create or replace function app.firebase_ok() returns boolean
language plpgsql stable security definer set search_path = '' as $$
declare
  subject text := app.uid();
  session uuid;
begin
  if not app.firebase_identity_ok() then return false; end if;
  if not app.device_required_for(subject) then return true; end if;
  session := app.device_session_header();
  if session is null then return false; end if;
  return app.device_session_valid(subject, 1, session);
end
$$;

-- ---------- Журнали: IP і телефон ----------

create or replace function app.record_security_event() returns trigger
language plpgsql security definer set search_path = '' as $$
declare
  event_name text;
  record_id text;
  shop text;
  result text;
  origin record;
begin
  case tg_table_name
    when 'users' then
      record_id := new.uid;
      shop := new.shop_id;
      if tg_op = 'INSERT' then
        event_name := 'account.registered';
      elsif row(new.approved, new.admin, new.super_admin, new.stock_admin, new.shop_id)
          is distinct from row(old.approved, old.admin, old.super_admin, old.stock_admin, old.shop_id) then
        event_name := 'account.access_changed';
      elsif row(new.name, new.phone, new.region, new.shop)
          is distinct from row(old.name, old.phone, old.region, old.shop) then
        event_name := 'account.profile_changed';
      end if;
    when 'printers' then
      if tg_op = 'DELETE' then
        event_name := 'printer.removed'; record_id := old.id; shop := old.shop_id;
      else
        record_id := new.id; shop := new.shop_id;
        if tg_op = 'INSERT' then
          event_name := 'printer.added';
        elsif to_jsonb(new) - 'last_seen' - 'last_ok_by'
            is distinct from to_jsonb(old) - 'last_seen' - 'last_ok_by' then
          event_name := 'printer.changed';
        end if;
      end if;
    when 'devices' then
      if tg_op = 'DELETE' then
        event_name := 'device.unpaired'; record_id := old.uid; shop := old.shop_id;
      elsif tg_op = 'INSERT' then
        event_name := 'device.paired'; record_id := new.uid; shop := new.shop_id;
      elsif row(new.shop_id, new.approved_by, new.paired_at)
          is distinct from row(old.shop_id, old.approved_by, old.paired_at) then
        event_name := 'device.paired'; record_id := new.uid; shop := new.shop_id;
      end if;
    when 'print_jobs' then
      record_id := new.id::text; shop := new.shop_id; result := new.status;
      if tg_op = 'INSERT' then
        event_name := 'print.queued';
      elsif new.status is distinct from old.status then
        event_name := 'print.status_changed';
      end if;
    when 'stock_uploads' then
      record_id := new.id::text;
      if new.status = 'done' and (tg_op = 'INSERT' or old.status is distinct from 'done') then
        event_name := 'stock.imported';
      end if;
  end case;

  if event_name is not null then
    select * into origin from app.request_device();
    insert into public.security_events (by_uid, action, target, shop_id, ip, device, outcome)
    values (app.uid(), event_name, record_id, nullif(shop, ''), origin.ip, origin.device, result);
  end if;
  return null;
end
$$;

create function app.admin_log_origin() returns trigger
language plpgsql security definer set search_path = '' as $$
declare origin record;
begin
  select * into origin from app.request_device();
  new.ip := origin.ip;
  new.device := origin.device;
  return new;
end
$$;
revoke execute on function app.admin_log_origin() from public, anon, authenticated;
create trigger admin_log_origin before insert on public.admin_log
  for each row execute function app.admin_log_origin();

-- ---------- Вебадмінка: «Доступ пристроїв» ----------

create or replace view public.device_access with (security_barrier = true) as
select e.id, e.uid, u.name, e.purpose, e.status, e.requested_at,
  host(e.request_ip) as request_ip, host(b.last_ip) as last_ip, b.last_seen_at as seen_at,
  coalesce(b.device, e.device) as device,
  -- Те саме, що app.device_required_for: функції у view виконуються з правами клієнта, таблиці — власника.
  (exists (select 1 from app.device_required r where r.uid = e.uid)
    or (coalesce((select p.enforce_all from app.device_policy p), false) and u.approved
        and not exists (select 1 from app.device_exempt x where x.uid = e.uid))) as enforced
from app.device_enrollments e
join public.users u on u.uid = e.uid
left join app.device_bindings b on b.uid = e.uid and b.purpose = e.purpose and b.public_key = e.public_key
where app.firebase_ok() and app.is_super();

revoke all on public.device_access from public, anon, authenticated;
grant select on public.device_access to authenticated;

-- ---------- «Останній вхід» у «Співробітники» (20261129130000_staff_block) ----------
-- Подія session.allowed тепер пишеться раз на годину; точний час — у прив'язці телефону.
create or replace function public.staff_last_seen(p_uids text[])
returns table (uid text, seen_at timestamptz)
language sql stable security definer set search_path = '' as $$
  select u.uid,
         greatest(
           (select max(e.at) from public.security_events e
            where e.by_uid = u.uid and e.action = 'session.allowed'),
           (select max(b.last_seen_at) from app.device_bindings b where b.uid = u.uid))
  from public.users u
  where app.firebase_ok()
    and u.uid = any (p_uids[1:50])
    and app.can_manage(u.shop_id)
$$;
