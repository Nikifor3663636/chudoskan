-- Ролі мережі з вебадмінки (раніше — лише Supabase Dashboard).
--
-- Власник мережі (app.network_owners): єдиний адмін мережі на момент цієї міграції; далі — лише з Dashboard. Власник призначає й знімає адмінів мережі; власника з адмінки не зняти й не заблокувати,
-- тож людина, якій дали права адміна мережі, не відбере їх у власника.
-- Адмін мережі призначає й знімає адміна залишків. Кожна зміна — у журнал дій.

create table app.network_owners (
  uid text primary key references public.users(uid) on delete cascade,
  added_at timestamptz not null default now()
);
revoke all on app.network_owners from public, anon, authenticated, service_role;
-- Власником стає єдиний адмін мережі. Якщо їх кілька — нікого автоматично (щоб чужий обліковий запис
-- не став власником непомітно); тоді власника додають у Dashboard: insert into app.network_owners (uid) values ('…').
insert into app.network_owners (uid)
select uid from public.users where super_admin and approved
  and (select count(*) from public.users where super_admin and approved) = 1;

create function app.is_owner(p_uid text default null) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (select 1 from app.network_owners o join public.users u using (uid)
                 where o.uid = coalesce(p_uid, app.uid()) and u.approved)
$$;
revoke execute on function app.is_owner(text) from public, anon;
-- Тригер users_owner_guard виконується з правами клієнта (так він бачить, хто змінює): лише «так/ні» про власника.
grant execute on function app.is_owner(text) to authenticated;

-- Вебадмінка: чи я власник (показати перемикач «Адмін мережі»).
create function public.am_network_owner() returns boolean
language sql stable security definer set search_path = '' as $$
  select app.firebase_ok() and app.is_owner()
$$;
revoke all on function public.am_network_owner() from public, anon;
grant execute on function public.am_network_owner() to authenticated;

-- Хто власник (позначка в картці, щоб не пропонувати дії, які база однаково не дозволить).
create function public.network_owner_uids() returns setof text
language sql stable security definer set search_path = '' as $$
  select o.uid from app.network_owners o where app.firebase_ok() and app.is_super()
$$;
revoke all on function public.network_owner_uids() from public, anon;
grant execute on function public.network_owner_uids() to authenticated;

create function public.set_network_role(p_uid text, p_role text, p_on boolean) returns void
language plpgsql volatile security definer set search_path = '' as $$
declare v_shop text;
begin
  perform app.require_super_admin();
  if p_role not in ('super', 'stock') or p_on is null then
    raise exception 'role is super or stock' using errcode = '22023';
  end if;
  if p_role = 'super' and not app.is_owner() then
    raise exception 'only the network owner grants network admin' using errcode = '42501';
  end if;
  if app.is_owner(p_uid) and not p_on then
    raise exception 'network owner keeps the role' using errcode = '42501';
  end if;
  if p_on and not exists (select 1 from public.users where uid = p_uid and approved and not blocked) then
    raise exception 'only approved, not blocked employees' using errcode = 'P0002';
  end if;
  select shop_id into v_shop from public.users where uid = p_uid;
  if not found then raise exception 'no such user' using errcode = 'P0002'; end if;
  if p_role = 'super' then
    update public.users set super_admin = p_on where uid = p_uid;
  else
    update public.users set stock_admin = p_on where uid = p_uid;
  end if;
  insert into public.admin_log (by_uid, action, target, shop_id, details)
  values (app.uid(), 'networkRole', p_uid, v_shop, jsonb_build_object('role', p_role, 'on', p_on));
end $$;
revoke all on function public.set_network_role(text, text, boolean) from public, anon;
grant execute on function public.set_network_role(text, text, boolean) to authenticated;

-- Власника не блокує ніхто з адмінки (блокування знімає approved — і разом з ним усі права).
create function app.owner_block_guard() returns trigger
language plpgsql set search_path = '' as $$
begin
  if current_user in ('authenticated', 'anon') and app.is_owner(old.uid)
     and (new.blocked is distinct from old.blocked or (old.approved and not new.approved)) then
    raise exception 'network owner cannot be blocked from the app' using errcode = '42501';
  end if;
  return new;
end $$;
create trigger users_owner_guard before update on public.users for each row execute function app.owner_block_guard();
