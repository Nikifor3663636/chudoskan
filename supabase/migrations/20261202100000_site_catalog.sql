-- Повна копія каталогу сайту (chudo-ostriv.com.ua, ~26 тис. товарів) — щоб застосунки без інтернету
-- шукали й показували всі товари, а не лише те, що відкривали з мережею.
--
-- База сама ходить на сайт (pg_net + pg_cron), як для новинок:
--  • щоночі — список усіх товарів сторінками по 200 (назва, ціна, наявність, фото, категорії; ~9 хв);
--  • поступово — повні картки (опис, характеристики, галерея) пачками по 50: сайт віддає їх повільно
--    (~12 с на пачку), тож по одній пачці за раз; нові товари й картки, старші за 30 днів.
-- Застосунки забирають рядки, що змінились після їхнього останнього разу (updated_at).
-- Фото не зберігаємо (≈3,6 ГБ) — лише адреси.

create extension if not exists pg_net with schema extensions;
create extension if not exists pg_cron;

create table public.site_catalog (
  id          integer primary key,                 -- id товару на сайті
  url_key     text not null,
  article     text not null default '',            -- «Артикул» сайту (external_id)
  name        text not null default '',
  summary     jsonb not null,                      -- як у списках застосунку (SUMMARY_FIELDS ядра)
  details     jsonb,                               -- опис, характеристики, галерея, категорії; null — ще не завантажено
  details_at  timestamptz,                         -- коли пробували взяти картку (і коли взяли)
  seen_run    bigint not null default 0,           -- останній нічний обхід, у якому товар був на сайті
  updated_at  timestamptz not null default now()   -- змінилось те, що бачать застосунки
);
create index site_catalog_updated on public.site_catalog (updated_at, id);
create index site_catalog_details on public.site_catalog (details_at nulls first, id);

alter table public.site_catalog enable row level security;
revoke all on public.site_catalog from anon, authenticated;
grant select on public.site_catalog to authenticated;
-- Каталог — публічні дані сайту, але віддаємо лише своїм (підтвердженим працівникам), як і решту.
create policy site_catalog_read on public.site_catalog for select to authenticated
using ((select app.firebase_ok()) and (select app.is_approved()));

-- Обходи й запити до сайту.
create table app.site_catalog_run (
  id          bigint generated always as identity primary key,
  started_at  timestamptz not null default now(),
  started_by  text not null,
  total_pages integer,                              -- відомо після першої сторінки
  total_count integer,
  pages_done  integer not null default 0,
  seen        integer not null default 0,
  removed     integer,
  finished_at timestamptz,
  error       text
);
create table app.site_catalog_req (
  id           bigint generated always as identity primary key,
  run_id       bigint references app.site_catalog_run (id) on delete cascade,
  kind         text not null check (kind in ('page', 'details', 'categories')),
  page         integer,
  ids          integer[],
  request_id   bigint not null,
  attempt      integer not null default 1,
  requested_at timestamptz not null default now(),
  finished_at  timestamptz,
  error        text
);
create index site_catalog_req_open on app.site_catalog_req (finished_at) where finished_at is null;
revoke all on app.site_catalog_run, app.site_catalog_req from public, anon, authenticated;

-- Категорії сайту (~1,8 тис.): адреса пункту меню («konstruktory.html») → категорія — для каталогу без інтернету.
create table public.site_catalog_categories (
  uid      text primary key,                      -- base64(id), як у GraphQL сайту
  id       integer not null,
  url_path text not null,
  name     text not null default ''
);
create index site_catalog_categories_path on public.site_catalog_categories (url_path);
alter table public.site_catalog_categories enable row level security;
revoke all on public.site_catalog_categories from anon, authenticated;
grant select on public.site_catalog_categories to authenticated;
create policy site_catalog_categories_read on public.site_catalog_categories for select to authenticated
using ((select app.firebase_ok()) and (select app.is_approved()));

-- ---------- Запити до сайту ----------

create function app.site_catalog_post(p_query text, p_timeout_ms integer) returns bigint
language sql security definer set search_path = '' as $$
  select net.http_post(
    url := 'https://chudo-ostriv.com.ua/graphql',
    body := jsonb_build_object('query', p_query),
    headers := '{"Content-Type": "application/json", "Store": "ua"}'::jsonb,
    timeout_milliseconds := p_timeout_ms
  );
$$;
revoke all on function app.site_catalog_post(text, integer) from public, anon, authenticated;

/** Сторінка списку (200 товарів) — ті самі поля, що в списках застосунку. */
create function app.site_catalog_request_page(p_run bigint, p_page integer, p_attempt integer default 1) returns void
language plpgsql security definer set search_path = '' as $$
begin
  insert into app.site_catalog_req (run_id, kind, page, request_id, attempt)
  values (p_run, 'page', p_page, app.site_catalog_post(
    '{products(filter:{price:{from:"0"}},pageSize:200,currentPage:' || p_page || '){total_count page_info{total_pages} items{'
    || 'id external_id name url_key url_suffix stock_status '
    || 'price_range{minimum_price{regular_price{value currency} final_price{value currency} discount{percent_off}}} '
    || 'small_image{url} categories{id}}}}', 60000), p_attempt);
end $$;
revoke all on function app.site_catalog_request_page(bigint, integer, integer) from public, anon, authenticated;

/** Повні картки пачки товарів (за url_key) — як картка товару в застосунку. */
create function app.site_catalog_request_details() returns boolean
language plpgsql security definer set search_path = '' as $$
declare
  pick integer[];
  keys text;
begin
  select array_agg(c.id order by c.details_at nulls first, c.id), string_agg(to_jsonb(c.url_key)::text, ',')
    into pick, keys
    from (select id, url_key, details_at from public.site_catalog
           where details is null and (details_at is null or details_at < now() - interval '1 day')
              or details_at < now() - interval '30 days'
           order by details_at nulls first, id limit 50) c;
  if pick is null then return false; end if;
  -- Позначаємо одразу: поки пачка в дорозі, ці товари не беремо вдруге.
  update public.site_catalog set details_at = now() where id = any (pick);
  insert into app.site_catalog_req (kind, ids, request_id)
  values ('details', pick, app.site_catalog_post(
    '{products(filter:{url_key:{in:[' || keys || ']}},pageSize:50){items{id only_x_left_in_stock '
    || 'media_gallery{url position disabled} description{html} categories{id uid name level} '
    || 'specifications{code label value}}}}', 120000));
  return true;
end $$;
revoke all on function app.site_catalog_request_details() from public, anon, authenticated;

-- ---------- Розбір відповідей ----------

/** Відповідь GraphQL → items; не JSON чи немає списку — помилка (нічого не змінюємо). */
create function app.site_catalog_items(p_content text) returns jsonb
language plpgsql immutable set search_path = '' as $$
declare
  body jsonb;
  items jsonb;
begin
  begin
    body := p_content::jsonb;
  exception when others then
    raise exception 'Сайт відповів не JSON' using errcode = '22023';
  end;
  items := body -> 'data' -> 'products' -> 'items';
  if items is null or jsonb_typeof(items) <> 'array' then
    raise exception 'Сайт не віддав список товарів%',
      coalesce(': ' || left(body -> 'errors' -> 0 ->> 'message', 200), '') using errcode = '22023';
  end if;
  return items;
end $$;
revoke all on function app.site_catalog_items(text) from public, anon, authenticated;

/** Сторінка списку → site_catalog. Повертає, скільки товарів на сторінці. */
create function app.site_catalog_save_page(p_run bigint, p_content text) returns integer
language plpgsql security definer set search_path = '' as $$
declare
  items jsonb := app.site_catalog_items(p_content);
  body jsonb := p_content::jsonb;
  n integer;
begin
  update app.site_catalog_run r
     set total_pages = coalesce((body -> 'data' -> 'products' -> 'page_info' ->> 'total_pages')::integer, r.total_pages),
         total_count = coalesce((body -> 'data' -> 'products' ->> 'total_count')::integer, r.total_count)
   where r.id = p_run;

  insert into public.site_catalog as c (id, url_key, article, name, summary, seen_run, updated_at)
  select distinct on (x.id) x.id, x.url_key, x.article, x.name, x.item, p_run, now()
    from (
      select (i ->> 'id')::integer as id, btrim(i ->> 'url_key') as url_key,
             left(btrim(coalesce(i ->> 'external_id', '')), 100) as article,
             left(btrim(coalesce(i ->> 'name', '')), 300) as name, i as item
        from jsonb_array_elements(items) i
       where jsonb_typeof(i -> 'id') = 'number' and coalesce(btrim(i ->> 'url_key'), '') <> ''
    ) x
  order by x.id
  on conflict (id) do update set
    url_key = excluded.url_key, article = excluded.article, name = excluded.name,
    summary = excluded.summary, seen_run = excluded.seen_run,
    -- Нова адреса товару — картку беремо заново.
    details = case when c.url_key = excluded.url_key then c.details end,
    details_at = case when c.url_key = excluded.url_key then c.details_at end,
    updated_at = case when c.summary is distinct from excluded.summary or c.url_key <> excluded.url_key
                      then now() else c.updated_at end;
  get diagnostics n = row_count;
  update app.site_catalog_run set pages_done = pages_done + 1, seen = seen + n where id = p_run;
  return n;
end $$;
revoke all on function app.site_catalog_save_page(bigint, text) from public, anon, authenticated;

/** Пачка повних карток → details. Товари пачки, яких сайт не віддав, візьмемо знову через добу. */
create function app.site_catalog_save_details(p_content text) returns integer
language plpgsql security definer set search_path = '' as $$
declare
  items jsonb := app.site_catalog_items(p_content);
  n integer;
begin
  update public.site_catalog c
     set details = x.d, details_at = now(),
         updated_at = case when c.details is distinct from x.d then now() else c.updated_at end
    from (
      select distinct on ((i ->> 'id')::integer) (i ->> 'id')::integer as id, i - 'id' as d
        from jsonb_array_elements(items) i
       where jsonb_typeof(i -> 'id') = 'number'
    ) x
   where c.id = x.id;
  get diagnostics n = row_count;
  return n;
end $$;
revoke all on function app.site_catalog_save_details(text) from public, anon, authenticated;

/** Дерево категорій → site_catalog_categories (плоско). Підозріло мало (<100) — не міняємо. */
create function app.site_catalog_save_categories(p_content text) returns integer
language plpgsql security definer set search_path = '' as $$
declare
  body jsonb;
  cats jsonb;
  n integer;
begin
  begin
    body := p_content::jsonb;
  exception when others then
    raise exception 'Сайт відповів не JSON' using errcode = '22023';
  end;
  with recursive t(node) as (
    select e from jsonb_array_elements(coalesce(body -> 'data' -> 'categories' -> 'items', '[]')) e
    union all
    select c from t, jsonb_array_elements(coalesce(t.node -> 'children', '[]')) c
  ), flat as (
    select distinct on (node ->> 'uid') node ->> 'uid' as uid, node ->> 'url_path' as url_path,
           left(coalesce(node ->> 'name', ''), 300) as name,
           -- uid — base64(id); інше (зіпсоване) пропускаємо, а не падаємо на decode.
           case when node ->> 'uid' ~ '^[A-Za-z0-9+/]{2,16}={0,2}$' and length(node ->> 'uid') % 4 = 0
                then convert_from(decode(node ->> 'uid', 'base64'), 'SQL_ASCII') end as id_text
      from t where coalesce(node ->> 'uid', '') <> '' and coalesce(node ->> 'url_path', '') <> ''
  )
  select coalesce(jsonb_agg(jsonb_build_object('uid', uid, 'id', id_text::integer, 'url_path', url_path, 'name', name)), '[]')
    into cats from flat where id_text ~ '^[0-9]{1,9}$';
  n := jsonb_array_length(cats);
  if n < 100 then
    raise exception 'Сайт віддав лише % категорій — не міняємо', n using errcode = '22023';
  end if;
  delete from public.site_catalog_categories where true;
  insert into public.site_catalog_categories (uid, id, url_path, name)
  select x.uid, x.id, x.url_path, x.name from jsonb_to_recordset(cats) as x(uid text, id integer, url_path text, name text);
  return n;
end $$;
revoke all on function app.site_catalog_save_categories(text) from public, anon, authenticated;

-- ---------- Хід обходу (pg_cron щохвилини) ----------

/** Новий нічний обхід: перша сторінка; поки попередній іде — новий не починаємо. */
create function app.site_catalog_start(p_by text) returns bigint
language plpgsql security definer set search_path = '' as $$
declare
  active bigint;
  run bigint;
begin
  select id into active from app.site_catalog_run
   where finished_at is null and started_at > now() - interval '3 hours' order by id desc limit 1;
  if active is not null then return active; end if;
  update app.site_catalog_run set finished_at = now(), error = coalesce(error, 'Обхід не завершився за 3 год')
   where finished_at is null;
  insert into app.site_catalog_run (started_by) values (p_by) returning id into run;
  perform app.site_catalog_request_page(run, 1);
  -- Дерево категорій (до 5 рівнів) — один швидкий запит.
  insert into app.site_catalog_req (run_id, kind, request_id)
  values (run, 'categories', app.site_catalog_post(
    '{categories(filters:{},pageSize:5000){items{' || repeat('uid name url_path children{', 5) || 'uid name url_path'
    || repeat('}', 5) || '}}}', 60000));
  return run;
end $$;
revoke all on function app.site_catalog_start(text) from public, anon, authenticated;

/**
 * Крок: розібрати відповіді, повторити те, що не вдалося (до 3 разів), попросити наступні сторінки
 * (до 4 одночасно), завершити обхід. Поки обходу немає — повні картки, до 2 пачок одночасно.
 */
create function app.site_catalog_tick() returns void
language plpgsql security definer set search_path = '' as $$
declare
  q record;
  r record;
  run record;
  inflight integer;
  next_page integer;
  n_removed integer;
begin
  perform pg_catalog.pg_advisory_xact_lock(20261202, 1);

  for q in select * from app.site_catalog_req where finished_at is null order by id loop
    select status_code, content, timed_out, error_msg into r from net._http_response where id = q.request_id;
    if not found then
      if q.requested_at < now() - interval '4 minutes' then
        update app.site_catalog_req set finished_at = now(), error = 'Сайт не відповів' where id = q.id;
        if q.kind = 'page' and q.attempt < 3 then perform app.site_catalog_request_page(q.run_id, q.page, q.attempt + 1); end if;
      end if;
      continue;
    end if;
    begin
      if coalesce(r.timed_out, false) or r.status_code is distinct from 200 then
        raise exception 'Сайт не відповів%', coalesce(' (код ' || r.status_code || ')', '') || coalesce(': ' || left(r.error_msg, 200), '');
      end if;
      if q.kind = 'page' then perform app.site_catalog_save_page(q.run_id, r.content);
      elsif q.kind = 'categories' then perform app.site_catalog_save_categories(r.content);
      else perform app.site_catalog_save_details(r.content);
      end if;
      update app.site_catalog_req set finished_at = now() where id = q.id;
    exception when others then
      update app.site_catalog_req set finished_at = now(), error = left(sqlerrm, 300) where id = q.id;
      if q.kind = 'page' and q.attempt < 3 then perform app.site_catalog_request_page(q.run_id, q.page, q.attempt + 1); end if;
    end;
  end loop;

  select * into run from app.site_catalog_run where finished_at is null order by id desc limit 1;
  if found then
    select count(*) into inflight from app.site_catalog_req where run_id = run.id and finished_at is null;
    if run.total_pages is not null then
      select coalesce(max(page), 0) + 1 into next_page from app.site_catalog_req where run_id = run.id and kind = 'page';
      while inflight < 4 and next_page <= run.total_pages loop
        perform app.site_catalog_request_page(run.id, next_page);
        inflight := inflight + 1;
        next_page := next_page + 1;
      end loop;
    end if;
    if inflight = 0 then
      -- Усі сторінки пройдено. Прибираємо зняті з сайту — лише якщо обхід повний (жодна сторінка не впала
      -- остаточно) і побачили майже все: інакше порожня чи урізана відповідь сайту стерла б каталог.
      if run.total_pages is not null and run.pages_done >= run.total_pages
         and run.seen >= 0.95 * coalesce(run.total_count, run.seen) and run.seen > 0 then
        delete from public.site_catalog where seen_run < run.id;
        get diagnostics n_removed = row_count;
        update app.site_catalog_run set finished_at = now(), removed = n_removed where id = run.id;
      else
        update app.site_catalog_run set finished_at = now(),
          error = format('Неповний обхід: сторінок %s з %s, товарів %s з %s — зняті з сайту не прибирали',
                         run.pages_done, coalesce(run.total_pages::text, '?'), run.seen, coalesce(run.total_count::text, '?'))
         where id = run.id;
      end if;
    end if;
    return; -- поки йде обхід, картки не чіпаємо: сайт і так завантажений
  end if;

  select count(*) into inflight from app.site_catalog_req where kind = 'details' and finished_at is null;
  while inflight < 2 loop
    exit when not app.site_catalog_request_details();
    inflight := inflight + 1;
  end loop;

  delete from app.site_catalog_req where requested_at < now() - interval '7 days';
  delete from app.site_catalog_run where started_at < now() - interval '30 days';
end $$;
revoke all on function app.site_catalog_tick() from public, anon, authenticated;

-- ---------- Застосунки: забрати зміни ----------

/**
 * Рядки, що змінились після (p_after_at, p_after_id), у порядку (updated_at, id) — сторінками, без пропусків
 * на межі сторінок. Права — як у таблиці (RLS): лише підтверджені працівники.
 */
create function public.site_catalog_changes(p_after_at timestamptz, p_after_id integer, p_limit integer default 500)
returns table (id integer, url_key text, article text, name text, summary jsonb, details jsonb, updated_at timestamptz)
language sql stable security invoker set search_path = '' as $$
  select c.id, c.url_key, c.article, c.name, c.summary, c.details, c.updated_at
    from public.site_catalog c
   where (c.updated_at, c.id) > (coalesce(p_after_at, '-infinity'::timestamptz), coalesce(p_after_id, 0))
   order by c.updated_at, c.id
   limit least(greatest(coalesce(p_limit, 500), 1), 1000);
$$;
revoke all on function public.site_catalog_changes(timestamptz, integer, integer) from public, anon;
grant execute on function public.site_catalog_changes(timestamptz, integer, integer) to authenticated;

/** Усі id каталогу — застосунок прибирає в себе товари, яких на сайті вже немає. */
create function public.site_catalog_ids() returns integer[]
language sql stable security invoker set search_path = '' as $$
  select coalesce(array_agg(c.id order by c.id), '{}') from public.site_catalog c;
$$;
revoke all on function public.site_catalog_ids() from public, anon;
grant execute on function public.site_catalog_ids() to authenticated;

-- ---------- Адмінка /stock/ ----------

/** Стан копії каталогу для адміна залишків: скільки товарів, з картками, останній обхід. */
create function public.site_catalog_status()
returns table (products integer, with_details integer, last_started_at timestamptz, last_finished_at timestamptz,
               last_seen integer, last_removed integer, last_error text)
language plpgsql stable security definer set search_path = '' as $$
begin
  if not (app.firebase_ok() and app.is_stock_admin()) then
    raise exception 'Потрібні права адміністратора залишків' using errcode = '42501';
  end if;
  return query
    select (select count(*)::integer from public.site_catalog),
           (select count(*)::integer from public.site_catalog where details is not null),
           r.started_at, r.finished_at, r.seen, r.removed, r.error
      from (select 1) one left join lateral (select * from app.site_catalog_run order by id desc limit 1) r on true;
end $$;
revoke all on function public.site_catalog_status() from public, anon;
grant execute on function public.site_catalog_status() to authenticated;

-- ---------- Розклад: обхід о 03:30 за Києвом (UTC 01:30), крок — щохвилини ----------
select cron.schedule('site-catalog-start', '30 1 * * *', $$select app.site_catalog_start('cron')$$);
select cron.schedule('site-catalog-tick', '* * * * *', $$select app.site_catalog_tick()$$);
