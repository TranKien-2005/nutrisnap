-- GĐ8A.1: chạy sau 10_gd8_crisis.sql, có thể chạy lại. Không sửa/xóa dữ liệu cũ.
begin;
create table if not exists public.ai_consents (
  user_id uuid primary key references auth.users(id) on delete cascade,
  version text not null,
  accepted_at timestamptz,
  revoked_at timestamptz
);
create table if not exists public.ai_operations (
  user_id uuid not null references auth.users(id) on delete cascade,
  client_message_id uuid not null,
  kind text not null check (kind in ('chat','menu')),
  request_hash text not null,
  status text not null default 'processing' check (status in ('processing','completed','failed')),
  response jsonb,
  created_at timestamptz not null default now(),
  primary key (user_id, client_message_id)
);
alter table public.ai_consents enable row level security;
alter table public.ai_operations enable row level security;
revoke all on public.ai_consents, public.ai_operations from anon, authenticated;
grant select on public.ai_consents to authenticated;
grant all on public.ai_consents, public.ai_operations to service_role;
drop policy if exists consent_read_own on public.ai_consents;
create policy consent_read_own on public.ai_consents for select to authenticated using (auth.uid() = user_id);

-- Chỉ service_role được claim; unique index xử lý hai request đồng thời giữa các worker.
create or replace function public.claim_ai_operation(p_user_id uuid, p_client_id uuid, p_kind text, p_hash text)
returns jsonb language plpgsql security definer set search_path = public as $$
declare inserted boolean; saved public.ai_operations;
begin
  perform pg_advisory_xact_lock(hashtextextended(p_user_id::text, 0));
  insert into public.ai_operations(user_id, client_message_id, kind, request_hash)
  values(p_user_id, p_client_id, p_kind, p_hash) on conflict do nothing;
  inserted := found;
  select * into saved from public.ai_operations
    where user_id = p_user_id and client_message_id = p_client_id;
  return jsonb_build_object('claimed', inserted, 'operation', to_jsonb(saved));
end $$;
revoke all on function public.claim_ai_operation(uuid,uuid,text,text) from public, anon, authenticated;
grant execute on function public.claim_ai_operation(uuid,uuid,text,text) to service_role;

-- Xóa lịch sử phải xóa cả nội dung trong bản ghi replay để không khôi phục tin đã xóa.
create or replace function public.clear_ai_chat(p_user_id uuid)
returns jsonb language plpgsql security definer set search_path = public as $$
declare n integer;
begin
  -- Khóa cùng user với claim để tránh xóa khi một worker khác vừa bắt đầu chat.
  perform pg_advisory_xact_lock(hashtextextended(p_user_id::text, 0));
  if exists(select 1 from public.ai_operations where user_id=p_user_id and kind='chat' and status='processing') then
    return jsonb_build_object('processing', true, 'deleted', 0);
  end if;
  delete from public.chat_messages where user_id=p_user_id;
  get diagnostics n = row_count;
  update public.ai_operations set status='failed', response='{"status":410,"code":"CHAT_HISTORY_DELETED","message":"Lịch sử của yêu cầu này đã được xóa."}'::jsonb
    where user_id=p_user_id and kind='chat';
  return jsonb_build_object('processing', false, 'deleted', n);
end $$;
revoke all on function public.clear_ai_chat(uuid) from public, anon, authenticated;
grant execute on function public.clear_ai_chat(uuid) to service_role;
commit;

-- Không tự giải phóng processing theo thời gian: worker có thể vẫn đang gọi Gemini.
-- Khi worker chết, quản trị viên phải kiểm tra tin nhắn/thực đơn/ai_requests trước khi xử lý bản ghi.
-- Hoàn tác có chủ đích (mất đồng ý và kết quả chống trùng):
-- drop function public.claim_ai_operation(uuid,uuid,text,text);
-- drop function public.clear_ai_chat(uuid);
-- drop table public.ai_operations, public.ai_consents;
