-- Єдині права підтверджених співробітників, блокування лише за затвердженою посадою.
create or replace function app.default_perms(p_job text) returns text[]
language sql immutable set search_path = '' as $$
  select array['scan','cart','cashier','orders_pick','orders_issue','print_single','offline','printers','shop_team']
    || case when p_job in ('manager', 'senior') then array['block_staff'] else '{}'::text[] end
$$;

create or replace function app.perms_of(p_uid text) returns text[]
language sql stable security definer set search_path = '' as $$
  select coalesce((select app.default_perms(u.job_title) from public.users u where u.uid = p_uid), '{}'::text[])
$$;

create or replace function public.my_permissions() returns text[]
language sql stable security definer set search_path = '' as $$
  select case when app.is_approved() then app.perms_of(app.uid()) else '{}'::text[] end
$$;

revoke execute on function public.set_staff_permission(text, text, boolean) from authenticated;

create or replace function app.can_block_staff(p_shop text) returns boolean
language sql stable security definer set search_path = '' as $$
  select coalesce((select u.approved and not u.blocked and u.job_title in ('manager', 'senior')
                   and (u.super_admin or (p_shop <> '' and u.shop_id = p_shop))
                   from public.users u where u.uid = app.uid()), false)
$$;

drop policy if exists users_select_for_staff_block on public.users;
create policy users_select_for_staff_block on public.users for select to authenticated
  using (app.firebase_ok() and app.can_block_staff(shop_id) and not super_admin and not admin);

create or replace function app.users_block_guard() returns trigger
language plpgsql set search_path = '' as $$
begin
  if current_user not in ('authenticated', 'anon') then return new; end if;
  if new.blocked is distinct from old.blocked and
     (old.uid = app.uid() or not app.firebase_ok() or not app.can_block_staff(old.shop_id)
      or (old.super_admin and not app.is_super())) then
    raise exception 'staff blocking requires a manager or deputy' using errcode = '42501';
  end if;
  if old.blocked and old.uid = app.uid()
     and (new.shop, new.shop_id, new.region) is distinct from (old.shop, old.shop_id, old.region) then
    raise exception 'blocked account keeps its shop' using errcode = '42501';
  end if;
  return new;
end $$;

create or replace function public.set_staff_blocked(p_uid text, p_blocked boolean) returns void
language plpgsql security definer set search_path = '' as $$
declare
  target public.users%rowtype;
begin
  select * into target from public.users where uid = p_uid for update;
  if not found or p_blocked is null or p_uid = app.uid() or not app.firebase_ok()
    or not app.can_block_staff(target.shop_id)
    or app.is_owner(target.uid)
    or (target.super_admin and not app.is_super())
    or (target.admin and not app.can_manage(target.shop_id)) then
    raise exception 'staff blocking requires a manager or deputy' using errcode = '42501';
  end if;
  if target.blocked = p_blocked then return; end if;
  update public.users
    set blocked = p_blocked, approved = not p_blocked,
        approved_by = case when p_blocked then target.approved_by else app.uid() end,
        admin = case when p_blocked then false else target.admin end, changed_at = now()
    where uid = p_uid;
  insert into public.admin_log(by_uid, action, target, shop_id)
    values (app.uid(), case when p_blocked then 'block' else 'unblock' end, p_uid, target.shop_id);
end $$;
revoke all on function public.set_staff_blocked(text, boolean) from public, anon;
grant execute on function public.set_staff_blocked(text, boolean) to authenticated;
