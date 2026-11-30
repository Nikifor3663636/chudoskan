-- Кількість у залишках: одна галочка для всієї мережі в адмінці («Показувати кількість співробітникам»).
-- Знято (типово) — співробітники й адміни магазинів бачать лише «є / немає», без цифр.
-- Адмін мережі, адмін залишків і «Керівництво» бачать кількість завжди.
-- Перемикає лише адмін мережі; кожна зміна — у журнал дій.

create table app.network_settings (
  id boolean primary key default true check (id),
  stock_counts_visible boolean not null default false,
  changed_at timestamptz not null default now(),
  changed_by text
);
insert into app.network_settings default values;
revoke all on app.network_settings from public, anon, authenticated, service_role;

-- Застосунок: чи показувати мені кількість (сервер вирішує з урахуванням ролі).
create function public.my_stock_counts() returns boolean
language sql stable security definer set search_path = '' as $$
  select app.firebase_ok() and app.is_approved()
     and (app.is_stock_admin() or app.is_leadership()
          or coalesce((select s.stock_counts_visible from app.network_settings s), false))
$$;
revoke all on function public.my_stock_counts() from public, anon;
grant execute on function public.my_stock_counts() to authenticated;

-- Адмінка: стан галочки (адмін мережі й «Керівництво»); іншим — порожньо.
create function public.stock_counts_setting()
returns table (visible boolean, changed_at timestamptz)
language sql stable security definer set search_path = '' as $$
  select s.stock_counts_visible, s.changed_at from app.network_settings s
  where app.firebase_ok() and (app.is_super() or app.is_leadership())
$$;
revoke all on function public.stock_counts_setting() from public, anon;
grant execute on function public.stock_counts_setting() to authenticated;

create function public.set_stock_counts_visible(p_on boolean) returns void
language plpgsql volatile security definer set search_path = '' as $$
begin
  perform app.require_super_admin();
  if p_on is null then raise exception 'value is required' using errcode = '22004'; end if;
  update app.network_settings set stock_counts_visible = p_on, changed_at = now(), changed_by = app.uid();
  insert into public.admin_log (by_uid, action, target, details)
  values (app.uid(), 'stock.counts', 'network', jsonb_build_object('visible', p_on));
end $$;
revoke all on function public.set_stock_counts_visible(boolean) from public, anon;
grant execute on function public.set_stock_counts_visible(boolean) to authenticated;
