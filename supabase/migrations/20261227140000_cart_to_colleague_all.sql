-- «Переслати кошик» обраній людині — для всіх магазинів: перевірку на обмеженому колі завершено.
-- Права на функції лишаються ті самі (create or replace їх не змінює).

create or replace function public.cart_pick() returns jsonb
language sql stable security definer set search_path = '' as $$
  select jsonb_build_object('send', true, 'inbox', true, 'people', coalesce((
      select jsonb_agg(jsonb_build_object('uid', u.uid, 'name', u.name, 'job', coalesce(u.job_title, ''))
             order by (u.job_title = 'cashier') desc nulls last, u.name, u.uid)
        from public.users u
       where u.shop_id = me.shop_id and u.uid <> me.uid and u.approved and not u.blocked), '[]'::jsonb))
  from public.users me
  where me.uid = app.uid() and app.is_approved() and not me.blocked and coalesce(me.shop_id, '') <> ''
$$;

create or replace function public.send_cart_to(p_uid text, p_lines jsonb, p_total_kop bigint) returns void
language plpgsql volatile security definer set search_path = '' as $$
declare
  v_me public.users;
begin
  if not app.is_approved() then raise exception 'not approved' using errcode = '42501'; end if;
  select * into v_me from public.users where uid = app.uid();
  if v_me.blocked or coalesce(v_me.shop_id, '') = '' then raise exception 'no shop' using errcode = '42501'; end if;
  if p_lines is null or jsonb_typeof(p_lines) <> 'array' or jsonb_array_length(p_lines) = 0 then
    raise exception 'cart is empty' using errcode = '22023';
  end if;
  if jsonb_array_length(p_lines) > 200 or octet_length(p_lines::text) > 200000 then
    raise exception 'cart is too big' using errcode = '22023';
  end if;
  if p_total_kop is null or p_total_kop < 0 then raise exception 'bad total' using errcode = '22023'; end if;
  if not exists (select 1 from public.users u where u.uid = p_uid and u.uid <> v_me.uid
                   and u.shop_id = v_me.shop_id and u.approved and not u.blocked) then
    raise exception 'recipient is not in your shop' using errcode = '42501';
  end if;

  delete from public.cart_handoffs where created_at < now() - interval '7 days';
  insert into public.cart_handoffs (shop_id, from_uid, from_name, to_uid, lines, total_kop)
  values (v_me.shop_id, v_me.uid, left(coalesce(v_me.name, ''), 100), p_uid, p_lines, p_total_kop);
end $$;
drop table app.cart_pick_pilot;
