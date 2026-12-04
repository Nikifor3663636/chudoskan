-- «Переслати касиру»: продавець відправляє кошик — касири свого магазину бачать його в «Сповіщеннях»
-- на будь-якому пристрої (веб, iPhone, Android). «Прочитано» — на сервері, тож прочитане ніде не стає знову новим.
-- Таблиці закриті: лише функції нижче (відправити, мої кошики, прочитано).

create table public.cart_handoffs (
  id         bigint generated always as identity primary key,
  shop_id    text not null,
  from_uid   text not null,
  from_name  text not null default '',
  lines      jsonb not null check (jsonb_typeof(lines) = 'array'),
  total_kop  bigint not null default 0 check (total_kop >= 0),
  created_at timestamptz not null default now()
);
create index cart_handoffs_shop on public.cart_handoffs (shop_id, created_at desc);

create table public.cart_handoff_reads (
  handoff_id bigint not null references public.cart_handoffs(id) on delete cascade,
  uid        text not null,
  read_at    timestamptz not null default now(),
  primary key (handoff_id, uid)
);

alter table public.cart_handoffs enable row level security;
alter table public.cart_handoff_reads enable row level security;
revoke all on public.cart_handoffs from public, anon, authenticated;
revoke all on public.cart_handoff_reads from public, anon, authenticated;

-- Касир, що отримує кошики свого магазину: підтверджений, не заблокований, посада «Касир».
create function app.is_cashier_of(p_uid text, p_shop text) returns boolean
language sql stable security definer set search_path = '' as $$
  select coalesce((select u.approved and not u.blocked and u.job_title = 'cashier' and u.shop_id = p_shop
                   from public.users u where u.uid = p_uid), false)
$$;

-- Відправити кошик касирам свого магазину. Повертає, скільки касирів його побачать (0 — касирів немає, нічого не збережено).
create function public.send_cart_to_cashier(p_lines jsonb, p_total_kop bigint) returns integer
language plpgsql volatile security definer set search_path = '' as $$
declare
  v_me public.users;
  v_count integer;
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

  select count(*) into v_count from public.users u
   where u.shop_id = v_me.shop_id and u.uid <> v_me.uid and app.is_cashier_of(u.uid, v_me.shop_id);
  if v_count = 0 then return 0; end if;

  -- Старі кошики (понад 7 днів) нікому не потрібні.
  delete from public.cart_handoffs where created_at < now() - interval '7 days';
  insert into public.cart_handoffs (shop_id, from_uid, from_name, lines, total_kop)
  values (v_me.shop_id, v_me.uid, left(coalesce(v_me.name, ''), 100), p_lines, p_total_kop);
  return v_count;
end $$;
revoke all on function public.send_cart_to_cashier(jsonb, bigint) from public, anon;
grant execute on function public.send_cart_to_cashier(jsonb, bigint) to authenticated;

-- Кошики для мене (касира) за останні 2 дні, новіші першими; read — чи я вже відкривав.
create function public.my_cart_handoffs()
returns table (id bigint, from_name text, created_at timestamptz, lines jsonb, total_kop bigint, read boolean)
language sql stable security definer set search_path = '' as $$
  select h.id, h.from_name, h.created_at, h.lines, h.total_kop,
         exists (select 1 from public.cart_handoff_reads r where r.handoff_id = h.id and r.uid = app.uid())
    from public.cart_handoffs h
   where app.is_approved()
     and app.is_cashier_of(app.uid(), h.shop_id)
     and h.from_uid <> app.uid()
     and h.created_at > now() - interval '2 days'
   order by h.id desc
   limit 30
$$;
revoke all on function public.my_cart_handoffs() from public, anon;
grant execute on function public.my_cart_handoffs() to authenticated;

-- Позначити прочитаними (лише ті, що адресовані мені).
create function public.read_cart_handoffs(p_ids bigint[]) returns void
language sql volatile security definer set search_path = '' as $$
  insert into public.cart_handoff_reads (handoff_id, uid)
  select h.id, app.uid() from public.cart_handoffs h
   where h.id = any(coalesce(p_ids, '{}')) and app.is_approved() and app.is_cashier_of(app.uid(), h.shop_id)
  on conflict do nothing
$$;
revoke all on function public.read_cart_handoffs(bigint[]) from public, anon;
grant execute on function public.read_cart_handoffs(bigint[]) to authenticated;
