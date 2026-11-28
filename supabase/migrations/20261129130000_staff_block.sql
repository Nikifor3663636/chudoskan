-- Співробітники у вебадмінці: блокування й «Останній вхід».
--
-- Блокування: blocked = true завжди разом з approved = false, тож усі права (вони перевіряють approved)
-- закриваються одразу на всіх пристроях. Розблокувати — blocked = false; доступ знову відкриває підтвердження.
-- Блокує адмін цього магазину або адмін мережі; себе не блокують; адміна мережі блокує лише адмін мережі.

alter table public.users add column blocked boolean not null default false;
alter table public.users add constraint users_blocked_not_approved check (not (blocked and approved));
grant update (blocked) on public.users to authenticated;

create function app.users_block_guard() returns trigger
language plpgsql set search_path = '' as $$
begin
  if current_user not in ('authenticated', 'anon') then
    return new;
  end if;
  if new.blocked is distinct from old.blocked then
    if old.uid = app.uid() then
      raise exception 'you do not block yourself' using errcode = '42501';
    end if;
    if not app.can_manage(old.shop_id) then
      raise exception 'not your shop' using errcode = '42501';
    end if;
    if old.super_admin and not app.is_super() then
      raise exception 'network admin is blocked only by network admin' using errcode = '42501';
    end if;
  end if;
  -- Заблокований не «втікає» в інший магазин, змінивши анкету.
  if old.blocked and old.uid = app.uid()
     and (new.shop, new.shop_id, new.region) is distinct from (old.shop, old.shop_id, old.region) then
    raise exception 'blocked account keeps its shop' using errcode = '42501';
  end if;
  return new;
end $$;
create trigger users_block_guard before update on public.users for each row execute function app.users_block_guard();

-- «Останній вхід»: останній дозволений сеанс (security_events 'session.allowed').
-- Лише для тих, ким керує той, хто питає (свій магазин або вся мережа); до 50 записів за раз.
create index security_events_session_by_uid on public.security_events (by_uid, at desc)
  where action = 'session.allowed';

create function public.staff_last_seen(p_uids text[])
returns table (uid text, seen_at timestamptz)
language sql stable security definer set search_path = '' as $$
  select u.uid,
         (select max(e.at) from public.security_events e
          where e.by_uid = u.uid and e.action = 'session.allowed')
  from public.users u
  where app.firebase_ok()
    and u.uid = any (p_uids[1:50])
    and app.can_manage(u.shop_id)
$$;
revoke all on function public.staff_last_seen(text[]) from public, anon;
grant execute on function public.staff_last_seen(text[]) to authenticated;
