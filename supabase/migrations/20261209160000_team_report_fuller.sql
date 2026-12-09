-- /team/: більше даних і швидше.
--  * Android пише вхід (session.allowed) лише з нового IP чи телефону, тож у більшості «Останній вхід / IP / пристрій» були порожні,
--    хоча дії є. Тепер віддаємо й останні IP і пристрій з будь-якої активності (last_seen_ip, last_seen_device).
--  * Посада з анкети (requested_job_title), якщо в users.job_title порожньо.
--  * Лічильники — одним проходом (group by) замість підзапиту на кожного співробітника: сторінка відкривалась ~15 с.
--  * Заходи (visits): кожен записаний вхід і кожен початок роботи після перерви понад 30 хв — час, IP, пристрій.
--    Android вхід майже не пише, тож без цього в більшості час заходів був би порожній.
--  * Останні відомі IP / пристрій / час узагалі (ever_*), щоб і в тих, хто за період не працював, не було порожньо.
-- Права ті самі: app.firebase_ok() і app.can_audit(shop_id).

drop function if exists public.team_report(timestamptz, timestamptz);
create function public.team_report(p_from timestamptz, p_to timestamptz)
returns table (uid text, name text, shop_id text, shop text, job_title text, approved boolean, blocked boolean,
               last_login_at timestamptz, last_login_ip text, last_login_device text, logins bigint,
               devices text, ips text, actions bigint, scans bigint, searches bigint, carts bigint, orders bigint,
               prints bigint, admin_actions bigint, first_at timestamptz, last_at timestamptz,
               requested_job_title text, last_seen_ip text, last_seen_device text,
               visit_count bigint, visits jsonb, ever_at timestamptz, ever_ip text, ever_device text)
language sql stable security definer set search_path = '' as $$
  with visible as (
    select u.uid, u.name, u.shop_id, u.shop, u.job_title, u.requested_job_title, u.approved, u.blocked
    from public.users u
    where app.firebase_ok() and app.can_audit(u.shop_id)
      and p_from is not null and p_to is not null and p_to > p_from and p_to - p_from <= interval '93 days'
  ),
  logins as (
    select s.by_uid as uid, s.at, s.ip, s.device
    from public.security_events s
    where s.action in ('session.app', 'session.web', 'session.allowed')
      and s.at >= p_from and s.at < p_to
      and s.by_uid in (select v.uid from visible v)
  ),
  acts as (
    select a.uid, a.at, a.kind, a.ip, a.device
    from public.staff_activity a
    where a.at >= p_from and a.at < p_to
      and a.uid in (select v.uid from visible v)
  ),
  admin as (
    select l.by_uid as uid, l.at, l.ip, l.device
    from public.admin_log l
    where l.at >= p_from and l.at < p_to
      and l.by_uid in (select v.uid from visible v)
  ),
  seen as (
    select x.uid, x.ip, x.device, x.at, true as is_login from logins x
    union all select a.uid, a.ip, a.device, a.at, false from acts a
    union all select d.uid, d.ip, d.device, d.at, false from admin d
  ),
  seen_gap as (
    select s.*, lag(s.at) over (partition by s.uid order by s.at) as prev from seen s
  ),
  visit_rows as (
    select g.uid, g.at, g.ip, g.device, row_number() over (partition by g.uid order by g.at desc) as rn
    from seen_gap g
    where g.is_login or g.prev is null or g.at - g.prev > interval '30 minutes'
  ),
  visit_agg as (
    select r.uid, count(*) as n,
           jsonb_agg(jsonb_build_object('at', r.at, 'ip', host(r.ip), 'device', r.device) order by r.at desc)
             filter (where r.rn <= 300) as list
    from visit_rows r group by r.uid
  ),
  login_agg as (select x.uid, count(*) as n from logins x group by x.uid),
  last_login as (select distinct on (x.uid) x.uid, x.at, x.ip, x.device from logins x order by x.uid, x.at desc),
  act_agg as (
    select a.uid, count(*) as n,
           count(*) filter (where a.kind = 'scan') as scans,
           count(*) filter (where a.kind in ('search', 'product', 'stock', 'catalog')) as searches,
           count(*) filter (where a.kind in ('cart_add', 'cart_remove', 'cart_clear')) as carts,
           count(*) filter (where a.kind = 'order') as orders,
           count(*) filter (where a.kind = 'tag_print') as prints
    from acts a group by a.uid
  ),
  admin_agg as (select d.uid, count(*) as n from admin d group by d.uid),
  seen_agg as (
    select s.uid,
           string_agg(distinct s.device, '; ' order by s.device) as devices,
           string_agg(distinct host(s.ip), '; ' order by host(s.ip)) as ips,
           min(s.at) as first_at, max(s.at) as last_at
    from seen s group by s.uid
  ),
  last_seen as (
    select distinct on (s.uid) s.uid, s.ip, s.device
    from seen s where s.ip is not null or s.device is not null
    order by s.uid, s.at desc
  )
  select v.uid, v.name, v.shop_id, v.shop, v.job_title, v.approved, v.blocked,
         ll.at, host(ll.ip), ll.device, coalesce(la.n, 0),
         sa.devices, sa.ips,
         coalesce(aa.n, 0), coalesce(aa.scans, 0), coalesce(aa.searches, 0), coalesce(aa.carts, 0),
         coalesce(aa.orders, 0), coalesce(aa.prints, 0), coalesce(da.n, 0),
         sa.first_at, sa.last_at,
         v.requested_job_title, host(ls.ip), ls.device,
         coalesce(va.n, 0), coalesce(va.list, '[]'::jsonb), ev.at, host(ev.ip), ev.device
  from visible v
  left join login_agg la on la.uid = v.uid
  left join last_login ll on ll.uid = v.uid
  left join act_agg aa on aa.uid = v.uid
  left join admin_agg da on da.uid = v.uid
  left join seen_agg sa on sa.uid = v.uid
  left join last_seen ls on ls.uid = v.uid
  left join visit_agg va on va.uid = v.uid
  -- Останнє відоме взагалі (до кінця періоду) — по індексах (uid, at desc), по одному рядку.
  left join lateral (
    select e.at, e.ip, e.device from (
      (select a.at, a.ip, a.device from public.staff_activity a
        where a.uid = v.uid and a.at < p_to and (a.ip is not null or a.device is not null) order by a.at desc limit 1)
      union all
      (select s.at, s.ip, s.device from public.security_events s
        where s.by_uid = v.uid and s.at < p_to and (s.ip is not null or s.device is not null) order by s.at desc limit 1)
    ) e order by e.at desc limit 1
  ) ev on true
  order by sa.last_at desc nulls last, v.name
$$;
revoke all on function public.team_report(timestamptz, timestamptz) from public, anon;
grant execute on function public.team_report(timestamptz, timestamptz) to authenticated;
