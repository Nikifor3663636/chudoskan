-- Інтернет-замовлення, етап 1: 1С надсилає (Edge Function orders) → магазин бачить, що зібрати.
-- Назад у 1С нічого не йде: продавець збирає й оформлює замовлення у 1С, як зараз.
-- Таблиця закрита: лише функції нижче. Імені й телефону покупця не зберігаємо.

create table public.store_orders (
  uid         uuid primary key,
  number      text not null check (length(number) between 1 and 40),
  store_code  text not null check (length(store_code) <= 40),
  shop_id     text not null references public.shops (id) on delete cascade,
  paid        boolean,
  total_kop   bigint check (total_kop >= 0),
  comment     text not null default '' check (length(comment) <= 1000),
  -- [{code, barcode, article, name, qty}] у порядку 1С.
  lines       jsonb not null check (jsonb_typeof(lines) = 'array'),
  created_at  timestamptz not null,
  sent_at     timestamptz not null,
  received_at timestamptz not null default now(),
  closed_at   timestamptz
);
create index store_orders_shop on public.store_orders (shop_id, received_at desc);
alter table public.store_orders enable row level security;
revoke all on public.store_orders from public, anon, authenticated;

-- Повідомлення з 1С: order.upsert — нове або змінене, order.closed — оформлено чи скасовано.
-- created | updated | closed | stale (новіше вже отримано) | unknown (закриття невідомого).
-- Помилка в даних — 22023 із зрозумілим текстом; магазин не знайдено — P0002.
create function public.store_order_receive(p jsonb) returns text
language plpgsql volatile security definer set search_path = '' as $$
declare
  v_type text := p ->> 'event_type';
  v_order jsonb := p -> 'order';
  v_items jsonb := p -> 'items';
  v_uid uuid := (p #>> '{order,uid}')::uuid;
  v_sent timestamptz := (p ->> 'sent_at')::timestamptz;
  v_store text := btrim(p #>> '{order,store_code}');
  v_old public.store_orders;
  v_shops text[];
  v_bad bigint;
begin
  if v_type is null or v_type not in ('order.upsert', 'order.closed') then
    raise exception 'event_type: order.upsert or order.closed' using errcode = '22023';
  end if;
  if v_uid is null then raise exception 'order.uid is required' using errcode = '22023'; end if;
  if v_sent is null then raise exception 'sent_at is required' using errcode = '22023'; end if;
  -- Помилковий час із майбутнього заблокував би всі наступні оновлення.
  if v_sent > now() + interval '1 hour' then raise exception 'sent_at is in the future' using errcode = '22023'; end if;

  -- Одночасні відправки одного замовлення — по черзі.
  perform pg_advisory_xact_lock(hashtextextended(v_uid::text, 0));
  select * into v_old from public.store_orders where uid = v_uid;
  if v_sent < v_old.sent_at then return 'stale'; end if;

  if v_type = 'order.closed' then
    if v_old.uid is null then return 'unknown'; end if;
    update public.store_orders set closed_at = now(), sent_at = v_sent where uid = v_uid;
    return 'closed';
  end if;

  if nullif(btrim(v_order ->> 'number'), '') is null then raise exception 'order.number is required' using errcode = '22023'; end if;
  if jsonb_typeof(v_items) is distinct from 'array' or jsonb_array_length(v_items) not between 1 and 500 then
    raise exception 'items: 1 to 500 lines' using errcode = '22023';
  end if;
  select min(i.n) into v_bad from jsonb_array_elements(v_items) with ordinality i(v, n)
   where nullif(btrim(i.v ->> 'name'), '') is null or nullif(btrim(i.v ->> 'product_code'), '') is null
      or case when jsonb_typeof(i.v -> 'quantity') = 'number'
              then (i.v ->> 'quantity')::numeric not between 1 and 10000 or (i.v ->> 'quantity')::numeric % 1 <> 0
              else true end;
  if v_bad is not null then
    raise exception 'items[%]: product_code, name and whole quantity from 1 are required', v_bad - 1 using errcode = '22023';
  end if;

  -- Прив'язка stores.shop_id важливіша за shops.code1c. Два магазини з одним кодом — помилка, а не вибір навмання.
  select array_agg(h.id) into v_shops from public.stores s join public.shops h on h.id = s.shop_id where s.code = v_store;
  if v_shops is null then
    select array_agg(h.id) into v_shops from public.shops h where h.code1c = v_store;
  end if;
  if coalesce(cardinality(v_shops), 0) <> 1 then
    raise exception 'order.store_code: store % is unknown', coalesce(v_store, 'null') using errcode = 'P0002';
  end if;

  insert into public.store_orders (uid, number, store_code, shop_id, paid, total_kop, comment, lines, created_at, sent_at)
  values (v_uid, btrim(v_order ->> 'number'), v_store, v_shops[1], (v_order ->> 'paid')::boolean,
          round((v_order ->> 'total')::numeric * 100), left(coalesce(v_order ->> 'comment', ''), 1000),
          (select jsonb_agg(jsonb_build_object(
                    'code', btrim(i.v ->> 'product_code'), 'barcode', coalesce(btrim(i.v ->> 'barcode'), ''),
                    'article', coalesce(btrim(i.v ->> 'article'), ''), 'name', left(btrim(i.v ->> 'name'), 300),
                    'qty', (i.v ->> 'quantity')::numeric::int) order by i.n)
             from jsonb_array_elements(v_items) with ordinality i(v, n)),
          coalesce((v_order ->> 'created_at')::timestamptz, now()), v_sent)
  on conflict (uid) do update set
    number = excluded.number, store_code = excluded.store_code, shop_id = excluded.shop_id, paid = excluded.paid,
    total_kop = excluded.total_kop, comment = excluded.comment, lines = excluded.lines, created_at = excluded.created_at,
    sent_at = excluded.sent_at, received_at = now(), closed_at = null;
  return case when v_old.uid is null then 'created' else 'updated' end;
end $$;
revoke all on function public.store_order_receive(jsonb) from public, anon, authenticated;
grant execute on function public.store_order_receive(jsonb) to service_role;

-- Що зібрати в моєму магазині. null — магазин ще не отримав з 1С жодного замовлення (застосунок показує демо).
-- Поки 1С не надсилає order.closed, замовлення зникає через 3 дні після останньої відправки.
-- Артикул і штрихкод, яких 1С не прислала, — із залишків за кодом товару.
create function public.my_store_orders() returns jsonb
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
    where o.shop_id = v_shop and o.closed_at is null and o.received_at > now() - interval '3 days'
  ), '[]'::jsonb);
end $$;
revoke all on function public.my_store_orders() from public, anon;
grant execute on function public.my_store_orders() to authenticated;
