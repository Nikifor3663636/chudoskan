-- 1. Входи з iPhone і веб-версії застосунку: подія session.app з IP і пристроєм.
--    Браузер не має перевіреної сесії пристрою, тож назва пристрою — зі слів клієнта; IP — із заголовків
--    запиту (проксі Supabase), клієнт його не надсилає. Вхід у вебадмінку тепер теж з IP.
--    У журнал — за новим IP або раз на годину, щоб оновлення сторінки не засмічувало журнал.
-- 2. Адмін мережі змінює ПІБ співробітника; стара й нова назва — у журнал дій.

-- ---------- IP запиту ----------

-- Перший валідний IP: cf-connecting-ip → x-real-ip → перший у x-forwarded-for. Немає — null.
create function app.request_ip() returns inet
language plpgsql stable set search_path = '' as $$
declare
  h jsonb := coalesce(nullif(current_setting('request.headers', true), '')::jsonb, '{}'::jsonb);
  c text;
begin
  foreach c in array array[h ->> 'cf-connecting-ip', h ->> 'x-real-ip', split_part(coalesce(h ->> 'x-forwarded-for', ''), ',', 1)] loop
    c := btrim(coalesce(c, ''));
    continue when c = '' or length(c) > 45 or c !~ '^[0-9A-Fa-f:.]+$';
    begin
      return c::inet;
    exception when others then
      continue;
    end;
  end loop;
  return null;
end $$;
revoke execute on function app.request_ip() from public, anon, authenticated;

alter table public.security_events drop constraint if exists security_events_action_check;
alter table public.security_events add constraint security_events_action_check check (action in (
  'account.registered', 'account.profile_changed', 'account.access_changed',
  'printer.added', 'printer.changed', 'printer.removed',
  'device.paired', 'device.unpaired',
  'print.queued', 'print.status_changed', 'stock.imported',
  'session.allowed', 'session.denied', 'session.revoked', 'session.web', 'session.app'
));

-- ---------- Вхід з iPhone / веб-версії ----------

-- p_device — «iPhone · iOS 18.1 · Safari» тощо (до 80 символів). true — записано, false — пропущено.
create function public.note_app_login(p_device text default null) returns boolean
language plpgsql volatile security definer set search_path = '' as $$
declare
  me text := app.uid();
  v_ip inet := app.request_ip();
  v_shop text;
begin
  if not app.firebase_ok() or not app.is_approved() then return false; end if;
  if exists (select 1 from public.security_events
             where by_uid = me and action = 'session.app' and at > statement_timestamp() - interval '1 hour'
               and ip is not distinct from v_ip) then
    return false;
  end if;
  select shop_id into v_shop from public.users where uid = me;
  insert into public.security_events (by_uid, action, target, shop_id, ip, device, outcome)
  values (me, 'session.app', me, nullif(v_shop, ''), v_ip,
          left(coalesce(app.device_label(p_device), 'Невідомий пристрій'), 80), 'web_app');
  return true;
end $$;
revoke all on function public.note_app_login(text) from public, anon;
grant execute on function public.note_app_login(text) to authenticated;

-- Вебадмінка: те саме, що раніше, і тепер з IP (новий IP — пишемо одразу).
create or replace function public.note_web_login(p_agent text default null) returns boolean
language plpgsql volatile security definer set search_path = '' as $$
declare
  me text := app.uid();
  v_ip inet := app.request_ip();
  v_shop text;
begin
  if not app.firebase_ok() or not app.is_approved() then return false; end if;
  if exists (select 1 from public.security_events
             where by_uid = me and action = 'session.web' and at > statement_timestamp() - interval '10 minutes'
               and ip is not distinct from v_ip) then
    return false;
  end if;
  select shop_id into v_shop from public.users where uid = me;
  insert into public.security_events (by_uid, action, target, shop_id, ip, device, outcome)
  values (me, 'session.web', me, nullif(v_shop, ''), v_ip,
          left('Браузер: ' || coalesce(app.device_label(p_agent), 'невідомий'), 80), 'web_admin');
  return true;
end $$;

-- ---------- ПІБ співробітника ----------

create function public.set_staff_name(p_uid text, p_name text) returns void
language plpgsql volatile security definer set search_path = '' as $$
declare
  v_name text := btrim(regexp_replace(coalesce(p_name, ''), '\s+', ' ', 'g'));
  v_old text;
  v_shop text;
begin
  perform app.require_super_admin();
  if length(v_name) < 2 or length(v_name) > 200 then
    raise exception 'name: 2..200 characters' using errcode = '22023';
  end if;
  select name, shop_id into v_old, v_shop from public.users where uid = p_uid for update;
  if not found then raise exception 'no such user' using errcode = 'P0002'; end if;
  if v_old = v_name then return; end if;
  update public.users set name = v_name where uid = p_uid;
  insert into public.admin_log (by_uid, action, target, shop_id, details)
  values (app.uid(), 'staff.name', p_uid, nullif(v_shop, ''), jsonb_build_object('from', v_old, 'to', v_name));
end $$;
revoke all on function public.set_staff_name(text, text) from public, anon;
grant execute on function public.set_staff_name(text, text) to authenticated;
