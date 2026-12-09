-- Стрічка дій: «canceling statement due to statement timeout».
-- Стара staff_feed брала ВСІ дії за 30 днів з трьох журналів, для кожного рядка окремо рахувала
-- app.can_audit і лише потім сортувала й обрізала до 300. З ~500 співробітниками це вже мільйони рядків.
-- Тепер: права рахуються один раз, кожен журнал віддає лише свої останні p_limit рядків по індексу (at desc),
-- далі злиття трьох коротких списків. Сигнатура, колонки й права ті самі.

create or replace function public.staff_feed(p_since timestamptz default null, p_shop text default null,
                                             p_uid text default null, p_limit integer default 200)
returns table (key text, at timestamptz, source text, kind text, uid text, name text, shop_id text,
               detail jsonb, ip text, device text)
language plpgsql stable security definer set search_path = '' as $$
#variable_conflict use_column
declare
  n      integer := least(greatest(coalesce(p_limit, 200), 1), 500);
  since  timestamptz := greatest(coalesce(p_since, '-infinity'::timestamptz), clock_timestamp() - interval '30 days');
  scope  text;      -- null = уся мережа
  uids   text[];    -- співробітники магазину scope (для рядків без shop_id)
begin
  if not app.firebase_ok() then
    return;
  end if;

  if app.is_super() or app.is_leadership() then
    scope := nullif(p_shop, '');
  else
    -- Керуючий / старший з дозволом на журнал — лише свій магазин (як app.can_audit).
    select u.shop_id into scope from public.users u
    where u.uid = app.uid() and u.approved and u.audit_access and u.job_title in ('manager', 'senior')
      and coalesce(u.shop_id, '') <> '';
    if scope is null or (p_shop is not null and p_shop <> scope) then
      return;
    end if;
  end if;

  if scope is not null then
    select coalesce(array_agg(u.uid), '{}') into uids from public.users u where u.shop_id = scope;
  end if;

  return query
  with feed as (
    (select 'a' || a.id as key, a.at, 'app'::text as source, a.kind, a.uid, a.shop_id, a.detail,
            host(a.ip) as ip, a.device
     from public.staff_activity a
     where a.at > since
       and (p_uid is null or a.uid = p_uid)
       and (scope is null or a.shop_id = scope or (a.shop_id is null and a.uid = any(uids)))
     order by a.at desc limit n)
    union all
    (select 's' || s.id, s.at, 'security'::text, s.action, s.by_uid, s.shop_id,
            jsonb_strip_nulls(jsonb_build_object('target', s.target, 'outcome', s.outcome)), host(s.ip), s.device
     from public.security_events s
     where s.at > since
       and (p_uid is null or s.by_uid = p_uid)
       and (scope is null or s.shop_id = scope or (s.shop_id is null and s.by_uid = any(uids)))
     order by s.at desc limit n)
    union all
    (select 'l' || l.id, l.at, 'admin'::text, l.action, l.by_uid, l.shop_id,
            jsonb_strip_nulls(jsonb_build_object('target', l.target, 'details', l.details)), host(l.ip), l.device
     from public.admin_log l
     where l.at > since
       and (p_uid is null or l.by_uid = p_uid)
       and (scope is null or l.shop_id = scope or (l.shop_id is null and l.by_uid = any(uids)))
     order by l.at desc limit n)
  ),
  top as (
    select * from feed f order by f.at desc limit n
  )
  select t.key, t.at, t.source, t.kind, t.uid, u.name, t.shop_id, t.detail, t.ip, t.device
  from top t
  left join public.users u on u.uid = t.uid
  order by t.at desc;
end
$$;
revoke all on function public.staff_feed(timestamptz, text, text, integer) from public, anon;
grant execute on function public.staff_feed(timestamptz, text, text, integer) to authenticated;
