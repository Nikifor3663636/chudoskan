-- Скидання пароля без тимчасового пароля: адмін натискає «Скинути пароль»,
-- а співробітник сам придумує новий на тому самому телефоні, з якого надіслав запит.
--
-- Телефон надсилає разом із запитом випадковий секрет (claim, 32–128 символів) і тримає його в себе;
-- у базі лише sha256. Адмін дозволяє (status = 'allowed'); телефон із секретом бачить дозвіл
-- і через функцію reset-password (service role) ставить свій пароль — запит закривається (done).
-- Хто лише знає номер, пароль не змінить: без секрету дозвіл марний. Дозвіл діє 24 години.
-- Запити старих версій (без секрету) — як раніше: тимчасовий пароль від адміна.

alter table public.password_requests
  add column claim_hash text check (claim_hash ~ '^[0-9a-f]{64}$'),
  add column self_service boolean generated always as (claim_hash is not null) stored;
alter table public.password_requests drop constraint password_requests_status_check;
alter table public.password_requests add constraint password_requests_status_check
  check (status in ('new', 'allowed', 'done', 'rejected'));
create unique index password_requests_claim on public.password_requests (claim_hash) where claim_hash is not null;

-- Хеш адмінам видно, як і решту рядка: із sha256 випадкового секрету в 32+ символи секрет не відновити.

create function app.claim_hash(p_claim text) returns text
language sql immutable set search_path = '' as $$
  select encode(sha256(convert_to(p_claim, 'UTF8')), 'hex')
$$;

-- ---------- Запит із секретом (без входу) ----------

create function public.request_password_reset(p_phone text, p_shop text, p_claim text) returns text
language plpgsql volatile security definer set search_path = '' as $$
declare v_result text;
begin
  if p_claim is null or length(p_claim) not between 32 and 128 or p_claim !~ '^[A-Za-z0-9_-]+$' then return 'bad_claim'; end if;
  v_result := public.request_password_reset(p_phone, p_shop);
  if v_result = 'ok' then
    update public.password_requests set claim_hash = app.claim_hash(p_claim)
     where id = (select r.id from public.password_requests r
                  where r.phone = p_phone and r.shop_id = p_shop and r.status = 'new' and r.claim_hash is null
                  order by r.created_at desc limit 1);
  end if;
  return v_result;
end
$$;
revoke all on function public.request_password_reset(text, text, text) from public;
grant execute on function public.request_password_reset(text, text, text) to anon, authenticated;

-- Стан свого запиту за секретом: new / allowed / done / rejected / expired; невідомий секрет — null.
create function public.password_request_state(p_claim text) returns text
language sql stable security definer set search_path = '' as $$
  select case when r.status = 'allowed' and r.done_at < now() - interval '24 hours' then 'expired' else r.status end
  from public.password_requests r
  where p_claim is not null and length(p_claim) between 32 and 128 and r.claim_hash = app.claim_hash(p_claim)
$$;
revoke all on function public.password_request_state(text) from public;
grant execute on function public.password_request_state(text) to anon, authenticated;

-- ---------- Адмін дозволяє ----------

create function public.password_reset_allow(p_id uuid) returns void
language plpgsql volatile security definer set search_path = '' as $$
declare v_target text := public.password_reset_target(p_id);  -- права адміна, запит відкритий, співробітник є
begin
  if not exists (select 1 from public.password_requests r where r.id = p_id and r.claim_hash is not null) then
    raise exception 'request has no claim' using errcode = 'P0003';
  end if;
  update public.password_requests set status = 'allowed', done_by = app.uid(), done_at = now() where id = p_id;
  insert into public.admin_log (by_uid, action, target, shop_id)
    select app.uid(), 'passwordResetAllow', v_target, r.shop_id from public.password_requests r where r.id = p_id;
end
$$;
revoke all on function public.password_reset_allow(uuid) from public, anon;
grant execute on function public.password_reset_allow(uuid) to authenticated;

-- ---------- Співробітник ставить пароль (лише функція reset-password із service role) ----------

-- Дозволений і не прострочений запит за секретом → uid співробітника; нічого не змінює. Немає — null.
create function public.password_claim_target(p_claim text) returns text
language sql stable security definer set search_path = '' as $$
  select u.uid
  from public.password_requests r
  join public.users u on u.phone = r.phone and u.shop_id = r.shop_id and not u.super_admin
  where p_claim is not null and r.claim_hash = app.claim_hash(p_claim)
    and r.status = 'allowed' and r.done_at > now() - interval '24 hours'
  order by u.updated_at desc limit 1
$$;
revoke all on function public.password_claim_target(text) from public, anon, authenticated;
grant execute on function public.password_claim_target(text) to service_role;

-- Пароль поставлено: запит закрито (секрет більше не діє), позначку тимчасового пароля знято, запис у журнал.
create function public.password_claim_finish(p_claim text) returns void
language plpgsql volatile security definer set search_path = '' as $$
declare
  v_uid text := public.password_claim_target(p_claim);
  v_shop text;
begin
  if v_uid is null then return; end if;
  update public.password_requests set status = 'done', done_at = now()
   where claim_hash = app.claim_hash(p_claim) and status = 'allowed'
   returning shop_id into v_shop;
  update public.users set must_change_password = false where uid = v_uid;
  insert into public.admin_log (by_uid, action, target, shop_id) values (v_uid, 'passwordSelfSet', v_uid, v_shop);
end
$$;
revoke all on function public.password_claim_finish(text) from public, anon, authenticated;
grant execute on function public.password_claim_finish(text) to service_role;
