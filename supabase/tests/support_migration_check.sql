-- KIỂM TRA CHỈ ĐỌC: migration 14_support.sql đã áp dụng đầy đủ chưa.
-- Chạy trong Supabase SQL Editor (production hoặc test). Không ghi, không đổi dữ liệu:
-- chỉ đọc pg_catalog và gọi hàm immutable admin_has_permission.
-- Mỗi dòng là một hạng mục; mọi dòng phải có ok = true. Bản rollback (14_support_rollback.sql)
-- giữ lại bảng nên chỉ thấy bảng tồn tại là CHƯA đủ — các dòng hàm/quyền sẽ báo false.
with t as (select to_regclass('public.support_messages') as rel),
     f as (select to_regprocedure('public.admin_execute_support(uuid,text,jsonb,text)') as fn)
select '01 bảng support_messages tồn tại' as hang_muc, (select rel is not null from t) as ok
union all
select '02 đủ 6 cột đúng kiểu',
  (select count(*) = 6 from information_schema.columns c
    where c.table_schema = 'public' and c.table_name = 'support_messages'
      and (c.column_name, c.data_type) in (('id','bigint'),('ticket_id','bigint'),('sender','text'),
           ('sender_id','uuid'),('content','text'),('created_at','timestamp with time zone')))
union all
select '03 khóa ngoại ticket_id → support_tickets, ON DELETE CASCADE',
  exists (select 1 from pg_constraint k where k.conrelid = (select rel from t) and k.contype = 'f'
          and k.confrelid = 'public.support_tickets'::regclass and k.confdeltype = 'c')
union all
select '04 ràng buộc CHECK (sender, độ dài content)',
  (select count(*) >= 2 from pg_constraint k where k.conrelid = (select rel from t) and k.contype = 'c')
union all
select '05 chỉ mục support_messages_ticket_time',
  to_regclass('public.support_messages_ticket_time') is not null
union all
select '06 bật RLS', coalesce((select relrowsecurity from pg_class where oid = (select rel from t)), false)
union all
select '07 policy support_messages_select_own (SELECT)',
  exists (select 1 from pg_policies where schemaname = 'public' and tablename = 'support_messages'
          and policyname = 'support_messages_select_own' and cmd = 'SELECT' and permissive = 'PERMISSIVE')
union all
select '08 policy support_messages_insert_own (INSERT)',
  exists (select 1 from pg_policies where schemaname = 'public' and tablename = 'support_messages'
          and policyname = 'support_messages_insert_own' and cmd = 'INSERT')
union all
select '09 policy support_messages_active_user_only là RESTRICTIVE',
  exists (select 1 from pg_policies where schemaname = 'public' and tablename = 'support_messages'
          and policyname = 'support_messages_active_user_only' and permissive = 'RESTRICTIVE')
union all
select '10 authenticated được SELECT',
  case when (select rel from t) is null then false
       else has_table_privilege('authenticated', 'public.support_messages', 'SELECT') end
union all
select '11 authenticated chỉ INSERT 4 cột (ticket_id, sender, sender_id, content)',
  case when (select rel from t) is null then false
       else has_column_privilege('authenticated', 'public.support_messages', 'content', 'INSERT')
        and has_column_privilege('authenticated', 'public.support_messages', 'ticket_id', 'INSERT')
        and not has_column_privilege('authenticated', 'public.support_messages', 'id', 'INSERT')
        and not has_column_privilege('authenticated', 'public.support_messages', 'created_at', 'INSERT')
        and not has_table_privilege('authenticated', 'public.support_messages', 'UPDATE')
        and not has_table_privilege('authenticated', 'public.support_messages', 'DELETE') end
union all
select '12 anon không đọc được',
  case when (select rel from t) is null then false
       else not has_table_privilege('anon', 'public.support_messages', 'SELECT') end
union all
select '13 admin_has_permission: support có tickets.manage', public.admin_has_permission('support', 'tickets.manage')
union all
select '14 admin_has_permission: super_admin có tickets.manage', public.admin_has_permission('super_admin', 'tickets.manage')
union all
select '15 admin_has_permission: content_admin KHÔNG có tickets.manage', not public.admin_has_permission('content_admin', 'tickets.manage')
union all
select '16 admin_has_permission: user KHÔNG có tickets.manage', not coalesce(public.admin_has_permission('user', 'tickets.manage'), false)
union all
select '17 hàm admin_execute_support tồn tại, SECURITY DEFINER, cố định search_path',
  coalesce((select p.prosecdef and exists (select 1 from unnest(coalesce(p.proconfig, '{}')) c where c like 'search_path=%')
            from pg_proc p where p.oid = (select fn from f)), false)
union all
select '18 chỉ service_role được EXECUTE admin_execute_support',
  case when (select fn from f) is null then false
       else has_function_privilege('service_role', (select fn from f), 'EXECUTE')
        and not has_function_privilege('authenticated', (select fn from f), 'EXECUTE')
        and not has_function_privilege('anon', (select fn from f), 'EXECUTE') end
union all
select '19 policy phía người dùng của support_tickets (từ 02_rls.sql)',
  (select count(*) = 2 from pg_policies where schemaname = 'public' and tablename = 'support_tickets'
     and policyname in ('support_tickets_select_own', 'support_tickets_insert_own'))
order by 1;
