-- М'який режим прив'язки телефону.
-- Поки прив'язка для облікового запису не обов'язкова (app.device_policy.enforce_all вимкнено
-- і користувача немає в пілотному списку), застосунок пускає співробітника як раніше,
-- а новий телефон з'являється в «Доступ пристроїв» і чекає підтвердження.
-- Шлюз питає це перед відповіддю «pending»; самі права доступу до даних не змінюються.

create function app.android_device_required(p_uid text) returns boolean
language sql stable security definer set search_path = '' as $$
  select app.device_required_for(p_uid)
$$;

revoke all on function app.android_device_required(text) from public, anon, authenticated, service_role;
grant execute on function app.android_device_required(text) to chudoscan_device_gateway;
