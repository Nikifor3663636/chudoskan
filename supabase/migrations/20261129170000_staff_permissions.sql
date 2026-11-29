-- Адмінка: посади, права за функціями, «Керівництво» (лише перегляд), доступ до журналу своїх людей.
-- Ролі approved / admin / super_admin / stock_admin не змінюються; super_admin і stock_admin — лише в консолі.

-- 1. Посада «Касир»; «Продавець» = продавець-консультант (код seller лишається).
alter table public.users drop constraint if exists users_job_title_check;
alter table public.users add constraint users_job_title_check
  check (job_title in ('', 'manager', 'senior', 'cashier', 'seller'));

-- 2. «Керівництво» (уся мережа, лише перегляд) і доступ до журналу своїх людей (керуючий / старший).
--    Обидва ставить лише адмін мережі функцією set_staff_access — прямого UPDATE немає.
alter table public.users add column leadership boolean not null default false;
alter table public.users add column audit_access boolean not null default false;

create function app.is_leadership() returns boolean
language sql stable security definer set search_path = '' as $$
  select coalesce((select approved and leadership from public.users where uid = app.uid()), false)
$$;

-- Журнал своїх людей: адмін мережі; або співробітник з дозволом на журнал — лише свій магазин.
create function app.can_audit(p_shop text) returns boolean
language sql stable security definer set search_path = '' as $$
  select app.is_super() or app.is_leadership()
    or coalesce((select u.approved and u.audit_access and u.shop_id = p_shop and u.job_title in ('manager', 'senior')
                 from public.users u where u.uid = app.uid()), false)
$$;

-- 3. Права за функціями. Типові — за посадою (погоджена таблиця), окремі позначки — staff_permissions.
create table public.staff_permissions (
  uid     text not null references public.users(uid) on delete cascade,
  perm    text not null check (perm in (
            'scan', 'stock_own', 'stock_network', 'cart', 'cashier', 'orders_pick', 'orders_issue',
            'print_single', 'print_batch', 'offline', 'printers', 'shop_team', 'block_staff')),
  allowed boolean not null,
  changed_by text not null,
  changed_at timestamptz not null default now(),
  primary key (uid, perm)
);
alter table public.staff_permissions enable row level security;
revoke all on public.staff_permissions from anon, authenticated;
grant select on public.staff_permissions to authenticated;
create policy perms_select on public.staff_permissions for select to authenticated
  using (uid = app.uid() or app.is_super() or app.is_leadership()
         or exists (select 1 from public.users u where u.uid = staff_permissions.uid and app.is_shop_admin(u.shop_id)));

-- Типові права посади (таблиця, погоджена власником 29.11).
create function app.default_perms(p_job text) returns text[]
language sql immutable set search_path = '' as $$
  select case p_job
    when 'manager' then array['scan','stock_own','stock_network','cart','cashier','orders_pick','orders_issue',
                              'print_single','print_batch','offline','printers','shop_team','block_staff']
    when 'senior'  then array['scan','stock_own','stock_network','cart','cashier','orders_pick','orders_issue',
                              'print_single','print_batch','offline','printers']
    when 'cashier' then array['scan','stock_own','cart','cashier','orders_pick','orders_issue','print_single','offline']
    else                array['scan','stock_own','cart','orders_pick','print_single','offline']
  end
$$;

-- Права співробітника: типові посади + окремі позначки (дозволено / заборонено).
create function app.perms_of(p_uid text) returns text[]
language sql stable security definer set search_path = '' as $$
  with u as (select job_title from public.users where uid = p_uid),
       base as (select unnest(app.default_perms(coalesce((select job_title from u), ''))) as perm),
       granted as (select perm from public.staff_permissions where uid = p_uid and allowed),
       denied as (select perm from public.staff_permissions where uid = p_uid and not allowed)
  select coalesce(array_agg(distinct perm order by perm), '{}')
  from (select perm from base union select perm from granted) all_perms
  where perm not in (select perm from denied)
$$;

-- Застосунок: що можна мені (адмін мережі й адмін магазину — усе).
create function public.my_permissions() returns text[]
language sql stable security definer set search_path = '' as $$
  select case
    when not app.is_approved() then '{}'::text[]
    when app.is_super() or app.is_admin() then app.default_perms('manager')
    else app.perms_of(app.uid())
  end
$$;
revoke execute on function public.my_permissions() from public, anon;
grant execute on function public.my_permissions() to authenticated;

-- Адмінка: права співробітника (бачить той, хто бачить співробітника).
create function public.staff_permissions_of(p_uid text) returns text[]
language plpgsql stable security definer set search_path = '' as $$
declare v_shop text;
begin
  select shop_id into v_shop from public.users where uid = p_uid;
  if not (app.is_super() or app.is_leadership() or app.is_shop_admin(v_shop)) then
    raise exception 'not allowed' using errcode = '42501';
  end if;
  return app.perms_of(p_uid);
end $$;
revoke execute on function public.staff_permissions_of(text) from public, anon;
grant execute on function public.staff_permissions_of(text) to authenticated;

-- Адмінка: позначка права (true / false), null — як у посади. Адмін мережі або адмін магазину цього співробітника.
-- «Керівництво» лише дивиться — змінювати не може.
create function public.set_staff_permission(p_uid text, p_perm text, p_allowed boolean) returns void
language plpgsql security definer set search_path = '' as $$
declare v_shop text;
begin
  select shop_id into v_shop from public.users where uid = p_uid;
  if v_shop is null or not (app.is_super() or app.is_shop_admin(v_shop)) then
    raise exception 'not allowed' using errcode = '42501';
  end if;
  if p_allowed is null then
    delete from public.staff_permissions where uid = p_uid and perm = p_perm;
  else
    insert into public.staff_permissions (uid, perm, allowed, changed_by)
    values (p_uid, p_perm, p_allowed, app.uid())
    on conflict (uid, perm) do update set allowed = excluded.allowed, changed_by = excluded.changed_by, changed_at = now();
  end if;
  insert into public.admin_log (by_uid, action, target, shop_id, details)
  values (app.uid(), 'staff.permission', p_uid, v_shop, jsonb_build_object('perm', p_perm, 'allowed', p_allowed));
end $$;
revoke execute on function public.set_staff_permission(text, text, boolean) from public, anon;
grant execute on function public.set_staff_permission(text, text, boolean) to authenticated;

-- Адмін мережі: «Керівництво» й доступ до журналу своїх людей.
create function public.set_staff_access(p_uid text, p_leadership boolean, p_audit_access boolean) returns void
language plpgsql security definer set search_path = '' as $$
declare v_shop text;
begin
  if not app.is_super() then raise exception 'not allowed' using errcode = '42501'; end if;
  update public.users set leadership = coalesce(p_leadership, leadership), audit_access = coalesce(p_audit_access, audit_access)
  where uid = p_uid returning shop_id into v_shop;
  if not found then raise exception 'no such user' using errcode = 'P0002'; end if;
  insert into public.admin_log (by_uid, action, target, shop_id, details)
  values (app.uid(), 'staff.access', p_uid, v_shop, jsonb_build_object('leadership', p_leadership, 'audit_access', p_audit_access));
end $$;
revoke execute on function public.set_staff_access(text, boolean, boolean) from public, anon;
grant execute on function public.set_staff_access(text, boolean, boolean) to authenticated;

-- 4. Читання: «Керівництво» бачить усіх співробітників і журнали; журнал магазину — з дозволом.
drop policy users_select on public.users;
create policy users_select on public.users for select to authenticated
  using (uid = app.uid() or app.is_shop_admin(shop_id) or app.is_super() or app.is_leadership());

drop policy log_select on public.admin_log;
create policy log_select on public.admin_log for select to authenticated
  using (app.is_super() or app.is_leadership()
         or (shop_id is not null and shop_id <> '' and (app.is_shop_admin(shop_id) or app.can_audit(shop_id))));

create policy leadership_security_events on public.security_events
  for select to authenticated using (app.firebase_ok() and app.is_leadership());
