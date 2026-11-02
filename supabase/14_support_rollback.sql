-- Hoàn tác tính năng hỗ trợ. Giữ bảng support_messages để không mất nội dung trao đổi đã có.
begin;
drop function if exists public.admin_execute_support(uuid,text,jsonb,text);
drop policy if exists support_messages_insert_own on public.support_messages;
revoke insert on public.support_messages from authenticated;
create or replace function public.admin_has_permission(p_role text,p_permission text)
returns boolean language sql immutable set search_path='' as $$
 select case
 when p_role='super_admin' then p_permission=any(array['admin.me','stats.read','users.read','users.lock',
   'users.reset_password','users.role','foods.read','foods.write','foods.import','foods.export','audit.read',
   'suggestions.review','feedback.review','feedback.export','ai.read','chat.reported','settings.write','reports.read'])
 when p_role='support' then p_permission=any(array['admin.me','stats.read','users.read','users.lock','users.reset_password'])
 when p_role='content_admin' then p_permission=any(array['admin.me','stats.read','foods.read','foods.write','foods.import','foods.export',
   'suggestions.review','feedback.review','feedback.export'])
 else false end;
$$;
commit;
