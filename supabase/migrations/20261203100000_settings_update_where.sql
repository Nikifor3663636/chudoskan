-- Перемикачі «Налаштування мережі» в адмінці не працювали: Supabase вмикає pg_safeupdate для запитів через API,
-- і UPDATE без WHERE падає з «UPDATE requires a WHERE clause» (журнал Postgres 02–03.12).
-- Таблиці налаштувань мають один рядок — додаємо «where true». Решта функцій без змін (як у робочій базі).

CREATE OR REPLACE FUNCTION public.set_device_policy(p_enforce boolean)
 RETURNS void
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
begin
  perform app.require_super_admin();
  if p_enforce is null then raise exception 'enforce is required' using errcode = '22004'; end if;
  -- Вмикаючи з браузера, не замикаємо себе: адмін, що вмикає, потрапляє у винятки.
  if p_enforce and not app.caller_on_device()
     and not exists (select 1 from app.device_exempt where uid = app.uid()) then
    insert into app.device_exempt (uid, reason) values (app.uid(), 'Вебадмінка: адмін мережі, який увімкнув прив''язку');
    insert into public.admin_log (by_uid, action, target, details)
    values (app.uid(), 'device.exempt', app.uid(), jsonb_build_object('on', true, 'text', 'автоматично — щоб не втратити доступ з браузера'));
  end if;
  update app.device_policy set enforce_all = p_enforce, changed_at = now() where true;
  insert into public.admin_log (by_uid, action, target, details)
  values (app.uid(), 'device.policy', 'network', jsonb_build_object('enforce_all', p_enforce));
end $function$;

CREATE OR REPLACE FUNCTION public.set_one_account_per_device(p_on boolean)
 RETURNS void
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
begin
  perform app.require_super_admin();
  if p_on is null then raise exception 'value is required' using errcode = '22004'; end if;
  update app.device_policy set one_account_per_device = p_on, changed_at = now() where true;
  insert into public.admin_log (by_uid, action, target, details)
  values (app.uid(), 'device.oneAccount', 'network', jsonb_build_object('on', p_on));
end $function$;

CREATE OR REPLACE FUNCTION public.set_stock_counts_visible(p_on boolean)
 RETURNS void
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
begin
  perform app.require_super_admin();
  if p_on is null then raise exception 'value is required' using errcode = '22004'; end if;
  update app.network_settings set stock_counts_visible = p_on, changed_at = now(), changed_by = app.uid() where true;
  insert into public.admin_log (by_uid, action, target, details)
  values (app.uid(), 'stock.counts', 'network', jsonb_build_object('visible', p_on));
end $function$;

CREATE OR REPLACE FUNCTION public.set_store_prices_visible(p_on boolean)
 RETURNS void
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
begin
  perform app.require_super_admin();
  if p_on is null then raise exception 'value is required' using errcode = '22004'; end if;
  update app.network_settings set store_prices_visible = p_on, changed_at = now(), changed_by = app.uid() where true;
  insert into public.admin_log (by_uid, action, target, details)
  values (app.uid(), 'stock.storePrices', 'network', jsonb_build_object('visible', p_on));
end $function$;

