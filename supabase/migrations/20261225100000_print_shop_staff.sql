-- «ЧудоСкан Друк», вкладка «Співробітники»: хто з магазину друкує через цей комп'ютер.
-- Підключати людей окремо не треба: зареєструвався в магазині — уже в списку, підтвердили — друкує (jobs_insert).
-- Відповідь — лише підключеному ПК і лише про його магазин; телефонів не віддаємо (ПК спільний).
create function public.print_shop_staff() returns jsonb
language sql stable security definer set search_path = '' as $$
  select jsonb_build_object(
    'address', coalesce((select nullif(s.address, '') from public.shops s where s.id = d.shop_id), ''),
    'staff', coalesce((
      select jsonb_agg(jsonb_build_object(
               'name', u.name,
               'job', coalesce(nullif(u.job_title, ''), u.requested_job_title, ''),
               'approved', u.approved,
               'today', coalesce(j.today, 0),
               'last_at', j.last_at)
             order by u.approved desc, u.name, u.uid)
      from public.users u
      left join lateral (
        select count(*) filter (where p.done_at >= date_trunc('day', now() at time zone 'Europe/Kyiv') at time zone 'Europe/Kyiv') as today,
               max(p.done_at) as last_at
        from public.print_jobs p
        where p.agent_id = d.uid and p.shop_id = d.shop_id and p.by_uid = u.uid and p.status = 'done'
      ) j on true
      where u.shop_id = d.shop_id and not u.blocked), '[]'::jsonb))
  from public.devices d
  where d.uid = app.uid() and app.firebase_ok()
$$;
revoke all on function public.print_shop_staff() from public, anon;
grant execute on function public.print_shop_staff() to authenticated;
