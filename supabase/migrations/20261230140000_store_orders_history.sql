-- Історія замовлень мого магазину за 14 днів: закриті 1С і ті, що зникли через 3 дні без закриття. Від останніх, до 200.
-- Поля — як у my_store_orders, ще closed (час закриття; null — не закрито); залишків тут немає.
create function public.my_store_orders_history() returns jsonb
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
       where x.shop_id = v_shop and (x.closed_at is not null or x.received_at <= now() - interval '3 days')
         and coalesce(x.closed_at, x.received_at + interval '3 days') > now() - interval '14 days'
       order by gone_at desc, x.uid limit 200) o
    left join public.stores t on t.code = o.store_code
    left join public.shops h on h.id = o.shop_id
  ), '[]'::jsonb);
end $$;
revoke all on function public.my_store_orders_history() from public, anon;
grant execute on function public.my_store_orders_history() to authenticated;
