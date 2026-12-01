-- Залишки магазину повністю (stock_offline_page, stock_in_store) падали з «statement timeout»:
-- політики firebase_only (токен, прив'язка телефону) і *_select (підтверджений) виконувалися для КОЖНОГО
-- рядка stock (~20 тис.), а firebase_ok() — кілька запитів усередині. Обгортка (select …) робить з них
-- initplan: перевірка один раз на запит, зміст той самий.

do $$
declare t text;
begin
  foreach t in array array['stock', 'stores', 'stock_uploads', 'nomenclature', 'nomenclature_uploads'] loop
    execute format('alter policy firebase_only on public.%I using ((select app.firebase_ok())) with check ((select app.firebase_ok()))', t);
  end loop;
end $$;

alter policy stock_select on public.stock using ((select app.is_approved()));
alter policy stores_select on public.stores using ((select app.is_approved()));
alter policy stock_uploads_select on public.stock_uploads using ((select app.is_approved()));
alter policy nomenclature_select on public.nomenclature using ((select app.is_approved()));
alter policy nomenclature_uploads_select on public.nomenclature_uploads using ((select app.is_approved()));

-- «Товари в магазині ЧО NN»: q ? '22' — за індексом, а не перебором усіх рядків.
create index if not exists stock_q_stores on public.stock using gin (q);
