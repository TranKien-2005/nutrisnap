-- GĐ9A Đợt 1. Chạy SAU 01–11; chạy lại được. Hoàn tác: 12_gd9a_admin_rollback.sql.
begin;
alter table public.profiles add column if not exists sessions_revoked_before timestamptz;
alter table public.audit_logs add column if not exists request_id text;

-- Giữ UUID actor làm dấu vết, không giữ FK để việc xóa tài khoản không sửa log.
alter table public.audit_logs drop constraint if exists audit_logs_actor_id_fkey;
create or replace function public.prevent_audit_log_change() returns trigger
language plpgsql set search_path = '' as $$
begin
  raise exception 'audit_logs is append only' using errcode='42501';
end $$;
revoke update, delete, truncate on public.audit_logs from public, anon, authenticated, service_role;
create or replace function public.admin_no_truncate() returns trigger
language plpgsql set search_path = '' as $$
begin raise exception 'truncate forbidden' using errcode='42501'; end $$;
drop trigger if exists audit_logs_no_truncate on public.audit_logs;
create trigger audit_logs_no_truncate before truncate on public.audit_logs
for each statement execute function public.admin_no_truncate();

-- Mỗi phiên bị khóa bị thu hồi vĩnh viễn ở lớp ứng dụng, kể cả sau mở khóa/refresh.
-- Không ghi/xóa trực tiếp các bảng Auth do Supabase quản lý.
create or replace function public.admin_session_allowed(p_user uuid, p_session uuid)
returns boolean language sql stable security definer set search_path = '' as $$
  select exists(select 1 from public.profiles p where p.id=p_user and not p.is_locked
    and ((p.sessions_revoked_before is null and p.role='user') or exists(
      select 1 from auth.sessions s where s.id=p_session and s.user_id=p_user
      and (p.sessions_revoked_before is null or s.created_at > p.sessions_revoked_before))));
$$;
create or replace function public.is_active_user() returns boolean
language sql stable security definer set search_path = '' as $$
  select public.admin_session_allowed(auth.uid(), nullif(auth.jwt()->>'session_id','')::uuid);
$$;
revoke all on function public.admin_session_allowed(uuid,uuid) from public, anon, authenticated;
grant execute on function public.admin_session_allowed(uuid,uuid) to service_role;
-- Helper chỉ phục vụ RLS của phiên đăng nhập; không mở RPC cho anon/PUBLIC.
revoke all on function public.is_active_user() from public, anon;
grant execute on function public.is_active_user() to authenticated;

-- Quyền cột + trigger là hai lớp độc lập chống tự nâng quyền.
revoke update on public.profiles from authenticated;
grant update(display_name,avatar_path,gender,birth_date,height_cm,weight_kg,activity_level,
             diet_type,allergies,health_flags,share_images_for_training) on public.profiles to authenticated;
create or replace function public.admin_guard_profile() returns trigger
language plpgsql security definer set search_path = '' as $$
declare actor uuid := nullif(current_setting('nutrisnap.actor',true),'')::uuid;
begin
  if tg_op='UPDATE' and (new.role,new.is_locked,new.locked_reason,new.sessions_revoked_before)
     is distinct from (old.role,old.is_locked,old.locked_reason,old.sessions_revoked_before) then
    if coalesce(auth.role(),'') in ('authenticated','anon') then
      raise exception 'protected profile columns' using errcode='42501';
    end if;
    if auth.role()='service_role' and actor is null then
      raise exception 'use admin RPC' using errcode='42501';
    end if;
    if actor=old.id and new.is_locked then
      raise exception 'cannot lock yourself' using errcode='23514';
    end if;
  end if;
  if old.role='super_admin' and not old.is_locked then
    -- Cùng khóa với RPC đổi vai trò/khóa; đếm lại sau khi lấy khóa.
    perform pg_advisory_xact_lock(901209);
    if tg_op='DELETE' then
      if not exists(select 1 from public.profiles where role='super_admin' and not is_locked and id<>old.id) then
        raise exception 'last super admin' using errcode='23514';
      end if;
    elsif new.role<>'super_admin' or new.is_locked then
      if not exists(select 1 from public.profiles where role='super_admin' and not is_locked and id<>old.id) then
        raise exception 'last super admin' using errcode='23514';
      end if;
    end if;
  end if;
  if tg_op='DELETE' then return old; end if;
  return new;
end $$;
drop trigger if exists admin_guard_profile on public.profiles;
create trigger admin_guard_profile before update or delete on public.profiles
for each row execute function public.admin_guard_profile();
drop trigger if exists profiles_no_truncate on public.profiles;
create trigger profiles_no_truncate before truncate on public.profiles
for each statement execute function public.admin_no_truncate();

-- Áp dụng trạng thái phiên cả cho bảng mới và Storage; signed URL đã cấp sống đến hết TTL.
do $$ declare t text; begin
  foreach t in array array['profiles','ai_consents','ai_operations'] loop
    execute format('drop policy if exists gd9_active_session on public.%I',t);
    execute format('create policy gd9_active_session on public.%I as restrictive for all to authenticated
      using ((select public.is_active_user())) with check ((select public.is_active_user()))',t);
  end loop;
end $$;
drop policy if exists gd9_storage_session on storage.objects;
create policy gd9_storage_session on storage.objects as restrictive for all to authenticated
using ((select public.is_active_user())) with check ((select public.is_active_user()));

create table if not exists public.admin_imports (
  actor_id uuid not null, idempotency_key uuid not null, payload_hash text not null,
  result jsonb not null, created_at timestamptz not null default now(),
  primary key(actor_id,idempotency_key)
);
create table if not exists public.admin_rate_windows (
  key text primary key, window_start timestamptz not null, hits integer not null
);
alter table public.admin_imports enable row level security;
alter table public.admin_rate_windows enable row level security;
revoke all on public.admin_imports,public.admin_rate_windows from public,anon,authenticated,service_role;

create or replace function public.admin_rate_limit(p_key text,p_limit int,p_seconds int)
returns boolean language plpgsql security definer set search_path = '' as $$
declare n int; begin
  if p_limit not between 1 and 1000 or p_seconds not between 1 and 3600 then
    raise exception 'invalid rate' using errcode='22023'; end if;
  insert into public.admin_rate_windows as w(key,window_start,hits) values(p_key,clock_timestamp(),1)
  on conflict(key) do update set
    hits=case when w.window_start < clock_timestamp()-make_interval(secs=>p_seconds) then 1 else w.hits+1 end,
    window_start=case when w.window_start < clock_timestamp()-make_interval(secs=>p_seconds)
                      then clock_timestamp() else w.window_start end
  returning hits into n;
  -- Dọn tối đa 100 khóa cũ, không lưu IP/email dạng rõ.
  delete from public.admin_rate_windows where key in (
    select key from public.admin_rate_windows where window_start<now()-interval '1 day' limit 100);
  return n<=p_limit;
end $$;

create or replace function public.admin_record_event(p_actor uuid,p_action text,p_entity text,
  p_entity_id text,p_request_id text) returns void language sql security definer set search_path='' as $$
  insert into public.audit_logs(actor_id,action,entity,entity_id,request_id)
  values(p_actor,left(p_action,120),left(p_entity,120),left(p_entity_id,120),left(p_request_id,128));
$$;

-- Danh sách cho phép: tuyệt đối không đưa email, sức khỏe, token hoặc lý do khóa vào audit.
create or replace function public.admin_audit_row() returns trigger
language plpgsql security definer set search_path='' as $$
declare actor uuid:=nullif(current_setting('nutrisnap.actor',true),'')::uuid;
        b jsonb; a jsonb; ident text;
begin
  if tg_op<>'INSERT' then b:=to_jsonb(old); end if;
  if tg_op<>'DELETE' then a:=to_jsonb(new); end if;
  if actor is null then
    -- Ghi cả bảo trì/script SQL; không đưa cập nhật hồ sơ/món riêng của user vào audit admin.
    if tg_table_name='profiles' then
      if tg_op<>'UPDATE' or (a->'role',a->'is_locked',a->'sessions_revoked_before')
        is not distinct from (b->'role',b->'is_locked',b->'sessions_revoked_before') then return null; end if;
    elsif tg_table_name='foods' then
      if (a is null or a->>'owner_id' is not null) and (b is null or b->>'owner_id' is not null) then return null; end if;
    elsif tg_table_name='food_aliases' then
      if not exists(select 1 from public.foods where id=coalesce(a->>'food_id',b->>'food_id')::bigint
                    and owner_id is null) then return null; end if;
    else return null;
    end if;
  end if;
  ident:=coalesce(a->>'id',b->>'id');
  if tg_table_name='profiles' then
    b:=case when b is null then null else jsonb_build_object('role',b->'role','is_locked',b->'is_locked') end;
    a:=case when a is null then null else jsonb_build_object('role',a->'role','is_locked',a->'is_locked') end;
    -- Lý do bắt buộc của admin (khóa/mở khóa/đổi vai trò) phải nằm trong audit, nếu không sẽ mất dấu.
    if a is not null and nullif(current_setting('nutrisnap.reason',true),'') is not null then
      a:=a||jsonb_build_object('reason',current_setting('nutrisnap.reason',true));
    end if;
  elsif tg_table_name='foods' then
    b:=b-array['owner_id','created_by','reviewed_by','reject_reason','image_url'];
    a:=a-array['owner_id','created_by','reviewed_by','reject_reason','image_url'];
  end if;
  insert into public.audit_logs(actor_id,action,entity,entity_id,before,after,request_id)
  values(actor,case when actor is null then 'db.'||tg_table_name||'.'||lower(tg_op)
         else coalesce(nullif(current_setting('nutrisnap.action',true),''),lower(tg_op)) end,
         tg_table_name,ident,b,a,current_setting('nutrisnap.request_id',true));
  return null;
end $$;
do $$ declare t text; begin
  foreach t in array array['foods','food_aliases','profiles'] loop
    execute format('drop trigger if exists gd9_admin_audit on public.%I',t);
    execute format('create trigger gd9_admin_audit after insert or update or delete on public.%I
      for each row execute function public.admin_audit_row()',t);
  end loop;
end $$;

insert into public.app_settings(key,value) values('food_kcal_warning_ratio','0.2'),
 ('food_kcal_warning_abs','30') on conflict(key) do nothing;

create or replace function public.admin_has_permission(p_role text,p_permission text)
returns boolean language sql immutable set search_path='' as $$
 select case
 when p_role='super_admin' then p_permission=any(array['admin.me','stats.read','users.read','users.lock',
   'users.reset_password','users.role','foods.read','foods.write','foods.import','foods.export','audit.read'])
 when p_role='support' then p_permission=any(array['admin.me','stats.read','users.read','users.lock','users.reset_password'])
 when p_role='content_admin' then p_permission=any(array['admin.me','stats.read','foods.read','foods.write','foods.import','foods.export'])
 else false end;
$$;

-- Điểm vào giao dịch duy nhất, chỉ backend giữ khóa secret được gọi.
create or replace function public.admin_execute(p_actor uuid,p_operation text,p_payload jsonb,p_request_id text)
returns jsonb language plpgsql security definer set search_path='' as $$
declare r text; permission text; result jsonb; item jsonb; saved jsonb; v_food public.foods;
  target bigint; uid uuid; n int; sz int; offst int; start_at timestamptz; end_at timestamptz;
  ratio numeric; absolute numeric; warnings jsonb:='[]'; estimates numeric; candidates jsonb;
begin
  permission:=case
    when p_operation='me' then 'admin.me'
    when p_operation in ('foods.list','foods.detail') then 'foods.read'
    when p_operation='foods.preview' then 'foods.import'
    when p_operation='foods.export' then 'foods.export'
    when p_operation='foods.commit' then 'foods.import'
    when p_operation in ('foods.save','foods.delete','foods.restore','aliases.add','aliases.delete','foods.image') then 'foods.write'
    when p_operation in ('users.list','users.detail') then 'users.read'
    when p_operation='users.lock' then 'users.lock'
    when p_operation='users.role' then 'users.role'
    when p_operation like 'users.reset%' then 'users.reset_password'
    when p_operation='audit.list' then 'audit.read'
    when p_operation='stats.overview' then 'stats.read' end;
  -- Serialize profile security operations BEFORE reading role/target rows.
  if p_operation in ('users.lock','users.role') then perform pg_advisory_xact_lock(901209); end if;
  select role into r from public.profiles where id=p_actor and not is_locked for share;
  if permission is null or not coalesce(public.admin_has_permission(r,permission),false) then
    perform public.admin_record_event(p_actor,'permission.denied',coalesce(permission,'admin'),null,p_request_id);
    return jsonb_build_object('error',jsonb_build_object('status',403,'code','PERMISSION_DENIED','message','Không có quyền'));
  end if;
  perform set_config('nutrisnap.actor',p_actor::text,true);
  perform set_config('nutrisnap.action',p_operation,true);
  perform set_config('nutrisnap.request_id',left(p_request_id,128),true);
  sz:=least(greatest(coalesce((p_payload->>'page_size')::int,20),1),100);
  offst:=least(greatest(coalesce((p_payload->>'offset')::int,0),0),1000000);
  if p_operation='me' then
    return jsonb_build_object('role',r);

  elsif p_operation in ('foods.list','foods.export') then
    if p_operation='foods.export' then sz:=1001; offst:=0; end if;
    with matched as (
      select f.* from public.foods f where f.owner_id is null
      and (coalesce(p_payload->>'q','')='' or exists(select 1 from public.food_aliases a
        where a.food_id=f.id and a.alias_unaccent like '%'||public.normalize_text(p_payload->>'q')||'%'))
      and (p_payload->>'category' is null or f.category=p_payload->>'category')
      and (p_payload->>'source' is null or f.source=p_payload->>'source')
      and (p_payload->>'status' is null or f.status=p_payload->>'status')
      and f.is_deleted=coalesce((p_payload->>'is_deleted')::boolean,false)
    ), paged as (select * from matched order by
      case when p_payload->>'sort'='name_desc' then name_vi end desc,
      case when p_payload->>'sort'='updated_desc' then updated_at end desc,
      case when coalesce(p_payload->>'sort','name_asc')='name_asc' then name_vi end asc,id
      limit sz offset offst)
    select jsonb_build_object('items',coalesce((select jsonb_agg(to_jsonb(p)||
      case when p_operation='foods.export' then jsonb_build_object('aliases',coalesce(
        (select jsonb_agg(a.alias order by a.id) from public.food_aliases a where a.food_id=p.id),'[]'))
      else '{}'::jsonb end) from paged p),'[]'),
      'total',(select count(*) from matched),'page_size',sz,'offset',offst) into result;
    if p_operation='foods.export' then
      perform public.admin_record_event(p_actor,'foods.export','foods',null,p_request_id);
    end if;
    return result;

  elsif p_operation='foods.detail' then
    select to_jsonb(f)||jsonb_build_object('aliases',coalesce((select jsonb_agg(jsonb_build_object('id',a.id,'alias',a.alias)) from public.food_aliases a
      where a.food_id=f.id),'[]')) into result from public.foods f
      where f.id=(p_payload->>'id')::bigint and f.owner_id is null;

  elsif p_operation='foods.preview' then
    -- Không INSERT bản nháp. Backend ký dữ liệu đã kiểm tra.
    result:='[]';
    for item in select value from jsonb_array_elements(p_payload->'rows') loop
      select * into v_food from public.foods where code=item->>'code' and owner_id is null;
      select coalesce(jsonb_agg(x),'[]') into candidates from (
        select id,name_vi from public.foods where owner_id is null and not is_deleted
        and code<>item->>'code' and extensions.similarity(public.normalize_text(name_vi),
          public.normalize_text(item->>'name_vi'))>0.45 order by id limit 5) x;
      result:=result||jsonb_build_array(jsonb_build_object('food',item,
        'expected_updated_at',v_food.updated_at,'action',case when v_food.id is null then 'add' else 'update' end,
        'deleted',coalesce(v_food.is_deleted,false),
        'duplicates',candidates,'conflict',
          exists(select 1 from public.foods x where x.code=item->>'code' and x.owner_id is not null)
          or exists(select 1 from public.foods x where x.owner_id is null and not x.is_deleted
            and public.normalize_text(x.name_vi)=public.normalize_text(item->>'name_vi')
            and x.code is distinct from item->>'code')));
    end loop;
    return result;

  elsif p_operation in ('foods.save','foods.commit') then
    perform pg_advisory_xact_lock(901204);
    if p_operation='foods.commit' then
      select to_jsonb(i) into saved from public.admin_imports i where actor_id=p_actor
        and idempotency_key=(p_payload->>'idempotency_key')::uuid;
      if saved is not null then
        if saved->>'payload_hash'<>p_payload->>'hash' then raise exception 'idempotency conflict' using errcode='PT409'; end if;
        return saved->'result';
      end if;
      if jsonb_array_length(p_payload->'rows') not between 1 and 1000 then
        raise exception 'row limit' using errcode='22023'; end if;
    end if;
    n:=0; result:='[]';
    select coalesce((select value::text::numeric from public.app_settings where key='food_kcal_warning_ratio'),0.2),
           coalesce((select value::text::numeric from public.app_settings where key='food_kcal_warning_abs'),30)
      into ratio,absolute;
    for item in select value from jsonb_array_elements(case when p_operation='foods.commit'
       then p_payload->'rows' else jsonb_build_array(jsonb_build_object('food',p_payload->'food','id',p_payload->'id')) end) loop
      target:=null;
      if p_operation='foods.commit' then
        select id into target from public.foods where code=item->'food'->>'code';
      else target:=(item->>'id')::bigint; end if;
      select * into v_food from public.foods where id=target and owner_id is null for update;
      if target is not null and v_food.id is null then
        -- RAISE để rollback cả các dòng đã ghi trước đó trong cùng lần import.
        raise exception 'public food not found' using errcode='P0002';
      end if;
      if p_operation='foods.commit' and v_food.updated_at is distinct from
         (item->>'expected_updated_at')::timestamptz then
        -- So phiên bản SAU khi khóa dòng, tránh ghi đè cập nhật từ script khác.
        -- Xung đột nghiệp vụ, không dùng 40001 khiến PostgREST tự thử lại.
        raise exception 'stale preview' using errcode='PT409';
      end if;
      if btrim(coalesce(item->'food'->>'source_ref',''))='' or item->'food'->>'source' is null then
        raise exception 'source required' using errcode='22023'; end if;
      -- jsonb_populate_record chỉ lấy các cột đã qua schema; mọi cột sở hữu/trạng thái giữ nguyên.
      v_food:=jsonb_populate_record(v_food,(item->'food')-array['aliases','id','owner_id','created_by','status','is_deleted','image_url']);
      if target is null then
        insert into public.foods(code,name_vi,name_en,category,food_kind,kcal_100g,protein_100g,carb_100g,fat_100g,
          fiber_100g,sodium_mg_100g,default_serving_g,serving_label,source,source_ref,needs_verification,ingredient_tags,created_by)
        values(v_food.code,v_food.name_vi,v_food.name_en,v_food.category,coalesce(v_food.food_kind,'dish'),v_food.kcal_100g,v_food.protein_100g,v_food.carb_100g,v_food.fat_100g,
          v_food.fiber_100g,v_food.sodium_mg_100g,v_food.default_serving_g,v_food.serving_label,v_food.source,v_food.source_ref,
          coalesce(v_food.needs_verification,false),coalesce(v_food.ingredient_tags,'{}'),p_actor) returning * into v_food;
      else
        update public.foods set code=v_food.code,name_vi=v_food.name_vi,name_en=v_food.name_en,category=v_food.category,food_kind=v_food.food_kind,
          kcal_100g=v_food.kcal_100g,protein_100g=v_food.protein_100g,carb_100g=v_food.carb_100g,fat_100g=v_food.fat_100g,
          fiber_100g=v_food.fiber_100g,sodium_mg_100g=v_food.sodium_mg_100g,default_serving_g=v_food.default_serving_g,
          serving_label=v_food.serving_label,source=v_food.source,source_ref=v_food.source_ref,needs_verification=v_food.needs_verification,
          ingredient_tags=v_food.ingredient_tags where id=target returning * into v_food;
      end if;
      insert into public.food_aliases(food_id,alias) select v_food.id,value from
        jsonb_array_elements_text(coalesce(item->'food'->'aliases','[]')) on conflict do nothing;
      estimates:=4*v_food.protein_100g+4*v_food.carb_100g+9*v_food.fat_100g;
      warnings:='[]';
      if abs(v_food.kcal_100g-estimates)>greatest(absolute,ratio*v_food.kcal_100g) then
        warnings:=jsonb_build_array('Kcal lệch so với 4P+4C+9F; kiểm tra nguồn'); end if;
      select coalesce(jsonb_agg(x),'[]') into candidates from (
        select id,name_vi from public.foods where owner_id is null and not is_deleted and id<>v_food.id
        and extensions.similarity(public.normalize_text(name_vi),public.normalize_text(v_food.name_vi))>0.45
        order by id limit 5) x;
      result:=result||jsonb_build_array(jsonb_build_object('food',to_jsonb(v_food),'warnings',warnings,'duplicates',candidates));
      n:=n+1;
    end loop;
    if p_operation='foods.commit' then
      result:=jsonb_build_object('processed',n);
      insert into public.admin_imports(actor_id,idempotency_key,payload_hash,result)
        values(p_actor,(p_payload->>'idempotency_key')::uuid,p_payload->>'hash',result);
      insert into public.audit_logs(actor_id,action,entity,after,request_id)
        values(p_actor,'foods.import','foods',jsonb_build_object('processed',n),p_request_id);
    else result:=result->0; end if;
    return result;

  elsif p_operation in ('foods.delete','foods.restore','aliases.add','aliases.delete','foods.image') then
    perform pg_advisory_xact_lock(901204);
    select * into v_food from public.foods where id=(p_payload->>'id')::bigint and owner_id is null for update;
    if v_food.id is not null then
      if p_operation in ('foods.delete','foods.restore') then
        update public.foods set is_deleted=(p_operation='foods.delete') where id=v_food.id;
      elsif p_operation='aliases.add' then
        insert into public.food_aliases(food_id,alias) values(v_food.id,p_payload->>'alias') on conflict do nothing;
      elsif p_operation='aliases.delete' then
        delete from public.food_aliases where food_id=v_food.id and id=(p_payload->>'alias_id')::bigint;
        -- Alias không tồn tại/không thuộc món: báo 404 thay vì trả ok giả.
        if not found then
          return jsonb_build_object('error',jsonb_build_object('status',404,'code','NOT_FOUND','message','Không tìm thấy tên gọi'));
        end if;
      else
        update public.foods set image_url=p_payload->>'image_url' where id=v_food.id;
      end if;
      return jsonb_build_object('ok',true,'id',v_food.id);
    end if;

  elsif p_operation in ('users.list','users.detail') then
    -- Chỉ chọn cột tối thiểu, không đọc avatar/sức khỏe/chat/nhật ký.
    with matched as (select p.id,p.display_name,p.role,p.is_locked,p.created_at,u.email
      from public.profiles p join auth.users u on u.id=p.id
      where (p_operation<>'users.detail' or p.id=(p_payload->>'id')::uuid)
      and (coalesce(p_payload->>'q','')='' or p.display_name ilike '%'||(p_payload->>'q')||'%'
        or u.email ilike '%'||(p_payload->>'q')||'%')
      and (p_payload->>'role' is null or p.role=p_payload->>'role')
      and (p_payload->>'is_locked' is null or p.is_locked=(p_payload->>'is_locked')::boolean)),
    paged as (select * from matched order by created_at desc,id limit sz offset offst)
    select jsonb_build_object('items',coalesce((select jsonb_agg(p) from paged p),'[]'),
      'total',(select count(*) from matched),'page_size',sz,'offset',offst) into result;
    perform public.admin_record_event(p_actor,p_operation,'profiles',p_payload->>'id',p_request_id);
    if p_operation='users.detail' then result:=result->'items'->0; end if;

  elsif p_operation in ('users.lock','users.role') then
    uid:=(p_payload->>'id')::uuid;
    if length(btrim(coalesce(p_payload->>'reason','')))<5 then raise exception 'reason required' using errcode='22023'; end if;
    -- Support chỉ xử lý tài khoản user; chỉ super_admin tác động tài khoản admin.
    if exists(select 1 from public.profiles where id=uid and role<>'user') and r<>'super_admin' then
      perform public.admin_record_event(p_actor,'permission.denied','profiles',uid::text,p_request_id);
      return jsonb_build_object('error',jsonb_build_object('status',403,'code','ADMIN_TARGET_PROTECTED','message','Không được xử lý admin'));
    end if;
    perform set_config('nutrisnap.reason',left(btrim(p_payload->>'reason'),500),true);
    if p_operation='users.lock' then
      if uid=p_actor and (p_payload->>'is_locked')::boolean then
        perform public.admin_record_event(p_actor,'permission.denied','profiles',uid::text,p_request_id);
        return jsonb_build_object('error',jsonb_build_object('status',403,'code','SELF_LOCK_FORBIDDEN','message','Không được tự khóa'));
      end if;
      update public.profiles set is_locked=(p_payload->>'is_locked')::boolean,
        locked_reason=case when (p_payload->>'is_locked')::boolean then p_payload->>'reason' else null end,
        sessions_revoked_before=case when is_locked or (p_payload->>'is_locked')::boolean then clock_timestamp()
                                   else sessions_revoked_before end where id=uid;
    else update public.profiles set role=p_payload->>'role' where id=uid; end if;
    if found then return jsonb_build_object('ok',true); end if;

  elsif p_operation like 'users.reset%' then
    uid:=(p_payload->>'id')::uuid;
    if r<>'super_admin' and exists(select 1 from public.profiles where id=uid and role<>'user') then
      perform public.admin_record_event(p_actor,'permission.denied','profiles',uid::text,p_request_id);
      return jsonb_build_object('error',jsonb_build_object('status',403,'code','ADMIN_TARGET_PROTECTED','message','Không được xử lý admin'));
    end if;
    select jsonb_build_object('email',email) into result from auth.users where id=uid;
    if result is not null then
      insert into public.audit_logs(actor_id,action,entity,entity_id,after,request_id)
        values(p_actor,left(p_operation,120),'profiles',uid::text,
          case when btrim(coalesce(p_payload->>'reason',''))='' then null
               else jsonb_build_object('reason',left(btrim(p_payload->>'reason'),500)) end,
          left(p_request_id,128));
    end if;

  elsif p_operation='audit.list' then
    with matched as (select id,actor_id,action,entity,entity_id,before,after,request_id,created_at from public.audit_logs
      where (p_payload->>'actor_id' is null or actor_id=(p_payload->>'actor_id')::uuid)
      and (p_payload->>'action' is null or action=p_payload->>'action')
      and (p_payload->>'entity' is null or entity=p_payload->>'entity')
      and (p_payload->>'from' is null or created_at>=(p_payload->>'from')::timestamptz)
      and (p_payload->>'to' is null or created_at<(p_payload->>'to')::timestamptz)),
    paged as (select * from matched order by created_at desc,id desc limit sz offset offst)
    select jsonb_build_object('items',coalesce((select jsonb_agg(p) from paged p),'[]'),
      'total',(select count(*) from matched),'page_size',sz,'offset',offst) into result;

  elsif p_operation='stats.overview' then
    start_at:=(p_payload->>'from')::timestamptz; end_at:=(p_payload->>'to')::timestamptz;
    if start_at is null or end_at is null or end_at<=start_at or end_at-start_at>interval '366 days' then
      raise exception 'invalid range' using errcode='22023'; end if;
    with days as (select d::date as day from generate_series((start_at at time zone 'Asia/Ho_Chi_Minh')::date,
      ((end_at-interval '1 microsecond') at time zone 'Asia/Ho_Chi_Minh')::date,interval '1 day') d),
    newcomers as (select (created_at at time zone 'Asia/Ho_Chi_Minh')::date as day,count(*) n from public.profiles
      where created_at>=start_at and created_at<end_at group by 1),
    scans as (select (created_at at time zone 'Asia/Ho_Chi_Minh')::date as day,count(*) n,
      count(*) filter(where status='success') ok from public.ai_requests
      where kind='recognize' and created_at>=start_at and created_at<end_at group by 1),
    active as (select user_id from public.meals where created_at>=start_at and created_at<end_at
      union select user_id from public.ai_requests where created_at>=start_at and created_at<end_at),
    top_foods as (select mi.food_id,min(f.name_vi) name,count(*) n from public.meal_items mi
      join public.meals m on mi.meal_id=m.id join public.foods f on f.id=mi.food_id and f.owner_id is null
      where m.eaten_at>=start_at and m.eaten_at<end_at
      and mi.food_id is not null group by mi.food_id order by count(*) desc,mi.food_id limit 10),
    daily as (select d.day,coalesce(u.n,0) new_users,coalesce(s.n,0) scans,coalesce(s.ok,0) successful_scans,
      case when s.n>0 then round(s.ok::numeric/s.n,4) else null end success_rate
      from days d left join newcomers u using(day) left join scans s using(day))
    select jsonb_build_object('total_users',(select count(*) from public.profiles),
      'new_users',(select coalesce(sum(new_users),0) from daily),
      'scans',(select coalesce(sum(scans),0) from daily),
      'successful_scans',(select coalesce(sum(successful_scans),0) from daily),
      'success_rate',(select case when sum(scans)>0
        then round(sum(successful_scans)::numeric/sum(scans),4) else null end from daily),
      'active_users',(select count(*) from active where user_id is not null),
      'active_definition','Có tạo bữa ăn hoặc yêu cầu AI trong khoảng thời gian',
      'daily',coalesce((select jsonb_agg(d order by day) from daily d),'[]'),
      'pending_feedback',(select count(*) from public.ai_feedback where status='pending'),
      -- ORDER BY trong CTE không đảm bảo thứ tự của jsonb_agg: phải sắp xếp ngay trong aggregate.
      'top_foods',coalesce((select jsonb_agg(t order by t.n desc,t.food_id) from top_foods t),'[]'),
      'ai_today',jsonb_build_object('used',(select count(*) from public.ai_requests
        where created_at>=date_trunc('day',now() at time zone 'Asia/Ho_Chi_Minh') at time zone 'Asia/Ho_Chi_Minh'),
        'budget',coalesce((select value from public.app_settings where key='ai_daily_budget'),'450'::jsonb))) into result;
  end if;
  if result is null then
    return jsonb_build_object('error',jsonb_build_object('status',404,'code','NOT_FOUND','message','Không tìm thấy dữ liệu'));
  end if;
  return result;
end $$;

-- Hàm mới mặc định được PUBLIC execute trong PostgreSQL: thu hồi tường minh.
revoke all on function public.admin_no_truncate(),public.admin_guard_profile(),public.admin_audit_row(),
 public.admin_has_permission(text,text),public.admin_rate_limit(text,int,int),
 public.admin_record_event(uuid,text,text,text,text),public.admin_execute(uuid,text,jsonb,text)
 from public,anon,authenticated;
grant execute on function public.admin_rate_limit(text,int,int),
 public.admin_record_event(uuid,text,text,text,text),public.admin_execute(uuid,text,jsonb,text) to service_role;
commit;
