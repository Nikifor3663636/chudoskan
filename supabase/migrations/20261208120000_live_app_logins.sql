-- «Онлайн і прив'язка»: вхід з iPhone / веб-версії застосунку (подія session.app) — пристрій, IP і час,
-- як у тих, хто працює з Android. Поля телефону (device, last_ip, last_seen_at) не змінюються.

create index if not exists security_events_app_login on public.security_events (by_uid, at desc)
  where action = 'session.app';

drop function public.security_live();
create function public.security_live()
returns table (uid text, name text, shop_id text, shop text, job_title text, approved boolean, blocked boolean,
  super_admin boolean, device text, last_ip text, last_seen_at timestamptz, bound boolean, pending boolean,
  required boolean, exempt boolean, web_seen_at timestamptz, shared_with text,
  app_device text, app_ip text, app_seen_at timestamptz)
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
         a.device, host(a.ip), a.at
  from public.users u
  left join app.device_bindings b on b.uid = u.uid and b.purpose = 1
  left join lateral (
    select e.device, e.ip, e.at from public.security_events e
    where e.by_uid = u.uid and e.action = 'session.app'
    order by e.at desc, e.id desc limit 1
  ) a on true
  where app.firebase_ok() and (app.is_super() or app.is_leadership())
  order by greatest(b.last_seen_at, a.at) desc nulls last, u.name
$$;
revoke all on function public.security_live() from public, anon;
grant execute on function public.security_live() to authenticated;
