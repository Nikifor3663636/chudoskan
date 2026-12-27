-- «Переслати кошик» конкретній людині: продавець обирає колегу свого магазину.
-- Поки перевіряємо: обирати можуть лише учасники з app.cart_pick_pilot (додаються в консолі, у репозиторії їх немає).
-- Решта — як раніше: кошик бачать усі касири магазину (send_cart_to_cashier).

create table app.cart_pick_pilot (uid text primary key);
alter table app.cart_pick_pilot enable row level security;
revoke all on app.cart_pick_pilot from public, anon, authenticated;

-- null — кошик усім касирам магазину.
alter table public.cart_handoffs add column to_uid text;

-- Чи адресований кошик мені: особисто (і я досі в цьому магазині) або всім касирам.
create function app.cart_handoff_mine(h public.cart_handoffs) returns boolean
language sql stable security definer set search_path = '' as $$
  select app.is_approved() and h.from_uid <> app.uid() and case
    when h.to_uid is null then app.is_cashier_of(app.uid(), h.shop_id)
    else h.to_uid = app.uid() and exists (
      select 1 from public.users u where u.uid = app.uid() and u.approved and not u.blocked and u.shop_id = h.shop_id)
  end
$$;
revoke all on function app.cart_handoff_mine(public.cart_handoffs) from public, anon, authenticated;

-- Що доступно мені: send — обирати людину, inbox — перевіряти вхідні кошики, people — колеги (касири першими).
-- Телефонів не віддаємо.
create function public.cart_pick() returns jsonb
language sql stable security definer set search_path = '' as $$
  select jsonb_build_object(
    'send', p.pilot,
    'inbox', me.job_title = 'cashier' or exists (
      select 1 from app.cart_pick_pilot t join public.users s on s.uid = t.uid where s.shop_id = me.shop_id),
    'people', case when p.pilot then coalesce((
      select jsonb_agg(jsonb_build_object('uid', u.uid, 'name', u.name, 'job', coalesce(u.job_title, ''))
             order by (u.job_title = 'cashier') desc nulls last, u.name, u.uid)
        from public.users u
       where u.shop_id = me.shop_id and u.uid <> me.uid and u.approved and not u.blocked), '[]'::jsonb)
      else '[]'::jsonb end)
  from public.users me
  cross join lateral (select exists (select 1 from app.cart_pick_pilot t where t.uid = me.uid) as pilot) p
  where me.uid = app.uid() and app.is_approved() and not me.blocked and coalesce(me.shop_id, '') <> ''
$$;
revoke all on function public.cart_pick() from public, anon;
grant execute on function public.cart_pick() to authenticated;

create function public.send_cart_to(p_uid text, p_lines jsonb, p_total_kop bigint) returns void
language plpgsql volatile security definer set search_path = '' as $$
declare
  v_me public.users;
begin
  if not app.is_approved() then raise exception 'not approved' using errcode = '42501'; end if;
  select * into v_me from public.users where uid = app.uid();
  if v_me.blocked or coalesce(v_me.shop_id, '') = '' then raise exception 'no shop' using errcode = '42501'; end if;
  if not exists (select 1 from app.cart_pick_pilot t where t.uid = v_me.uid) then
    raise exception 'not enabled' using errcode = '42501';
  end if;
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
revoke all on function public.send_cart_to(text, jsonb, bigint) from public, anon;
grant execute on function public.send_cart_to(text, jsonb, bigint) to authenticated;

create or replace function public.my_cart_handoffs()
returns table (id bigint, from_name text, created_at timestamptz, lines jsonb, total_kop bigint, read boolean)
language sql stable security definer set search_path = '' as $$
  select h.id, h.from_name, h.created_at, h.lines, h.total_kop,
         exists (select 1 from public.cart_handoff_reads r where r.handoff_id = h.id and r.uid = app.uid())
    from public.cart_handoffs h
   where h.created_at > now() - interval '2 days' and app.cart_handoff_mine(h)
   order by h.id desc
   limit 30
$$;

create or replace function public.read_cart_handoffs(p_ids bigint[]) returns void
language sql volatile security definer set search_path = '' as $$
  insert into public.cart_handoff_reads (handoff_id, uid)
  select h.id, app.uid() from public.cart_handoffs h
   where h.id = any(coalesce(p_ids, '{}')) and app.cart_handoff_mine(h)
  on conflict do nothing
$$;
