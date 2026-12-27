-- «Переслати кошик» конкретній людині: лише учасник перевірки, лише колезі свого магазину.
begin;
create extension if not exists pgtap with schema extensions;
set search_path = public, extensions;
select plan(24);

delete from app.device_required;
insert into public.users (uid, name, approved, blocked, shop_id, job_title) values
  ('t-cp-me', 'Продавець П', true, false, 't-cp', 'seller'), ('t-cp-other', 'Андрій Т', true, false, 't-cp', 'seller'),
  ('t-cp-cash', 'Яна Т', true, false, 't-cp', 'cashier'), ('t-cp-new', 'Непідтверджений', false, false, 't-cp', 'seller'),
  ('t-cp-off', 'Заблокований', false, true, 't-cp', 'seller'), ('t-cp-far', 'Чужий', true, false, 't-cp2', 'seller');
insert into app.cart_pick_pilot values ('t-cp-me');

create function pg_temp.be(p text) returns void language plpgsql as $$
begin
  perform set_config('request.jwt.claims', format('{"sub":"%s","iss":"https://securetoken.google.com/chudoostriv","aud":"chudoostriv","role":"authenticated"}', p), true);
  perform set_config('role', 'authenticated', true);
end $$;
create function pg_temp.send(p text) returns void language sql as $$
  select public.send_cart_to(p, '[{"barcode":"4820","name":"LEGO","qty":2,"priceKop":258900}]', 517800)
$$;

select pg_temp.be('t-cp-me');
select is(cart_pick() ->> 'send', 'true', 'учасник обирає людину');
select is((select string_agg(p ->> 'uid', ',') from jsonb_array_elements(cart_pick() -> 'people') p), 't-cp-cash,t-cp-other',
  'касир перший; без себе, непідтверджених, заблокованих і чужих');
select is(cart_pick() #> '{people,0}', '{"uid":"t-cp-cash","name":"Яна Т","job":"cashier"}'::jsonb, 'лише ім''я й посада');
select lives_ok($$select pg_temp.send('t-cp-other')$$, 'надіслано продавцю');
select throws_ok($$select pg_temp.send('t-cp-far')$$, '42501', null, 'чужому магазину — ні');
select throws_ok($$select pg_temp.send('t-cp-new')$$, '42501', null, 'непідтвердженому — ні');
select throws_ok($$select pg_temp.send('t-cp-off')$$, '42501', null, 'заблокованому — ні');
select throws_ok($$select pg_temp.send('t-cp-me')$$, '42501', null, 'собі — ні');
select throws_ok($$select pg_temp.send(null)$$, '42501', null, 'нікому — ні');
select throws_ok($$select send_cart_to('t-cp-other', '[]', 0)$$, '22023', null, 'порожній кошик — ні');
select throws_ok($$select send_cart_to('t-cp-other', '[{}]', -1)$$, '22023', null, 'від''ємна сума — ні');
select is((select count(*)::int from my_cart_handoffs()), 0, 'відправник свого кошика не бачить');

select pg_temp.be('t-cp-cash');
select is((select count(*)::int from my_cart_handoffs()), 0, 'касир не бачить кошика, надісланого іншому');
reset role;
create temp table sent_ids as select array_agg(id) as ids from cart_handoffs where shop_id = 't-cp';
grant select on sent_ids to authenticated;
select pg_temp.be('t-cp-cash');
select read_cart_handoffs((select ids from sent_ids));
reset role;
select is((select count(*)::int from cart_handoff_reads where uid = 't-cp-cash'), 0, 'і не позначає його прочитаним');

select pg_temp.be('t-cp-other');
select is(cart_pick(), '{"send": false, "inbox": true, "people": []}'::jsonb, 'колега не обирає, але отримує');
select throws_ok($$select pg_temp.send('t-cp-cash')$$, '42501', null, 'не учасник — не надсилає');
select is((select from_name || ' ' || total_kop from my_cart_handoffs()), 'Продавець П 517800', 'отримувач бачить кошик');
select read_cart_handoffs((select array_agg(id) from my_cart_handoffs()));
select is((select read from my_cart_handoffs()), true, 'прочитано');
select is(send_cart_to_cashier('[{"barcode":"1","name":"Т","qty":1}]', 100), 1, 'решті — як раніше: касирам магазину');
select pg_temp.be('t-cp-cash');
select is((select count(*)::int from my_cart_handoffs()), 1, 'касир отримав');

select pg_temp.be('t-cp-far');
select is(cart_pick() ->> 'inbox', 'false', 'в іншому магазині нічого не змінилося');
reset role;
update users set shop_id = 't-cp2' where uid = 't-cp-other';
select pg_temp.be('t-cp-other');
select is((select count(*)::int from my_cart_handoffs()), 0, 'перейшов в інший магазин — старих кошиків не бачить');
reset role;
select ok(not has_function_privilege('anon', 'public.cart_pick()', 'execute')
  and not has_function_privilege('anon', 'public.send_cart_to(text, jsonb, bigint)', 'execute'), 'анонім — ні');
select ok(not has_table_privilege('authenticated', 'app.cart_pick_pilot', 'select'), 'список учасників закритий');

select * from finish();
rollback;
