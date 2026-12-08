-- Посада з анкети стає посадою співробітника (users.job_title, від неї права) у момент підтвердження,
-- якщо адмін не поставив іншу. Однаково для вебадмінки, масового «Підтвердити» й застосунку.
-- Ім'я тригера після users_job_guard: посаду ставить сама база, а не той, хто підтверджує.

create or replace function app.users_job_from_application() returns trigger
language plpgsql set search_path = '' as $$
begin
  if new.approved and not coalesce(old.approved, false)
     and new.job_title = '' and new.requested_job_title is not null then
    new.job_title := new.requested_job_title;
  end if;
  return new;
end $$;

drop trigger if exists users_zz_job_from_application on public.users;
create trigger users_zz_job_from_application before update on public.users
  for each row execute function app.users_job_from_application();

-- Уже підтверджені без посади — так само з анкети.
update public.users set job_title = requested_job_title
where approved and job_title = '' and requested_job_title is not null;
