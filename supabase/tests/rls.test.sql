-- Права в Supabase: ті самі випадки, що rules-tests/rules.test.js (Firestore), плюс чужий aud.
-- Запуск: supabase test db (локально) або supabase test db --remote.
begin;
create extension if not exists pgtap with schema extensions;
set search_path = public, extensions;

select * from no_plan();

-- ---------- Помічники ----------
create schema tests;
grant usage on schema tests to authenticated, anon;

create function tests.login(u text, proj text default 'chudoostriv', extra jsonb default '{}')
returns void language plpgsql as $$
begin
  perform set_config('request.jwt.claims',
    (jsonb_build_object('sub', u, 'iss', 'https://securetoken.google.com/' || proj, 'aud', proj,
                        'role', 'authenticated') || extra)::text, true);
  perform set_config('role', 'authenticated', true);
end $$;

create function tests.anon() returns void language plpgsql as $$
begin
  perform set_config('request.jwt.claims', '{"role":"anon"}', true);
  perform set_config('role', 'anon', true);
end $$;

-- Дозволено: без помилки й зачепило хоч один рядок. Наслідки відкочуються.
create function tests.ok(q text) returns boolean language plpgsql as $$
begin return tests.rows(q) > 0; end $$;

-- Кількість рядків (з відкотом).
create function tests.rows(q text) returns int language plpgsql as $$
declare c int;
begin
  begin
    execute q;
    get diagnostics c = row_count;
    raise exception using errcode = 'ZZ002', message = c::text;
  exception
    when sqlstate 'ZZ002' then return sqlerrm::int;
    when others then raise notice 'denied: % | %', sqlerrm, left(q, 120); return -1;
  end;
end $$;

-- Заборонено: помилка або 0 рядків (RLS приховав).
create function tests.no(q text) returns boolean language plpgsql as $$
begin return tests.rows(q) <= 0; end $$;

-- Крок сценарію — по-справжньому.
create function tests.run(q text) returns int language plpgsql as $$
declare c int;
begin execute q; get diagnostics c = row_count; return c; end $$;

grant execute on all functions in schema tests to authenticated, anon;

-- ---------- Дані (як beforeEach у rules.test.js) ----------
insert into users (uid, name, approved, admin, super_admin, stock_admin, shop_id) values
  ('emp22', 'Оля', true, false, false, false, '22'),
  ('emp62', 'Іра', true, false, false, false, '62'),
  ('adm22', 'Адмін 22', true, true, false, false, '22'),
  ('adm62', 'Адмін 62', true, true, false, false, '62'),
  ('sup', 'Мережа', true, false, true, false, '1'),
  ('stocker', 'Залишки', true, false, false, true, '5'),
  ('new22', 'Новенька', false, false, false, false, '22'),
  ('new62', 'Новенький', false, false, false, false, '62'),
  ('supNotApproved', 'Х', false, false, true, false, '1');
insert into shops (id, region, address) values ('22', 'Київ', 'вул. Тестова, 1'), ('62', 'Одеса', 'вул. Інша, 2');
insert into devices (uid, shop_id, name, code, approved_by) values
  ('pc22', '22', 'КАСА-22', '111111', 'adm22'), ('pc62', '62', 'КАСА-62', '222222', 'adm62');
insert into device_pairing (code, uid, pc_name, expires_at) values
  ('123456', 'pcNew', 'НОВИЙ-ПК', now() + interval '10 min'),
  ('654321', 'pcOld', 'СТАРИЙ-ПК', now() - interval '1 min'),
  ('777777', 'pc62new', 'ПК-62', now() + interval '10 min');
insert into printers (shop_id, id, model, kind, ip, port, transport) values
  ('62', 'g', 'Godex G500', 'label_40x24', '192.0.2.10', 9100, 'tcp'),
  ('22', 'g', 'Godex G500', 'label_40x24', '192.0.2.10', 9100, 'tcp');
insert into agents (uid, shop_id, pc_name, online) values ('pc22', '22', 'КАСА-22', true);
insert into print_jobs (id, agent_id, printer, shop_id, by_uid, status, lang, data, size) values
  ('00000000-0000-0000-0000-000000000022', 'pc22', 'Godex G500', '22', 'emp22', 'queued', 'EZPL', '\x01', 1);
insert into stock (barcode, q, name, code, article) values ('4823077601234', '{"22": 3}', 'LEGO', 'BOC1', '10954');
insert into stores (code, name, city, shop_id) values ('22', 'ЧО 22', 'Київ', '22'), ('62', 'ЧО 62', 'Одеса', '62');
insert into stock_uploads (by_uid, by_name, status, rows_total, shops) values ('stocker', 'Залишки', 'done', 1, '{22}');
insert into admin_log (by_uid, action, target, shop_id) values ('adm22', 'approve', 'new22', '22');

-- Зручні шаблони.
create function tests.job(over text default '') returns text language sql as $$
  select format($q$insert into print_jobs (agent_id, printer, shop_id, by_uid, lang, data, size) values (%s)$q$,
    coalesce(nullif(over, ''), $v$'pc22', 'Godex G500', '22', 'emp22', 'EZPL', '\x010203', 3$v$))
$$;
grant execute on function tests.job(text) to authenticated;

-- ===================== Чужий токен =====================
select tests.login('emp22', 'other-project');
select ok(tests.no($$select * from stock$$), 'токен з чужим aud/iss: залишки не видно');
select ok(tests.no($$select * from users where uid = 'emp22'$$), 'токен з чужим aud: своя анкета не видна');
select ok(tests.no($$insert into users (uid, name) values ('emp22x', 'x')$$), 'токен з чужим aud: реєстрація не проходить');
select tests.login('emp22', 'chudoostriv', '{"aud": "other-project"}');
select ok(tests.no($$select * from stock$$), 'наш iss, але чужий aud — не проходить');
select tests.anon();
select ok(tests.no($$select * from stock$$), 'анонім (без токена) не читає залишки');
select ok(tests.no($$insert into device_pairing (code, uid, pc_name, expires_at) values ('345672', 'pcX', 'ПК', now() + interval '15 min')$$), 'анонім не створює код ПК');

-- ===================== Чужий магазин =====================
select tests.login('emp22');
select ok(tests.ok($$select * from shops where id = '22'$$), 'emp22 бачить ЧО 22');
select ok(tests.no($$select * from shops where id = '62'$$), 'emp22 не бачить ЧО 62');
select ok(tests.no($$select * from printers where shop_id = '62'$$), 'emp22 не бачить принтери ЧО 62');
select ok(tests.no($$insert into printers (shop_id, id, model, kind, ip, port, transport) values ('62', 'x', 'Godex', 'label_40x24', '192.0.2.1', 9100, 'tcp')$$), 'emp22 не пише принтер ЧО 62');
select ok(tests.no($$select * from agents where shop_id = '62'$$), 'emp22 не бачить агентів ЧО 62');
select ok(tests.ok($$select * from agents where shop_id = '22'$$), 'emp22 бачить агентів ЧО 22');

select tests.login('adm22');
select ok(tests.no($$delete from printers where shop_id = '62' and id = 'g'$$), 'adm22 не видаляє принтер ЧО 62');
select ok(tests.no($$update shops set code1c = '62' where id = '62'$$), 'adm22 не змінює code1c ЧО 62');

-- ===================== users =====================
select tests.login('adm22');
select ok(tests.no($$select * from users where uid = 'emp62'$$), 'adm22 не бачить emp62');
select ok(tests.no($$select * from users where shop_id = '62'$$), 'adm22 не бачить список ЧО 62');
select ok(tests.no($$update users set approved = true where uid = 'new62'$$), 'adm22 не підтверджує new62');
select ok(tests.no($$update users set admin = true where uid = 'emp62'$$), 'adm22 не робить адміном emp62');
select ok(tests.ok($$select * from users where uid = 'emp22'$$), 'adm22 бачить emp22');
select ok(tests.ok($$select * from users where shop_id = '22'$$), 'adm22 бачить список ЧО 22');

select ok(tests.ok($$update users set approved = true, approved_by = 'adm22', changed_at = now() where uid = 'new22'$$), 'adm22 підтверджує new22');
select ok(tests.no($$update users set shop_id = '62' where uid = 'emp22'$$), 'adm22 не переводить в інший магазин');
select ok(tests.no($$update users set admin = true, shop_id = '62' where uid = 'emp22'$$), 'adm22 не робить адміном в іншому магазині');
select ok(tests.no($$update users set approved_by = 'someoneElse' where uid = 'emp22'$$), 'approved_by — лише свій uid');
select ok(tests.no($$update users set name = 'Інше ім''я' where uid = 'emp22'$$), 'адмін не змінює чуже ім''я');
select ok(tests.ok($$update users set admin = true where uid = 'emp22'$$), 'adm22 робить emp22 адміном');

select tests.login('emp22');
select ok(tests.ok($$select * from users where uid = 'emp22'$$), 'співробітник бачить себе');
select is(tests.rows($$select * from users where shop_id = '22'$$), 1, 'співробітник у списку ЧО 22 бачить лише себе');
select is(tests.rows($$select * from users$$), 1, 'співробітник не читає всіх users');
select ok(tests.no($$select * from users where uid = 'new22'$$), 'співробітник не бачить чужу анкету');
select ok(tests.no($$update users set approved = true where uid = 'new22'$$), 'співробітник не підтверджує');

-- Ніхто не ставить super_admin / stock_admin.
select tests.login('emp22');
select ok(tests.no($$update users set super_admin = true where uid = 'emp22'$$), 'emp22 → emp22.super_admin');
select ok(tests.no($$update users set stock_admin = true where uid = 'emp22'$$), 'emp22 → emp22.stock_admin');
select tests.login('new22');
select ok(tests.no($$update users set super_admin = true where uid = 'new22'$$), 'new22 → new22.super_admin');
select ok(tests.no($$update users set stock_admin = true where uid = 'new22'$$), 'new22 → new22.stock_admin');
select tests.login('adm22');
select ok(tests.no($$update users set super_admin = true where uid = 'emp22'$$), 'adm22 → emp22.super_admin');
select ok(tests.no($$update users set stock_admin = true where uid = 'emp22'$$), 'adm22 → emp22.stock_admin');
select ok(tests.no($$update users set super_admin = true where uid = 'adm22'$$), 'adm22 → adm22.super_admin');
select ok(tests.no($$update users set stock_admin = true where uid = 'adm22'$$), 'adm22 → adm22.stock_admin');
select tests.login('sup');
select ok(tests.no($$update users set super_admin = true where uid = 'emp22'$$), 'sup → emp22.super_admin');
select ok(tests.no($$update users set stock_admin = true where uid = 'emp22'$$), 'sup → emp22.stock_admin');
select ok(tests.no($$update users set super_admin = false where uid = 'sup'$$), 'sup → sup.super_admin');
select ok(tests.no($$update users set stock_admin = true where uid = 'sup'$$), 'sup → sup.stock_admin');
select tests.login('stocker');
select ok(tests.no($$update users set super_admin = true where uid = 'stocker'$$), 'stocker → stocker.super_admin');
select ok(tests.no($$update users set stock_admin = false where uid = 'stocker'$$), 'stocker → stocker.stock_admin');
select tests.login('fresh');
select ok(tests.no($$insert into users (uid, name, shop_id, super_admin) values ('fresh', 'Я', '22', true)$$), 'реєстрація з super_admin — ні');
select ok(tests.no($$insert into users (uid, name, shop_id, approved) values ('fresh', 'Я', '22', true)$$), 'реєстрація одразу підтвердженою — ні');
select ok(tests.no($$insert into users (uid, name, shop_id) values ('other', 'Я', '22')$$), 'анкета за чужий uid — ні');

-- Сам: реєстрація, ім'я; ролі не змінює.
select ok(tests.ok($$insert into users (uid, name, shop_id, region, shop) values ('fresh', 'Я', '22', 'Київ', 'ЧО 22')$$), 'реєстрація');
select ok(tests.ok($$insert into users (uid, name, shop_id, requested_job_title) values ('fresh', 'Я', '22', 'manager')$$), 'анкета приймає вказану посаду');
select ok(tests.no($$insert into users (uid, name, shop_id, requested_job_title) values ('fresh', 'Я', '22', 'unknown')$$), 'анкета відхиляє невідому посаду');
select ok(tests.no($$insert into users (uid, name, shop_id, job_title) values ('fresh', 'Я', '22', 'manager')$$), 'анкета не призначає робочу посаду');
select ok(tests.no($$insert into users (uid, name, shop_id, phone) values ('fresh', 'Я', '22', '+380961234567')$$), 'чужий телефон в анкеті — ні');
select tests.login('fresh', 'chudoostriv', '{"email": "380961234567@tel.chudoostriv.app"}');
select ok(tests.ok($$insert into users (uid, name, shop_id, phone) values ('fresh', 'Я', '22', '+380961234567')$$), 'телефон = логін — так');
select tests.login('emp22');
select ok(tests.ok($$update users set name = 'Ольга' where uid = 'emp22'$$), 'emp22 змінює ім''я');
select ok(tests.no($$update users set shop_id = '62' where uid = 'emp22'$$), 'підтверджений не змінює магазин');
select ok(tests.no($$update users set admin = true where uid = 'emp22'$$), 'сам не стає адміном');
select ok(tests.no($$update users set requested_job_title = 'manager' where uid = 'emp22'$$), 'підтверджений не змінює посаду в анкеті');
select tests.login('new22');
select ok(tests.ok($$update users set requested_job_title = 'cashier' where uid = 'new22'$$), 'непідтверджений може доповнити анкету');
select ok(tests.no($$update users set approved = true where uid = 'new22'$$), 'сам не підтверджується');
select ok(tests.ok($$update users set shop_id = '62' where uid = 'new22'$$), 'до підтвердження змінює магазин');
select tests.login('sup');
select ok(tests.ok($$update users set name = 'Мережа Київ' where uid = 'sup'$$), 'sup змінює своє ім''я');

-- superAdmin.
select ok(tests.rows($$select * from users$$) >= 9, 'sup бачить усіх');
select ok(tests.ok($$update users set approved = true, approved_by = 'sup', changed_at = now() where uid = 'new62'$$), 'sup підтверджує будь-кого');
select ok(tests.ok($$update users set shop_id = '62', shop = 'ЧО 62', admin = true where uid = 'emp22'$$), 'sup переводить між магазинами');
select tests.login('supNotApproved');
select ok(tests.no($$select * from users where uid = 'emp22'$$), 'непідтверджений super_admin не бачить чужих');
select ok(tests.no($$update users set approved = true where uid = 'new62'$$), 'непідтверджений super_admin не підтверджує');

-- ===================== Підключення ПК =====================
select tests.login('pcX');
select ok(tests.ok($$insert into device_pairing (code, uid, pc_name, expires_at) values ('345678', 'pcX', 'ПК', now() + interval '15 min')$$), 'ПК створює код');
select ok(tests.no($$insert into device_pairing (code, uid, pc_name, expires_at) values ('012345', 'pcX', 'ПК', now() + interval '15 min')$$), 'код з 0 — ні');
select ok(tests.no($$insert into device_pairing (code, uid, pc_name, expires_at) values ('12345', 'pcX', 'ПК', now() + interval '15 min')$$), 'код з 5 цифр — ні');
select ok(tests.no($$insert into device_pairing (code, uid, pc_name, expires_at) values ('345679', 'pcX', 'ПК', now() + interval '30 min')$$), 'код на 30 хв — ні');
select ok(tests.no($$insert into device_pairing (code, uid, pc_name, expires_at) values ('345670', 'інший', 'ПК', now() + interval '15 min')$$), 'код за чужий uid — ні');
select ok(tests.no($$insert into device_pairing (code, uid, pc_name, expires_at) values ('123456', 'pcX', 'ПК', now() + interval '15 min')$$), 'чужий код не перезаписати');
select ok(tests.no($$update device_pairing set uid = 'pcX' where code = '123456'$$), 'чужий код не змінити');

select tests.login('adm22');
select ok(tests.ok($$select * from device_pairing_get('123456')$$), 'код читає адмін');
select tests.login('sup');
select ok(tests.ok($$select * from device_pairing_get('123456')$$), 'код читає sup');
select tests.login('emp22');
select ok(tests.ok($$select * from device_pairing_get('123456')$$), 'співробітник читає код ПК (підключає Godex)');
select tests.login('new22');
select ok(tests.no($$select * from device_pairing_get('123456')$$), 'непідтверджений код не читає');
select tests.login('adm22');
select ok(tests.no($$select * from device_pairing$$), 'список кодів адміну закритий');
select ok(tests.no($$update device_pairing set pc_name = 'x' where code = '123456'$$), 'код не змінюється');
select tests.login('emp22');
select ok(tests.no($$delete from device_pairing where code = '123456'$$), 'співробітник не видаляє код');
select tests.login('pcNew');
select ok(tests.ok($$delete from device_pairing where code = '123456'$$), 'ПК видаляє свій код');

select tests.login('adm22');
select ok(tests.ok($$select device_pair('123456', '22')$$), 'adm22 підключає ПК свого магазину');
select ok(tests.no($$insert into devices (uid, shop_id, name, approved_by) values ('pcHack', '22', 'x', 'adm22')$$), 'devices напряму — ні');
select ok(tests.no($$select device_pair('999999', '22')$$), 'без коду — ні');
select ok(tests.no($$select device_pair('654321', '22')$$), 'минулий код не підходить');
select ok(tests.no($$select device_pair('777777', '62')$$), 'adm22 не підключає ПК до ЧО 62');
select tests.login('emp22');
select ok(tests.ok($$select device_pair('123456', '22')$$), 'співробітник підключає ПК свого магазину');
select ok(tests.no($$select device_pair('777777', '62')$$), 'співробітник ЧО 22 не підключає ПК до ЧО 62');
select tests.login('new22');
select ok(tests.no($$select device_pair('123456', '22')$$), 'непідтверджений не підключає ПК');
select tests.login('pcNew');
select ok(tests.no($$select device_pair('123456', '22')$$), 'ПК не підключає сам себе');
select tests.login('sup');
select ok(tests.ok($$select device_pair('777777', '62')$$), 'sup підключає ПК будь-якого магазину');

-- Після підключення (по-справжньому).
select tests.login('adm22');
select tests.run($$select device_pair('123456', '22')$$);
select tests.login('pcNew');
select ok(tests.ok($$select * from devices where uid = 'pcNew'$$), 'ПК бачить свій devices');
select tests.login('emp22');
select ok(tests.ok($$select * from devices where uid = 'pcNew'$$), 'магазин бачить свій ПК');
select tests.login('emp62');
select ok(tests.no($$select * from devices where uid = 'pcNew'$$), 'інший магазин не бачить ПК');
select tests.login('adm22');
select ok(tests.no($$update devices set name = 'інший' where uid = 'pcNew'$$), 'devices не змінюється');

-- Пристрій без devices нічого не пише.
select tests.login('pcOld');
select ok(tests.no($$insert into agents (uid, shop_id, pc_name, online) values ('pcOld', '22', 'ПК', true)$$), 'ПК без devices не пише agents');
select ok(tests.no($$update print_jobs set status = 'printing' where id = '00000000-0000-0000-0000-000000000022'$$), 'ПК без devices не бере завдання');

-- ===================== agents =====================
select tests.login('pc22');
select ok(tests.ok($$insert into agents (uid, shop_id, pc_name, online, version, queue, last_error, printers) values ('pc22', '22', 'КАСА-22', true, '2.0', 0, '', '[{"name":"Godex G500","isDefault":true,"kind":"label_40x24"}]') on conflict (uid) do update set online = excluded.online, printers = excluded.printers$$), 'ПК пише свій пульс');
select ok(tests.no($$update agents set shop_id = '62' where uid = 'pc22'$$), 'ПК не переносить себе в ЧО 62');
select ok(tests.no($$insert into agents (uid, shop_id, pc_name) values ('pc62', '62', 'x')$$), 'ПК не пише чужий пульс');
select tests.login('emp22');
select ok(tests.no($$insert into agents (uid, shop_id, pc_name) values ('emp22', '22', 'x')$$), 'співробітник не пише agents');
select ok(tests.ok($$select * from agents where uid = 'pc22'$$), 'agents читає свій магазин');
select tests.login('sup');
select ok(tests.ok($$select * from agents where uid = 'pc22'$$), 'agents читає sup');
select tests.login('pc22');
select ok(tests.ok($$select * from agents where uid = 'pc22'$$), 'agents читає сам ПК');
select tests.login('emp62');
select ok(tests.no($$select * from agents where uid = 'pc22'$$), 'інший магазин agents не читає');
select tests.login('new22');
select ok(tests.no($$select * from agents where uid = 'pc22'$$), 'непідтверджений agents не читає');

-- ===================== print_jobs =====================
select tests.login('emp22');
select ok(tests.ok(tests.job()), 'співробітник створює завдання для ПК свого магазину');
select ok(tests.no(tests.job($v$'pcGhost', 'Godex', '22', 'emp22', 'EZPL', '\x01', 1$v$)), 'не підключений ПК — ні');
select ok(tests.no(tests.job($v$'pc62', 'Godex', '22', 'emp22', 'EZPL', '\x01', 1$v$)), 'ПК іншого магазину — ні');
select ok(tests.no(tests.job($v$'pc62', 'Godex', '62', 'emp22', 'EZPL', '\x01', 1$v$)), 'чужий магазин — ні');
select ok(tests.no(tests.job($v$'pc22', 'Godex', '22', 'emp62', 'EZPL', '\x01', 1$v$)), 'від чужого імені — ні');
select ok(tests.no($$insert into print_jobs (agent_id, printer, shop_id, status, data) values ('pc22', 'Godex', '22', 'done', '\x01')$$), 'одразу done — ні');
select tests.login('new22');
select ok(tests.no(tests.job($v$'pc22', 'Godex', '22', 'new22', 'EZPL', '\x01', 1$v$)), 'непідтверджений не друкує');
select tests.login('sup');
select ok(tests.ok(tests.job($v$'pc62', 'Godex', '62', 'sup', 'EZPL', '\x01', 1$v$)), 'sup друкує в будь-якому магазині');

select tests.login('emp22');
select ok(tests.ok($$select * from print_jobs where id = '00000000-0000-0000-0000-000000000022'$$), 'завдання читає автор');
select tests.login('pc22');
select ok(tests.ok($$select * from print_jobs where agent_id = 'pc22'$$), 'завдання читає ПК-адресат');
select tests.login('adm22');
select ok(tests.no($$select * from print_jobs where id = '00000000-0000-0000-0000-000000000022'$$), 'адмін чуже завдання не читає');
select tests.login('pc62');
select ok(tests.no($$select * from print_jobs where id = '00000000-0000-0000-0000-000000000022'$$), 'інший ПК не читає');

select tests.login('pc22');
select ok(tests.ok($$update print_jobs set status = 'printing', started_at = now(), attempts = 1 where id = '00000000-0000-0000-0000-000000000022' and status = 'queued' returning id$$), 'ПК бере завдання (queued → printing)');
select ok(tests.no($$update print_jobs set data = '\x09' where id = '00000000-0000-0000-0000-000000000022'$$), 'дані завдання не змінюються');
select ok(tests.no($$update print_jobs set status = 'зламано' where id = '00000000-0000-0000-0000-000000000022'$$), 'невідомий статус — ні');
select tests.login('emp22');
select ok(tests.no($$update print_jobs set status = 'done' where id = '00000000-0000-0000-0000-000000000022'$$), 'автор статус не змінює');
select tests.login('pc62');
select ok(tests.no($$update print_jobs set status = 'done' where id = '00000000-0000-0000-0000-000000000022'$$), 'інший ПК статус не змінює');
select tests.login('pc22');
select ok(tests.no($$delete from print_jobs where id = '00000000-0000-0000-0000-000000000022'$$), 'незавершене не видаляється');
select tests.run($$update print_jobs set status = 'done', done_at = now() where id = '00000000-0000-0000-0000-000000000022'$$);
select tests.login('emp22');
select ok(tests.no($$delete from print_jobs where id = '00000000-0000-0000-0000-000000000022'$$), 'автор не видаляє');
select tests.login('pc22');
select ok(tests.ok($$delete from print_jobs where id = '00000000-0000-0000-0000-000000000022'$$), 'ПК видаляє завершене');

-- Після «Відключити» ПК нічого не пише.
select tests.login('pc22');
select ok(tests.ok($$update agents set online = true where uid = 'pc22'$$), 'до відключення ПК пише пульс');
select tests.login('adm62');
select ok(tests.no($$delete from devices where uid = 'pc22'$$), 'чужий адмін не відключає');
select tests.login('emp22');
select ok(tests.no($$delete from devices where uid = 'pc22'$$), 'співробітник не відключає');
select tests.login('pc22');
select ok(tests.ok($$delete from devices where uid = 'pc22'$$), 'ПК відключається сам');
select tests.login('adm22');
select is(tests.run($$delete from devices where uid = 'pc22'$$), 1, 'адмін «Відключити» = delete devices');
select tests.login('pc22');
select ok(tests.no($$update agents set online = true where uid = 'pc22'$$), 'після відключення пульс — ні');
select ok(tests.no($$delete from agents where uid = 'pc22'$$), 'після відключення agents не видаляє');
select ok(tests.no($$update print_jobs set status = 'printing' where agent_id = 'pc22'$$), 'після відключення завдання — ні');

-- ===================== Залишки мережі =====================
select tests.login('emp62');
select ok(tests.ok($$select * from stock where barcode = '4823077601234'$$), 'залишки читає підтверджений');
select ok(tests.ok($$select * from meta_stock$$), 'meta_stock читає підтверджений');
select ok(tests.ok($$select * from stores where code = '22'$$), 'stores читає підтверджений');
select tests.login('new22');
select ok(tests.no($$select * from stock$$), 'непідтверджений залишки не читає');

select tests.login('emp22');
select ok(tests.no($$insert into stock (barcode, q) values ('1', '{"22": 1}')$$), 'співробітник не пише stock');
select ok(tests.no($$select stock_upload_begin('x.xlsx')$$), 'співробітник не починає завантаження');
select tests.login('adm22');
select ok(tests.no($$select stock_upload_begin('x.xlsx')$$), 'адмін магазину не завантажує');
select ok(tests.no($$select store_link('22', '22')$$), 'адмін магазину не прив''язує склад');
select tests.login('stocker');
select ok(tests.no($$insert into stock (barcode, q) values ('1', '{"22": 1}')$$), 'stocker напряму stock не пише');
select ok(tests.no($$insert into stores (code, name) values ('09', 'x')$$), 'stocker напряму stores не пише');
select ok(tests.no($$insert into stock_uploads (by_uid) values ('stocker')$$), 'stocker напряму meta не пише');

-- q — map чисел ≥ 0 (перевірка таблиці; діє і для RPC).
reset role;
select throws_ok($$insert into stock (barcode, q) values ('3', '{"22": -1}')$$, '23514', null, 'q: від''ємне — ні');
select throws_ok($$insert into stock (barcode, q) values ('3', '{"22": "5"}')$$, '23514', null, 'q: рядок — ні');
select throws_ok($$insert into stock (barcode, q) values ('3', '[1, 2]')$$, '23514', null, 'q: масив — ні');
select throws_ok($$insert into stock (barcode, q) values ('3', '{"22": true}')$$, '23514', null, 'q: bool — ні');
select throws_ok($$insert into stock (barcode, q) values ('3', '{"22": null}')$$, '23514', null, 'q: null — ні');
select throws_ok($$insert into stock (barcode, q) values ('3', '{"22": {"a": 1}}')$$, '23514', null, 'q: map — ні');
select throws_ok($$insert into stock (barcode, q) values ('3', '{"22": -0.5}')$$, '23514', null, 'q: -0.5 — ні');
select lives_ok($$insert into stock (barcode, q) values ('7', '{}')$$, 'q: порожній — так');
select lives_ok($$insert into stock (barcode, q) values ('8', '{"22": 0.25, "62": 1e21, "5": 0}')$$, 'q: дробові й великі — так');
select lives_ok($$insert into stock (barcode, q) select '4', jsonb_object_agg(i::text, 1) from generate_series(1, 100) i$$, 'q: 100 магазинів — так');
select throws_ok($$insert into stock (barcode, q) select '6', jsonb_object_agg(i::text, 1) from generate_series(1, 101) i$$, '23514', null, 'q: 101 магазин — ні');
select throws_ok($$insert into stock (barcode, q) select '5', jsonb_object_agg(i::text, 1) || '{"100": -3}' from generate_series(1, 99) i$$, '23514', null, 'q: від''ємне далеко в map — ні');
select throws_ok($$insert into stores (code, name) values ('ЧО 22', 'ЧО 22')$$, '23514', null, 'код складу — лише цифри');
delete from stock where barcode in ('7', '8', '4');

-- ===================== Довідник номенклатури 1С =====================
select tests.login('emp22');
select ok(tests.no($$insert into nomenclature (code) values ('BOC000009')$$), 'співробітник не пише nomenclature');
select ok(tests.no($$select nomenclature_upload_begin('boc.xlsx')$$), 'співробітник не завантажує довідник');
select tests.login('adm22');
select ok(tests.no($$select nomenclature_upload_begin('boc.xlsx')$$), 'адмін магазину не завантажує довідник');
reset role;
create temp table cat_up (id bigint) on commit drop;
grant all on cat_up to authenticated;
select tests.login('stocker');
select ok(tests.no($$insert into nomenclature (code) values ('BOC000009')$$), 'stocker напряму catalog не пише');
insert into cat_up select nomenclature_upload_begin('boc.xlsx');
select is(nomenclature_upload_chunk((select id from cat_up), $$[
  {"code": "boc000001", "article": "42233", "name": "Лялька", "name_uk": "Лялька", "on_site": true, "barcodes": ["4820000000001", "x"]},
  {"code": "BOC000002", "article": " 4428-8 ", "name": "Парта"},
  {"code": "BOC000003", "article": "SQ027", "name": "Сквіш"},
  {"code": "", "name": "Папка каталогу"}
]$$::jsonb), 3, 'пачка: порожній код (папка) пропускається');
select is(nomenclature_upload_commit((select id from cat_up)) ->> 'added', '3', 'довідник застосовано');
select is((select barcodes from nomenclature where code = 'BOC000001'), '{4820000000001}'::text[], 'код — великими, штрихкоди — лише цифри');
select is((select article from nomenclature where code = 'BOC000002'), '4428-8', 'артикул без пробілів по краях');
-- Файл без штрихкодів: наявні штрихкоди лишаються; товарів немає у файлі — прибираються (1 з 3 — менше половини, з підтвердженням).
delete from cat_up;
insert into cat_up select nomenclature_upload_begin('boc2.xlsx');
select is(nomenclature_upload_chunk((select id from cat_up), $$[{"code": "BOC000001", "article": "42233", "name": "Лялька нова"}]$$::jsonb), 1, 'друга пачка');
select throws_ok($$select nomenclature_upload_commit((select id from cat_up))$$, 'P0001', 'confirm_required', 'менше половини — питаємо');
select is(nomenclature_upload_commit((select id from cat_up), true) ->> 'removed', '2', 'з підтвердженням — застосовано');
select is((select barcodes from nomenclature where code = 'BOC000001'), '{4820000000001}'::text[], 'штрихкоди не стерлись');
select is((select name from nomenclature where code = 'BOC000001'), 'Лялька нова', 'назва оновилась');
select tests.login('emp62');
select ok(tests.ok($$select * from nomenclature where code = 'BOC000001'$$), 'довідник читає підтверджений');
select ok(tests.ok($$select * from meta_nomenclature$$), 'meta_nomenclature читає підтверджений');
select tests.login('new22');
select ok(tests.no($$select * from nomenclature$$), 'непідтверджений довідник не читає');
reset role;

-- ===================== Ціни магазину =====================
select tests.login('emp22');
select ok(tests.no($$insert into store_prices (code, price) values ('BOC000009', 1)$$), 'співробітник не пише store_prices');
select ok(tests.no($$select store_prices_upload_begin('ceny.xlsx')$$), 'співробітник не завантажує ціни');
select tests.login('adm22');
select ok(tests.no($$select store_prices_upload_begin('ceny.xlsx')$$), 'адмін магазину не завантажує ціни');
reset role;
create temp table price_up (id bigint) on commit drop;
grant all on price_up to authenticated;
select tests.login('stocker');
select ok(tests.no($$insert into store_prices (code, price) values ('BOC000009', 1)$$), 'stocker напряму ціни не пише');
insert into price_up select store_prices_upload_begin('ceny.xlsx');
select is(store_prices_upload_chunk((select id from price_up), $$[
  {"code": "boc000001", "price": 1455},
  {"code": "BOC000002", "price": "269.5"},
  {"code": "BOC000003", "price": 99},
  {"code": "BOC000004", "price": -5},
  {"code": "BOC000005", "price": "абв"},
  {"code": "", "price": 10}
]$$::jsonb), 3, 'пачка: від''ємна, нечислова ціна й порожній код — пропускаються');
select is(store_prices_upload_commit((select id from price_up)) ->> 'added', '3', 'ціни застосовано');
select is((select price from store_prices where code = 'BOC000001'), 1455.00, 'код — великими');
select is((select price from store_prices where code = 'BOC000002'), 269.50, 'копійки');
delete from price_up;
insert into price_up select store_prices_upload_begin('ceny2.xlsx');
select is(store_prices_upload_chunk((select id from price_up), $$[{"code": "BOC000001", "price": 1500}]$$::jsonb), 1, 'друга пачка');
select throws_ok($$select store_prices_upload_commit((select id from price_up))$$, 'P0001', 'confirm_required', 'ціни: менше половини — питаємо');
select is(store_prices_upload_commit((select id from price_up), true) ->> 'changed', '1', 'ціни: з підтвердженням — застосовано');
select is((select count(*)::int from store_prices), 1, 'кодів, яких немає у файлі, більше немає');
select tests.login('emp62');
select ok(tests.ok($$select * from store_prices where code = 'BOC000001'$$), 'ціни читає підтверджений');
select ok(tests.ok($$select * from meta_store_prices$$), 'meta_store_prices читає підтверджений');
select is(store_prices_all() ->> 'BOC000001', '1500.00', 'store_prices_all — усі ціни об''єктом');
select tests.login('new22');
select is(store_prices_all(), '{}'::jsonb, 'непідтверджений цін не бачить');
reset role;

-- ===================== shops =====================
select tests.login('adm22');
select ok(tests.ok($$update shops set code1c = '000000022' where id = '22'$$), 'code1c — адмін свого магазину');
select tests.login('sup');
select ok(tests.ok($$update shops set code1c = '000000062' where id = '62'$$), 'code1c — sup');
select tests.login('emp22');
select ok(tests.no($$update shops set code1c = 'x' where id = '22'$$), 'code1c — не співробітник');
select ok(tests.no($$update shops set region = 'x', address = 'y' where id = '22'$$), 'зведення магазину — не співробітник');
select ok(tests.ok($$update shops set printer_subnets = '{192.0.2.0/24}' where id = '22'$$), 'співробітник дописує підмережу');
select ok(tests.ok($$insert into printers (shop_id, id, model, kind, ip, port, transport) values ('22', 'g', 'Godex G500', 'label_40x24', '192.0.2.11', 9100, 'tcp') on conflict (shop_id, id) do update set ip = excluded.ip, last_seen = now()$$), 'телефон робить upsert принтера');
select ok(tests.ok($$update printers set name = 'Каса' where shop_id = '22' and id = 'g'$$), 'співробітник називає принтер свого магазину');
select ok(tests.ok($$update printers set density = 10 where shop_id = '22' and id = 'g'$$), 'співробітник змінює щільність');
select ok(tests.ok($$insert into printers (shop_id, id, model, kind, ip, port, transport, speed) values ('22', 'n', 'Godex', 'label_40x24', '192.0.2.12', 9100, 'tcp', 3)$$), 'співробітник задає швидкість при підключенні');
select ok(tests.no($$update printers set shop_id = '62' where shop_id = '22' and id = 'g'$$), 'принтер не перенести в інший магазин');
select ok(tests.no($$insert into printers (shop_id, id, model, kind, ip, port, transport) values ('22', 'n', 'Godex', 'зебра', '192.0.2.12', 9100, 'tcp')$$), 'невідомий kind — ні');
select ok(tests.ok($$delete from printers where shop_id = '22' and id = 'g'$$), 'співробітник прибирає принтер свого магазину');
select tests.login('adm22');
select ok(tests.ok($$update printers set name = 'Каса' where shop_id = '22' and id = 'g'$$), 'назву принтера — адмін');
select tests.login('sup');
select ok(tests.ok($$delete from printers where shop_id = '22' and id = 'g'$$), 'sup видаляє принтер');

-- ===================== adminLog =====================
select tests.login('adm22');
select ok(tests.ok($$insert into admin_log (action, target, shop_id) values ('approve', 'new22', '22')$$), 'adm22 пише журнал');
select ok(tests.no($$insert into admin_log (by_uid, action) values ('sup', 'approve')$$), 'від чужого імені — ні');
select ok(tests.no($$select * from admin_log where shop_id is distinct from '22'$$), 'adm22 не читає журнал інших магазинів');
select tests.login('sup');
select ok(tests.ok($$insert into admin_log (action, target, shop_id) values ('approve', 'new22', '22')$$), 'sup пише журнал');
select ok(tests.ok($$select * from admin_log$$), 'sup читає журнал');
select ok(tests.no($$update admin_log set action = 'x'$$), 'журнал не змінюється');
select ok(tests.no($$delete from admin_log$$), 'журнал не видаляється');
select tests.login('emp22');
select ok(tests.no($$insert into admin_log (action) values ('approve')$$), 'співробітник журнал не пише');

-- ===================== Імпорт залишків (етап 3) =====================
select tests.login('stocker');
select ok(tests.rows($$select * from shops$$) >= 2, 'stocker бачить список магазинів');
select ok(tests.ok($$select stores_upsert('[{"code": "09", "name": "ЧО 09 Біла Церква (ТЦ Гермес)", "city": "Біла Церква"}]')$$), 'stocker пише склади');
select tests.run($$select stores_upsert('[{"code": "09", "name": "ЧО 09 Біла Церква (ТЦ Гермес)", "city": "Біла Церква"}]')$$);
select ok(tests.ok($$select store_link('09', '22')$$), '«Який це магазин?»: прив''язка складу');
select ok(tests.ok($$insert into admin_log (action, details) values ('stockImport', '{"stores": 46}')$$), 'stocker пише stockImport');
select ok(tests.no($$insert into admin_log (action) values ('approve')$$), 'інші дії stocker не пише');

-- Повний цикл: 450 товарів × 46 магазинів.
reset role;
insert into stores (code, name) select lpad(i::text, 2, '0'), 'ЧО ' || i from generate_series(1, 46) i on conflict do nothing;
select tests.login('stocker');
select set_config('t.up', stock_upload_begin('test.xlsx')::text, true);
select is(stock_upload_chunk(current_setting('t.up')::bigint, (
  select jsonb_agg(jsonb_build_object('barcode', (4820000000000 + i)::text, 'name', 'Товар ' || i || ', з комою',
    'code', 'BOC022446', 'article', '',
    'q', (select jsonb_object_agg(lpad(s::text, 2, '0'), (s % 5) + 1) from generate_series(1, 46) s)))
  from generate_series(0, 449) i)), 450, 'пачка 450 товарів');
select throws_ok(format($$select stock_upload_commit(%s, '{01,99}')$$, current_setting('t.up')::bigint), 'P0001', 'unknown_stores', 'невідомий склад — «Який це магазин?»');
reset role;
insert into stock (barcode, q) select 'old' || i, '{"01": 1}' from generate_series(1, 1000) i;
select tests.login('stocker');
select throws_ok(format($$select stock_upload_commit(%s, (select array_agg(lpad(s::text, 2, '0')) from generate_series(1, 46) s))$$, current_setting('t.up')::bigint),
  'P0001', 'confirm_required', '< 50% від минулого — потрібне підтвердження');
reset role;
delete from stock;
select tests.login('stocker');
select is((stock_upload_commit(current_setting('t.up')::bigint, (select array_agg(lpad(s::text, 2, '0')) || '{22,62}'::text[] from generate_series(1, 46) s)) ->> 'items')::int,
  450, 'commit 450 товарів');
select is((select count(*)::int from stock), 450, 'у stock 450 товарів');
select is((select items from meta_stock), 450, 'meta_stock — останнє завантаження');

-- Той самий файл удруге — 0 змін; магазин без товарів у файлі не обнуляється.
reset role;
update stock set q = q || '{"62": 7}' where barcode = '4820000000000';
select tests.login('stocker');
select set_config('t.up2', stock_upload_begin('again.xlsx')::text, true);
select stock_upload_chunk(current_setting('t.up2')::bigint, (
  select jsonb_agg(jsonb_build_object('barcode', (4820000000000 + i)::text, 'name', 'Товар ' || i || ', з комою',
    'code', 'BOC022446', 'article', '',
    'q', (select jsonb_object_agg(lpad(s::text, 2, '0'), (s % 5) + 1) from generate_series(1, 46) s)))
  from generate_series(0, 449) i));
select is((stock_upload_commit(current_setting('t.up2')::bigint, (select array_agg(lpad(s::text, 2, '0')) || '{62}'::text[] from generate_series(1, 46) s)) ->> 'changed')::int,
  0, 'той самий файл удруге — 0 змін');
select is((select (q ->> '62')::int from stock where barcode = '4820000000000'), 7, 'магазин без товарів у файлі не обнуляється');

-- Товару немає у файлі → 0 лише для магазинів із файлу.
select set_config('t.up3', stock_upload_begin('less.xlsx')::text, true);
select stock_upload_chunk(current_setting('t.up3')::bigint, (
  select jsonb_agg(jsonb_build_object('barcode', (4820000000000 + i)::text, 'q', jsonb_build_object('01', 1)))
  from generate_series(1, 449) i));
select is((stock_upload_commit(current_setting('t.up3')::bigint, '{01}', true) ->> 'removed')::int, 0, 'інші магазини лишаються — рядок не видаляється');
select is((select (q ? '01') from stock where barcode = '4820000000000'), false, 'товару немає у файлі → 0 для ЧО 01');
select is((select (q ->> '02')::int from stock where barcode = '4820000000000'), 3, 'для ЧО 02 (не у файлі) — без змін');

-- Запити застосунку.
select tests.login('emp22');
select is((select count(*)::int from stock_in_store('01', 1000)), 449, 'stock_in_store: товари з q > 0 у ЧО 01');
select is((select (q ->> '01')::int from stock_in_store('01', 1) limit 1), 1, 'stock_in_store: найбільший залишок першим');
select is((select count(*)::int from stock_changed_last_import('01')), 449, 'змінені останнім завантаженням');
select is((select count(*)::int from stock_offline_page('01', '', 1000)), 449, 'офлайн-копія: усі товари з q > 0 у ЧО 01');
select is((select count(*)::int from stock_offline_page('01', '', 300)) +
          (select count(*)::int from stock_offline_page('01',
             (select max(barcode collate "C") from stock_offline_page('01', '', 300)), 300)), 449,
  'офлайн-копія сторінками — без пропусків і повторів');
select tests.login('new22');
select is((select count(*)::int from stock_offline_page('01')), 0, 'непідтверджений офлайн-копію не бачить');
select is((select count(*)::int from stock_in_store('01')), 0, 'непідтверджений stock_in_store не бачить');

-- Вигрузка 1С (service_role): без назв — назви лишаються.
reset role;
select set_config('request.jwt.claims', '{"role": "service_role"}', true);
select set_config('role', 'service_role', true);
select set_config('t.up4', stock_upload_begin('stock.csv', 'csv')::text, true);
select stock_upload_chunk(current_setting('t.up4')::bigint, '[{"barcode": "4820000000001", "article": "", "q": {"02": 9}}]');
select is((stock_upload_commit(current_setting('t.up4')::bigint, '{02}', true) ->> 'stores')::int, 1, 'service_role завантажує');
select is((select name from stock where barcode = '4820000000001'), 'Товар 1, з комою', 'CSV без назв: назва лишилась');
select is((select (q ->> '02')::int from stock where barcode = '4820000000001'), 9, 'CSV: кількість оновлена');
select is((select by_uid from stock_uploads where id = current_setting('t.up4')::bigint), 'service:1c', 'хто завантажив: service:1c');
reset role;

-- ===================== Черга друку (pg_cron) =====================
insert into devices (uid, shop_id, name, approved_by) values ('pcM', '22', 'M', 'adm22');
insert into print_jobs (id, agent_id, printer, shop_id, by_uid, status, data, attempts, started_at, done_at, created_at) values
  ('00000000-0000-0000-0000-0000000000a1', 'pcM', 'G', '22', 'emp22', 'printing', '\x01', 1, now() - interval '3 min', null, now()),
  ('00000000-0000-0000-0000-0000000000a2', 'pcM', 'G', '22', 'emp22', 'printing', '\x01', 2, now() - interval '3 min', null, now()),
  ('00000000-0000-0000-0000-0000000000a3', 'pcM', 'G', '22', 'emp22', 'printing', '\x01', 1, now() - interval '1 min', null, now()),
  ('00000000-0000-0000-0000-0000000000a4', 'pcM', 'G', '22', 'emp22', 'done', '\x01', 1, null, now() - interval '8 days', now() - interval '8 days');
select app.print_jobs_maintain();
select is((select status from print_jobs where id = '00000000-0000-0000-0000-0000000000a1'), 'queued', 'зависле > 2 хв — знову в черзі');
select is((select status from print_jobs where id = '00000000-0000-0000-0000-0000000000a2'), 'error', 'зависле вдруге — error');
select is((select status from print_jobs where id = '00000000-0000-0000-0000-0000000000a3'), 'printing', 'друкується < 2 хв — не чіпаємо');
select is((select count(*)::int from print_jobs where id = '00000000-0000-0000-0000-0000000000a4'), 0, 'done старше 7 днів — видалено');
select isnt((select jobid from cron.job where jobname = 'print-jobs-maintain'), null, 'pg_cron: щохвилини');

-- ===================== «Працювати як у магазині» =====================
select tests.login('sup');
select set_config('request.headers', '{"x-act-shop": "62"}', true);
select is(acting_shop(), '62', 'sup працює як у ЧО 62');
select tests.login('emp22');
select is(acting_shop(), '22', 'співробітник заголовком магазин не змінює');
reset role;
select is((select shop_id from users where uid = 'sup'), '1', 'users.shop_id у sup не змінився');

-- ===================== Новинки й акції =====================
select tests.login('stocker');
select is(publish_product_highlights('new',
  '[{"barcode":"0012345678901","article":"A1","name":"Гра"}]'), 1, 'адмін публікує новинки');
select is(publish_product_highlights('promo',
  '[{"barcode":"0012345678901","article":"A1","name":"Гра","promo_price":199.50},
    {"article":"EXPIRED","name":"Минуле","ends_on":"2000-01-01"},
    {"article":"FUTURE","name":"Майбутнє","starts_on":"2099-01-01"}]'), 3, 'адмін публікує окремий список акцій');
select is(tests.rows($q$select publish_product_highlights('promo',
  '[{"article":"BAD","name":"Дублікат"},{"article":"BAD","name":"Дублікат"}]')$q$),
  -1, 'дублікати блокують публікацію');

select tests.login('emp22');
select is((select count(*)::int from list_product_highlights('promo')), 1, 'консультант бачить лише чинні акції після невдалого імпорту');
select is((select count(*)::int from product_highlights_for('0012345678901', '')),
  2, 'скан повертає обидві позначки');
select is((select count(*)::int from product_highlights_for('', 'a1')),
  2, 'пошук артикула не залежить від регістру');
select is(tests.rows($q$select publish_product_highlights('new',
  '[{"article":"NEW","name":"Товар"}]')$q$), -1, 'консультант не публікує');
select is(tests.rows($q$delete from product_highlights$q$), -1, 'прямий запис заборонено');
select tests.login('new22');
select is((select count(*)::int from list_product_highlights('new')), 0, 'непідтверджений працівник не бачить список');
select tests.login('emp22', 'foreign');
select is((select count(*)::int from list_product_highlights('new')), 0, 'чужий Firebase проєкт не бачить список');
reset role;

-- ===================== Новинки з сайту (pg_net + pg_cron) =====================
select is(app.site_novelties_publish('{"data":{"products":{"items":[
  {"external_id":"ME 1","name":"Велосипед"},{"external_id":"me 1","name":"Дубль"},
  {"external_id":"","name":"Без артикула"},{"external_id":"ME 2","name":"Самокат"}]}}}'),
  2, 'новинки з сайту: повтор артикула й порожній артикул пропущено');
select is((select count(*)::int from product_highlights where kind = 'new' and barcode = ''), 2, 'новинки з сайту — за артикулом, без штрихкоду');
select is((select count(*)::int from product_highlights where kind = 'promo'), 3, 'акції новинки з сайту не чіпають');
select is(tests.rows($q$select app.site_novelties_publish('{"data":{"products":{"items":[]}}}')$q$),
  -1, 'порожній список на сайті не стирає новинки');
select is(tests.rows($q$select app.site_novelties_publish('<html>')$q$), -1, 'сайт відповів не JSON — помилка');
select is(tests.rows($q$select app.site_novelties_publish('{"data":{"products":{"total_count":5,"items":[{"external_id":"X","name":"Один"}]}}}')$q$),
  -1, 'сайт віддав не всі новинки — список не міняємо');
select is((select count(*)::int from product_highlights where kind = 'new'), 2, 'неповна відповідь новинки не стирає');
select ok((select prosrc like '%category_id:{eq:"551"}%' from pg_proc where oid = 'app.site_novelties_request(text)'::regprocedure),
  'новинки — категорія сайту 551 («novinki»)');
select ok((select prosrc like '%regular_price{value}%' from pg_proc where oid = 'app.site_novelties_request(text)'::regprocedure), 'питаємо в сайту й стару ціну');
select app.site_novelties_publish('{"data":{"products":{"items":[
  {"external_id":"S1","name":"Б","created_at":"2026-12-02 07:10:50","price_range":{"minimum_price":{"regular_price":{"value":499},"final_price":{"value":345.5}}}},
  {"external_id":"S2","name":"В","created_at":"2026-12-24 07:08:12","price_range":{"minimum_price":{"regular_price":{"value":1149},"final_price":{"value":1149}}}},
  {"external_id":"S3","name":"А"}]}}}');
select tests.login('emp22');
select is((select string_agg(article, ',') from list_product_highlights('new')), 'S1,S2,S3', 'новинки: без вибору — порядок сайту');
select is((select string_agg(article, ',') from list_product_highlights('new', '', 0, 'added')), 'S2,S1,S3', 'спершу найновіші, без дати — в кінці');
select is((select string_agg(article, ',') from list_product_highlights('new', '', 0, 'cheap')), 'S1,S2,S3', 'спершу дешевші, без ціни — в кінці');
select is((select string_agg(article, ',') from list_product_highlights('new', '', 0, 'expensive')), 'S2,S1,S3', 'спершу дорожчі, без ціни — в кінці');
select is((select string_agg(article, ',') from list_product_highlights('new', p_price_from => 345.5, p_price_to => 1000)), 'S1', 'ціна від і до, межі входять');
select is((select string_agg(article || ':' || coalesce(site_old_price::text, '-'), ',' order by article) from list_product_highlights('new')), 'S1:499,S2:-,S3:-', 'стара ціна — лише коли є знижка');
select is((select string_agg(article, ',') from list_product_highlights('new', p_price_from => 346)), 'S2', 'лише від; без ціни — не показуємо');
select is((select string_agg(article, ',') from list_product_highlights('new', p_price_to => 1149)), 'S1,S2', 'лише до');
select is((select lo || '-' || hi from product_highlight_prices('new')), '345.5-1149', 'межі ціни новинок');
select ok(not has_function_privilege('anon', 'public.product_highlight_prices(text)', 'execute'), 'анонім меж ціни не бачить');
select is((select string_agg(article, ',') from list_product_highlights('new', '', 0, 'oldest')), 'S1,S2,S3', 'спершу старі');
select is((select string_agg(article, ',') from list_product_highlights('new', '', 0, 'name')), 'S3,S1,S2', 'за назвою');
reset role;
insert into app.site_novelties_sync (requested_by, request_id) values ('cron', -42);
insert into net._http_response (id, status_code, content, timed_out, created)
values (-42, 200, '{"data":{"products":{"items":[{"external_id":"ME 3","name":"Гойдалка"}]}}}', false, now());
select app.site_novelties_apply();
select is((select published from app.site_novelties_sync where request_id = -42), 1, 'pg_cron розбирає відповідь сайту');
select is((select count(*)::int from product_highlights where kind = 'new'), 1, 'список новинок замінено свіжим');
insert into app.site_novelties_sync (requested_by, request_id, requested_at) values ('cron', -43, now() - interval '5 minutes');
select app.site_novelties_apply();
select is((select error from app.site_novelties_sync where request_id = -43), 'Сайт не відповів', 'без відповіді 2 хв — помилка');
select is((select count(*)::int from product_highlights where kind = 'new'), 1, 'помилка сайту не стирає новинки');
select tests.login('stocker');
select is((select error from site_novelties_status()), 'Сайт не відповів', 'адмін бачить стан останньої синхронізації');
select isnt((select last_ok_at from site_novelties_status()), null, 'і коли список востаннє оновився');
select tests.login('emp22');
select is(tests.rows($q$select refresh_site_novelties()$q$), -1, 'консультант не оновлює новинки');
select is(tests.rows($q$select * from site_novelties_status()$q$), -1, 'консультант не бачить стан синхронізації');
reset role;
select isnt((select jobid from cron.job where jobname = 'site-novelties-request'), null, 'pg_cron: новинки з сайту двічі на день');
select ok(not has_function_privilege('authenticated', 'app.site_novelties_publish(text)', 'execute'), 'напряму записати новинки з сайту — ні');

-- ===================== Повна копія каталогу сайту (pg_net + pg_cron) =====================
insert into app.site_catalog_run (started_by) values ('test');
select is(app.site_catalog_save_page((select max(id) from app.site_catalog_run),
  '{"data":{"products":{"total_count":3,"page_info":{"total_pages":1},"items":[
    {"id":1,"url_key":"lego-1","external_id":"L1","name":"Лего","price_range":{"v":1}},
    {"id":1,"url_key":"lego-1","external_id":"L1","name":"Лего (дубль)","price_range":{"v":1}},
    {"id":2,"url_key":"bike","external_id":"","name":"Велосипед"},
    {"id":3,"url_key":"","name":"Без адреси"}]}}}'),
  2, 'каталог: сторінка списку — дубль id і товар без адреси пропущено');
select is((select total_pages from app.site_catalog_run order by id desc limit 1), 1, 'кількість сторінок — з першої відповіді');
update public.site_catalog set updated_at = '2026-01-01';
select app.site_catalog_save_page((select max(id) from app.site_catalog_run),
  '{"data":{"products":{"items":[{"id":1,"url_key":"lego-1","external_id":"L1","name":"Лего","price_range":{"v":2}},
    {"id":2,"url_key":"bike","external_id":"","name":"Велосипед"}]}}}');
select ok((select updated_at > '2026-01-02' from public.site_catalog where id = 1), 'змінилась ціна — застосунки заберуть товар');
select is((select updated_at from public.site_catalog where id = 2), '2026-01-01'::timestamptz, 'без змін — updated_at той самий');
select is(tests.rows($q$select app.site_catalog_save_page(1, '<html>')$q$), -1, 'каталог: сайт відповів не JSON — помилка');
select is(tests.rows($q$select app.site_catalog_save_page(1, '{"errors":[{"message":"x"}]}')$q$), -1, 'каталог: без списку — помилка');

select is(app.site_catalog_save_details('{"data":{"products":{"items":[
  {"id":1,"description":{"html":"<p>Опис</p>"},"specifications":[{"code":"age","label":"Вік","value":"6+"}]}]}}}'),
  1, 'повна картка збережена');
select is((select details -> 'description' ->> 'html' from public.site_catalog where id = 1), '<p>Опис</p>', 'опис у details, без id');
select ok((select details_at is not null and not details ? 'id' from public.site_catalog where id = 1), 'час картки записано');
select app.site_catalog_save_page((select max(id) from app.site_catalog_run),
  '{"data":{"products":{"items":[{"id":1,"url_key":"lego-new","external_id":"L1","name":"Лего","price_range":{"v":2}}]}}}');
select is((select details from public.site_catalog where id = 1), null, 'нова адреса товару — картку беремо заново');

-- Категорії: дерево → плоский список «адреса → uid»; підозріло короткий список не міняє наявний.
select is(app.site_catalog_save_categories(jsonb_build_object('data', jsonb_build_object('categories', jsonb_build_object('items',
  jsonb_build_array(jsonb_build_object('uid', 'Mg==', 'name', 'Корінь', 'url_path', null, 'children',
    (select jsonb_agg(jsonb_build_object('uid', encode(convert_to(g::text, 'UTF8'), 'base64'), 'name', 'К' || g,
       'url_path', 'kat-' || g, 'children', jsonb_build_array(jsonb_build_object('uid', '!!', 'url_path', 'bad'))))
       from generate_series(10, 129) g))))))::text),
  120, 'категорії: дерево розгорнуто, корінь без адреси й зіпсований uid пропущено');
select is((select id from site_catalog_categories where url_path = 'kat-27'), 27, 'uid категорії → id (base64)');
select is(tests.rows($q$select app.site_catalog_save_categories('{"data":{"categories":{"items":[{"uid":"MzA=","url_path":"igrushki"}]}}}')$q$),
  -1, 'одна категорія замість сотень — список не міняємо');
select is((select count(*)::int from site_catalog_categories), 120, 'категорії лишились');

-- Повний обхід прибирає зняті з сайту; неповний — ні.
update public.site_catalog set seen_run = 0;
insert into app.site_catalog_run (started_by) values ('cron');
insert into app.site_catalog_req (run_id, kind, page, request_id)
values ((select max(id) from app.site_catalog_run), 'page', 1, -60);
insert into net._http_response (id, status_code, content, timed_out, created)
values (-60, 200, '{"data":{"products":{"total_count":1,"page_info":{"total_pages":1},"items":[
  {"id":2,"url_key":"bike","external_id":"","name":"Велосипед"}]}}}', false, now());
select app.site_catalog_tick();
select is((select count(*)::int from public.site_catalog), 1, 'повний обхід: знятий із сайту товар прибрано');
select is((select removed from app.site_catalog_run order by id desc limit 1), 1, 'скільки прибрано — у звіті обходу');

insert into public.site_catalog (id, url_key, summary) values (5, 'old', '{}');
insert into app.site_catalog_run (started_by) values ('cron');
insert into app.site_catalog_req (run_id, kind, page, request_id)
values ((select max(id) from app.site_catalog_run), 'page', 1, -61);
insert into net._http_response (id, status_code, content, timed_out, created)
values (-61, 200, '{"data":{"products":{"total_count":100,"page_info":{"total_pages":1},"items":[
  {"id":2,"url_key":"bike","external_id":"","name":"Велосипед"}]}}}', false, now());
select app.site_catalog_tick();
select is((select count(*)::int from public.site_catalog), 2, 'урізана відповідь сайту (1 зі 100) каталог не стирає');
select ok((select error like 'Неповний обхід%' from app.site_catalog_run order by id desc limit 1), 'неповний обхід — помилка в звіті');

insert into app.site_catalog_run (started_by) values ('cron');
insert into app.site_catalog_req (run_id, kind, page, request_id, requested_at)
values ((select max(id) from app.site_catalog_run), 'page', 7, -62, now() - interval '10 minutes');
select app.site_catalog_tick();
select is((select error from app.site_catalog_req where request_id = -62), 'Сайт не відповів', 'сторінка без відповіді — помилка');
select is((select attempt from app.site_catalog_req where page = 7 and finished_at is null), 2, 'і запит повторено');
update app.site_catalog_run set finished_at = now() where finished_at is null;
update app.site_catalog_req set finished_at = now() where finished_at is null;

select tests.login('emp22');
select is((select count(*)::int from site_catalog), 2, 'працівник бачить каталог');
select is(tests.rows($q$insert into site_catalog (id, url_key, summary) values (9, 'x', '{}')$q$), -1, 'працівник не пише в каталог');
select is(tests.rows($q$select * from site_catalog_status()$q$), -1, 'консультант не бачить стан копії каталогу');
select is((select count(*)::int from site_catalog_changes(null, null, 1)), 1, 'зміни каталогу — сторінками');
select is((select count(*)::int from site_catalog_changes(
  (select updated_at from site_catalog order by updated_at, id limit 1),
  (select id from site_catalog order by updated_at, id limit 1), 10)), 1, 'наступна сторінка — після (час, id), без повторів');
select is(cardinality(site_catalog_ids()), 2, 'усі id каталогу — щоб прибрати зняті з сайту');
select is((select count(*)::int from site_catalog_categories), 120, 'працівник бачить категорії каталогу');
select tests.login('new22');
select is((select count(*)::int from site_catalog), 0, 'непідтверджений працівник каталогу не бачить');
select is((select count(*)::int from site_catalog_changes(null, null, 10)), 0, 'непідтверджений не забирає зміни каталогу');
select tests.login('emp22', 'foreign');
select is((select count(*)::int from site_catalog), 0, 'чужий Firebase проєкт каталогу не бачить');
select tests.login('stocker');
select is((select products from site_catalog_status()), 2, 'адмін залишків бачить, скільки товарів у копії');
reset role;
select isnt((select jobid from cron.job where jobname = 'site-catalog-start'), null, 'pg_cron: нічний обхід сайту');
select isnt((select jobid from cron.job where jobname = 'site-catalog-tick'), null, 'pg_cron: крок обходу щохвилини');
select ok(not has_function_privilege('authenticated', 'app.site_catalog_save_page(bigint, text)', 'execute'), 'напряму записати каталог — ні');

-- Server-generated audit: only an approved network admin may read it, and no
-- authenticated client can write or erase events.
select tests.login('emp22');
select set_config('request.headers', '{"x-forwarded-for":"198.51.100.2"}', true);
select tests.run($q$update users set name = 'Audit check' where uid = 'emp22'$q$);
select is((select count(*)::int from security_events), 0, 'employees cannot read security events');
select tests.login('adm22');
select is((select count(*)::int from security_events), 0, 'shop admins cannot read security events');
select tests.login('sup', 'foreign');
select is((select count(*)::int from security_events), 0, 'foreign issuer cannot read security events');
select tests.login('sup');
select is((select count(*)::int from security_events
           where action = 'account.profile_changed' and target = 'emp22' and by_uid = 'emp22' and ip is null),
          1, 'server records the actor and ignores the client-supplied IP');
select is(tests.rows($q$insert into security_events(action, target) values ('session.allowed', 'emp22')$q$),
          -1, 'client cannot forge a security event');
select is(tests.rows($q$delete from security_events$q$), -1, 'client cannot erase security events');
reset role;

-- Device enrollment must be approved before a challenge can be issued.
select is(app.request_device_enrollment('emp22', 1, decode('04' || repeat('01', 64), 'hex'), '192.0.2.1'),
  'pending', 'first device waits for an administrator');
select is(app.issue_device_challenge('emp22', 1, decode(repeat('aa', 32), 'hex')),
  null::bigint, 'pending device cannot request a challenge');
select tests.login('emp22');
select is((select count(*)::int from device_access), 0, 'employee cannot see device IP');
select is(decide_device_access(gen_random_uuid(), 'approve'), false, 'employee cannot approve a device');
select tests.login('adm22');
select is((select count(*)::int from device_access), 0, 'shop admin cannot see device IP');
select tests.login('sup');
select is((select request_ip from device_access where uid = 'emp22'), '192.0.2.1', 'network admin sees the gateway IP');
select ok(decide_device_access((select id from device_access where uid = 'emp22'), 'approve'),
  'network admin approves the exact key');
reset role;
select isnt(app.issue_device_challenge('emp22', 1, decode(repeat('aa', 32), 'hex')),
  null::bigint, 'approved device can request a challenge');
-- This privileged test call stands in for a successful Rust signature check.
select set_config('tests.old_device_session',
  app.finish_device_challenge('emp22', 1, decode(repeat('aa', 32), 'hex'), '192.0.2.2')::text, true);
select ok(app.device_session_valid('emp22', 1, current_setting('tests.old_device_session')::uuid), 'first session is active');
insert into app.device_required values ('emp22'), ('emp62');
select set_config('request.headers', '{}', true);
select tests.login('emp22');
select is(app.firebase_ok(), false, 'pilot account cannot use Firebase token alone');
select is((select uid from device_login_profile()), 'emp22', 'pilot account can read its own enrollment profile');
select is((select count(*)::int from stock), 0, 'pilot account without device session cannot read stock');
select set_config('request.headers', jsonb_build_object('x-device-session', current_setting('tests.old_device_session'))::text, true);
select is(app.firebase_ok(), true, 'active Android session authorizes a request for the same account');
select tests.login('emp62');
select is(app.firebase_ok(), false, 'active session cannot be reused by another Firebase account');
reset role;
select is(app.request_device_enrollment('emp22', 1, decode('04' || repeat('02', 64), 'hex'), '192.0.2.3'),
  'pending', 'second key still awaits approval');
select ok(app.device_session_valid('emp22', 1, current_setting('tests.old_device_session')::uuid),
  'pending replacement does not interrupt the existing session');
select tests.login('sup', 'foreign');
select is((select count(*)::int from device_access), 0, 'foreign issuer cannot read device information');
select tests.login('sup');
select is((select last_ip from device_access where uid = 'emp22' and status = 'approved'), '192.0.2.2',
  'network admin sees the verified session IP');
select ok(decide_device_access((select id from device_access where uid = 'emp22' and status = 'pending'), 'approve'),
  'network admin approves the replacement');
reset role;
select is(app.device_session_valid('emp22', 1, current_setting('tests.old_device_session')::uuid), false,
  'replacement revokes the old session');
select tests.login('emp22');
select is(app.firebase_ok(), false, 'protected API rejects the revoked device session');
select tests.login('sup');
select ok(decide_device_access((select id from device_access where uid = 'emp22' and status = 'approved'), 'block'),
  'network admin can block an approved key');
reset role;
select is(app.request_device_enrollment('emp22', 1, decode('04' || repeat('02', 64), 'hex'), '192.0.2.4'),
  'blocked', 'blocked key cannot re-enroll from a different IP');

-- ===================== Запити на скидання пароля =====================
reset role;
select set_config('request.headers', '{}', true);
delete from app.device_required;
update users set phone = '+380671234567' where uid = 'emp22';
update users set phone = '+380671234568' where uid = 'emp62';
select tests.anon();
select is(request_password_reset('+380671234567', '22'), 'ok', 'анонім створює запит із номером і магазином');
select is(request_password_reset('+380671234567', '22'), 'too_soon', 'повторний запит на номер за 10 хв не створюється');
select is(request_password_reset('0671234567', '22'), 'bad_phone', 'номер не у форматі +380XXXXXXXXX');
select is(request_password_reset('+380671234569', '999'), 'bad_shop', 'неіснуючий магазин');
select is(request_password_reset('+380500000000', '22'), 'ok', 'невідомий номер — та сама відповідь (номери не перебрати)');
select is(request_password_reset('+380671234568', '22'), 'ok', 'запит на співробітника ЧО 62 від імені ЧО 22');
select ok(tests.no($$select * from password_requests$$), 'анонім не читає запити');
select ok(tests.no($$insert into password_requests (phone, shop_id) values ('+380671111111', '22')$$), 'анонім не пише в таблицю напряму');

select tests.login('emp22');
select ok(tests.no($$select * from password_requests$$), 'співробітник не бачить запитів');
select is((select count(*)::int from password_requests_for('22')), 0, 'співробітник не отримує список');
select tests.login('adm62');
select ok(tests.no($$select * from password_requests where shop_id = '22'$$), 'адмін ЧО 62 не бачить запитів ЧО 22');
select throws_ok(format('select password_reset_target(%L)', (select id from password_requests where phone = '+380671234567')),
  '42501', null, 'адмін ЧО 62 не скидає пароль у ЧО 22');
select tests.login('adm22');
select is((select count(*)::int from password_requests where shop_id = '22'), 3, 'адмін ЧО 22 бачить запити свого магазину');
select is((select name from password_requests_for('22') where phone = '+380671234567'), (select name from users where uid = 'emp22'), 'у списку — ім’я з анкети');
select is(password_reset_target((select id from password_requests where phone = '+380671234567')), 'emp22', 'адмін ЧО 22 скидає пароль свого співробітника');
select throws_ok(format('select password_reset_target(%L)', (select id from password_requests where phone = '+380671234568')),
  'P0002', null, 'співробітника іншого магазину не скинути, навіть якщо запит у своєму');
select throws_ok(format('select password_reset_target(%L)', (select id from password_requests where phone = '+380500000000')),
  'P0002', null, 'невідомий номер — нікого скидати');
select lives_ok(format('select password_reset_finish(%L)', (select id from password_requests where phone = '+380671234567')),
  'скидання закриває запит');
select is((select status from password_requests where phone = '+380671234567'), 'done', 'запит закрито');
select throws_ok(format('select password_reset_target(%L)', (select id from password_requests where phone = '+380671234567')),
  'P0001', null, 'закритий запит удруге не скинути');
select ok(tests.ok($$update password_requests set status = 'rejected', done_by = 'adm22', done_at = now() where phone = '+380500000000'$$),
  'адмін відхиляє запит свого магазину');
select ok(tests.no($$update password_requests set status = 'done', done_by = 'adm22' where phone = '+380500000000'$$),
  'адмін не ставить «done» в обхід скидання');
select tests.login('emp22');
select is((select must_change_password from users where uid = 'emp22'), true, 'після скидання — треба змінити пароль');
select ok(tests.no($$update users set must_change_password = false where uid = 'emp22'$$), 'позначку не зняти напряму');
select tests.login('emp62');
select lives_ok('select password_changed()', 'чужий виклик нічого не ламає');
select tests.login('emp22');
select is((select must_change_password from users where uid = 'emp22'), true, 'чужий виклик не знімає позначку emp22');
select lives_ok('select password_changed()', 'співробітник повідомляє, що змінив пароль');
select is((select must_change_password from users where uid = 'emp22'), false, 'позначку знято');
select tests.anon();
select throws_ok('select password_changed()', '42501', null, 'анонім не викликає');

select tests.login('sup');
select is((select count(*)::int from admin_log where action = 'passwordReset' and target = 'emp22'), 1, 'скидання — у журналі дій');

-- ===================== Посади й колектив магазину =====================
reset role;
select set_config('request.headers', '{}', true);
delete from app.device_required;
select tests.login('emp22');
select ok(tests.no($$update users set job_title = 'manager' where uid = 'emp22'$$), 'співробітник не ставить собі посаду');
select tests.login('adm62');
select ok(tests.no($$update users set job_title = 'senior' where uid = 'emp22'$$), 'адмін ЧО 62 не ставить посаду в ЧО 22');
select tests.login('adm22');
select ok(tests.no($$update users set job_title = 'boss' where uid = 'emp22'$$), 'невідома посада не пройде');
select is(tests.run($$update users set job_title = 'senior' where uid = 'emp22'$$), 1, 'адмін ЧО 22 ставить посаду співробітнику');
select lives_ok($$update users set job_title = 'manager' where uid = 'adm22'$$, 'адмін ставить посаду собі');
select tests.login('emp22');
select is((select count(*)::int from shop_team()), 2, 'співробітник бачить колектив: лише підтверджених свого магазину');
select is((select job_title from shop_team() where uid = 'emp22'), 'senior', 'у колективі — посада');
select is((select admin from shop_team() where uid = 'adm22'), true, 'у колективі видно адміна');
select ok(not exists (select 1 from shop_team() where uid in ('new22', 'emp62')), 'без непідтверджених і чужих');
select tests.login('new22');
select throws_ok('select * from shop_team()', '42501', null, 'непідтверджений колектив не бачить');
select tests.login('sup');
select set_config('request.headers', '{"x-act-shop":"22"}', true);
select is((select count(*)::int from shop_team()), 2, 'адмін мережі бачить колектив магазину, в якому працює');
select set_config('request.headers', '{}', true);
select tests.anon();
select throws_ok('select * from shop_team()', '42501', null, 'анонім не бачить колектив');

-- ===================== Журнал дій свого магазину =====================
reset role;
select set_config('request.headers', '{}', true);
delete from app.device_required;
insert into admin_log (by_uid, action, target, shop_id) values ('sup', 'approve', 'new62', '62'), ('sup', 'approve', 'new22', '22');
select tests.login('adm22');
select ok(tests.ok($$select * from admin_log where shop_id = '22'$$), 'адмін ЧО 22 читає журнал свого магазину');
select ok(tests.no($$select * from admin_log where shop_id = '62'$$), 'адмін ЧО 22 не читає журнал ЧО 62');
select ok(tests.ok($$insert into admin_log (action, target, shop_id) values ('disable', 'new22', '22')$$), 'адмін пише про свій магазин');
select ok(tests.no($$insert into admin_log (action, target, shop_id) values ('disable', 'new62', '62')$$), 'адмін не пише в журнал чужого магазину');
select tests.login('emp22');
select ok(tests.no($$select * from admin_log where shop_id = '22'$$), 'співробітник журнал не читає');
select tests.login('sup');
select ok(tests.ok($$select * from admin_log where shop_id = '62'$$), 'адмін мережі читає весь журнал');

-- ===================== Блокування співробітника й «Останній вхід» =====================
select tests.login('adm22');
select ok(tests.ok($$update users set blocked = true, approved = false, admin = false where uid = 'emp22'$$), 'адмін ЧО 22 блокує свого співробітника');
select ok(tests.no($$update users set blocked = true where uid = 'emp22'$$), 'заблокований не може лишатися підтвердженим');
select ok(tests.no($$update users set blocked = true, approved = false where uid = 'emp62'$$), 'адмін ЧО 22 не блокує чужого');
select ok(tests.no($$update users set blocked = true, approved = false where uid = 'adm22'$$), 'себе не блокують');
select tests.login('emp22');
select ok(tests.no($$update users set blocked = true, approved = false where uid = 'new22'$$), 'співробітник не блокує');
select tests.login('sup');
select ok(tests.no($$update users set blocked = true, approved = false where uid = 'adm62'$$), 'адмін мережі без посади не блокує');

reset role;
update users set blocked = true where uid = 'new22';
select tests.login('new22');
select ok(tests.no($$update users set shop_id = '62', shop = 'ЧО 62' where uid = 'new22'$$), 'заблокований не переходить в інший магазин');
select ok(tests.no($$update users set blocked = false where uid = 'new22'$$), 'заблокований не розблоковує себе');
select tests.login('adm22');
select ok(tests.no($$update users set approved = true where uid = 'new22'$$), 'заблокованого не підтвердити без розблокування');
select ok(tests.ok($$update users set blocked = false, approved = true, approved_by = 'adm22', changed_at = now() where uid = 'new22'$$), 'адмін розблоковує й підтверджує');

reset role;
insert into security_events (by_uid, action, target, outcome) values
  ('emp22', 'session.allowed', 'emp22', 'ok'), ('emp62', 'session.allowed', 'emp62', 'ok');
select tests.login('adm22');
select is(tests.rows($$select * from staff_last_seen(array['emp22', 'emp62']) where seen_at is not null$$), 1, 'адмін ЧО 22 бачить останній вхід лише своїх');
select tests.login('sup');
select is(tests.rows($$select * from staff_last_seen(array['emp22', 'emp62']) where seen_at is not null$$), 2, 'адмін мережі бачить останній вхід усіх');
select tests.login('emp22');
select is(tests.rows($$select * from staff_last_seen(array['emp22'])$$), 0, 'співробітник останніх входів не бачить');
select tests.anon();
select throws_ok($$select * from staff_last_seen(array['emp22'])$$, '42501', null, 'анонім не викликає staff_last_seen');
-- ===================== Прив'язка до телефону для всієї мережі =====================
reset role;
select set_config('request.headers', '{}', true);
delete from app.device_required;
select is(app.device_label(E'  Samsung SM-A525F\n\t, Android 14  '), 'Samsung SM-A525F , Android 14', 'назва телефону без керівних символів');
select is(char_length(app.device_label(repeat('x', 500))), 80, 'назва телефону не довша 80');
select is(app.device_label(E'\n '), null, 'порожня назва — null');

select is(app.request_device_enrollment('emp62', 1, decode('04' || repeat('03', 64), 'hex'), '192.0.2.10'),
  'pending', 'новий телефон чекає на підтвердження');
select app.label_device_enrollment('emp62', 1, decode('04' || repeat('03', 64), 'hex'), 'Samsung SM-A525F, Android 14');
select tests.login('sup');
select is((select device from device_access where uid = 'emp62' and status = 'pending'), 'Samsung SM-A525F, Android 14',
  'адмін мережі бачить модель телефону в заявці');
select is((select enforced from device_access where uid = 'emp62' and status = 'pending'), false,
  'поки перемикач вимкнено, прив''язка не обов''язкова');
select ok(decide_device_access((select id from device_access where uid = 'emp62' and status = 'pending'), 'approve'),
  'адмін мережі підтверджує телефон');
reset role;
select isnt(app.issue_device_challenge('emp62', 1, decode(repeat('bb', 32), 'hex')), null::bigint, 'телефон отримує виклик');
select set_config('tests.s62',
  app.finish_device_challenge('emp62', 1, decode(repeat('bb', 32), 'hex'), '203.0.113.7')::text, true);
select app.label_device_session('emp62', 1, current_setting('tests.s62')::uuid, 'Samsung SM-A525F, Android 15, 3.3.22');
select app.label_device_session('emp22', 1, current_setting('tests.s62')::uuid, 'Підробка');
select is((select count(*)::int from security_events where action = 'session.allowed' and by_uid = 'emp62' and outcome like 'device_verified:%'), 1,
  'перший вхід телефону записано');

-- Повторне підтвердження з того самого IP протягом години — без нового запису; з нового IP — запис.
select app.issue_device_challenge('emp62', 1, decode(repeat('cc', 32), 'hex'));
select app.finish_device_challenge('emp62', 1, decode(repeat('cc', 32), 'hex'), '203.0.113.7');
select is((select count(*)::int from security_events where action = 'session.allowed' and by_uid = 'emp62' and outcome like 'device_verified:%'), 1,
  'підтвердження кожні 30 с не засмічує журнал');
select app.issue_device_challenge('emp62', 1, decode(repeat('dd', 32), 'hex'));
select set_config('tests.s62',
  app.finish_device_challenge('emp62', 1, decode(repeat('dd', 32), 'hex'), '198.51.100.9')::text, true);
select is((select count(*)::int from security_events where action = 'session.allowed' and by_uid = 'emp62' and outcome like 'device_verified:%'), 2,
  'вхід з нового IP записано');
select is((select device from security_events where action = 'session.allowed' and by_uid = 'emp62' order by id desc limit 1),
  'Samsung SM-A525F, Android 15, 3.3.22', 'у записі входу — модель телефону');

update users set phone = '' where uid = 'emp62';
update app.device_policy set enforce_all = true;
insert into app.device_exempt (uid, reason) values ('sup', 'вебадмінка в браузері');

select tests.login('emp62');
select is(app.firebase_ok(), false, 'обов''язкова прив''язка: пароль без телефону не дає доступу');
select is((select count(*)::int from stock), 0, 'з чужого пристрою залишки не читаються');
select set_config('request.headers', '{"x-device-session":"not-a-uuid"}', true);
select is(app.firebase_ok(), false, 'зіпсований заголовок сесії — немає доступу');
select set_config('request.headers', jsonb_build_object('x-device-session', current_setting('tests.s62'))::text, true);
select is(app.firebase_ok(), true, 'з підтвердженого телефону доступ є');
select ok((select count(*) from stock) > 0, 'з підтвердженого телефону залишки читаються');
select tests.run($q$update users set name = 'Іра Т.' where uid = 'emp62'$q$);
select tests.login('emp22');
select is(app.firebase_ok(), false, 'чужа сесія телефону не підходить іншому обліковому запису');
select tests.login('new22');
select is(app.firebase_ok(), true, 'непідтверджений співробітник реєструється без телефону');
select tests.login('pc22');
select is(app.firebase_ok(), true, 'ПК з «ЧудоСкан Друк» не зачіпається');
select set_config('request.headers', '{}', true);
select tests.login('adm22');
select is(app.firebase_ok(), false, 'адмін магазину теж лише з телефону');
select tests.login('sup');
select is(app.firebase_ok(), true, 'виняток з Dashboard (вебадмінка) працює');
select is((select host(ip) from security_events where action = 'account.profile_changed' and target = 'emp62'
           order by id desc limit 1), '198.51.100.9', 'дія співробітника — з IP телефону, який бачив шлюз');
select is((select device from security_events where action = 'account.profile_changed' and target = 'emp62'
           order by id desc limit 1), 'Samsung SM-A525F, Android 15, 3.3.22', 'дія співробітника — з моделлю телефону');
select is((select last_ip from device_access where uid = 'emp62' and status = 'approved'), '198.51.100.9',
  'останній IP телефону');
select is((select enforced from device_access where uid = 'emp62' and status = 'approved'), true,
  'видно, що прив''язка обов''язкова');
select ok(tests.no($$insert into admin_log (action, ip) values ('x', '10.0.0.1')$$), 'IP у журналі клієнт не підробить');

-- Тригер admin_log бере IP із сесії телефону, а не із заголовків запиту.
select tests.login('emp62');
select set_config('request.headers', jsonb_build_object('x-device-session', current_setting('tests.s62'),
  'x-forwarded-for', '10.9.9.9')::text, true);
reset role;
insert into admin_log (by_uid, action, target) values ('emp62', 'origin-test', 'emp62');
select is((select host(ip) from admin_log where action = 'origin-test'), '198.51.100.9', 'журнал дій: IP із сесії телефону');
select is((select device from admin_log where action = 'origin-test'), 'Samsung SM-A525F, Android 15, 3.3.22',
  'журнал дій: модель телефону');
select set_config('request.headers', '{}', true);
insert into admin_log (by_uid, action, target) values ('emp62', 'origin-none', 'emp62');
select is((select ip from admin_log where action = 'origin-none'), null::inet, 'без сесії телефону IP порожній');
select set_config('tests.seen62', (select last_seen_at from app.device_bindings where uid = 'emp62')::text, true);
select tests.login('sup');
select is((select seen_at from staff_last_seen(array['emp62'])), current_setting('tests.seen62')::timestamptz,
  '«Останній вхід» — точний час останнього підтвердження телефону');
reset role;
-- М'який режим: шлюз питає, чи прив'язка обов'язкова.
select is(app.android_device_required('emp22'), true, 'enforce_all увімкнено — телефон обов''язковий');
select is(app.android_device_required('sup'), false, 'виняток — телефон не обов''язковий');
update app.device_policy set enforce_all = false;
delete from app.device_exempt;
select is(app.android_device_required('emp22'), false, 'enforce_all вимкнено — співробітник входить, телефон чекає підтвердження');
select ok(has_function_privilege('chudoscan_device_gateway', 'app.android_device_required(text)', 'execute'),
  'шлюз може спитати');
select ok(not has_function_privilege('authenticated', 'app.android_device_required(text)', 'execute'),
  'застосунок напряму — ні');
select ok(not has_function_privilege('anon', 'app.android_device_required(text)', 'execute'), 'анонім — ні');

-- ---------- Адмінка: посади, права, «Керівництво», журнал ----------
reset role;
insert into users (uid, name, approved, shop_id, job_title) values
  ('cons22', 'Консультант 22', true, '22', 'seller'), ('cash22', 'Касир 22', true, '22', 'cashier'), ('boss', 'Керівництво', true, '1', ''), ('mgr22', 'Керуюча 22', true, '22', 'manager');
select tests.login('cons22');
select is(my_permissions() @> array['scan','cart','print_single','offline'], true, 'консультант: скан, кошик, цінник, офлайн');
select is('cashier' = any(my_permissions()), true, 'консультант працює з касою');
select is('print_batch' = any(my_permissions()), false, 'консультант не друкує пакетом');
select tests.login('cash22');
select is(my_permissions() @> array['cashier','orders_issue'], true, 'касир: каса й видача замовлень');
select tests.login('adm22');
select is(my_permissions() @> array['shop_team','block_staff'], true, 'керуючий має право блокувати');

select ok(tests.no($$select set_staff_permission('cons22', 'print_batch', true)$$), 'індивідуальні зміни прав вимкнено');
select tests.login('cons22');
select is('print_batch' = any(my_permissions()), false, 'пакетний друк вимкнено');
select is('offline' = any(my_permissions()), true, 'офлайн доступний автоматично');
select ok(tests.no($$select set_staff_blocked('mgr22', true)$$), 'консультант не блокує керуючого');
select tests.login('mgr22');
select lives_ok($$select set_staff_blocked('cons22', true)$$, 'керуючий блокує співробітника свого магазину');
select lives_ok($$select set_staff_blocked('cons22', false)$$, 'керуючий відновлює доступ співробітнику');

-- «Керівництво»: ставить лише адмін мережі; бачить усіх і журнали, але нічого не змінює.
select tests.login('adm22');
select ok(tests.no($$select set_staff_access('boss', true, null)$$), 'адмін магазину не дає «Керівництво»');
select tests.login('boss');
select ok(tests.no($$update users set leadership = true where uid = 'boss'$$), 'сам собі «Керівництво» — ні');
select tests.login('sup');
select set_staff_access('boss', true, null);
select tests.login('boss');
select ok((select count(*) from users) >= 10, '«Керівництво» бачить співробітників усієї мережі');
select ok((select count(*) from admin_log) > 0, '«Керівництво» бачить журнал дій');
select ok(tests.no($$select set_staff_permission('cons22', 'cashier', true)$$), '«Керівництво» права не змінює');
select ok(tests.no($$update users set blocked = true where uid = 'cons22'$$), '«Керівництво» не блокує');
select ok(tests.no($$update users set approved = false where uid = 'cons22'$$), '«Керівництво» не знімає підтвердження');

-- Журнал своїх людей: керуюча — лише з дозволу адміна мережі й лише свого магазину.
select tests.login('mgr22');
select is((select count(*)::int from admin_log where shop_id = '22'), 0, 'без дозволу журнал магазину не видно');
select tests.login('sup');
select set_staff_access('mgr22', null, true);
select tests.login('mgr22');
select ok((select count(*) from admin_log where shop_id = '22') > 0, 'з дозволом — журнал свого магазину');
select is((select count(*)::int from admin_log where shop_id = '62'), 0, 'чужого магазину — ні');
select ok(not has_function_privilege('anon', 'public.my_permissions()', 'execute'), 'анонім — без прав');

-- ===================== Контроль безпеки з вебадмінки (20261130100000_security_control) =====================
reset role;
select set_config('request.headers', '{}', true);
delete from app.device_required;
delete from app.device_exempt;
update app.device_policy set enforce_all = false;

select tests.login('emp22');
select is((select count(*)::int from security_live()), 0, 'співробітник не бачить «Онлайн»');
select is((select count(*)::int from security_policy()), 0, 'співробітник не бачить стан прив''язки');
select ok(tests.no($$select set_device_required('emp62', true)$$), 'співробітник не вмикає прив''язку');
select tests.login('adm22');
select is((select count(*)::int from security_live()), 0, 'адмін магазину не бачить «Онлайн»');
select ok(tests.no($$select set_device_policy(true)$$), 'адмін магазину не вмикає прив''язку для мережі');
select ok(tests.no($$select set_device_exempt('adm22', true, 'сам собі')$$), 'адмін магазину не дає собі виняток');

select tests.login('sup');
select ok((select count(*) from security_live()) >= 5, 'адмін мережі бачить усіх співробітників');
select is((select count(*)::int from security_live() where uid = 'emp22' and bound is not null), 1, 'по кожному — чи є прив''язаний телефон');
select is((select required from security_live() where uid = 'emp62'), false, 'прив''язка ще не обов''язкова');
select set_device_required('emp62', true);
select is((select required from security_live() where uid = 'emp62'), true, 'обов''язкова для однієї людини');
select is((select count(*)::int from admin_log where action = 'device.required' and target = 'emp62'), 1, 'зміна — у журналі');
select ok(tests.no($$select set_device_required('sup', true)$$), 'собі з браузера — не можна (самоблокування)');

select set_device_policy(true);
select is((select enforce_all from security_policy()), true, 'прив''язка для всієї мережі ввімкнена');
select is((select me_exempt from security_policy()), true, 'хто вмикав з браузера — у винятках автоматично');
select is(app.firebase_ok(), true, 'адмін мережі з браузера не втратив доступ');
select ok(tests.no($$select set_device_exempt('sup', false)$$), 'зняти виняток із себе з браузера — не можна');
select set_device_exempt('adm22', true, 'Працює з ПК');
select is((select exempt from security_live() where uid = 'adm22'), true, 'виняток для адміна магазину');

select tests.login('emp62');
select is(app.firebase_ok(), false, 'без телефону — без доступу, коли прив''язка обов''язкова');
select tests.login('adm22');
select is(app.firebase_ok(), true, 'виняток пускає з браузера');
select tests.login('adm62');
select is(app.firebase_ok(), false, 'адмін магазину без винятку з браузера — ні');

select tests.login('sup');
select set_device_policy(false);
select is((select enforce_all from security_policy()), false, 'прив''язку для мережі вимкнено');
select is((select count(*)::int from admin_log where action = 'device.policy'), 2, 'обидва перемикання — у журналі');
select tests.login('adm62');
select is(app.firebase_ok(), true, 'після вимкнення — знову можна з браузера');

-- Вхід у вебадмінку.
select tests.login('sup');
select is(note_web_login('Chrome 131, Windows'), true, 'вхід у вебадмінку записано');
select is(note_web_login('Chrome 131, Windows'), false, 'повторний за 10 хв не засмічує журнал');
select is((select device from security_events where action = 'session.web' and by_uid = 'sup' order by id desc limit 1),
  'Браузер: Chrome 131, Windows', 'назва браузера позначена як слова клієнта');
select ok((select web_seen_at from security_live() where uid = 'sup') is not null, '«Онлайн» показує вхід з браузера');
select tests.login('new22');
select is(note_web_login('x'), false, 'непідтверджений не пише входи');

select tests.anon();
select ok(not has_function_privilege('anon', 'public.security_live()', 'execute'), 'анонім — без «Онлайн»');
select ok(not has_function_privilege('anon', 'public.set_device_policy(boolean)', 'execute'), 'анонім — без перемикача');
reset role;
delete from app.device_required;
delete from app.device_exempt;

-- ===================== Один телефон — один обліковий запис (20261130110000) =====================
reset role;
select set_config('request.headers', '{}', true);
select set_config('tests.phone', repeat('ab', 32), true);
select is(app.request_device_enrollment('emp62', 1, decode('04' || repeat('0a', 64), 'hex'), '192.0.2.10'),
  'pending', 'перший обліковий запис подає телефон');
select app.label_enrollment_device_id('emp62', 1, decode('04' || repeat('0a', 64), 'hex'), current_setting('tests.phone'));
select tests.login('sup');
select ok(decide_device_access((select id from device_access where uid = 'emp62' and status = 'pending'), 'approve'),
  'телефон підтверджено першому');
reset role;
select is(app.request_device_enrollment('emp22', 1, decode('04' || repeat('0b', 64), 'hex'), '192.0.2.11'),
  'pending', 'другий обліковий запис з того самого телефону подає заявку');
select app.label_enrollment_device_id('emp22', 1, decode('04' || repeat('0b', 64), 'hex'), current_setting('tests.phone'));
select tests.login('sup');
select ok((select device_owner from device_access where uid = 'emp22' and status = 'pending') is not null,
  'у «Доступ пристроїв» видно, що телефон уже чийсь');
select ok((select shared_devices from security_policy()) >= 1, 'спільні телефони видно ще до ввімкнення правила');
select ok((select shared_with from security_live() where uid = 'emp22') is not null, '«Онлайн» показує, з ким спільний телефон');
select ok(tests.no($q$select decide_device_access((select id from device_access where uid = 'emp22' and status = 'pending'), 'approve')$q$),
  'чужий телефон просто так не підтвердити');
select ok(decide_device_access((select id from device_access where uid = 'emp22' and status = 'pending'), 'move'),
  '«Перенести сюди» знімає з попереднього й підтверджує');
select is((select count(*)::int from device_access where uid = 'emp62' and status = 'approved'), 0,
  'попередній власник телефону втратив прив''язку');
reset role;
select is((select count(*)::int from app.device_bindings where purpose = 1 and device_id = current_setting('tests.phone')), 1,
  'телефон прив''язаний рівно до одного облікового запису');

select is(app.android_device_gate('emp62', current_setting('tests.phone')), null, 'правило вимкнено — шлюз не заважає');
update app.device_policy set one_account_per_device = true;
select is(app.android_device_gate('emp62', current_setting('tests.phone')), 'device_taken', 'з чужого телефону — ні');
select is(app.android_device_gate('emp22', current_setting('tests.phone')), null, 'власник телефону — так');
select is(app.android_device_gate('emp62', null), 'update_app', 'старий застосунок без device_id — оновити');
select is(app.android_device_gate('emp62', repeat('cd', 32)), null, 'зі свого іншого телефону — так (далі звичайне підтвердження)');
update app.device_policy set one_account_per_device = false;

select tests.login('adm22');
select ok(tests.no($$select set_one_account_per_device(true)$$), 'адмін магазину не вмикає правило');
select tests.login('sup');
select set_one_account_per_device(true);
select is((select one_account_per_device from security_policy()), true, 'адмін мережі вмикає правило');
select set_one_account_per_device(false);
select is((select count(*)::int from admin_log where action = 'device.oneAccount'), 2, 'перемикання — у журналі');
reset role;
select ok(not has_function_privilege('authenticated', 'app.android_device_gate(text, text)', 'execute'),
  'клієнт не викликає функції шлюзу');
select ok(has_function_privilege('chudoscan_device_gateway', 'app.android_device_gate(text, text)', 'execute'),
  'шлюз — викликає');

-- ===================== Ролі мережі з вебадмінки (20261130120000_network_roles) =====================
reset role;
select set_config('request.headers', '{}', true);
insert into app.network_owners (uid) values ('sup') on conflict do nothing;
insert into users (uid, name, approved, admin, super_admin, stock_admin, shop_id)
  values ('sup2', 'Другий адмін мережі', true, false, true, false, '1') on conflict (uid) do update set super_admin = true, approved = true;

select tests.login('adm22');
select ok(tests.no($$select set_network_role('emp22', 'stock', true)$$), 'адмін магазину не призначає адміна залишків');
select is(am_network_owner(), false, 'адмін магазину — не власник');

select tests.login('sup2');
select is(am_network_owner(), false, 'адмін мережі, призначений не власником, — не власник');
select set_network_role('emp22', 'stock', true);
select is((select stock_admin from users where uid = 'emp22'), true, 'адмін мережі призначає адміна залишків');
select set_network_role('emp22', 'stock', false);
select ok(tests.no($$select set_network_role('emp62', 'super', true)$$), 'адміна мережі призначає лише власник');
select ok(tests.no($$select set_network_role('sup', 'super', false)$$), 'власника не зняти');
select ok(tests.no($$update users set blocked = true, approved = false, admin = false where uid = 'sup'$$), 'власника не заблокувати');

select tests.login('sup');
select is(am_network_owner(), true, 'власник бачить себе власником');
select set_network_role('emp62', 'super', true);
select is((select super_admin from users where uid = 'emp62'), true, 'власник призначає адміна мережі');
select set_network_role('emp62', 'super', false);
select is((select super_admin from users where uid = 'emp62'), false, 'і знімає');
select ok(tests.no($$select set_network_role('new22', 'stock', true)$$), 'непідтвердженому ролі не даються');
select ok(tests.no($$select set_network_role('emp22', 'boss', true)$$), 'невідома роль — ні');
select is((select count(*)::int from admin_log where action = 'networkRole'), 4, 'усе — у журналі дій');

select tests.anon();
select ok(not has_function_privilege('anon', 'public.set_network_role(text, text, boolean)', 'execute'), 'анонім — ні');
reset role;

-- ---------- Кількість у залишках: галочка мережі ----------
select tests.login('emp22');
select is(my_stock_counts(), false, 'типово співробітник не бачить кількість');
select ok(tests.no($$select set_stock_counts_visible(true)$$), 'співробітник не вмикає кількість');
select is((select count(*)::int from stock_counts_setting()), 0, 'співробітник не бачить налаштування');
select tests.login('adm22');
select is(my_stock_counts(), false, 'адмін магазину типово теж без кількості');
select ok(tests.no($$select set_stock_counts_visible(true)$$), 'адмін магазину не вмикає кількість');
select tests.login('stocker');
select is(my_stock_counts(), true, 'адмін залишків бачить кількість завжди');
select tests.login('sup');
select is(my_stock_counts(), true, 'адмін мережі бачить кількість завжди');
select is((select visible from stock_counts_setting()), false, 'галочка типово знята');
select ok(tests.no($$select set_stock_counts_visible(null)$$), 'порожнє значення — ні');
select set_stock_counts_visible(true);
select is((select visible from stock_counts_setting()), true, 'адмін мережі ставить галочку');
select is((select count(*)::int from admin_log where action = 'stock.counts'), 1, 'зміна — у журналі дій');
select tests.login('emp22');
select is(my_stock_counts(), true, 'з галочкою співробітник бачить кількість');
select tests.login('new22');
select is(my_stock_counts(), false, 'непідтверджений — ні');
select tests.login('emp22', 'other-project');
select is(my_stock_counts(), false, 'чужий токен — ні');
select tests.login('sup');
select set_stock_counts_visible(false);
select tests.login('emp22');
select is(my_stock_counts(), false, 'галочку знято — знову без кількості');

-- Кількість окремому співробітнику: вмикає лише адмін мережі.
select ok(tests.no($$update users set stock_counts = true where uid = 'emp22'$$), 'сам собі кількість — ні');
select ok(tests.no($$select set_staff_stock_counts('emp22', true)$$), 'співробітник не вмикає собі кількість');
select tests.login('adm22');
select ok(tests.no($$select set_staff_stock_counts('emp22', true)$$), 'адмін магазину не вмикає кількість');
select tests.login('sup');
select set_staff_stock_counts('emp22', true);
select is((select count(*)::int from admin_log where action = 'staff.stockCounts'), 1, 'кількість співробітнику — у журналі дій');
select tests.login('emp22');
select is(my_stock_counts(), true, 'співробітник з позначкою бачить кількість');
select tests.login('adm22');
select is(my_stock_counts(), false, 'інші без позначки — ні');
select tests.login('sup');
select set_staff_stock_counts('emp22', false);
select tests.login('emp22');
select is(my_stock_counts(), false, 'позначку знято — знову без кількості');
select tests.anon();
select ok(not has_function_privilege('anon', 'public.my_stock_counts()', 'execute'), 'анонім — ні');
select ok(not has_function_privilege('anon', 'public.set_stock_counts_visible(boolean)', 'execute'), 'анонім не перемикає');
reset role;

-- ---------- Кількість новинок і акцій на головній: окремим співробітникам ----------
select tests.login('emp22');
select is((select highlight_counts from users where uid = 'emp22'), false, 'типово кількість новинок і акцій прихована');
select ok(tests.no($$update users set highlight_counts = true where uid = 'emp22'$$), 'сам собі кількість новинок — ні');
select ok(tests.no($$select set_staff_highlight_counts('emp22', true)$$), 'співробітник не вмикає собі кількість новинок');
select tests.login('adm22');
select ok(tests.no($$select set_staff_highlight_counts('emp22', true)$$), 'адмін магазину не вмикає кількість новинок');
select tests.login('sup');
select ok(tests.no($$select set_staff_highlight_counts('emp22', null)$$), 'порожнє значення — ні');
select set_staff_highlight_counts('emp22', true);
select is((select count(*)::int from admin_log where action = 'staff.highlightCounts'), 1, 'кількість новинок співробітнику — у журналі дій');
select tests.login('emp22');
select is((select highlight_counts from users where uid = 'emp22'), true, 'співробітник бачить у своєму рядку, що кількість увімкнено');
select tests.anon();
select ok(not has_function_privilege('anon', 'public.set_staff_highlight_counts(text, boolean)', 'execute'), 'анонім не перемикає кількість новинок');
reset role;

-- ---------- Ціна магазину: галочка мережі ----------
select tests.login('emp22');
select is(my_store_prices(), true, 'типово співробітник бачить ціну магазину');
select ok(tests.ok($$select * from store_prices$$), 'типово ціни читаються');
select ok(tests.no($$select set_store_prices_visible(false)$$), 'співробітник не перемикає ціну магазину');
select is((select count(*)::int from store_prices_setting()), 0, 'співробітник не бачить налаштування цін');
select tests.login('adm22');
select ok(tests.no($$select set_store_prices_visible(false)$$), 'адмін магазину не перемикає ціну магазину');
select tests.login('sup');
select is((select visible from store_prices_setting()), true, 'галочка цін типово стоїть');
select ok(tests.no($$select set_store_prices_visible(null)$$), 'ціни: порожнє значення — ні');
select set_store_prices_visible(false);
select is((select visible from store_prices_setting()), false, 'адмін мережі знімає галочку цін');
select is((select count(*)::int from admin_log where action = 'stock.storePrices'), 1, 'зміна цін — у журналі дій');
select is(my_store_prices(), true, 'адмін мережі бачить ціну магазину завжди');
select tests.login('stocker');
select is(my_store_prices(), true, 'адмін залишків бачить ціну магазину завжди');
select ok(tests.ok($$select * from store_prices$$), 'адмін залишків читає ціни і без галочки');
select tests.login('emp22');
select is(my_store_prices(), false, 'без галочки співробітник не бачить ціну магазину');
select is((select count(*)::int from store_prices), 0, 'без галочки рядків цін немає');
select is(store_prices_all(), '{}'::jsonb, 'без галочки копія для телефону порожня');
select tests.login('adm22');
select is(my_store_prices(), false, 'без галочки адмін магазину теж без ціни');
select is((select count(*)::int from store_prices), 0, 'адмін магазину без галочки цін не читає');
select tests.login('new22');
select is(my_store_prices(), false, 'непідтверджений — ціни магазину ні');
select tests.login('emp22', 'other-project');
select is(my_store_prices(), false, 'чужий токен — ціни магазину ні');
select tests.login('sup');
select set_store_prices_visible(true);
select tests.login('emp22');
select is(my_store_prices(), true, 'галочку повернуто — ціна магазину знову видна');
select ok(tests.ok($$select * from store_prices$$), 'і рядки цін знову читаються');
select tests.anon();
select ok(not has_function_privilege('anon', 'public.my_store_prices()', 'execute'), 'анонім — ціни магазину ні');
select ok(not has_function_privilege('anon', 'public.set_store_prices_visible(boolean)', 'execute'), 'анонім не перемикає ціни');
reset role;

-- ---------- Входи з iPhone / веб-версії і ПІБ ----------
select tests.login('emp22');
select set_config('request.headers', '{"x-forwarded-for": "203.0.113.7, 10.0.0.1"}', true);
select is(note_app_login('iPhone · iOS 18.1 · Safari'), true, 'вхід з iPhone записано');
select is(note_app_login('iPhone · iOS 18.1 · Safari'), false, 'той самий IP за годину — не дублюємо');
select set_config('request.headers', '{"cf-connecting-ip": "198.51.100.4", "x-forwarded-for": "10.0.0.1"}', true);
select is(note_app_login('iPhone'), true, 'новий IP — пишемо одразу');
select set_config('request.headers', '{}', true);
select is((select count(*)::int from security_events where action = 'session.app'), 0, 'співробітник не читає журнал безпеки');
select tests.login('new22');
select is(note_app_login('iPhone'), false, 'непідтверджений — не пишемо');
select tests.login('emp22', 'other-project');
select is(note_app_login('iPhone'), false, 'чужий токен — не пишемо');
select tests.login('sup');
select is((select count(*)::int from security_events where by_uid = 'emp22' and action = 'session.app'), 2, 'адмін мережі бачить входи з iPhone');
select is((select host(ip) from security_events where by_uid = 'emp22' and action = 'session.app' order by id limit 1),
  '203.0.113.7', 'IP — перший у x-forwarded-for');
select is((select device from security_events where by_uid = 'emp22' and action = 'session.app' order by id limit 1),
  'iPhone · iOS 18.1 · Safari', 'пристрій записано');
select is((select host(ip) from security_events where by_uid = 'emp22' and action = 'session.app' order by id desc limit 1),
  '198.51.100.4', 'cf-connecting-ip має перевагу');
select is((select app_ip from security_live() where uid = 'emp22'), '198.51.100.4', '«Онлайн» показує IP останнього входу з вебу');
select is((select app_device from security_live() where uid = 'emp22'), 'iPhone', '«Онлайн» показує пристрій входу з вебу');
select ok((select app_seen_at from security_live() where uid = 'emp22') is not null, '«Онлайн» показує час входу з вебу');
select is((select app_seen_at from security_live() where uid = 'adm62'), null::timestamptz, 'хто не входив з вебу — порожньо');
select set_config('request.headers', '{"x-real-ip": "192.0.2.9"}', true);
select note_web_login('Chrome 140, Windows');
select is((select host(ip) from security_events where by_uid = 'sup' and action = 'session.web' order by id desc limit 1),
  '192.0.2.9', 'вхід у вебадмінку — з IP');
select set_config('request.headers', '{}', true);

select tests.login('emp22');
select ok(tests.no($$select set_staff_name('emp22', 'Ольга Петренко')$$), 'співробітник не змінює ПІБ через адмінку');
select tests.login('adm22');
select ok(tests.no($$select set_staff_name('emp22', 'Ольга Петренко')$$), 'адмін магазину не змінює ПІБ');
reset role;
create temp table name_before as select name from users where uid = 'emp22';
select tests.login('sup');
select set_staff_name('emp22', 'Ольга Стара');
select set_staff_name('emp22', '  Петренко   Ольга  Іванівна ');
select is((select name from users where uid = 'emp22'), 'Петренко Ольга Іванівна', 'адмін мережі змінює ПІБ, пробіли прибрано');
select is((select details ->> 'from' from admin_log where action = 'staff.name' order by id desc limit 1), 'Ольга Стара', 'у журналі — старе ПІБ');
select is((select details ->> 'to' from admin_log where action = 'staff.name' order by id desc limit 1), 'Петренко Ольга Іванівна', 'і нове');
select set_staff_name('emp22', 'Петренко Ольга Іванівна');
select is((select count(*)::int from admin_log where action = 'staff.name'), 2, 'те саме ПІБ — без запису');
select ok(tests.no($$select set_staff_name('emp22', ' ')$$), 'порожнє ПІБ — ні');
select ok(tests.no($$select set_staff_name('nobody', 'Хтось')$$), 'немає такого — ні');
reset role;
update users set name = (select name from name_before) where uid = 'emp22';
select tests.anon();
select ok(not has_function_privilege('anon', 'public.note_app_login(text)', 'execute'), 'анонім не пише вхід');
select ok(not has_function_privilege('anon', 'public.set_staff_name(text, text)', 'execute'), 'анонім не змінює ПІБ');
select ok(not has_function_privilege('authenticated', 'app.request_ip()', 'execute'), 'request_ip — лише всередині');
reset role;
select set_config('request.headers', '{"x-forwarded-for": "не-ip"}', true);
select is(app.request_ip(), null, 'сміття в заголовку — IP немає');
select set_config('request.headers', '{"x-forwarded-for": "2001:db8::1"}', true);
select is(host(app.request_ip()), '2001:db8::1', 'IPv6 теж');
select set_config('request.headers', '{}', true);

-- ---------- Вхід Supabase Auth (вихід із Firebase) ----------
create function tests.login_sb(sub text, fb_uid text default null, extra jsonb default '{}')
returns void language plpgsql as $$
begin
  perform set_config('request.jwt.claims',
    (jsonb_build_object('sub', sub, 'iss', 'https://wbboztsxzuxfocdqjyzk.supabase.co/auth/v1', 'aud', 'authenticated',
                        'role', 'authenticated', 'email', '380501112233@tel.chudoostriv.app',
                        'app_metadata', case when fb_uid is null then '{}'::jsonb else jsonb_build_object('fb_uid', fb_uid) end)
     || extra)::text, true);
  perform set_config('role', 'authenticated', true);
end $$;

select tests.login_sb('6f1c0d6e-0000-4000-8000-000000000001', 'emp22');
select is(app.uid(), 'emp22', 'Supabase-токен перенесеного: uid = uid Firebase');
select ok(app.firebase_ok(), 'Supabase-токен приймається');
select ok((select count(*) from users where uid = 'emp22') = 1, 'перенесений бачить свою анкету');
select tests.login_sb('6f1c0d6e-0000-4000-8000-000000000002');
select is(app.uid(), '6f1c0d6e-0000-4000-8000-000000000002', 'новий користувач Supabase: uid = його id');
select tests.login_sb('6f1c0d6e-0000-4000-8000-000000000001', 'emp22', '{"is_anonymous": true}');
select ok(not app.firebase_ok(), 'анонімний вхід Supabase — ні');
select tests.login_sb('6f1c0d6e-0000-4000-8000-000000000001', 'emp22', '{"aud": "other"}');
select ok(not app.firebase_ok(), 'чужа аудиторія — ні');
select tests.login('emp22');
select is(app.uid(), 'emp22', 'Firebase-токен — як раніше');
select is((select count(*)::int from auth_migration_status()), 0, 'статус переходу — лише адміну мережі');
select tests.login('sup');
select is((select count(*)::int from auth_migration_status()), 1, 'адмін мережі бачить статус переходу');
select tests.anon();
select ok(not has_function_privilege('authenticated', 'public.auth_link_save(text, uuid, text)', 'execute'), 'зв''язки пише лише сервер');
select ok(not has_function_privilege('authenticated', 'public.auth_user_by_email(text)', 'execute'), 'пошук за email — лише сервер');
reset role;

-- ===================== Стрічка дій співробітників =====================
reset role;
delete from app.device_required;
select set_config('request.headers', '{"x-forwarded-for": "198.51.100.20"}', true);
select tests.login('cons22');
select is(log_staff_activity('[{"kind": "scan", "d": {"code": "4820000000001", "mode": "товар"}},
  {"kind": "search", "d": {"query": "лего", "results": 12, "secret": "x"}},
  {"kind": "hack", "d": {}}, "рядок"]'::jsonb, '≈ iPhone 12 / 13 / 14 · iOS 18.1 · Safari 18'), 2,
  'співробітник пише дії; невідомий вид і сміття пропускаються');
select is((select count(*)::int from staff_activity), 0, 'співробітник не читає стрічку');
select ok(tests.no($$insert into staff_activity (uid, kind) values ('cons22', 'scan')$$), 'напряму в стрічку не писати');
select ok(tests.no($$delete from staff_activity$$), 'стрічку не стерти');
select is((select count(*)::int from staff_feed()), 0, 'співробітнику стрічка порожня');
select tests.login('new22');
select is(log_staff_activity('[{"kind": "scan", "d": {"code": "1"}}]'), 0, 'непідтверджений не пише');
select tests.login('emp62');
select is(log_staff_activity('[{"kind": "product", "d": {"code": "62", "name": "Лялька"}}]'), 1, 'співробітник ЧО 62 пише');
select tests.anon();
select ok(not has_function_privilege('anon', 'public.log_staff_activity(jsonb, text)', 'execute'), 'анонім не пише');
reset role;
select is((select detail from staff_activity where uid = 'cons22' and kind = 'search'), '{"query": "лего", "results": 12}'::jsonb,
  'зберігаються лише відомі поля');
select is((select host(ip) from staff_activity where uid = 'cons22' limit 1), '198.51.100.20', 'IP ставить сервер');
select is((select shop_id from staff_activity where uid = 'cons22' limit 1), '22', 'магазин — з профілю');
select is((select uid from staff_activity where kind = 'scan'), 'cons22', 'хто — з токена');
select is(app.activity_detail(jsonb_build_object('name', repeat('я', 300) || E'\n')) ->> 'name', repeat('я', 120), 'рядок до 120 символів');

select tests.login('sup');
select is((select count(*)::int from staff_feed() where source = 'app'), 3, 'адмін мережі бачить усі дії в застосунках');
select ok((select count(*) from staff_feed() where source in ('security', 'admin')) > 0, 'і входи та дії адмінів');
select is((select name from staff_feed() where kind = 'scan'), 'Консультант 22', 'з іменем співробітника');
select is((select count(*)::int from staff_feed(p_shop => '62') where source = 'app'), 1, 'фільтр за магазином');
select is((select count(*)::int from staff_feed(p_uid => 'cons22') where source = 'app'), 2, 'фільтр за співробітником');
select is((select count(*)::int from staff_feed(p_since => clock_timestamp() + interval '1 minute')), 0, 'лише нове після мітки');
select tests.login('mgr22');
select is((select count(*)::int from staff_feed() where source = 'app'), 2, 'керуюча з дозволом — дії свого магазину');
select is((select count(*)::int from staff_activity where shop_id = '62'), 0, 'чужого магазину — ні');
select tests.login('adm62');
select is((select count(*)::int from staff_feed() where source = 'app'), 0, 'адмін магазину без дозволу журналу — ні');
select tests.login('boss');
select is((select count(*)::int from staff_feed() where source = 'app'), 3, '«Керівництво» бачить усе');

-- ===================== Сторінка керівництва (/team/) =====================
select tests.login('boss');
select is(team_access(), 'network', '«Керівництво» бачить усю мережу');
select is((select actions::int from team_report(now() - interval '1 day', now() + interval '1 minute') where uid = 'cons22'), 2,
  'зведення: дії співробітника за період');
select is((select scans::int from team_report(now() - interval '1 day', now() + interval '1 minute') where uid = 'cons22'), 1, 'з них сканів');
select ok((select ips from team_report(now() - interval '1 day', now() + interval '1 minute') where uid = 'cons22') like '%198.51.100.20%',
  'IP за період');
select ok((select devices from team_report(now() - interval '1 day', now() + interval '1 minute') where uid = 'cons22') is not null,
  'пристрої за період');
select ok((select last_seen_ip is not null and position(last_seen_ip in ips) > 0 from team_report(now() - interval '1 day', now() + interval '1 minute') where uid = 'cons22'),
  'IP останньої дії — навіть без записаного входу');
select ok((select visit_count >= 1 and jsonb_array_length(visits) = visit_count and (visits -> 0 ->> 'at') is not null
           from team_report(now() - interval '1 day', now() + interval '1 minute') where uid = 'cons22'),
  'заходи: час кожного заходу');
select ok((select ever_ip is not null from team_report(now() - interval '1 day', now() + interval '1 minute') where uid = 'cons22'),
  'останній відомий IP');
select is((select count(*)::int from team_report(now() - interval '1 day', now() + interval '1 minute') where uid = 'emp62'), 1,
  'співробітники інших магазинів — теж');
select is((select count(*)::int from team_report(now() - interval '200 days', now())), 0, 'період понад 93 дні — порожньо');
select is((select count(*)::int from team_log(now() - interval '1 day', now() + interval '1 minute', 'cons22') where source = 'app'), 2,
  'журнал співробітника за період');
select is((select count(*)::int from team_log(now() - interval '1 day', now() + interval '1 minute', p_limit => 1)), 1, 'сторінками');
select is((select count(*)::int from team_log(now() - interval '1 day', now() - interval '12 hours')), 0, 'поза періодом — нічого');
select lives_ok($$select note_team_view()$$, 'перегляд звіту — у журнал');
select tests.login('mgr22');
select is(team_access(), 'shop', 'керуюча з дозволом — свій магазин');
select is((select count(*)::int from team_report(now() - interval '1 day', now() + interval '1 minute') where shop_id = '62'), 0,
  'чужого магазину — ні');
select is((select count(*)::int from team_report(now() - interval '1 day', now() + interval '1 minute') where uid = 'cons22'), 1,
  'свого — так');
select tests.login('adm62');
select is(team_access(), 'none', 'адмін магазину без дозволу журналу — немає доступу');
select is((select count(*)::int from team_report(now() - interval '1 day', now() + interval '1 minute')), 0, 'і зведення порожнє');
select is((select count(*)::int from team_log(now() - interval '1 day', now() + interval '1 minute')), 0, 'і журнал порожній');
select tests.login('cons22');
select is(team_access(), 'none', 'співробітнику — ні');
select tests.anon();
select ok(not has_function_privilege('anon', 'public.team_report(timestamptz, timestamptz)', 'execute'), 'аноніму — ні');

reset role;
insert into staff_activity (uid, shop_id, kind) select 'cash22', '22', 'scan' from generate_series(1, 600);
select tests.login('cash22');
select is(log_staff_activity('[{"kind": "scan"}]'), 0, 'понад 600 дій за 10 хвилин — відкидається');
reset role;
update staff_activity set at = now() - interval '31 days' where uid = 'cash22';
select app.staff_activity_trim();
select is((select count(*)::int from staff_activity where uid = 'cash22'), 0, 'старші за 30 днів видаляються');
select is((select count(*)::int from cron.job where jobname = 'staff-activity-trim'), 1, 'чистка щогодини');
-- ===================== Ключ входу iPhone (passkey, purpose 4) =====================
reset role;
select set_config('request.headers', '{}', true);
update users set approved = true, blocked = false where uid = 'emp62';
select is((app.passkey_status('emp62')).status, 'enroll', 'iPhone без ключа — реєстрація');
select ok(app.issue_passkey_enrollment('emp62', decode(repeat('b1', 32), 'hex')), 'шлюз видає код реєстрації');
select ok(app.consume_passkey_enrollment('emp62', decode(repeat('b1', 32), 'hex')), 'код реєстрації гаситься');
select ok(not app.consume_passkey_enrollment('emp62', decode(repeat('b1', 32), 'hex')), 'код реєстрації — лише раз');
select ok(not app.consume_passkey_enrollment('emp22', decode(repeat('b1', 32), 'hex')), 'чужий код реєстрації — ні');
select ok(not app.issue_passkey_enrollment('nobody', decode(repeat('b2', 32), 'hex')), 'невідомому код не видається');
select is(app.request_passkey_enrollment('emp62', decode('04' || repeat('03', 64), 'hex'), decode('c0ffee', 'hex'), '192.0.2.9'),
  'pending', 'ключ iPhone чекає адміна мережі');
select is((app.passkey_status('emp62')).status, 'pending', 'стан — очікує');
select is((app.passkey_status('emp62')).credential_id, null::bytea, 'до підтвердження ідентифікатор ключа не видається');
select is(app.issue_device_challenge('emp62', 4, decode(repeat('b3', 32), 'hex')), null::bigint,
  'непідтверджений iPhone не отримує код входу');
select set_config('tests.iphone_request', (select id from app.device_enrollments where uid = 'emp62' and purpose = 4)::text, true);
select tests.login('emp62');
select is(decide_device_access(current_setting('tests.iphone_request')::uuid, 'approve'), false, 'співробітник не підтверджує iPhone');
select tests.login('sup');
select is((select status from device_access where uid = 'emp62' and purpose = 4), 'pending', 'адмін мережі бачить заявку iPhone');
select ok(decide_device_access((select id from device_access where uid = 'emp62' and purpose = 4), 'approve'),
  'адмін мережі підтверджує iPhone');
reset role;
select is((app.passkey_status('emp62')).status, 'approved', 'iPhone прив''язано');
select is((app.passkey_status('emp62')).credential_id, decode('c0ffee', 'hex'), 'шлюз знає, який ключ просити');
select isnt(app.issue_device_challenge('emp62', 4, decode(repeat('b3', 32), 'hex')), null::bigint,
  'прив''язаний iPhone отримує код входу');
select set_config('tests.iphone_session',
  app.finish_device_challenge('emp62', 4, decode(repeat('b3', 32), 'hex'), '192.0.2.10')::text, true);
select is(app.finish_device_challenge('emp62', 4, decode(repeat('b3', 32), 'hex'), '192.0.2.10'), null::uuid,
  'код входу iPhone — лише раз');
insert into app.device_required values ('emp62'), ('emp22') on conflict do nothing;
select tests.login('emp62');
select is(app.firebase_ok(), false, 'обов''язкова прив''язка: без сесії iPhone — ні');
select set_config('request.headers', jsonb_build_object('x-device-session', current_setting('tests.iphone_session'))::text, true);
select is(app.firebase_ok(), true, 'сесія ключа iPhone пускає свого співробітника');
select tests.login('emp22');
select is(app.firebase_ok(), false, 'чужа сесія iPhone — ні');
select tests.login('emp62');
select ok(not has_function_privilege('authenticated', 'app.request_passkey_enrollment(text, bytea, bytea, inet)', 'execute'),
  'заявку з ключем пише лише шлюз');
select ok(not has_function_privilege('authenticated', 'app.passkey_status(text)', 'execute'), 'стан ключа — лише шлюзу');
reset role;
select set_config('request.headers', '{}', true);

-- ---------- «Переслати касиру»: кошик касирам свого магазину, «прочитано» на сервері ----------
reset role;
insert into users (uid, name, approved, shop_id, job_title) values
  ('hsell', 'Продавець 77', true, '77', 'seller'), ('hcash', 'Касир 77', true, '77', 'cashier'),
  ('hcash78', 'Касир 78', true, '78', 'cashier'), ('hsell78', 'Продавець 78', true, '78', 'seller');
select ok(not has_table_privilege('authenticated', 'public.cart_handoffs', 'select')
  and not has_table_privilege('authenticated', 'public.cart_handoff_reads', 'insert'), 'таблиці кошиків закриті — лише функції');
select tests.login('hsell78');
-- у магазині 78 немає іншого касира, крім hcash78 — він отримає
select is(send_cart_to_cashier('[{"barcode":"1","name":"Т","qty":1,"priceKop":100}]', 100), 1, 'касир 78 отримає кошик');
select tests.login('hsell');
select ok(tests.no($$select send_cart_to_cashier('[]', 0)$$), 'порожній кошик — ні');
select ok(tests.no($$select send_cart_to_cashier('[{}]', -1)$$), 'від''ємна сума — ні');
select is(send_cart_to_cashier('[{"barcode":"4820","name":"LEGO","qty":2,"priceKop":258900}]', 517800), 1, 'кошик одному касиру магазину');
select is((select count(*)::int from my_cart_handoffs()), 0, 'продавець сам свій кошик у сповіщеннях не бачить');
select tests.login('hcash');
select is((select count(*)::int from my_cart_handoffs()), 1, 'касир бачить кошик свого магазину, чужого — ні');
select is((select from_name || ' ' || total_kop from my_cart_handoffs()), 'Продавець 77 517800', 'від кого й сума');
select is((select read from my_cart_handoffs()), false, 'новий — непрочитаний');
select read_cart_handoffs((select array_agg(id) from my_cart_handoffs()));
select is((select read from my_cart_handoffs()), true, 'прочитано — лишається прочитаним');
select tests.login('hcash78');
select is((select count(*)::int from my_cart_handoffs()), 1, 'касир 78 — лише свій кошик');
select is((select read from my_cart_handoffs()), false, 'прочитане іншим касиром для мене — ні');
select tests.login('hsell');
select is((select count(*)::int from my_cart_handoffs()), 0, 'продавець чужі кошики не бачить');
reset role;
create temp table handoff_ids as select array_agg(id) as ids from cart_handoffs;
grant select on handoff_ids to authenticated;
select tests.login('hsell');
select read_cart_handoffs((select ids from handoff_ids));
reset role;
select is((select count(*)::int from cart_handoff_reads where uid = 'hsell'), 0, 'продавець не позначає прочитаним чужі кошики');
select tests.anon();
select ok(not has_function_privilege('anon', 'public.send_cart_to_cashier(jsonb, bigint)', 'execute'), 'анонім не надсилає кошик');
select ok(not has_function_privilege('anon', 'public.my_cart_handoffs()', 'execute'), 'анонім не читає кошики');
reset role;

-- ---------- Нові співробітники — без обов'язкової прив'язки телефону (скасовано 07.12) ----------
reset role;
select tests.login('newbie');
insert into users (uid, name, shop_id, region, shop) values ('newbie', 'Новенька', '22', 'Київ', 'ЧО 22');
reset role;
select ok(not exists (select 1 from app.device_required where uid = 'newbie'), 'сам зареєструвався — прив''язка телефону не вмикається');
select ok(not exists (select 1 from pg_trigger where tgname = 'users_bind_new_user'), 'тригера прив''язки нових немає');
update users set approved = true where uid = 'newbie';
select tests.login('newbie');
select is((select count(*)::int from users where uid = 'newbie'), 1, 'підтверджена без телефону — входить і бачить свій профіль');
reset role;
insert into app.device_required values ('newbie');
select tests.login('newbie');
select is((select count(*)::int from users where uid = 'newbie'), 0, 'прив''язку ввімкнув адмін — без телефону рядок прихований');
reset role;
delete from app.device_required;

-- ---------- Технічна перерва ----------
reset role;
select tests.login('emp22');
select is((select active from maintenance_state()), false, 'перерви немає — застосунок працює');
select ok((select count(*) from shops) > 0, 'до перерви співробітник бачить магазини');
select ok(tests.no($$select set_maintenance(true, 'x')$$), 'співробітник не вмикає перерву');
select tests.login('adm22');
select ok(tests.no($$select set_maintenance(true, 'x')$$), 'адмін магазину не вмикає перерву');

select tests.login('sup');
select set_maintenance(true, '  Оновлюємо базу до 15:00  ');
select is((select message from maintenance_state()), 'Оновлюємо базу до 15:00', 'текст перерви збережено без пробілів по краях');
select is((select bypass from maintenance_state()), true, 'адміна мережі перерва не стосується');
select is(app.firebase_ok(), true, 'адмін мережі працює під час перерви');
select is((select count(*)::int from admin_log where action = 'network.maintenance'), 1, 'увімкнення — у журналі');

select tests.login('emp22');
select is((select active from maintenance_state()), true, 'співробітник бачить, що йде перерва');
select is((select bypass from maintenance_state()), false, 'співробітника перерва стосується');
select is(app.firebase_ok(), false, 'під час перерви доступу до даних немає');
select is((select count(*)::int from shops), 0, 'магазини не видно');
select tests.login('adm22');
select is(app.firebase_ok(), false, 'адмін магазину теж чекає');
select tests.login('pc62');
select is(app.firebase_ok(), true, 'комп''ютер друку працює');
select tests.anon();
select is((select active from maintenance_state()), true, 'екран перерви — і до входу');
select is((select bypass from maintenance_state()), false, 'анонім — без обходу');

select tests.login('sup');
select ok(tests.no($$select set_maintenance(true, repeat('х', 301))$$), 'задовгий текст — ні');
select set_maintenance(false);
select is((select active from maintenance_state()), false, 'перерву вимкнено');
select is((select count(*)::int from admin_log where action = 'network.maintenance'), 2, 'вимкнення — у журналі');
select tests.login('emp22');
select is(app.firebase_ok(), true, 'після перерви — знову доступ');

-- «Онлайн»: пристрій і IP з останньої дії, якщо телефон не прив'язано.
reset role;
insert into staff_activity (uid, shop_id, kind, ip, device) values ('emp62', '62', 'scan', '198.51.100.9', 'iPhone · iOS 18.1 · Safari');
select tests.login('sup');
select is((select seen_ip from security_live() where uid = 'emp62'), '198.51.100.9', '«Онлайн»: IP з останньої дії');
select is((select seen_device from security_live() where uid = 'emp62'), 'iPhone · iOS 18.1 · Safari', '«Онлайн»: пристрій з останньої дії');
reset role;

-- ---------- Повідомлення співробітникам ----------
update users set job_title = '', requested_job_title = null where true;
update users set job_title = 'manager' where uid = 'emp22';
update users set job_title = 'seller' where uid = 'emp62';
select tests.login('emp22');
select ok(tests.no($$select send_staff_notice('Т', 'Текст', '{manager}')$$), 'співробітник не розсилає');
select ok(tests.no($$select * from staff_notices$$), 'таблицю напряму не читати');
select tests.login('sup');
select ok(tests.no($$select send_staff_notice(' ', 'Текст')$$), 'без заголовка — ні');
select ok(tests.no($$select send_staff_notice('Т', 'Текст', '{boss}')$$), 'невідома посада — ні');
select is(send_staff_notice('Список співробітників', 'Надішліть список', '{manager,senior}'), 1, 'керуючим і заступникам — одна людина');
select is((select count(*)::int from admin_log where action = 'staff.notice'), 1, 'розсилка — у журналі');

select tests.login('emp22');
select is((select count(*)::int from my_notices(0)), 1, 'керуюча отримала повідомлення');
select is((select title from my_notices(0)), 'Список співробітників', 'з заголовком');
select is((select count(*)::int from my_notices((select max(id) from my_notices(0)))), 0, 'після останнього — нічого нового');
select is(mark_notices_delivered(array(select id from my_notices(0))), 1, 'доставлено');
select is(mark_notices_delivered(array(select id from my_notices(0))), 0, 'повторно не рахується');
select tests.login('emp62');
select is((select count(*)::int from my_notices(0)), 0, 'продавцю не адресовано');
select is(mark_notices_delivered(array[1, 2, 3]::bigint[]), 0, 'чуже не відмітити');

select tests.login('sup');
select is((select recipients from staff_notices_sent() limit 1), 1, 'адмінка: адресовано одному');
select is((select delivered from staff_notices_sent() limit 1), 1, 'адмінка: доставлено одному');
select is((select count(*)::int from staff_notice_recipients((select max(id) from staff_notices_sent()))), 1, 'список отримувачів');
select tests.login('adm22');
select is((select count(*)::int from staff_notices_sent()), 0, 'адмін магазину не бачить розсилок');

-- «ЧудоСкан Друк»: співробітники магазину на підключеному ПК (свої дані: pc22 вище вже відключено).
reset role;
insert into shops (id, region, address) values ('prn', 'Київ', 'вул. Друкарська, 5');
insert into devices (uid, shop_id, name, code, approved_by) values ('pcPrn', 'prn', 'КАСА-П', '333333', 'sup');
insert into users (uid, name, phone, approved, blocked, shop_id) values
  ('prnOk', 'Друкарка', '+380000000001', true, false, 'prn'),
  ('prnNew', 'Щойно Зареєстрована', '+380000000002', false, false, 'prn'),
  ('prnBlk', 'Заблокована', '+380000000003', false, true, 'prn');
insert into print_jobs (agent_id, printer, shop_id, by_uid, status, data, done_at) values
  ('pcPrn', 'HL', 'prn', 'prnOk', 'done', '\x01', now()), ('pcPrn', 'HL', 'prn', 'prnOk', 'error', '\x01', now());
select tests.login('pcPrn');
select is(jsonb_array_length(print_shop_staff() -> 'staff'), 2, 'лише свій магазин, без заблокованих');
select ok(print_shop_staff() -> 'staff' @> '[{"name": "Щойно Зареєстрована", "approved": false}]', 'щойно зареєстрована — уже в списку ПК');
select ok(print_shop_staff() -> 'staff' @> '[{"name": "Друкарка", "approved": true, "today": 1}]', 'підтверджена; невдалий друк не рахується');
select is(print_shop_staff() ->> 'address', 'вул. Друкарська, 5', 'адреса магазину ПК');
select ok(print_shop_staff()::text not like '%+380%', 'телефонів немає');
select tests.login('prnOk');
select is(print_shop_staff(), null, 'співробітник через цю функцію нічого не отримує');
select tests.login('pcOld');
select is(print_shop_staff(), null, 'непідключений ПК нічого не отримує');
select tests.anon();
select ok(tests.no($$select print_shop_staff()$$), 'анонім — ні');
reset role;
select * from finish();
rollback;
