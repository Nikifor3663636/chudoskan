-- Журнал співробітника / експорт (team_log): той самий спосіб, що й staff_feed (20261209200000).
-- Стара версія брала всі події періоду (до 93 днів) з трьох журналів і для кожного рядка рахувала app.can_audit.
-- Тепер права рахуються один раз, кожен журнал віддає лише свої перші p_limit рядків по індексу, далі злиття.
-- Сигнатура, колонки, порядок (at desc, key) і права ті самі.

create or replace function public.team_log(p_from timestamptz, p_to timestamptz, p_uid text default null,
                                           p_before timestamptz default null, p_limit integer default 2000)
returns table (key text, at timestamptz, source text, kind text, uid text, name text, shop_id text,
               detail jsonb, ip text, device text)
language plpgsql stable security definer set search_path = '' as $$
#variable_conflict use_column
declare
  n      integer := least(greatest(coalesce(p_limit, 2000), 1), 5000);
  lo     timestamptz := p_from;
  hi     timestamptz := least(p_to, coalesce(p_before + interval '1 microsecond', p_to));
  whole  boolean;   -- уся мережа
  scope  text;      -- інакше лише цей магазин
  uids   text[];    -- співробітники магазину scope (для рядків без shop_id)
begin
  if not app.firebase_ok()
     or p_from is null or p_to is null or p_to <= p_from or p_to - p_from > interval '93 days' then
    return;
  end if;

  whole := app.is_super() or app.is_leadership();
  if not whole then
    -- Керуючий / старший з дозволом на журнал — лише свій магазин (як app.can_audit).
    select u.shop_id into scope from public.users u
    where u.uid = app.uid() and u.approved and u.audit_access and u.job_title in ('manager', 'senior')
      and coalesce(u.shop_id, '') <> '';
    if scope is null then
      return;
    end if;
    select coalesce(array_agg(u.uid), '{}') into uids from public.users u where u.shop_id = scope;
  end if;

  return query
  with feed as (
    (select 'a' || a.id as key, a.at, 'app'::text as source, a.kind, a.uid, a.shop_id, a.detail,
            host(a.ip) as ip, a.device
     from public.staff_activity a
     where a.at >= lo and a.at < hi
       and (p_uid is null or a.uid = p_uid)
       and (whole or a.shop_id = scope or (a.shop_id is null and a.uid = any(uids)))
     order by a.at desc, 'a' || a.id limit n)
    union all
    (select 's' || s.id, s.at, 'security'::text, s.action, s.by_uid, s.shop_id,
            jsonb_strip_nulls(jsonb_build_object('target', s.target, 'outcome', s.outcome)), host(s.ip), s.device
     from public.security_events s
     where s.at >= lo and s.at < hi
       and (p_uid is null or s.by_uid = p_uid)
       and (whole or s.shop_id = scope or (s.shop_id is null and s.by_uid = any(uids)))
     order by s.at desc, 's' || s.id limit n)
    union all
    (select 'l' || l.id, l.at, 'admin'::text, l.action, l.by_uid, l.shop_id,
            jsonb_strip_nulls(jsonb_build_object('target', l.target, 'details', l.details)), host(l.ip), l.device
     from public.admin_log l
     where l.at >= lo and l.at < hi
       and (p_uid is null or l.by_uid = p_uid)
       and (whole or l.shop_id = scope or (l.shop_id is null and l.by_uid = any(uids)))
     order by l.at desc, 'l' || l.id limit n)
  ),
  top as (
    select * from feed f order by f.at desc, f.key limit n
  )
  select t.key, t.at, t.source, t.kind, t.uid, u.name, t.shop_id, t.detail, t.ip, t.device
  from top t
  left join public.users u on u.uid = t.uid
  order by t.at desc, t.key;
end
$$;
revoke all on function public.team_log(timestamptz, timestamptz, text, timestamptz, integer) from public, anon;
grant execute on function public.team_log(timestamptz, timestamptz, text, timestamptz, integer) to authenticated;
