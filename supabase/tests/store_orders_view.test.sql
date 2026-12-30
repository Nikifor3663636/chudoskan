-- Замовлення з 1С: приймання, оновлення, закриття; магазин бачить лише свої.
begin;
create extension if not exists pgtap with schema extensions;
set search_path = public, extensions;
select plan(43);

delete from app.device_required;
insert into public.shops (id, region, address, code1c) values
  ('t-so', 'Київ', 'вул. Тестова, 1', '9901'), ('t-so2', 'Київ', 'вул. Тестова, 2', '9902'),
  ('t-so3', 'Київ', 'вул. Тестова, 3', '9903'), ('t-so4', 'Київ', 'вул. Тестова, 4', '9903');
insert into public.stores (code, name, shop_id) values ('9901', 'ЧО 9901 Київ', 't-so');
insert into public.users (uid, name, approved, shop_id) values
  ('t-so-a', 'Оля', true, 't-so'), ('t-so-c', 'Інший магазин', true, 't-so2'), ('t-so-n', 'Не підтверджений', false, 't-so');
insert into public.stock (barcode, name, code, article, q) values
  ('t-5702018067512', 'Конструктор', 'BOCT01', '42233', '{"9901": 7}'), ('t-200', 'Гра', 'BOCT02', '200317', '{"9902": 5}');

create function pg_temp.be(p text) returns void language plpgsql as $$
begin
  perform set_config('request.jwt.claims', format('{"sub":"%s","iss":"https://securetoken.google.com/chudoostriv","aud":"chudoostriv","role":"authenticated"}', p), true);
  perform set_config('role', 'authenticated', true);
end $$;
create function pg_temp.msg(n int, min int, store text default '9901', qty numeric default 2) returns jsonb language sql as $$
  select jsonb_build_object('event_type', 'order.upsert', 'sent_at', now() - interval '1 hour' + min * interval '1 minute',
    'order', jsonb_build_object('uid', '00000000-0000-4000-8000-00000000000' || n, 'number', '10000' || n, 'store_code', store,
                                'created_at', now(), 'paid', true, 'total', 763.5, 'comment', null),
    'items', jsonb_build_array(
      jsonb_build_object('product_code', 'BOCT01', 'name', 'Конструктор', 'quantity', qty),
      jsonb_build_object('product_code', 'BOCT02', 'barcode', '4820', 'name', 'Гра', 'quantity', 1)))
$$;
create function pg_temp.closed(n int, min int) returns jsonb language sql as $$
  select (pg_temp.msg(n, min) - 'items') || '{"event_type":"order.closed"}'
$$;

select pg_temp.be('t-so-a');
select is(my_store_orders(), null, 'замовлень ще не було — null (демо)');
reset role;

select is(store_order_receive(pg_temp.msg(1, 1)), 'created', 'нове');
select is(store_order_receive(pg_temp.msg(1, 1)), 'updated', 'повтор не створює дубля');
select is(store_order_receive(pg_temp.msg(1, 5, '9901', 9)), 'updated', 'змінене');
select is(store_order_receive(pg_temp.msg(1, 2)), 'stale', 'стара версія не перезаписує нову');
select is((select count(*)::int from store_orders), 1, 'одне замовлення');
select throws_ok($$select store_order_receive(pg_temp.msg(5, 1, '9999'))$$, 'P0002', null, 'невідомий магазин');
select throws_ok($$select store_order_receive(pg_temp.msg(5, 1, '9903'))$$, 'P0002', null, 'код у двох магазинів — не вгадуємо');
select throws_ok($$select store_order_receive(pg_temp.msg(5, 1, '9901', 1.5))$$, '22023',
  'items[0]: product_code, name and whole quantity from 1 are required', 'кількість не ціла — видно, який рядок');
select throws_ok($$select store_order_receive(pg_temp.msg(5, 1, '9901', 0))$$, '22023', null, 'кількість 0');
select throws_ok($$select store_order_receive(pg_temp.msg(5, 1) - 'items')$$, '22023', null, 'без товарів');
select throws_ok($$select store_order_receive(pg_temp.msg(5, 1) - 'sent_at')$$, '22023', null, 'без часу');
select throws_ok($$select store_order_receive(pg_temp.msg(5, 200))$$, '22023', null, 'час із майбутнього');
select throws_ok($$select store_order_receive('{}')$$, '22023', null, 'порожнє');
select throws_ok($$select store_order_receive(jsonb_set(pg_temp.msg(5, 1), '{order,uid}', '"abc"'))$$, '22P02', null, 'uid не UUID');

select pg_temp.be('t-so-a');
select is(jsonb_array_length(my_store_orders()), 1, 'магазин бачить замовлення');
select is(my_store_orders() #>> '{0,lines,0,barcode}', 't-5702018067512', 'штрихкод — із залишків за кодом');
select is(my_store_orders() #>> '{0,lines,0,article}', '42233', 'артикул — теж');
select is(my_store_orders() #>> '{0,lines,1,barcode}', '4820', 'штрихкод з 1С важливіший');
select is(my_store_orders() #>> '{0,lines,0,in_stock}', '8', 'без права на кількість — лише «менше, ніж треба», не справжні 7');
select is(my_store_orders() #>> '{0,lines,1,in_stock}', '0', 'у цьому магазині немає');
select is(my_store_orders() #>> '{0,total_kop}', '76350', 'сума в копійках');
select is(my_store_orders() #>> '{0,store}', 'ЧО 9901 Київ', 'назва складу — для картки');
select is(my_store_orders() #>> '{0,address}', 'вул. Тестова, 1', 'адреса магазину');
select throws_ok($$select store_order_receive('{}')$$, '42501', null, 'співробітник не надсилає замовлень');
select throws_ok($$select * from store_orders$$, '42501', null, 'таблиця закрита');
select pg_temp.be('t-so-c');
select is(my_store_orders(), null, 'чужий магазин не бачить');
select pg_temp.be('t-so-n');
select throws_ok($$select my_store_orders()$$, '42501', null, 'не підтверджений не бачить');
reset role;

select is(store_order_receive(pg_temp.closed(7, 1)), 'unknown', 'закриття невідомого — не помилка');
select is(store_order_receive(pg_temp.closed(1, 6)), 'closed', 'закрито');
select pg_temp.be('t-so-a');
select is(my_store_orders(), '[]'::jsonb, 'закрите зникає; порожньо, але вже не демо');
select is(my_store_orders_history() #>> '{0,number}', '100001', 'закрите — в історії');
select matches(my_store_orders_history() #>> '{0,closed}', '^[0-9]{2}:[0-9]{2}$', 'видно, коли закрито');
select is(my_store_orders_history() #>> '{0,lines,0,article}', '42233', 'товари — теж');
select pg_temp.be('t-so-c');
select is(my_store_orders_history(), '[]'::jsonb, 'чужої історії не видно');
select pg_temp.be('t-so-n');
select throws_ok($$select my_store_orders_history()$$, '42501', null, 'не підтверджений історії не бачить');
reset role;
select store_order_receive(pg_temp.msg(2, 1));
update store_orders set received_at = now() - interval '4 days' where number = '100002';
select pg_temp.be('t-so-a');
select is(my_store_orders(), '[]'::jsonb, 'через 3 дні зникає саме');
select is(jsonb_array_length(my_store_orders_history()), 2, 'зникле без закриття — теж в історії');
select is((select x -> 'closed' from jsonb_array_elements(my_store_orders_history()) x where x ->> 'number' = '100002'), 'null'::jsonb, 'і видно, що його не закрито');

reset role;
update store_orders set hidden = true where number = '100002';
select pg_temp.be('t-so-a');
select is((select count(*) from jsonb_array_elements(my_store_orders_history()) x where x ->> 'number' = '100002'), 0::bigint, 'приховане — не в історії');
reset role;
select store_order_receive(pg_temp.msg(2, 2));
select ok((select hidden from store_orders where number = '100002'), 'повторна відправка не показує приховане');
select pg_temp.be('t-so-a');
select is(my_store_orders(), '[]'::jsonb, 'приховане — не в списку магазину');
reset role;
update store_orders set hidden = true;
select pg_temp.be('t-so-a');
select is(my_store_orders(), null, 'лише приховані — як без замовлень');
reset role;

select * from finish();
rollback;
