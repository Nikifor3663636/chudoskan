-- Прив'язка iPhone (веб-версія в Safari) ключем входу — passkey, WebAuthn ES256.
--
-- Новий вид прив'язки purpose = 4 поряд з Android (1). Шлях той самий:
-- заявка → підтвердження адміном мережі в «Доступ пристроїв» → разовий код → сесія пристрою.
-- Шлюз (security/) перевіряє реєстрацію й підпис ключа: сайт, Face ID / Touch ID, разовий код.
-- Apple не підтверджує апаратне походження ключа (атестація «none»), тому довіра — лише після
-- рішення адміна. Ключ синхронізується через iCloud і може бути на iPad/Mac того ж Apple ID —
-- але не на чужому телефоні.

alter table app.device_bindings drop constraint device_bindings_purpose_check;
alter table app.device_bindings add constraint device_bindings_purpose_check check (purpose between 1 and 4);
alter table app.device_enrollments drop constraint device_enrollments_purpose_check;
alter table app.device_enrollments add constraint device_enrollments_purpose_check check (purpose between 1 and 4);

-- Ідентифікатор ключа: браузер просить саме його під час входу (allowCredentials).
alter table app.device_enrollments
  add column credential_id bytea check (credential_id is null or octet_length(credential_id) between 1 and 1023);

-- Разові коди для реєстрації ключа (вхід використовує спільні app.device_challenges).
create table app.passkey_enrollment_challenges (
  uid text not null references public.users(uid) on delete cascade,
  nonce bytea primary key check (octet_length(nonce) = 32),
  expires_at timestamptz not null
);
create index passkey_enrollment_challenges_user on app.passkey_enrollment_challenges(uid, expires_at);
revoke all on app.passkey_enrollment_challenges from public, anon, authenticated, service_role, chudoscan_device_gateway;

-- Стан для шлюзу: 'unavailable' | 'approved' (є прив'язка) | 'pending' | 'enroll'.
-- credential_id — лише для 'approved'.
create function app.passkey_status(p_uid text, out status text, out credential_id bytea)
language sql stable security definer set search_path = '' as $$
  select case
    when not exists (select 1 from public.users where uid = p_uid and approved) then 'unavailable'
    when b.uid is not null then 'approved'
    when exists (select 1 from app.device_enrollments where uid = p_uid and purpose = 4 and status = 'pending') then 'pending'
    else 'enroll'
  end,
  case when b.uid is not null then e.credential_id end
  from (select 1) one
  left join app.device_bindings b on b.uid = p_uid and b.purpose = 4
  left join app.device_enrollments e on e.uid = b.uid and e.purpose = 4 and e.public_key = b.public_key
$$;

create function app.issue_passkey_enrollment(p_uid text, p_nonce bytea)
returns boolean language plpgsql security definer set search_path = '' as $$
begin
  perform 1 from public.users where uid = p_uid and approved for update;
  if not found then return false; end if;
  delete from app.passkey_enrollment_challenges where uid = p_uid and expires_at <= clock_timestamp();
  if (select count(*) from app.passkey_enrollment_challenges where uid = p_uid) >= 4 then
    return false;
  end if;
  insert into app.passkey_enrollment_challenges(uid, nonce, expires_at)
  values (p_uid, p_nonce, clock_timestamp() + interval '5 minutes');
  return true;
end
$$;

-- Код гаситься до перевірки підпису: повтор того самого коду неможливий навіть за помилки.
create function app.consume_passkey_enrollment(p_uid text, p_nonce bytea)
returns boolean language plpgsql security definer set search_path = '' as $$
begin
  perform 1 from public.users where uid = p_uid and approved for update;
  if not found then return false; end if;
  delete from app.passkey_enrollment_challenges
    where uid = p_uid and nonce = p_nonce and expires_at > clock_timestamp();
  return found;
end
$$;

-- Шлюз перевірив реєстрацію ключа: заявка як для Android, плюс ідентифікатор ключа.
create function app.request_passkey_enrollment(p_uid text, p_key bytea, p_credential bytea, p_ip inet)
returns text language plpgsql security definer set search_path = '' as $$
declare decision text;
begin
  if p_credential is null or octet_length(p_credential) not between 1 and 1023 then return 'unavailable'; end if;
  decision := app.request_device_enrollment(p_uid, 4, p_key, p_ip);
  update app.device_enrollments set credential_id = p_credential
    where uid = p_uid and purpose = 4 and public_key = p_key and status = 'pending';
  return decision;
end
$$;

revoke all on function app.passkey_status(text), app.issue_passkey_enrollment(text, bytea),
  app.consume_passkey_enrollment(text, bytea), app.request_passkey_enrollment(text, bytea, bytea, inet)
  from public, anon, authenticated, service_role;
grant execute on function app.passkey_status(text), app.issue_passkey_enrollment(text, bytea),
  app.consume_passkey_enrollment(text, bytea), app.request_passkey_enrollment(text, bytea, bytea, inet)
  to chudoscan_device_gateway;

-- Обов'язкова прив'язка: сесія Android або ключа входу iPhone того самого облікового запису.
create or replace function app.firebase_ok() returns boolean
language plpgsql stable security definer set search_path = '' as $$
declare
  subject text := app.uid();
  session uuid;
begin
  if not app.firebase_identity_ok() then return false; end if;
  if not app.device_required_for(subject) then return true; end if;
  session := app.device_session_header();
  if session is null then return false; end if;
  return app.device_session_valid(subject, 1, session) or app.device_session_valid(subject, 4, session);
end
$$;
