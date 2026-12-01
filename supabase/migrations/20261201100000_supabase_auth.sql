-- Вихід із Firebase, крок 1: база приймає вхід Supabase Auth поряд із Firebase.
--
-- Акаунти переносяться непомітно: при першому вході в нову версію функція auth-migrate
-- перевіряє пароль у Firebase і створює користувача Supabase з тим самим паролем.
-- Ідентифікатор співробітника в усіх таблицях лишається тим самим (uid Firebase):
-- він записаний у app_metadata.fb_uid нового користувача й приходить у токені.
-- Нові реєстрації (без Firebase) отримують uid = id користувача Supabase.
-- Старі версії застосунку з токеном Firebase працюють як раніше, поки Firebase не вимкнемо.

-- Зв'язок «uid Firebase → користувач Supabase»: для скидання пароля й підрахунку, хто вже перейшов.
create table app.auth_links (
  fb_uid      text primary key check (char_length(fb_uid) between 1 and 128),
  user_id     uuid not null unique references auth.users(id) on delete cascade,
  kind        text not null default 'staff' check (kind in ('staff', 'pc')),
  migrated_at timestamptz not null default now()
);
revoke all on app.auth_links from public, anon, authenticated;

-- Токен, виданий Supabase Auth цього проєкту (підпис перевіряє PostgREST), не анонімний.
create function app.supabase_token() returns boolean
language sql stable set search_path = '' as $$
  select coalesce(auth.jwt() ->> 'iss', '') like '%/auth/v1'
     and coalesce(auth.jwt() ->> 'aud', '') = 'authenticated'
     and coalesce(auth.jwt() ->> 'role', '') = 'authenticated'
     and not coalesce((auth.jwt() ->> 'is_anonymous')::boolean, false)
$$;
revoke execute on function app.supabase_token() from public, anon;
grant execute on function app.supabase_token() to authenticated;

-- uid співробітника: з Firebase — sub; із Supabase — перенесений uid Firebase або власний id.
-- app_metadata змінює лише сервер (service_role), користувач — ні.
create or replace function app.uid() returns text
language sql stable set search_path = '' as $$
  select nullif(case
    when app.supabase_token() then coalesce(nullif(auth.jwt() -> 'app_metadata' ->> 'fb_uid', ''), auth.jwt() ->> 'sub')
    else auth.jwt() ->> 'sub'
  end, '')
$$;

-- Особа підтверджена: токен нашого Firebase або нашого Supabase Auth.
-- Назва лишається старою: на неї спираються firebase_ok() і device_login_profile().
create or replace function app.firebase_identity_ok() returns boolean
language sql stable set search_path = '' as $$
  select ((coalesce(auth.jwt() ->> 'iss', '') = 'https://securetoken.google.com/chudoostriv'
           and coalesce(auth.jwt() ->> 'aud', '') = 'chudoostriv')
          or app.supabase_token())
     and app.uid() is not null
$$;
revoke execute on function app.firebase_identity_ok() from public, anon, authenticated;

-- Скільки вже перейшло (для мережевого адміна): усього співробітників і з них на Supabase.
create function public.auth_migration_status() returns table (staff bigint, migrated bigint, pcs_migrated bigint)
language sql stable security definer set search_path = '' as $$
  select (select count(*) from public.users),
         (select count(*) from public.users u where u.uid in (select fb_uid from app.auth_links where kind = 'staff')
                                                  or u.uid in (select id::text from auth.users)),
         (select count(*) from app.auth_links where kind = 'pc')
  where app.is_super()
$$;
revoke all on function public.auth_migration_status() from public, anon;
grant execute on function public.auth_migration_status() to authenticated;

-- Для функцій auth-migrate і reset-password (лише service_role): знайти й записати зв'язок.
create function public.auth_link_get(p_fb_uid text) returns uuid
language sql stable security definer set search_path = '' as $$
  select user_id from app.auth_links where fb_uid = p_fb_uid
$$;

create function public.auth_link_save(p_fb_uid text, p_user uuid, p_kind text) returns void
language sql security definer set search_path = '' as $$
  insert into app.auth_links (fb_uid, user_id, kind) values (p_fb_uid, p_user, p_kind)
  on conflict (fb_uid) do update set user_id = excluded.user_id, kind = excluded.kind
$$;

-- Користувач Supabase за email (повтор після обірваного перенесення).
create function public.auth_user_by_email(p_email text) returns uuid
language sql stable security definer set search_path = '' as $$
  select id from auth.users where lower(email) = lower(p_email) limit 1
$$;

revoke all on function public.auth_link_get(text), public.auth_link_save(text, uuid, text),
  public.auth_user_by_email(text) from public, anon, authenticated;
grant execute on function public.auth_link_get(text), public.auth_link_save(text, uuid, text),
  public.auth_user_by_email(text) to service_role;
