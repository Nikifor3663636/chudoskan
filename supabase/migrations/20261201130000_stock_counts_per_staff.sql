-- Кількість у залишках — окремим співробітникам, а не лише всім одразу.
-- Адмін мережі вмикає в картці співробітника («Доступ» → «Бачить кількість у залишках»); галочка мережі лишається.
-- Колонку змінює лише set_staff_stock_counts — прямого UPDATE немає (grant update на users її не містить).

alter table public.users add column stock_counts boolean not null default false;

create or replace function public.my_stock_counts() returns boolean
language sql stable security definer set search_path = '' as $$
  select app.firebase_ok() and app.is_approved()
     and (app.is_stock_admin() or app.is_leadership()
          or coalesce((select s.stock_counts_visible from app.network_settings s), false)
          or coalesce((select u.stock_counts from public.users u where u.uid = app.uid()), false))
$$;

create function public.set_staff_stock_counts(p_uid text, p_on boolean) returns void
language plpgsql volatile security definer set search_path = '' as $$
declare v_shop text;
begin
  perform app.require_super_admin();
  if p_on is null then raise exception 'value is required' using errcode = '22004'; end if;
  update public.users set stock_counts = p_on where uid = p_uid returning shop_id into v_shop;
  if not found then raise exception 'no such user' using errcode = 'P0002'; end if;
  insert into public.admin_log (by_uid, action, target, shop_id, details)
  values (app.uid(), 'staff.stockCounts', p_uid, v_shop, jsonb_build_object('visible', p_on));
end $$;
revoke all on function public.set_staff_stock_counts(text, boolean) from public, anon;
grant execute on function public.set_staff_stock_counts(text, boolean) to authenticated;
