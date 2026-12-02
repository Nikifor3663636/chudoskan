-- Ціни магазину (роздрібна ціна 1С, «Розничная A») за кодом 1С (BOC…). Ціна інтернет-магазину — з сайту, тут її немає.
-- Завантажує адмін залишків звітом 1С «Анализ цен номенклатуры» на /stock/: begin → chunk × N → commit (одна транзакція).
-- Читають усі підтверджені — картка товару показує «Ціна в магазині» поруч із ціною сайту.

create table public.store_prices (
  code       text primary key check (length(code) between 1 and 40),
  price      numeric(12, 2) not null check (price >= 0),
  updated_at timestamptz not null default now()
);

create table public.store_price_uploads (
  id         bigserial primary key,
  at         timestamptz not null default now(),
  by_uid     text not null,
  by_name    text not null default '',
  file_name  text not null default '' check (length(file_name) <= 300),
  rows_total int not null default 0,
  added      int not null default 0,
  changed    int not null default 0,
  removed    int not null default 0,
  status     text not null default 'open' check (status in ('open', 'done', 'failed'))
);

create view public.meta_store_prices with (security_invoker = true) as
  select id, at as updated_at, by_name as updated_by, rows_total as items, added, changed, removed, file_name
  from public.store_price_uploads
  where status = 'done'
  order by at desc, id desc
  limit 1;

create unlogged table app.store_prices_staging (
  upload_id bigint not null references public.store_price_uploads (id) on delete cascade,
  code      text not null check (length(code) between 1 and 40),
  price     numeric(12, 2) not null check (price >= 0),
  primary key (upload_id, code)
);
revoke all on app.store_prices_staging from public, anon, authenticated;

do $$
declare t text;
begin
  foreach t in array array['store_prices', 'store_price_uploads'] loop
    execute format('alter table public.%I enable row level security', t);
    execute format($p$create policy firebase_only on public.%I as restrictive for all to authenticated
                      using (app.firebase_ok()) with check (app.firebase_ok())$p$, t);
  end loop;
end $$;

grant select on public.store_prices, public.store_price_uploads, public.meta_store_prices to authenticated;
create policy store_prices_select on public.store_prices for select to authenticated using (app.is_approved());
create policy store_price_uploads_select on public.store_price_uploads for select to authenticated using (app.is_approved());

-- Новий сеанс. Старі незавершені сеанси цього ж адміна закриваються.
create function public.store_prices_upload_begin(p_file_name text default '')
returns bigint
language plpgsql security definer set search_path = '' as $$
declare v_id bigint;
begin
  perform app.require_stock_admin();
  update public.store_price_uploads set status = 'failed' where by_uid = app.uploader() and status = 'open';
  insert into public.store_price_uploads (by_uid, by_name, file_name)
  values (app.uploader(), coalesce((app.me()).name, case when app.is_service() then '1С' end, ''), left(coalesce(p_file_name, ''), 300))
  returning id into v_id;
  return v_id;
end $$;

-- Пачка [{code, price}] (до 5 000). Порожній код чи ціна не число ≥ 0 — пропускаємо. Повтор коду — перемагає останній.
create function public.store_prices_upload_chunk(p_id bigint, p_rows jsonb)
returns int
language plpgsql security definer set search_path = '' as $$
declare n int;
begin
  perform app.require_stock_admin();
  if not exists (select 1 from public.store_price_uploads where id = p_id and by_uid = app.uploader() and status = 'open') then
    raise exception 'upload % is not open', p_id using errcode = 'P0002';
  end if;
  if jsonb_typeof(p_rows) <> 'array' or jsonb_array_length(p_rows) > 5000 then
    raise exception 'rows: array of at most 5000' using errcode = '22023';
  end if;

  insert into app.store_prices_staging as s (upload_id, code, price)
  select distinct on (upper(btrim(r.code))) p_id, upper(btrim(r.code)), round(r.price::numeric, 2)
  from jsonb_to_recordset(p_rows) as r(code text, price text)
  where length(btrim(coalesce(r.code, ''))) between 1 and 40
    and r.price ~ '^\d{1,10}(\.\d+)?$'
  order by upper(btrim(r.code))
  on conflict (upload_id, code) do update set price = excluded.price;
  get diagnostics n = row_count;
  return n;
end $$;

-- Застосувати: ціни = файл. Товарів у файлі < 50% від наявних — лише з p_confirm.
create function public.store_prices_upload_commit(p_id bigint, p_confirm boolean default false)
returns jsonb
language plpgsql security definer set search_path = '' set statement_timeout = '5min' as $$
declare
  v_file int;
  v_prev int;
  v_added int;
  v_changed int;
  v_removed int;
begin
  perform app.require_stock_admin();
  perform 1 from public.store_price_uploads where id = p_id and by_uid = app.uploader() and status = 'open' for update;
  if not found then
    raise exception 'upload % is not open', p_id using errcode = 'P0002';
  end if;

  select count(*) into v_file from app.store_prices_staging where upload_id = p_id;
  if v_file = 0 then
    raise exception 'empty_file' using errcode = 'P0001';
  end if;
  select count(*) into v_prev from public.store_prices;
  if v_prev > 0 and v_file < v_prev / 2.0 and not p_confirm then
    raise exception 'confirm_required' using errcode = 'P0001', detail = format('%s,%s', v_file, v_prev);
  end if;

  delete from public.store_prices c
  where not exists (select 1 from app.store_prices_staging s where s.upload_id = p_id and s.code = c.code);
  get diagnostics v_removed = row_count;

  select count(*) filter (where c.code is null), count(*) filter (where c.price <> s.price)
  into v_added, v_changed
  from app.store_prices_staging s left join public.store_prices c on c.code = s.code
  where s.upload_id = p_id;

  insert into public.store_prices as c (code, price, updated_at)
  select s.code, s.price, now() from app.store_prices_staging s where s.upload_id = p_id
  on conflict (code) do update set price = excluded.price, updated_at = now()
    where c.price is distinct from excluded.price;

  delete from app.store_prices_staging where upload_id = p_id;
  update public.store_price_uploads
  set status = 'done', rows_total = v_file, added = v_added, changed = v_changed, removed = v_removed
  where id = p_id;
  return jsonb_build_object('items', v_file, 'added', v_added, 'changed', v_changed, 'removed', v_removed);
end $$;

create function public.store_prices_upload_abort(p_id bigint)
returns void
language plpgsql security definer set search_path = '' as $$
begin
  perform app.require_stock_admin();
  delete from app.store_prices_staging where upload_id = p_id;
  update public.store_price_uploads set status = 'failed' where id = p_id and by_uid = app.uploader() and status = 'open';
end $$;

-- Усі ціни одним об'єктом {"BOC000002": 1455, …} (~46 тис., ~1 МБ) — копія на телефоні для роботи без інтернету.
-- security invoker: читає лише підтверджений (RLS store_prices).
create function public.store_prices_all()
returns jsonb
language sql stable security invoker set search_path = '' as $$
  select coalesce(jsonb_object_agg(code, price), '{}'::jsonb) from public.store_prices
$$;

revoke execute on function public.store_prices_upload_begin(text), public.store_prices_upload_chunk(bigint, jsonb),
  public.store_prices_upload_commit(bigint, boolean), public.store_prices_upload_abort(bigint), public.store_prices_all() from public, anon;
grant execute on function public.store_prices_upload_begin(text), public.store_prices_upload_chunk(bigint, jsonb),
  public.store_prices_upload_commit(bigint, boolean), public.store_prices_upload_abort(bigint), public.store_prices_all() to authenticated;
