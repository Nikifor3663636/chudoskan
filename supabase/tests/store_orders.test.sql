-- Замовлення: 1С надсилає → один продавець бере в роботу → збирає → статус у чергу для 1С.
begin;
create extension if not exists pgtap with schema extensions;
set search_path = public, extensions;
select plan(34);

delete from app.device_required;
insert into public.shops (id, region, address, code1c) values
  ('t-or', 'Київ', 'вул. Тестова, 1', '9901'), ('t-or2', 'Київ', 'вул. Тестова, 2', '9902'),
  ('t-or3', 'Київ', 'вул. Тестова, 3', '9903'), ('t-or4', 'Київ', 'вул. Тестова, 4', '9903');
insert into public.users (uid, name, approved, admin, shop_id) values
  ('t-or-a', 'Оля', true, false, 't-or'), ('t-or-b', 'Іван', true, false, 't-or'),
  ('t-or-adm', 'Керуюча', true, true, 't-or'), ('t-or-c', 'Чужий', true, false, 't-or2'),
  ('t-or-n', 'Не підтверджений', false, false, 't-or');

create function pg_temp.be(p text) returns void language plpgsql as $$
begin
  perform set_config('request.jwt.claims', format('{"sub":"%s","iss":"https://securetoken.google.com/chudoostriv","aud":"chudoostriv","role":"authenticated"}', p), true);
  perform set_config('role', 'authenticated', true);
end $$;
create function pg_temp.o(n int) returns uuid language sql immutable as $$ select ('00000000-0000-4000-8000-00000000000' || n)::uuid $$;
create function pg_temp.msg(n int, v int, store text default '9901', qty int default 2) returns jsonb language sql as $$
  select jsonb_build_object('uid', pg_temp.o(n), 'number', '10000' || n, 'version', v, 'store_code', store, 'paid', true, 'total', 763.5,
    'items', jsonb_build_array(
      jsonb_build_object('uid', pg_temp.o(8), 'code', 'BOC354839', 'barcodes', '["5702018067512"]'::jsonb, 'name', 'Конструктор', 'quantity', qty, 'price', 182),
      jsonb_build_object('uid', pg_temp.o(9), 'code', 'BOC348646', 'barcodes', null, 'name', 'Гра', 'quantity', 1, 'price', 399.5)))
$$;

-- Приймання
select is(orders_import(pg_temp.msg(1, 1)), 'created', 'нове замовлення');
select is(orders_import(pg_temp.msg(1, 1)), 'duplicate', 'повтор не створює дубля');
select is(orders_import(pg_temp.msg(1, 2, '9901', 3)), 'updated', 'змінене до збирання оновлюється');
select results_eq($$select qty, price_kop from order_lines where order_uid = pg_temp.o(1) order by pos$$,
                  $$values (3, 18200::bigint), (1, 39950::bigint)$$, 'рядки замінено, ціни в копійках');
select throws_ok($$select orders_import(pg_temp.msg(5, 1, '9999'))$$, 'P0002', null, 'невідомий магазин');
select throws_ok($$select orders_import(pg_temp.msg(5, 1, '9903'))$$, 'P0002', null, 'код у двох магазинів — не вгадуємо');
select is(orders_import(pg_temp.msg(2, 1)), 'created', 'друге замовлення');
select is(orders_import(pg_temp.msg(3, 1)), 'created', 'третє замовлення');
select is(orders_import(pg_temp.msg(3, 2) || '{"action":"cancel"}'), 'cancelled', 'скасування до збирання');

-- Доступ
select pg_temp.be('t-or-c');
select is(my_orders(), '[]'::jsonb, 'чужий магазин замовлень не бачить');
select is(order_take(pg_temp.o(1)), false, 'і взяти не може');
select throws_ok($$select orders_import('{}')$$, '42501', null, 'співробітник не викликає приймання');
select throws_ok($$select * from orders$$, '42501', null, 'таблиця закрита');
select throws_ok($$select * from order_events_pending()$$, '42501', null, 'черга для 1С закрита');
select pg_temp.be('t-or-n');
select throws_ok($$select my_orders()$$, '42501', null, 'не підтверджений не бачить');

-- Лише один збирає
select pg_temp.be('t-or-a');
select is(jsonb_array_length(my_orders()), 2, 'свій магазин бачить два, скасованого немає');
select is(order_take(pg_temp.o(1)), true, 'Оля взяла');
select is(order_take(pg_temp.o(1)), true, 'повторне натискання не заважає');
select pg_temp.be('t-or-b');
select is(order_take(pg_temp.o(1)), false, 'Іван те саме взяти не може');
select throws_ok($$select order_pick(pg_temp.o(1), pg_temp.o(8), 1)$$, '42501', null, 'і збирати чуже не може');
select is((select e ->> 'picker_name' from jsonb_array_elements(my_orders()) e where e ->> 'number' = '100001'), 'Оля', 'видно, хто збирає');
reset role;
select throws_ok($$select orders_import(pg_temp.msg(1, 3))$$, 'P0001', null, 'у роботі — зміни з 1С не приймаємо');

-- Частково
select pg_temp.be('t-or-a');
select throws_ok($$select order_finish(pg_temp.o(1), 'completed')$$, '22023', null, 'не зібране не завершити як зібране');
select throws_ok($$select order_finish(pg_temp.o(1), 'partial')$$, '22023', null, 'нічого не зібрано — не частково');
select throws_ok($$select order_pick(pg_temp.o(1), pg_temp.o(8), 4)$$, '23514', null, 'більше, ніж замовлено, не можна');
select order_pick(pg_temp.o(1), pg_temp.o(8), 1);
select order_pick(pg_temp.o(1), pg_temp.o(9), 1);
select throws_ok($$select order_finish(pg_temp.o(1), 'partial')$$, '22023', null, 'без причини по товару не можна');
select lives_ok($$select order_finish(pg_temp.o(1), 'partial', p_lines => jsonb_build_object(pg_temp.o(8)::text, '{"reason_code":"out_of_stock"}'::jsonb))$$, 'частково з причиною');

-- Відмова; керівник забирає розпочате
select order_take(pg_temp.o(2));
select throws_ok($$select order_finish(pg_temp.o(2), 'rejected')$$, '22023', null, 'відмова без причини');
select pg_temp.be('t-or-adm');
select is(order_take(pg_temp.o(2)), true, 'керівник забирає розпочате');
select lives_ok($$select order_finish(pg_temp.o(2), 'rejected', 'other', 'Немає коробки')$$, 'відмова з причиною');

-- Черга для 1С
reset role;
select results_eq($$select payload #>> '{order,number}', payload #>> '{status,code}' from order_events_pending()$$,
  $$values ('100001', 'in_progress'), ('100001', 'partial'), ('100002', 'in_progress'), ('100002', 'rejected')$$, 'усі статуси по порядку, без дублів');
select is((select (payload #>> '{items,0,reason_code}') || (payload #>> '{items,0,quantity_picked}') from order_events_pending() offset 1 limit 1),
  'out_of_stock1', 'видно, чого не зібрали і чому');
select is(order_events_done(array(select event_id from order_events_pending(1))), 1, 'підтверджене');
select is((select count(*)::int from order_events_pending()), 3, 'більше не відправляється');

select * from finish();
rollback;
