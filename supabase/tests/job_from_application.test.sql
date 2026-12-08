-- Посада з анкети стає users.job_title під час підтвердження, якщо посаду ще не поставили.
begin;
create extension if not exists pgtap with schema extensions;
set search_path = public, extensions;
select plan(5);

insert into public.users (uid, name, requested_job_title) values
  ('t-job-1', 'Анкета: заступник', 'senior'),
  ('t-job-2', 'Анкета: касир, адмін поставив продавця', 'cashier'),
  ('t-job-3', 'Без посади в анкеті', null);

update public.users set approved = true where uid = 't-job-1';
select is((select job_title from public.users where uid = 't-job-1'), 'senior', 'підтвердження — посада з анкети');
select is(app.perms_of('t-job-1') @> array['block_staff'], true, 'права — за посадою з анкети');

update public.users set job_title = 'seller' where uid = 't-job-2';
update public.users set approved = true where uid = 't-job-2';
select is((select job_title from public.users where uid = 't-job-2'), 'seller', 'посаду від адміна не перезаписує');

update public.users set approved = true where uid = 't-job-3';
select is((select job_title from public.users where uid = 't-job-3'), '', 'без посади в анкеті — лишається порожньо');

update public.users set requested_job_title = 'manager', approved = false where uid = 't-job-3';
update public.users set name = 'інша зміна' where uid = 't-job-3';
select is((select job_title from public.users where uid = 't-job-3'), '', 'без підтвердження посаду не ставить');

select * from finish();
rollback;
