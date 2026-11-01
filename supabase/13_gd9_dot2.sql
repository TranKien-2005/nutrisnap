-- GĐ9 Đợt 2 (A05, A06, A07, A08, A11, A13). Chạy SAU 01–12; chạy lại được. Hoàn tác: 13_gd9_dot2_rollback.sql.
-- Không sửa admin_execute của Đợt 1: mọi thao tác mới đi qua admin_execute_dot2.
begin;

alter table public.ai_feedback add column if not exists in_training boolean not null default false;
alter table public.chat_messages add column if not exists report_reviewed_at timestamptz;

create table if not exists public.admin_prompt_versions (
  id bigint generated always as identity primary key,
  content text not null check (char_length(content) between 1 and 8000),
  created_by uuid,
  created_at timestamptz not null default now()
);
alter table public.admin_prompt_versions enable row level security;
revoke all on public.admin_prompt_versions from anon, authenticated;
grant all on public.admin_prompt_versions to service_role;

-- Rút đồng ý: loại khỏi tập huấn luyện và chặn xem/xuất. Ảnh trong nhật ký (meals.image_path) không đổi.
-- Bật lại đồng ý không tự đưa các phản hồi cũ vào lại.
create or replace function public.feedback_consent_revoked() returns trigger
language plpgsql security definer set search_path='' as $$
begin
  if old.share_images_for_training and not new.share_images_for_training then
    update public.ai_feedback set can_use_for_training=false,in_training=false where user_id=new.id;
  end if;
  return null;
end $$;
drop trigger if exists gd9_feedback_consent on public.profiles;
create trigger gd9_feedback_consent after update of share_images_for_training on public.profiles
  for each row execute function public.feedback_consent_revoked();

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

create or replace function public.admin_log_change(p_actor uuid,p_action text,p_entity text,p_id text,
  p_before jsonb,p_after jsonb,p_request_id text) returns void
language sql security definer set search_path='' as $$
  insert into public.audit_logs(actor_id,action,entity,entity_id,before,after,request_id)
  values(p_actor,left(p_action,120),left(p_entity,120),left(p_id,120),p_before,p_after,left(p_request_id,128));
$$;
revoke all on function public.admin_log_change(uuid,text,text,text,jsonb,jsonb,text) from public,anon,authenticated;
revoke all on function public.feedback_consent_revoked() from public,anon,authenticated;

create or replace function public.admin_execute_dot2(p_actor uuid,p_operation text,p_payload jsonb,p_request_id text)
returns jsonb language plpgsql security definer set search_path='' as $$
declare r text; permission text; result jsonb; sz int; offst int; start_at timestamptz; end_at timestamptz;
  v_food public.foods; v_target public.foods; owner uuid; fb public.ai_feedback; oldv jsonb; newv jsonb; v_key text; grp text;
  allowed_keys text[]:=array['chatbot_enabled','daily_chat_limit','chat_max_chars','chat_history_turns','chat_system_prompt',
    'chat_refuse_topics','menu_daily_limit','ai_daily_budget','daily_scan_limit','min_kcal','crisis_support',
    'food_kcal_warning_ratio','food_kcal_warning_abs'];
begin
  permission:=case
    when p_operation like 'suggestions.%' then 'suggestions.review'
    when p_operation='feedback.export' then 'feedback.export'
    when p_operation like 'feedback.%' then 'feedback.review'
    when p_operation='ai.usage' then 'ai.read'
    when p_operation like 'chat.%' then 'chat.reported'
    when p_operation like 'settings.%' or p_operation like 'prompts.%' then 'settings.write'
    when p_operation='reports.summary' then 'reports.read' end;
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
  start_at:=(p_payload->>'from')::timestamptz; end_at:=(p_payload->>'to')::timestamptz;

  -- ---------- A05: không trả owner_id/created_by, admin duyệt theo nội dung ----------
  if p_operation='suggestions.list' then
    select jsonb_build_object('total',(select count(*) from public.foods
        where owner_id is not null and status='pending' and suggested_at is not null and not is_deleted),
      'items',coalesce(jsonb_agg(x order by x->>'suggested_at'),'[]')) into result from (
      select to_jsonb(f)-array['owner_id','created_by','reviewed_by','image_url']||jsonb_build_object('duplicates',coalesce((
        select jsonb_agg(jsonb_build_object('id',c.id,'code',c.code,'name_vi',c.name_vi))
        from (select id,code,name_vi from public.foods c where c.owner_id is null and not c.is_deleted
              and extensions.similarity(public.normalize_text(c.name_vi),public.normalize_text(f.name_vi))>0.45
              order by extensions.similarity(public.normalize_text(c.name_vi),public.normalize_text(f.name_vi)) desc limit 3) c),'[]')) x
      from public.foods f where f.owner_id is not null and f.status='pending' and f.suggested_at is not null and not f.is_deleted
      order by f.suggested_at limit sz offset offst) s;
    return result;

  elsif p_operation in ('suggestions.approve','suggestions.reject','suggestions.merge') then
    select * into v_food from public.foods where id=(p_payload->>'id')::bigint for update;
    if not found or v_food.owner_id is null or v_food.status<>'pending' or v_food.suggested_at is null then
      raise exception 'not pending' using errcode='P0002'; end if;
    owner:=v_food.owner_id;
    if p_operation='suggestions.approve' then
      update public.foods set owner_id=null,status='approved',reject_reason=null,reviewed_by=p_actor,reviewed_at=now(),
        code=p_payload->>'code',name_vi=p_payload->>'name_vi',name_en=p_payload->>'name_en',category=p_payload->>'category',
        food_kind=p_payload->>'food_kind',kcal_100g=(p_payload->>'kcal_100g')::numeric,protein_100g=(p_payload->>'protein_100g')::numeric,
        carb_100g=(p_payload->>'carb_100g')::numeric,fat_100g=(p_payload->>'fat_100g')::numeric,
        fiber_100g=(p_payload->>'fiber_100g')::numeric,sodium_mg_100g=(p_payload->>'sodium_mg_100g')::numeric,
        default_serving_g=(p_payload->>'default_serving_g')::numeric,serving_label=p_payload->>'serving_label',
        source=p_payload->>'source',source_ref=p_payload->>'source_ref',
        needs_verification=coalesce((p_payload->>'needs_verification')::boolean,false),
        ingredient_tags=array(select jsonb_array_elements_text(coalesce(p_payload->'ingredient_tags','[]'::jsonb)))
      where id=v_food.id;
      insert into public.user_notifications(user_id,title,body) values(owner,'Món đề xuất đã được duyệt',
        'Món "'||(p_payload->>'name_vi')||'" đã được đưa vào danh mục chung.');
    elsif p_operation='suggestions.reject' then
      update public.foods set status='rejected',reject_reason=p_payload->>'reason',reviewed_by=p_actor,reviewed_at=now() where id=v_food.id;
      insert into public.user_notifications(user_id,title,body) values(owner,'Món đề xuất chưa được duyệt',
        'Món "'||v_food.name_vi||'": '||(p_payload->>'reason'));
    else
      select * into v_target from public.foods where id=(p_payload->>'target_id')::bigint and owner_id is null and not is_deleted;
      if not found then raise exception 'target' using errcode='P0002'; end if;
      insert into public.food_aliases(food_id,alias) values(v_target.id,v_food.name_vi) on conflict do nothing;
      -- Món riêng vẫn thuộc người đề xuất để nhật ký cũ không đổi; trạng thái từ chối kèm lý do đã gộp.
      update public.foods set status='rejected',reject_reason='Đã gộp vào món "'||v_target.name_vi||'"',reviewed_by=p_actor,reviewed_at=now() where id=v_food.id;
      insert into public.user_notifications(user_id,title,body) values(owner,'Món đề xuất đã được gộp',
        'Món "'||v_food.name_vi||'" được gộp vào món "'||v_target.name_vi||'" trong danh mục chung.');
    end if;
    return jsonb_build_object('ok',true,'id',v_food.id);

  -- ---------- A06: không trả user_id/meal_id, ảnh chỉ đọc khi còn đồng ý ----------
  elsif p_operation='feedback.list' then
    select jsonb_build_object('total',(select count(*) from public.ai_feedback where status=coalesce(p_payload->>'status',status)),
      'items',coalesce(jsonb_agg(x order by (x->>'id')::bigint desc),'[]')) into result from (
      select jsonb_build_object('id',f.id,'ai_label',f.ai_label,'correct_label',f.correct_label,'status',f.status,
        'in_training',f.in_training,'can_use_for_training',f.can_use_for_training and coalesce(p.share_images_for_training,false),
        'has_image',f.image_path is not null and f.can_use_for_training and coalesce(p.share_images_for_training,false),
        'created_at',f.created_at) x
      from public.ai_feedback f left join public.profiles p on p.id=f.user_id
      where f.status=coalesce(p_payload->>'status',f.status) order by f.id desc limit sz offset offst) s;
    return result;

  elsif p_operation='feedback.review' then
    select * into fb from public.ai_feedback where id=(p_payload->>'id')::bigint for update;
    if not found then raise exception 'feedback' using errcode='P0002'; end if;
    if coalesce((p_payload->>'in_training')::boolean,false) and ((p_payload->>'status')<>'accepted' or not fb.can_use_for_training
       or not exists(select 1 from public.profiles where id=fb.user_id and share_images_for_training)) then
      return jsonb_build_object('error',jsonb_build_object('status',409,'code','CONSENT_REQUIRED','message','Người dùng không đồng ý dùng ảnh để huấn luyện'));
    end if;
    update public.ai_feedback set status=p_payload->>'status',correct_label=coalesce(p_payload->>'correct_label',correct_label),
      in_training=coalesce((p_payload->>'in_training')::boolean,false),reviewed_by=p_actor,reviewed_at=now() where id=fb.id;
    perform public.admin_log_change(p_actor,p_operation,'ai_feedback',fb.id::text,
      jsonb_build_object('status',fb.status,'correct_label',fb.correct_label,'in_training',fb.in_training),
      jsonb_build_object('status',p_payload->>'status','correct_label',coalesce(p_payload->>'correct_label',fb.correct_label),
        'in_training',coalesce((p_payload->>'in_training')::boolean,false)),p_request_id);
    return jsonb_build_object('ok',true,'id',fb.id);

  elsif p_operation='feedback.image' then
    select f.* into fb from public.ai_feedback f join public.profiles p on p.id=f.user_id
      where f.id=(p_payload->>'id')::bigint and f.can_use_for_training and p.share_images_for_training and f.image_path is not null;
    if not found then
      return jsonb_build_object('error',jsonb_build_object('status',403,'code','CONSENT_REQUIRED','message','Không có đồng ý xem ảnh này'));
    end if;
    perform public.admin_record_event(p_actor,p_operation,'ai_feedback',fb.id::text,p_request_id);
    return jsonb_build_object('path',fb.image_path);

  elsif p_operation='feedback.export' then
    perform public.admin_record_event(p_actor,p_operation,'ai_feedback',null,p_request_id);
    select coalesce(jsonb_agg(jsonb_build_object('id',f.id,'label',f.correct_label,'path',f.image_path) order by f.id),'[]') into result
    from (select f.* from public.ai_feedback f join public.profiles p on p.id=f.user_id
          where f.in_training and f.can_use_for_training and p.share_images_for_training
            and f.status='accepted' and f.image_path is not null and f.correct_label is not null
          order by f.id limit 200) f;
    return jsonb_build_object('items',result);

  -- ---------- A07 ----------
  elsif p_operation='ai.usage' then
    with q as (select * from public.ai_requests where created_at>=start_at and created_at<end_at)
    select jsonb_build_object(
      'total',(select count(*) from q),
      'by_kind',(select coalesce(jsonb_agg(k),'[]') from (select jsonb_build_object('kind',kind,'total',count(*),
          'success',count(*) filter(where status='success'),'error',count(*) filter(where status='error'),
          'quota',count(*) filter(where status='quota'),'fallback',count(*) filter(where is_fallback),
          'avg_ms',round(avg(latency_ms)),'p95_ms',round((percentile_cont(0.95) within group(order by latency_ms))::numeric)) k
        from q group by kind order by kind) s),
      'daily',(select coalesce(jsonb_agg(d order by d->>'day'),'[]') from (select jsonb_build_object(
          'day',(created_at at time zone 'Asia/Ho_Chi_Minh')::date,'total',count(*),
          'failed',count(*) filter(where status<>'success')) d from q group by (created_at at time zone 'Asia/Ho_Chi_Minh')::date) s),
      'errors',(select coalesce(jsonb_agg(e),'[]') from (select jsonb_build_object('code',left(coalesce(error,status),60),'count',count(*)) e
        from q where status<>'success' group by left(coalesce(error,status),60) order by count(*) desc limit 10) s),
      -- Tỷ lệ chỉnh sửa: món AI gợi ý mà người dùng đổi tên / tổng món có ai_label, theo bữa trong khoảng ngày.
      'edit',(select jsonb_build_object('items',count(*),'edited',count(*) filter(
          where public.normalize_text(i.ai_label)<>public.normalize_text(i.name_snapshot)))
        from public.meal_items i join public.meals m on m.id=i.meal_id
        where i.ai_label is not null and m.eaten_at>=start_at and m.eaten_at<end_at)) into result;
    return result;

  -- ---------- A08: chỉ tin đã bị báo cáo, không kèm user_id ----------
  elsif p_operation='chat.reported' then
    perform public.admin_record_event(p_actor,p_operation,'chat_messages',null,p_request_id);
    select jsonb_build_object('total',(select count(*) from public.chat_messages where is_reported
        and (coalesce((p_payload->>'include_reviewed')::boolean,false) or report_reviewed_at is null)),
      'items',coalesce(jsonb_agg(x order by (x->>'id')::bigint desc),'[]')) into result from (
      select jsonb_build_object('id',id,'role',role,'content',content,'report_reason',report_reason,'flags',flags,
        'created_at',created_at,'report_reviewed_at',report_reviewed_at) x
      from public.chat_messages where is_reported
        and (coalesce((p_payload->>'include_reviewed')::boolean,false) or report_reviewed_at is null)
      order by id desc limit sz offset offst) s;
    return result;

  elsif p_operation='chat.review' then
    update public.chat_messages set report_reviewed_at=now() where id=(p_payload->>'id')::bigint and is_reported;
    if not found then raise exception 'chat' using errcode='P0002'; end if;
    perform public.admin_record_event(p_actor,p_operation,'chat_messages',p_payload->>'id',p_request_id);
    return jsonb_build_object('ok',true);

  -- ---------- A08, A13: backend kiểm kiểu/khoảng trước khi gọi; SQL giữ allowlist khóa ----------
  elsif p_operation='settings.list' then
    select coalesce(jsonb_object_agg(key,value),'{}') into result from public.app_settings where key=any(allowed_keys);
    return jsonb_build_object('values',result);

  elsif p_operation='settings.save' then
    v_key:=p_payload->>'key'; newv:=p_payload->'value';
    if not v_key=any(allowed_keys) or newv is null then raise exception 'setting' using errcode='22023'; end if;
    perform pg_advisory_xact_lock(901213);
    select value into oldv from public.app_settings where key=v_key;
    insert into public.app_settings(key,value) values(v_key,newv) on conflict(key) do update set value=excluded.value;
    if v_key='chat_system_prompt' then
      insert into public.admin_prompt_versions(content,created_by) values(newv#>>'{}',p_actor);
    end if;
    perform public.admin_log_change(p_actor,p_operation,'app_settings',v_key,oldv,newv,p_request_id);
    return jsonb_build_object('ok',true,'key',v_key);

  elsif p_operation='prompts.list' then
    select coalesce(jsonb_agg(x order by (x->>'id')::bigint desc),'[]') into result from (
      select jsonb_build_object('id',id,'content',content,'created_at',created_at) x
      from public.admin_prompt_versions order by id desc limit 20) s;
    return jsonb_build_object('items',result);

  elsif p_operation='prompts.restore' then
    perform pg_advisory_xact_lock(901213);
    select to_jsonb(content) into newv from public.admin_prompt_versions where id=(p_payload->>'id')::bigint;
    if newv is null then raise exception 'prompt' using errcode='P0002'; end if;
    select value into oldv from public.app_settings where key='chat_system_prompt';
    insert into public.app_settings(key,value) values('chat_system_prompt',newv) on conflict(key) do update set value=excluded.value;
    insert into public.admin_prompt_versions(content,created_by) values(newv#>>'{}',p_actor);
    perform public.admin_log_change(p_actor,p_operation,'app_settings','chat_system_prompt',oldv,newv,p_request_id);
    return jsonb_build_object('ok',true);

  -- ---------- A11: chỉ số tổng hợp, không có định danh; món riêng không vào top ----------
  elsif p_operation='reports.summary' then
    grp:=case when p_payload->>'group'='month' then 'month' else 'week' end;
    perform public.admin_record_event(p_actor,p_operation,'reports',grp,p_request_id);
    select jsonb_build_object('group',grp,
      'periods',(select coalesce(jsonb_agg(jsonb_build_object('period',per,'new_users',nu,'scans',sc,'successful_scans',ok) order by per),'[]') from (
        select coalesce(a.per,b.per) per,coalesce(a.nu,0) nu,coalesce(b.sc,0) sc,coalesce(b.ok,0) ok from
        (select date_trunc(grp,created_at at time zone 'Asia/Ho_Chi_Minh')::date per,count(*) nu from public.profiles
           where created_at>=start_at and created_at<end_at group by 1) a
        full join
        (select date_trunc(grp,created_at at time zone 'Asia/Ho_Chi_Minh')::date per,count(*) sc,count(*) filter(where status='success') ok
           from public.ai_requests where kind='recognize' and created_at>=start_at and created_at<end_at group by 1) b using(per)) s),
      'top_foods',(select coalesce(jsonb_agg(jsonb_build_object('name',n,'count',c) order by c desc,n),'[]') from (
        select f.name_vi n,count(*) c from public.meal_items i join public.meals m on m.id=i.meal_id
        join public.foods f on f.id=i.food_id and f.owner_id is null
        where m.eaten_at>=start_at and m.eaten_at<end_at group by f.name_vi order by count(*) desc,f.name_vi limit 20) s),
      'ai_quality',(select jsonb_build_object('items',count(*),'edited',count(*) filter(
          where public.normalize_text(i.ai_label)<>public.normalize_text(i.name_snapshot)))
        from public.meal_items i join public.meals m on m.id=i.meal_id
        where i.ai_label is not null and m.eaten_at>=start_at and m.eaten_at<end_at)) into result;
    return result;
  end if;
  raise exception 'operation' using errcode='22023';
end $$;
revoke all on function public.admin_execute_dot2(uuid,text,jsonb,text) from public,anon,authenticated;
grant execute on function public.admin_execute_dot2(uuid,text,jsonb,text) to service_role;
commit;
