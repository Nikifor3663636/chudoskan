-- Сторінка для керівництва (/team/): усі співробітники за період — входи, IP, пристрої, дії; експорт в Excel.
--
-- Нових даних не збираємо: читаємо те, що вже пишуть застосунки й сервер —
--   staff_activity (дії в застосунках, 30 днів), security_events (входи й безпека), admin_log (дії в адмінці).
-- Вхід = подія session.app (iPhone / веб), session.web (вебадмінка) або session.allowed (Android, підтверджений телефон).
-- Бачать: адмін мережі й керівництво — усю мережу; керуючий і заступник з «Журналом дій свого магазину» — свій магазин
-- (та сама app.can_audit, що й у «Стрічці дій»).

-- Зведення: один рядок на співробітника, лічильники за [p_from, p_to).
create function public.team_report(p_from timestamptz, p_to timestamptz)
returns table (uid text, name text, shop_id text, shop text, job_title text, approved boolean, blocked boolean,
               last_login_at timestamptz, last_login_ip text, last_login_device text, logins bigint,
               devices text, ips text, actions bigint, scans bigint, searches bigint, carts bigint, orders bigint,
               prints bigint, admin_actions bigint, first_at timestamptz, last_at timestamptz)
language sql stable security definer set search_path = '' as $$
  with visible as (
    select u.uid, u.name, u.shop_id, u.shop, u.job_title, u.approved, u.blocked
    from public.users u
    where app.firebase_ok() and app.can_audit(u.shop_id)
  ),
  logins as (
    select s.by_uid as uid, s.at, s.ip, s.device
    from public.security_events s
    where s.action in ('session.app', 'session.web', 'session.allowed')
      and s.at >= p_from and s.at < p_to
      and s.by_uid in (select uid from visible)
  ),
  acts as (
    select a.uid, a.at, a.kind, a.ip, a.device
    from public.staff_activity a
    where a.at >= p_from and a.at < p_to
      and a.uid in (select uid from visible)
  ),
  admin as (
    select l.by_uid as uid, l.at, l.ip, l.device
    from public.admin_log l
    where l.at >= p_from and l.at < p_to
      and l.by_uid in (select uid from visible)
  ),
  seen as (
    select x.uid, x.ip, x.device, x.at from logins x
    union all select a.uid, a.ip, a.device, a.at from acts a
    union all select d.uid, d.ip, d.device, d.at from admin d
  )
  select v.uid, v.name, v.shop_id, v.shop, v.job_title, v.approved, v.blocked,
         last_login.at, host(last_login.ip), last_login.device,
         (select count(*) from logins x where x.uid = v.uid),
         (select string_agg(dev, '; ' order by dev) from (select distinct s.device as dev from seen s
            where s.uid = v.uid and s.device is not null) t),
         (select string_agg(ip, '; ' order by ip) from (select distinct host(s.ip) as ip from seen s
            where s.uid = v.uid and s.ip is not null) t),
         (select count(*) from acts a where a.uid = v.uid),
         (select count(*) from acts a where a.uid = v.uid and a.kind = 'scan'),
         (select count(*) from acts a where a.uid = v.uid and a.kind in ('search', 'product', 'stock', 'catalog')),
         (select count(*) from acts a where a.uid = v.uid and a.kind in ('cart_add', 'cart_remove', 'cart_clear')),
         (select count(*) from acts a where a.uid = v.uid and a.kind = 'order'),
         (select count(*) from acts a where a.uid = v.uid and a.kind = 'tag_print'),
         (select count(*) from admin d where d.uid = v.uid),
         (select min(s.at) from seen s where s.uid = v.uid),
         (select max(s.at) from seen s where s.uid = v.uid)
  from visible v
  left join lateral (
    select x.at, x.ip, x.device from logins x where x.uid = v.uid order by x.at desc limit 1
  ) last_login on true
  where p_from is not null and p_to is not null and p_to > p_from and p_to - p_from <= interval '93 days'
  order by (select max(s.at) from seen s where s.uid = v.uid) desc nulls last, v.name
$$;
revoke all on function public.team_report(timestamptz, timestamptz) from public, anon;
grant execute on function public.team_report(timestamptz, timestamptz) to authenticated;

-- Усі події за період (для картки співробітника й експорту): як staff_feed, але з межами й сторінками.
-- Сторінки — від нових до старих: наступна сторінка — p_before = час останнього рядка (повтори відкидає клієнт за key).
create function public.team_log(p_from timestamptz, p_to timestamptz, p_uid text default null,
                                p_before timestamptz default null, p_limit integer default 2000)
returns table (key text, at timestamptz, source text, kind text, uid text, name text, shop_id text,
               detail jsonb, ip text, device text)
language sql stable security definer set search_path = '' as $$
  with bounds as (
    select p_from as lo, least(p_to, coalesce(p_before + interval '1 microsecond', p_to)) as hi
  ),
  feed as (
    select 'a' || a.id as key, a.at, 'app' as source, a.kind, a.uid, a.shop_id, a.detail, host(a.ip) as ip, a.device
    from public.staff_activity a, bounds b
    where a.at >= b.lo and a.at < b.hi and (p_uid is null or a.uid = p_uid)
    union all
    select 's' || s.id, s.at, 'security', s.action, s.by_uid, s.shop_id,
           jsonb_strip_nulls(jsonb_build_object('target', s.target, 'outcome', s.outcome)), host(s.ip), s.device
    from public.security_events s, bounds b
    where s.at >= b.lo and s.at < b.hi and (p_uid is null or s.by_uid = p_uid)
    union all
    select 'l' || l.id, l.at, 'admin', l.action, l.by_uid, l.shop_id,
           jsonb_strip_nulls(jsonb_build_object('target', l.target, 'details', l.details)), host(l.ip), l.device
    from public.admin_log l, bounds b
    where l.at >= b.lo and l.at < b.hi and (p_uid is null or l.by_uid = p_uid)
  )
  select f.key, f.at, f.source, f.kind, f.uid, u.name, f.shop_id, f.detail, f.ip, f.device
  from feed f
  left join public.users u on u.uid = f.uid
  where app.firebase_ok()
    and p_from is not null and p_to is not null and p_to > p_from and p_to - p_from <= interval '93 days'
    and app.can_audit(coalesce(f.shop_id, u.shop_id))
  order by f.at desc, f.key
  limit least(greatest(coalesce(p_limit, 2000), 1), 5000)
$$;
revoke all on function public.team_log(timestamptz, timestamptz, text, timestamptz, integer) from public, anon;
grant execute on function public.team_log(timestamptz, timestamptz, text, timestamptz, integer) to authenticated;

-- Вхід на сторінку: хто я і що мені видно. Немає прав — see = 'none'.
create function public.team_access() returns text
language sql stable security definer set search_path = '' as $$
  select case
    when not app.firebase_ok() then 'none'
    when app.is_super() or app.is_leadership() then 'network'
    when coalesce((select u.approved and u.audit_access and u.job_title in ('manager', 'senior') and coalesce(u.shop_id, '') <> ''
                   from public.users u where u.uid = app.uid()), false) then 'shop'
    else 'none'
  end
$$;
revoke all on function public.team_access() from public, anon;
grant execute on function public.team_access() to authenticated;

-- Хто дивився звіт — у журнал дій адмінки (видно в «Стрічці дій»): раз на 10 хвилин.
create function public.note_team_view() returns void
language plpgsql volatile security definer set search_path = '' as $$
declare
  me text := app.uid();
begin
  if public.team_access() = 'none' then return; end if;
  if exists (select 1 from public.admin_log where by_uid = me and action = 'team.view'
             and at > statement_timestamp() - interval '10 minutes') then
    return;
  end if;
  insert into public.admin_log (by_uid, action, target, shop_id, details)
  values (me, 'team.view', me, (select nullif(shop_id, '') from public.users where uid = me), '{}'::jsonb);
end $$;
revoke all on function public.note_team_view() from public, anon;
grant execute on function public.note_team_view() to authenticated;
