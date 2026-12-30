-- «Новинки»: стара ціна поруч із ціною сайту — для закресленої ціни й знижки на плитці.
-- Порожня, коли знижки немає; з'явиться після наступного оновлення новинок із сайту.
alter table public.product_highlights add column site_old_price numeric;

-- Далі — ті самі функції з 20261230190000, лише зі старою ціною.
create or replace function app.site_novelties_publish(p_content text) returns integer
language plpgsql security definer set search_path = '' as $$
declare
  body jsonb;
  items jsonb;
  total integer;
  found_rows jsonb;
  published integer;
begin
  begin
    body := p_content::jsonb;
  exception when others then
    raise exception 'Сайт відповів не JSON' using errcode = '22023';
  end;
  items := body -> 'data' -> 'products' -> 'items';
  if items is null or jsonb_typeof(items) <> 'array' then
    raise exception 'Сайт не віддав список новинок%',
      coalesce(': ' || left(body -> 'errors' -> 0 ->> 'message', 200), '') using errcode = '22023';
  end if;
  total := case when jsonb_typeof(body -> 'data' -> 'products' -> 'total_count') = 'number'
                then (body -> 'data' -> 'products' ->> 'total_count')::integer end;
  if total is not null and total > jsonb_array_length(items) then
    raise exception 'Сайт віддав не всі новинки (% з %) — поточний список не змінюю', jsonb_array_length(items), total
      using errcode = '22023';
  end if;

  -- Артикул — «Артикул» сайту (external_id), штрихкоду сайт не віддає; повтори артикула — один рядок.
  select coalesce(jsonb_agg(jsonb_build_object('article', d.article, 'name', d.name, 'added_at', d.added_at,
                                               'site_pos', d.ord, 'price', d.price,
                                               'old_price', case when d.old_price > d.price then d.old_price end)), '[]'::jsonb) into found_rows
  from (
    select distinct on (lower(r.article)) r.article, r.name, r.added_at, r.ord, r.price, r.old_price
    from (
      select left(btrim(coalesce(e.i ->> 'external_id', '')), 100) as article,
             left(btrim(coalesce(e.i ->> 'name', '')), 300) as name,
             case when e.i ->> 'created_at' ~ '^\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}$' then e.i ->> 'created_at' end as added_at,
             case when jsonb_typeof(e.i #> '{price_range,minimum_price,final_price,value}') = 'number'
                  then (e.i #>> '{price_range,minimum_price,final_price,value}')::numeric end as price,
             case when jsonb_typeof(e.i #> '{price_range,minimum_price,regular_price,value}') = 'number'
                  then (e.i #>> '{price_range,minimum_price,regular_price,value}')::numeric end as old_price,
             e.ord
      from jsonb_array_elements(items) with ordinality as e(i, ord)
    ) r
    where r.article <> '' and r.name <> ''
    order by lower(r.article), r.ord
  ) d;

  if jsonb_array_length(found_rows) = 0 then
    raise exception 'На сайті порожній список новинок — поточний не змінюю' using errcode = '22023';
  end if;

  perform pg_catalog.pg_advisory_xact_lock(20261126, 1);
  delete from public.product_highlights where kind = 'new';
  insert into public.product_highlights (kind, barcode, article, name, added_at, site_pos, site_price, site_old_price)
  select 'new', '', x.article, x.name, (x.added_at || '+00')::timestamptz, x.site_pos, x.price, x.old_price
    from jsonb_to_recordset(found_rows) as x(article text, name text, added_at text, site_pos integer, price numeric, old_price numeric);
  get diagnostics published = row_count;
  return published;
end $$;
revoke all on function app.site_novelties_publish(text) from public, anon, authenticated;

create or replace function app.site_novelties_request(p_by text) returns bigint
language plpgsql security definer set search_path = '' as $$
declare
  waiting bigint;
  req bigint;
  sync_id bigint;
begin
  select id into waiting from app.site_novelties_sync
   where finished_at is null and requested_at > now() - interval '2 minutes'
   order by id desc limit 1;
  if waiting is not null then return waiting; end if;

  -- Сайт віддає до 5000 товарів за раз; новинок зараз ~440.
  req := net.http_post(
    url := 'https://chudo-ostriv.com.ua/graphql',
    body := jsonb_build_object('query',
      '{products(filter:{category_id:{eq:"551"}},pageSize:5000){total_count items{external_id name created_at price_range{minimum_price{regular_price{value} final_price{value}}}}}}'),
    headers := '{"Content-Type": "application/json", "Store": "ua"}'::jsonb,
    timeout_milliseconds := 30000
  );
  insert into app.site_novelties_sync (requested_by, request_id) values (p_by, req) returning id into sync_id;
  return sync_id;
end $$;
revoke all on function app.site_novelties_request(text) from public, anon, authenticated;
