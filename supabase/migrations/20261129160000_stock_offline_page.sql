-- Офлайн-копія залишків свого магазину сторінками по штрихкоду.
-- Фільтр PostgREST «q->>22» сприймає числовий ключ як індекс масиву й повертав 0 товарів,
-- тому — функція, як stock_in_store. Права ті самі (RLS на stock діє).
create function public.stock_offline_page(p_code text, p_after text default '', p_limit int default 500)
returns setof public.stock
language sql stable set search_path = '' as $$
  select s.* from public.stock s
  where s.q ? p_code and (s.q ->> p_code)::numeric > 0
    and s.barcode collate "C" > coalesce(p_after, '') collate "C"
  order by s.barcode collate "C"
  limit least(greatest(p_limit, 1), 1000)
$$;

revoke execute on function public.stock_offline_page(text, text, int) from public, anon;
grant execute on function public.stock_offline_page(text, text, int) to authenticated;
