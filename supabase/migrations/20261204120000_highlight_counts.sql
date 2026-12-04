-- Кількість на плитках «Новинки» / «Акції» на головній (напр. «625 товарів», «31 акцій») — за замовчуванням прихована.
-- Адмін мережі вмикає окремим співробітникам у картці («Доступ» → «Бачить кількість новинок і акцій»).
-- Адмін мережі бачить кількість завжди (це вирішує застосунок).
-- Колонку змінює лише set_staff_highlight_counts — прямого UPDATE немає (grant update на users її не містить).
-- Читати свій рядок (select *) співробітник уже може.

alter table public.users add column highlight_counts boolean not null default false;

create function public.set_staff_highlight_counts(p_uid text, p_on boolean) returns void
language plpgsql volatile security definer set search_path = '' as $$
declare v_shop text;
begin
  perform app.require_super_admin();
  if p_on is null then raise exception 'value is required' using errcode = '22004'; end if;
  update public.users set highlight_counts = p_on where uid = p_uid returning shop_id into v_shop;
  if not found then raise exception 'no such user' using errcode = 'P0002'; end if;
  insert into public.admin_log (by_uid, action, target, shop_id, details)
  values (app.uid(), 'staff.highlightCounts', p_uid, v_shop, jsonb_build_object('visible', p_on));
end $$;
revoke all on function public.set_staff_highlight_counts(text, boolean) from public, anon;
grant execute on function public.set_staff_highlight_counts(text, boolean) to authenticated;
