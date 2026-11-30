-- Виправлення 20261130130000: «Новинки» сайту — категорія 551 (url_key «novinki», ~740 товарів),
-- а не 338 («Триколісні велосипеди з батьківською ручкою»). Плюс: якщо сайт віддав не всі товари
-- (total_count більший за список), поточний список не міняємо.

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
  select coalesce(jsonb_agg(jsonb_build_object('article', d.article, 'name', d.name)), '[]'::jsonb) into found_rows
  from (
    select distinct on (lower(r.article)) r.article, r.name
    from (
      select left(btrim(coalesce(e.i ->> 'external_id', '')), 100) as article,
             left(btrim(coalesce(e.i ->> 'name', '')), 300) as name,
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
  insert into public.product_highlights (kind, barcode, article, name)
  select 'new', '', x.article, x.name from jsonb_to_recordset(found_rows) as x(article text, name text);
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

  -- Сайт віддає до 5000 товарів за раз; новинок зараз ~740.
  req := net.http_post(
    url := 'https://chudo-ostriv.com.ua/graphql',
    body := jsonb_build_object('query',
      '{products(filter:{category_id:{eq:"551"}},pageSize:5000){total_count items{external_id name}}}'),
    headers := '{"Content-Type": "application/json", "Store": "ua"}'::jsonb,
    timeout_milliseconds := 30000
  );
  insert into app.site_novelties_sync (requested_by, request_id) values (p_by, req) returning id into sync_id;
  return sync_id;
end $$;
revoke all on function app.site_novelties_request(text) from public, anon, authenticated;
