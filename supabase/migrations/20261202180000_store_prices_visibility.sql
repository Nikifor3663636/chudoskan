-- Ціна магазину: одна галочка для всієї мережі в адмінці («Показувати ціну магазину співробітникам»).
-- Увімкнено (типово, як було) — підтверджені бачать «У магазині» на картці товару.
-- Знято — співробітники й адміни магазинів цін магазину не отримують зовсім (RLS), лише ціну сайту.
-- Адмін мережі, адмін залишків і «Керівництво» бачать ціну магазину завжди.
-- Перемикає лише адмін мережі; кожна зміна — у журнал дій.

alter table app.network_settings add column store_prices_visible boolean not null default true;

create function app.can_see_store_prices() returns boolean
language sql stable security definer set search_path = '' as $$
  select app.firebase_ok() and app.is_approved()
     and (app.is_stock_admin() or app.is_super() or app.is_leadership()
          or coalesce((select s.store_prices_visible from app.network_settings s), true))
$$;
revoke all on function app.can_see_store_prices() from public, anon;
grant execute on function app.can_see_store_prices() to authenticated;

-- Знято — рядків немає: картка, копія на телефоні й store_prices_all() (security invoker) лишаються без цін.
drop policy store_prices_select on public.store_prices;
create policy store_prices_select on public.store_prices for select to authenticated using (app.can_see_store_prices());

-- Застосунок: чи показувати мені ціну магазину (і чи тримати її в копії без інтернету).
create function public.my_store_prices() returns boolean
language sql stable security definer set search_path = '' as $$
  select app.can_see_store_prices()
$$;
revoke all on function public.my_store_prices() from public, anon;
grant execute on function public.my_store_prices() to authenticated;

-- Адмінка: стан галочки (адмін мережі й «Керівництво»); іншим — порожньо.
create function public.store_prices_setting()
returns table (visible boolean, changed_at timestamptz)
language sql stable security definer set search_path = '' as $$
  select s.store_prices_visible, s.changed_at from app.network_settings s
  where app.firebase_ok() and (app.is_super() or app.is_leadership())
$$;
revoke all on function public.store_prices_setting() from public, anon;
grant execute on function public.store_prices_setting() to authenticated;

create function public.set_store_prices_visible(p_on boolean) returns void
language plpgsql volatile security definer set search_path = '' as $$
begin
  perform app.require_super_admin();
  if p_on is null then raise exception 'value is required' using errcode = '22004'; end if;
  update app.network_settings set store_prices_visible = p_on, changed_at = now(), changed_by = app.uid();
  insert into public.admin_log (by_uid, action, target, details)
  values (app.uid(), 'stock.storePrices', 'network', jsonb_build_object('visible', p_on));
end $$;
revoke all on function public.set_store_prices_visible(boolean) from public, anon;
grant execute on function public.set_store_prices_visible(boolean) to authenticated;
