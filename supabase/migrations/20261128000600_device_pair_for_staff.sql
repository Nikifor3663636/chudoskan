-- «Принтери → Godex → Код підключення ПК»: ПК з програмою «ЧудоСкан Друк» підключає до свого магазину
-- будь-який підтверджений співробітник (як і решту принтерів, 20261128000400). Чужий магазин — ні;
-- відключити ПК — як і раніше, лише адмін магазину / мережі.

create or replace function public.device_pairing_get(p_code text) returns table (code text, pc_name text, expires_at timestamptz)
language sql stable security definer set search_path = '' as $$
  select p.code, p.pc_name, p.expires_at from public.device_pairing p
  where p.code = p_code and p.expires_at > now()
    and app.firebase_ok() and app.is_approved()
$$;

create or replace function public.device_pair(p_code text, p_shop text) returns public.devices
language plpgsql security definer set search_path = '' as $$
declare p public.device_pairing; d public.devices;
begin
  if not app.firebase_ok() or not app.can_see(p_shop) then
    raise exception 'not allowed' using errcode = '42501';
  end if;
  select * into p from public.device_pairing where code = p_code and expires_at > now() for update;
  if not found then
    raise exception 'code expired or unknown' using errcode = 'P0002';
  end if;
  insert into public.devices (uid, shop_id, name, code, approved_by)
  values (p.uid, p_shop, p.pc_name, p.code, app.uid())
  returning * into d;
  delete from public.device_pairing where code = p_code;
  insert into public.admin_log (by_uid, action, target, shop_id) values (app.uid(), 'devicePair', p.uid, p_shop);
  return d;
end $$;
