-- «Новинки»: ціна від і до, як фільтр на сайті. Без меж — як раніше; товар без ціни у вибраний діапазон не входить.
drop function public.list_product_highlights(text, text, integer, text);
create function public.list_product_highlights(
  p_kind text, p_query text default '', p_offset integer default 0, p_sort text default 'popular',
  p_price_from numeric default null, p_price_to numeric default null
) returns setof public.product_highlights
language sql stable set search_path = '' as $$
  select h.* from public.product_highlights h
  where h.kind = p_kind
    and (
      coalesce(p_query, '') = '' or strpos(lower(h.name), lower(p_query)) > 0
      or h.barcode = p_query or lower(h.article) = lower(p_query)
    )
    and (p_price_from is null or h.site_price >= p_price_from)
    and (p_price_to is null or h.site_price <= p_price_to)
  order by case when p_sort = 'added' then h.added_at end desc nulls last,
           case when p_sort = 'oldest' then h.added_at end asc nulls last,
           case when p_sort = 'cheap' then h.site_price end asc nulls last,
           case when p_sort = 'expensive' then h.site_price end desc nulls last,
           case when coalesce(p_sort, 'popular') <> 'name' then h.site_pos end asc nulls last,
           lower(h.name), h.barcode, h.article
  limit 50 offset greatest(p_offset, 0)
$$;
revoke all on function public.list_product_highlights(text, text, integer, text, numeric, numeric) from public, anon;
grant execute on function public.list_product_highlights(text, text, integer, text, numeric, numeric) to authenticated;

-- Найменша й найбільша ціна — межі повзунка. Видно лише те, що дозволяє RLS таблиці.
create function public.product_highlight_prices(p_kind text) returns table (lo numeric, hi numeric)
language sql stable set search_path = '' as $$
  select min(h.site_price), max(h.site_price) from public.product_highlights h where h.kind = p_kind
$$;
revoke all on function public.product_highlight_prices(text) from public, anon;
grant execute on function public.product_highlight_prices(text) to authenticated;
