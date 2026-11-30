-- «Новинки» з сайту мережі (chudo-ostriv.com.ua/novinki.html — категорія 338): без файлу 1С.
-- База сама забирає список із GraphQL сайту (pg_net) двічі на день (pg_cron) і за кнопкою
-- «Оновити з сайту» в адмінці /stock/. Пише в ту саму product_highlights (kind = 'new'),
-- тож застосунки, зокрема вже встановлені, нічого нового не потребують. Акції — як і раніше, файлом.

create extension if not exists pg_net with schema extensions;
create extension if not exists pg_cron;

create table app.site_novelties_sync (
  id bigint generated always as identity primary key,
  requested_at timestamptz not null default now(),
  requested_by text not null,              -- uid адміна або 'cron'
  request_id bigint not null,              -- net._http_response.id
  finished_at timestamptz,
  published integer,
  error text
);
revoke all on app.site_novelties_sync from public, anon, authenticated;

/** Відповідь GraphQL сайту → новинки в product_highlights. Порожній чи зламаний список нічого не стирає. */
create function app.site_novelties_publish(p_content text) returns integer
language plpgsql security definer set search_path = '' as $$
declare
  body jsonb;
  items jsonb;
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

/** Запит до сайту (відповідь прийде за кілька секунд). Поки попередній ще чекає — новий не шлемо. */
create function app.site_novelties_request(p_by text) returns bigint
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

  req := net.http_post(
    url := 'https://chudo-ostriv.com.ua/graphql',
    body := jsonb_build_object('query',
      '{products(filter:{category_id:{eq:"338"}},pageSize:1000){total_count items{external_id name}}}'),
    headers := '{"Content-Type": "application/json", "Store": "ua"}'::jsonb,
    timeout_milliseconds := 30000
  );
  insert into app.site_novelties_sync (requested_by, request_id) values (p_by, req) returning id into sync_id;
  return sync_id;
end $$;
revoke all on function app.site_novelties_request(text) from public, anon, authenticated;

/** Розібрати відповіді, що вже прийшли; те, що чекає понад 2 хв, — помилка «сайт не відповів». */
create function app.site_novelties_apply() returns void
language plpgsql security definer set search_path = '' as $$
declare
  s record;
  r record;
  n integer;
begin
  for s in select * from app.site_novelties_sync where finished_at is null order by id for update skip locked loop
    select status_code, content, timed_out, error_msg into r from net._http_response where id = s.request_id;
    if not found then
      if s.requested_at < now() - interval '2 minutes' then
        update app.site_novelties_sync set finished_at = now(), error = 'Сайт не відповів' where id = s.id;
      end if;
      continue;
    end if;
    if coalesce(r.timed_out, false) or r.status_code is distinct from 200 then
      update app.site_novelties_sync set finished_at = now(),
        error = 'Сайт не відповів' || coalesce(' (код ' || r.status_code || ')', '') || coalesce(': ' || left(r.error_msg, 200), '')
       where id = s.id;
      continue;
    end if;
    begin
      n := app.site_novelties_publish(r.content);
      update app.site_novelties_sync set finished_at = now(), published = n where id = s.id;
    exception when others then
      update app.site_novelties_sync set finished_at = now(), error = left(sqlerrm, 300) where id = s.id;
    end;
  end loop;
  -- Історія — за 30 днів.
  delete from app.site_novelties_sync where requested_at < now() - interval '30 days';
end $$;
revoke all on function app.site_novelties_apply() from public, anon, authenticated;

-- ---------- Адмінка /stock/ ----------

/** «Оновити з сайту»: адмін залишків просить свіжий список. Повертає номер синхронізації. */
create function public.refresh_site_novelties() returns bigint
language plpgsql security definer set search_path = '' as $$
begin
  if not (app.firebase_ok() and app.is_stock_admin()) then
    raise exception 'Потрібні права адміністратора залишків' using errcode = '42501';
  end if;
  return app.site_novelties_request(app.uid());
end $$;
revoke all on function public.refresh_site_novelties() from public, anon;
grant execute on function public.refresh_site_novelties() to authenticated;

/** Стан останньої синхронізації (і розбір відповіді, якщо вона вже прийшла) — для адмінки. */
create function public.site_novelties_status()
returns table (requested_at timestamptz, requested_by text, finished_at timestamptz, published integer, error text,
               last_ok_at timestamptz)
language plpgsql security definer set search_path = '' as $$
begin
  if not (app.firebase_ok() and app.is_stock_admin()) then
    raise exception 'Потрібні права адміністратора залишків' using errcode = '42501';
  end if;
  perform app.site_novelties_apply();
  return query
    select s.requested_at, case when s.requested_by = 'cron' then 'автоматично' else 'адмін' end,
           s.finished_at, s.published, s.error,
           (select max(o.finished_at) from app.site_novelties_sync o where o.published is not null)
      from app.site_novelties_sync s order by s.id desc limit 1;
end $$;
revoke all on function public.site_novelties_status() from public, anon;
grant execute on function public.site_novelties_status() to authenticated;

-- ---------- Розклад: о 05:00 і 13:00 за Києвом (UTC 03:00 і 11:00; влітку на годину пізніше) ----------
select cron.schedule('site-novelties-request', '0 3,11 * * *', $$select app.site_novelties_request('cron')$$);
select cron.schedule('site-novelties-apply', '* * * * *', $$select app.site_novelties_apply()$$);
