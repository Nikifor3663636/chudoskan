-- Приховані замовлення (перевірочні): не видно ні магазину, ні в історії, ні адміну мережі. Запис лишається в таблиці.
-- Повторна відправка з 1С ознаку не знімає. Функції — ті самі, додано лише «not hidden»; права зберігаються.
alter table public.store_orders add column hidden boolean not null default false;

update public.store_orders set hidden = true
 where uid = '8f398470-57e9-43c1-a05b-2cab742ff834' and number = 'TEST-1';

create or replace function public.admin_store_orders(p_shop text default null, p_status text default null,
                                          p_search text default null, p_offset integer default 0,
                                          p_limit integer default 30) returns jsonb
language plpgsql stable security definer set search_path = '' as $$
declare
  v_shop text := nullif(btrim(p_shop), '');
  v_status text := nullif(btrim(p_status), '');
  v_search text := nullif(lower(left(btrim(p_search), 100)), '');
  v_offset integer := greatest(coalesce(p_offset, 0), 0);
  v_limit integer := least(greatest(coalesce(p_limit, 30), 1), 100);
begin
  perform app.require_super_admin();
  if v_status is not null and v_status not in ('open', 'closed') then
    raise exception 'status: open or closed' using errcode = '22023';
  end if;

  return (
    with found as (
      select o.* from public.store_orders o
       where not o.hidden
         and (v_shop is null or o.shop_id = v_shop)
         and (v_status is null or (o.closed_at is null) = (v_status = 'open'))
         and (v_search is null or strpos(lower(o.number), v_search) > 0 or strpos(o.uid::text, v_search) > 0)
    ),
    page as (
      select * from found f order by f.created_at desc, f.uid desc offset v_offset limit v_limit
    ),
    shops as (
      select distinct on (o.shop_id) o.shop_id, o.store_code
        from public.store_orders o where not o.hidden order by o.shop_id, o.created_at desc
    )
    select jsonb_build_object(
      'total', (select count(*) from found),
      'shops', coalesce((
        select jsonb_agg(jsonb_build_object('shop_id', s.shop_id, 'store_code', s.store_code,
                                            'store', coalesce(t.name, ''), 'address', coalesce(h.address, ''))
                         order by length(s.store_code), s.store_code, s.shop_id)
          from shops s
          left join public.stores t on t.code = s.store_code
          left join public.shops h on h.id = s.shop_id), '[]'::jsonb),
      'orders', coalesce((
        select jsonb_agg(jsonb_build_object(
                 'uid', p.uid, 'number', p.number, 'shop_id', p.shop_id, 'store_code', p.store_code,
                 'store', coalesce(t.name, ''), 'address', coalesce(h.address, ''),
                 'paid', p.paid, 'total_kop', p.total_kop, 'comment', p.comment,
                 'created_at', p.created_at, 'sent_at', p.sent_at, 'received_at', p.received_at, 'closed_at', p.closed_at,
                 'lines', coalesce((
                   select jsonb_agg(jsonb_build_object(
                            'code', l.v ->> 'code', 'barcode', l.v ->> 'barcode', 'article', l.v ->> 'article',
                            'name', l.v ->> 'name', 'qty', l.v -> 'qty') order by l.n)
                     from jsonb_array_elements(p.lines) with ordinality l(v, n)), '[]'::jsonb))
               order by p.created_at desc, p.uid desc)
          from page p
          left join public.stores t on t.code = p.store_code
          left join public.shops h on h.id = p.shop_id), '[]'::jsonb))
  );
end $$;

create or replace function public.my_store_orders() returns jsonb
language plpgsql stable security definer set search_path = '' as $$
declare
  v_shop text;
  v_counts boolean := public.my_stock_counts();
begin
  select nullif(u.shop_id, '') into v_shop from public.users u where u.uid = app.uid() and u.approved and not u.blocked;
  if v_shop is null or not app.firebase_ok() then raise exception 'no shop' using errcode = '42501'; end if;
  if not exists (select 1 from public.store_orders o where o.shop_id = v_shop and not o.hidden) then return null; end if;
  return coalesce((
    select jsonb_agg(jsonb_build_object(
      'number', o.number, 'paid', o.paid, 'total_kop', o.total_kop, 'comment', o.comment,
      'store', coalesce(t.name, ''), 'address', coalesce(h.address, ''),
      'created', to_char(o.created_at at time zone 'Europe/Kyiv',
        case when (o.created_at at time zone 'Europe/Kyiv')::date = (now() at time zone 'Europe/Kyiv')::date
             then 'HH24:MI' else 'DD.MM "о" HH24:MI' end),
      'lines', (
        select jsonb_agg(jsonb_build_object(
          'code', l.v ->> 'code', 'name', l.v ->> 'name', 'qty', (l.v ->> 'qty')::int,
          'barcode', coalesce(nullif(l.v ->> 'barcode', ''), s.barcode, ''),
          'article', coalesce(nullif(l.v ->> 'article', ''), s.article, ''),
          -- Кому кількість не показуємо — лише «вистачає / менше, ніж треба / немає».
          'in_stock', case when s.n is null or v_counts then s.n
                           when s.n >= (l.v ->> 'qty')::int then (l.v ->> 'qty')::int
                           when s.n > 0 then (l.v ->> 'qty')::int - 1 else 0 end) order by l.n)
        from jsonb_array_elements(o.lines) with ordinality l(v, n)
        left join lateral (
          select t.barcode, t.article, floor(coalesce((t.q ->> o.store_code)::numeric, 0))::int as n
            from public.stock t where t.code = l.v ->> 'code'
           order by (t.barcode = l.v ->> 'barcode') desc, n desc, t.barcode limit 1) s on true)
      ) order by o.created_at, o.uid)
    from public.store_orders o
    left join public.stores t on t.code = o.store_code
    left join public.shops h on h.id = o.shop_id
    where o.shop_id = v_shop and not o.hidden and o.closed_at is null and o.received_at > now() - interval '3 days'
  ), '[]'::jsonb);
end $$;

create or replace function public.my_store_orders_history() returns jsonb
language plpgsql stable security definer set search_path = '' as $$
declare
  v_shop text;
begin
  select nullif(u.shop_id, '') into v_shop from public.users u where u.uid = app.uid() and u.approved and not u.blocked;
  if v_shop is null or not app.firebase_ok() then raise exception 'no shop' using errcode = '42501'; end if;
  return coalesce((
    select jsonb_agg(jsonb_build_object(
      'number', o.number, 'paid', o.paid, 'total_kop', o.total_kop, 'comment', o.comment,
      'store', coalesce(t.name, ''), 'address', coalesce(h.address, ''),
      'created', to_char(o.created_at at time zone 'Europe/Kyiv',
        case when (o.created_at at time zone 'Europe/Kyiv')::date = (now() at time zone 'Europe/Kyiv')::date
             then 'HH24:MI' else 'DD.MM "о" HH24:MI' end),
      'closed', to_char(o.closed_at at time zone 'Europe/Kyiv',
        case when (o.closed_at at time zone 'Europe/Kyiv')::date = (now() at time zone 'Europe/Kyiv')::date
             then 'HH24:MI' else 'DD.MM "о" HH24:MI' end),
      'lines', (
        select jsonb_agg(jsonb_build_object(
          'code', l.v ->> 'code', 'name', l.v ->> 'name', 'qty', (l.v ->> 'qty')::int, 'in_stock', null,
          'barcode', coalesce(nullif(l.v ->> 'barcode', ''), s.barcode, ''),
          'article', coalesce(nullif(l.v ->> 'article', ''), s.article, '')) order by l.n)
        from jsonb_array_elements(o.lines) with ordinality l(v, n)
        left join lateral (
          select k.barcode, k.article from public.stock k where k.code = l.v ->> 'code'
           order by (k.barcode = l.v ->> 'barcode') desc, k.barcode limit 1) s on true)
      ) order by o.gone_at desc, o.uid)
    from (
      select x.*, coalesce(x.closed_at, x.received_at + interval '3 days') as gone_at
        from public.store_orders x
       where x.shop_id = v_shop and not x.hidden and (x.closed_at is not null or x.received_at <= now() - interval '3 days')
         and coalesce(x.closed_at, x.received_at + interval '3 days') > now() - interval '14 days'
       order by gone_at desc, x.uid limit 200) o
    left join public.stores t on t.code = o.store_code
    left join public.shops h on h.id = o.shop_id
  ), '[]'::jsonb);
end $$;
