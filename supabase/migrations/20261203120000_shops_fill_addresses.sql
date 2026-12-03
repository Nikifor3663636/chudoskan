-- Адреси магазинів з сайту в shops.
-- store_link створює рядок shops лише з id і code1c, тож в адмінці «Магазини» адреса була «—»
-- (крім магазинів, де хтось уже зареєструвався). Id магазину — хеш адреси з сайту, тож адреса
-- однозначно відповідає id. Заповнюємо лише порожні поля: вручну виправлене не перезаписуємо.
create function public.shops_fill_addresses(p_rows jsonb) returns integer
language plpgsql security definer set search_path = '' as $$
declare n integer;
begin
  perform app.require_stock_admin();
  update public.shops s
     set address = case when coalesce(s.address, '') = '' then left(r.address, 300) else s.address end,
         region  = case when coalesce(s.region, '')  = '' then left(r.region, 100)  else s.region end
    from jsonb_to_recordset(p_rows) as r(id text, address text, region text)
   where s.id = r.id
     and coalesce(r.address, '') <> ''
     and (coalesce(s.address, '') = '' or coalesce(s.region, '') = '');
  get diagnostics n = row_count;
  return n;
end $$;

revoke execute on function public.shops_fill_addresses(jsonb) from public, anon;
grant execute on function public.shops_fill_addresses(jsonb) to authenticated, service_role;
