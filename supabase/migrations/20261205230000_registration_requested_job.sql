-- Посада з анкети не впливає на права, які визначає users.job_title.
alter table public.users add column requested_job_title text
  check (requested_job_title in ('manager', 'senior', 'cashier', 'seller'));

grant insert (requested_job_title), update (requested_job_title) on public.users to authenticated;

create function app.users_requested_job_guard() returns trigger
language plpgsql set search_path = '' as $$
begin
  if current_user in ('authenticated', 'anon')
     and new.requested_job_title is distinct from old.requested_job_title
     and (old.uid is distinct from app.uid() or old.approved or new.approved or old.blocked) then
    raise exception 'only an applicant may change the requested job before approval' using errcode = '42501';
  end if;
  return new;
end $$;

create trigger users_requested_job_guard before update on public.users
  for each row execute function app.users_requested_job_guard();
