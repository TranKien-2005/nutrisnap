-- =====================================================================
-- NutriSnap - 09_gd8.sql  (GĐ8A: chatbot, gợi ý thực đơn, nhận xét tự động)
-- Chạy SAU 01-08 trong SQL Editor. CHẠY LẠI NHIỀU LẦN ĐƯỢC (idempotent). Hoàn tác: cuối file.
-- Lý do từng thay đổi: docs/14_giai_doan_8a.md mục 14.3.
-- Giữ nguyên tên bảng / cột của tài liệu thiết kế; chỉ THÊM cột / bảng.
-- =====================================================================
begin;

-- ---------------------------------------------------------------------
-- 1. Thành phần dễ gây dị ứng / không hợp chế độ ăn của món (U16, U18)
--    Bảng foods chưa có thông tin này. Mảng mã cố định để backend so khớp chính xác
--    (không so chuỗi tự do). Script backend/scripts/tag_foods.py điền cho món chung; admin sửa ở GĐ9.
-- ---------------------------------------------------------------------
alter table public.foods add column if not exists ingredient_tags text[] not null default '{}';

do $$
begin
  if not exists (select 1 from pg_constraint where conname = 'foods_ingredient_tags_valid') then
    alter table public.foods add constraint foods_ingredient_tags_valid check (
      ingredient_tags <@ array['meat','poultry','fish','shellfish','egg','milk','peanut',
                               'tree_nut','soy','gluten','sesame']::text[]);
  end if;
end $$;

-- ---------------------------------------------------------------------
-- 2. chat_messages: ghi lại cờ an toàn của câu trả lời (để admin xem khi có báo cáo, A08)
--    Ví dụ: {mode:risk, eating_disorder} hoặc {below_min_kcal} (hậu kiểm đã thay câu trả lời).
--    Quyền SELECT cấp theo bảng (02_rls.sql) nên người dùng đọc được cột mới của chính mình;
--    KHÔNG cấp INSERT: chỉ backend ghi (người dùng không tự tạo "câu trả lời của chatbot").
-- ---------------------------------------------------------------------
alter table public.chat_messages add column if not exists flags text[] not null default '{}';

-- ---------------------------------------------------------------------
-- 3. ai_reviews (đã có ở 01_schema.sql, U17): thêm cột cache
--    data_hash: băm số liệu tổng hợp lúc tạo -> biết nhận xét đã cũ khi nhật ký thay đổi
--    payload  : {good:[], attention:[], suggestion:""} để app hiển thị theo mục
--    source   : 'ai' | 'rule' (AI lỗi / hết hạn mức thì dùng nhận xét theo quy tắc)
--    refresh_count: số lần người dùng bấm "làm mới" (giới hạn để tiết kiệm hạn mức)
-- ---------------------------------------------------------------------
alter table public.ai_reviews add column if not exists data_hash text;
alter table public.ai_reviews add column if not exists payload jsonb;
alter table public.ai_reviews add column if not exists source text not null default 'ai';
alter table public.ai_reviews add column if not exists model text;
alter table public.ai_reviews add column if not exists refresh_count int not null default 0;
alter table public.ai_reviews add column if not exists generated_at timestamptz not null default now();

do $$
begin
  if not exists (select 1 from pg_constraint where conname = 'ai_reviews_source_valid') then
    alter table public.ai_reviews add constraint ai_reviews_source_valid check (source in ('ai','rule'));
  end if;
end $$;

-- ---------------------------------------------------------------------
-- 4. menu_plans: thực đơn đã tạo (U16). Lưu để mở lại không phải gọi AI.
--    days chứa số liệu DO BACKEND TÍNH từ bảng foods tại thời điểm tạo.
--    request_hash: cùng yêu cầu trong cùng ngày -> trả lại thực đơn cũ (không gọi AI).
--    added: các bữa đã "thêm vào nhật ký" [{day_index, meal_type, meal_id, at}].
-- ---------------------------------------------------------------------
create table if not exists public.menu_plans (
  id bigint generated always as identity primary key,
  user_id uuid not null references public.profiles(id) on delete cascade,
  request jsonb not null,
  request_hash text not null,
  start_date date not null,
  days_count int not null check (days_count in (1, 7)),
  target jsonb not null,
  days jsonb not null,
  warnings jsonb not null default '[]',
  notes jsonb not null default '[]',
  off_target boolean not null default false,
  added jsonb not null default '[]',
  model text,
  ai_attempts int not null default 0,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
create index if not exists menu_plans_user_time on public.menu_plans(user_id, created_at desc);
create index if not exists menu_plans_user_hash on public.menu_plans(user_id, request_hash, created_at desc);

drop trigger if exists menu_plans_updated_at on public.menu_plans;
create trigger menu_plans_updated_at before update on public.menu_plans
  for each row execute function public.set_updated_at();

alter table public.menu_plans enable row level security;
-- Người dùng chỉ ĐỌC và XÓA thực đơn của mình; tạo / sửa (đổi món, thêm vào nhật ký) đi qua backend
-- để số liệu luôn do backend tính (người dùng không tự ghi số calo giả vào thực đơn).
grant select, delete on public.menu_plans to authenticated;
grant select, insert, update, delete on public.menu_plans to service_role;

drop policy if exists menu_plans_select_own on public.menu_plans;
create policy menu_plans_select_own on public.menu_plans
  for select to authenticated using (user_id = (select auth.uid()));
drop policy if exists menu_plans_delete_own on public.menu_plans;
create policy menu_plans_delete_own on public.menu_plans
  for delete to authenticated using (user_id = (select auth.uid()));
-- Tài khoản bị khóa không truy cập được (giống các bảng khác, 02_rls.sql mục 10)
drop policy if exists menu_plans_active_user_only on public.menu_plans;
create policy menu_plans_active_user_only on public.menu_plans as restrictive for all to authenticated
  using ((select public.is_active_user())) with check ((select public.is_active_user()));

-- ---------------------------------------------------------------------
-- 5. Index đếm lượt dùng AI trong ngày của toàn hệ thống (ngân sách 500 lượt / ngày của dự án Gemini)
-- ---------------------------------------------------------------------
create index if not exists ai_requests_kind_time on public.ai_requests(kind, created_at);

-- ---------------------------------------------------------------------
-- 6. Hằng số (admin chỉnh ở GĐ9: A08 chatbot, A13 hệ thống). Không ghi đè giá trị admin đã sửa.
--    System prompt và chủ đề cần từ chối KHÔNG chèn ở đây: code có giá trị mặc định
--    (backend/app/services/chat_service.py); admin thêm khóa chat_system_prompt / chat_refuse_topics
--    khi muốn đổi. Phần quy tắc bảo mật cố định luôn được backend nối thêm, admin không xóa được.
--    crisis_support: chỉ ghi số đã xác minh là tổng đài quốc gia (115, 111); admin thêm số khác sau khi kiểm tra.
-- ---------------------------------------------------------------------
insert into public.app_settings (key, value) values
  ('chat_history_turns',        '4'),     -- số lượt hỏi-đáp gần nhất gửi kèm (4 lượt = 8 tin)
  ('chat_max_chars',            '1000'),  -- độ dài tối đa 1 tin nhắn
  ('menu_daily_limit',          '6'),     -- lượt gọi AI cho thực đơn / người / ngày (1 thực đơn = 1–2 lượt)
  ('menu_kcal_tolerance_pct',   '10'),    -- tổng calo ngày trong ±10% mục tiêu (giống goal_tolerance_pct)
  ('menu_max_ai_attempts',      '2'),     -- số lần gọi AI tối đa cho 1 thực đơn (1 lần + 1 lần sửa)
  ('insight_refresh_limit',     '3'),     -- số lần làm mới 1 nhận xét
  ('insight_min_refresh_minutes','10'),   -- khoảng cách tối thiểu giữa 2 lần làm mới
  ('ai_daily_budget',           '450'),   -- tổng lượt gọi AI / ngày của cả hệ thống (chừa 50 trong 500 RPD)
  ('crisis_support', '{"lines": [
      {"name": "Cấp cứu y tế", "number": "115", "note": "khi có nguy hiểm đến tính mạng, 24/7"},
      {"name": "Tổng đài quốc gia bảo vệ trẻ em", "number": "111", "note": "miễn phí, 24/7, cho người dưới 18 tuổi"}],
    "extra": "Bạn cũng có thể đến cơ sở y tế gần nhất, hoặc nói ngay với một người thân bạn tin tưởng."}')
on conflict (key) do nothing;

commit;

-- =====================================================================
-- HOÀN TÁC (chạy trong SQL Editor):
-- begin;
--   drop table if exists public.menu_plans;
--   drop index if exists public.ai_requests_kind_time;
--   alter table public.ai_reviews drop constraint if exists ai_reviews_source_valid;
--   alter table public.ai_reviews drop column if exists data_hash, drop column if exists payload,
--     drop column if exists source, drop column if exists model, drop column if exists refresh_count,
--     drop column if exists generated_at;
--   alter table public.chat_messages drop column if exists flags;
--   alter table public.foods drop constraint if exists foods_ingredient_tags_valid;
--   alter table public.foods drop column if exists ingredient_tags;
--   delete from public.app_settings where key in ('chat_history_turns','chat_max_chars','menu_daily_limit',
--     'menu_kcal_tolerance_pct','menu_max_ai_attempts','insight_refresh_limit','insight_min_refresh_minutes',
--     'ai_daily_budget','crisis_support');
-- commit;
-- =====================================================================
