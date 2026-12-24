-- Інтернет-замовлення для збирання в магазині.
-- 1С → orders_import (JSON) → магазин бере в роботу, збирає, завершує → order_events (черга статусів для 1С).
-- Таблиці закриті: лише функції нижче. Чеки, списання, ТТН і СМС — поза застосунком.

create table public.orders (
  uid          uuid primary key,
  number       text not null check (length(number) between 1 and 40),
  version      int  not null check (version >= 1),
  assembly_uid uuid,
  store_uid    uuid,
  store_code   text not null check (length(store_code) <= 40),
  shop_id      text not null references public.shops (id),
  paid         boolean not null default false,
  total_kop    bigint not null default 0 check (total_kop >= 0),
  comment      text not null default '' check (length(comment) <= 1000),
  status       text not null default 'new'
               check (status in ('new', 'in_progress', 'completed', 'partial', 'rejected', 'cancelled')),
  picker_uid   text,
  picker_name  text not null default '',
  reason_code  text check (reason_code in ('out_of_stock', 'damaged', 'customer_cancelled', 'other')),
  reason_text  text check (length(reason_text) <= 200),
  created_at   timestamptz not null default now(),
  changed_at   timestamptz not null default now()
);
create index orders_shop on public.orders (shop_id, status, changed_at desc);

create table public.order_lines (
  order_uid   uuid not null references public.orders (uid) on delete cascade,
  uid         uuid not null,
  pos         int  not null,
  code        text not null default '' check (length(code) <= 40),
  article     text not null default '' check (length(article) <= 100),
  barcodes    text[] not null default '{}' check (cardinality(barcodes) <= 20),
  name        text not null check (length(name) between 1 and 300),
  qty         int  not null check (qty between 1 and 10000),
  price_kop   bigint not null default 0 check (price_kop >= 0),
  picked      int  not null default 0 check (picked >= 0 and picked <= qty),
  reason_code text check (reason_code in ('out_of_stock', 'damaged', 'customer_cancelled', 'other')),
  reason_text text check (length(reason_text) <= 200),
  primary key (order_uid, uid)
);

-- Статуси для 1С. id = event_id: повторна відправка йде з тим самим id.
create table public.order_events (
  seq       bigint generated always as identity primary key,
  id        uuid not null unique default gen_random_uuid(),
  order_uid uuid not null references public.orders (uid) on delete cascade,
  at        timestamptz not null default now(),
  by_uid    text,
  payload   jsonb not null,
  sent_at   timestamptz
);
create index order_events_unsent on public.order_events (seq) where sent_at is null;
create index order_events_order on public.order_events (order_uid);

alter table public.orders enable row level security;
alter table public.order_lines enable row level security;
alter table public.order_events enable row level security;
revoke all on public.orders, public.order_lines, public.order_events from public, anon, authenticated;

-- ---------- 1С → застосунок ----------

-- created | updated | cancelled | duplicate (ця чи новіша версія вже є) | unknown (скасування невідомого).
-- Замовлення вже взяли в роботу — P0001 (відповідь 409), невідомий магазин — P0002.
create function public.orders_import(p jsonb) returns text
language plpgsql volatile security definer set search_path = '' as $$
declare
  v_uid uuid := (p ->> 'uid')::uuid;
  v_version int := (p ->> 'version')::int;
  v_action text := coalesce(p ->> 'action', 'upsert');
  v_store text := p ->> 'store_code';
  v_old public.orders;
  v_shops text[];
begin
  if v_uid is null or v_version is null or v_action not in ('upsert', 'cancel') then
    raise exception 'uid, version and action are required' using errcode = '22023';
  end if;
  -- Дві однакові відправки одночасно — по черзі.
  perform pg_advisory_xact_lock(hashtextextended(v_uid::text, 0));
  select * into v_old from public.orders where uid = v_uid for update;

  if v_old.uid is null and v_action = 'cancel' then return 'unknown'; end if;
  if v_version <= v_old.version then return 'duplicate'; end if;
  if v_old.status not in ('new', 'cancelled') then
    raise exception 'order is already %', v_old.status using errcode = 'P0001';
  end if;
  if v_action = 'cancel' then
    update public.orders set status = 'cancelled', version = v_version, changed_at = now() where uid = v_uid;
    return 'cancelled';
  end if;

  if jsonb_typeof(p -> 'items') is distinct from 'array' or jsonb_array_length(p -> 'items') not between 1 and 500 then
    raise exception 'items: 1..500 lines' using errcode = '22023';
  end if;
  -- Прив'язка stores.shop_id важливіша за shops.code1c. Два магазини з одним кодом — помилка, а не вибір навмання.
  select array_agg(s.shop_id) into v_shops from public.stores s
    join public.shops h on h.id = s.shop_id where s.code = v_store;
  if v_shops is null then
    select array_agg(h.id) into v_shops from public.shops h where h.code1c = v_store;
  end if;
  if coalesce(cardinality(v_shops), 0) <> 1 then
    raise exception 'store % is not linked to exactly one shop', v_store using errcode = 'P0002';
  end if;

  insert into public.orders as o (uid, number, version, assembly_uid, store_uid, store_code, shop_id, paid, total_kop, comment, created_at)
  values (v_uid, p ->> 'number', v_version, (p ->> 'assembly_uid')::uuid, (p ->> 'store_uid')::uuid, v_store, v_shops[1],
          coalesce((p ->> 'paid')::boolean, false), round(coalesce((p ->> 'total')::numeric, 0) * 100),
          coalesce(p ->> 'comment', ''), coalesce((p ->> 'created_at')::timestamptz, now()))
  on conflict (uid) do update set
    number = excluded.number, version = excluded.version, assembly_uid = excluded.assembly_uid, store_uid = excluded.store_uid,
    store_code = excluded.store_code, shop_id = excluded.shop_id, paid = excluded.paid, total_kop = excluded.total_kop,
    comment = excluded.comment, created_at = excluded.created_at, status = 'new', changed_at = now();
  delete from public.order_lines where order_uid = v_uid;
  insert into public.order_lines (order_uid, uid, pos, code, article, barcodes, name, qty, price_kop)
  select v_uid, (i.v ->> 'uid')::uuid, i.n, coalesce(i.v ->> 'code', ''), coalesce(i.v ->> 'article', ''),
         array(select jsonb_array_elements_text(coalesce(nullif(i.v -> 'barcodes', 'null'), '[]'))),
         i.v ->> 'name', (i.v ->> 'quantity')::int, round(coalesce((i.v ->> 'price')::numeric, 0) * 100)
    from jsonb_array_elements(p -> 'items') with ordinality i(v, n);
  return case when v_old.uid is null then 'created' else 'updated' end;
end $$;
revoke all on function public.orders_import(jsonb) from public, anon, authenticated;
grant execute on function public.orders_import(jsonb) to service_role;

-- ---------- Магазин ----------

-- Мій магазин; не підтверджений, заблокований або без магазину — помилка.
create function app.orders_shop() returns text
language plpgsql stable security definer set search_path = '' as $$
declare v_shop text;
begin
  select nullif(u.shop_id, '') into v_shop from public.users u where u.uid = app.uid() and u.approved and not u.blocked;
  if v_shop is null or not app.firebase_ok() then raise exception 'no shop' using errcode = '42501'; end if;
  return v_shop;
end $$;
revoke all on function app.orders_shop() from public, anon, authenticated;

-- Статус у чергу для 1С.
create function app.order_event(p_uid uuid) returns void
language sql volatile security definer set search_path = '' as $$
  insert into public.order_events (order_uid, by_uid, payload)
  select o.uid, app.uid(), jsonb_build_object(
    'event_type', 'order.status_changed',
    'order', jsonb_build_object('uid', o.uid, 'number', o.number, 'version', o.version,
                                'assembly_uid', o.assembly_uid, 'store_uid', o.store_uid, 'store_code', o.store_code),
    'status', jsonb_build_object('code', o.status, 'changed_at', o.changed_at, 'reason_code', o.reason_code, 'comment', o.reason_text),
    'items', (select jsonb_agg(jsonb_build_object('line_uid', l.uid, 'product_code', l.code, 'quantity_ordered', l.qty,
                'quantity_picked', l.picked, 'reason_code', l.reason_code, 'comment', l.reason_text) order by l.pos)
              from public.order_lines l where l.order_uid = o.uid))
  from public.orders o where o.uid = p_uid
$$;
revoke all on function app.order_event(uuid) from public, anon, authenticated;

-- Замовлення мого магазину: нові, у роботі й завершені за 2 дні.
create function public.my_orders() returns jsonb
language plpgsql stable security definer set search_path = '' as $$
declare v_shop text := app.orders_shop();
begin
  return coalesce((
    select jsonb_agg(jsonb_build_object(
      'uid', o.uid, 'number', o.number, 'paid', o.paid, 'total_kop', o.total_kop, 'comment', o.comment,
      'status', o.status, 'picker_name', o.picker_name, 'mine', o.picker_uid is not distinct from app.uid(),
      'reason_code', o.reason_code, 'reason_text', o.reason_text, 'created_at', o.created_at,
      'lines', (select jsonb_agg(jsonb_build_object('uid', l.uid, 'code', l.code, 'article', l.article, 'barcodes', l.barcodes,
                  'name', l.name, 'qty', l.qty, 'price_kop', l.price_kop, 'picked', l.picked,
                  'reason_code', l.reason_code, 'reason_text', l.reason_text) order by l.pos)
                from public.order_lines l where l.order_uid = o.uid)) order by o.created_at)
    from public.orders o
    where o.shop_id = v_shop
      and (o.status in ('new', 'in_progress')
           or (o.status in ('completed', 'partial', 'rejected') and o.changed_at > now() - interval '2 days'))
  ), '[]'::jsonb);
end $$;
revoke all on function public.my_orders() from public, anon;
grant execute on function public.my_orders() to authenticated;

-- «Взяти в роботу». true — замовлення моє; false — його вже збирає хтось інший або воно не нове.
-- Керівник магазину може забрати розпочате (людина пішла зі зміни).
create function public.order_take(p_uid uuid) returns boolean
language plpgsql volatile security definer set search_path = '' as $$
declare
  v_shop text := app.orders_shop();
  v_old public.orders;
begin
  -- Блокування рядка: з двох одночасних натискань друге побачить уже взяте.
  select * into v_old from public.orders where uid = p_uid and shop_id = v_shop for update;
  if v_old.uid is null then return false; end if;
  if v_old.status = 'in_progress' and v_old.picker_uid = app.uid() then return true; end if;
  if v_old.status <> 'new' and not (v_old.status = 'in_progress' and app.can_manage(v_shop)) then return false; end if;
  update public.orders set status = 'in_progress', picker_uid = app.uid(), changed_at = now(),
         picker_name = (select left(u.name, 100) from public.users u where u.uid = app.uid())
   where uid = p_uid;
  if v_old.status = 'new' then perform app.order_event(p_uid); end if;
  return true;
end $$;
revoke all on function public.order_take(uuid) from public, anon;
grant execute on function public.order_take(uuid) to authenticated;

-- Замовлення, яке збираю саме я; інакше — помилка.
create function app.require_my_order(p_uid uuid) returns void
language plpgsql volatile security definer set search_path = '' as $$
begin
  perform 1 from public.orders where uid = p_uid and shop_id = app.orders_shop()
     and status = 'in_progress' and picker_uid = app.uid() for update;
  if not found then raise exception 'not your order' using errcode = '42501'; end if;
end $$;
revoke all on function app.require_my_order(uuid) from public, anon, authenticated;

-- Скільки зібрано в рядку (число, а не «+1»: повтор запиту нічого не псує).
create function public.order_pick(p_uid uuid, p_line uuid, p_picked int) returns void
language plpgsql volatile security definer set search_path = '' as $$
begin
  perform app.require_my_order(p_uid);
  update public.order_lines set picked = p_picked where order_uid = p_uid and uid = p_line;
  if not found then raise exception 'no such line' using errcode = 'P0002'; end if;
end $$;
revoke all on function public.order_pick(uuid, uuid, int) from public, anon;
grant execute on function public.order_pick(uuid, uuid, int) to authenticated;

-- Завершити. completed — усе зібрано; partial — частина, причина для кожного неповного рядка в p_lines
-- ({"<uid рядка>": {"reason_code": "...", "comment": "..."}}); rejected — причина на все замовлення.
create function public.order_finish(p_uid uuid, p_status text, p_reason_code text default null, p_comment text default null,
                                    p_lines jsonb default '{}') returns void
language plpgsql volatile security definer set search_path = '' as $$
declare
  v_picked bigint;
  v_left bigint;
begin
  perform app.require_my_order(p_uid);
  select sum(picked), sum(qty - picked) into v_picked, v_left from public.order_lines where order_uid = p_uid;
  if p_status = 'completed' then
    if v_left > 0 then raise exception 'not everything is picked' using errcode = '22023'; end if;
  elsif p_status = 'partial' then
    if v_left = 0 or v_picked = 0 then raise exception 'not a partial order' using errcode = '22023'; end if;
    update public.order_lines l
       set reason_code = p_lines -> l.uid::text ->> 'reason_code',
           reason_text = nullif(btrim(p_lines -> l.uid::text ->> 'comment'), '')
     where l.order_uid = p_uid and l.picked < l.qty;
    if exists (select 1 from public.order_lines l where l.order_uid = p_uid and l.picked < l.qty
                and (l.reason_code is null or (l.reason_code = 'other' and l.reason_text is null))) then
      raise exception 'reason is required for every missing line' using errcode = '22023';
    end if;
  elsif p_status = 'rejected' then
    if p_reason_code is null or (p_reason_code = 'other' and nullif(btrim(p_comment), '') is null) then
      raise exception 'reason is required' using errcode = '22023';
    end if;
  else
    raise exception 'bad status' using errcode = '22023';
  end if;
  update public.orders
     set status = p_status, changed_at = now(),
         reason_code = case when p_status = 'rejected' then p_reason_code end,
         reason_text = case when p_status = 'rejected' then nullif(btrim(p_comment), '') end
   where uid = p_uid;
  perform app.order_event(p_uid);
end $$;
revoke all on function public.order_finish(uuid, text, text, text, jsonb) from public, anon;
grant execute on function public.order_finish(uuid, text, text, text, jsonb) to authenticated;

-- ---------- Застосунок → 1С ----------

-- Невідправлені статуси по порядку; і для відправки нами, і якщо 1С забиратиме сама.
create function public.order_events_pending(p_limit int default 50)
returns table (event_id uuid, at timestamptz, payload jsonb)
language sql stable security definer set search_path = '' as $$
  select e.id, e.at, e.payload from public.order_events e
   where e.sent_at is null order by e.seq limit least(greatest(coalesce(p_limit, 50), 1), 200)
$$;
revoke all on function public.order_events_pending(int) from public, anon, authenticated;
grant execute on function public.order_events_pending(int) to service_role;

-- 1С підтвердила отримання.
create function public.order_events_done(p_ids uuid[]) returns integer
language plpgsql volatile security definer set search_path = '' as $$
declare v_count integer;
begin
  update public.order_events set sent_at = now() where id = any (coalesce(p_ids, '{}')) and sent_at is null;
  get diagnostics v_count = row_count;
  return v_count;
end $$;
revoke all on function public.order_events_done(uuid[]) from public, anon, authenticated;
grant execute on function public.order_events_done(uuid[]) to service_role;
