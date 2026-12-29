-- Замовлення з 1С у вебадмінці: лише перегляд і лише адміну мережі.
-- Таблиця store_orders лишається закритою. Тут видно всі замовлення: відкриті й закриті, без межі в 3 дні.
-- Залишків товарів не віддаємо — лише те, що прислала 1С.

create index store_orders_created on public.store_orders (created_at desc, uid desc);

-- p_shop — shops.id; p_status — open | closed | null (усі); p_search — частина номера або uid.
-- {total, shops: [{shop_id, store_code, store, address}], orders: [...]} — від нових до старих.
create function public.admin_store_orders(p_shop text default null, p_status text default null,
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
       where (v_shop is null or o.shop_id = v_shop)
         and (v_status is null or (o.closed_at is null) = (v_status = 'open'))
         and (v_search is null or strpos(lower(o.number), v_search) > 0 or strpos(o.uid::text, v_search) > 0)
    ),
    page as (
      select * from found f order by f.created_at desc, f.uid desc offset v_offset limit v_limit
    ),
    shops as (
      select distinct on (o.shop_id) o.shop_id, o.store_code
        from public.store_orders o order by o.shop_id, o.created_at desc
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
revoke all on function public.admin_store_orders(text, text, text, integer, integer) from public, anon;
grant execute on function public.admin_store_orders(text, text, text, integer, integer) to authenticated;
