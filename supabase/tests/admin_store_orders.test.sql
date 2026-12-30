-- Замовлення з 1С в адмінці: бачить лише адмін мережі; відкриті й закриті, від нових до старих.
begin;
create extension if not exists pgtap with schema extensions;
set search_path = public, extensions;
select plan(22);

delete from app.device_required;
delete from public.store_orders;
insert into public.shops (id, region, address, code1c) values
  ('t-ao', 'Одеса', 'вул. Тестова, 1', '9911'), ('t-ao2', 'Київ', 'вул. Тестова, 2', '9912');
insert into public.stores (code, name, shop_id) values ('9911', 'ЧО 9911 Одеса', 't-ao');
insert into public.users (uid, name, approved, admin, super_admin, stock_admin, shop_id, job_title) values
  ('t-ao-sup', 'Мережа', true, false, true, false, 't-ao', ''),
  ('t-ao-off', 'Не підтверджений', false, false, true, false, 't-ao', ''),
  ('t-ao-adm', 'Адмін магазину', true, true, false, false, 't-ao', ''),
  ('t-ao-stk', 'Залишки', true, false, false, true, 't-ao', ''),
  ('t-ao-man', 'Керуючий', true, false, false, false, 't-ao', 'manager'),
  ('t-ao-sel', 'Продавець', true, false, false, false, 't-ao', 'seller');
insert into public.store_orders (uid, number, store_code, shop_id, paid, total_kop, comment, lines, created_at, sent_at, received_at, closed_at) values
  ('00000000-0000-4000-8000-0000000000a1', '100', '9911', 't-ao', true, 5000, '', '[{"code":"B1","barcode":"","article":"A1","name":"Гра","qty":2}]',
   now() - interval '5 days', now() - interval '5 days', now() - interval '5 days', null),
  ('00000000-0000-4000-8000-0000000000a2', '100', '9912', 't-ao2', null, null, 'тест', '[{"code":"B2","barcode":"4820","article":"","name":"Лялька","qty":1}]',
   now() - interval '2 hours', now() - interval '2 hours', now() - interval '2 hours', now() - interval '1 hour'),
  ('00000000-0000-4000-8000-0000000000a3', 'ABC-3', '9911', 't-ao', false, 100, '', '[{"code":"B3","barcode":"","article":"","name":"М''яч","qty":3}]',
   now() - interval '1 hour', now() - interval '1 hour', now() - interval '1 hour', null);

create function pg_temp.be(p text, proj text default 'chudoostriv') returns void language plpgsql as $$
begin
  perform set_config('request.jwt.claims', format('{"sub":"%s","iss":"https://securetoken.google.com/%s","aud":"%s","role":"authenticated"}', p, proj, proj), true);
  perform set_config('role', 'authenticated', true);
end $$;

select ok(not has_function_privilege('anon', 'public.admin_store_orders(text, text, text, integer, integer)', 'execute'), 'анонім — ні');

select pg_temp.be('t-ao-sel');
select throws_ok($$select admin_store_orders()$$, '42501', null, 'продавець не бачить');
select pg_temp.be('t-ao-man');
select throws_ok($$select admin_store_orders()$$, '42501', null, 'керуючий не бачить');
select pg_temp.be('t-ao-adm');
select throws_ok($$select admin_store_orders()$$, '42501', null, 'адмін магазину не бачить');
select pg_temp.be('t-ao-stk');
select throws_ok($$select admin_store_orders()$$, '42501', null, 'адмін залишків не бачить');
select pg_temp.be('t-ao-off');
select throws_ok($$select admin_store_orders()$$, '42501', null, 'не підтверджений адмін мережі не бачить');
select pg_temp.be('t-ao-sup', 'other');
select throws_ok($$select admin_store_orders()$$, '42501', null, 'чужий токен — ні');

select pg_temp.be('t-ao-sup');
select is(admin_store_orders() ->> 'total', '3', 'усі замовлення: і закриті, і старші за 3 дні');
select is((select string_agg(right(o ->> 'uid', 2), ',') from jsonb_array_elements(admin_store_orders() -> 'orders') o), 'a3,a2,a1', 'від нових до старих');
select is(admin_store_orders() #>> '{orders,0,store}', 'ЧО 9911 Одеса', 'назва магазину');
select is(admin_store_orders() #>> '{orders,1,address}', 'вул. Тестова, 2', 'адреса, коли складу немає в довіднику');
select ok(admin_store_orders() #>> '{orders,1,closed_at}' is not null, 'час закриття');
select is(admin_store_orders() #> '{orders,2,lines}', '[{"code":"B1","barcode":"","article":"A1","name":"Гра","qty":2}]'::jsonb, 'товари без залишків');
select is(jsonb_array_length(admin_store_orders('t-ao') -> 'shops'), 2, 'список магазинів для фільтра — повний');
select is(admin_store_orders('t-ao') ->> 'total', '2', 'фільтр за магазином');
select is(admin_store_orders(null, 'closed') #>> '{orders,0,uid}', '00000000-0000-4000-8000-0000000000a2', 'лише закриті');
select is(admin_store_orders('t-ao', 'open') ->> 'total', '2', 'магазин і лише відкриті');
select is(admin_store_orders(null, null, 'abc') ->> 'total', '1', 'пошук за номером');
select is(admin_store_orders(null, null, null, 1, 1) #>> '{orders,0,uid}', '00000000-0000-4000-8000-0000000000a2', 'сторінки');

reset role;
update public.store_orders set hidden = true where number = 'ABC-3';
select pg_temp.be('t-ao-sup');
select is(admin_store_orders() ->> 'total', '2', 'приховане не рахується');
select is(admin_store_orders(null, null, 'abc') -> 'orders', '[]'::jsonb, 'приховане не знаходиться пошуком');
reset role;
update public.store_orders set hidden = true where shop_id = 't-ao2';
select pg_temp.be('t-ao-sup');
select is(jsonb_array_length(admin_store_orders() -> 'shops'), 1, 'магазину лише з прихованими немає у фільтрі');
reset role;

select * from finish();
rollback;
