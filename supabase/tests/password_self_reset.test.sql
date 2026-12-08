-- Скидання пароля самим співробітником: запит із секретом → адмін дозволяє → телефон із секретом ставить пароль.
begin;
create extension if not exists pgtap with schema extensions;
set search_path = public, extensions;
select plan(15);

delete from app.device_required;
insert into public.shops (id, region, address) values ('t-ps', 'Київ', 'вул. Тестова, 9');
insert into public.users (uid, name, approved, admin, shop_id, phone) values
  ('t-ps-adm', 'Адмін', true, true, 't-ps', '+380631110000'),
  ('t-ps-emp', 'Співробітник', true, false, 't-ps', '+380631110001');

create function pg_temp.as_admin() returns void language plpgsql as $$
begin
  perform set_config('request.jwt.claims', '{"sub":"t-ps-adm","iss":"https://securetoken.google.com/chudoostriv","aud":"chudoostriv","role":"authenticated"}', true);
  perform set_config('role', 'authenticated', true);
end $$;
create function pg_temp.as_anon() returns void language plpgsql as $$
begin
  perform set_config('request.jwt.claims', '{"role":"anon"}', true);
  perform set_config('role', 'anon', true);
end $$;

select pg_temp.as_anon();
select is(request_password_reset('+380631110001', 't-ps', 'short'), 'bad_claim', 'короткий секрет не приймається');
select is(request_password_reset('+380631110001', 't-ps', repeat('a', 40)), 'ok', 'анонім надсилає запит із секретом');
select is(password_request_state(repeat('a', 40)), 'new', 'за секретом видно стан: новий');
select is(password_request_state(repeat('b', 40)), null, 'чужий секрет — нічого');
select throws_ok($$select password_claim_target(repeat('a', 40))$$, '42501', null, 'анонім не викликає службову функцію');

reset role;
select is((select self_service from password_requests where phone = '+380631110001'), true, 'адмін бачить, що запит із телефона з секретом');
select is(password_claim_target(repeat('a', 40)), null, 'без дозволу адміна пароль не поставити');

select pg_temp.as_admin();
select lives_ok(format('select password_reset_allow(%L)', (select id from password_requests where phone = '+380631110001')), 'адмін дозволяє');
reset role;
select is((select status from password_requests where phone = '+380631110001'), 'allowed', 'запит дозволено');
select is(password_request_state(repeat('a', 40)), 'allowed', 'телефон бачить дозвіл');
select is(password_claim_target(repeat('a', 40)), 't-ps-emp', 'службова функція знаходить співробітника');

update public.users set must_change_password = true where uid = 't-ps-emp';
select lives_ok($$select password_claim_finish(repeat('a', 40))$$, 'пароль поставлено — запит закривається');
select is(password_request_state(repeat('a', 40)), 'done', 'секрет одноразовий');
select is((select must_change_password from public.users where uid = 't-ps-emp'), false, 'тимчасового пароля немає — і позначки теж');

-- Запит старої версії (без секрету) — лише тимчасовий пароль.
insert into public.password_requests (phone, shop_id) values ('+380631110001', 't-ps');
select pg_temp.as_admin();
select throws_ok(format('select password_reset_allow(%L)', (select id from password_requests where phone = '+380631110001' and status = 'new')),
  'P0003', null, 'без секрету дозволити не можна');

select * from finish();
rollback;
