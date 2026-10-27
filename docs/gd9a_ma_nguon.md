# Mã đầy đủ GĐ9A — Đợt 1

Sinh từ `backend/scripts/export_gd9a_sources.py`. Xem [hướng dẫn và trạng thái nghiệm thu](16_giai_doan_9a.md).


## `supabase/12_gd9a_admin.sql`

````sql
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
````


## `supabase/12_gd9a_admin_rollback.sql`

````sql
-- Hoàn tác phần tính năng GĐ9A. Tắt router admin trước khi chạy.
-- Giữ api/deps.py và routes/auth.py mới để backend vẫn kiểm tra thu hồi phiên.
-- Cố ý GIỮ audit, bảo vệ hồ sơ/last-admin và thu hồi phiên để không mở lại lỗ hổng.
-- Không xóa dữ liệu thực phẩm, tài khoản, audit hoặc kết quả import đã commit.
begin;
drop function if exists public.admin_execute(uuid,text,jsonb,text);
drop function if exists public.admin_has_permission(text,text);
-- Giữ admin_rate_limit: /auth/login vẫn dùng để chống đi vòng bảo vệ đăng nhập admin.
-- Giữ admin_record_event cho các trigger/audit đang có.
-- Giữ các bảng admin_imports/admin_rate_windows để deploy tiến lại không mất idempotency.
-- Không tự khôi phục FK actor_id: có thể đã có admin bị xóa, log vẫn phải bất biến.
commit;
````


## `backend/app/schemas/admin.py`

````python
"""Hợp đồng admin riêng, không thay đổi hợp đồng Android."""
from typing import Literal
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field, model_validator


class FoodWrite(BaseModel):
    model_config = ConfigDict(extra="forbid", str_strip_whitespace=True, allow_inf_nan=False)

    code: str = Field(pattern=r"^[a-z0-9]+(-[a-z0-9]+)*$", max_length=120)
    name_vi: str = Field(min_length=1, max_length=120)
    name_en: str | None = Field(default=None, max_length=120)
    category: str = Field(min_length=1, max_length=120)
    food_kind: Literal["dish", "ingredient", "drink", "snack"] = "dish"
    kcal_100g: float = Field(ge=0, le=920)
    protein_100g: float = Field(ge=0, le=100)
    carb_100g: float = Field(ge=0, le=100)
    fat_100g: float = Field(ge=0, le=100)
    fiber_100g: float | None = Field(default=None, ge=0, le=100)
    sodium_mg_100g: float | None = Field(default=None, ge=0, le=100000)
    default_serving_g: float = Field(default=100, gt=0, le=5000)
    serving_label: str | None = Field(default=None, max_length=120)
    source: Literal["VN_FCT", "USDA", "custom", "recipe"]
    source_ref: str = Field(min_length=1, max_length=1000)
    needs_verification: bool = False
    ingredient_tags: list[Literal["meat", "poultry", "fish", "shellfish", "egg", "milk", "peanut",
                                 "tree_nut", "soy", "gluten", "sesame"]] = Field(default_factory=list, max_length=11)
    aliases: list[str] = Field(default_factory=list, max_length=50)

    @model_validator(mode="after")
    def valid_aliases(self):
        if self.protein_100g + self.carb_100g + self.fat_100g > 100.5:
            raise ValueError("Tổng protein + carb + fat không được vượt 100,5 g/100 g")
        self.aliases = list(dict.fromkeys(a.strip() for a in self.aliases))
        if any(not a or len(a) > 120 for a in self.aliases):
            raise ValueError("Tên gọi khác phải dài 1–120 ký tự")
        return self


class Reason(BaseModel):
    model_config = ConfigDict(extra="forbid", str_strip_whitespace=True)
    reason: str = Field(min_length=5, max_length=500)


class LockWrite(Reason):
    is_locked: bool


class RoleWrite(Reason):
    role: Literal["user", "support", "content_admin", "super_admin"]


class AliasWrite(BaseModel):
    model_config = ConfigDict(extra="forbid", str_strip_whitespace=True)
    alias: str = Field(min_length=1, max_length=120)


class ImportCommit(BaseModel):
    model_config = ConfigDict(extra="forbid")
    idempotency_key: UUID
    preview_token: str = Field(min_length=1, max_length=6_000_000)
````


## `backend/app/services/admin_service.py`

````python
"""RPC admin: phân quyền lại trong SQL, ghi dữ liệu và audit cùng transaction."""
import hashlib
import hmac
import json
import logging
import time
from base64 import urlsafe_b64decode, urlsafe_b64encode

import httpx
from postgrest.exceptions import APIError

from app.core.config import get_settings
from app.core.errors import AppError
from app.core.logging import request_id_ctx
from app.core.supabase_client import get_admin_client

logger = logging.getLogger(__name__)

PERMISSIONS = {
    "user": (),
    "support": ("admin.me", "stats.read", "users.read", "users.lock", "users.reset_password"),
    "content_admin": ("admin.me", "stats.read", "foods.read", "foods.write", "foods.import", "foods.export"),
    "super_admin": ("admin.me", "stats.read", "users.read", "users.lock", "users.reset_password",
                    "users.role", "foods.read", "foods.write", "foods.import", "foods.export", "audit.read"),
}


def rpc(actor_id: str, operation: str, payload: dict | None = None):
    try:
        result = get_admin_client().rpc("admin_execute", {
            "p_actor": actor_id, "p_operation": operation, "p_payload": payload or {},
            "p_request_id": request_id_ctx.get()[:128],
        }).execute().data
    except APIError as exc:
        logger.warning("Admin RPC thất bại: operation=%s sqlstate=%s", operation, exc.code)
        if exc.code == "P0002":
            raise AppError(404, "NOT_FOUND", "Không tìm thấy món chung") from exc
        # 23514 chỉ là từ chối bảo mật khi đụng last super_admin/tự khóa; với món ăn đó là dữ liệu sai.
        if exc.code == "42501" or (exc.code == "23514" and operation in ("users.lock", "users.role")):
            audit_event(actor_id, "admin.operation.denied", operation)
        if exc.code == "23514" and operation in ("users.lock", "users.role"):
            raise AppError(409, "PROTECTED_ADMIN", "Không thể hạ vai trò hoặc khóa super_admin cuối cùng") from exc
        if exc.code in ("23505", "40001", "PT409"):
            raise AppError(409, "ADMIN_CONFLICT", "Dữ liệu đã thay đổi hoặc bị trùng; hãy tải lại") from exc
        if exc.code in ("23514", "22023", "22P02", "23502"):
            raise AppError(422, "ADMIN_INVALID_DATA", "Dữ liệu không hợp lệ") from exc
        raise AppError(503, "ADMIN_DATABASE_UNAVAILABLE", "Không thực hiện được giao dịch admin") from exc
    except httpx.HTTPError as exc:
        logger.warning("Kết nối admin RPC thất bại: operation=%s type=%s", operation, type(exc).__name__)
        raise AppError(503, "ADMIN_DATABASE_UNAVAILABLE", "Không kết nối được cơ sở dữ liệu admin") from exc
    if isinstance(result, dict) and result.get("error"):
        error = result["error"]
        exc = AppError(error["status"], error["code"], error["message"])
        exc.audit_recorded = True
        raise exc
    return result


def session_allowed(user_id: str, session_id: str | None) -> bool:
    try:
        return bool(get_admin_client().rpc("admin_session_allowed", {
            "p_user": user_id, "p_session": session_id,
        }).execute().data)
    except (APIError, httpx.HTTPError) as exc:
        logger.warning("Kiểm tra phiên admin thất bại: type=%s sqlstate=%s",
                       type(exc).__name__, getattr(exc, "code", "-"))
        raise AppError(503, "AUTH_DATABASE_UNAVAILABLE", "Không kiểm tra được trạng thái phiên") from exc


def audit_event(actor_id: str | None, action: str, entity: str = "admin", entity_id: str | None = None):
    # Không bỏ qua lỗi audit: thao tác nhạy cảm phải dừng nếu không lưu được log.
    try:
        get_admin_client().rpc("admin_record_event", {
            "p_actor": actor_id, "p_action": action, "p_entity": entity,
            "p_entity_id": entity_id, "p_request_id": request_id_ctx.get()[:128],
        }).execute()
    except (APIError, httpx.HTTPError) as exc:
        logger.warning("Ghi audit admin thất bại: type=%s sqlstate=%s",
                       type(exc).__name__, getattr(exc, "code", "-"))
        raise AppError(503, "AUDIT_UNAVAILABLE", "Không ghi được nhật ký bảo mật") from exc


def check_rate(key: str, limit: int, seconds: int):
    digest = hashlib.sha256(key.encode()).hexdigest()
    try:
        allowed = get_admin_client().rpc("admin_rate_limit", {
            "p_key": digest, "p_limit": limit, "p_seconds": seconds,
        }).execute().data
    except (APIError, httpx.HTTPError) as exc:
        logger.warning("Kiểm tra tần suất admin thất bại: type=%s sqlstate=%s",
                       type(exc).__name__, getattr(exc, "code", "-"))
        raise AppError(503, "RATE_LIMIT_UNAVAILABLE", "Không kiểm tra được giới hạn tần suất") from exc
    if not allowed:
        raise AppError(429, "ADMIN_RATE_LIMITED", "Thao tác quá nhanh, vui lòng thử lại sau")


def _signing_key() -> bytes:
    secret = get_settings().supabase_secret_key.get_secret_value().encode()
    return hmac.digest(secret, b"nutrisnap-admin-import-v1", "sha256")


def sign_preview(actor_id: str, rows: list[dict]) -> str:
    body = json.dumps({"actor": actor_id, "expires": int(time.time()) + 900, "rows": rows},
                      ensure_ascii=False, separators=(",", ":"), allow_nan=False).encode()
    data = urlsafe_b64encode(body).decode()
    return data + "." + hmac.new(_signing_key(), data.encode(), "sha256").hexdigest()


def verify_preview(actor_id: str, token: str) -> list[dict]:
    try:
        data, signature = token.rsplit(".", 1)
        expected = hmac.new(_signing_key(), data.encode(), "sha256").hexdigest()
        if not hmac.compare_digest(expected, signature):
            raise ValueError()
        payload = json.loads(urlsafe_b64decode(data))
        if payload["actor"] != actor_id or payload["expires"] < time.time():
            raise ValueError()
        return payload["rows"]
    except (ValueError, KeyError, TypeError, UnicodeError):
        raise AppError(422, "INVALID_PREVIEW", "Bản xem trước không hợp lệ hoặc hết hạn sau 15 phút")
````


## `backend/app/services/admin_import.py`

````python
"""Đọc CSV/XLSX có giới hạn; preview không lưu dữ liệu."""
import csv
import io
import zipfile
from xml.etree import ElementTree as ET

from pydantic import ValidationError

from app.core.errors import AppError
from app.core.text import normalize_text
from app.schemas.admin import FoodWrite

MAX_BYTES = 2 * 1024 * 1024
MAX_ROWS = 1000
NS = {"m": "http://schemas.openxmlformats.org/spreadsheetml/2006/main"}


def _xlsx(raw: bytes) -> list[dict]:
    with zipfile.ZipFile(io.BytesIO(raw)) as archive:
        members = archive.infolist()
        if len(members) > 100 or sum(m.file_size for m in members) > 10 * MAX_BYTES:
            raise ValueError("Workbook quá lớn khi giải nén")
        if any("externalLinks/" in m.filename or "vbaProject" in m.filename for m in members):
            raise ValueError("Không nhận macro hoặc liên kết ngoài")
        strings = []
        if "xl/sharedStrings.xml" in archive.namelist():
            root = ET.fromstring(archive.read("xl/sharedStrings.xml"))
            strings = ["".join(t.text or "" for t in s.findall(".//m:t", NS)) for s in root]
        root = ET.fromstring(archive.read("xl/worksheets/sheet1.xml"))
        rows = []
        for row in root.findall("m:sheetData/m:row", NS):
            values = []
            for cell in row.findall("m:c", NS):
                if cell.find("m:f", NS) is not None:
                    raise ValueError("XLSX chứa công thức; hãy dán giá trị trước khi nhập")
                ref = cell.get("r", "")
                col = 0
                for char in ref:
                    if char.isdigit():
                        break
                    if not "A" <= char <= "Z":
                        raise ValueError("Địa chỉ ô không hợp lệ")
                    col = col * 26 + ord(char) - ord("A") + 1
                if not 1 <= col <= 40:
                    raise ValueError("Tối đa 40 cột")
                while len(values) < col:
                    values.append("")
                text = cell.findtext("m:v", default="", namespaces=NS)
                if cell.get("t") == "s":
                    text = strings[int(text)]
                elif cell.get("t") == "inlineStr":
                    text = "".join(t.text or "" for t in cell.findall(".//m:t", NS))
                elif cell.get("t") == "b":
                    text = "true" if text == "1" else "false"
                values[col - 1] = text
            rows.append(values)
            if len(rows) > MAX_ROWS + 1:
                raise ValueError("Tối đa 1000 dòng")
        if not rows:
            raise ValueError("Workbook trống")
        headers = rows.pop(0)
        _headers(headers)
        if any(len(row) > len(headers) for row in rows):
            raise ValueError("Dòng thừa cột")
        return [dict(zip(headers, row + [""] * (len(headers) - len(row)))) for row in rows]


def _headers(headers):
    if not headers or len(headers) > 40 or len(set(headers)) != len(headers):
        raise ValueError("Tiêu đề trống, trùng hoặc quá 40 cột")


def read_rows(raw: bytes, filename: str) -> list[dict]:
    if len(raw) > MAX_BYTES:
        raise AppError(413, "IMPORT_TOO_LARGE", "File tối đa 2 MiB")
    try:
        if filename.lower().endswith(".xlsx"):
            rows = _xlsx(raw)
        elif filename.lower().endswith(".csv"):
            reader = csv.DictReader(io.StringIO(raw.decode("utf-8-sig"), newline=""))
            _headers(reader.fieldnames)
            rows = []
            for row in reader:
                if None in row:
                    raise ValueError("Dòng thừa cột")
                rows.append(row)
                if len(rows) > MAX_ROWS:
                    raise ValueError("Tối đa 1000 dòng")
        else:
            raise ValueError("Chỉ nhận CSV UTF-8 hoặc XLSX")
        if not 1 <= len(rows) <= MAX_ROWS:
            raise ValueError("Cần 1–1000 dòng dữ liệu")
        return rows
    except (ValueError, UnicodeError, csv.Error, zipfile.BadZipFile, ET.ParseError, KeyError, IndexError):
        raise AppError(422, "INVALID_IMPORT", "File không hợp lệ: CSV UTF-8 hoặc XLSX giá trị, tối đa 1000 dòng/40 cột")


def validate(rows: list[dict], ratio: float, absolute: float):
    results, valid = [], []
    codes, names = set(), set()
    for line, raw in enumerate(rows, 2):
        row = {k: v for k, v in raw.items() if v not in (None, "")}
        for key in ("aliases", "ingredient_tags"):
            if key in row:
                row[key] = str(row[key]).split("|")
        try:
            food = FoodWrite.model_validate(row)
            name = normalize_text(food.name_vi)
            if food.code in codes or name in names:
                raise ValueError("Trùng code hoặc tên không dấu trong file")
            codes.add(food.code)
            names.add(name)
            expected = 4 * food.protein_100g + 4 * food.carb_100g + 9 * food.fat_100g
            warnings = []
            if abs(food.kcal_100g - expected) > max(absolute, ratio * food.kcal_100g):
                warnings.append("Kcal lệch so với 4P+4C+9F; kiểm tra nguồn")
            valid.append(food.model_dump(mode="json"))
            results.append({"line": line, "code": food.code, "errors": [], "warnings": warnings})
        except ValidationError as exc:
            results.append({"line": line, "errors": [".".join(map(str, e["loc"])) + ": " + e["msg"]
                                                      for e in exc.errors()], "warnings": []})
        except ValueError as exc:
            results.append({"line": line, "errors": [str(exc)], "warnings": []})
    return results, valid


def safe_cell(value) -> str:
    text = "" if value is None else str(value)
    # Excel có thể bỏ qua khoảng trắng trước dấu công thức.
    return "'" + text if text.lstrip(" \t\r\n\ufeff").startswith(("=", "+", "-", "@")) else text


def export_csv(rows: list[dict]) -> str:
    columns = list(FoodWrite.model_fields)
    output = io.StringIO(newline="")
    writer = csv.writer(output, lineterminator="\r\n")
    writer.writerow(columns)
    for row in rows:
        writer.writerow([safe_cell("|".join(row[c]) if isinstance(row.get(c), list) else row.get(c))
                         for c in columns])
    return "\ufeff" + output.getvalue()
````


## `backend/app/api/admin_deps.py`

````python
"""Dependency bắt buộc cho từng quyền admin."""
from typing import Annotated

from fastapi import Depends, Request

from app.api.deps import CurrentUser, get_current_user, get_token_claims
from app.core.config import get_settings
from app.core.errors import forbidden
from app.services import admin_service as service


def admin_request_rate(request: Request):
    ip = request.client.host if request.client else "unknown"
    service.check_rate("admin-request-ip:" + ip, 240, 60)


def admin_access(request: Request, user: Annotated[CurrentUser, Depends(get_current_user)],
                 claims_and_token=Depends(get_token_claims)) -> CurrentUser:
    service.check_rate("admin:" + user.id, 120, 60)
    if user.role not in ("support", "content_admin", "super_admin"):
        raise forbidden("ADMIN_REQUIRED", "Chức năng chỉ dành cho quản trị viên")
    claims, _ = claims_and_token
    if (user.role == "super_admin" and get_settings().admin_require_mfa
            and claims.raw.get("aal") != "aal2"):
        raise forbidden("MFA_REQUIRED", "Cần xác thực TOTP trước khi quản trị")
    return user


def require_permission(permission: str):
    def checker(user: Annotated[CurrentUser, Depends(admin_access)]) -> CurrentUser:
        if permission not in service.PERMISSIONS.get(user.role, ()):
            raise forbidden("PERMISSION_DENIED", "Bạn không có quyền thực hiện thao tác này")
        return user
    return checker
````


## `backend/app/api/routes/admin.py`

````python
"""GĐ9A Đợt 1: route có dependency và SQL kiểm tra lại quyền."""
import hashlib
import json
import uuid
from datetime import date, datetime, time, timedelta
from typing import Annotated, Literal
from zoneinfo import ZoneInfo

from fastapi import APIRouter, Depends, File, Query, Request, UploadFile
from fastapi.responses import Response
from supabase_auth.errors import AuthError

from app.api.admin_deps import admin_access, admin_request_rate, require_permission
from app.api.deps import CurrentUser
from app.api.routes.auth import login as user_login
from app.core.errors import AppError
from app.core.supabase_client import get_admin_client, new_auth_client
from app.schemas.admin import AliasWrite, FoodWrite, ImportCommit, LockWrite, Reason, RoleWrite
from app.schemas.auth import LoginRequest
from app.services import admin_import, admin_service as service, settings_service
from app.services.image_service import normalize_image

router = APIRouter(prefix="/admin", tags=["Admin"],
                   dependencies=[Depends(admin_request_rate), Depends(admin_access)])
# Đăng nhập không cần Bearer, giới hạn IP + email qua SQL dùng chung worker.
login_router = APIRouter(prefix="/admin", tags=["Admin"])


@login_router.post("/login")
def admin_login(body: LoginRequest, request: Request):
    ip = request.client.host if request.client else "unknown"
    service.check_rate("admin-login-ip:" + ip, 10, 300)
    service.check_rate("admin-login-email:" + body.email.lower(), 5, 300)
    try:
        result = user_login(body, request)
    except AppError as exc:
        service.audit_event(None, "admin.login.failed")
        exc.audit_recorded = True  # Không để exception handler ghi thêm một dòng denial trùng.
        raise
    try:
        service.rpc(result.user.id, "me")
    except AppError:
        get_admin_client().auth.admin.sign_out(result.access_token, "local")
        raise
    service.audit_event(result.user.id, "admin.login.success")
    return result


@router.get("/me")
def admin_me(user: Annotated[CurrentUser, Depends(require_permission("admin.me"))]):
    result = service.rpc(user.id, "me")
    return {**result, "permissions": list(service.PERMISSIONS[result["role"]])}


@router.get("/ping")
def ping(user: Annotated[CurrentUser, Depends(require_permission("admin.me"))]):
    return {"ok": True, "admin_id": user.id, "role": user.role}


@router.get("/super-ping")
def super_ping(user: Annotated[CurrentUser, Depends(require_permission("users.role"))]):
    return {"ok": True, "admin_id": user.id, "role": user.role}


@router.get("/foods")
def foods_list(user: Annotated[CurrentUser, Depends(require_permission("foods.read"))],
               q: str = Query("", max_length=120), category: str | None = Query(None, max_length=120),
               source: Literal["VN_FCT", "USDA", "custom", "recipe"] | None = None,
               status: Literal["pending", "approved", "rejected"] | None = None,
               is_deleted: bool = False, sort: Literal["name_asc", "name_desc", "updated_desc"] = "name_asc",
               page_size: int = Query(20, ge=1, le=100), offset: int = Query(0, ge=0, le=1_000_000)):
    return service.rpc(user.id, "foods.list", dict(q=q, category=category, source=source, status=status,
                       is_deleted=is_deleted, sort=sort, page_size=page_size, offset=offset))


@router.get("/foods/export")
def export(user: Annotated[CurrentUser, Depends(require_permission("foods.export"))],
           q: str = Query("", max_length=120), category: str | None = Query(None, max_length=120),
           source: Literal["VN_FCT", "USDA", "custom", "recipe"] | None = None,
           status: Literal["pending", "approved", "rejected"] | None = None, is_deleted: bool = False):
    result = service.rpc(user.id, "foods.export", dict(q=q, category=category, source=source,
                         status=status, is_deleted=is_deleted))
    if result["total"] > 1000:
        raise AppError(422, "EXPORT_TOO_LARGE", "Tối đa 1000 món; hãy thu hẹp bộ lọc")
    return Response(admin_import.export_csv(result["items"]), media_type="text/csv; charset=utf-8",
                    headers={"Content-Disposition": 'attachment; filename="foods.csv"'})


@router.post("/foods/import/preview")
def preview(user: Annotated[CurrentUser, Depends(require_permission("foods.import"))],
                  file: UploadFile = File(...)):
    raw = file.file.read(admin_import.MAX_BYTES + 1)
    rows = admin_import.read_rows(raw, file.filename or "")
    report, valid = admin_import.validate(rows,
        settings_service.get_float("food_kcal_warning_ratio", .2, 0, 2),
        settings_service.get_float("food_kcal_warning_abs", 30, 0, 920))
    resolved = service.rpc(user.id, "foods.preview", {"rows": valid}) if valid else []
    iterator = iter(resolved)
    for line in report:
        if line["errors"]:
            line["action"] = "error"
            continue
        row = next(iterator)
        line.update(action=row["action"], duplicates=row["duplicates"])
        if row.get("deleted"):
            line["warnings"].append("Món đang bị xóa mềm; nhập sẽ cập nhật nhưng không khôi phục món")
        if row.get("conflict"):
            line["errors"].append("Code hoặc tên không dấu đã thuộc món khác")
            line["action"] = "error"
        if row["duplicates"]:
            line["warnings"].append("Có món trùng hoặc gần giống; kiểm tra trước khi nhập")
    has_errors = any(r["errors"] for r in report)
    return {"rows": report, "can_commit": not has_errors,
            "preview_token": None if has_errors else service.sign_preview(user.id, resolved), "expires_in": 900}


@router.post("/foods/import/commit")
def commit(body: ImportCommit, user: Annotated[CurrentUser, Depends(require_permission("foods.import"))]):
    rows = service.verify_preview(user.id, body.preview_token)
    digest = hashlib.sha256(json.dumps(rows, sort_keys=True, ensure_ascii=False).encode()).hexdigest()
    return service.rpc(user.id, "foods.commit", {"rows": rows, "hash": digest,
                       "idempotency_key": str(body.idempotency_key)})


@router.post("/foods", status_code=201)
def create_food(body: FoodWrite, user: Annotated[CurrentUser, Depends(require_permission("foods.write"))]):
    return service.rpc(user.id, "foods.save", {"food": body.model_dump(mode="json")})


@router.get("/foods/{food_id}")
def food_detail(food_id: int, user: Annotated[CurrentUser, Depends(require_permission("foods.read"))]):
    return service.rpc(user.id, "foods.detail", {"id": food_id})


@router.put("/foods/{food_id}")
def update_food(food_id: int, body: FoodWrite,
                user: Annotated[CurrentUser, Depends(require_permission("foods.write"))]):
    return service.rpc(user.id, "foods.save", {"id": food_id, "food": body.model_dump(mode="json")})


@router.delete("/foods/{food_id}")
def delete_food(food_id: int, user: Annotated[CurrentUser, Depends(require_permission("foods.write"))]):
    return service.rpc(user.id, "foods.delete", {"id": food_id})


@router.post("/foods/{food_id}/restore")
def restore_food(food_id: int, user: Annotated[CurrentUser, Depends(require_permission("foods.write"))]):
    return service.rpc(user.id, "foods.restore", {"id": food_id})


@router.post("/foods/{food_id}/aliases")
def add_alias(food_id: int, body: AliasWrite,
              user: Annotated[CurrentUser, Depends(require_permission("foods.write"))]):
    return service.rpc(user.id, "aliases.add", {"id": food_id, **body.model_dump()})


@router.delete("/foods/{food_id}/aliases/{alias_id}")
def delete_alias(food_id: int, alias_id: int,
                 user: Annotated[CurrentUser, Depends(require_permission("foods.write"))]):
    return service.rpc(user.id, "aliases.delete", {"id": food_id, "alias_id": alias_id})


@router.post("/foods/{food_id}/image")
def upload_image(food_id: int, user: Annotated[CurrentUser, Depends(require_permission("foods.write"))],
                       file: UploadFile = File(...)):
    service.rpc(user.id, "foods.detail", {"id": food_id})
    raw = file.file.read(admin_import.MAX_BYTES + 1)
    if len(raw) > admin_import.MAX_BYTES:
        raise AppError(413, "IMAGE_TOO_LARGE", "Ảnh tối đa 2 MiB")
    image = normalize_image(raw, 1024)
    path = f"admin/{food_id}/{uuid.uuid4().hex}.jpg"
    bucket = get_admin_client().storage.from_("food-images")
    # Storage và PostgreSQL không có transaction chung: log ý định trước khi upload.
    service.audit_event(user.id, "food.image.upload.requested", "foods", str(food_id))
    try:
        bucket.upload(path, image.data, {"content-type": "image/jpeg", "upsert": "false"})
    except Exception as exc:
        raise AppError(503, "IMAGE_UPLOAD_FAILED", "Không tải được ảnh lên kho lưu trữ") from exc
    url = bucket.get_public_url(path)
    try:
        result = service.rpc(user.id, "foods.image", {"id": food_id, "image_url": url})
    except Exception:
        bucket.remove([path])
        raise
    return {**result, "image_url": url}


@router.get("/users")
def users_list(user: Annotated[CurrentUser, Depends(require_permission("users.read"))],
               q: str = Query("", max_length=120),
               role: Literal["user", "support", "content_admin", "super_admin"] | None = None,
               is_locked: bool | None = None, page_size: int = Query(20, ge=1, le=100),
               offset: int = Query(0, ge=0, le=1_000_000)):
    return service.rpc(user.id, "users.list", dict(q=q, role=role, is_locked=is_locked,
                       page_size=page_size, offset=offset))


@router.get("/users/{user_id}")
def user_detail(user_id: uuid.UUID, user: Annotated[CurrentUser, Depends(require_permission("users.read"))]):
    return service.rpc(user.id, "users.detail", {"id": str(user_id)})


@router.put("/users/{user_id}/lock")
def lock_user(user_id: uuid.UUID, body: LockWrite,
              user: Annotated[CurrentUser, Depends(require_permission("users.lock"))]):
    return service.rpc(user.id, "users.lock", {"id": str(user_id), **body.model_dump()})


@router.put("/users/{user_id}/role")
def role_user(user_id: uuid.UUID, body: RoleWrite,
              user: Annotated[CurrentUser, Depends(require_permission("users.role"))]):
    return service.rpc(user.id, "users.role", {"id": str(user_id), **body.model_dump()})


@router.post("/users/{user_id}/reset-password")
def reset_password(user_id: uuid.UUID, body: Reason,
                   user: Annotated[CurrentUser, Depends(require_permission("users.reset_password"))]):
    service.check_rate("admin-reset:" + str(user_id), 2, 3600)
    target = service.rpc(user.id, "users.reset.requested", {"id": str(user_id), "reason": body.reason})
    try:
        new_auth_client().auth.reset_password_for_email(target["email"])
    except AuthError:
        service.audit_event(user.id, "users.reset.failed", "profiles", str(user_id))
        raise AppError(503, "RESET_EMAIL_FAILED", "Không gửi được email đặt lại mật khẩu")
    service.audit_event(user.id, "users.reset.sent", "profiles", str(user_id))
    return {"ok": True}


@router.get("/audit-logs")
def audit_logs(user: Annotated[CurrentUser, Depends(require_permission("audit.read"))],
               actor_id: uuid.UUID | None = None, action: str | None = Query(None, max_length=120),
               entity: str | None = Query(None, max_length=120),
               from_: datetime | None = Query(None, alias="from"), to: datetime | None = None,
               page_size: int = Query(20, ge=1, le=100), offset: int = Query(0, ge=0, le=1_000_000)):
    if (from_ and from_.tzinfo is None) or (to and to.tzinfo is None) or (from_ and to and from_ >= to):
        raise AppError(422, "INVALID_RANGE", "Dùng thời gian có múi giờ, from < to")
    return service.rpc(user.id, "audit.list", {"actor_id": str(actor_id) if actor_id else None,
                       "action": action, "entity": entity, "from": from_.isoformat() if from_ else None,
                       "to": to.isoformat() if to else None, "page_size": page_size, "offset": offset})


@router.get("/stats/overview")
def overview(user: Annotated[CurrentUser, Depends(require_permission("stats.read"))],
             from_: date = Query(alias="from"), to: date = Query()):
    if to < from_ or (to - from_).days >= 366:
        raise AppError(422, "INVALID_RANGE", "Khoảng ngày tối đa 366 ngày, to >= from")
    zone = ZoneInfo("Asia/Ho_Chi_Minh")
    return service.rpc(user.id, "stats.overview", {
        "from": datetime.combine(from_, time.min, zone).isoformat(),
        "to": datetime.combine(to + timedelta(days=1), time.min, zone).isoformat()})
````


## `backend/app/core/admin_body_limit.py`

````python
"""Chặn body admin quá lớn trước khi multipart ghi file tạm ra đĩa."""
from starlette.responses import JSONResponse

from app.core.logging import request_id_ctx


class AdminBodyLimit:
    def __init__(self, app, max_bytes: int = 8 * 1024 * 1024):
        self.app = app
        self.max_bytes = max_bytes

    async def __call__(self, scope, receive, send):
        if (scope["type"] != "http" or not scope["path"].startswith("/admin/")
                or scope["method"] not in ("POST", "PUT", "PATCH")):
            return await self.app(scope, receive, send)
        chunks, total = [], 0
        while True:
            message = await receive()
            if message["type"] == "http.disconnect":
                return
            chunk = message.get("body", b"")
            total += len(chunk)
            if total > self.max_bytes:
                response = JSONResponse({"error": {"code": "ADMIN_BODY_TOO_LARGE",
                    "message": "Request admin tối đa 8 MiB", "request_id": request_id_ctx.get()}}, 413)
                return await response(scope, receive, send)
            chunks.append(chunk)
            if not message.get("more_body", False):
                break
        body = b"".join(chunks)
        sent = False

        async def replay():
            nonlocal sent
            if not sent:
                sent = True
                return {"type": "http.request", "body": body, "more_body": False}
            return await receive()

        await self.app(scope, replay, send)
````


## `backend/app/api/deps.py`

````python
"""Dependency dùng chung cho các endpoint: lấy người dùng hiện tại, kiểm tra vai trò."""
import logging
from dataclasses import dataclass
from typing import Annotated

from fastapi import Depends, Request
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer

from app.core.config import Settings, get_settings
from app.core.errors import AppError, forbidden, unauthorized
from app.core.security import TokenClaims, verify_access_token
from app.core.supabase_client import get_admin_client

logger = logging.getLogger(__name__)

# auto_error=False: tự trả lỗi theo định dạng thống nhất thay vì lỗi mặc định của FastAPI
bearer_scheme = HTTPBearer(auto_error=False, description="Access token của Supabase Auth")

ADMIN_ROLES = ("support", "content_admin", "super_admin")


@dataclass(frozen=True)
class CurrentUser:
    id: str
    email: str | None
    role: str               # vai trò trong app: user | support | content_admin | super_admin
    access_token: str       # dùng để tạo user client (RLS áp dụng)

    @property
    def is_admin(self) -> bool:
        return self.role in ADMIN_ROLES


def get_token_claims(
    credentials: Annotated[HTTPAuthorizationCredentials | None, Depends(bearer_scheme)],
    settings: Annotated[Settings, Depends(get_settings)],
) -> tuple[TokenClaims, str]:
    if credentials is None or credentials.scheme.lower() != "bearer":
        raise unauthorized("MISSING_TOKEN", "Thiếu header Authorization: Bearer <token>")
    return verify_access_token(credentials.credentials, settings), credentials.credentials


def load_profile(user_id: str) -> dict | None:
    """Đọc vai trò và trạng thái khóa từ bảng profiles (bằng admin client).

    Vai trò KHÔNG lấy từ JWT vì JWT có thể còn hạn tới 1 giờ sau khi admin
    đổi vai trò / khóa tài khoản; đọc từ CSDL thì có hiệu lực ngay.
    """
    res = (get_admin_client().table("profiles")
           .select("role, is_locked, locked_reason, sessions_revoked_before")
           .eq("id", user_id).limit(1).execute())
    return res.data[0] if res.data else None


def get_current_user(
    claims_and_token: Annotated[tuple[TokenClaims, str], Depends(get_token_claims)],
    request: Request,
) -> CurrentUser:
    claims, token = claims_and_token
    request.state.verified_user_id = claims.user_id
    try:
        profile = load_profile(claims.user_id)
    except Exception:
        logger.exception("Không đọc được profiles")
        raise AppError(503, "DATABASE_UNAVAILABLE", "Không kết nối được cơ sở dữ liệu")

    if profile is None:
        # Token hợp lệ nhưng không có profile: tài khoản đã bị xóa
        raise unauthorized("ACCOUNT_NOT_FOUND", "Tài khoản không tồn tại")
    if profile["is_locked"]:
        raise forbidden("ACCOUNT_LOCKED", f"Tài khoản đã bị khóa: {profile.get('locked_reason') or ''}".strip())

    if profile.get("sessions_revoked_before") or profile["role"] in ADMIN_ROLES:
        from app.services.admin_service import session_allowed
        if not session_allowed(claims.user_id, claims.session_id):
            raise unauthorized("SESSION_REVOKED", "Phiên đã bị thu hồi, vui lòng đăng nhập lại")

    return CurrentUser(id=claims.user_id, email=claims.email, role=profile["role"], access_token=token)


def require_roles(*roles: str):
    """Dùng: Depends(require_roles("super_admin")) - chỉ cho các vai trò được liệt kê."""
    allowed = roles or ADMIN_ROLES

    def checker(user: Annotated[CurrentUser, Depends(get_current_user)]) -> CurrentUser:
        if user.role not in allowed:
            raise forbidden("ADMIN_REQUIRED", "Chức năng này chỉ dành cho quản trị viên")
        return user

    return checker


# Viết tắt cho chữ ký endpoint
CurrentUserDep = Annotated[CurrentUser, Depends(get_current_user)]
AdminUserDep = Annotated[CurrentUser, Depends(require_roles(*ADMIN_ROLES))]
````


## `backend/app/api/routes/auth.py`

````python
"""API xác thực (U01, U02): app chỉ nói chuyện với backend, không giữ khóa Supabase nào.

Backend gọi Supabase Auth bằng khóa publishable và trả token của Supabase cho app.
Mọi lỗi được đổi sang mã lỗi ổn định (INVALID_CREDENTIALS, EMAIL_TAKEN...) để app hiển thị
thông báo tiếng Việt phù hợp.
"""
import logging

from fastapi import APIRouter, Request, status
from supabase_auth.errors import AuthApiError, AuthError

from app.api.deps import CurrentUserDep, load_profile
from app.core.errors import AppError
from app.core.supabase_client import get_admin_client, new_auth_client
from app.schemas.auth import (AuthUser, ChangePasswordRequest, ForgotPasswordRequest, LoginRequest,
                              MessageResponse, RefreshRequest, RegisterRequest, RegisterResponse,
                              ResetPasswordRequest, TokenResponse)
from app.services.profile_service import profile_completed_for

router = APIRouter(prefix="/auth", tags=["Xác thực"])
logger = logging.getLogger(__name__)

# Mã lỗi Supabase Auth -> (HTTP status, mã lỗi của app, thông báo)
_AUTH_ERRORS = {
    "invalid_credentials": (401, "INVALID_CREDENTIALS", "Email hoặc mật khẩu không đúng"),
    "user_already_exists": (409, "EMAIL_TAKEN", "Email đã được sử dụng"),
    "email_exists": (409, "EMAIL_TAKEN", "Email đã được sử dụng"),
    "weak_password": (422, "WEAK_PASSWORD", "Mật khẩu chưa đủ mạnh"),
    "email_not_confirmed": (403, "EMAIL_NOT_CONFIRMED", "Bạn cần xác nhận email trước khi đăng nhập"),
    "user_banned": (403, "ACCOUNT_LOCKED", "Tài khoản đã bị khóa"),
    "over_request_rate_limit": (429, "RATE_LIMITED", "Thao tác quá nhiều lần, vui lòng thử lại sau ít phút"),
    "over_email_send_rate_limit": (429, "RATE_LIMITED", "Đã gửi quá nhiều email, vui lòng thử lại sau ít phút"),
    "otp_expired": (400, "INVALID_CODE", "Mã xác nhận không đúng hoặc đã hết hạn"),
    "same_password": (422, "SAME_PASSWORD", "Mật khẩu mới phải khác mật khẩu cũ"),
    "session_not_found": (401, "REFRESH_INVALID", "Phiên đăng nhập đã hết hạn"),
    "refresh_token_not_found": (401, "REFRESH_INVALID", "Phiên đăng nhập đã hết hạn"),
    "refresh_token_already_used": (401, "REFRESH_INVALID", "Phiên đăng nhập đã hết hạn"),
    "signup_disabled": (403, "SIGNUP_DISABLED", "Hệ thống tạm dừng đăng ký"),
}


def _to_app_error(exc: AuthError, default_code: str = "AUTH_ERROR") -> AppError:
    code = getattr(exc, "code", None)
    if code in _AUTH_ERRORS:
        http, app_code, msg = _AUTH_ERRORS[code]
        return AppError(http, app_code, msg)
    status_code = getattr(exc, "status", None) or 400
    if status_code == 429:
        return AppError(429, "RATE_LIMITED", "Thao tác quá nhiều lần, vui lòng thử lại sau ít phút")
    if status_code >= 500:
        logger.warning("Supabase Auth lỗi %s: %s", status_code, code)
        return AppError(503, "AUTH_UNAVAILABLE", "Dịch vụ đăng nhập đang gặp sự cố, vui lòng thử lại sau")
    logger.info("Supabase Auth từ chối: code=%s status=%s", code, status_code)
    return AppError(400, default_code, "Không thực hiện được yêu cầu")


def _token_response(session, user) -> TokenResponse:
    return TokenResponse(
        access_token=session.access_token,
        refresh_token=session.refresh_token,
        expires_in=session.expires_in or 3600,
        user=AuthUser(id=user.id, email=user.email),
        profile_completed=profile_completed_for(user.id),
    )


def _ensure_not_locked(user_id: str, access_token: str | None = None) -> None:
    profile = load_profile(user_id)
    if profile and profile.get("is_locked"):
        reason = profile.get("locked_reason") or ""
        raise AppError(403, "ACCOUNT_LOCKED", f"Tài khoản đã bị khóa: {reason}".strip())
    if profile and profile.get("sessions_revoked_before"):
        from app.core.config import get_settings
        from app.core.security import verify_access_token
        from app.services.admin_service import session_allowed
        claims = verify_access_token(access_token, get_settings()) if access_token else None
        if not claims or not session_allowed(user_id, claims.session_id):
            raise AppError(401, "SESSION_REVOKED", "Phiên đã bị thu hồi, vui lòng đăng nhập lại")


@router.post("/register", response_model=RegisterResponse, status_code=status.HTTP_201_CREATED,
             summary="Đăng ký tài khoản (U01)")
def register(body: RegisterRequest):
    # Trigger on_auth_user_created đọc các giá trị này để tạo profiles (01_schema.sql).
    # Không gửi display_name rỗng: để trigger tự lấy phần trước @ của email làm tên mặc định.
    metadata = {"accepted_terms": "true"}
    if body.display_name and body.display_name.strip():
        metadata["display_name"] = body.display_name.strip()
    try:
        res = new_auth_client().auth.sign_up({
            "email": body.email,
            "password": body.password,
            "options": {"data": metadata},
        })
    except AuthApiError as exc:
        raise _to_app_error(exc, "REGISTER_FAILED")

    if res.session is None:
        # Dự án bật "Confirm email": Supabase không trả phiên, người dùng phải bấm link trong email.
        # (Khi bật xác nhận email, Supabase cố ý không báo "email đã tồn tại" để chống dò email.)
        return RegisterResponse(requires_email_confirmation=True)
    return RegisterResponse(requires_email_confirmation=False, session=_token_response(res.session, res.user))


@router.post("/login", response_model=TokenResponse, summary="Đăng nhập (U02)")
def login(body: LoginRequest, request: Request):
    # Bảo vệ cả đường đăng nhập chung, tránh đi vòng giới hạn /admin/login.
    from app.services.admin_service import check_rate
    check_rate("auth-login-ip:" + (request.client.host if request.client else "unknown"), 30, 300)
    check_rate("auth-login-email:" + body.email.lower(), 10, 300)
    try:
        res = new_auth_client().auth.sign_in_with_password({"email": body.email, "password": body.password})
    except AuthApiError as exc:
        raise _to_app_error(exc, "LOGIN_FAILED")
    _ensure_not_locked(res.user.id, res.session.access_token)
    return _token_response(res.session, res.user)


@router.post("/refresh", response_model=TokenResponse, summary="Làm mới access token")
def refresh(body: RefreshRequest):
    try:
        res = new_auth_client().auth.refresh_session(body.refresh_token)
    except AuthApiError as exc:
        err = _to_app_error(exc, "REFRESH_INVALID")
        if err.status_code < 500 and err.code != "RATE_LIMITED":
            err = AppError(401, "REFRESH_INVALID", "Phiên đăng nhập đã hết hạn")
        raise err
    except AuthError:
        raise AppError(401, "REFRESH_INVALID", "Phiên đăng nhập đã hết hạn")
    _ensure_not_locked(res.user.id, res.session.access_token)
    return _token_response(res.session, res.user)


@router.post("/forgot", response_model=MessageResponse, summary="Gửi mã đặt lại mật khẩu qua email")
def forgot_password(body: ForgotPasswordRequest):
    try:
        new_auth_client().auth.reset_password_for_email(body.email)
    except AuthApiError as exc:
        err = _to_app_error(exc)
        if err.code == "RATE_LIMITED" or err.status_code >= 500:
            raise err
        # Lỗi khác (ví dụ email không tồn tại): vẫn trả thông báo chung, không tiết lộ email có tài khoản hay không
    return MessageResponse(message="Nếu email đã đăng ký, bạn sẽ nhận được mã xác nhận để đặt lại mật khẩu")


@router.post("/reset", response_model=MessageResponse, summary="Đặt lại mật khẩu bằng mã trong email")
def reset_password(body: ResetPasswordRequest):
    try:
        res = new_auth_client().auth.verify_otp({"email": body.email, "token": body.code, "type": "recovery"})
    except AuthApiError as exc:
        err = _to_app_error(exc, "INVALID_CODE")
        if err.status_code < 500 and err.code != "RATE_LIMITED":
            err = AppError(400, "INVALID_CODE", "Mã xác nhận không đúng hoặc đã hết hạn")
        raise err
    try:
        get_admin_client().auth.admin.update_user_by_id(res.user.id, {"password": body.new_password})
    except AuthApiError as exc:
        raise _to_app_error(exc, "RESET_FAILED")
    return MessageResponse(message="Đã đặt lại mật khẩu, vui lòng đăng nhập bằng mật khẩu mới")


@router.post("/logout", response_model=MessageResponse, summary="Đăng xuất (thu hồi refresh token)")
def logout(user: CurrentUserDep):
    try:
        # Thu hồi mọi refresh token của phiên này; access token còn hạn sẽ tự hết hạn (tối đa 1 giờ)
        get_admin_client().auth.admin.sign_out(user.access_token, "local")
    except AuthError as exc:
        logger.info("Không thu hồi được phiên khi đăng xuất: %s", getattr(exc, "code", exc))
    return MessageResponse(message="Đã đăng xuất")


@router.post("/change-password", response_model=MessageResponse, summary="Đổi mật khẩu (U05)")
def change_password(body: ChangePasswordRequest, user: CurrentUserDep):
    if not user.email:
        raise AppError(400, "NO_EMAIL", "Tài khoản không có email")
    try:
        # Xác minh mật khẩu hiện tại bằng cách đăng nhập lại
        new_auth_client().auth.sign_in_with_password({"email": user.email, "password": body.current_password})
    except AuthApiError as exc:
        err = _to_app_error(exc)
        if err.code == "INVALID_CREDENTIALS":
            raise AppError(400, "WRONG_PASSWORD", "Mật khẩu hiện tại không đúng")
        raise err
    if body.current_password == body.new_password:
        raise AppError(422, "SAME_PASSWORD", "Mật khẩu mới phải khác mật khẩu cũ")
    try:
        get_admin_client().auth.admin.update_user_by_id(user.id, {"password": body.new_password})
    except AuthApiError as exc:
        raise _to_app_error(exc, "CHANGE_PASSWORD_FAILED")
    return MessageResponse(message="Đã đổi mật khẩu")
````


## `backend/app/core/errors.py`

````python
"""Định dạng lỗi thống nhất cho toàn bộ API.

Mọi lỗi đều trả về cùng một dạng JSON, để app Android chỉ cần một chỗ xử lý:
    {"error": {"code": "TOKEN_EXPIRED", "message": "...", "request_id": "..."}}
App dựa vào "code" (ổn định) để quyết định hành vi, ví dụ TOKEN_EXPIRED thì gọi /auth/refresh.
"""
import logging

from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from starlette.exceptions import HTTPException as StarletteHTTPException
from starlette.concurrency import run_in_threadpool

from app.core.logging import request_id_ctx

logger = logging.getLogger(__name__)


class AppError(Exception):
    """Lỗi nghiệp vụ có chủ đích; raise ở bất kỳ đâu trong code."""

    def __init__(self, status_code: int, code: str, message: str, details=None):
        self.status_code = status_code
        self.code = code
        self.message = message
        self.details = details


# Các lỗi hay dùng
def unauthorized(code: str = "UNAUTHORIZED", message: str = "Bạn cần đăng nhập") -> AppError:
    return AppError(401, code, message)


def forbidden(code: str = "FORBIDDEN", message: str = "Bạn không có quyền thực hiện thao tác này") -> AppError:
    return AppError(403, code, message)


def _body(code: str, message: str, details=None) -> dict:
    err = {"code": code, "message": message, "request_id": request_id_ctx.get()}
    if details is not None:
        err["details"] = details
    return {"error": err}


_HTTP_CODES = {400: "BAD_REQUEST", 401: "UNAUTHORIZED", 403: "FORBIDDEN", 404: "NOT_FOUND",
               405: "METHOD_NOT_ALLOWED", 409: "CONFLICT", 413: "PAYLOAD_TOO_LARGE",
               429: "RATE_LIMITED"}


def register_exception_handlers(app: FastAPI) -> None:
    @app.exception_handler(AppError)
    async def handle_app_error(request: Request, exc: AppError):
        if (request.url.path.startswith("/admin/") and exc.status_code in (401, 403)
                and not getattr(exc, "audit_recorded", False)):
            from app.services.admin_service import audit_event
            try:
                await run_in_threadpool(audit_event, getattr(request.state, "verified_user_id", None),
                                        "permission.denied", exc.code)
            except Exception:
                return JSONResponse(_body("AUDIT_UNAVAILABLE", "Không ghi được nhật ký bảo mật"), 503)
        headers = {"WWW-Authenticate": "Bearer"} if exc.status_code == 401 else None
        return JSONResponse(_body(exc.code, exc.message, exc.details), exc.status_code, headers=headers)

    @app.exception_handler(StarletteHTTPException)
    async def handle_http_error(request: Request, exc: StarletteHTTPException):
        code = _HTTP_CODES.get(exc.status_code, "HTTP_ERROR")
        return JSONResponse(_body(code, str(exc.detail)), exc.status_code)

    @app.exception_handler(RequestValidationError)
    async def handle_validation_error(request: Request, exc: RequestValidationError):
        # Chỉ trả vị trí và thông báo lỗi, không trả lại dữ liệu người dùng gửi lên
        details = [{"field": ".".join(str(p) for p in e["loc"]), "message": e["msg"]} for e in exc.errors()]
        return JSONResponse(_body("VALIDATION_ERROR", "Dữ liệu gửi lên không hợp lệ", details), 422)

    @app.exception_handler(Exception)
    async def handle_unexpected(request: Request, exc: Exception):
        # Lỗi không lường trước: log đầy đủ ở server, client chỉ nhận thông báo chung
        logger.exception("Lỗi không xử lý được: %s %s", request.method, request.url.path)
        return JSONResponse(_body("INTERNAL_ERROR", "Máy chủ gặp sự cố, vui lòng thử lại sau"), 500)
````


## `backend/app/main.py`

````python
"""Điểm khởi động FastAPI. Chạy:  uvicorn app.main:app --reload"""
import logging
import time
import uuid

from fastapi import FastAPI, Request
from fastapi.middleware.cors import CORSMiddleware

from app.api.routes import (admin, ai, ai_consent, auth, chat, custom_foods, foods, health, insights, me, meals, menu, stats,
                            water, weight)
from app.core.config import get_settings
from app.core.admin_body_limit import AdminBodyLimit
from app.core.errors import register_exception_handlers
from app.core.logging import request_id_ctx, setup_logging

logger = logging.getLogger("nutrisnap")


def create_app() -> FastAPI:
    settings = get_settings()
    setup_logging(settings.log_level)

    app = FastAPI(
        title=settings.app_name,
        version=settings.app_version,
        description="Backend NutriSnap: quản lý dinh dưỡng bằng AI. "
                    "Bấm **Authorize** và dán access token của Supabase để thử các API cần đăng nhập.",
        # Swagger (/docs) để mở cả trên bản thử; có thể tắt ở production nếu muốn
        docs_url="/docs",
        redoc_url="/redoc",
    )

    # CORS chỉ cho phép web admin (trình duyệt). App Android không cần CORS.
    if settings.cors_origins:
        app.add_middleware(
            CORSMiddleware,
            allow_origins=settings.cors_origins,
            allow_credentials=False,          # dùng header Authorization, không dùng cookie
            allow_methods=["GET", "POST", "PUT", "PATCH", "DELETE"],
            allow_headers=["Authorization", "Content-Type", "X-Request-ID"],
            expose_headers=["X-Request-ID"],
        )

    app.add_middleware(AdminBodyLimit)

    @app.middleware("http")
    async def request_context(request: Request, call_next):
        # Gắn request_id cho mỗi request (nhận từ client nếu có) và log thời gian xử lý
        rid = request.headers.get("X-Request-ID") or uuid.uuid4().hex[:12]
        token = request_id_ctx.set(rid)
        started = time.perf_counter()
        try:
            response = await call_next(request)
            duration_ms = (time.perf_counter() - started) * 1000
            response.headers["X-Request-ID"] = rid
            # Không log query string (có thể chứa dữ liệu cá nhân) và không log header
            logger.info("%s %s -> %s (%.0f ms)", request.method, request.url.path,
                        response.status_code, duration_ms)
            return response
        finally:
            request_id_ctx.reset(token)

    register_exception_handlers(app)

    app.include_router(health.router)
    app.include_router(auth.router)
    app.include_router(me.router)
    app.include_router(custom_foods.router)   # /foods/mine phải khớp trước /foods/{food_id}
    app.include_router(foods.router)
    app.include_router(ai.router)
    app.include_router(ai_consent.router)
    app.include_router(meals.router)
    app.include_router(stats.router)
    app.include_router(water.router)
    app.include_router(weight.router)
    app.include_router(chat.router)
    app.include_router(menu.router)
    app.include_router(insights.router)
    app.include_router(admin.router)
    app.include_router(admin.login_router)

    logger.info("Khởi động %s v%s (env=%s)", settings.app_name, settings.app_version, settings.app_env)
    return app


app = create_app()
````


## `backend/app/core/config.py`

````python
"""Cấu hình đọc từ biến môi trường (hoặc file .env khi chạy trên máy).

Mọi khóa bí mật dùng SecretStr: khi in / log object Settings sẽ hiện '**********'
thay vì giá trị thật.
"""
from functools import lru_cache
from typing import Literal

from pydantic import SecretStr, field_validator
from pydantic_settings import BaseSettings, NoDecode, SettingsConfigDict
from typing_extensions import Annotated


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", env_file_encoding="utf-8", extra="ignore")

    app_name: str = "NutriSnap API"
    app_version: str = "0.1.0"
    app_env: Literal["local", "staging", "production"] = "local"
    log_level: str = "INFO"
    admin_require_mfa: bool = False  # Bật sau khi super_admin đã đăng ký TOTP.

    # --- Supabase ---
    supabase_url: str                       # https://<project-ref>.supabase.co
    supabase_publishable_key: SecretStr     # sb_publishable_... (hoặc anon key kiểu cũ)
    supabase_secret_key: SecretStr          # sb_secret_... (hoặc service_role kiểu cũ) - CHỈ ở backend
    # Chỉ cần với dự án còn dùng JWT secret HS256 kiểu cũ; dự án mới dùng JWKS nên để trống
    supabase_jwt_secret: SecretStr | None = None
    jwt_audience: str = "authenticated"

    # --- Gemini (dùng từ GĐ5) ---
    gemini_api_key: SecretStr | None = None
    gemini_model: str = "gemini-3.5-flash-lite"   # đổi mô hình chỉ cần đổi biến môi trường GEMINI_MODEL
    gemini_timeout_s: float = 25.0                # thời gian chờ tối đa cho 1 lần gọi Gemini
    gemini_max_attempts: int = 3                  # số lần thử khi gặp 429 / 5xx / mất kết nối
    gemini_total_budget_s: float = 50.0           # tổng thời gian tối đa cho cả các lần thử (giữ request < 60 s)

    # --- Nhận diện ảnh (U06) ---
    max_upload_mb: float = 8.0                    # ảnh gốc tối đa (app đã nén về ~1024 px, thường < 500 KB)
    image_max_side: int = 1024                    # cạnh dài sau khi thu nhỏ (mục 4.3)
    low_confidence_threshold: float = 0.6         # BR13: dưới ngưỡng -> app tô vàng
    default_daily_scan_limit: int = 20            # BR14, ghi đè bằng app_settings.daily_scan_limit
    signed_url_ttl_s: int = 3600                  # thời hạn link xem ảnh private
    app_timezone: str = "Asia/Ho_Chi_Minh"        # múi giờ người dùng: "hôm nay", ngày của bữa ăn

    # --- Nhật ký, món tự tạo (GĐ6) ---
    meals_range_max_days: int = 92                # GET /meals?from=&to=: khoảng tối đa (1 quý)
    custom_food_daily_limit: int = 20             # số món riêng tạo mới / người / ngày
    custom_food_total_limit: int = 300            # tổng số món riêng đang dùng / người
    suggest_daily_limit: int = 5                  # số đề xuất món / người / ngày

    # --- Thống kê (GĐ7) ---
    stats_range_max_days: int = 366               # /stats/range, /stats/summary, /water/range, /weight: tối đa 1 năm

    # --- CORS: danh sách origin của web admin, cách nhau bằng dấu phẩy ---
    # App Android không bị CORS chặn (CORS chỉ áp dụng cho trình duyệt).
    cors_origins: Annotated[list[str], NoDecode] = []

    @field_validator("supabase_jwt_secret", "gemini_api_key", mode="before")
    @classmethod
    def empty_to_none(cls, v):
        # "SUPABASE_JWT_SECRET=" (để trống trong .env) nghĩa là KHÔNG dùng, không phải secret rỗng
        return None if isinstance(v, str) and not v.strip() else v

    @field_validator("supabase_url")
    @classmethod
    def strip_trailing_slash(cls, v: str) -> str:
        return v.rstrip("/")

    @field_validator("cors_origins", mode="before")
    @classmethod
    def split_origins(cls, v):
        if isinstance(v, str):
            return [o.strip() for o in v.split(",") if o.strip()]
        return v

    @property
    def jwt_issuer(self) -> str:
        return f"{self.supabase_url}/auth/v1"

    @property
    def jwks_url(self) -> str:
        return f"{self.supabase_url}/auth/v1/.well-known/jwks.json"

    @property
    def is_production(self) -> bool:
        return self.app_env == "production"


@lru_cache
def get_settings() -> Settings:
    """Đọc cấu hình một lần, dùng lại cho mọi request."""
    return Settings()
````


## `backend/.env.example`

````text
# =====================================================================
# Mẫu biến môi trường. Copy thành file .env (KHÔNG commit .env lên Git):
#   copy .env.example .env      (Windows)   |   cp .env.example .env   (macOS/Linux)
# Trên Render: nhập từng biến ở Dashboard > Service > Environment.
# =====================================================================

APP_ENV=local                 # local | staging | production
LOG_LEVEL=INFO
ADMIN_REQUIRE_MFA=false       # Bật true sau khi đăng ký và thử TOTP cho super_admin.

# Supabase > Project Settings > Data API (URL) và > API Keys
SUPABASE_URL=https://your-project-ref.supabase.co
SUPABASE_PUBLISHABLE_KEY=sb_publishable_xxxxxxxxxxxxxxxx
# Khóa SECRET bỏ qua RLS: chỉ đặt ở backend, tuyệt đối không đưa vào app Android / Git
SUPABASE_SECRET_KEY=sb_secret_xxxxxxxxxxxxxxxx
# Chỉ điền nếu dự án còn dùng "Legacy JWT secret" (HS256). Dự án mới để trống.
SUPABASE_JWT_SECRET=

# Google AI Studio (dùng từ GĐ5)
GEMINI_API_KEY=
GEMINI_MODEL=gemini-3.5-flash-lite

# Origin của web admin, cách nhau bằng dấu phẩy (để trống nếu chưa có web admin)
CORS_ORIGINS=http://localhost:5173
````


## `backend/tests/test_gd9a_admin.py`

````python
"""Kiểm thử offline admin; quyền SQL/RLS thật ở tests_live và supabase/tests/."""
import io
import json
import time
import uuid
import zipfile
from unittest.mock import Mock

import pytest
from pydantic import ValidationError

from app.core.errors import AppError
from app.main import app
from app.schemas.admin import FoodWrite
from app.services import admin_import as imp, admin_service as service
from tests.conftest import make_token


def food(**changes):
    return dict(code="gd9-pho-bo", name_vi="Phở bò", category="Món nước", kcal_100g=100,
                protein_100g=5, carb_100g=10, fat_100g=4, source="VN_FCT",
                source_ref="Bảng thành phần thực phẩm VN 2007, tr. 45", **changes)


def headers(profiles, role):
    uid = str(uuid.uuid4())
    profiles[uid] = {"role": role, "is_locked": False}
    return uid, {"Authorization": "Bearer " + make_token(uid)}


@pytest.mark.parametrize("role,route,status", [
    ("support", "/admin/foods", 403), ("support", "/admin/users", 200),
    ("content_admin", "/admin/foods", 200), ("content_admin", "/admin/users", 403),
    ("support", "/admin/audit-logs", 403), ("content_admin", "/admin/audit-logs", 403),
    ("super_admin", "/admin/audit-logs", 200), ("super_admin", "/admin/users", 200),
])
def test_permission_matrix(client, profiles, monkeypatch, role, route, status):
    _, auth = headers(profiles, role)
    mock = Mock(return_value={"items": [], "total": 0})
    monkeypatch.setattr(service, "rpc", mock)
    assert client.get(route, headers=auth).status_code == status
    assert mock.call_count == (1 if status == 200 else 0)


def test_all_admin_operations_deny_regular_user(client, profiles, monkeypatch):
    _, auth = headers(profiles, "user")
    mock = Mock(side_effect=AssertionError("Không được gọi SQL khi đã thiếu quyền"))
    monkeypatch.setattr(service, "rpc", mock)
    for path, operations in app.openapi()["paths"].items():
        if not path.startswith("/admin/") or path == "/admin/login":
            continue
        path = path.replace("{food_id}", "1").replace("{alias_id}", "1").replace("{user_id}", str(uuid.uuid4()))
        for method in operations:
            if method not in ("get", "post", "put", "delete", "patch"):
                continue
            response = client.request(method, path, headers=auth)
            assert response.status_code == 403, (method, path, response.text)


def test_role_changes_use_database_on_next_request(client, profiles, monkeypatch):
    uid, auth = headers(profiles, "content_admin")
    monkeypatch.setattr(service, "rpc", lambda *a: {"items": []})
    assert client.get("/admin/foods", headers=auth).status_code == 200
    profiles[uid]["role"] = "user"
    assert client.get("/admin/foods", headers=auth).status_code == 403


def test_me_permissions_and_role(client, profiles, monkeypatch):
    _, auth = headers(profiles, "support")
    monkeypatch.setattr(service, "rpc", lambda *a: {"role": "support"})
    body = client.get("/admin/me", headers=auth).json()
    assert "users.read" in body["permissions"]
    assert "foods.write" not in body["permissions"]
    assert "users.role" not in body["permissions"]


def test_super_admin_can_require_aal2(client, profiles, monkeypatch):
    from app.core.config import get_settings
    _, auth = headers(profiles, "super_admin")
    monkeypatch.setattr(get_settings(), "admin_require_mfa", True)
    assert client.get("/admin/me", headers=auth).json()["error"]["code"] == "MFA_REQUIRED"


def test_permission_denial_records_actor(client, profiles, monkeypatch):
    uid, auth = headers(profiles, "content_admin")
    audit = Mock()
    monkeypatch.setattr(service, "audit_event", audit)
    assert client.get("/admin/users", headers=auth).status_code == 403
    assert audit.call_args.args[:2] == (uid, "permission.denied")


def test_audit_failure_does_not_expose_user_data(client, profiles, monkeypatch):
    _, auth = headers(profiles, "content_admin")
    def fail(*args):
        raise AppError(503, "AUDIT_UNAVAILABLE", "Không ghi được audit")
    monkeypatch.setattr(service, "audit_event", fail)
    assert client.get("/admin/users", headers=auth).status_code == 503


def test_revoked_session_is_denied_after_unlock(client, profiles, monkeypatch):
    uid, auth = headers(profiles, "user")
    profiles[uid]["sessions_revoked_before"] = "2026-10-19T00:00:00Z"
    monkeypatch.setattr(service, "session_allowed", lambda *a: False)
    response = client.get("/me", headers=auth)
    assert response.status_code == 401
    assert response.json()["error"]["code"] == "SESSION_REVOKED"


def test_signed_out_admin_session_is_denied(client, profiles, monkeypatch):
    _, auth = headers(profiles, "super_admin")
    monkeypatch.setattr(service, "session_allowed", lambda *a: False)
    response = client.get("/admin/me", headers=auth)
    assert response.status_code == 401 and response.json()["error"]["code"] == "SESSION_REVOKED"


def test_common_login_cannot_bypass_admin_rate_limit(client, monkeypatch):
    calls = []
    def rate(key, limit, seconds):
        calls.append(key)
        if key.startswith("auth-login-email:"):
            raise AppError(429, "ADMIN_RATE_LIMITED", "Too many attempts")
    monkeypatch.setattr(service, "check_rate", rate)
    response = client.post("/auth/login", json={"email": "admin@example.test", "password": "wrong"})
    assert response.status_code == 429
    assert len(calls) == 2


def test_admin_body_size_checked_for_chunked_request(client):
    # Không dựa vào Content-Length do client cung cấp.
    response = client.post("/admin/foods/import/preview", content=(b"x" * 1024 * 1024 for _ in range(9)))
    assert response.status_code == 413 and response.json()["error"]["code"] == "ADMIN_BODY_TOO_LARGE"


def test_food_image_rejects_fake_mime(client, profiles, monkeypatch):
    _, auth = headers(profiles, "content_admin")
    monkeypatch.setattr(service, "rpc", lambda *a: {"id": 1})
    response = client.post("/admin/foods/1/image", headers=auth,
                           files={"file": ("fake.png", b"MZ-not-an-image", "image/png")})
    assert response.status_code == 415


def test_food_image_compensates_when_sql_audit_fails(client, profiles, monkeypatch):
    from PIL import Image
    from app.api.routes import admin
    _, auth = headers(profiles, "content_admin")
    raw = io.BytesIO()
    Image.new("RGB", (8, 8), "red").save(raw, "PNG")
    bucket = Mock()
    bucket.get_public_url.return_value = "https://example.test/food.jpg"
    db = Mock()
    db.storage.from_.return_value = bucket
    monkeypatch.setattr(admin, "get_admin_client", lambda: db)
    def fail(actor, operation, payload):
        if operation == "foods.image":
            raise AppError(503, "AUDIT_UNAVAILABLE", "Audit failed")
        return {"id": 1}
    monkeypatch.setattr(service, "rpc", fail)
    response = client.post("/admin/foods/1/image", headers=auth,
                           files={"file": ("image.png", raw.getvalue(), "image/png")})
    assert response.status_code == 503
    path, data, metadata = bucket.upload.call_args.args
    assert path.startswith("admin/1/") and data.startswith(b"\xff\xd8")
    assert metadata["content-type"] == "image/jpeg"
    bucket.remove.assert_called_once_with([path])


def test_csv_roundtrip_keeps_allergen_tags_and_aliases():
    row = FoodWrite.model_validate(food() | {"ingredient_tags": ["milk", "soy"], "aliases": ["pho", "pho bo"]})
    encoded = imp.export_csv([row.model_dump(mode="json")]).encode("utf-8")
    report, valid = imp.validate(imp.read_rows(encoded, "foods.csv"), .2, 30)
    assert not report[0]["errors"]
    assert valid[0]["ingredient_tags"] == ["milk", "soy"]
    assert valid[0]["aliases"] == ["pho", "pho bo"]


@pytest.mark.parametrize("changes", [
    {"kcal_100g": -1}, {"protein_100g": float("nan")}, {"fat_100g": float("inf")},
    {"source_ref": " "}, {"source": ""}, {"owner_id": str(uuid.uuid4())},
    {"role": "super_admin"}, {"protein_100g": 80, "carb_100g": 80},
    {"aliases": [" "]}, {"default_serving_g": 0}, {"ingredient_tags": ["unknown"]},
])
def test_food_validation(changes):
    with pytest.raises(ValidationError):
        FoodWrite.model_validate(food() | changes)


def test_calorie_mismatch_warns_without_blocking():
    rows, valid = imp.validate([food() | {"kcal_100g": 900}], .2, 30)
    assert valid and not rows[0]["errors"] and rows[0]["warnings"]
    rows, _ = imp.validate([food() | {"kcal_100g": 900}], 2, 920)
    assert not rows[0]["warnings"]


def test_import_reports_row_numbers_and_duplicates():
    report, valid = imp.validate([food(), food(), food() | {"code": "bad", "kcal_100g": -1}], .2, 30)
    assert len(valid) == 1
    assert report[1]["line"] == 3 and report[1]["errors"]
    assert report[2]["line"] == 4 and report[2]["errors"]


@pytest.mark.parametrize("cell", ["=1+1", "+cmd", "-1+1", "@SUM(A1)", " \t=2", "\r\n@cmd", "\ufeff=2"])
def test_csv_injection(cell):
    assert imp.safe_cell(cell).startswith("'")
    assert "'" + cell in imp.export_csv([food() | {"name_vi": cell}])


def test_csv_reader_size_encoding_and_header():
    for raw, filename in [(b"a,a\n1,2", "x.csv"), (b"\xff", "x.csv"), (b"a\n", "x.csv"),
                          (b"a\n1,2", "x.csv"), (b"a\n1", "x.xls")]:
        with pytest.raises(AppError):
            imp.read_rows(raw, filename)
    with pytest.raises(AppError) as exc:
        imp.read_rows(b"x" * (imp.MAX_BYTES + 1), "x.csv")
    assert exc.value.status_code == 413
    with pytest.raises(AppError):
        imp.read_rows(b"name_vi\n" + b"x\n" * 1001, "x.csv")


def xlsx_xml(sheet):
    output = io.BytesIO()
    with zipfile.ZipFile(output, "w") as archive:
        archive.writestr("xl/worksheets/sheet1.xml", sheet)
    return output.getvalue()


def test_xlsx_values_and_formula_rejection():
    xml = '<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>' \
          '<row><c r="A1" t="inlineStr"><is><t>name_vi</t></is></c></row>' \
          '<row><c r="A2" t="inlineStr"><is><t>Phở bò</t></is></c></row></sheetData></worksheet>'
    assert imp.read_rows(xlsx_xml(xml), "x.xlsx") == [{"name_vi": "Phở bò"}]
    with pytest.raises(AppError):
        imp.read_rows(xlsx_xml(xml.replace('<c r="A2" t="inlineStr">', '<c r="A2"><f>1+1</f>')), "x.xlsx")


def test_preview_signature_actor_tamper_and_expiry(monkeypatch):
    token = service.sign_preview("admin-a", [{"food": food()}])
    assert service.verify_preview("admin-a", token)[0]["food"]["name_vi"] == "Phở bò"
    for actor, candidate in [("admin-b", token), ("admin-a", token[:-1] + "z"), ("admin-a", "broken")]:
        with pytest.raises(AppError):
            service.verify_preview(actor, candidate)
    now = time.time()
    monkeypatch.setattr(service.time, "time", lambda: now + 1000)
    with pytest.raises(AppError):
        service.verify_preview("admin-a", token)


def test_preview_api_never_calls_mutating_rpc(client, profiles, monkeypatch):
    _, auth = headers(profiles, "content_admin")
    data = FoodWrite.model_validate(food()).model_dump(mode="json")
    text = imp.export_csv([data])
    calls = []
    def fake(actor, operation, payload):
        calls.append(operation)
        assert operation == "foods.preview"
        return [{"food": data, "action": "add", "expected_updated_at": None, "duplicates": [], "conflict": False}]
    monkeypatch.setattr(service, "rpc", fake)
    monkeypatch.setattr("app.api.routes.admin.settings_service.get_float", lambda key, default, *a: default)
    response = client.post("/admin/foods/import/preview", headers=auth,
                           files={"file": ("foods.csv", text.encode("utf-8"), "text/csv")})
    assert response.status_code == 200, response.text
    assert response.json()["can_commit"] and calls == ["foods.preview"]


def test_commit_requires_untampered_preview_and_keeps_key(client, profiles, monkeypatch):
    uid, auth = headers(profiles, "content_admin")
    key = str(uuid.uuid4())
    calls = []
    monkeypatch.setattr(service, "rpc", lambda actor, op, data: calls.append((op, data)) or {"processed": 1})
    token = service.sign_preview(uid, [{"food": food()}])
    for _ in range(2):
        assert client.post("/admin/foods/import/commit", headers=auth,
                           json={"idempotency_key": key, "preview_token": token}).status_code == 200
    assert calls[0] == calls[1]
    assert calls[0][1]["idempotency_key"] == key
    assert client.post("/admin/foods/import/commit", headers=auth,
                       json={"idempotency_key": key, "preview_token": token + "x"}).status_code == 422
    assert len(calls) == 2


def test_no_admin_route_to_read_chat_or_private_images():
    paths = [p for p in app.openapi()["paths"] if p.startswith("/admin/")]
    assert not any("chat" in p or "meal" in p or "feedback" in p for p in paths)


def test_admin_stats_date_boundaries(client, profiles, monkeypatch):
    _, auth = headers(profiles, "support")
    calls = []
    monkeypatch.setattr(service, "rpc", lambda actor, op, data: calls.append(data) or {})
    assert client.get("/admin/stats/overview?from=2026-10-01&to=2026-10-02", headers=auth).status_code == 200
    assert calls[0] == {"from": "2026-10-01T00:00:00+07:00", "to": "2026-10-03T00:00:00+07:00"}
    assert client.get("/admin/stats/overview?from=2026-10-03&to=2026-10-02", headers=auth).status_code == 422


def test_rate_limiter_passes_hash_to_database(monkeypatch):
    db = Mock()
    db.rpc.return_value.execute.return_value.data = False
    monkeypatch.setattr(service, "get_admin_client", lambda: db)
    with pytest.raises(AppError) as exc:
        service.check_rate("admin-login-email:private@example.test", 5, 300)
    assert exc.value.status_code == 429
    assert "private" not in json.dumps(db.rpc.call_args.kwargs)
    assert len(db.rpc.call_args.args[1]["p_key"]) == 64


def test_missing_food_exception_returns_404_without_exposing_database_details(monkeypatch):
    from postgrest.exceptions import APIError
    db = Mock()
    db.rpc.return_value.execute.side_effect = APIError({"code": "P0002", "message": "private database detail"})
    monkeypatch.setattr(service, "get_admin_client", lambda: db)
    with pytest.raises(AppError) as caught:
        service.rpc(str(uuid.uuid4()), "foods.save", {"id": 99})
    assert caught.value.status_code == 404
    assert caught.value.code == "NOT_FOUND"
    assert "private" not in caught.value.message


def test_business_conflict_returns_409_without_retry_or_database_details(monkeypatch):
    from postgrest.exceptions import APIError
    db = Mock()
    db.rpc.return_value.execute.side_effect = APIError({"code": "PT409", "message": "private database detail"})
    monkeypatch.setattr(service, "get_admin_client", lambda: db)
    with pytest.raises(AppError) as caught:
        service.rpc(str(uuid.uuid4()), "foods.commit", {})
    assert caught.value.status_code == 409
    assert caught.value.code == "ADMIN_CONFLICT"
    assert "private" not in caught.value.message
    assert db.rpc.return_value.execute.call_count == 1


def test_failed_admin_login_is_audited_once(client, monkeypatch):
    from app.api.routes import admin
    events = []
    monkeypatch.setattr(service, "audit_event", lambda *a, **kw: events.append(a[1]))
    def reject(body, request):
        raise AppError(401, "INVALID_CREDENTIALS", "Sai email hoặc mật khẩu")
    monkeypatch.setattr(admin, "user_login", reject)
    response = client.post("/admin/login", json={"email": "admin@example.test", "password": "sai-mat-khau"})
    assert response.status_code == 401
    assert events == ["admin.login.failed"]


def test_food_check_violation_is_invalid_data_not_permission_denial(monkeypatch):
    from postgrest.exceptions import APIError
    db = Mock()
    db.rpc.return_value.execute.side_effect = APIError({"code": "23514", "message": "check"})
    events = []
    monkeypatch.setattr(service, "get_admin_client", lambda: db)
    monkeypatch.setattr(service, "audit_event", lambda *a, **kw: events.append(a))
    with pytest.raises(AppError) as caught:
        service.rpc(str(uuid.uuid4()), "foods.save", {})
    assert caught.value.status_code == 422 and events == []
    with pytest.raises(AppError) as caught:
        service.rpc("actor", "users.role", {})
    assert caught.value.code == "PROTECTED_ADMIN" and events == [("actor", "admin.operation.denied", "users.role")]


def test_preview_warns_when_import_updates_soft_deleted_food(client, profiles, monkeypatch):
    _, auth = headers(profiles, "content_admin")
    data = FoodWrite.model_validate(food()).model_dump(mode="json")
    monkeypatch.setattr(service, "rpc", lambda actor, op, payload: [{
        "food": data, "action": "update", "expected_updated_at": "2026-10-01T00:00:00+00:00",
        "deleted": True, "duplicates": [], "conflict": False}])
    monkeypatch.setattr("app.api.routes.admin.settings_service.get_float", lambda key, default, *a: default)
    response = client.post("/admin/foods/import/preview", headers=auth,
                           files={"file": ("foods.csv", imp.export_csv([data]).encode("utf-8"), "text/csv")})
    row = response.json()["rows"][0]
    assert row["action"] == "update" and any("xóa mềm" in w for w in row["warnings"])
    assert response.json()["can_commit"]


def test_food_image_storage_failure_returns_503_without_linking(client, profiles, monkeypatch):
    from PIL import Image
    from app.api.routes import admin
    _, auth = headers(profiles, "content_admin")
    raw = io.BytesIO()
    Image.new("RGB", (8, 8), "red").save(raw, "PNG")
    db = Mock()
    db.storage.from_.return_value.upload.side_effect = RuntimeError("storage down")
    monkeypatch.setattr(admin, "get_admin_client", lambda: db)
    calls = []
    monkeypatch.setattr(service, "rpc", lambda actor, op, payload: calls.append(op) or {"id": 1})
    response = client.post("/admin/foods/1/image", headers=auth,
                           files={"file": ("image.png", raw.getvalue(), "image/png")})
    assert response.status_code == 503 and response.json()["error"]["code"] == "IMAGE_UPLOAD_FAILED"
    assert calls == ["foods.detail"]


def test_reset_password_sends_reason_to_audited_rpc(client, profiles, monkeypatch):
    from app.api.routes import admin
    _, auth = headers(profiles, "support")
    calls = []
    monkeypatch.setattr(service, "rpc", lambda actor, op, payload: calls.append((op, payload)) or {"email": "u@example.test"})
    monkeypatch.setattr(admin, "new_auth_client", lambda: Mock())
    target = str(uuid.uuid4())
    response = client.post(f"/admin/users/{target}/reset-password", headers=auth,
                           json={"reason": "Người dùng yêu cầu qua hỗ trợ"})
    assert response.status_code == 200
    assert calls == [("users.reset.requested", {"id": target, "reason": "Người dùng yêu cầu qua hỗ trợ"})]
````


## `backend/tests/conftest.py`

````python
"""Cấu hình chung cho test: biến môi trường giả, khóa ký JWT giả lập Supabase."""
import os
import time
import uuid

import jwt
import pytest
from cryptography.hazmat.primitives.asymmetric import ec

# Đặt biến môi trường TRƯỚC khi import app (Settings đọc lúc khởi tạo)
os.environ.update({
    "APP_ENV": "local",
    "SUPABASE_URL": "https://test-project.supabase.co",
    "SUPABASE_PUBLISHABLE_KEY": "sb_publishable_test",
    "SUPABASE_SECRET_KEY": "sb_secret_test",
    "SUPABASE_JWT_SECRET": "",
    "CORS_ORIGINS": "http://localhost:5173",
})

from fastapi.testclient import TestClient  # noqa: E402

from app.api import deps  # noqa: E402
from app.core import security  # noqa: E402
from app.main import app  # noqa: E402

ISSUER = "https://test-project.supabase.co/auth/v1"
KID = "test-key-1"
PRIVATE_KEY = ec.generate_private_key(ec.SECP256R1())   # cặp khóa ES256 giống Supabase


class FakeJWKClient:
    """Thay PyJWKClient: trả khóa công khai của cặp khóa test thay vì gọi mạng."""

    def get_signing_key_from_jwt(self, token):
        if jwt.get_unverified_header(token).get("kid") != KID:
            raise jwt.PyJWKClientError("Unable to find a signing key that matches")
        return type("Key", (), {"key": PRIVATE_KEY.public_key()})()


def make_token(sub=None, *, exp_in=3600, aud="authenticated", iss=ISSUER, role="authenticated",
               key=PRIVATE_KEY, kid=KID, alg="ES256"):
    now = int(time.time())
    payload = {"sub": sub or str(uuid.uuid4()), "aud": aud, "iss": iss, "role": role,
               "email": "a@test.local", "iat": now, "exp": now + exp_in}
    return jwt.encode(payload, key, algorithm=alg, headers={"kid": kid})


@pytest.fixture
def profiles(monkeypatch):
    """Giả lập bảng profiles: dict user_id -> {role, is_locked, locked_reason}."""
    data: dict[str, dict] = {}
    monkeypatch.setattr(deps, "load_profile", lambda uid: data.get(uid))
    return data


@pytest.fixture
def client(monkeypatch):
    # IO admin được thay riêng; test Supabase thật nằm trong tests_live/.
    from app.services import admin_service
    monkeypatch.setattr(admin_service, "audit_event", lambda *a, **kw: None)
    monkeypatch.setattr(admin_service, "check_rate", lambda *a, **kw: None)
    monkeypatch.setattr(admin_service, "session_allowed", lambda *a, **kw: True)
    monkeypatch.setattr(security, "_jwks_client", lambda url: FakeJWKClient())
    return TestClient(app)
````


## `backend/tests_live/test_gd9a_admin_live.py`

````python
"""Supabase thật sau migration 12. Chỉ chạy RUN_LIVE_TESTS=1, trên project test riêng."""
import os
import uuid
import base64
import hashlib
import hmac
import io
import struct
import time
from datetime import datetime, timedelta
from pathlib import Path
from urllib.parse import urlparse
from zoneinfo import ZoneInfo

import pytest
from postgrest.exceptions import APIError
from PIL import Image

from app.core.supabase_client import get_admin_client, get_user_client, new_auth_client
from app.core.config import get_settings
from app.services.admin_import import export_csv
from tests_live.conftest import LiveUser


@pytest.fixture(scope="module")
def admin_accounts(client):
    if get_settings().admin_require_mfa:
        pytest.skip("Test RBAC tạo super_admin tạm aal1: dùng ADMIN_REQUIRE_MFA=false trên project test; thử MFA riêng")
    token = os.environ.get("GD9_SUPER_ADMIN_ACCESS_TOKEN")
    if not token:
        pytest.skip("Cần GD9_SUPER_ADMIN_ACCESS_TOKEN của super_admin trên project test")
    root = {"Authorization": "Bearer " + token}
    response = client.get("/admin/me", headers=root)
    assert response.status_code == 200 and response.json()["role"] == "super_admin", response.text
    accounts = {}
    try:
        for role in ("user", "user_b", "support", "content_admin", "super_admin"):
            person = LiveUser(client, "gd9-" + role)
            accounts[role] = person
            if role not in ("user", "user_b"):
                response = client.put(f"/admin/users/{person.id}/role", headers=root,
                                      json={"role": role, "reason": "Tạo fixture kiểm thử GĐ9"})
                assert response.status_code == 200, response.text
        yield accounts, root
    finally:
        for person in accounts.values():
            person.cleanup()


def test_real_role_matrix(client, admin_accounts):
    accounts, _ = admin_accounts
    for role, person in accounts.items():
        for path, allowed in [("/admin/users", {"support", "super_admin"}),
                              ("/admin/foods", {"content_admin", "super_admin"}),
                              ("/admin/audit-logs", {"super_admin"})]:
            response = client.get(path, headers=person.headers)
            assert response.status_code == (200 if role in allowed else 403), (role, path, response.text)


def test_real_all_admin_routes_deny_user_and_missing_token_is_audited(client, admin_accounts):
    accounts, root = admin_accounts
    response = client.get("/admin/me")
    assert response.status_code == 401
    denied = client.get("/admin/audit-logs", headers=root,
                        params={"action": "permission.denied", "entity": "MISSING_TOKEN"})
    assert denied.status_code == 200 and denied.json()["total"] > 0
    for route in client.app.routes:
        path = getattr(route, "path", "")
        if not path.startswith("/admin/") or path == "/admin/login":
            continue
        path = (path.replace("{food_id}", "1").replace("{alias_id}", "1")
                .replace("{user_id}", accounts["user"].id))
        for method in getattr(route, "methods", set()) - {"HEAD", "OPTIONS"}:
            response = client.request(method, path, headers=accounts["user"].headers)
            assert response.status_code == 403, (method, path, response.status_code)
            second = client.request(method, path, headers=accounts["user_b"].headers)
            assert second.status_code == 403, (method, path, second.status_code)
    response = client.post("/admin/login", json={"email": accounts["user"].email,
                                                "password": accounts["user"].password})
    assert response.status_code == 403


def test_real_role_change_rechecks_existing_jwt(client, admin_accounts):
    accounts, root = admin_accounts
    actor = accounts["support"]
    try:
        response = client.put(f"/admin/users/{actor.id}/role", headers=root,
                              json={"role": "content_admin", "reason": "Thử hiệu lực role trên JWT cũ"})
        assert response.status_code == 200
        assert client.get("/admin/users", headers=actor.headers).status_code == 403
        response = client.get("/admin/foods", headers=actor.headers)
        assert response.status_code == 200, response.text
    finally:
        response = client.put(f"/admin/users/{actor.id}/role", headers=root,
                              json={"role": "support", "reason": "Khôi phục vai trò fixture sau test"})
        assert response.status_code == 200, response.text


@pytest.mark.parametrize("user_key", ["user", "user_b"])
def test_real_postgrest_cannot_elevate_or_call_admin_rpc(client, admin_accounts, user_key):
    accounts, _ = admin_accounts
    person = accounts[user_key]
    db = get_user_client(person.headers["Authorization"].split(" ", 1)[1])
    for payload in ({"role": "super_admin"}, {"is_locked": True, "locked_reason": "forged reason"},
                    {"sessions_revoked_before": None}):
        with pytest.raises(APIError):
            db.table("profiles").update(payload).eq("id", person.id).execute()
    with pytest.raises(APIError):
        db.rpc("admin_execute", {"p_actor": accounts["super_admin"].id, "p_operation": "users.list",
                                 "p_payload": {}, "p_request_id": "forged"}).execute()
    assert client.put("/me", headers=person.headers, json={"role": "super_admin"}).status_code in (200, 422)
    role = get_admin_client().table("profiles").select("role").eq("id", person.id).execute().data[0]["role"]
    assert role == "user"


def test_real_minimal_user_view_and_audit(client, admin_accounts):
    accounts, root = admin_accounts
    person = accounts["user"]
    response = client.get(f"/admin/users/{person.id}", headers=accounts["support"].headers)
    assert response.status_code == 200, response.text
    assert set(response.json()) == {"id", "display_name", "email", "role", "is_locked", "created_at"}
    assert client.get("/admin/users", headers=accounts["content_admin"].headers).status_code == 403
    logs = client.get("/admin/audit-logs", headers=root,
                      params={"actor_id": accounts["support"].id, "action": "users.detail"}).json()
    assert any(log["entity_id"] == person.id for log in logs["items"])
    denied = client.get("/admin/audit-logs", headers=root,
                        params={"actor_id": accounts["content_admin"].id, "action": "permission.denied"}).json()
    assert denied["total"] > 0


def test_real_locked_and_old_refreshed_session_stays_revoked(client, admin_accounts):
    accounts, root = admin_accounts
    target = LiveUser(client, "gd9-lock")
    try:
        session = new_auth_client().auth.sign_in_with_password({"email": target.email, "password": target.password}).session
        token = target.headers["Authorization"].split(" ", 1)[1]
        old_db = get_user_client(token)
        response = client.put(f"/admin/users/{target.id}/lock", headers=root,
                              json={"is_locked": True, "reason": "Khóa để kiểm thử thu hồi phiên"})
        assert response.status_code == 200, response.text
        assert client.get("/me", headers=target.headers).status_code == 403
        assert old_db.table("profiles").select("id").execute().data == []
        # GoTrue có thể cấp JWT mới, nhưng cùng session gốc đã bị NutriSnap thu hồi.
        refreshed = new_auth_client().auth.refresh_session(session.refresh_token).session
        refreshed_headers = {"Authorization": "Bearer " + refreshed.access_token}
        assert client.get("/me", headers=refreshed_headers).status_code == 403
        assert client.put(f"/admin/users/{target.id}/lock", headers=root,
                          json={"is_locked": False, "reason": "Mở khóa sau kiểm thử"}).status_code == 200
        response = client.get("/me", headers=target.headers)
        assert response.status_code == 401 and response.json()["error"]["code"] == "SESSION_REVOKED"
        assert old_db.table("profiles").select("id").execute().data == []
        assert client.get("/me", headers=refreshed_headers).status_code == 401
        response = client.post("/auth/refresh", json={"refresh_token": refreshed.refresh_token})
        assert response.status_code == 401 and response.json()["error"]["code"] == "SESSION_REVOKED"
        # Đăng nhập mới tạo session có created_at mới, được dùng bình thường.
        response = client.post("/auth/login", json={"email": target.email, "password": target.password})
        assert response.status_code == 200, response.text
        new_headers = {"Authorization": "Bearer " + response.json()["access_token"]}
        assert client.get("/me", headers=new_headers).status_code == 200
    finally:
        target.cleanup()


def test_real_no_self_lock_or_support_role_change(client, admin_accounts):
    accounts, _ = admin_accounts
    admin = accounts["super_admin"]
    assert client.put(f"/admin/users/{admin.id}/lock", headers=admin.headers,
                      json={"is_locked": True, "reason": "Thử tự khóa chính mình"}).status_code == 403
    assert client.put(f"/admin/users/{accounts['user'].id}/role", headers=accounts["support"].headers,
                      json={"role": "super_admin", "reason": "Thử thay vai trò trái phép"}).status_code == 403
    assert client.put(f"/admin/users/{admin.id}/lock", headers=accounts["support"].headers,
                      json={"is_locked": True, "reason": "Thử khóa admin trái phép"}).status_code == 403
    assert client.post(f"/admin/users/{admin.id}/reset-password", headers=accounts["support"].headers,
                       json={"reason": "Thử reset admin trái phép"}).status_code == 403


def fixture_food():
    suffix = uuid.uuid4().hex[:12]
    return {"code": "gd9-live-" + suffix, "name_vi": "GD9 món " + suffix, "category": "gd9-test",
            "kcal_100g": 100, "protein_100g": 5, "carb_100g": 10, "fat_100g": 4,
            "source": "custom", "source_ref": "Nguồn kiểm thử GĐ9", "default_serving_g": 100}


def test_real_food_filters_aliases_soft_delete_restore_and_audit(client, admin_accounts):
    accounts, root = admin_accounts
    actor = accounts["content_admin"]
    row = fixture_food()
    row["name_vi"] = "Phở nghiệm thu " + row["code"]
    fid = None
    try:
        response = client.post("/admin/foods", headers=actor.headers, json=row)
        assert response.status_code == 201, response.text
        fid = response.json()["food"]["id"]
        alias = "Bún kiểm thử " + uuid.uuid4().hex[:12]
        response = client.post(f"/admin/foods/{fid}/aliases", headers=actor.headers, json={"alias": alias})
        assert response.status_code == 200, response.text
        detail = client.get(f"/admin/foods/{fid}", headers=actor.headers).json()
        alias_id = next(a["id"] for a in detail["aliases"] if a["alias"] == alias)
        # Tìm không dấu, lọc và phân trang phải qua SQL thật.
        from app.core.text import normalize_text
        filters = {"q": normalize_text(alias), "category": row["category"], "status": "approved", "page_size": 1}
        result = client.get("/admin/foods", headers=actor.headers, params=filters).json()
        assert result["total"] == 1 and result["items"][0]["id"] == fid
        assert client.get("/admin/foods", headers=actor.headers, params=filters | {"offset": 1}).json()["items"] == []
        assert client.delete(f"/admin/foods/{fid}", headers=actor.headers).status_code == 200
        assert client.get("/admin/foods", headers=actor.headers, params=filters).json()["total"] == 0
        assert client.get("/admin/foods", headers=actor.headers,
                          params=filters | {"is_deleted": True}).json()["total"] == 1
        assert client.post(f"/admin/foods/{fid}/restore", headers=actor.headers).status_code == 200
        assert client.delete(f"/admin/foods/{fid}/aliases/{alias_id}", headers=actor.headers).status_code == 200
        assert client.get("/admin/foods", headers=actor.headers, params=filters).json()["total"] == 0
        logs = client.get("/admin/audit-logs", headers=root,
                          params={"actor_id": actor.id, "page_size": 100}).json()["items"]
        actions = {log["action"] for log in logs}
        assert {"foods.save", "foods.delete", "foods.restore", "aliases.add", "aliases.delete"} <= actions
    finally:
        if fid:
            get_admin_client().table("foods").delete().eq("id", fid).execute()


def test_real_stale_preview_rejected_without_overwriting_new_data(client, admin_accounts):
    accounts, _ = admin_accounts
    auth = accounts["content_admin"].headers
    row = fixture_food()
    fid = None
    try:
        created = client.post("/admin/foods", headers=auth, json=row)
        assert created.status_code == 201, created.text
        fid = created.json()["food"]["id"]
        preview = client.post("/admin/foods/import/preview", headers=auth,
                              files={"file": ("foods.csv", export_csv([row]).encode("utf-8"), "text/csv")})
        assert preview.status_code == 200 and preview.json()["can_commit"], preview.text
        changed = row | {"kcal_100g": 200}
        assert client.put(f"/admin/foods/{fid}", headers=auth, json=changed).status_code == 200
        committed = client.post("/admin/foods/import/commit", headers=auth, json={
            "preview_token": preview.json()["preview_token"], "idempotency_key": str(uuid.uuid4())})
        assert committed.status_code == 409, committed.text
        saved = client.get(f"/admin/foods/{fid}", headers=auth)
        assert saved.status_code == 200 and saved.json()["kcal_100g"] == 200
    finally:
        if fid:
            get_admin_client().table("foods").delete().eq("id", fid).execute()


def test_real_dashboard_server_aggregates_and_minimal_user_pagination(client, admin_accounts):
    accounts, _ = admin_accounts
    today = datetime.now(ZoneInfo("Asia/Ho_Chi_Minh")).date()
    for role in ("support", "content_admin", "super_admin"):
        response = client.get("/admin/stats/overview", headers=accounts[role].headers,
                              params={"from": (today - timedelta(days=6)).isoformat(), "to": today.isoformat()})
        assert response.status_code == 200, response.text
        data = response.json()
        assert data["total_users"] >= 5 and len(data["daily"]) == 7
        assert data["new_users"] == sum(day["new_users"] for day in data["daily"])
        assert data["scans"] == sum(day["scans"] for day in data["daily"])
        assert data["successful_scans"] == sum(day["successful_scans"] for day in data["daily"])
        if data["scans"] == 0:
            assert data["success_rate"] is None
        assert "top_foods" in data and "ai_today" in data
        assert not {"email", "display_name", "chat", "weight_kg"}.intersection(data)
    person = accounts["user"]
    response = client.get("/admin/users", headers=accounts["support"].headers,
                          params={"q": person.email, "role": "user", "is_locked": False, "page_size": 1})
    assert response.status_code == 200, response.text
    data = response.json()
    assert data["total"] == 1 and data["items"][0]["id"] == person.id
    assert set(data["items"][0]) == {"id", "display_name", "email", "role", "is_locked", "created_at"}


def test_real_preview_idempotent_commit_and_immutable_audit(client, admin_accounts):
    accounts, root = admin_accounts
    auth = accounts["content_admin"].headers
    row = fixture_food()
    db = get_admin_client()
    try:
        text = export_csv([row]).encode("utf-8")
        preview = client.post("/admin/foods/import/preview", headers=auth,
                              files={"file": ("foods.csv", text, "text/csv")})
        assert preview.status_code == 200, preview.text
        assert preview.json()["can_commit"], preview.text
        assert db.table("foods").select("id").eq("code", row["code"]).execute().data == []
        payload = {"preview_token": preview.json()["preview_token"], "idempotency_key": str(uuid.uuid4())}
        first = client.post("/admin/foods/import/commit", headers=auth, json=payload)
        second = client.post("/admin/foods/import/commit", headers=auth, json=payload)
        assert first.status_code == second.status_code == 200, (first.text, second.text)
        assert first.json() == second.json() == {"processed": 1}
        changed_preview = client.post("/admin/foods/import/preview", headers=auth,
            files={"file": ("foods.csv", export_csv([row | {"kcal_100g": 101}]).encode("utf-8"), "text/csv")})
        assert changed_preview.status_code == 200 and changed_preview.json()["can_commit"]
        conflict = client.post("/admin/foods/import/commit", headers=auth,
            json=payload | {"preview_token": changed_preview.json()["preview_token"]})
        assert conflict.status_code == 409, conflict.text
        assert db.table("foods").select("kcal_100g").eq("code", row["code"]).execute().data[0]["kcal_100g"] == 100
        foods = db.table("foods").select("id").eq("code", row["code"]).execute().data
        assert len(foods) == 1
        logs = client.get("/admin/audit-logs", headers=root, params={"actor_id": accounts["content_admin"].id,
                          "entity": "foods", "action": "foods.commit"}).json()["items"]
        log = next(x for x in logs if x["entity_id"] == str(foods[0]["id"]))
        assert log["request_id"] and log["before"] is None and log["after"]["code"] == row["code"]
        assert not {"owner_id", "created_by", "reviewed_by"}.intersection(log["after"])
        with pytest.raises(APIError):
            db.table("audit_logs").update({"actor_id": None}).eq("id", log["id"]).execute()
        with pytest.raises(APIError):
            db.table("audit_logs").delete().eq("id", log["id"]).execute()
    finally:
        # Chỉ xóa fixture có code UUID riêng; audit tương ứng được giữ nguyên.
        db.table("foods").delete().eq("code", row["code"]).execute()


def test_real_food_update_preserves_meal_snapshot(client, admin_accounts):
    accounts, _ = admin_accounts
    auth = accounts["content_admin"].headers
    row = fixture_food()
    fid = mid = None
    try:
        response = client.post("/admin/foods", headers=auth, json=row)
        assert response.status_code == 201, response.text
        fid = response.json()["food"]["id"]
        meal = client.post("/meals", headers=accounts["user"].headers,
                           json={"meal_type": "lunch", "items": [{"food_id": fid, "grams": 100}]})
        assert meal.status_code == 201, meal.text
        mid = meal.json()["id"]
        old = meal.json()["items"][0]
        assert client.put(f"/admin/foods/{fid}", headers=auth,
                          json=row | {"name_vi": row["name_vi"] + " mới", "kcal_100g": 200}).status_code == 200
        saved = get_admin_client().table("meal_items").select("name_snapshot,kcal,protein,carb,fat") \
            .eq("meal_id", mid).execute().data[0]
        assert saved == {k: old[k] for k in saved}
    finally:
        if mid:
            client.delete(f"/meals/{mid}", headers=accounts["user"].headers)
        if fid:
            get_admin_client().table("foods").delete().eq("id", fid).execute()


def test_real_food_image_upload_strips_exif_and_invalid_image_leaves_no_object(client, admin_accounts):
    accounts, root = admin_accounts
    actor = accounts["content_admin"]
    db = get_admin_client()
    bucket = db.storage.from_("food-images")
    fid = None
    try:
        response = client.post("/admin/foods", headers=actor.headers, json=fixture_food())
        assert response.status_code == 201
        fid = response.json()["food"]["id"]
        prefix = f"admin/{fid}"
        response = client.post(f"/admin/foods/{fid}/image", headers=actor.headers,
                               files={"file": ("fake.jpg", b"not-an-image", "image/jpeg")})
        assert response.status_code == 415
        assert bucket.list(prefix) == []
        image = Image.new("RGB", (48, 32), "green")
        exif = Image.Exif()
        exif[270] = "GD9 EXIF fixture must be removed"
        raw = io.BytesIO()
        image.save(raw, "JPEG", exif=exif)
        response = client.post(f"/admin/foods/{fid}/image", headers=actor.headers,
                               files={"file": ("fixture.jpg", raw.getvalue(), "image/jpeg")})
        assert response.status_code == 200, response.text
        url = response.json()["image_url"]
        key = urlparse(url).path.split("/food-images/", 1)[1]
        assert key.startswith(prefix + "/")
        with Image.open(io.BytesIO(bucket.download(key))) as saved:
            assert saved.format == "JPEG" and saved.getexif() == {}
        food = db.table("foods").select("image_url").eq("id", fid).execute().data[0]
        assert food["image_url"] == url
        for action in ("food.image.upload.requested", "foods.image"):
            logs = client.get("/admin/audit-logs", headers=root,
                              params={"actor_id": actor.id, "action": action, "entity": "foods"})
            assert logs.status_code == 200, logs.text
            assert any(log["entity_id"] == str(fid) for log in logs.json()["items"])
    finally:
        if fid:
            # Chỉ dọn prefix của món fixture vừa tạo; không đụng dữ liệu món khác.
            files = bucket.list(f"admin/{fid}") or []
            if files:
                bucket.remove([f"admin/{fid}/{item['name']}" for item in files])
            db.table("foods").delete().eq("id", fid).execute()


def test_real_super_admin_totp_aal1_denied_aal2_allowed(client, admin_accounts, monkeypatch):
    _, root = admin_accounts
    person = LiveUser(client, "gd9-mfa")
    try:
        response = client.put(f"/admin/users/{person.id}/role", headers=root,
                              json={"role": "super_admin", "reason": "Tạo fixture thử TOTP thật"})
        assert response.status_code == 200
        auth = new_auth_client()
        session = auth.auth.sign_in_with_password({"email": person.email, "password": person.password}).session
        with monkeypatch.context() as patch:
            # Chỉ bật trong tiến trình test, không sửa setting Supabase/Render.
            patch.setattr(get_settings(), "admin_require_mfa", True)
            response = client.get("/admin/me", headers={"Authorization": "Bearer " + session.access_token})
            assert response.status_code == 403 and response.json()["error"]["code"] == "MFA_REQUIRED"
            factor = auth.auth.mfa.enroll({"factor_type": "totp", "friendly_name": "GD9 acceptance fixture"})
            secret = factor.totp.secret
            key = base64.b32decode(secret + "=" * (-len(secret) % 8), casefold=True)
            digest = hmac.new(key, struct.pack(">Q", int(time.time()) // 30), hashlib.sha1).digest()
            offset = digest[-1] & 15
            code = f"{(struct.unpack('>I', digest[offset:offset + 4])[0] & 0x7fffffff) % 1000000:06d}"
            verified = auth.auth.mfa.challenge_and_verify({"factor_id": factor.id, "code": code})
            response = client.get("/admin/me", headers={"Authorization": "Bearer " + verified.access_token})
            assert response.status_code == 200 and response.json()["role"] == "super_admin"
    finally:
        person.cleanup()


def test_real_no_read_path_for_unreported_chat(client, admin_accounts):
    accounts, _ = admin_accounts
    other = accounts["user"].id
    for path in (f"/admin/users/{other}/chat", f"/admin/users/{other}/meals", "/admin/chat"):
        assert client.get(path, headers=accounts["super_admin"].headers).status_code == 404
    assert get_user_client(accounts["support"].headers["Authorization"].split(" ", 1)[1]) \
        .table("chat_messages").select("id").eq("user_id", other).execute().data == []


def test_sql_last_admin_and_atomic_audit():
    # Test này tạm hạ các super_admin khác TRONG transaction rồi ROLLBACK; chỉ project test riêng.
    if os.environ.get("GD9_SQL_TESTS") != "1" or not os.environ.get("GD9_SQL_TEST_DATABASE_URL"):
        pytest.skip("Cần GD9_SQL_TESTS=1 và DSN của project test riêng để test trigger cuối cùng")
    psycopg = pytest.importorskip("psycopg")
    sql = (Path(__file__).resolve().parents[2] / "supabase/tests/gd9a_admin_test.sql").read_text(encoding="utf-8")
    with psycopg.connect(os.environ["GD9_SQL_TEST_DATABASE_URL"], autocommit=True) as connection:
        connection.execute(sql, prepare=False)
````


## `backend/tests_live/conftest.py`

````python
"""Kiểm thử TÍCH HỢP với Supabase thật (RLS, trigger, Storage): chạy app FastAPI thật với .env thật.

Tách khỏi tests/ vì tests/conftest.py đặt biến môi trường giả. Chỉ chạy khi đặt RUN_LIVE_TESTS=1:
    $env:RUN_LIVE_TESTS=1; .venv\\Scripts\\python -m pytest tests_live -v
Tạo 2 tài khoản tạm (@nutrisnap.test), xóa sạch (cả ảnh Storage) khi chạy xong.
"""
import os
import secrets
import uuid

import pytest

# Không đặt RUN_LIVE_TESTS=1 thì bỏ qua toàn bộ thư mục (không gọi Supabase thật ngoài ý muốn)
if os.environ.get("RUN_LIVE_TESTS") != "1":
    collect_ignore_glob = ["test_*.py"]

from fastapi.testclient import TestClient  # noqa: E402

from app.core.supabase_client import get_admin_client  # noqa: E402
if os.environ.get("RUN_LIVE_TESTS") == "1":
    from app.main import app  # noqa: E402

BUCKET = "meal-images"


class LiveUser:
    def __init__(self, client: TestClient, tag: str):
        self.email = f"gd6-{tag}-{uuid.uuid4().hex[:8]}@nutrisnap.test"
        self.password = "Gd6!" + secrets.token_urlsafe(12)
        admin = get_admin_client()
        self.id = admin.auth.admin.create_user(
            {"email": self.email, "password": self.password, "email_confirm": True}).user.id
        r = client.post("/auth/login", json={"email": self.email, "password": self.password})
        if r.status_code != 200:
            admin.auth.admin.delete_user(self.id)
            raise AssertionError(r.text)
        self.headers = {"Authorization": f"Bearer {r.json()['access_token']}"}

    def cleanup(self):
        admin = get_admin_client()
        st = admin.storage.from_(BUCKET)
        files = []
        for y in st.list(self.id) or []:
            for m in st.list(f"{self.id}/{y['name']}") or []:
                files += [f"{self.id}/{y['name']}/{m['name']}/{f['name']}"
                          for f in st.list(f"{self.id}/{y['name']}/{m['name']}") or []]
        if files:
            st.remove(files)
        admin.auth.admin.delete_user(self.id)   # profiles, meals, foods riêng... xóa theo ON DELETE CASCADE


@pytest.fixture(scope="session")
def client():
    return TestClient(app)


@pytest.fixture(scope="session")
def users(client):
    made = []
    try:
        made.append(LiveUser(client, "a"))
        made.append(LiveUser(client, "b"))
        yield made[0], made[1]
    finally:   # lỗi giữa chừng (ví dụ Supabase giới hạn đăng nhập) vẫn xóa tài khoản đã tạo
        for u in made:
            u.cleanup()
````


## `supabase/tests/gd9a_admin_test.sql`

````sql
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
````


## `backend/scripts/export_gd9a_sources.py`

````python
"""Gom mã GĐ9A để sinh viên đọc/in; file gốc vẫn là nguồn chuẩn."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
FILES = [
    "supabase/12_gd9a_admin.sql", "supabase/12_gd9a_admin_rollback.sql",
    "backend/app/schemas/admin.py", "backend/app/services/admin_service.py",
    "backend/app/services/admin_import.py", "backend/app/api/admin_deps.py",
    "backend/app/api/routes/admin.py", "backend/app/core/admin_body_limit.py",
    "backend/app/api/deps.py", "backend/app/api/routes/auth.py", "backend/app/core/errors.py",
    "backend/app/main.py", "backend/app/core/config.py", "backend/.env.example",
    "backend/tests/test_gd9a_admin.py", "backend/tests/conftest.py",
    "backend/tests_live/test_gd9a_admin_live.py", "backend/tests_live/conftest.py",
    "supabase/tests/gd9a_admin_test.sql", "backend/scripts/export_gd9a_sources.py",
    "backend/scripts/accept_gd9a.py", "backend/tests/test_gd9a_acceptance.py",
    "backend/scripts/check_gd9a_render.py",
]


def main():
    parts = ["# Mã đầy đủ GĐ9A — Đợt 1\n\n"
             "Sinh từ `backend/scripts/export_gd9a_sources.py`. "
             "Xem [hướng dẫn và trạng thái nghiệm thu](16_giai_doan_9a.md).\n"]
    for relative in FILES:
        path = ROOT / relative
        language = "python" if path.suffix == ".py" else "sql" if path.suffix == ".sql" else "text"
        parts.append(f"\n## `{relative}`\n\n````{language}\n{path.read_text(encoding='utf-8').rstrip()}\n````\n")
    destination = ROOT / "docs/gd9a_ma_nguon.md"
    destination.write_text("\n".join(parts), encoding="utf-8")
    print(f"Exported {len(FILES)} files -> {destination.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
````


## `backend/scripts/accept_gd9a.py`

````python
"""Nghiệm thu GĐ9A: tách tiến trình offline/live, không coi test bị skip là đạt."""
import argparse
import hashlib
import importlib.util
import json
import os
import subprocess
import sys
from datetime import datetime, timezone
from email.utils import parsedate_to_datetime
from pathlib import Path
from urllib.parse import unquote, urlparse
from xml.etree import ElementTree as ET

BACKEND = Path(__file__).resolve().parents[1]
ROOT = BACKEND.parent
sys.path.insert(0, str(BACKEND))


def load_test_env(path: Path) -> None:
    """Chỉ nạp cấu hình backend/test; không cho file env thay biến chạy Python/shell."""
    from dotenv import dotenv_values

    allowed = {"APP_ENV", "LOG_LEVEL", "ADMIN_REQUIRE_MFA", "SUPABASE_URL",
               "SUPABASE_PUBLISHABLE_KEY", "SUPABASE_SECRET_KEY", "SUPABASE_JWT_SECRET",
               "GD9_TEST_PROJECT_REF", "GD9_SUPER_ADMIN_ACCESS_TOKEN",
               "GD9_SQL_TEST_DATABASE_URL", "RUN_LIVE_TESTS", "GD9_SQL_TESTS"}
    if not path.is_file():
        raise ValueError("Không tìm thấy file cấu hình test")
    for name, value in dotenv_values(path).items():
        if name in allowed and value is not None:
            os.environ[name] = value


def validate_sql_evidence(path: Path, supabase_url: str) -> dict:
    """Chỉ dùng kết quả SQL thật của cùng project và đúng phiên bản mã nguồn."""
    try:
        evidence = json.loads(path.read_text(encoding="utf-8"))
        hostname = urlparse(supabase_url).hostname or ""
        if hostname != evidence["project_ref"] + ".supabase.co":
            raise ValueError()
        if (evidence["status"] != "sql_checks_passed_api_pending"
                or evidence["sql_security_suite"]["passed"] is not True
                or any(evidence.get(name) is not True for name in
                       ("migration12_applied", "migration12_repeat", "restored"))
                or any(evidence["rollback"].get(name) is not True for name in
                       ("admin_rpc_removed", "session_guard_kept", "imports_kept"))
                or any(evidence["cleanup"].get(name) != 0 for name in
                       ("remaining_profiles", "remaining_foods", "remaining_audits"))):
            raise ValueError()
        for key, relative_path in (("migration_sha256", "supabase/12_gd9a_admin.sql"),
                                   ("sql_test_sha256", "supabase/tests/gd9a_admin_test.sql")):
            if evidence[key] != hashlib.sha256((ROOT / relative_path).read_bytes()).hexdigest():
                raise ValueError()
        checked_at = datetime.fromisoformat(evidence["checked_at"])
        age = (datetime.now(timezone.utc) - checked_at).total_seconds()
        if not 0 <= age <= 72 * 3600:
            raise ValueError()
    except (OSError, KeyError, TypeError, ValueError, AttributeError):
        raise ValueError("Bằng chứng SQL thiếu, quá 72 giờ, khác project hoặc không khớp mã nguồn") from None
    return {"verified": True, "project_ref": evidence["project_ref"],
            "checked_at": evidence["checked_at"], "migration_sha256": evidence["migration_sha256"],
            "sql_test_sha256": evidence["sql_test_sha256"], "execution": evidence["execution"]}


def sql_dsn_matches_project(dsn: str, project_ref: str) -> bool:
    """Không để DSN SQL trỏ production trong khi API URL trỏ project test."""
    try:
        parsed = urlparse(dsn)
        if not project_ref or parsed.scheme not in ("postgres", "postgresql"):
            return False
        hostname = parsed.hostname or ""
        return (hostname == f"db.{project_ref}.supabase.co"
                or (hostname.endswith(".pooler.supabase.com")
                    and unquote(parsed.username or "") == f"postgres.{project_ref}"))
    except ValueError:
        return False


def missing_live_requirements(sql_evidence: dict | None = None) -> list[str]:
    from pydantic import ValidationError
    from app.core.config import Settings

    missing = []
    try:
        settings = Settings(_env_file=BACKEND / ".env")
    except ValidationError as exc:
        # Chỉ xuất tên biến, không xuất input_value có thể chứa khóa bí mật.
        missing.extend(str(error["loc"][0]).upper() for error in exc.errors())
    else:
        if settings.supabase_url in ("https://your-project-ref.supabase.co", "https://test-project.supabase.co"):
            missing.append("SUPABASE_URL (cần project test thật)")
        for field in ("supabase_publishable_key", "supabase_secret_key"):
            value = getattr(settings, field).get_secret_value()
            if not value.strip() or value.startswith(("sb_publishable_xxx", "sb_secret_xxx")) or value in (
                    "sb_publishable_test", "sb_secret_test"):
                missing.append(field.upper())
        secret = settings.supabase_secret_key.get_secret_value()
        if secret and (secret.startswith("sb_publishable_")
                       or secret == settings.supabase_publishable_key.get_secret_value()):
            missing.append("SUPABASE_SECRET_KEY (cần secret/service_role, không dùng publishable key)")
        if settings.admin_require_mfa:
            missing.append("ADMIN_REQUIRE_MFA=false (chỉ tiến trình test RBAC)")
        expected_ref = os.environ.get("GD9_TEST_PROJECT_REF", "").strip()
        if not expected_ref or urlparse(settings.supabase_url).hostname != expected_ref + ".supabase.co":
            missing.append("GD9_TEST_PROJECT_REF (phải khớp project test trong SUPABASE_URL)")
        sql_dsn = os.environ.get("GD9_SQL_TEST_DATABASE_URL", "")
        if not sql_evidence and sql_dsn and not sql_dsn_matches_project(sql_dsn, expected_ref):
            missing.append("GD9_SQL_TEST_DATABASE_URL (DSN phải thuộc cùng project test)")
    for name in (("GD9_SUPER_ADMIN_ACCESS_TOKEN",) if sql_evidence else
                 ("GD9_SUPER_ADMIN_ACCESS_TOKEN", "GD9_SQL_TEST_DATABASE_URL")):
        if not os.environ.get(name, "").strip():
            missing.append(name)
    for name in (("RUN_LIVE_TESTS",) if sql_evidence else ("RUN_LIVE_TESTS", "GD9_SQL_TESTS")):
        if os.environ.get(name) != "1":
            missing.append(name + "=1")
    if not sql_evidence and importlib.util.find_spec("psycopg") is None:
        missing.append("driver psycopg[binary] (chỉ cần cho test SQL)")
    return sorted(set(missing))


def read_result(path: Path, returncode: int) -> dict:
    counts = {"tests": 0, "failures": 0, "errors": 0, "skipped": 0}
    try:
        root = ET.parse(path).getroot()
        suites = [root] if root.tag == "testsuite" else root.findall(".//testsuite")
        for suite in suites:
            for name in counts:
                counts[name] += int(suite.get(name, "0"))
    except (OSError, ValueError, ET.ParseError):
        return {"passed": False, "returncode": returncode, "reason": "Không đọc được kết quả JUnit"}
    passed = returncode == 0 and counts["tests"] > 0 and not any(
        counts[k] for k in ("failures", "errors", "skipped"))
    return {"passed": passed, "returncode": returncode, **counts}


def check_live_clock() -> dict:
    """Phát hiện lệch giờ trước khi tạo fixture; không nới kiểm tra JWT/TOTP."""
    import httpx
    from app.core.config import Settings

    settings = Settings()
    started = datetime.now(timezone.utc)
    response = httpx.get(settings.supabase_url + "/auth/v1/health", headers={
        "apikey": settings.supabase_publishable_key.get_secret_value(),
    }, timeout=15)
    response.raise_for_status()
    ended = datetime.now(timezone.utc)
    server = parsedate_to_datetime(response.headers["date"])
    if server.tzinfo is None:
        raise ValueError("Server không trả thời gian có múi giờ")
    midpoint = started + (ended - started) / 2
    skew = (server - midpoint).total_seconds()
    return {"passed": abs(skew) <= 10, "server_minus_local_seconds": round(skew, 2),
            "round_trip_seconds": round((ended - started).total_seconds(), 2)}


def run_suite(name: str, target: str, pytest_args: tuple[str, ...] = ()) -> dict:
    work = BACKEND / ".tools/gd9a_acceptance"
    work.mkdir(parents=True, exist_ok=True)
    junit = work / (name + ".xml")
    # Tên file riêng từng lần: không đọc nhầm báo cáo cũ nếu pytest lỗi trước collection.
    junit = junit.with_name(name + "-" + datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%S%f") + ".xml")
    outcome = subprocess.run(
        [sys.executable, "-m", "pytest", target, "-q", "--tb=short", "--junitxml=" + str(junit),
         "-o", "junit_logging=all", *pytest_args],
        cwd=BACKEND, capture_output=True, text=True, encoding="utf-8", errors="replace", check=False,
    )
    result = read_result(junit, outcome.returncode)
    # Không in stdout/stderr của test live: assertion có thể chứa token/tài khoản tạm.
    print(name + ": " + json.dumps(result, ensure_ascii=True), flush=True)
    return result


def main(argv=None) -> int:
    parser = argparse.ArgumentParser(description="Nghiem thu tu dong GD9A, khong in khoa bi mat")
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--offline", action="store_true", help="Chi chay test offline, bao phan live con thieu")
    mode.add_argument("--live", action="store_true", help="Chay offline va Supabase/SQL that")
    parser.add_argument("--test-project", action="store_true", help="Xac nhan dung project test rieng")
    parser.add_argument("--env-file", type=Path, help="File env test rieng, khong sua backend/.env")
    parser.add_argument("--sql-evidence", type=Path,
                        help="Bao cao SQL Editor that, cung project/code, trong 72 gio; thay DSN SQL")
    args = parser.parse_args(argv)
    setup_errors = []
    sql_evidence = None
    try:
        if args.env_file:
            load_test_env(args.env_file.resolve())
        if args.sql_evidence:
            if not args.live:
                raise ValueError("--sql-evidence chỉ dùng cùng --live")
            from app.core.config import Settings
            sql_evidence = validate_sql_evidence(args.sql_evidence.resolve(), Settings().supabase_url)
    except ValueError:
        # Chỉ dùng thông báo do helper tạo; không xuất lỗi validation chứa khóa cấu hình.
        setup_errors.append("Cấu hình test/bằng chứng SQL không hợp lệ")
    missing = (missing_live_requirements(sql_evidence) if args.sql_evidence else missing_live_requirements())
    missing.extend(setup_errors)
    if args.live and not args.test_project:
        missing.append("--test-project (SQL test tam thay vai tro roi rollback)")
    report = {"stage": "GD9A-dot-1", "checked_at": datetime.now(timezone.utc).isoformat(),
              "status": "pending_live", "missing_live_requirements": missing,
              "manual_checks_pending": ["MFA TOTP aal1/aal2", "Upload bucket food-images", "Email reset",
                                        "Migration 12 chay lai va rollback tren project test"]}
    if sql_evidence:
        report["sql_evidence"] = sql_evidence
        report["manual_checks_pending"].remove("Migration 12 chay lai va rollback tren project test")
    if args.live and not missing:
        try:
            report["clock"] = check_live_clock()
            if not report["clock"]["passed"]:
                missing.append("Đồng bộ đồng hồ hệ điều hành với giờ server (JWT/TOTP; sai lệch tối đa 10 giây)")
        except Exception:
            # Không xuất exception HTTP có thể chứa header cấu hình.
            missing.append("Không kiểm tra được giờ Supabase; kiểm tra mạng rồi chạy lại")
    if setup_errors or (args.live and missing):
        report["status"] = "blocked_configuration"
        code = 2
    else:
        offline = run_suite("offline", "tests")
        report["offline"] = offline
        code = 0 if offline["passed"] else 1
        if args.live and offline["passed"]:
            if sql_evidence:
                live = run_suite("live_api", "tests_live/test_gd9a_admin_live.py",
                                 ("-k", "not test_sql_last_admin_and_atomic_audit"))
            else:
                live = run_suite("live", "tests_live/test_gd9a_admin_live.py")
            report["live"] = live
            code = 0 if live["passed"] else 1
            report["status"] = "automated_checks_passed" if code == 0 else "live_checks_failed"
            if live["passed"]:
                # Các case này nằm trong file live, dùng Auth/Storage thật, không mock.
                report["live_checks"] = {"mfa_totp_aal1_aal2": True, "food_image_storage_exif": True}
                for check in ("MFA TOTP aal1/aal2", "Upload bucket food-images"):
                    report["manual_checks_pending"].remove(check)
        elif not offline["passed"]:
            report["status"] = "offline_checks_failed"
    report_name = "gd9a_offline_acceptance.json" if args.offline else "gd9a_acceptance.json"
    destination = ROOT / "docs/eval" / report_name
    destination.parent.mkdir(parents=True, exist_ok=True)
    destination.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print("Report: docs/eval/" + report_name + "; status=" + report["status"])
    for requirement in missing:
        print("Missing: " + requirement.encode("ascii", errors="backslashreplace").decode("ascii"))
    return code


if __name__ == "__main__":
    raise SystemExit(main())
````


## `backend/tests/test_gd9a_acceptance.py`

````python
"""Chặn nghiệm thu xanh giả khi pytest bị skip hoặc thiếu cấu hình live."""
import json
import hashlib
from datetime import datetime, timedelta, timezone
from unittest.mock import Mock

import pytest

from scripts import accept_gd9a as acceptance


@pytest.mark.parametrize("returncode,tests,skipped,failures,passed", [
    (0, 9, 0, 0, True), (0, 9, 9, 0, False), (0, 9, 1, 0, False),
    (0, 0, 0, 0, False), (1, 9, 0, 1, False), (5, 0, 0, 0, False),
])
def test_skipped_or_empty_suite_is_not_accepted(tmp_path, returncode, tests, skipped, failures, passed):
    path = tmp_path / "junit.xml"
    path.write_text(f'<testsuites><testsuite tests="{tests}" skipped="{skipped}" '
                    f'failures="{failures}" errors="0"/></testsuites>', encoding="utf-8")
    assert acceptance.read_result(path, returncode)["passed"] is passed


def test_missing_live_setup_never_starts_tests(tmp_path, monkeypatch):
    monkeypatch.setattr(acceptance, "ROOT", tmp_path)
    monkeypatch.setattr(acceptance, "missing_live_requirements", lambda: ["SUPABASE_URL"])
    run = Mock(side_effect=AssertionError("Không được tạo tài khoản khi chưa sẵn sàng"))
    monkeypatch.setattr(acceptance, "run_suite", run)
    assert acceptance.main(["--live", "--test-project"]) == 2
    run.assert_not_called()
    report = json.loads((tmp_path / "docs/eval/gd9a_acceptance.json").read_text(encoding="utf-8"))
    assert report["status"] == "blocked_configuration"
    assert "live" not in report


def test_live_requires_test_project_confirmation(tmp_path, monkeypatch):
    monkeypatch.setattr(acceptance, "ROOT", tmp_path)
    monkeypatch.setattr(acceptance, "missing_live_requirements", lambda: [])
    run = Mock(side_effect=AssertionError("Chưa xác nhận project test"))
    monkeypatch.setattr(acceptance, "run_suite", run)
    assert acceptance.main(["--live"]) == 2
    run.assert_not_called()


@pytest.fixture
def sql_evidence(tmp_path, monkeypatch):
    monkeypatch.setattr(acceptance, "ROOT", tmp_path)
    values = {}
    for key, relative in (("migration_sha256", "supabase/12_gd9a_admin.sql"),
                          ("sql_test_sha256", "supabase/tests/gd9a_admin_test.sql")):
        source = tmp_path / relative
        source.parent.mkdir(parents=True, exist_ok=True)
        source.write_text("select 1;", encoding="utf-8")
        values[key] = hashlib.sha256(source.read_bytes()).hexdigest()
    evidence = {**values, "status": "sql_checks_passed_api_pending", "project_ref": "test-project",
                "checked_at": (datetime.now(timezone.utc) - timedelta(minutes=1)).isoformat(),
                "execution": "Supabase SQL Editor", "migration12_applied": True,
                "migration12_repeat": True, "restored": True, "sql_security_suite": {"passed": True},
                "rollback": {"admin_rpc_removed": True, "session_guard_kept": True, "imports_kept": True},
                "cleanup": {"remaining_profiles": 0, "remaining_foods": 0, "remaining_audits": 0}}
    path = tmp_path / "sql-evidence.json"
    path.write_text(json.dumps(evidence), encoding="utf-8")
    return path, evidence


def test_sql_editor_evidence_requires_same_project_and_unchanged_code(sql_evidence):
    path, _ = sql_evidence
    assert acceptance.validate_sql_evidence(path, "https://test-project.supabase.co")["verified"] is True
    with pytest.raises(ValueError):
        acceptance.validate_sql_evidence(path, "https://production.supabase.co")
    (acceptance.ROOT / "supabase/12_gd9a_admin.sql").write_text("select 2;", encoding="utf-8")
    with pytest.raises(ValueError):
        acceptance.validate_sql_evidence(path, "https://test-project.supabase.co")


@pytest.mark.parametrize("change", ["failed", "stale", "future", "missing_hash", "leftover_fixture"])
def test_invalid_sql_evidence_is_rejected(sql_evidence, change):
    path, evidence = sql_evidence
    if change == "failed":
        evidence["sql_security_suite"]["passed"] = False
    elif change == "stale":
        evidence["checked_at"] = (datetime.now(timezone.utc) - timedelta(hours=73)).isoformat()
    elif change == "future":
        evidence["checked_at"] = (datetime.now(timezone.utc) + timedelta(hours=1)).isoformat()
    elif change == "missing_hash":
        evidence.pop("sql_test_sha256")
    else:
        evidence["cleanup"]["remaining_profiles"] = 1
    path.write_text(json.dumps(evidence), encoding="utf-8")
    with pytest.raises(ValueError):
        acceptance.validate_sql_evidence(path, "https://test-project.supabase.co")


def test_verified_sql_evidence_still_runs_real_api_suite(sql_evidence, monkeypatch):
    path, _ = sql_evidence
    monkeypatch.setattr(acceptance, "missing_live_requirements", lambda _evidence: [])
    monkeypatch.setattr(acceptance, "check_live_clock", lambda: {"passed": True})
    run = Mock(return_value={"passed": True, "tests": 8, "skipped": 0})
    monkeypatch.setattr(acceptance, "run_suite", run)
    assert acceptance.main(["--live", "--test-project", "--sql-evidence", str(path)]) == 0
    assert run.call_count == 2
    assert run.call_args.args == ("live_api", "tests_live/test_gd9a_admin_live.py",
                                  ("-k", "not test_sql_last_admin_and_atomic_audit"))
    report = json.loads((acceptance.ROOT / "docs/eval/gd9a_acceptance.json").read_text(encoding="utf-8"))
    assert report["sql_evidence"]["verified"] is True


def test_invalid_sql_evidence_never_starts_live_tests(sql_evidence, monkeypatch):
    path, evidence = sql_evidence
    evidence["project_ref"] = "production"
    path.write_text(json.dumps(evidence), encoding="utf-8")
    monkeypatch.setattr(acceptance, "missing_live_requirements", lambda _evidence: [])
    run = Mock(side_effect=AssertionError("Không được gọi Supabase khi evidence sai project"))
    monkeypatch.setattr(acceptance, "run_suite", run)
    assert acceptance.main(["--live", "--test-project", "--sql-evidence", str(path)]) == 2
    run.assert_not_called()


def test_test_env_cannot_set_python_or_shell_variables(tmp_path, monkeypatch):
    path = tmp_path / "test.env"
    path.write_text("SUPABASE_URL=https://test.supabase.co\nPYTHONPATH=untrusted\n", encoding="utf-8")
    monkeypatch.delenv("PYTHONPATH", raising=False)
    monkeypatch.setenv("SUPABASE_URL", "old")
    acceptance.load_test_env(path)
    import os
    assert os.environ["SUPABASE_URL"] == "https://test.supabase.co"
    assert "PYTHONPATH" not in os.environ


@pytest.mark.parametrize("dsn,allowed", [
    ("postgresql://postgres:placeholder@db.testref.supabase.co:5432/postgres", True),
    ("postgresql://postgres.testref:placeholder@aws-1-ap-southeast-1.pooler.supabase.com:5432/postgres", True),
    ("postgresql://postgres:placeholder@db.production.supabase.co:5432/postgres", False),
    ("postgresql://postgres.production:placeholder@aws-1-ap-southeast-1.pooler.supabase.com:5432/postgres", False),
    ("postgresql://postgres:placeholder@localhost/postgres", False),
])
def test_sql_dsn_must_belong_to_the_same_test_project(dsn, allowed):
    assert acceptance.sql_dsn_matches_project(dsn, "testref") is allowed


def test_publishable_key_in_secret_field_blocks_live_setup(monkeypatch):
    monkeypatch.setenv("SUPABASE_PUBLISHABLE_KEY", "sb_publishable_fixture_value")
    monkeypatch.setenv("SUPABASE_SECRET_KEY", "sb_publishable_fixture_value")
    missing = acceptance.missing_live_requirements()
    assert "SUPABASE_SECRET_KEY (cần secret/service_role, không dùng publishable key)" in missing


def test_clock_skew_blocks_live_before_creating_fixtures(tmp_path, monkeypatch):
    monkeypatch.setattr(acceptance, "ROOT", tmp_path)
    monkeypatch.setattr(acceptance, "missing_live_requirements", lambda: [])
    monkeypatch.setattr(acceptance, "check_live_clock", lambda: {
        "passed": False, "server_minus_local_seconds": 61})
    run = Mock()
    monkeypatch.setattr(acceptance, "run_suite", run)
    assert acceptance.main(["--live", "--test-project"]) == 2
    run.assert_not_called()
    report = json.loads((tmp_path / "docs/eval/gd9a_acceptance.json").read_text(encoding="utf-8"))
    assert report["status"] == "blocked_configuration"
    assert report["clock"]["passed"] is False
````


## `backend/scripts/check_gd9a_render.py`

````python
"""Kiểm tra bản triển khai GĐ9A; không nhận hoặc in token/khóa bí mật."""
import argparse
import json
from datetime import datetime, timezone
from pathlib import Path

import httpx

REQUIRED = {
    "/admin/login", "/admin/me", "/admin/foods", "/admin/foods/{food_id}",
    "/admin/foods/import/preview", "/admin/foods/import/commit",
    "/admin/users", "/admin/users/{user_id}/lock", "/admin/users/{user_id}/role",
    "/admin/audit-logs", "/admin/stats/overview",
}


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--base-url", default="https://nutrisnap-api-7oc3.onrender.com")
    args = parser.parse_args()
    base = args.base_url.rstrip("/")
    report = {"checked_at": datetime.now(timezone.utc).isoformat(), "base_url": base,
              "gd9a_contract_present": False, "verified": False}
    try:
        with httpx.Client(timeout=90, follow_redirects=False) as client:
            health = client.get(base + "/health")
            report["health_status"] = health.status_code
            schema = client.get(base + "/openapi.json")
            report["openapi_status"] = schema.status_code
            schema.raise_for_status()
            paths = schema.json()["paths"]
            report["admin_routes"] = sorted(p for p in paths if p.startswith("/admin/"))
            report["path_count"] = len(paths)
            report["missing_routes"] = sorted(REQUIRED - paths.keys())
            report["gd9a_contract_present"] = not report["missing_routes"]
            if report["gd9a_contract_present"]:
                # 401 phải đi qua handler audit thật; audit lỗi sẽ trả 503.
                denied = client.get(base + "/admin/me")
                report["missing_token_status"] = denied.status_code
                report["missing_token_code"] = denied.json().get("error", {}).get("code")
                report["verified"] = (health.status_code == 200 and denied.status_code == 401
                                      and report["missing_token_code"] == "MISSING_TOKEN")
    except (httpx.HTTPError, KeyError, ValueError) as error:
        report["error_type"] = type(error).__name__
    target = Path(__file__).resolve().parents[2] / "docs/eval/gd9a_render_contract.json"
    target.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"verified": report["verified"], "report": "docs/eval/gd9a_render_contract.json"}))
    return 0 if report["verified"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
````
