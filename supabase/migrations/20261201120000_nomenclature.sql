-- Довідник номенклатури 1С: усі товари мережі, зокрема ті, яких зараз немає на жодному складі
-- (у звіт залишків вони не потрапляють). Код (BOC…) → артикул, назва; штрихкоди — коли 1С їх віддасть.
-- Завантажує адмін залишків файлом на /stock/: begin → chunk × N → commit (одна транзакція).
-- Читають усі підтверджені — пошук за кодом 1С / артикулом, коли в залишках товару немає.

create table public.nomenclature (
  code       text primary key check (length(code) between 1 and 40),
  article    text not null default '' check (length(article) <= 100),
  name       text not null default '' check (length(name) <= 300),
  name_uk    text not null default '' check (length(name_uk) <= 300),
  on_site    boolean not null default false,
  -- Штрихкоди товару з 1С; поки файл без них — порожньо.
  barcodes   text[] not null default '{}',
  updated_at timestamptz not null default now()
);
create index nomenclature_article on public.nomenclature (article);
create index nomenclature_barcodes on public.nomenclature using gin (barcodes);

create table public.nomenclature_uploads (
  id         bigserial primary key,
  at         timestamptz not null default now(),
  by_uid     text not null,
  by_name    text not null default '',
  file_name  text not null default '' check (length(file_name) <= 300),
  rows_total int not null default 0,
  added      int not null default 0,
  removed    int not null default 0,
  status     text not null default 'open' check (status in ('open', 'done', 'failed'))
);

create view public.meta_nomenclature with (security_invoker = true) as
  select id, at as updated_at, by_name as updated_by, rows_total as items, added, removed, file_name
  from public.nomenclature_uploads
  where status = 'done'
  order by at desc, id desc
  limit 1;

create unlogged table app.nomenclature_staging (
  upload_id bigint not null references public.nomenclature_uploads (id) on delete cascade,
  code      text not null check (length(code) between 1 and 40),
  article   text not null default '',
  name      text not null default '',
  name_uk   text not null default '',
  on_site   boolean not null default false,
  -- null — у файлі немає колонки штрихкодів: наявні в довіднику не чіпаємо.
  barcodes  text[],
  primary key (upload_id, code)
);
revoke all on app.nomenclature_staging from public, anon, authenticated;

do $$
declare t text;
begin
  foreach t in array array['nomenclature', 'nomenclature_uploads'] loop
    execute format('alter table public.%I enable row level security', t);
    execute format($p$create policy firebase_only on public.%I as restrictive for all to authenticated
                      using (app.firebase_ok()) with check (app.firebase_ok())$p$, t);
  end loop;
end $$;

grant select on public.nomenclature, public.nomenclature_uploads, public.meta_nomenclature to authenticated;
create policy nomenclature_select on public.nomenclature for select to authenticated using (app.is_approved());
create policy nomenclature_uploads_select on public.nomenclature_uploads for select to authenticated using (app.is_approved());

-- Новий сеанс. Старі незавершені сеанси цього ж адміна закриваються.
create function public.nomenclature_upload_begin(p_file_name text default '')
returns bigint
language plpgsql security definer set search_path = '' as $$
declare v_id bigint;
begin
  perform app.require_stock_admin();
  update public.nomenclature_uploads set status = 'failed' where by_uid = app.uploader() and status = 'open';
  insert into public.nomenclature_uploads (by_uid, by_name, file_name)
  values (app.uploader(), coalesce((app.me()).name, case when app.is_service() then '1С' end, ''), left(coalesce(p_file_name, ''), 300))
  returning id into v_id;
  return v_id;
end $$;

-- Пачка [{code, article, name, name_uk, on_site, barcodes?}] (до 5 000). Повтор коду — перемагає останній.
create function public.nomenclature_upload_chunk(p_id bigint, p_rows jsonb)
returns int
language plpgsql security definer set search_path = '' as $$
declare n int;
begin
  perform app.require_stock_admin();
  if not exists (select 1 from public.nomenclature_uploads where id = p_id and by_uid = app.uploader() and status = 'open') then
    raise exception 'upload % is not open', p_id using errcode = 'P0002';
  end if;
  if jsonb_typeof(p_rows) <> 'array' or jsonb_array_length(p_rows) > 5000 then
    raise exception 'rows: array of at most 5000' using errcode = '22023';
  end if;

  insert into app.nomenclature_staging as s (upload_id, code, article, name, name_uk, on_site, barcodes)
  select distinct on (upper(btrim(r.code)))
         p_id, upper(btrim(r.code)), left(btrim(coalesce(r.article, '')), 100), left(btrim(coalesce(r.name, '')), 300),
         left(btrim(coalesce(r.name_uk, '')), 300), coalesce(r.on_site, false),
         case when r.barcodes is null then null else
           array(select distinct b from jsonb_array_elements_text(r.barcodes) b where b ~ '^\d{6,14}$' order by b) end
  from jsonb_to_recordset(p_rows) as r(code text, article text, name text, name_uk text, on_site boolean, barcodes jsonb)
  where length(btrim(coalesce(r.code, ''))) between 1 and 40
  order by upper(btrim(r.code))
  on conflict (upload_id, code) do update
    set article = excluded.article, name = excluded.name, name_uk = excluded.name_uk,
        on_site = excluded.on_site, barcodes = coalesce(excluded.barcodes, s.barcodes);
  get diagnostics n = row_count;
  return n;
end $$;

-- Застосувати: довідник = файл. Товарів у файлі < 50% від наявних — лише з p_confirm.
create function public.nomenclature_upload_commit(p_id bigint, p_confirm boolean default false)
returns jsonb
language plpgsql security definer set search_path = '' set statement_timeout = '5min' as $$
declare
  v_file int;
  v_prev int;
  v_added int;
  v_removed int;
begin
  perform app.require_stock_admin();
  perform 1 from public.nomenclature_uploads where id = p_id and by_uid = app.uploader() and status = 'open' for update;
  if not found then
    raise exception 'upload % is not open', p_id using errcode = 'P0002';
  end if;

  select count(*) into v_file from app.nomenclature_staging where upload_id = p_id;
  if v_file = 0 then
    raise exception 'empty_file' using errcode = 'P0001';
  end if;
  select count(*) into v_prev from public.nomenclature;
  if v_prev > 0 and v_file < v_prev / 2.0 and not p_confirm then
    raise exception 'confirm_required' using errcode = 'P0001', detail = format('%s,%s', v_file, v_prev);
  end if;

  delete from public.nomenclature c
  where not exists (select 1 from app.nomenclature_staging s where s.upload_id = p_id and s.code = c.code);
  get diagnostics v_removed = row_count;

  select count(*) into v_added from app.nomenclature_staging s
  where s.upload_id = p_id and not exists (select 1 from public.nomenclature c where c.code = s.code);

  -- Файл без колонки штрихкодів (barcodes = null) — штрихкоди в довіднику лишаються як були.
  insert into public.nomenclature as c (code, article, name, name_uk, on_site, barcodes, updated_at)
  select s.code, s.article, s.name, s.name_uk, s.on_site, coalesce(s.barcodes, old.barcodes, '{}'), now()
  from app.nomenclature_staging s left join public.nomenclature old on old.code = s.code
  where s.upload_id = p_id
  on conflict (code) do update
    set article = excluded.article, name = excluded.name, name_uk = excluded.name_uk, on_site = excluded.on_site,
        barcodes = excluded.barcodes, updated_at = now()
    where (c.article, c.name, c.name_uk, c.on_site, c.barcodes) is distinct from
          (excluded.article, excluded.name, excluded.name_uk, excluded.on_site, excluded.barcodes);

  delete from app.nomenclature_staging where upload_id = p_id;
  update public.nomenclature_uploads set status = 'done', rows_total = v_file, added = v_added, removed = v_removed where id = p_id;
  return jsonb_build_object('items', v_file, 'added', v_added, 'removed', v_removed);
end $$;

create function public.nomenclature_upload_abort(p_id bigint)
returns void
language plpgsql security definer set search_path = '' as $$
begin
  perform app.require_stock_admin();
  delete from app.nomenclature_staging where upload_id = p_id;
  update public.nomenclature_uploads set status = 'failed' where id = p_id and by_uid = app.uploader() and status = 'open';
end $$;

revoke execute on function public.nomenclature_upload_begin(text), public.nomenclature_upload_chunk(bigint, jsonb),
  public.nomenclature_upload_commit(bigint, boolean), public.nomenclature_upload_abort(bigint) from public, anon;
grant execute on function public.nomenclature_upload_begin(text), public.nomenclature_upload_chunk(bigint, jsonb),
  public.nomenclature_upload_commit(bigint, boolean), public.nomenclature_upload_abort(bigint) to authenticated;
