-- Hỗ trợ người dùng (U20, A14): trao đổi nhiều lượt trên support_tickets. Chạy SAU 01–13; chạy lại được.
-- Hoàn tác: 14_support_rollback.sql.
begin;

create table if not exists public.support_messages (
  id bigint generated always as identity primary key,
  ticket_id bigint not null references public.support_tickets(id) on delete cascade,
  sender text not null check (sender in ('user','admin')),
  sender_id uuid references public.profiles(id) on delete set null,
  content text not null check (char_length(content) between 1 and 2000),
  created_at timestamptz not null default now()
);
create index if not exists support_messages_ticket_time on public.support_messages(ticket_id, created_at);

alter table public.support_messages enable row level security;
revoke all on public.support_messages from anon, authenticated;
grant all on public.support_messages to service_role;
grant select on public.support_messages to authenticated;
grant insert (ticket_id, sender, sender_id, content) on public.support_messages to authenticated;

drop policy if exists support_messages_select_own on public.support_messages;
create policy support_messages_select_own on public.support_messages
  for select to authenticated using (exists (
    select 1 from public.support_tickets t where t.id = ticket_id and t.user_id = (select auth.uid())));
-- Người dùng chỉ gửi được với tư cách chính mình, vào yêu cầu của mình và yêu cầu chưa đóng.
drop policy if exists support_messages_insert_own on public.support_messages;
create policy support_messages_insert_own on public.support_messages
  for insert to authenticated with check (
    sender = 'user' and sender_id = (select auth.uid()) and exists (
      select 1 from public.support_tickets t
      where t.id = ticket_id and t.user_id = (select auth.uid()) and t.status <> 'done'));
drop policy if exists support_messages_active_user_only on public.support_messages;
create policy support_messages_active_user_only on public.support_messages as restrictive for all to authenticated
  using ((select public.is_active_user())) with check ((select public.is_active_user()));

create or replace function public.admin_has_permission(p_role text,p_permission text)
returns boolean language sql immutable set search_path='' as $$
 select case
 when p_role='super_admin' then p_permission=any(array['admin.me','stats.read','users.read','users.lock',
   'users.reset_password','users.role','foods.read','foods.write','foods.import','foods.export','audit.read',
   'suggestions.review','feedback.review','feedback.export','ai.read','chat.reported','settings.write','reports.read',
   'tickets.manage'])
 when p_role='support' then p_permission=any(array['admin.me','stats.read','users.read','users.lock','users.reset_password',
   'tickets.manage'])
 when p_role='content_admin' then p_permission=any(array['admin.me','stats.read','foods.read','foods.write','foods.import','foods.export',
   'suggestions.review','feedback.review','feedback.export'])
 else false end;
$$;

create or replace function public.admin_execute_support(p_actor uuid,p_operation text,p_payload jsonb,p_request_id text)
returns jsonb language plpgsql security definer set search_path='' as $$
declare r text; result jsonb; sz int; offst int; v_ticket public.support_tickets; v_status text; v_id bigint;
begin
  select role into r from public.profiles where id=p_actor and not is_locked for share;
  if not coalesce(public.admin_has_permission(r,'tickets.manage'),false) then
    perform public.admin_record_event(p_actor,'permission.denied','tickets.manage',null,p_request_id);
    return jsonb_build_object('error',jsonb_build_object('status',403,'code','PERMISSION_DENIED','message','Không có quyền'));
  end if;
  perform set_config('nutrisnap.actor',p_actor::text,true);
  perform set_config('nutrisnap.action',p_operation,true);
  perform set_config('nutrisnap.request_id',left(p_request_id,128),true);
  sz:=least(greatest(coalesce((p_payload->>'page_size')::int,20),1),100);
  offst:=least(greatest(coalesce((p_payload->>'offset')::int,0),0),1000000);
  v_status:=p_payload->>'status';
  v_id:=(p_payload->>'id')::bigint;

  if p_operation='tickets.list' then
    select jsonb_build_object(
      'total',(select count(*) from public.support_tickets t where t.status=v_status or v_status is null),
      'items',coalesce(jsonb_agg(jsonb_build_object('id',s.id,'type',s.type,'content',left(s.content,200),'status',s.status,
        'created_at',s.created_at,'user_name',s.display_name,'needs_reply',s.status<>'done' and coalesce(s.last_sender,'user')='user')
        order by s.created_at desc,s.id desc),'[]'))
    into result from (
      select t.*,p.display_name,
        (select m.sender from public.support_messages m where m.ticket_id=t.id order by m.created_at desc,m.id desc limit 1) last_sender
      from public.support_tickets t left join public.profiles p on p.id=t.user_id
      where t.status=v_status or v_status is null
      order by t.created_at desc,t.id desc limit sz offset offst) s;
    return result;
  end if;

  if p_operation='tickets.detail' then
    select jsonb_build_object('id',t.id,'type',t.type,'content',t.content,'status',t.status,'created_at',t.created_at,
      'resolved_at',t.resolved_at,'user_name',p.display_name,
      'messages',(select coalesce(jsonb_agg(jsonb_build_object('id',m.id,'sender',m.sender,'content',m.content,'created_at',m.created_at)
        order by m.created_at,m.id),'[]') from public.support_messages m where m.ticket_id=t.id))
    into result from public.support_tickets t left join public.profiles p on p.id=t.user_id where t.id=v_id;
    if result is null then raise exception 'ticket' using errcode='P0002'; end if;
    return result;
  end if;

  select * into v_ticket from public.support_tickets where id=v_id for update;
  if not found then raise exception 'ticket' using errcode='P0002'; end if;

  if p_operation='tickets.reply' then
    if v_ticket.status='done' then
      return jsonb_build_object('error',jsonb_build_object('status',409,'code','TICKET_CLOSED','message','Yêu cầu đã đóng, hãy mở lại trước khi trả lời'));
    end if;
    insert into public.support_messages(ticket_id,sender,sender_id,content) values(v_id,'admin',p_actor,p_payload->>'content');
    update public.support_tickets set status='in_progress',handled_by=p_actor where id=v_id;
    if v_ticket.user_id is not null then
      insert into public.user_notifications(user_id,title,body)
      values(v_ticket.user_id,'Hỗ trợ đã trả lời yêu cầu #'||v_id,left(p_payload->>'content',200));
    end if;
    -- Nhật ký chỉ ghi trạng thái, không chép nội dung trao đổi của người dùng.
    perform public.admin_log_change(p_actor,'tickets.reply','support_tickets',v_id::text,
      jsonb_build_object('status',v_ticket.status),jsonb_build_object('status','in_progress'),p_request_id);
    return jsonb_build_object('ok',true);
  end if;

  if p_operation='tickets.status' then
    if v_status is null or v_status not in ('open','in_progress','done') then raise exception 'status' using errcode='22023'; end if;
    update public.support_tickets set status=v_status,handled_by=p_actor,
      resolved_at=case when v_status='done' then now() end where id=v_id;
    if v_status='done' and v_ticket.status<>'done' and v_ticket.user_id is not null then
      insert into public.user_notifications(user_id,title,body)
      values(v_ticket.user_id,'Yêu cầu hỗ trợ #'||v_id||' đã hoàn tất','Nếu vẫn cần trợ giúp, bạn có thể tạo yêu cầu mới.');
    end if;
    perform public.admin_log_change(p_actor,'tickets.status','support_tickets',v_id::text,
      jsonb_build_object('status',v_ticket.status),jsonb_build_object('status',v_status),p_request_id);
    return jsonb_build_object('ok',true);
  end if;
  raise exception 'operation' using errcode='22023';
end $$;
revoke all on function public.admin_execute_support(uuid,text,jsonb,text) from public,anon,authenticated;
grant execute on function public.admin_execute_support(uuid,text,jsonb,text) to service_role;
commit;
