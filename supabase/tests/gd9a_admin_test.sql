-- KIỂM THỬ TỰ ĐỘNG SQL TRÊN DỰ ÁN TEST RIÊNG sau migration 12.
-- Toàn bộ fixture/thay đổi/trigger kiểm thử được ROLLBACK, kể cả các vai trò tạm.
-- Chạy bằng SQL Editor hoặc psql -v ON_ERROR_STOP=1 -f supabase/tests/gd9a_admin_test.sql.
begin;
set local lock_timeout='5s';
set local statement_timeout='30s';
select pg_advisory_xact_lock(901209);

do $$ begin
  if has_function_privilege('anon','public.is_active_user()','EXECUTE') then
    raise exception 'FAIL: anonymous caller can execute active-session helper';
  end if;
  if not has_function_privilege('authenticated','public.is_active_user()','EXECUTE') then
    raise exception 'FAIL: authenticated RLS helper unavailable';
  end if;
end $$;

-- Fixture UUID cố định chỉ tồn tại trong transaction; không dùng tài khoản người thật.
insert into auth.users(id,email,raw_user_meta_data) values
 ('09000000-0000-4000-8000-000000000001','gd9-sql-admin@nutrisnap.test','{"accepted_terms":"true"}'),
 ('09000000-0000-4000-8000-000000000002','gd9-sql-user@nutrisnap.test','{"accepted_terms":"true"}');
update public.profiles set role='super_admin' where id='09000000-0000-4000-8000-000000000001';

-- Chứng minh GRANT/RLS chặn gọi trực tiếp, không chỉ dựa vào FastAPI.
select set_config('request.jwt.claims','{"sub":"09000000-0000-4000-8000-000000000002","role":"authenticated"}',true);
set local role authenticated;
do $$ begin
  begin
    update public.profiles set role='super_admin' where id=auth.uid();
    raise exception 'FAIL: self elevation succeeded';
  exception when insufficient_privilege then null; end;
  begin
    update public.profiles set is_locked=true,locked_reason='forged reason' where id=auth.uid();
    raise exception 'FAIL: lock columns writable';
  exception when insufficient_privilege then null; end;
  begin
    perform public.admin_execute(auth.uid(),'users.list','{}','forged');
    raise exception 'FAIL: authenticated can execute admin RPC';
  exception when insufficient_privilege then null; end;
end $$;
reset role;
select set_config('request.jwt.claims','{}',true);

-- Tạm chỉ để một super_admin hoạt động trong transaction, không lưu thay đổi này.
update public.profiles set role='user'
where role='super_admin' and id<>'09000000-0000-4000-8000-000000000001';
do $$ declare a uuid:='09000000-0000-4000-8000-000000000001'; out jsonb; begin
  begin update public.profiles set role='user' where id=a;
    raise exception 'FAIL: last admin demoted';
  exception when check_violation then null; end;
  begin update public.profiles set is_locked=true,locked_reason='test reason' where id=a;
    raise exception 'FAIL: last admin locked';
  exception when check_violation then null; end;
  begin delete from auth.users where id=a;
    raise exception 'FAIL: last admin deleted through auth cascade';
  exception when check_violation then null; end;
  out:=public.admin_execute(a,'users.lock',jsonb_build_object('id',a,'is_locked',true,'reason','self lock test'),'gd9-self');
  if (out->'error'->>'code') is distinct from 'SELF_LOCK_FORBIDDEN' then raise exception 'FAIL: self lock check'; end if;
  out:=public.admin_execute('09000000-0000-4000-8000-000000000002','users.list','{}','gd9-denied');
  if (out->'error'->>'status') is distinct from '403' then raise exception 'FAIL: permission check'; end if;
  if not exists(select 1 from public.audit_logs where request_id='gd9-denied' and action='permission.denied') then
    raise exception 'FAIL: permission denial missing audit'; end if;
end $$;

-- Preview không ghi foods/audit/imports. Commit lặp cùng key không tạo dòng/log mới.
do $$ declare a uuid:='09000000-0000-4000-8000-000000000001';
  body jsonb:='{"code":"gd9-sql-fixture","name_vi":"GD9 SQL Fixture","category":"test","food_kind":"dish",
    "kcal_100g":100,"protein_100g":5,"carb_100g":10,"fat_100g":4,"default_serving_g":100,
    "source":"custom","source_ref":"Nguồn kiểm thử SQL","needs_verification":false,"aliases":["GD9 alias"]}';
  preview jsonb; result jsonb; v_food_id bigint; before_n bigint; after_n bigint; v_meal_id bigint;
begin
  select count(*) into before_n from public.audit_logs;
  preview:=public.admin_execute(a,'foods.preview',jsonb_build_object('rows',jsonb_build_array(body)),'gd9-preview');
  if exists(select 1 from public.foods where code='gd9-sql-fixture') then raise exception 'FAIL: preview wrote food'; end if;
  select count(*) into after_n from public.audit_logs;
  if before_n<>after_n then raise exception 'FAIL: preview wrote audit'; end if;
  result:=public.admin_execute(a,'foods.commit',jsonb_build_object('rows',preview,
    'idempotency_key','09000000-0000-4000-8000-000000000003','hash','fixture-hash'),'gd9-commit');
  if (result->>'processed') is distinct from '1' then raise exception 'FAIL: import result %',result; end if;
  select count(*) into before_n from public.audit_logs;
  perform public.admin_execute(a,'foods.commit',jsonb_build_object('rows',preview,
    'idempotency_key','09000000-0000-4000-8000-000000000003','hash','fixture-hash'),'gd9-commit');
  if (select count(*) from public.foods where code='gd9-sql-fixture')<>1 then raise exception 'FAIL: duplicate import'; end if;
  if (select count(*) from public.audit_logs)<>before_n then raise exception 'FAIL: replay added audit'; end if;
  if not exists(select 1 from public.audit_logs where action='foods.import' and request_id='gd9-commit') then
    raise exception 'FAIL: import summary missing'; end if;
  select id into v_food_id from public.foods where code='gd9-sql-fixture';
  if not exists(select 1 from public.audit_logs where entity='foods' and entity_id=v_food_id::text
    and before is null and after->>'code'='gd9-sql-fixture') then raise exception 'FAIL: food audit missing'; end if;

  -- Snapshot không tham chiếu số liệu hiện tại của food khi đọc lịch sử.
  insert into public.meals(user_id,meal_type,eaten_at,source) values(a,'lunch',now(),'manual') returning id into v_meal_id;
  insert into public.meal_items(meal_id,food_id,name_snapshot,grams,kcal,protein,carb,fat)
    values(v_meal_id,v_food_id,'Tên đã chụp',100,100,5,10,4);
  perform public.admin_execute(a,'foods.save',jsonb_build_object('id',v_food_id,
    'food',body||'{"kcal_100g":200,"name_vi":"GD9 Updated Fixture"}'),'gd9-update');
  if not exists(select 1 from public.meal_items where meal_items.meal_id=v_meal_id
    and name_snapshot='Tên đã chụp' and kcal=100 and protein=5 and carb=10 and fat=4) then
    raise exception 'FAIL: history changed'; end if;
end $$;

-- Một dòng sau bị lỗi thì dòng trước và audit của nó cũng phải rollback.
do $$ declare
  a uuid:='09000000-0000-4000-8000-000000000001';
  first_food jsonb:='{"code":"gd9-import-must-rollback","name_vi":"GD9 import rollback","category":"test",
    "food_kind":"dish","kcal_100g":100,"protein_100g":5,"carb_100g":10,"fat_100g":4,
    "source":"custom","source_ref":"Nguồn SQL test"}';
  second_food jsonb; private_food public.foods;
begin
  insert into public.foods(code,name_vi,kcal_100g,source,source_ref,owner_id)
    values('gd9-private-fixture','GD9 private',100,'custom','SQL test',
           '09000000-0000-4000-8000-000000000002') returning * into private_food;
  second_food:=first_food||'{"code":"gd9-private-fixture","name_vi":"GD9 private"}';
  begin
    perform public.admin_execute(a,'foods.commit',jsonb_build_object('rows',jsonb_build_array(
      jsonb_build_object('food',first_food,'expected_updated_at',null),
      jsonb_build_object('food',second_food,'expected_updated_at',private_food.updated_at)),
      'idempotency_key','09000000-0000-4000-8000-000000000004','hash','missing-row-test'),'gd9-import-missing');
    raise exception 'FAIL: missing public food did not abort import';
  exception when sqlstate 'P0002' then null;
  end;
  if exists(select 1 from public.foods where code='gd9-import-must-rollback')
     or exists(select 1 from public.audit_logs where request_id='gd9-import-missing') then
    raise exception 'FAIL: partial import or audit committed after missing food';
  end if;

  select to_jsonb(f) into second_food from public.foods f where code='gd9-sql-fixture';
  begin
    perform public.admin_execute(a,'foods.commit',jsonb_build_object('rows',jsonb_build_array(
      jsonb_build_object('food',first_food,'expected_updated_at',null),
      jsonb_build_object('food',second_food,'expected_updated_at',
        (second_food->>'updated_at')::timestamptz-interval '1 second')),
      'idempotency_key','09000000-0000-4000-8000-000000000005','hash','stale-row-test'),'gd9-import-stale');
    raise exception 'FAIL: stale preview did not abort import';
  exception when sqlstate 'PT409' then null;
  end;
  if exists(select 1 from public.foods where code='gd9-import-must-rollback')
     or exists(select 1 from public.audit_logs where request_id='gd9-import-stale') then
    raise exception 'FAIL: partial import or audit committed after stale preview';
  end if;
end $$;

-- Audit: chặn cả sửa actor_id thành NULL và xóa khi chạy bằng chủ DB.
do $$ declare log_id bigint; begin
  select id into log_id from public.audit_logs where request_id='gd9-commit' order by id limit 1;
  begin update public.audit_logs set actor_id=null where id=log_id;
    raise exception 'FAIL: audit actor modified';
  exception when insufficient_privilege then null; end;
  begin delete from public.audit_logs where id=log_id;
    raise exception 'FAIL: audit deleted';
  exception when insufficient_privilege then null; end;
  if has_table_privilege('service_role','public.audit_logs','UPDATE')
     or has_table_privilege('service_role','public.audit_logs','DELETE')
     or has_table_privilege('service_role','public.audit_logs','TRUNCATE') then
    raise exception 'FAIL: service_role may mutate audit'; end if;
end $$;

-- Ép ghi audit thất bại; toàn bộ food + alias phải rollback theo subtransaction.
create function pg_temp.fail_gd9_audit() returns trigger language plpgsql as $$
begin if new.request_id='gd9-force-audit-failure' then raise exception 'injected audit failure'; end if; return new; end $$;
create trigger gd9_fail_audit before insert on public.audit_logs for each row execute function pg_temp.fail_gd9_audit();
do $$ begin
  begin
    perform public.admin_execute('09000000-0000-4000-8000-000000000001','foods.save',
      '{"food":{"code":"gd9-must-rollback","name_vi":"GD9 rollback","category":"test","food_kind":"dish",
      "kcal_100g":100,"protein_100g":5,"carb_100g":10,"fat_100g":4,"source":"custom","source_ref":"test source"}}',
      'gd9-force-audit-failure');
    raise exception 'FAIL: audit failure ignored';
  exception when raise_exception then
    if sqlerrm<>'injected audit failure' then raise; end if;
  end;
  if exists(select 1 from public.foods where code='gd9-must-rollback') then raise exception 'FAIL: unaudited change persisted'; end if;
end $$;
drop trigger gd9_fail_audit on public.audit_logs;

-- Lý do bắt buộc phải được lưu trong audit; alias không tồn tại trả 404; preview báo món đã xóa mềm.
do $$ declare
  a uuid:='09000000-0000-4000-8000-000000000001'; u uuid:='09000000-0000-4000-8000-000000000002';
  out jsonb; v_food_id bigint;
begin
  out:=public.admin_execute(a,'users.role',jsonb_build_object('id',u,'role','support','reason','Phân công hỗ trợ ca tối'),'gd9-role-reason');
  if (out->>'ok') is distinct from 'true' then raise exception 'FAIL: role change %',out; end if;
  if not exists(select 1 from public.audit_logs where request_id='gd9-role-reason' and entity='profiles'
    and after->>'role'='support' and after->>'reason'='Phân công hỗ trợ ca tối') then
    raise exception 'FAIL: role change reason missing from audit'; end if;
  out:=public.admin_execute(a,'users.lock',jsonb_build_object('id',u,'is_locked',false,'reason','Mở khóa theo yêu cầu'),'gd9-unlock-reason');
  if not exists(select 1 from public.audit_logs where request_id='gd9-unlock-reason'
    and after->>'reason'='Mở khóa theo yêu cầu') then
    raise exception 'FAIL: unlock reason missing from audit'; end if;
  out:=public.admin_execute(a,'users.reset.requested',jsonb_build_object('id',u,'reason','Người dùng quên mật khẩu'),'gd9-reset-reason');
  if not exists(select 1 from public.audit_logs where request_id='gd9-reset-reason'
    and after->>'reason'='Người dùng quên mật khẩu') then
    raise exception 'FAIL: reset reason missing from audit'; end if;

  select id into v_food_id from public.foods where code='gd9-sql-fixture';
  out:=public.admin_execute(a,'aliases.delete',jsonb_build_object('id',v_food_id,'alias_id',-1),'gd9-alias-404');
  if (out->'error'->>'status') is distinct from '404' then raise exception 'FAIL: missing alias returned %',out; end if;
  perform public.admin_execute(a,'foods.delete',jsonb_build_object('id',v_food_id),'gd9-soft-delete');
  out:=public.admin_execute(a,'foods.preview',jsonb_build_object('rows',jsonb_build_array(
    jsonb_build_object('code','gd9-sql-fixture','name_vi','GD9 Updated Fixture'))),'gd9-preview-deleted');
  if (out->0->>'deleted') is distinct from 'true' or (out->0->>'action') is distinct from 'update' then
    raise exception 'FAIL: preview does not flag soft-deleted food %',out; end if;
end $$;

-- Dashboard tự tổng hợp ở server; Android không cộng các dòng daily.
do $$ declare
  result jsonb;
  start_at timestamptz:=date_trunc('day',now());
  new_users bigint; scans bigint; successful bigint;
begin
  result:=public.admin_execute('09000000-0000-4000-8000-000000000001','stats.overview',
    jsonb_build_object('from',start_at,'to',start_at+interval '7 days'),'gd9-dashboard');
  select sum((day->>'new_users')::bigint),sum((day->>'scans')::bigint),
         sum((day->>'successful_scans')::bigint)
    into new_users,scans,successful from jsonb_array_elements(result->'daily') day;
  if (result->>'new_users')::bigint is distinct from new_users
     or (result->>'scans')::bigint is distinct from scans
     or (result->>'successful_scans')::bigint is distinct from successful then
    raise exception 'FAIL: dashboard summary does not match daily values';
  end if;
  if scans=0 and result->'success_rate' is distinct from 'null'::jsonb then
    raise exception 'FAIL: empty scan success rate must be null';
  end if;
end $$;
rollback;
