-- Cộng đồng (U23–U30, A15–A23): bài viết, bình luận, kiểm tra AI trước khi công khai, báo cáo, khiếu nại, hạn chế.
-- Chạy SAU 01–14; chạy lại được. Hoàn tác: 15_community_rollback.sql.
-- Mọi bảng chỉ mở cho service_role. Người dùng đi qua community_user() (dùng auth.uid()), admin qua
-- admin_execute_community() (kiểm quyền lại trong SQL), bộ kiểm tra AI qua community_claim_jobs/community_apply.
begin;

-- ---------- Bảng ----------
create table if not exists public.community_topics (
  id int generated always as identity primary key,
  name text not null unique check (char_length(name) between 2 and 40),
  sort_order int not null default 0,
  is_active boolean not null default true,
  created_at timestamptz not null default now()
);
insert into public.community_topics(name, sort_order) values
  ('Bữa ăn hằng ngày',1),('Công thức',2),('Kinh nghiệm',3),('Hỏi đáp',4),('Thành quả',5)
on conflict (name) do nothing;

insert into public.app_settings(key, value) values ('community_rules', jsonb_build_object('version',1,'text',
'1. Chia sẻ bữa ăn, công thức, kinh nghiệm và hành trình dinh dưỡng một cách tôn trọng.
2. Không đăng nội dung tình dục, bạo lực, thù ghét, bắt nạt hoặc chê bai ngoại hình.
3. Không cổ súy tự hại, nhịn ăn cực đoan hay các cách giảm cân nguy hiểm.
4. Không quảng cáo tràn lan, lừa đảo hoặc gửi đường dẫn đáng ngờ.
5. Không công khai số điện thoại, địa chỉ hay thông tin riêng của người khác.
Bài viết, bình luận và ảnh được hệ thống AI kiểm tra tự động trước khi hiển thị; chỉ nội dung bạn đăng được gửi đi kiểm tra, không kèm tên hay email.
Vi phạm có thể bị ẩn nội dung, cảnh cáo hoặc hạn chế đăng bài, bình luận. Bạn có quyền khiếu nại mọi quyết định.'))
on conflict (key) do nothing;

create table if not exists public.community_members (
  user_id uuid primary key references public.profiles(id) on delete cascade,
  rules_version int not null,
  accepted_at timestamptz not null default now()
);

create table if not exists public.community_posts (
  id bigint generated always as identity primary key,
  author_id uuid not null references public.profiles(id) on delete cascade,
  topic_id int references public.community_topics(id) on delete set null,
  content text not null default '' check (char_length(content) <= 2000),
  images text[] not null default '{}' check (cardinality(images) <= 4),
  meal jsonb,
  status text not null default 'pending' check (status in ('pending','published','review','blocked','hidden','deleted')),
  status_reason text check (char_length(status_reason) <= 500),
  pending_version_id bigint,
  like_count int not null default 0,
  comment_count int not null default 0,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  published_at timestamptz,
  deleted_at timestamptz,
  constraint community_posts_not_empty check (status = 'deleted' or content <> '' or cardinality(images) > 0)
);
create index if not exists community_posts_feed on public.community_posts(published_at desc, id desc) where status = 'published';
create index if not exists community_posts_author on public.community_posts(author_id, created_at desc);
create index if not exists community_posts_status on public.community_posts(status, created_at desc);

-- Mỗi lần gửi (đăng mới hoặc sửa) là một phiên bản; bộ kiểm tra xét phiên bản chứ không xét bài.
create table if not exists public.community_post_versions (
  id bigint generated always as identity primary key,
  post_id bigint not null references public.community_posts(id) on delete cascade,
  content text not null default '' check (char_length(content) <= 2000),
  topic_id int references public.community_topics(id) on delete set null,
  images text[] not null default '{}' check (cardinality(images) <= 4),
  meal jsonb,
  status text not null default 'pending' check (status in ('pending','approved','review','blocked','superseded')),
  reason text check (char_length(reason) <= 500),
  created_at timestamptz not null default now(),
  decided_at timestamptz
);
create index if not exists community_versions_post on public.community_post_versions(post_id, id desc);
create index if not exists community_versions_review on public.community_post_versions(status) where status = 'review';

create table if not exists public.community_comments (
  id bigint generated always as identity primary key,
  post_id bigint not null references public.community_posts(id) on delete cascade,
  author_id uuid not null references public.profiles(id) on delete cascade,
  content text not null check (char_length(content) between 1 and 500),
  status text not null default 'pending' check (status in ('pending','published','review','blocked','hidden','deleted')),
  status_reason text check (char_length(status_reason) <= 500),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
create index if not exists community_comments_post on public.community_comments(post_id, created_at, id);
create index if not exists community_comments_status on public.community_comments(status, created_at desc);
create index if not exists community_comments_author on public.community_comments(author_id, created_at desc);

create table if not exists public.community_likes (
  post_id bigint not null references public.community_posts(id) on delete cascade,
  user_id uuid not null references public.profiles(id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (post_id, user_id)
);
create table if not exists public.community_saves (
  post_id bigint not null references public.community_posts(id) on delete cascade,
  user_id uuid not null references public.profiles(id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (user_id, post_id)
);
create table if not exists public.community_blocks (
  blocker_id uuid not null references public.profiles(id) on delete cascade,
  blocked_id uuid not null references public.profiles(id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (blocker_id, blocked_id),
  check (blocker_id <> blocked_id)
);
create index if not exists community_blocks_blocked on public.community_blocks(blocked_id);

create table if not exists public.community_reports (
  id bigint generated always as identity primary key,
  reporter_id uuid references public.profiles(id) on delete set null,
  target_type text not null check (target_type in ('post','comment','user')),
  target_id text not null,
  target_user_id uuid references public.profiles(id) on delete set null,
  reason text not null check (reason in ('spam','sexual','violence','hate','self_harm','privacy','misinformation','other')),
  detail text check (char_length(detail) <= 500),
  evidence jsonb,
  status text not null default 'open' check (status in ('open','dismissed','actioned')),
  decided_by uuid references public.profiles(id) on delete set null,
  decided_at timestamptz,
  note text check (char_length(note) <= 500),
  created_at timestamptz not null default now()
);
create unique index if not exists community_reports_once on public.community_reports(reporter_id, target_type, target_id);
create index if not exists community_reports_open on public.community_reports(status, created_at desc);

create table if not exists public.community_restrictions (
  id bigint generated always as identity primary key,
  user_id uuid not null references public.profiles(id) on delete cascade,
  kind text not null check (kind in ('warning','no_post','no_comment')),
  reason text not null check (char_length(reason) between 3 and 500),
  ends_at timestamptz,
  created_by uuid references public.profiles(id) on delete set null,
  created_at timestamptz not null default now(),
  revoked_at timestamptz,
  revoked_by uuid references public.profiles(id) on delete set null
);
create index if not exists community_restrictions_user on public.community_restrictions(user_id, created_at desc);

create table if not exists public.community_appeals (
  id bigint generated always as identity primary key,
  user_id uuid not null references public.profiles(id) on delete cascade,
  target_type text not null check (target_type in ('post','comment','restriction')),
  target_id bigint not null,
  reason text not null check (char_length(reason) between 10 and 1000),
  status text not null default 'open' check (status in ('open','upheld','reversed')),
  original_actor uuid references public.profiles(id) on delete set null,
  decided_by uuid references public.profiles(id) on delete set null,
  decided_at timestamptz,
  note text check (char_length(note) <= 500),
  created_at timestamptz not null default now()
);
create unique index if not exists community_appeals_one_open on public.community_appeals(target_type, target_id) where status = 'open';

-- Hàng đợi kiểm tra AI lưu bền vững: backend khởi động lại vẫn tiếp tục được.
create table if not exists public.community_moderation_jobs (
  id bigint generated always as identity primary key,
  target_type text not null check (target_type in ('post_version','comment')),
  target_id bigint not null,
  status text not null default 'queued' check (status in ('queued','running','done','failed')),
  attempts int not null default 0,
  run_after timestamptz not null default now(),
  locked_until timestamptz,
  last_error text,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  unique (target_type, target_id)
);
create index if not exists community_jobs_due on public.community_moderation_jobs(run_after) where status in ('queued','running');

create table if not exists public.community_moderation_results (
  id bigint generated always as identity primary key,
  target_type text not null check (target_type in ('post','comment')),
  target_id bigint not null,
  version_id bigint,
  decision text not null check (decision in ('allow','block','review','error')),
  category text,
  severity int,
  confidence numeric(3,2),
  reason text,
  policy_version text,
  model text,
  latency_ms int,
  created_at timestamptz not null default now()
);
create index if not exists community_results_target on public.community_moderation_results(target_type, target_id, id desc);
create index if not exists community_results_time on public.community_moderation_results(created_at desc);

-- Lịch sử quyết định của admin (bổ sung cho audit_logs): dùng cho khiếu nại và đo quyết định AI bị sửa lại.
create table if not exists public.community_actions (
  id bigint generated always as identity primary key,
  actor_id uuid references public.profiles(id) on delete set null,
  target_type text not null,
  target_id text not null,
  action text not null,
  reason text,
  prev_status text,
  new_status text,
  ai_decision text,
  created_at timestamptz not null default now()
);
create index if not exists community_actions_target on public.community_actions(target_type, target_id, id desc);
create index if not exists community_actions_time on public.community_actions(created_at desc);

do $$ declare t text; begin
  foreach t in array array['community_topics','community_members','community_posts','community_post_versions',
    'community_comments','community_likes','community_saves','community_blocks','community_reports',
    'community_restrictions','community_appeals','community_moderation_jobs','community_moderation_results',
    'community_actions'] loop
    execute format('alter table public.%I enable row level security', t);
    execute format('revoke all on public.%I from anon, authenticated', t);
    execute format('grant all on public.%I to service_role', t);
  end loop;
end $$;

-- Ảnh cộng đồng: bucket riêng, private, không có policy cho authenticated -> chỉ backend đọc/ghi, app xem qua signed URL.
insert into storage.buckets(id, name, public, file_size_limit, allowed_mime_types)
values ('community-images','community-images',false,5242880,array['image/jpeg'])
on conflict (id) do nothing;

-- ---------- Bộ đếm ----------
create or replace function public.community_like_count() returns trigger
language plpgsql security definer set search_path='' as $$
begin
  update public.community_posts set like_count = (select count(*) from public.community_likes l where l.post_id = coalesce(new.post_id, old.post_id))
  where id = coalesce(new.post_id, old.post_id);
  return null;
end $$;
drop trigger if exists community_likes_count on public.community_likes;
create trigger community_likes_count after insert or delete on public.community_likes
  for each row execute function public.community_like_count();

create or replace function public.community_comment_count() returns trigger
language plpgsql security definer set search_path='' as $$
begin
  update public.community_posts set comment_count = (select count(*) from public.community_comments c
    where c.post_id = coalesce(new.post_id, old.post_id) and c.status = 'published')
  where id = coalesce(new.post_id, old.post_id);
  return null;
end $$;
drop trigger if exists community_comments_count on public.community_comments;
create trigger community_comments_count after insert or delete or update of status on public.community_comments
  for each row execute function public.community_comment_count();

-- ---------- Hàm nội bộ ----------
create or replace function public.community_err(p_status int, p_code text, p_message text) returns jsonb
language sql immutable set search_path='' as $$
  select jsonb_build_object('error', jsonb_build_object('status', p_status, 'code', p_code, 'message', p_message));
$$;

create or replace function public.community_restricted(p_user uuid, p_kind text) returns boolean
language sql stable security definer set search_path='' as $$
  select exists (select 1 from public.community_restrictions r where r.user_id = p_user and r.kind = p_kind
    and r.revoked_at is null and (r.ends_at is null or r.ends_at > now()));
$$;

create or replace function public.community_blocked(p_a uuid, p_b uuid) returns boolean
language sql stable security definer set search_path='' as $$
  select exists (select 1 from public.community_blocks b
    where (b.blocker_id = p_a and b.blocked_id = p_b) or (b.blocker_id = p_b and b.blocked_id = p_a));
$$;

create or replace function public.community_notify(p_user uuid, p_title text, p_body text) returns void
language sql security definer set search_path='' as $$
  insert into public.user_notifications(user_id, title, body) select p_user, left(p_title, 200), left(p_body, 500)
  where p_user is not null;
$$;

create or replace function public.community_snippet(p_text text) returns text
language sql immutable set search_path='' as $$
  select case when char_length(coalesce(p_text,'')) > 60 then left(p_text, 57) || '...' else coalesce(nullif(p_text,''), '(bài có ảnh)') end;
$$;

create or replace function public.community_card(p_post public.community_posts, p_viewer uuid) returns jsonb
language sql stable security definer set search_path='' as $$
  select jsonb_build_object('id', p_post.id, 'author_id', p_post.author_id,
    'author_name', coalesce(nullif(pr.display_name,''), 'Thành viên NutriSnap'), 'author_avatar', pr.avatar_path,
    'topic_id', p_post.topic_id, 'topic', t.name, 'content', p_post.content, 'images', to_jsonb(p_post.images),
    'meal', p_post.meal, 'like_count', p_post.like_count, 'comment_count', p_post.comment_count,
    'published_at', p_post.published_at, 'created_at', p_post.created_at, 'updated_at', p_post.updated_at,
    'liked', exists (select 1 from public.community_likes l where l.post_id = p_post.id and l.user_id = p_viewer),
    'saved', exists (select 1 from public.community_saves s where s.post_id = p_post.id and s.user_id = p_viewer),
    'mine', p_post.author_id = p_viewer)
  from public.profiles pr left join public.community_topics t on t.id = p_post.topic_id
  where pr.id = p_post.author_id;
$$;

-- Ảnh không còn được bài hoặc phiên bản nào (còn hiệu lực) dùng thì backend xóa khỏi storage.
create or replace function public.community_orphans(p_post bigint, p_candidates text[]) returns text[]
language sql stable security definer set search_path='' as $$
  select coalesce(array_agg(distinct c), '{}') from unnest(p_candidates) c
  where not exists (select 1 from public.community_posts p where p.id = p_post and p.status <> 'deleted' and c = any(p.images))
    and not exists (select 1 from public.community_post_versions v where v.post_id = p_post
                    and v.status in ('pending','review') and c = any(v.images))
    and not exists (select 1 from public.community_reports r where r.status = 'open' and r.evidence->'images' ? c);
$$;

-- Áp kết luận cho một phiên bản bài. Dùng chung cho AI và admin. Trả về ảnh mồ côi.
create or replace function public.community_resolve_version(p_version bigint, p_decision text, p_reason text, p_by_admin boolean)
returns text[] language plpgsql security definer set search_path='' as $$
declare v public.community_post_versions; p public.community_posts; was_public boolean; orphans text[] := '{}';
begin
  select * into v from public.community_post_versions where id = p_version for update;
  if not found or v.status not in ('pending','review') then return '{}'; end if;
  select * into p from public.community_posts where id = v.post_id for update;
  if p.status in ('deleted','hidden') then
    update public.community_post_versions set status = 'superseded', decided_at = now() where id = v.id;
    return '{}';
  end if;
  was_public := p.status = 'published';
  if p_decision = 'allow' then
    orphans := p.images;
    update public.community_posts set content = v.content, topic_id = v.topic_id, images = v.images, meal = v.meal,
      status = 'published', status_reason = null, pending_version_id = null, updated_at = now(),
      published_at = coalesce(published_at, now()) where id = p.id;
    update public.community_post_versions set status = 'approved', reason = null, decided_at = now() where id = v.id;
    if p_by_admin then
      perform public.community_notify(p.author_id, 'Bài viết đã được đăng',
        'Admin đã xem xét và cho đăng bài "' || public.community_snippet(v.content) || '".');
    end if;
    return public.community_orphans(p.id, orphans);
  elsif p_decision = 'block' then
    update public.community_post_versions set status = 'blocked', reason = p_reason, decided_at = now() where id = v.id;
    if was_public then
      update public.community_posts set pending_version_id = null where id = p.id;
      orphans := v.images;
      perform public.community_notify(p.author_id, 'Bản sửa bài viết không được đăng',
        'Bài "' || public.community_snippet(p.content) || '" vẫn giữ nội dung cũ. Lý do: ' || p_reason);
    else
      update public.community_posts set status = 'blocked', status_reason = p_reason, pending_version_id = null,
        updated_at = now() where id = p.id;
      perform public.community_notify(p.author_id, 'Bài viết không được đăng',
        'Bài "' || public.community_snippet(v.content) || '" bị chặn. Lý do: ' || p_reason
        || '. Bạn có thể sửa bài hoặc khiếu nại trong mục Bài của tôi.');
    end if;
    return public.community_orphans(p.id, orphans);
  else
    update public.community_post_versions set status = 'review', reason = p_reason where id = v.id;
    if not was_public then
      update public.community_posts set status = 'review', status_reason = p_reason, updated_at = now() where id = p.id;
    end if;
    perform public.community_notify(p.author_id, 'Bài viết đang chờ admin xem xét',
      'Hệ thống chưa kết luận chắc chắn về bài "' || public.community_snippet(v.content) || '". Admin sẽ xử lý sớm.');
    return '{}';
  end if;
end $$;

create or replace function public.community_resolve_comment(p_comment bigint, p_decision text, p_reason text, p_by_admin boolean)
returns void language plpgsql security definer set search_path='' as $$
declare c public.community_comments; p public.community_posts;
begin
  select * into c from public.community_comments where id = p_comment for update;
  if not found or c.status not in ('pending','review') then return; end if;
  if p_decision = 'allow' then
    update public.community_comments set status = 'published', status_reason = null, updated_at = now() where id = c.id;
    select * into p from public.community_posts where id = c.post_id;
    if p.author_id <> c.author_id and not public.community_blocked(p.author_id, c.author_id) then
      perform public.community_notify(p.author_id, 'Bình luận mới',
        coalesce((select nullif(display_name,'') from public.profiles where id = c.author_id), 'Một thành viên')
        || ' đã bình luận bài "' || public.community_snippet(p.content) || '": ' || public.community_snippet(c.content));
    end if;
    if p_by_admin then
      perform public.community_notify(c.author_id, 'Bình luận đã được hiển thị', 'Admin đã xem xét và cho hiển thị bình luận của bạn.');
    end if;
  elsif p_decision = 'block' then
    update public.community_comments set status = 'blocked', status_reason = p_reason, updated_at = now() where id = c.id;
    perform public.community_notify(c.author_id, 'Bình luận không được hiển thị',
      'Bình luận "' || public.community_snippet(c.content) || '" bị chặn. Lý do: ' || p_reason || '. Bạn có thể sửa hoặc khiếu nại.');
  else
    update public.community_comments set status = 'review', status_reason = p_reason, updated_at = now() where id = c.id;
  end if;
end $$;

-- ---------- Hàng đợi kiểm tra AI (service_role) ----------
create or replace function public.community_claim_jobs(p_limit int) returns setof public.community_moderation_jobs
language sql security definer set search_path='' as $$
  update public.community_moderation_jobs j set status = 'running', attempts = j.attempts + 1,
    locked_until = now() + interval '2 minutes', updated_at = now()
  where j.id in (select id from public.community_moderation_jobs
    where (status = 'queued' and run_after <= now()) or (status = 'running' and locked_until < now())
    order by id for update skip locked limit greatest(1, least(p_limit, 20)))
  returning j.*;
$$;

-- Nội dung cần kiểm tra của một việc (chỉ chữ và đường dẫn ảnh; không kèm tên, email hay user_id).
create or replace function public.community_job_input(p_job bigint) returns jsonb
language sql stable security definer set search_path='' as $$
  select case j.target_type
    when 'post_version' then (select jsonb_build_object('type','post','content', v.content, 'images', to_jsonb(v.images),
       'topic', (select name from public.community_topics where id = v.topic_id),
       'meal', v.meal, 'active', v.status = 'pending') from public.community_post_versions v where v.id = j.target_id)
    else (select jsonb_build_object('type','comment','content', c.content, 'images', '[]'::jsonb,
       'post', left(p.content, 300), 'active', c.status = 'pending')
       from public.community_comments c join public.community_posts p on p.id = c.post_id where c.id = j.target_id) end
  from public.community_moderation_jobs j where j.id = p_job;
$$;

create or replace function public.community_apply(p_job bigint, p_result jsonb) returns jsonb
language plpgsql security definer set search_path='' as $$
declare j public.community_moderation_jobs; v_decision text := p_result->>'decision'; v_reason text;
  v_post bigint; orphans text[] := '{}'; v_author uuid;
begin
  select * into j from public.community_moderation_jobs where id = p_job for update;
  if not found or j.status in ('done','failed') then return jsonb_build_object('skipped', true); end if;
  if v_decision not in ('allow','block','review') then raise exception 'decision' using errcode = '22023'; end if;
  v_reason := left(coalesce(nullif(p_result->>'reason',''), 'Nội dung chưa phù hợp với nội quy cộng đồng'), 500);
  -- Nội dung đã bị sửa/xóa trong lúc kiểm tra: kết quả cũ không còn giá trị.
  if (j.target_type = 'post_version' and not exists (select 1 from public.community_post_versions where id = j.target_id and status = 'pending'))
     or (j.target_type = 'comment' and not exists (select 1 from public.community_comments where id = j.target_id and status = 'pending')) then
    update public.community_moderation_jobs set status = 'done', locked_until = null, updated_at = now() where id = j.id;
    return jsonb_build_object('skipped', true);
  end if;
  if j.target_type = 'post_version' then
    select post_id into v_post from public.community_post_versions where id = j.target_id;
    select author_id into v_author from public.community_posts where id = v_post;
    insert into public.community_moderation_results(target_type, target_id, version_id, decision, category, severity,
      confidence, reason, policy_version, model, latency_ms)
    values ('post', v_post, j.target_id, v_decision, p_result->>'category', (p_result->>'severity')::int,
      (p_result->>'confidence')::numeric, v_reason, p_result->>'policy_version', p_result->>'model', (p_result->>'latency_ms')::int);
    orphans := public.community_resolve_version(j.target_id, v_decision, v_reason, false);
  else
    select author_id into v_author from public.community_comments where id = j.target_id;
    insert into public.community_moderation_results(target_type, target_id, decision, category, severity, confidence,
      reason, policy_version, model, latency_ms)
    values ('comment', j.target_id, v_decision, p_result->>'category', (p_result->>'severity')::int,
      (p_result->>'confidence')::numeric, v_reason, p_result->>'policy_version', p_result->>'model', (p_result->>'latency_ms')::int);
    perform public.community_resolve_comment(j.target_id, v_decision, v_reason, false);
  end if;
  -- Nội dung có dấu hiệu tự hại: gửi kèm thông tin hỗ trợ, dù bài được đăng hay không.
  if coalesce((p_result->>'crisis')::boolean, false) and v_author is not null then
    perform public.community_notify(v_author, 'Bạn không đơn độc',
      coalesce(p_result->>'crisis_text', 'Nếu bạn đang gặp khó khăn, hãy liên hệ người thân hoặc gọi 115 khi khẩn cấp.'));
  end if;
  update public.community_moderation_jobs set status = 'done', locked_until = null, last_error = null, updated_at = now()
  where id = j.id;
  return jsonb_build_object('orphans', to_jsonb(orphans));
end $$;

-- AI lỗi hoặc hết thời gian: thử lại với thời gian chờ tăng dần; quá 5 lần thì chuyển admin, không kết luận vi phạm.
create or replace function public.community_job_failed(p_job bigint, p_error text) returns jsonb
language plpgsql security definer set search_path='' as $$
declare j public.community_moderation_jobs; v_post bigint;
begin
  select * into j from public.community_moderation_jobs where id = p_job for update;
  if not found or j.status in ('done','failed') then return jsonb_build_object('skipped', true); end if;
  if j.attempts >= 5 then
    update public.community_moderation_jobs set status = 'failed', last_error = left(p_error, 300), locked_until = null,
      updated_at = now() where id = j.id;
    if j.target_type = 'post_version' then
      select post_id into v_post from public.community_post_versions where id = j.target_id;
      insert into public.community_moderation_results(target_type, target_id, version_id, decision, reason)
      values ('post', v_post, j.target_id, 'error', left(p_error, 300));
      perform public.community_resolve_version(j.target_id, 'review', 'Hệ thống kiểm tra tự động tạm lỗi; admin sẽ xem xét', false);
    else
      insert into public.community_moderation_results(target_type, target_id, decision, reason)
      values ('comment', j.target_id, 'error', left(p_error, 300));
      perform public.community_resolve_comment(j.target_id, 'review', 'Hệ thống kiểm tra tự động tạm lỗi; admin sẽ xem xét', false);
    end if;
    return jsonb_build_object('failed', true);
  end if;
  update public.community_moderation_jobs set status = 'queued', last_error = left(p_error, 300), locked_until = null,
    run_after = now() + make_interval(mins => power(2, j.attempts)::int), updated_at = now() where id = j.id;
  return jsonb_build_object('retry', true);
end $$;

-- Bài đã xóa quá 30 ngày (không còn báo cáo mở): xóa nội dung, trả ảnh để backend xóa khỏi storage.
create or replace function public.community_purge() returns jsonb
language plpgsql security definer set search_path='' as $$
declare paths text[];
begin
  with gone as (
    select p.id from public.community_posts p where p.status = 'deleted' and p.deleted_at < now() - interval '30 days'
      and (p.content <> '' or cardinality(p.images) > 0)
      and not exists (select 1 from public.community_reports r where r.status = 'open' and r.target_type = 'post' and r.target_id = p.id::text)
    limit 100),
  imgs as (
    select unnest(p.images) i from public.community_posts p join gone g on g.id = p.id
    union select unnest(v.images) from public.community_post_versions v join gone g on g.id = v.post_id),
  wipe_p as (update public.community_posts p set content = '', images = '{}', meal = null from gone g where g.id = p.id returning p.id),
  wipe_v as (update public.community_post_versions v set content = '', images = '{}', meal = null from gone g where g.id = v.post_id returning v.id)
  select coalesce(array_agg(i), '{}') into paths from imgs;
  return jsonb_build_object('images', to_jsonb(paths));
end $$;

-- ---------- Người dùng (gọi bằng token của chính họ) ----------
create or replace function public.community_user(p_op text, p_payload jsonb) returns jsonb
language plpgsql security definer set search_path='' as $$
declare uid uuid := auth.uid(); result jsonb; v_post public.community_posts; v_comment public.community_comments;
  v_id bigint; v_ver bigint; v_lim int; v_topic int; v_content text; v_images text[]; orphans text[] := '{}';
  v_rules jsonb; v_target_user uuid; v_evidence jsonb; v_old bigint; img text; v_actor uuid; v_restr public.community_restrictions;
begin
  if uid is null or not public.is_active_user() then
    return public.community_err(401, 'UNAUTHORIZED', 'Cần đăng nhập');
  end if;
  v_lim := least(greatest(coalesce((p_payload->>'limit')::int, 20), 1), 50);
  v_id := nullif(p_payload->>'id', '')::bigint;
  select value into v_rules from public.app_settings where key = 'community_rules';

  if p_op = 'status' then
    return jsonb_build_object(
      'rules', v_rules,
      'accepted', exists (select 1 from public.community_members m where m.user_id = uid
                          and m.rules_version >= coalesce((v_rules->>'version')::int, 1)),
      'topics', (select coalesce(jsonb_agg(jsonb_build_object('id', id, 'name', name) order by sort_order, id), '[]')
                 from public.community_topics where is_active),
      'restrictions', (select coalesce(jsonb_agg(jsonb_build_object('id', r.id, 'kind', r.kind, 'reason', r.reason,
          'ends_at', r.ends_at, 'created_at', r.created_at,
          'appeal', (select a.status from public.community_appeals a where a.target_type = 'restriction' and a.target_id = r.id
                     order by a.id desc limit 1)) order by r.created_at desc), '[]')
        from public.community_restrictions r where r.user_id = uid and r.revoked_at is null
          and (r.ends_at is null or r.ends_at > now()) and (r.kind <> 'warning' or r.created_at > now() - interval '30 days')));
  end if;

  if p_op = 'accept_rules' then
    insert into public.community_members(user_id, rules_version) values (uid, coalesce((v_rules->>'version')::int, 1))
    on conflict (user_id) do update set rules_version = excluded.rules_version, accepted_at = now();
    return jsonb_build_object('ok', true);
  end if;

  if not exists (select 1 from public.community_members m where m.user_id = uid
                 and m.rules_version >= coalesce((v_rules->>'version')::int, 1)) then
    return public.community_err(403, 'RULES_NOT_ACCEPTED', 'Bạn cần đọc và đồng ý nội quy cộng đồng');
  end if;

  -- Bảng tin, bài của một tác giả hoặc bài đã lưu; phân trang theo (published_at, id).
  if p_op = 'feed' then
    v_target_user := nullif(p_payload->>'author_id', '')::uuid;
    if v_target_user is not null and public.community_blocked(uid, v_target_user) then
      return public.community_err(404, 'NOT_FOUND', 'Không xem được trang của thành viên này');
    end if;
    select coalesce(jsonb_agg(public.community_card(x.p, uid) order by (x.p).published_at desc, (x.p).id desc), '[]') into result
    from (select p from public.community_posts p join public.profiles pr on pr.id = p.author_id and not pr.is_locked
      where p.status = 'published'
        and (p_payload->>'topic_id' is null or p.topic_id = (p_payload->>'topic_id')::int)
        and (v_target_user is null or p.author_id = v_target_user)
        and (not coalesce((p_payload->>'saved')::boolean, false)
             or exists (select 1 from public.community_saves s where s.post_id = p.id and s.user_id = uid))
        and not public.community_blocked(uid, p.author_id)
        and (p_payload->>'before_at' is null
             or (p.published_at, p.id) < ((p_payload->>'before_at')::timestamptz, coalesce((p_payload->>'before_id')::bigint, 9223372036854775807)))
      order by p.published_at desc, p.id desc limit v_lim) x;
    if v_target_user is not null then
      return jsonb_build_object('items', result, 'author', (select jsonb_build_object('id', pr.id,
        'name', coalesce(nullif(pr.display_name,''), 'Thành viên NutriSnap'), 'avatar', pr.avatar_path,
        'post_count', (select count(*) from public.community_posts x where x.author_id = pr.id and x.status = 'published'),
        'blocked_by_me', exists (select 1 from public.community_blocks b where b.blocker_id = uid and b.blocked_id = pr.id))
        from public.profiles pr where pr.id = v_target_user and not pr.is_locked));
    end if;
    return jsonb_build_object('items', result);
  end if;

  if p_op = 'post.get' then
    select * into v_post from public.community_posts where id = v_id;
    if not found or v_post.status = 'deleted'
       or (v_post.author_id <> uid and (v_post.status <> 'published' or public.community_blocked(uid, v_post.author_id)
           or exists (select 1 from public.profiles where id = v_post.author_id and is_locked))) then
      return public.community_err(404, 'NOT_FOUND', 'Bài viết không tồn tại hoặc đã bị ẩn');
    end if;
    result := public.community_card(v_post, uid);
    if v_post.author_id = uid then
      result := result || jsonb_build_object('status', v_post.status, 'status_reason', v_post.status_reason,
        'edit', (select jsonb_build_object('status', v.status, 'reason', v.reason, 'content', v.content,
                   'topic_id', v.topic_id, 'images', to_jsonb(v.images))
                 from public.community_post_versions v where v.post_id = v_post.id and v.id > coalesce(
                   (select max(id) from public.community_post_versions where post_id = v_post.id and status = 'approved'), 0)
                   and v.status in ('pending','review','blocked') and v_post.status = 'published' order by v.id desc limit 1),
        'appeal', (select jsonb_build_object('status', a.status, 'note', a.note) from public.community_appeals a
                   where a.target_type = 'post' and a.target_id = v_post.id order by a.id desc limit 1));
    end if;
    return result;
  end if;

  if p_op = 'my_posts' then
    select coalesce(jsonb_agg(public.community_card(x.p, uid) || jsonb_build_object('status', (x.p).status, 'status_reason', (x.p).status_reason,
        'edit_status', (select v.status from public.community_post_versions v where v.post_id = (x.p).id and (x.p).status = 'published'
                        and v.status in ('pending','review','blocked') and v.id > coalesce((select max(id) from public.community_post_versions
                        where post_id = (x.p).id and status = 'approved'), 0) order by v.id desc limit 1),
        'appeal', (select a.status from public.community_appeals a where a.target_type = 'post' and a.target_id = (x.p).id order by a.id desc limit 1))
      order by (x.p).created_at desc, (x.p).id desc), '[]') into result
    from (select p from public.community_posts p where p.author_id = uid and p.status <> 'deleted'
      and (p_payload->>'status' is null or p.status = p_payload->>'status')
      order by p.created_at desc, p.id desc limit v_lim offset least(greatest(coalesce((p_payload->>'offset')::int, 0), 0), 100000)) x;
    return jsonb_build_object('items', result);
  end if;

  if p_op in ('post.create', 'post.update') then
    if public.community_restricted(uid, 'no_post') then
      return public.community_err(403, 'COMMUNITY_RESTRICTED', 'Tài khoản của bạn đang bị hạn chế đăng bài');
    end if;
    v_topic := nullif(p_payload->>'topic_id', '')::int;
    if v_topic is null or not exists (select 1 from public.community_topics where id = v_topic and is_active) then
      return public.community_err(422, 'INVALID_TOPIC', 'Chủ đề không hợp lệ');
    end if;
    v_content := coalesce(btrim(p_payload->>'content'), '');
    v_images := coalesce(array(select jsonb_array_elements_text(p_payload->'images')), '{}');
    foreach img in array v_images loop
      if img not like uid::text || '/%' or img like '%..%' then
        return public.community_err(422, 'INVALID_IMAGE', 'Ảnh không hợp lệ');
      end if;
    end loop;
    if v_content = '' and cardinality(v_images) = 0 then
      return public.community_err(422, 'EMPTY_POST', 'Bài viết cần có nội dung hoặc ảnh');
    end if;
    if p_op = 'post.create' then
      -- Chống gửi lặp: cùng nội dung chữ trong 1 giờ.
      if v_content <> '' and exists (select 1 from public.community_posts p where p.author_id = uid and p.content = v_content
                                     and p.status <> 'deleted' and p.created_at > now() - interval '1 hour') then
        return public.community_err(409, 'DUPLICATE_POST', 'Bạn vừa đăng bài có nội dung giống hệt');
      end if;
      insert into public.community_posts(author_id, topic_id, content, images, meal)
      values (uid, v_topic, v_content, v_images, p_payload->'meal') returning * into v_post;
    else
      select * into v_post from public.community_posts where id = v_id and author_id = uid for update;
      if not found or v_post.status = 'deleted' then return public.community_err(404, 'NOT_FOUND', 'Không tìm thấy bài viết'); end if;
      if v_post.status = 'hidden' then
        return public.community_err(409, 'POST_HIDDEN', 'Bài đã bị ẩn; bạn có thể gửi khiếu nại thay vì sửa');
      end if;
      -- Ảnh giữ lại phải là ảnh vốn có của bài; ảnh mới do backend vừa tải lên trong thư mục của tác giả.
      select coalesce(array_agg(v.images), '{}') into orphans from (
        select unnest(images) images from public.community_post_versions where post_id = v_post.id and status in ('pending','review')
        union select unnest(v_post.images)) v;
      update public.community_post_versions set status = 'superseded', decided_at = now()
      where post_id = v_post.id and status in ('pending','review');
      if v_post.status <> 'published' then
        update public.community_posts set topic_id = v_topic, content = v_content, images = v_images,
          meal = coalesce(p_payload->'meal', meal), status = 'pending', status_reason = null, updated_at = now()
        where id = v_post.id returning * into v_post;
      end if;
    end if;
    insert into public.community_post_versions(post_id, content, topic_id, images, meal)
    values (v_post.id, v_content, v_topic, v_images, coalesce(p_payload->'meal', v_post.meal)) returning id into v_ver;
    update public.community_posts set pending_version_id = v_ver where id = v_post.id;
    insert into public.community_moderation_jobs(target_type, target_id) values ('post_version', v_ver) returning id into v_id;
    return jsonb_build_object('post_id', v_post.id, 'version_id', v_ver, 'job_id', v_id,
      'orphans', to_jsonb(public.community_orphans(v_post.id, orphans)));
  end if;

  if p_op = 'post.delete' then
    select * into v_post from public.community_posts where id = v_id and author_id = uid for update;
    if not found or v_post.status = 'deleted' then return public.community_err(404, 'NOT_FOUND', 'Không tìm thấy bài viết'); end if;
    update public.community_post_versions set status = 'superseded', decided_at = now()
    where post_id = v_post.id and status in ('pending','review');
    update public.community_posts set status = 'deleted', deleted_at = now(), pending_version_id = null, updated_at = now()
    where id = v_post.id;
    return jsonb_build_object('ok', true);
  end if;

  -- Thích, lưu: chỉ với bài đang công khai và không có quan hệ chặn.
  if p_op in ('like','unlike','save','unsave') then
    select * into v_post from public.community_posts where id = v_id;
    if not found or v_post.status <> 'published' or public.community_blocked(uid, v_post.author_id) then
      return public.community_err(404, 'NOT_FOUND', 'Bài viết không tồn tại hoặc đã bị ẩn');
    end if;
    if p_op = 'like' then insert into public.community_likes(post_id, user_id) values (v_id, uid) on conflict do nothing;
    elsif p_op = 'unlike' then delete from public.community_likes where post_id = v_id and user_id = uid;
    elsif p_op = 'save' then insert into public.community_saves(post_id, user_id) values (v_id, uid) on conflict do nothing;
    else delete from public.community_saves where post_id = v_id and user_id = uid; end if;
    select like_count into v_lim from public.community_posts where id = v_id;
    return jsonb_build_object('ok', true, 'like_count', v_lim);
  end if;

  if p_op = 'comments' then
    select * into v_post from public.community_posts where id = v_id;
    if not found or (v_post.author_id <> uid and (v_post.status <> 'published' or public.community_blocked(uid, v_post.author_id))) then
      return public.community_err(404, 'NOT_FOUND', 'Bài viết không tồn tại hoặc đã bị ẩn');
    end if;
    select coalesce(jsonb_agg(jsonb_build_object('id', c.id, 'author_id', c.author_id,
        'author_name', coalesce(nullif(pr.display_name,''), 'Thành viên NutriSnap'), 'author_avatar', pr.avatar_path,
        'content', c.content, 'status', c.status, 'status_reason', case when c.author_id = uid then c.status_reason end,
        'created_at', c.created_at, 'updated_at', c.updated_at, 'mine', c.author_id = uid,
        'appeal', case when c.author_id = uid then (select a.status from public.community_appeals a
                  where a.target_type = 'comment' and a.target_id = c.id order by a.id desc limit 1) end)
      order by c.created_at, c.id), '[]') into result
    from (select c.* from public.community_comments c join public.profiles pr2 on pr2.id = c.author_id and not pr2.is_locked
      where c.post_id = v_id and c.id > coalesce((p_payload->>'after_id')::bigint, 0)
        and (c.status = 'published' or (c.author_id = uid and c.status in ('pending','review','blocked','hidden')))
        and not public.community_blocked(uid, c.author_id)
      order by c.created_at, c.id limit v_lim) c join public.profiles pr on pr.id = c.author_id;
    return jsonb_build_object('items', result);
  end if;

  if p_op in ('comment.create', 'comment.update') then
    if public.community_restricted(uid, 'no_comment') then
      return public.community_err(403, 'COMMUNITY_RESTRICTED', 'Tài khoản của bạn đang bị hạn chế bình luận');
    end if;
    v_content := btrim(coalesce(p_payload->>'content', ''));
    if char_length(v_content) not between 1 and 500 then
      return public.community_err(422, 'INVALID_COMMENT', 'Bình luận dài 1–500 ký tự');
    end if;
    if p_op = 'comment.create' then
      select * into v_post from public.community_posts where id = v_id;
      if not found or v_post.status <> 'published' or public.community_blocked(uid, v_post.author_id) then
        return public.community_err(404, 'NOT_FOUND', 'Không bình luận được vào bài này');
      end if;
      insert into public.community_comments(post_id, author_id, content) values (v_id, uid, v_content) returning * into v_comment;
    else
      select * into v_comment from public.community_comments where id = v_id and author_id = uid for update;
      if not found or v_comment.status in ('deleted','hidden') then
        return public.community_err(404, 'NOT_FOUND', 'Không sửa được bình luận này');
      end if;
      update public.community_comments set content = v_content, status = 'pending', status_reason = null, updated_at = now()
      where id = v_id returning * into v_comment;
    end if;
    insert into public.community_moderation_jobs(target_type, target_id) values ('comment', v_comment.id)
    on conflict (target_type, target_id) do update set status = 'queued', attempts = 0, run_after = now(),
      locked_until = null, last_error = null, updated_at = now()
    returning id into v_id;
    return jsonb_build_object('comment_id', v_comment.id, 'job_id', v_id);
  end if;

  if p_op = 'comment.delete' then
    select c.* into v_comment from public.community_comments c join public.community_posts p on p.id = c.post_id
    where c.id = v_id and (c.author_id = uid or p.author_id = uid) and c.status <> 'deleted' for update of c;
    if not found then return public.community_err(404, 'NOT_FOUND', 'Không tìm thấy bình luận'); end if;
    update public.community_comments set status = 'deleted', updated_at = now() where id = v_id;
    return jsonb_build_object('ok', true);
  end if;

  if p_op = 'report' then
    if p_payload->>'target_type' = 'post' then
      select * into v_post from public.community_posts where id = (p_payload->>'target_id')::bigint and status = 'published';
      if not found then return public.community_err(404, 'NOT_FOUND', 'Không tìm thấy nội dung'); end if;
      v_target_user := v_post.author_id;
      v_evidence := jsonb_build_object('content', v_post.content, 'images', to_jsonb(v_post.images), 'meal', v_post.meal);
    elsif p_payload->>'target_type' = 'comment' then
      select * into v_comment from public.community_comments where id = (p_payload->>'target_id')::bigint and status = 'published';
      if not found then return public.community_err(404, 'NOT_FOUND', 'Không tìm thấy nội dung'); end if;
      v_target_user := v_comment.author_id;
      v_evidence := jsonb_build_object('content', v_comment.content, 'post_id', v_comment.post_id);
    elsif p_payload->>'target_type' = 'user' then
      v_target_user := (p_payload->>'target_id')::uuid;
      select jsonb_build_object('name', display_name, 'avatar', avatar_path) into v_evidence from public.profiles where id = v_target_user;
      if v_evidence is null then return public.community_err(404, 'NOT_FOUND', 'Không tìm thấy thành viên'); end if;
    else
      return public.community_err(422, 'INVALID_TARGET', 'Loại nội dung không hợp lệ');
    end if;
    if v_target_user = uid then return public.community_err(422, 'SELF_REPORT', 'Không thể báo cáo nội dung của chính bạn'); end if;
    insert into public.community_reports(reporter_id, target_type, target_id, target_user_id, reason, detail, evidence)
    values (uid, p_payload->>'target_type', p_payload->>'target_id', v_target_user, p_payload->>'reason',
            nullif(btrim(p_payload->>'detail'), ''), v_evidence)
    on conflict (reporter_id, target_type, target_id) do nothing returning id into v_id;
    if v_id is null then return public.community_err(409, 'ALREADY_REPORTED', 'Bạn đã báo cáo nội dung này'); end if;
    return jsonb_build_object('report_id', v_id);
  end if;

  if p_op = 'block' then
    v_target_user := (p_payload->>'user_id')::uuid;
    if v_target_user = uid or not exists (select 1 from public.profiles where id = v_target_user) then
      return public.community_err(422, 'INVALID_USER', 'Không chặn được thành viên này');
    end if;
    if (select count(*) from public.community_blocks where blocker_id = uid) >= 500 then
      return public.community_err(409, 'BLOCK_LIMIT', 'Bạn đã chặn tối đa 500 thành viên');
    end if;
    insert into public.community_blocks(blocker_id, blocked_id) values (uid, v_target_user) on conflict do nothing;
    -- Người bị chặn không còn thích bài của người chặn.
    delete from public.community_likes l using public.community_posts p
    where l.post_id = p.id and p.author_id = uid and l.user_id = v_target_user;
    return jsonb_build_object('ok', true);
  end if;
  if p_op = 'unblock' then
    delete from public.community_blocks where blocker_id = uid and blocked_id = (p_payload->>'user_id')::uuid;
    return jsonb_build_object('ok', true);
  end if;
  if p_op = 'blocks' then
    return jsonb_build_object('items', (select coalesce(jsonb_agg(jsonb_build_object('user_id', b.blocked_id,
      'name', coalesce(nullif(pr.display_name,''), 'Thành viên NutriSnap'), 'avatar', pr.avatar_path, 'created_at', b.created_at)
      order by b.created_at desc), '[]') from public.community_blocks b join public.profiles pr on pr.id = b.blocked_id
      where b.blocker_id = uid));
  end if;

  -- Khiếu nại: bài/bình luận bị chặn hoặc ẩn, hạn chế còn hiệu lực. Tối đa 2 lần mỗi quyết định, 1 lần mở cùng lúc.
  if p_op = 'appeal' then
    if char_length(btrim(coalesce(p_payload->>'reason',''))) not between 10 and 1000 then
      return public.community_err(422, 'INVALID_APPEAL', 'Lý do khiếu nại dài 10–1000 ký tự');
    end if;
    v_id := (p_payload->>'target_id')::bigint;
    if p_payload->>'target_type' = 'post' then
      if not exists (select 1 from public.community_posts where id = v_id and author_id = uid and status in ('blocked','hidden')) then
        return public.community_err(409, 'NOT_APPEALABLE', 'Chỉ khiếu nại được bài đang bị chặn hoặc ẩn');
      end if;
    elsif p_payload->>'target_type' = 'comment' then
      if not exists (select 1 from public.community_comments where id = v_id and author_id = uid and status in ('blocked','hidden')) then
        return public.community_err(409, 'NOT_APPEALABLE', 'Chỉ khiếu nại được bình luận đang bị chặn hoặc ẩn');
      end if;
    elsif p_payload->>'target_type' = 'restriction' then
      if not exists (select 1 from public.community_restrictions where id = v_id and user_id = uid and revoked_at is null
                     and (ends_at is null or ends_at > now())) then
        return public.community_err(409, 'NOT_APPEALABLE', 'Hạn chế này không còn hiệu lực');
      end if;
    else
      return public.community_err(422, 'INVALID_TARGET', 'Loại khiếu nại không hợp lệ');
    end if;
    if (select count(*) from public.community_appeals a where a.target_type = p_payload->>'target_type' and a.target_id = v_id) >= 2
       or exists (select 1 from public.community_appeals a where a.target_type = p_payload->>'target_type' and a.target_id = v_id and a.status = 'open') then
      return public.community_err(409, 'APPEAL_LIMIT', 'Bạn đã khiếu nại quyết định này');
    end if;
    select actor_id into v_actor from public.community_actions x where x.target_type = p_payload->>'target_type'
      and x.target_id = v_id::text order by x.id desc limit 1;
    if p_payload->>'target_type' = 'restriction' then
      select created_by into v_actor from public.community_restrictions where id = v_id;
    end if;
    insert into public.community_appeals(user_id, target_type, target_id, reason, original_actor)
    values (uid, p_payload->>'target_type', v_id, btrim(p_payload->>'reason'), v_actor) returning id into v_id;
    return jsonb_build_object('appeal_id', v_id);
  end if;

  if p_op = 'appeals' then
    return jsonb_build_object('items', (select coalesce(jsonb_agg(jsonb_build_object('id', a.id, 'target_type', a.target_type,
      'target_id', a.target_id, 'reason', a.reason, 'status', a.status, 'note', a.note, 'created_at', a.created_at,
      'decided_at', a.decided_at) order by a.id desc), '[]') from public.community_appeals a where a.user_id = uid));
  end if;

  return public.community_err(422, 'INVALID_OPERATION', 'Thao tác không hợp lệ');
end $$;

-- ---------- Admin ----------
create or replace function public.admin_has_permission(p_role text,p_permission text)
returns boolean language sql immutable set search_path='' as $$
 select case
 when p_role='super_admin' then p_permission=any(array['admin.me','stats.read','users.read','users.lock',
   'users.reset_password','users.role','foods.read','foods.write','foods.import','foods.export','audit.read',
   'suggestions.review','feedback.review','feedback.export','ai.read','chat.reported','settings.write','reports.read',
   'tickets.manage','community.read','community.moderate','community.reports','community.restrict','community.review',
   'community.topics','community.ai','community.appeals'])
 when p_role='support' then p_permission=any(array['admin.me','stats.read','users.read','users.lock','users.reset_password',
   'tickets.manage','community.read','community.moderate','community.reports','community.restrict'])
 when p_role='content_admin' then p_permission=any(array['admin.me','stats.read','foods.read','foods.write','foods.import','foods.export',
   'suggestions.review','feedback.review','feedback.export','community.read','community.moderate','community.review',
   'community.topics','community.ai'])
 else false end;
$$;

create or replace function public.community_last_ai(p_type text, p_id bigint) returns text
language sql stable security definer set search_path='' as $$
  select decision from public.community_moderation_results where target_type = p_type and target_id = p_id
  and decision <> 'error' order by id desc limit 1;
$$;

create or replace function public.admin_execute_community(p_actor uuid,p_operation text,p_payload jsonb,p_request_id text)
returns jsonb language plpgsql security definer set search_path='' as $$
declare r text; perm text; result jsonb; sz int; offst int; v_id bigint; v_reason text; v_status text;
  v_post public.community_posts; v_comment public.community_comments; v_report public.community_reports;
  v_appeal public.community_appeals; v_restr public.community_restrictions; orphans text[] := '{}';
  v_user uuid; v_days int; v_kind text; v_q text; start_at timestamptz; end_at timestamptz; v_ver bigint;
begin
  perm := case
    when p_operation in ('community.overview','community.posts','community.post','community.comments') then 'community.read'
    when p_operation in ('community.post_hide','community.post_restore','community.comment_hide','community.comment_restore') then 'community.moderate'
    when p_operation in ('community.review_list','community.review_decide') then 'community.review'
    when p_operation in ('community.reports','community.report_decide') then 'community.reports'
    when p_operation in ('community.appeals','community.appeal_decide') then 'community.appeals'
    when p_operation in ('community.restrictions','community.restrict','community.unrestrict') then 'community.restrict'
    when p_operation in ('community.topics','community.topic_save','community.rules_save') then 'community.topics'
    when p_operation in ('community.ai_stats') then 'community.ai'
    else null end;
  select role into r from public.profiles where id=p_actor and not is_locked for share;
  if perm is null then raise exception 'operation' using errcode='22023'; end if;
  if not coalesce(public.admin_has_permission(r,perm),false) then
    perform public.admin_record_event(p_actor,'permission.denied',perm,null,p_request_id);
    return public.community_err(403,'PERMISSION_DENIED','Không có quyền');
  end if;
  perform set_config('nutrisnap.actor',p_actor::text,true);
  perform set_config('nutrisnap.action',p_operation,true);
  perform set_config('nutrisnap.request_id',left(p_request_id,128),true);
  sz:=least(greatest(coalesce((p_payload->>'page_size')::int,20),1),100);
  offst:=least(greatest(coalesce((p_payload->>'offset')::int,0),0),1000000);
  v_id:=nullif(p_payload->>'id','')::bigint;
  v_reason:=nullif(btrim(p_payload->>'reason'),'');
  v_status:=nullif(p_payload->>'status','');
  v_q:=nullif(btrim(p_payload->>'q'),'');

  if p_operation='community.overview' then
    return jsonb_build_object(
      'new_posts_24h',(select count(*) from public.community_posts where created_at>now()-interval '24 hours'),
      'published_24h',(select count(*) from public.community_posts where published_at>now()-interval '24 hours'),
      'blocked_7d',(select count(*) from public.community_moderation_results where decision='block' and created_at>now()-interval '7 days'),
      'review_posts',(select count(*) from public.community_post_versions where status='review'),
      'review_comments',(select count(*) from public.community_comments where status='review'),
      'open_reports',(select count(*) from public.community_reports where status='open'),
      'open_appeals',(select count(*) from public.community_appeals where status='open'),
      'pending_jobs',(select count(*) from public.community_moderation_jobs where status in ('queued','running')),
      'failed_jobs_7d',(select count(*) from public.community_moderation_jobs where status='failed' and updated_at>now()-interval '7 days'),
      'ai_errors_24h',(select count(*) from public.community_moderation_jobs where last_error is not null and updated_at>now()-interval '24 hours'),
      'active_restrictions',(select count(*) from public.community_restrictions where kind<>'warning' and revoked_at is null and (ends_at is null or ends_at>now())));
  end if;

  if p_operation='community.posts' then
    select jsonb_build_object('items',coalesce(jsonb_agg(jsonb_build_object('id',x.id,'author_id',x.author_id,'author_name',x.display_name,
      'topic',x.topic,'content',left(x.content,200),'image_count',cardinality(x.images),'status',x.status,'status_reason',x.status_reason,
      'like_count',x.like_count,'comment_count',x.comment_count,'created_at',x.created_at,'published_at',x.published_at,
      'open_reports',(select count(*) from public.community_reports rp where rp.target_type='post' and rp.target_id=x.id::text and rp.status='open'))
      order by x.created_at desc,x.id desc),'[]')) into result
    from (select p.*,pr.display_name,t.name topic from public.community_posts p join public.profiles pr on pr.id=p.author_id
      left join public.community_topics t on t.id=p.topic_id
      where (v_status is null or p.status=v_status) and (p_payload->>'topic_id' is null or p.topic_id=(p_payload->>'topic_id')::int)
        and (p_payload->>'author_id' is null or p.author_id=(p_payload->>'author_id')::uuid)
        and (v_q is null or p.content ilike '%'||v_q||'%' or pr.display_name ilike '%'||v_q||'%')
      order by p.created_at desc,p.id desc limit sz offset offst) x;
    return result;
  end if;

  if p_operation='community.post' then
    select * into v_post from public.community_posts where id=v_id;
    if not found then raise exception 'post' using errcode='P0002'; end if;
    return to_jsonb(v_post) || jsonb_build_object(
      'author_name',(select display_name from public.profiles where id=v_post.author_id),
      'topic',(select name from public.community_topics where id=v_post.topic_id),
      'versions',(select coalesce(jsonb_agg(jsonb_build_object('id',v.id,'content',v.content,'images',to_jsonb(v.images),'status',v.status,
        'reason',v.reason,'created_at',v.created_at,'decided_at',v.decided_at) order by v.id desc),'[]')
        from public.community_post_versions v where v.post_id=v_post.id),
      'ai_results',(select coalesce(jsonb_agg(to_jsonb(m) order by m.id desc),'[]') from (select * from public.community_moderation_results
        where target_type='post' and target_id=v_post.id order by id desc limit 20) m),
      'actions',(select coalesce(jsonb_agg(jsonb_build_object('action',a.action,'reason',a.reason,'actor',pr.display_name,
        'prev_status',a.prev_status,'new_status',a.new_status,'created_at',a.created_at) order by a.id desc),'[]')
        from public.community_actions a left join public.profiles pr on pr.id=a.actor_id where a.target_type='post' and a.target_id=v_post.id::text),
      'reports',(select coalesce(jsonb_agg(jsonb_build_object('id',rp.id,'reason',rp.reason,'detail',rp.detail,'status',rp.status,
        'created_at',rp.created_at) order by rp.id desc),'[]') from public.community_reports rp where rp.target_type='post' and rp.target_id=v_post.id::text));
  end if;

  if p_operation='community.comments' then
    select jsonb_build_object('items',coalesce(jsonb_agg(jsonb_build_object('id',x.id,'post_id',x.post_id,'post_excerpt',left(x.post_content,120),
      'author_id',x.author_id,'author_name',x.display_name,'content',x.content,'status',x.status,'status_reason',x.status_reason,
      'created_at',x.created_at,'ai',public.community_last_ai('comment',x.id),
      'open_reports',(select count(*) from public.community_reports rp where rp.target_type='comment' and rp.target_id=x.id::text and rp.status='open'))
      order by x.created_at desc,x.id desc),'[]')) into result
    from (select c.*,pr.display_name,p.content post_content from public.community_comments c join public.profiles pr on pr.id=c.author_id
      join public.community_posts p on p.id=c.post_id
      where (v_status is null or c.status=v_status) and (p_payload->>'post_id' is null or c.post_id=(p_payload->>'post_id')::bigint)
        and (v_q is null or c.content ilike '%'||v_q||'%' or pr.display_name ilike '%'||v_q||'%')
      order by c.created_at desc,c.id desc limit sz offset offst) x;
    return result;
  end if;

  if p_operation in ('community.post_hide','community.post_restore') then
    if v_reason is null then raise exception 'reason' using errcode='22023'; end if;
    select * into v_post from public.community_posts where id=v_id for update;
    if not found then raise exception 'post' using errcode='P0002'; end if;
    if p_operation='community.post_hide' and v_post.status<>'published' then
      return public.community_err(409,'INVALID_STATE','Chỉ ẩn được bài đang công khai');
    end if;
    if p_operation='community.post_restore' and v_post.status<>'hidden' then
      return public.community_err(409,'INVALID_STATE','Chỉ khôi phục được bài đang bị ẩn');
    end if;
    update public.community_posts set status=case when p_operation='community.post_hide' then 'hidden' else 'published' end,
      status_reason=case when p_operation='community.post_hide' then v_reason end, updated_at=now() where id=v_id;
    insert into public.community_actions(actor_id,target_type,target_id,action,reason,prev_status,new_status,ai_decision)
    values(p_actor,'post',v_id::text,replace(p_operation,'community.',''),v_reason,v_post.status,
      case when p_operation='community.post_hide' then 'hidden' else 'published' end,public.community_last_ai('post',v_id));
    perform public.community_notify(v_post.author_id,
      case when p_operation='community.post_hide' then 'Bài viết đã bị ẩn' else 'Bài viết đã được khôi phục' end,
      'Bài "'||public.community_snippet(v_post.content)||'". Lý do: '||v_reason
      ||case when p_operation='community.post_hide' then '. Bạn có thể khiếu nại trong mục Bài của tôi.' else '' end);
    perform public.admin_log_change(p_actor,p_operation,'community_posts',v_id::text,jsonb_build_object('status',v_post.status),
      jsonb_build_object('status',case when p_operation='community.post_hide' then 'hidden' else 'published' end),p_request_id);
    return jsonb_build_object('ok',true);
  end if;

  if p_operation in ('community.comment_hide','community.comment_restore') then
    if v_reason is null then raise exception 'reason' using errcode='22023'; end if;
    select * into v_comment from public.community_comments where id=v_id for update;
    if not found then raise exception 'comment' using errcode='P0002'; end if;
    if (p_operation='community.comment_hide' and v_comment.status<>'published')
       or (p_operation='community.comment_restore' and v_comment.status<>'hidden') then
      return public.community_err(409,'INVALID_STATE','Trạng thái bình luận không phù hợp');
    end if;
    update public.community_comments set status=case when p_operation='community.comment_hide' then 'hidden' else 'published' end,
      status_reason=case when p_operation='community.comment_hide' then v_reason end, updated_at=now() where id=v_id;
    insert into public.community_actions(actor_id,target_type,target_id,action,reason,prev_status,new_status,ai_decision)
    values(p_actor,'comment',v_id::text,replace(p_operation,'community.',''),v_reason,v_comment.status,
      case when p_operation='community.comment_hide' then 'hidden' else 'published' end,public.community_last_ai('comment',v_id));
    perform public.community_notify(v_comment.author_id,
      case when p_operation='community.comment_hide' then 'Bình luận đã bị ẩn' else 'Bình luận đã được khôi phục' end,
      'Bình luận "'||public.community_snippet(v_comment.content)||'". Lý do: '||v_reason);
    perform public.admin_log_change(p_actor,p_operation,'community_comments',v_id::text,jsonb_build_object('status',v_comment.status),
      jsonb_build_object('status',case when p_operation='community.comment_hide' then 'hidden' else 'published' end),p_request_id);
    return jsonb_build_object('ok',true);
  end if;

  if p_operation='community.review_list' then
    return jsonb_build_object('items',(select coalesce(jsonb_agg(x.j order by x.t),'[]') from (
      select v.created_at t, jsonb_build_object('type','post','id',v.id,'post_id',v.post_id,'content',v.content,'images',to_jsonb(v.images),
        'meal',v.meal,'is_edit',p.status='published','author_id',p.author_id,'author_name',pr.display_name,'created_at',v.created_at,'reason',v.reason,
        'ai',(select to_jsonb(m) from public.community_moderation_results m where m.version_id=v.id order by m.id desc limit 1)) j
      from public.community_post_versions v join public.community_posts p on p.id=v.post_id join public.profiles pr on pr.id=p.author_id
      where v.status='review'
      union all
      select c.created_at, jsonb_build_object('type','comment','id',c.id,'post_id',c.post_id,'content',c.content,'images','[]'::jsonb,
        'post_excerpt',left(p.content,200),'author_id',c.author_id,'author_name',pr.display_name,'created_at',c.created_at,'reason',c.status_reason,
        'ai',(select to_jsonb(m) from public.community_moderation_results m where m.target_type='comment' and m.target_id=c.id order by m.id desc limit 1))
      from public.community_comments c join public.community_posts p on p.id=c.post_id join public.profiles pr on pr.id=c.author_id
      where c.status='review' limit 200) x));
  end if;

  if p_operation='community.review_decide' then
    if p_payload->>'decision' not in ('allow','block') then raise exception 'decision' using errcode='22023'; end if;
    if p_payload->>'decision'='block' and v_reason is null then raise exception 'reason' using errcode='22023'; end if;
    if p_payload->>'type'='post' then
      if not exists (select 1 from public.community_post_versions where id=v_id and status='review') then
        return public.community_err(409,'INVALID_STATE','Nội dung không còn chờ xem xét');
      end if;
      select post_id into v_ver from public.community_post_versions where id=v_id;
      orphans:=public.community_resolve_version(v_id,p_payload->>'decision',coalesce(v_reason,''),true);
      insert into public.community_actions(actor_id,target_type,target_id,action,reason,prev_status,new_status,ai_decision)
      values(p_actor,'post',v_ver::text,'review_'||(p_payload->>'decision'),v_reason,'review',
        (select status from public.community_posts where id=v_ver),public.community_last_ai('post',v_ver));
    else
      if not exists (select 1 from public.community_comments where id=v_id and status='review') then
        return public.community_err(409,'INVALID_STATE','Nội dung không còn chờ xem xét');
      end if;
      perform public.community_resolve_comment(v_id,p_payload->>'decision',coalesce(v_reason,''),true);
      insert into public.community_actions(actor_id,target_type,target_id,action,reason,prev_status,new_status,ai_decision)
      values(p_actor,'comment',v_id::text,'review_'||(p_payload->>'decision'),v_reason,'review',
        (select status from public.community_comments where id=v_id),public.community_last_ai('comment',v_id));
    end if;
    perform public.admin_log_change(p_actor,p_operation,'community_'||(p_payload->>'type'),v_id::text,
      jsonb_build_object('status','review'),jsonb_build_object('decision',p_payload->>'decision'),p_request_id);
    return jsonb_build_object('ok',true,'orphans',to_jsonb(orphans));
  end if;

  if p_operation='community.reports' then
    select jsonb_build_object('total',(select count(*) from public.community_reports where v_status is null or status=v_status),
      'items',coalesce(jsonb_agg(jsonb_build_object('id',x.id,'target_type',x.target_type,'target_id',x.target_id,
      'target_user_id',x.target_user_id,'target_user_name',x.target_name,'reason',x.reason,'detail',x.detail,'evidence',x.evidence,
      'status',x.status,'note',x.note,'created_at',x.created_at,'decided_at',x.decided_at,
      'same_target_open',(select count(*) from public.community_reports y where y.target_type=x.target_type and y.target_id=x.target_id and y.status='open'),
      'current_status',case x.target_type when 'post' then (select status from public.community_posts where id=x.target_id::bigint)
        when 'comment' then (select status from public.community_comments where id=x.target_id::bigint) end)
      order by x.created_at desc,x.id desc),'[]')) into result
    from (select rp.*,pr.display_name target_name from public.community_reports rp left join public.profiles pr on pr.id=rp.target_user_id
      where v_status is null or rp.status=v_status order by rp.created_at desc,rp.id desc limit sz offset offst) x;
    return result;
  end if;

  if p_operation='community.report_decide' then
    select * into v_report from public.community_reports where id=v_id for update;
    if not found then raise exception 'report' using errcode='P0002'; end if;
    if v_report.status<>'open' then return public.community_err(409,'INVALID_STATE','Báo cáo đã được xử lý'); end if;
    if p_payload->>'outcome' not in ('dismiss','hide','warn') then raise exception 'outcome' using errcode='22023'; end if;
    if p_payload->>'outcome'<>'dismiss' and v_reason is null then raise exception 'reason' using errcode='22023'; end if;
    if p_payload->>'outcome' in ('hide','warn') and v_report.target_type in ('post','comment') then
      if v_report.target_type='post' and exists (select 1 from public.community_posts where id=v_report.target_id::bigint and status='published') then
        perform public.admin_execute_community(p_actor,'community.post_hide',jsonb_build_object('id',v_report.target_id,'reason',v_reason),p_request_id);
      elsif v_report.target_type='comment' and exists (select 1 from public.community_comments where id=v_report.target_id::bigint and status='published') then
        perform public.admin_execute_community(p_actor,'community.comment_hide',jsonb_build_object('id',v_report.target_id,'reason',v_reason),p_request_id);
      end if;
    end if;
    if p_payload->>'outcome'='warn' and v_report.target_user_id is not null then
      insert into public.community_restrictions(user_id,kind,reason,created_by) values(v_report.target_user_id,'warning',v_reason,p_actor);
      perform public.community_notify(v_report.target_user_id,'Cảnh cáo từ cộng đồng NutriSnap','Lý do: '||v_reason||'. Vui lòng xem lại nội quy cộng đồng.');
    end if;
    -- Kết luận áp cho mọi báo cáo đang mở cùng nội dung; người báo cáo nhận kết quả, không lộ danh tính nhau.
    with done as (update public.community_reports set status=case when p_payload->>'outcome'='dismiss' then 'dismissed' else 'actioned' end,
        decided_by=p_actor,decided_at=now(),note=v_reason
      where target_type=v_report.target_type and target_id=v_report.target_id and status='open' returning reporter_id)
    insert into public.user_notifications(user_id,title,body)
    select distinct reporter_id,'Báo cáo của bạn đã được xử lý',
      case when p_payload->>'outcome'='dismiss' then 'Cảm ơn bạn. Sau khi xem xét, nội dung chưa vi phạm nội quy.'
           else 'Cảm ơn bạn. Chúng tôi đã xử lý nội dung theo nội quy cộng đồng.' end
    from done where reporter_id is not null;
    insert into public.community_actions(actor_id,target_type,target_id,action,reason,prev_status,new_status)
    values(p_actor,'report',v_id::text,'report_'||(p_payload->>'outcome'),v_reason,'open',
      case when p_payload->>'outcome'='dismiss' then 'dismissed' else 'actioned' end);
    perform public.admin_log_change(p_actor,p_operation,'community_reports',v_id::text,jsonb_build_object('status','open'),
      jsonb_build_object('outcome',p_payload->>'outcome'),p_request_id);
    return jsonb_build_object('ok',true);
  end if;

  if p_operation='community.appeals' then
    select jsonb_build_object('items',coalesce(jsonb_agg(jsonb_build_object('id',x.id,'user_id',x.user_id,'user_name',x.display_name,
      'target_type',x.target_type,'target_id',x.target_id,'reason',x.reason,'status',x.status,'note',x.note,'created_at',x.created_at,
      'decided_at',x.decided_at,'original_actor_name',x.actor_name,'same_reviewer',x.original_actor=p_actor,
      'target',case x.target_type
        when 'post' then (select jsonb_build_object('content',p.content,'images',to_jsonb(p.images),'status',p.status,'status_reason',p.status_reason)
          from public.community_posts p where p.id=x.target_id)
        when 'comment' then (select jsonb_build_object('content',c.content,'status',c.status,'status_reason',c.status_reason)
          from public.community_comments c where c.id=x.target_id)
        else (select jsonb_build_object('kind',rs.kind,'reason',rs.reason,'ends_at',rs.ends_at,'revoked_at',rs.revoked_at)
          from public.community_restrictions rs where rs.id=x.target_id) end)
      order by x.created_at desc,x.id desc),'[]')) into result
    from (select a.*,pr.display_name,ap.display_name actor_name from public.community_appeals a join public.profiles pr on pr.id=a.user_id
      left join public.profiles ap on ap.id=a.original_actor
      where v_status is null or a.status=v_status order by a.created_at desc,a.id desc limit sz offset offst) x;
    return result;
  end if;

  if p_operation='community.appeal_decide' then
    select * into v_appeal from public.community_appeals where id=v_id for update;
    if not found then raise exception 'appeal' using errcode='P0002'; end if;
    if v_appeal.status<>'open' then return public.community_err(409,'INVALID_STATE','Khiếu nại đã được xử lý'); end if;
    if p_payload->>'outcome' not in ('uphold','reverse') or v_reason is null then raise exception 'outcome' using errcode='22023'; end if;
    -- Ưu tiên người khác xem lại quyết định của chính mình, trừ khi không còn super_admin nào khác.
    if v_appeal.original_actor=p_actor and exists (select 1 from public.profiles where role='super_admin' and not is_locked and id<>p_actor) then
      return public.community_err(409,'SAME_REVIEWER','Quyết định gốc do bạn đưa ra; hãy để admin khác xem lại');
    end if;
    if p_payload->>'outcome'='reverse' then
      if v_appeal.target_type='post' then
        update public.community_posts set status='published',status_reason=null,published_at=coalesce(published_at,now()),updated_at=now()
        where id=v_appeal.target_id and status in ('blocked','hidden');
        update public.community_post_versions set status='approved',decided_at=now()
        where post_id=v_appeal.target_id and status='blocked' and id=(select max(id) from public.community_post_versions where post_id=v_appeal.target_id);
      elsif v_appeal.target_type='comment' then
        update public.community_comments set status='published',status_reason=null,updated_at=now()
        where id=v_appeal.target_id and status in ('blocked','hidden');
      else
        update public.community_restrictions set revoked_at=now(),revoked_by=p_actor where id=v_appeal.target_id and revoked_at is null;
      end if;
    end if;
    update public.community_appeals set status=case when p_payload->>'outcome'='reverse' then 'reversed' else 'upheld' end,
      decided_by=p_actor,decided_at=now(),note=v_reason where id=v_id;
    insert into public.community_actions(actor_id,target_type,target_id,action,reason,new_status,ai_decision)
    values(p_actor,v_appeal.target_type,v_appeal.target_id::text,'appeal_'||case when p_payload->>'outcome'='reverse' then 'reversed' else 'upheld' end,
      v_reason,case when p_payload->>'outcome'='reverse' then 'published' end,
      case when v_appeal.target_type in ('post','comment') then public.community_last_ai(v_appeal.target_type,v_appeal.target_id) end);
    perform public.community_notify(v_appeal.user_id,
      case when p_payload->>'outcome'='reverse' then 'Khiếu nại được chấp nhận' else 'Khiếu nại không được chấp nhận' end,
      case when p_payload->>'outcome'='reverse' then 'Quyết định trước đã được hủy. ' else 'Quyết định trước được giữ nguyên. ' end||'Ghi chú: '||v_reason);
    perform public.admin_log_change(p_actor,p_operation,'community_appeals',v_id::text,jsonb_build_object('status','open'),
      jsonb_build_object('outcome',p_payload->>'outcome'),p_request_id);
    return jsonb_build_object('ok',true);
  end if;

  if p_operation='community.restrictions' then
    select jsonb_build_object('items',coalesce(jsonb_agg(jsonb_build_object('id',x.id,'user_id',x.user_id,'user_name',x.display_name,
      'kind',x.kind,'reason',x.reason,'ends_at',x.ends_at,'created_at',x.created_at,'created_by_name',x.creator,'revoked_at',x.revoked_at,
      'active',x.revoked_at is null and (x.ends_at is null or x.ends_at>now()))
      order by x.created_at desc,x.id desc),'[]')) into result
    from (select rs.*,pr.display_name,cr.display_name creator from public.community_restrictions rs join public.profiles pr on pr.id=rs.user_id
      left join public.profiles cr on cr.id=rs.created_by
      where (p_payload->>'user_id' is null or rs.user_id=(p_payload->>'user_id')::uuid)
        and (not coalesce((p_payload->>'active')::boolean,false) or (rs.revoked_at is null and (rs.ends_at is null or rs.ends_at>now())))
      order by rs.created_at desc,rs.id desc limit sz offset offst) x;
    return result;
  end if;

  if p_operation='community.restrict' then
    v_user:=(p_payload->>'user_id')::uuid; v_kind:=p_payload->>'kind'; v_days:=nullif(p_payload->>'days','')::int;
    if v_reason is null or v_kind not in ('warning','no_post','no_comment') then raise exception 'restrict' using errcode='22023'; end if;
    if not exists (select 1 from public.profiles where id=v_user and role='user') then
      return public.community_err(422,'INVALID_USER','Chỉ hạn chế được tài khoản người dùng');
    end if;
    -- Support chỉ được hạn chế có thời hạn tối đa 7 ngày; dài hạn hoặc vĩnh viễn cần super_admin.
    if v_kind<>'warning' and r<>'super_admin' and (v_days is null or v_days>7) then
      return public.community_err(403,'RESTRICTION_LIMIT','Bạn chỉ được hạn chế tối đa 7 ngày');
    end if;
    if v_days is not null and v_days not between 1 and 3650 then raise exception 'days' using errcode='22023'; end if;
    insert into public.community_restrictions(user_id,kind,reason,ends_at,created_by)
    values(v_user,v_kind,v_reason,case when v_kind='warning' then null when v_days is null then null else now()+make_interval(days=>v_days) end,p_actor)
    returning * into v_restr;
    perform public.community_notify(v_user,case v_kind when 'warning' then 'Cảnh cáo từ cộng đồng NutriSnap'
        when 'no_post' then 'Bạn bị hạn chế đăng bài' else 'Bạn bị hạn chế bình luận' end,
      'Lý do: '||v_reason||case when v_kind='warning' then '' when v_restr.ends_at is null then '. Thời hạn: vô thời hạn.'
        else '. Đến: '||to_char(v_restr.ends_at at time zone 'Asia/Ho_Chi_Minh','DD/MM/YYYY HH24:MI') end
      ||'. Các chức năng nhật ký và dinh dưỡng cá nhân vẫn dùng bình thường.');
    insert into public.community_actions(actor_id,target_type,target_id,action,reason,new_status)
    values(p_actor,'restriction',v_restr.id::text,'restrict_'||v_kind,v_reason,coalesce(v_days::text,'permanent'));
    perform public.admin_log_change(p_actor,p_operation,'community_restrictions',v_restr.id::text,null,
      jsonb_build_object('kind',v_kind,'days',v_days),p_request_id);
    return jsonb_build_object('ok',true,'id',v_restr.id);
  end if;

  if p_operation='community.unrestrict' then
    select * into v_restr from public.community_restrictions where id=v_id for update;
    if not found then raise exception 'restriction' using errcode='P0002'; end if;
    if v_reason is null then raise exception 'reason' using errcode='22023'; end if;
    if v_restr.revoked_at is not null then return public.community_err(409,'INVALID_STATE','Hạn chế đã được gỡ'); end if;
    update public.community_restrictions set revoked_at=now(),revoked_by=p_actor where id=v_id;
    perform public.community_notify(v_restr.user_id,'Đã gỡ hạn chế cộng đồng','Ghi chú: '||v_reason);
    insert into public.community_actions(actor_id,target_type,target_id,action,reason)
    values(p_actor,'restriction',v_id::text,'unrestrict',v_reason);
    perform public.admin_log_change(p_actor,p_operation,'community_restrictions',v_id::text,null,jsonb_build_object('revoked',true),p_request_id);
    return jsonb_build_object('ok',true);
  end if;

  if p_operation='community.topics' then
    return jsonb_build_object('rules',(select value from public.app_settings where key='community_rules'),
      'items',(select coalesce(jsonb_agg(jsonb_build_object('id',t.id,'name',t.name,'sort_order',t.sort_order,'is_active',t.is_active,
        'post_count',(select count(*) from public.community_posts p where p.topic_id=t.id and p.status='published'))
        order by t.sort_order,t.id),'[]') from public.community_topics t));
  end if;

  if p_operation='community.topic_save' then
    if char_length(btrim(coalesce(p_payload->>'name','')))<2 then raise exception 'name' using errcode='22023'; end if;
    if v_id is null then
      insert into public.community_topics(name,sort_order,is_active) values(btrim(p_payload->>'name'),
        coalesce((p_payload->>'sort_order')::int,0),coalesce((p_payload->>'is_active')::boolean,true)) returning id into v_id;
    else
      update public.community_topics set name=btrim(p_payload->>'name'),sort_order=coalesce((p_payload->>'sort_order')::int,sort_order),
        is_active=coalesce((p_payload->>'is_active')::boolean,is_active) where id=v_id;
      if not found then raise exception 'topic' using errcode='P0002'; end if;
    end if;
    perform public.admin_log_change(p_actor,p_operation,'community_topics',v_id::text,null,
      jsonb_build_object('name',p_payload->>'name','is_active',p_payload->>'is_active'),p_request_id);
    return jsonb_build_object('ok',true,'id',v_id);
  end if;

  if p_operation='community.rules_save' then
    if char_length(btrim(coalesce(p_payload->>'text','')))<20 or char_length(p_payload->>'text')>5000 then
      raise exception 'rules' using errcode='22023';
    end if;
    -- Tăng phiên bản: mọi thành viên phải đồng ý lại trước khi đăng hoặc tương tác.
    update public.app_settings set value=jsonb_build_object('version',coalesce((value->>'version')::int,0)+1,'text',btrim(p_payload->>'text'))
    where key='community_rules' returning (value->>'version')::int into v_days;
    perform public.admin_log_change(p_actor,p_operation,'app_settings','community_rules',null,jsonb_build_object('version',v_days),p_request_id);
    return jsonb_build_object('ok',true,'version',v_days);
  end if;

  if p_operation='community.ai_stats' then
    start_at:=coalesce((p_payload->>'from')::timestamptz,now()-interval '7 days');
    end_at:=coalesce((p_payload->>'to')::timestamptz,now()+interval '1 minute');
    return jsonb_build_object(
      'total',(select count(*) from public.community_moderation_results where created_at>=start_at and created_at<end_at),
      'by_decision',(select coalesce(jsonb_object_agg(decision,n),'{}') from (select decision,count(*) n from public.community_moderation_results
        where created_at>=start_at and created_at<end_at group by decision) d),
      'by_category',(select coalesce(jsonb_object_agg(category,n),'{}') from (select category,count(*) n from public.community_moderation_results
        where created_at>=start_at and created_at<end_at and category is not null and category<>'none' group by category) d),
      'avg_latency_ms',(select round(avg(latency_ms)) from public.community_moderation_results where created_at>=start_at and created_at<end_at and latency_ms is not null),
      'p95_latency_ms',(select percentile_disc(0.95) within group (order by latency_ms) from public.community_moderation_results
        where created_at>=start_at and created_at<end_at and latency_ms is not null),
      'pending_jobs',(select count(*) from public.community_moderation_jobs where status in ('queued','running')),
      'retrying_jobs',(select count(*) from public.community_moderation_jobs where status='queued' and attempts>0),
      'failed_jobs',(select count(*) from public.community_moderation_jobs where status='failed' and updated_at>=start_at),
      'overrides',(select coalesce(jsonb_agg(jsonb_build_object('target_type',a.target_type,'target_id',a.target_id,'action',a.action,
          'ai_decision',a.ai_decision,'new_status',a.new_status,'reason',a.reason,'actor',pr.display_name,'created_at',a.created_at) order by a.id desc),'[]')
        from (select * from public.community_actions where created_at>=start_at and created_at<end_at and ai_decision is not null
          and ((ai_decision='allow' and new_status in ('hidden','blocked')) or (ai_decision='block' and new_status='published'))
          order by id desc limit 50) a left join public.profiles pr on pr.id=a.actor_id));
  end if;

  raise exception 'operation' using errcode='22023';
end $$;

-- ---------- Quyền gọi hàm ----------
do $$ declare f text; begin
  foreach f in array array[
    'community_like_count()','community_comment_count()','community_err(int,text,text)','community_restricted(uuid,text)',
    'community_blocked(uuid,uuid)','community_notify(uuid,text,text)','community_snippet(text)',
    'community_card(public.community_posts,uuid)','community_orphans(bigint,text[])',
    'community_resolve_version(bigint,text,text,boolean)','community_resolve_comment(bigint,text,text,boolean)',
    'community_claim_jobs(int)','community_job_input(bigint)','community_apply(bigint,jsonb)','community_job_failed(bigint,text)',
    'community_purge()','community_user(text,jsonb)','community_last_ai(text,bigint)',
    'admin_execute_community(uuid,text,jsonb,text)'] loop
    execute format('revoke all on function public.%s from public, anon, authenticated', f);
  end loop;
end $$;
grant execute on function public.community_user(text,jsonb) to authenticated;
grant execute on function public.community_claim_jobs(int), public.community_job_input(bigint), public.community_apply(bigint,jsonb),
  public.community_job_failed(bigint,text), public.community_purge(), public.admin_execute_community(uuid,text,jsonb,text)
  to service_role;
commit;
