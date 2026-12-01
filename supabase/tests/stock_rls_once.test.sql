-- Політики залишків перевіряють доступ один раз на запит (initplan), а не для кожного рядка stock.
begin;
create extension if not exists pgtap with schema extensions;
set search_path = public, extensions;
select * from no_plan();

select ok(
  (select bool_and(qual ilike '%select app.firebase_ok()%') from pg_policies
    where schemaname = 'public' and policyname = 'firebase_only'
      and tablename in ('stock', 'stores', 'stock_uploads', 'nomenclature', 'nomenclature_uploads')),
  'firebase_only на залишках — один раз на запит'
);
select is(
  (select count(*)::int from pg_policies where schemaname = 'public' and policyname = 'firebase_only'
     and tablename in ('stock', 'stores', 'stock_uploads', 'nomenclature', 'nomenclature_uploads')),
  5, 'firebase_only є на всіх п''яти таблицях'
);
select ok(
  (select bool_and(qual ilike '%select app.is_approved()%') from pg_policies
    where schemaname = 'public'
      and policyname in ('stock_select', 'stores_select', 'stock_uploads_select', 'nomenclature_select', 'nomenclature_uploads_select')),
  '*_select на залишках — один раз на запит'
);
select has_index('public', 'stock', 'stock_q_stores', 'індекс за магазинами в q');

select * from finish();
rollback;
