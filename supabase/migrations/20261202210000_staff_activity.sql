-- Стрічка дій співробітників у реальному часі (вебадмінка → «Стрічка дій»).
--
-- Застосунки (Android і веб-версія для iPhone) надсилають дії пакетами: скан, пошук, відкритий товар,
-- кошик, замовлення, друк цінника, відкритий екран. Сервер сам ставить хто (з токена), магазин,
-- IP і пристрій — клієнт їх не підробить. Зберігаються 30 днів.
-- Бачать: адмін мережі й керівництво — усю мережу; керуючий і старший продавець — свій магазин,
-- якщо власник дав «Журнал дій свого магазину» (app.can_audit).
-- Стрічка також показує вже наявні журнали: входи й події безпеки (security_events) і дії адмінів (admin_log).

create table public.staff_activity (
  id bigint generated always as identity primary key,
  at timestamptz not null default clock_timestamp(),
  uid text not null,
  shop_id text,
  kind text not null check (kind in (
    'scan', 'search', 'product', 'cart_add', 'cart_remove', 'cart_clear', 'order',
    'tag_print', 'stock', 'catalog', 'screen')),
  detail jsonb not null default '{}'::jsonb check (jsonb_typeof(detail) = 'object' and octet_length(detail::text) <= 1024),
  ip inet,
  device text check (device is null or char_length(device) <= 80)
);
create index staff_activity_at on public.staff_activity (at desc);
create index staff_activity_user on public.staff_activity (uid, at desc);
create index staff_activity_shop on public.staff_activity (shop_id, at desc);
-- Стрічка читає всі три журнали за часом.
create index if not exists security_events_at on public.security_events (at desc);
create index if not exists admin_log_at on public.admin_log (at desc);

alter table public.staff_activity enable row level security;
revoke all on public.staff_activity from public, anon, authenticated;
-- Лише читання через політику; запис — тільки public.log_staff_activity.
grant select on public.staff_activity to authenticated;
create policy staff_activity_read on public.staff_activity for select to authenticated
  using (app.firebase_ok() and app.can_audit(shop_id));

-- Одна дія з клієнта: { "kind": "scan", "d": { "code": "4820…" } }. Невідомий вид — пропускається.
-- Пакет до 50 дій; співробітник — щонайбільше 600 дій за 10 хвилин (решта мовчки відкидається).
create function public.log_staff_activity(p_events jsonb, p_device text default null) returns integer
language plpgsql volatile security definer set search_path = '' as $$
declare
  me text := app.uid();
  v_shop text;
  v_ip inet;
  v_device text;
  origin record;
  room integer;
  saved integer;
begin
  if not app.firebase_ok() or not app.is_approved() then return 0; end if;
  if p_events is null or jsonb_typeof(p_events) <> 'array' then return 0; end if;
  room := 600 - (select count(*) from public.staff_activity
                 where uid = me and at > clock_timestamp() - interval '10 minutes');
  if room <= 0 then return 0; end if;
  select shop_id into v_shop from public.users where uid = me;
  select * into origin from app.request_device();
  v_ip := coalesce(origin.ip, app.request_ip());
  v_device := coalesce(origin.device, app.device_label(p_device));

  insert into public.staff_activity (uid, shop_id, kind, detail, ip, device)
  select me, nullif(v_shop, ''), e ->> 'kind', app.activity_detail(e -> 'd'), v_ip, v_device
  from jsonb_array_elements(p_events) with ordinality as x(e, n)
  where n <= least(50, room)
    and jsonb_typeof(e) = 'object'
    and e ->> 'kind' in ('scan', 'search', 'product', 'cart_add', 'cart_remove', 'cart_clear', 'order',
                         'tag_print', 'stock', 'catalog', 'screen');
  get diagnostics saved = row_count;
  return saved;
end $$;
revoke all on function public.log_staff_activity(jsonb, text) from public, anon;
grant execute on function public.log_staff_activity(jsonb, text) to authenticated;

-- Подробиці дії: лише відомі поля, рядки до 120 символів без керівних символів, числа як є.
create function app.activity_detail(p jsonb) returns jsonb
language sql immutable set search_path = '' as $$
  select coalesce(jsonb_object_agg(k, case jsonb_typeof(v)
                                        when 'number' then v
                                        else to_jsonb(left(btrim(regexp_replace(v #>> '{}', '[[:cntrl:]]+', ' ', 'g')), 120))
                                      end), '{}'::jsonb)
  from jsonb_each(case when jsonb_typeof(p) = 'object' then p else '{}'::jsonb end) as t(k, v)
  where k in ('code', 'name', 'query', 'results', 'qty', 'mode', 'order', 'sum', 'count', 'format', 'screen', 'category', 'shop')
    and jsonb_typeof(v) in ('string', 'number')
$$;
revoke execute on function app.activity_detail(jsonb) from public, anon, authenticated;

-- Стрічка: нові записи після p_since (або останні p_limit), з усіх трьох журналів, лише видимі магазини.
-- source: 'app' — дія в застосунку, 'security' — вхід і безпека, 'admin' — дія в адмінці.
create function public.staff_feed(p_since timestamptz default null, p_shop text default null,
                                  p_uid text default null, p_limit integer default 200)
returns table (key text, at timestamptz, source text, kind text, uid text, name text, shop_id text,
               detail jsonb, ip text, device text)
language sql stable security definer set search_path = '' as $$
  with feed as (
    select 'a' || a.id as key, a.at, 'app' as source, a.kind, a.uid, a.shop_id, a.detail, host(a.ip) as ip, a.device
    from public.staff_activity a
    where (p_since is null or a.at > p_since) and a.at > clock_timestamp() - interval '30 days'
    union all
    select 's' || s.id, s.at, 'security', s.action, s.by_uid, s.shop_id,
           jsonb_strip_nulls(jsonb_build_object('target', s.target, 'outcome', s.outcome)), host(s.ip), s.device
    from public.security_events s
    where (p_since is null or s.at > p_since) and s.at > clock_timestamp() - interval '30 days'
    union all
    select 'l' || l.id, l.at, 'admin', l.action, l.by_uid, l.shop_id,
           jsonb_strip_nulls(jsonb_build_object('target', l.target, 'details', l.details)), host(l.ip), l.device
    from public.admin_log l
    where (p_since is null or l.at > p_since) and l.at > clock_timestamp() - interval '30 days'
  )
  select f.key, f.at, f.source, f.kind, f.uid, u.name, f.shop_id, f.detail, f.ip, f.device
  from feed f
  left join public.users u on u.uid = f.uid
  where app.firebase_ok()
    and app.can_audit(coalesce(f.shop_id, u.shop_id))
    and (p_shop is null or coalesce(f.shop_id, u.shop_id) = p_shop)
    and (p_uid is null or f.uid = p_uid)
  order by f.at desc
  limit least(greatest(coalesce(p_limit, 200), 1), 500)
$$;
revoke all on function public.staff_feed(timestamptz, text, text, integer) from public, anon;
grant execute on function public.staff_feed(timestamptz, text, text, integer) to authenticated;

-- 30 днів: старі дії видаляються щогодини.
create function app.staff_activity_trim() returns void
language sql volatile security definer set search_path = '' as $$
  delete from public.staff_activity where at < clock_timestamp() - interval '30 days'
$$;
revoke execute on function app.staff_activity_trim() from public, anon, authenticated;
select cron.schedule('staff-activity-trim', '17 * * * *', $$select app.staff_activity_trim()$$);
