-- Kiểm thử 14_support.sql. Chạy SAU 14 trong SQL Editor; toàn bộ nằm trong transaction và ROLLBACK ở cuối, không để lại dữ liệu.
-- Có phép thử sai thì dừng với thông báo FAIL; chạy hết in NOTICE "SUPPORT TEST: PASS".
begin;

insert into auth.users(id) values
  ('00000000-0000-0000-0000-0000000000a1'),('00000000-0000-0000-0000-0000000000b1'),
  ('00000000-0000-0000-0000-0000000000c1'),('00000000-0000-0000-0000-0000000000d1');
insert into public.profiles(id,role,display_name) values
  ('00000000-0000-0000-0000-0000000000a1','user','Người A'),
  ('00000000-0000-0000-0000-0000000000b1','user','Người B'),
  ('00000000-0000-0000-0000-0000000000c1','support','Hỗ trợ'),
  ('00000000-0000-0000-0000-0000000000d1','content_admin','Nội dung')
on conflict (id) do update set role=excluded.role,display_name=excluded.display_name;

insert into public.support_tickets(id,user_id,type,content) overriding system value
  values (990001,'00000000-0000-0000-0000-0000000000a1','bug','App lỗi khi chụp');

do $$
declare n int; res jsonb;
  a uuid:='00000000-0000-0000-0000-0000000000a1'; b uuid:='00000000-0000-0000-0000-0000000000b1';
  sup uuid:='00000000-0000-0000-0000-0000000000c1'; content uuid:='00000000-0000-0000-0000-0000000000d1';
begin
  -- Quyền admin
  res:=public.admin_execute_support(content,'tickets.list','{}','t');
  if (res->'error'->>'status')<>'403' then raise exception 'FAIL content_admin vào được ticket'; end if;
  res:=public.admin_execute_support(b,'tickets.list','{}','t');
  if (res->'error'->>'status')<>'403' then raise exception 'FAIL user vào được ticket'; end if;

  -- Admin trả lời: có tin, đổi trạng thái, báo cho người dùng, nhật ký không chứa nội dung
  res:=public.admin_execute_support(sup,'tickets.reply','{"id":990001,"content":"BI_MAT_NOI_DUNG"}','t');
  if res->>'ok'<>'true' then raise exception 'FAIL trả lời: %',res; end if;
  if (select status from public.support_tickets where id=990001)<>'in_progress' then raise exception 'FAIL trạng thái sau trả lời'; end if;
  if not exists(select 1 from public.user_notifications where user_id=a and title like '%#990001%') then raise exception 'FAIL không báo người dùng'; end if;
  if exists(select 1 from public.audit_logs where entity='support_tickets' and (before::text like '%BI_MAT%' or after::text like '%BI_MAT%')) then raise exception 'FAIL log chứa nội dung'; end if;
  if not exists(select 1 from public.audit_logs where action='tickets.reply' and entity_id='990001') then raise exception 'FAIL thiếu nhật ký'; end if;

  res:=public.admin_execute_support(sup,'tickets.list','{"status":"in_progress"}','t');
  if (res->'items'->0->>'needs_reply')<>'false' or (res->'items'->0->>'user_name')<>'Người A' then raise exception 'FAIL danh sách: %',res; end if;
  res:=public.admin_execute_support(sup,'tickets.detail','{"id":990001}','t');
  if jsonb_array_length(res->'messages')<>1 then raise exception 'FAIL chi tiết: %',res; end if;

  -- RLS: người A thấy và gửi được; B không thấy, không gửi được; không ai giả làm admin
  perform set_config('request.jwt.claims',json_build_object('sub',a,'role','authenticated')::text,true);
  set local role authenticated;
  select count(*) into n from public.support_messages where ticket_id=990001;
  if n<>1 then raise exception 'FAIL A không thấy tin: %',n; end if;
  insert into public.support_messages(ticket_id,sender,sender_id,content) values(990001,'user',a,'Cảm ơn');
  begin
    insert into public.support_messages(ticket_id,sender,sender_id,content) values(990001,'admin',a,'Giả admin');
    raise exception 'FAIL A giả được admin';
  exception when insufficient_privilege then null; end;

  perform set_config('request.jwt.claims',json_build_object('sub',b,'role','authenticated')::text,true);
  select count(*) into n from public.support_messages where ticket_id=990001;
  if n<>0 then raise exception 'FAIL B đọc được tin của A'; end if;
  select count(*) into n from public.support_tickets where id=990001;
  if n<>0 then raise exception 'FAIL B đọc được ticket của A'; end if;
  begin
    insert into public.support_messages(ticket_id,sender,sender_id,content) values(990001,'user',b,'Xen vào');
    raise exception 'FAIL B gửi được vào ticket của A';
  exception when insufficient_privilege then null; end;
  reset role;

  -- Tin của người dùng làm yêu cầu cần trả lời
  res:=public.admin_execute_support(sup,'tickets.list','{"status":"in_progress"}','t');
  if (res->'items'->0->>'needs_reply')<>'true' then raise exception 'FAIL chưa báo cần trả lời'; end if;

  -- Đóng: có thời điểm hoàn tất, báo người dùng; không ai gửi tiếp được
  res:=public.admin_execute_support(sup,'tickets.status','{"id":990001,"status":"done"}','t');
  if (select resolved_at from public.support_tickets where id=990001) is null then raise exception 'FAIL thiếu resolved_at'; end if;
  res:=public.admin_execute_support(sup,'tickets.reply','{"id":990001,"content":"Trễ"}','t');
  if (res->'error'->>'code')<>'TICKET_CLOSED' then raise exception 'FAIL admin trả lời ticket đã đóng'; end if;
  perform set_config('request.jwt.claims',json_build_object('sub',a,'role','authenticated')::text,true);
  set local role authenticated;
  begin
    insert into public.support_messages(ticket_id,sender,sender_id,content) values(990001,'user',a,'Còn lỗi');
    raise exception 'FAIL A gửi được vào ticket đã đóng';
  exception when insufficient_privilege then null; end;
  reset role;

  -- Mở lại: xóa thời điểm hoàn tất
  res:=public.admin_execute_support(sup,'tickets.status','{"id":990001,"status":"open"}','t');
  if (select resolved_at from public.support_tickets where id=990001) is not null then raise exception 'FAIL mở lại còn resolved_at'; end if;

  -- Không tìm thấy, trạng thái sai
  begin perform public.admin_execute_support(sup,'tickets.detail','{"id":1}','t'); raise exception 'FAIL detail không báo 404';
  exception when no_data_found then null; end;
  begin perform public.admin_execute_support(sup,'tickets.status','{"id":990001,"status":"x"}','t'); raise exception 'FAIL nhận trạng thái sai';
  exception when invalid_parameter_value then null; end;

  raise notice 'SUPPORT TEST: PASS';
end $$;

rollback;
