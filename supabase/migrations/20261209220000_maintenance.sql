-- 1. «Технічна перерва»: адмін мережі вмикає її у вебадмінці — Android і веб-версія показують екран перерви,
--    а сервер не віддає даних нікому, крім адмінів мережі (вони перевіряють роботу) і комп'ютерів «ЧудоСкан Друк».
--    Перевірка — в app.firebase_ok(), тож закриває і таблиці (політика firebase_only), і функції, і старі версії застосунку.
-- 2. «Онлайн і прив'язка»: якщо телефон не прив'язано і входу з веб-версії не записано — пристрій і IP
--    з останньої дії співробітника (staff_activity), як на сторінці /team/.

alter table app.network_settings
  add column maintenance boolean not null default false,
  add column maintenance_text text check (maintenance_text is null or char_length(maintenance_text) <= 300),
  add column maintenance_at timestamptz;

-- Хто працює під час перерви: адмін мережі і комп'ютер друку (його uid — у public.devices).
create function app.maintenance_blocks(p_uid text) returns boolean
language sql stable security definer set search_path = '' as $$
  select coalesce((select s.maintenance from app.network_settings s), false)
     and not coalesce((select u.approved and u.super_admin from public.users u where u.uid = p_uid), false)
     and not exists (select 1 from public.devices d where d.uid = p_uid)
$$;
revoke all on function app.maintenance_blocks(text) from public, anon, authenticated;

create or replace function app.firebase_ok() returns boolean
language plpgsql stable security definer set search_path = '' as $$
declare
  subject text := app.uid();
  session uuid;
begin
  if not app.firebase_identity_ok() then return false; end if;
  if app.maintenance_blocks(subject) then return false; end if;
  if not app.device_required_for(subject) then return true; end if;
  if not exists (select 1 from public.users where uid = subject and (approved or blocked)) then return true; end if;
  session := app.device_session_header();
  if session is null then return false; end if;
  return app.device_session_valid(subject, 1, session) or app.device_session_valid(subject, 4, session);
end
$$;

-- Застосунок (і до входу): чи йде перерва, текст для екрана, чи мене вона не стосується (адмін мережі).
create function public.maintenance_state()
returns table (active boolean, message text, since timestamptz, bypass boolean)
language sql stable security definer set search_path = '' as $$
  select s.maintenance, s.maintenance_text, s.maintenance_at,
         s.maintenance and not app.maintenance_blocks(app.uid())
  from app.network_settings s
$$;
revoke all on function public.maintenance_state() from public;
grant execute on function public.maintenance_state() to anon, authenticated;

-- Вебадмінка: увімкнути / вимкнути; лише адмін мережі; кожна зміна — у журнал дій.
create function public.set_maintenance(p_on boolean, p_text text default null) returns void
language plpgsql volatile security definer set search_path = '' as $$
declare
  v_text text := nullif(btrim(coalesce(p_text, '')), '');
begin
  perform app.require_super_admin();
  if p_on is null then raise exception 'value is required' using errcode = '22004'; end if;
  if char_length(v_text) > 300 then raise exception 'text too long' using errcode = '22001'; end if;
  update app.network_settings
     set maintenance = p_on,
         maintenance_text = case when p_on then v_text else maintenance_text end,
         maintenance_at = case when p_on then now() else null end,
         changed_at = now(), changed_by = app.uid()
   where true;
  insert into public.admin_log (by_uid, action, target, details)
  values (app.uid(), 'network.maintenance', 'network', jsonb_build_object('on', p_on, 'text', v_text));
end $$;
revoke all on function public.set_maintenance(boolean, text) from public, anon;
grant execute on function public.set_maintenance(boolean, text) to authenticated;

-- «Онлайн»: + пристрій, IP і час останньої дії (seen_*).
drop function public.security_live();
create function public.security_live()
returns table (uid text, name text, shop_id text, shop text, job_title text, approved boolean, blocked boolean,
  super_admin boolean, device text, last_ip text, last_seen_at timestamptz, bound boolean, pending boolean,
  required boolean, exempt boolean, web_seen_at timestamptz, shared_with text,
  app_device text, app_ip text, app_seen_at timestamptz,
  seen_device text, seen_ip text, seen_at timestamptz)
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
          where mine.uid = u.uid and mine.purpose = 1 and mine.device_id is not null and mine.status in ('approved', 'pending')),
         a.device, host(a.ip), a.at,
         s.device, host(s.ip), s.at
  from public.users u
  left join app.device_bindings b on b.uid = u.uid and b.purpose = 1
  left join lateral (
    select e.device, e.ip, e.at from public.security_events e
    where e.by_uid = u.uid and e.action = 'session.app'
    order by e.at desc, e.id desc limit 1
  ) a on true
  left join lateral (
    select x.device, x.ip, x.at from public.staff_activity x
    where x.uid = u.uid and (x.ip is not null or x.device is not null)
    order by x.at desc limit 1
  ) s on true
  where app.firebase_ok() and (app.is_super() or app.is_leadership())
  order by greatest(b.last_seen_at, a.at, s.at) desc nulls last, u.name
$$;
revoke all on function public.security_live() from public, anon;
grant execute on function public.security_live() to authenticated;
