-- Hoàn tác phần tính năng GĐ9 Đợt 2. Giữ cột mới, bảng phiên bản prompt và audit để không mất dấu vết.
begin;
drop function if exists public.admin_execute_dot2(uuid,text,jsonb,text);
drop function if exists public.admin_log_change(uuid,text,text,text,jsonb,jsonb,text);
drop trigger if exists gd9_feedback_consent on public.profiles;
drop function if exists public.feedback_consent_revoked();
create or replace function public.admin_has_permission(p_role text,p_permission text)
returns boolean language sql immutable set search_path='' as $$
 select case
 when p_role='super_admin' then p_permission=any(array['admin.me','stats.read','users.read','users.lock',
   'users.reset_password','users.role','foods.read','foods.write','foods.import','foods.export','audit.read'])
 when p_role='support' then p_permission=any(array['admin.me','stats.read','users.read','users.lock','users.reset_password'])
 when p_role='content_admin' then p_permission=any(array['admin.me','stats.read','foods.read','foods.write','foods.import','foods.export'])
 else false end;
$$;
commit;
