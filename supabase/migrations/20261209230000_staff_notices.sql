-- «Повідомлення співробітникам»: адмін мережі пише текст і вибирає посади (керуючий, заступник…).
-- Android раз на 15 хв (і при відкритті) питає нові повідомлення й показує системне сповіщення;
-- веб-версія показує їх вікном при відкритті. Кожен телефон відмічає «доставлено» — адмін бачить, скільком дійшло.

create table public.staff_notices (
  id bigint generated always as identity primary key,
  at timestamptz not null default now(),
  by_uid text not null,
  title text not null check (char_length(title) between 1 and 80),
  body text not null check (char_length(body) between 1 and 1000),
  -- Посади отримувачів (users.job_title, а якщо порожньо — посада з анкети). Порожній масив — усі.
  jobs text[] not null default '{}' check (jobs <@ array['manager', 'senior', 'seller', 'cashier']::text[])
);
alter table public.staff_notices enable row level security;
revoke all on public.staff_notices from public, anon, authenticated;

create table public.staff_notice_receipts (
  notice_id bigint not null references public.staff_notices (id) on delete cascade,
  uid text not null,
  at timestamptz not null default now(),
  primary key (notice_id, uid)
);
alter table public.staff_notice_receipts enable row level security;
revoke all on public.staff_notice_receipts from public, anon, authenticated;

-- Посада людини для розсилки.
create function app.notice_job(p_uid text) returns text
language sql stable security definer set search_path = '' as $$
  select coalesce(nullif(u.job_title, ''), nullif(u.requested_job_title, ''), '') from public.users u where u.uid = p_uid
$$;
revoke all on function app.notice_job(text) from public, anon, authenticated;

-- Кому адресовано: підтверджений, не заблокований, посада у списку (порожній список — усім).
create function app.notice_for(p_jobs text[], p_uid text) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (select 1 from public.users u where u.uid = p_uid and u.approved and not u.blocked)
     and (cardinality(p_jobs) = 0 or app.notice_job(p_uid) = any (p_jobs))
$$;
revoke all on function app.notice_for(text[], text) from public, anon, authenticated;

-- Адмін мережі: надіслати. Повертає, скільком співробітникам адресовано.
create function public.send_staff_notice(p_title text, p_body text, p_jobs text[] default '{}') returns integer
language plpgsql volatile security definer set search_path = '' as $$
declare
  v_title text := btrim(coalesce(p_title, ''));
  v_body text := btrim(coalesce(p_body, ''));
  v_jobs text[] := coalesce(p_jobs, '{}');
  v_id bigint;
  v_count integer;
begin
  perform app.require_super_admin();
  if v_title = '' or v_body = '' then raise exception 'title and body are required' using errcode = '22004'; end if;
  insert into public.staff_notices (by_uid, title, body, jobs) values (app.uid(), v_title, v_body, v_jobs) returning id into v_id;
  select count(*) into v_count from public.users u where app.notice_for(v_jobs, u.uid);
  insert into public.admin_log (by_uid, action, target, details)
  values (app.uid(), 'staff.notice', v_id::text, jsonb_build_object('title', v_title, 'jobs', v_jobs, 'recipients', v_count));
  return v_count;
end $$;
revoke all on function public.send_staff_notice(text, text, text[]) from public, anon;
grant execute on function public.send_staff_notice(text, text, text[]) to authenticated;

-- Телефон / веб-версія: мої повідомлення новіші за p_after (за останні 14 днів).
create function public.my_notices(p_after bigint default 0)
returns table (id bigint, at timestamptz, title text, body text)
language sql stable security definer set search_path = '' as $$
  select n.id, n.at, n.title, n.body from public.staff_notices n
  where app.firebase_ok() and n.id > coalesce(p_after, 0) and n.at > now() - interval '14 days'
    and app.notice_for(n.jobs, app.uid())
  order by n.id
  limit 20
$$;
revoke all on function public.my_notices(bigint) from public, anon;
grant execute on function public.my_notices(bigint) to authenticated;

-- Показали співробітнику — «доставлено».
create function public.mark_notices_delivered(p_ids bigint[]) returns integer
language plpgsql volatile security definer set search_path = '' as $$
declare v_count integer;
begin
  if not app.firebase_ok() or app.uid() is null then return 0; end if;
  insert into public.staff_notice_receipts (notice_id, uid)
  select n.id, app.uid() from public.staff_notices n
  where n.id = any (coalesce(p_ids, '{}')) and app.notice_for(n.jobs, app.uid())
  on conflict do nothing;
  get diagnostics v_count = row_count;
  return v_count;
end $$;
revoke all on function public.mark_notices_delivered(bigint[]) from public, anon;
grant execute on function public.mark_notices_delivered(bigint[]) to authenticated;

-- Адмінка: надіслані, скільком адресовано і скільком доставлено.
create function public.staff_notices_sent()
returns table (id bigint, at timestamptz, by_name text, title text, body text, jobs text[], recipients integer, delivered integer)
language sql stable security definer set search_path = '' as $$
  select n.id, n.at, coalesce(b.name, n.by_uid), n.title, n.body, n.jobs,
         (select count(*)::int from public.users u where app.notice_for(n.jobs, u.uid)),
         (select count(*)::int from public.staff_notice_receipts r where r.notice_id = n.id)
  from public.staff_notices n
  left join public.users b on b.uid = n.by_uid
  where app.firebase_ok() and app.is_super()
  order by n.id desc
  limit 50
$$;
revoke all on function public.staff_notices_sent() from public, anon;
grant execute on function public.staff_notices_sent() to authenticated;

-- Кому доставлено / не доставлено (по одному повідомленню).
create function public.staff_notice_recipients(p_id bigint)
returns table (uid text, name text, shop text, job text, delivered_at timestamptz)
language sql stable security definer set search_path = '' as $$
  select u.uid, u.name, u.shop, app.notice_job(u.uid), r.at
  from public.staff_notices n
  join public.users u on app.notice_for(n.jobs, u.uid)
  left join public.staff_notice_receipts r on r.notice_id = n.id and r.uid = u.uid
  where n.id = p_id and app.firebase_ok() and app.is_super()
  order by r.at nulls first, u.shop, u.name
$$;
revoke all on function public.staff_notice_recipients(bigint) from public, anon;
grant execute on function public.staff_notice_recipients(bigint) to authenticated;
