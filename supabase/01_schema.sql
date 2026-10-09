-- =====================================================================
-- NutriSnap - 01_schema.sql  (chạy ĐẦU TIÊN trong Supabase SQL Editor)
-- Tạo bảng, ràng buộc, index, hàm tìm kiếm không dấu và các trigger.
-- Kế thừa docs ERD GĐ1; các thay đổi so với mục 10.1 ghi trong docs/05_giai_doan_2.md
-- =====================================================================

-- Supabase khuyến nghị cài extension vào schema "extensions", không phải "public"
create extension if not exists unaccent with schema extensions;
create extension if not exists pg_trgm  with schema extensions;

-- ---------------------------------------------------------------------
-- Hàm tiện ích
-- ---------------------------------------------------------------------

-- unaccent() gốc là STABLE nên không dùng được trong index / cột sinh tự động.
-- Bọc lại thành IMMUTABLE (chỉ định rõ từ điển) để dùng được.
create or replace function public.normalize_text(input text)
returns text
language sql
immutable
parallel safe
strict
set search_path = ''
as $$
  select lower(trim(extensions.unaccent('extensions.unaccent'::regdictionary, input)));
$$;
comment on function public.normalize_text is 'Chuẩn hóa để tìm kiếm: bỏ dấu, chữ thường. "Phở Bò" -> "pho bo"';

-- Tự cập nhật cột updated_at khi sửa dòng
create or replace function public.set_updated_at()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  new.updated_at := now();
  return new;
end;
$$;

-- ---------------------------------------------------------------------
-- Tài khoản
-- ---------------------------------------------------------------------
create table public.profiles (
  id uuid primary key references auth.users(id) on delete cascade,
  display_name text check (char_length(display_name) <= 50),
  avatar_path text,
  role text not null default 'user'
    check (role in ('user','support','content_admin','super_admin')),
  gender text check (gender in ('male','female')),
  birth_date date check (birth_date >= date '1900-01-01'),
  height_cm numeric(5,1) check (height_cm between 100 and 250),
  weight_kg numeric(5,1) check (weight_kg between 25 and 300),
  activity_level text
    check (activity_level in ('sedentary','light','moderate','active','very_active')),
  diet_type text,
  allergies text[] not null default '{}',
  health_flags text[] not null default '{}'
    check (health_flags <@ array['pregnant','breastfeeding','chronic_condition']::text[]),
  share_images_for_training boolean not null default false,
  consent_terms_at timestamptz,
  is_locked boolean not null default false,
  locked_reason text,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  -- Khóa tài khoản thì bắt buộc có lý do (A03)
  constraint profiles_lock_reason check (not is_locked or locked_reason is not null)
);
create trigger profiles_updated_at before update on public.profiles
  for each row execute function public.set_updated_at();

create table public.goals (
  id bigint generated always as identity primary key,
  user_id uuid not null references public.profiles(id) on delete cascade,
  goal_type text not null check (goal_type in ('lose','maintain','gain','muscle')),
  target_weight_kg numeric(5,1) check (target_weight_kg between 25 and 300),
  pace_kg_per_week numeric(3,2) check (pace_kg_per_week between 0 and 1),
  bmr numeric(6,1), tdee numeric(6,1),
  daily_kcal numeric(6,1) not null check (daily_kcal between 800 and 6000),
  protein_g numeric(6,1) check (protein_g >= 0),
  carb_g numeric(6,1) check (carb_g >= 0),
  fat_g numeric(6,1) check (fat_g >= 0),
  water_ml integer check (water_ml between 0 and 10000),
  is_active boolean not null default true,
  created_at timestamptz not null default now()
);
-- Mỗi người chỉ có đúng 1 mục tiêu đang dùng; index này cũng phục vụ tra cứu theo user_id
create unique index goals_one_active on public.goals(user_id) where is_active;
create index goals_user_created on public.goals(user_id, created_at desc);

-- Tự tạo profiles khi có người dùng mới trong auth.users (đăng ký qua Supabase Auth).
-- SECURITY DEFINER: chạy với quyền chủ hàm vì người đăng ký chưa có quyền ghi profiles.
-- search_path = '' và tên đầy đủ "public.profiles" để tránh bị chèn hàm giả mạo.
create or replace function public.handle_new_user()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
  insert into public.profiles (id, display_name, consent_terms_at)
  values (
    new.id,
    left(coalesce(new.raw_user_meta_data ->> 'display_name', split_part(new.email, '@', 1)), 50),
    -- App gửi accepted_terms = true trong user metadata khi đăng ký (U01, BR02)
    case when coalesce(new.raw_user_meta_data ->> 'accepted_terms', '') = 'true' then now() end
  );
  return new;
end;
$$;

create trigger on_auth_user_created
  after insert on auth.users
  for each row execute function public.handle_new_user();

-- ---------------------------------------------------------------------
-- Thực phẩm
-- ---------------------------------------------------------------------
create table public.foods (
  id bigint generated always as identity primary key,
  name_vi text not null check (char_length(name_vi) between 1 and 120),
  name_en text,
  category text,
  kcal_100g numeric(6,1) not null check (kcal_100g between 0 and 900),
  protein_100g numeric(5,1) check (protein_100g between 0 and 100),
  carb_100g numeric(5,1) check (carb_100g between 0 and 100),
  fat_100g numeric(5,1) check (fat_100g between 0 and 100),
  fiber_100g numeric(5,1) check (fiber_100g between 0 and 100),
  sodium_mg_100g numeric(7,1) check (sodium_mg_100g >= 0),
  default_serving_g numeric(6,1) check (default_serving_g > 0),
  serving_label text,
  source text check (source in ('VN_FCT','USDA','custom')),
  image_url text,
  owner_id uuid references public.profiles(id) on delete cascade,
  created_by uuid references public.profiles(id) on delete set null,
  status text not null default 'approved' check (status in ('pending','approved','rejected')),
  reject_reason text,
  reviewed_by uuid references public.profiles(id) on delete set null,
  reviewed_at timestamptz,
  is_deleted boolean not null default false,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  -- Món chung (owner_id null) luôn ở trạng thái đã duyệt
  constraint foods_public_is_approved check (owner_id is not null or status = 'approved'),
  -- Từ chối thì phải có lý do (U09)
  constraint foods_reject_reason check (status <> 'rejected' or reject_reason is not null)
);
create trigger foods_updated_at before update on public.foods
  for each row execute function public.set_updated_at();
create index foods_owner on public.foods(owner_id) where owner_id is not null;
create index foods_pending on public.foods(created_at) where status = 'pending';
-- Không cho trùng tên giữa các món chung còn hoạt động (A04: báo trùng tên khi nhập CSV)
create unique index foods_public_name_unique on public.foods(public.normalize_text(name_vi))
  where owner_id is null and not is_deleted;

create table public.food_aliases (
  id bigint generated always as identity primary key,
  food_id bigint not null references public.foods(id) on delete cascade,
  alias text not null check (char_length(alias) between 1 and 120),
  -- Cột sinh tự động: không cần backend tự bỏ dấu, không thể bị lệch với alias
  alias_unaccent text generated always as (public.normalize_text(alias)) stored,
  unique (food_id, alias_unaccent)
);
create index food_aliases_food on public.food_aliases(food_id);
-- Index trigram: tìm gần đúng, gõ thiếu / sai chữ vẫn ra ("com tam", "pho bo")
create index food_aliases_trgm on public.food_aliases
  using gin (alias_unaccent extensions.gin_trgm_ops);

-- Tự thêm tên Việt và tên Anh của món làm alias, để chỉ cần tìm trong food_aliases
create or replace function public.sync_food_default_aliases()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
  insert into public.food_aliases (food_id, alias)
  select new.id, n
  from unnest(array[new.name_vi, new.name_en]) as n
  where n is not null and n <> ''
  on conflict (food_id, alias_unaccent) do nothing;
  return new;
end;
$$;
create trigger foods_default_aliases
  after insert or update of name_vi, name_en on public.foods
  for each row execute function public.sync_food_default_aliases();

-- Tìm món không dấu, xếp theo độ giống. SECURITY INVOKER (mặc định) nên RLS của
-- foods vẫn áp dụng: người dùng chỉ thấy món chung + món riêng của mình.
-- Gọi từ backend: supabase.rpc('search_foods', {'q': 'pho bo'})
create or replace function public.search_foods(q text, max_results int default 20)
returns setof public.foods
language sql
stable
set search_path = ''
as $$
  with nq as (select public.normalize_text(q) as v),
  matched as (
    select a.food_id, max(extensions.similarity(a.alias_unaccent, nq.v)) as score
    from public.food_aliases a, nq
    where a.alias_unaccent like '%' || nq.v || '%'
       or a.alias_unaccent operator(extensions.%) nq.v
    group by a.food_id
  )
  select f.*
  from public.foods f
  join matched m on m.food_id = f.id
  where not f.is_deleted
  order by m.score desc, f.name_vi
  limit least(greatest(max_results, 1), 50);
$$;

-- ---------------------------------------------------------------------
-- AI (đặt trước meals vì meals tham chiếu tới)
-- ---------------------------------------------------------------------
create table public.ai_requests (
  id bigint generated always as identity primary key,
  user_id uuid references public.profiles(id) on delete set null,
  kind text not null check (kind in ('recognize','chat','menu','review')),
  model text,
  is_fallback boolean not null default false,
  status text not null check (status in ('success','error','quota')),
  latency_ms int check (latency_ms >= 0),
  error text,
  created_at timestamptz not null default now()
);
-- Đếm lượt quét / tin nhắn trong ngày của một người (BR14)
create index ai_requests_user_kind_time on public.ai_requests(user_id, kind, created_at);
-- Dashboard A07: thống kê theo ngày
create index ai_requests_time on public.ai_requests(created_at);

-- ---------------------------------------------------------------------
-- Bữa ăn
-- ---------------------------------------------------------------------
create table public.meals (
  id bigint generated always as identity primary key,
  user_id uuid not null references public.profiles(id) on delete cascade,
  meal_type text not null check (meal_type in ('breakfast','lunch','dinner','snack')),
  eaten_at timestamptz not null,
  image_path text,
  ai_request_id bigint references public.ai_requests(id) on delete set null,
  total_kcal numeric(7,1) not null default 0,
  total_protein numeric(6,1) not null default 0,
  total_carb numeric(6,1) not null default 0,
  total_fat numeric(6,1) not null default 0,
  source text not null check (source in ('ai','manual')),
  note text check (char_length(note) <= 500),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
create trigger meals_updated_at before update on public.meals
  for each row execute function public.set_updated_at();
create index meals_user_eaten on public.meals(user_id, eaten_at desc);

create table public.meal_items (
  id bigint generated always as identity primary key,
  meal_id bigint not null references public.meals(id) on delete cascade,
  food_id bigint references public.foods(id) on delete set null,
  name_snapshot text not null,
  ai_label text,
  grams numeric(6,1) not null check (grams > 0 and grams <= 5000),
  kcal numeric(7,1) not null default 0 check (kcal >= 0),
  protein numeric(6,1) not null default 0 check (protein >= 0),
  carb numeric(6,1) not null default 0 check (carb >= 0),
  fat numeric(6,1) not null default 0 check (fat >= 0),
  ai_confidence numeric(3,2) check (ai_confidence between 0 and 1)
);
create index meal_items_meal on public.meal_items(meal_id);
create index meal_items_food on public.meal_items(food_id);

-- Tổng của bữa ăn luôn bằng tổng các món (nghiệm thu GĐ6), do CSDL tự tính,
-- không phụ thuộc app hay backend gửi đúng hay sai.
create or replace function public.recalc_meal_totals()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
  target_ids bigint[];
begin
  if tg_op = 'UPDATE' then
    target_ids := array[old.meal_id, new.meal_id];   -- món có thể bị chuyển sang bữa khác
  elsif tg_op = 'DELETE' then
    target_ids := array[old.meal_id];
  else
    target_ids := array[new.meal_id];
  end if;

  update public.meals m
  set total_kcal    = coalesce(s.kcal, 0),
      total_protein = coalesce(s.protein, 0),
      total_carb    = coalesce(s.carb, 0),
      total_fat     = coalesce(s.fat, 0)
  from (
    select ids.id,
           sum(mi.kcal) as kcal, sum(mi.protein) as protein,
           sum(mi.carb) as carb, sum(mi.fat) as fat
    from unnest(target_ids) as ids(id)
    left join public.meal_items mi on mi.meal_id = ids.id
    group by ids.id
  ) s
  where m.id = s.id;
  return null;
end;
$$;
create trigger meal_items_recalc_totals
  after insert or update or delete on public.meal_items
  for each row execute function public.recalc_meal_totals();

create table public.water_logs (
  id bigint generated always as identity primary key,
  user_id uuid not null references public.profiles(id) on delete cascade,
  amount_ml int not null check (amount_ml between 1 and 5000),
  logged_at timestamptz not null default now()
);
create index water_logs_user_time on public.water_logs(user_id, logged_at desc);

create table public.weight_logs (
  id bigint generated always as identity primary key,
  user_id uuid not null references public.profiles(id) on delete cascade,
  weight_kg numeric(5,1) not null check (weight_kg between 25 and 300),
  logged_at timestamptz not null default now()
);
create index weight_logs_user_time on public.weight_logs(user_id, logged_at desc);

create table public.ai_feedback (
  id bigint generated always as identity primary key,
  user_id uuid references public.profiles(id) on delete set null,
  meal_id bigint references public.meals(id) on delete set null,
  ai_request_id bigint references public.ai_requests(id) on delete set null,
  image_path text,
  ai_label text, correct_label text,
  note text check (char_length(note) <= 500),
  can_use_for_training boolean not null default false,
  status text not null default 'pending' check (status in ('pending','accepted','rejected')),
  reviewed_by uuid references public.profiles(id) on delete set null,
  reviewed_at timestamptz,
  created_at timestamptz not null default now()
);
create index ai_feedback_status_time on public.ai_feedback(status, created_at);
create index ai_feedback_user on public.ai_feedback(user_id);

create table public.chat_messages (
  id bigint generated always as identity primary key,
  user_id uuid not null references public.profiles(id) on delete cascade,
  role text not null check (role in ('user','assistant')),
  content text not null check (char_length(content) <= 8000),
  is_reported boolean not null default false,
  report_reason text,
  created_at timestamptz not null default now()
);
create index chat_messages_user_time on public.chat_messages(user_id, created_at desc);
create index chat_messages_reported on public.chat_messages(created_at) where is_reported;

create table public.ai_reviews (
  id bigint generated always as identity primary key,
  user_id uuid not null references public.profiles(id) on delete cascade,
  period text not null check (period in ('day','week')),
  period_start date not null,
  content text not null,
  created_at timestamptz not null default now(),
  unique (user_id, period, period_start)
);

-- ---------------------------------------------------------------------
-- Hỗ trợ, nội dung, hệ thống
-- ---------------------------------------------------------------------
create table public.support_tickets (
  id bigint generated always as identity primary key,
  user_id uuid references public.profiles(id) on delete set null,
  type text not null check (type in ('bug','feedback','data_export','data_deletion')),
  content text not null check (char_length(content) <= 2000),
  status text not null default 'open' check (status in ('open','in_progress','done')),
  admin_reply text,
  handled_by uuid references public.profiles(id) on delete set null,
  created_at timestamptz not null default now(),
  resolved_at timestamptz,
  constraint support_tickets_done_time check (status <> 'done' or resolved_at is not null)
);
create index support_tickets_status_time on public.support_tickets(status, created_at);
create index support_tickets_user on public.support_tickets(user_id);

create table public.notifications (
  id bigint generated always as identity primary key,
  title text not null, body text,
  target text,
  scheduled_at timestamptz, sent_at timestamptz,
  created_by uuid references public.profiles(id) on delete set null
);

create table public.user_notifications (
  id bigint generated always as identity primary key,
  user_id uuid not null references public.profiles(id) on delete cascade,
  notification_id bigint references public.notifications(id) on delete set null,
  title text not null, body text,
  read_at timestamptz,
  created_at timestamptz not null default now()
);
create index user_notifications_user_time on public.user_notifications(user_id, created_at desc);

create table public.articles (
  id bigint generated always as identity primary key,
  title text not null, body text,
  category text not null default 'article' check (category in ('article','faq','menu')),
  status text not null default 'draft' check (status in ('draft','published','hidden')),
  created_by uuid references public.profiles(id) on delete set null,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
create trigger articles_updated_at before update on public.articles
  for each row execute function public.set_updated_at();
create index articles_published on public.articles(category, created_at desc) where status = 'published';

create table public.audit_logs (
  id bigint generated always as identity primary key,
  actor_id uuid references public.profiles(id) on delete set null,
  action text not null,
  entity text, entity_id text,
  before jsonb, after jsonb,
  ip text,
  created_at timestamptz not null default now()
);
create index audit_logs_time on public.audit_logs(created_at desc);
create index audit_logs_actor on public.audit_logs(actor_id, created_at desc);

-- Log chỉ được thêm, không được sửa / xóa, kể cả bằng khóa secret (A12, BR19).
-- Ngoại lệ duy nhất: ON DELETE SET NULL khi xóa tài khoản admin (chỉ đổi actor_id).
create or replace function public.prevent_audit_log_change()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if tg_op = 'UPDATE'
     and old.actor_id is not null and new.actor_id is null
     and (to_jsonb(old) - 'actor_id') = (to_jsonb(new) - 'actor_id') then
    return new;
  end if;
  raise exception 'audit_logs không được sửa hoặc xóa';
end;
$$;
create trigger audit_logs_immutable
  before update or delete on public.audit_logs
  for each row execute function public.prevent_audit_log_change();

create table public.app_settings (
  key text primary key,
  value jsonb not null,
  updated_at timestamptz not null default now()
);
create trigger app_settings_updated_at before update on public.app_settings
  for each row execute function public.set_updated_at();

-- Giá trị mặc định của các hằng số nghiệp vụ (BR08, BR14), admin chỉnh ở A13
insert into public.app_settings (key, value) values
  ('min_kcal',            '{"male": 1500, "female": 1200}'),
  ('daily_scan_limit',    '20'),
  ('daily_chat_limit',    '30'),
  ('chatbot_enabled',     'true'),
  ('gemini_model',        '"gemini-2.5-flash-lite"'),
  ('min_app_version',     '"1.0"'),
  ('maintenance_mode',    'false')
on conflict (key) do nothing;
