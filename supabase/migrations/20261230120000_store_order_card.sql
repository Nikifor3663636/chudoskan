-- Картка замовлення: my_store_orders повертає ще назву складу (store) і адресу магазину (address). Решта — без змін.
create or replace function public.my_store_orders() returns jsonb
language plpgsql stable security definer set search_path = '' as $$
declare
  v_shop text;
  v_counts boolean := public.my_stock_counts();
begin
  select nullif(u.shop_id, '') into v_shop from public.users u where u.uid = app.uid() and u.approved and not u.blocked;
  if v_shop is null or not app.firebase_ok() then raise exception 'no shop' using errcode = '42501'; end if;
  if not exists (select 1 from public.store_orders o where o.shop_id = v_shop) then return null; end if;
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
    where o.shop_id = v_shop and o.closed_at is null and o.received_at > now() - interval '3 days'
  ), '[]'::jsonb);
end $$;
