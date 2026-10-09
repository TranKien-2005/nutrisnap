-- =====================================================================
-- NutriSnap - 02_rls.sql  (chạy SAU 01_schema.sql)
-- Phân quyền 2 lớp:
--   Lớp 1 - GRANT theo bảng / cột: vai trò được phép đụng tới bảng, cột nào.
--   Lớp 2 - RLS policy: trong bảng đó, được đụng tới DÒNG nào.
-- Vai trò Postgres trên Supabase:
--   anon          : chưa đăng nhập  -> không truy cập bảng nào
--   authenticated : đã đăng nhập    -> chỉ dữ liệu của mình
--   service_role  : khóa secret ở backend -> bỏ qua RLS (dùng cho thao tác admin)
-- Dùng (select auth.uid()) thay vì auth.uid() để Postgres chỉ tính một lần mỗi câu
-- truy vấn (khuyến nghị hiệu năng của Supabase).
-- =====================================================================

-- ---------------------------------------------------------------------
-- 0. Thu hồi quyền mặc định, cấp lại tối thiểu
-- ---------------------------------------------------------------------
revoke all on all tables    in schema public from anon, authenticated;
revoke all on all sequences in schema public from anon, authenticated;
revoke execute on all functions in schema public from public, anon, authenticated;

-- Bảng tạo sau này cũng không tự cấp quyền cho anon / authenticated
alter default privileges in schema public revoke all on tables    from anon, authenticated;
alter default privileges in schema public revoke all on sequences from anon, authenticated;
alter default privileges in schema public revoke execute on functions from public, anon, authenticated;

-- service_role (khóa secret của backend) BỎ QUA RLS nhưng KHÔNG bỏ qua GRANT.
-- Dự án tạo từ 30/05/2026 không còn tự cấp quyền trên bảng mới (kể cả cho service_role),
-- nên phải cấp rõ ràng, nếu không backend sẽ gặp lỗi "permission denied".
grant usage on schema public to service_role;
grant select, insert, update, delete on all tables in schema public to service_role;
grant usage, select on all sequences in schema public to service_role;
grant execute on all functions in schema public to service_role;
alter default privileges in schema public grant select, insert, update, delete on tables to service_role;
alter default privileges in schema public grant usage, select on sequences to service_role;
alter default privileges in schema public grant execute on functions to service_role;

-- Hàm được phép gọi qua API
grant usage on schema public to authenticated;
grant execute on function public.search_foods(text, int) to authenticated;
grant execute on function public.normalize_text(text)     to authenticated;

-- Bật RLS cho TẤT CẢ bảng (bảng bật RLS mà không có policy = từ chối mọi dòng)
do $$
declare t record;
begin
  for t in select tablename from pg_tables where schemaname = 'public' loop
    execute format('alter table public.%I enable row level security', t.tablename);
  end loop;
end $$;

-- Tài khoản bị admin khóa: chặn ở cả backend lẫn CSDL (phòng khi token cũ còn hạn)
create or replace function public.is_active_user()
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select exists (
    select 1 from public.profiles
    where id = (select auth.uid()) and not is_locked
  );
$$;
grant execute on function public.is_active_user() to authenticated;

-- ---------------------------------------------------------------------
-- 1. profiles: xem / sửa hồ sơ của mình; KHÔNG sửa được role, is_locked
--    (profiles do trigger tạo, xóa tài khoản đi qua backend)
-- ---------------------------------------------------------------------
grant select on public.profiles to authenticated;
grant update (display_name, avatar_path, gender, birth_date, height_cm, weight_kg,
              activity_level, diet_type, allergies, health_flags,
              share_images_for_training)
  on public.profiles to authenticated;

create policy profiles_select_own on public.profiles
  for select to authenticated
  using (id = (select auth.uid()));

create policy profiles_update_own on public.profiles
  for update to authenticated
  using (id = (select auth.uid()))
  with check (id = (select auth.uid())
              -- ảnh đại diện phải nằm trong thư mục của chính mình
              and (avatar_path is null or avatar_path like (select auth.uid())::text || '/%'));

-- ---------------------------------------------------------------------
-- 2. goals: mục tiêu của mình; chỉ được đổi cờ is_active (giữ lịch sử)
-- ---------------------------------------------------------------------
grant select on public.goals to authenticated;
grant insert (user_id, goal_type, target_weight_kg, pace_kg_per_week, bmr, tdee,
              daily_kcal, protein_g, carb_g, fat_g, water_ml, is_active)
  on public.goals to authenticated;
grant update (is_active) on public.goals to authenticated;

create policy goals_select_own on public.goals
  for select to authenticated using (user_id = (select auth.uid()));
create policy goals_insert_own on public.goals
  for insert to authenticated with check (user_id = (select auth.uid()));
create policy goals_update_own on public.goals
  for update to authenticated
  using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()));

-- ---------------------------------------------------------------------
-- 3. foods: món chung (đã duyệt, chưa xóa) ai cũng đọc; món riêng chỉ chủ sở hữu.
--    Người dùng chỉ tạo được món riêng / đề xuất (U09); duyệt, đưa thành món chung
--    là việc của admin qua backend.
-- ---------------------------------------------------------------------
grant select on public.foods to authenticated;
grant insert (name_vi, name_en, category, kcal_100g, protein_100g, carb_100g, fat_100g,
              fiber_100g, sodium_mg_100g, default_serving_g, serving_label, source,
              owner_id, created_by, status)
  on public.foods to authenticated;
grant update (name_vi, name_en, category, kcal_100g, protein_100g, carb_100g, fat_100g,
              fiber_100g, sodium_mg_100g, default_serving_g, serving_label, is_deleted)
  on public.foods to authenticated;
grant delete on public.foods to authenticated;

create policy foods_select on public.foods
  for select to authenticated
  using ((owner_id is null and status = 'approved' and not is_deleted)
         or owner_id = (select auth.uid()));

create policy foods_insert_own on public.foods
  for insert to authenticated
  with check (owner_id = (select auth.uid())
              and created_by = (select auth.uid())
              and source = 'custom'
              and status in ('approved', 'pending'));   -- 'approved' = món riêng, 'pending' = đề xuất

create policy foods_update_own on public.foods
  for update to authenticated
  using (owner_id = (select auth.uid()))
  with check (owner_id = (select auth.uid()));

create policy foods_delete_own on public.foods
  for delete to authenticated
  using (owner_id = (select auth.uid()));

-- ---------------------------------------------------------------------
-- 4. food_aliases: đọc alias của món mình nhìn thấy; thêm / xóa alias món riêng
-- ---------------------------------------------------------------------
grant select on public.food_aliases to authenticated;
grant insert (food_id, alias) on public.food_aliases to authenticated;
grant delete on public.food_aliases to authenticated;

-- Câu con trên foods cũng chịu RLS của foods, nên chỉ thấy alias của món được phép thấy
create policy food_aliases_select on public.food_aliases
  for select to authenticated
  using (exists (select 1 from public.foods f where f.id = food_id));

create policy food_aliases_insert_own on public.food_aliases
  for insert to authenticated
  with check (exists (select 1 from public.foods f
                      where f.id = food_id and f.owner_id = (select auth.uid())));

create policy food_aliases_delete_own on public.food_aliases
  for delete to authenticated
  using (exists (select 1 from public.foods f
                 where f.id = food_id and f.owner_id = (select auth.uid())));

-- ---------------------------------------------------------------------
-- 5. meals: toàn quyền trên bữa ăn của mình. Cột total_* chỉ trigger được ghi.
-- ---------------------------------------------------------------------
grant select, delete on public.meals to authenticated;
grant insert (user_id, meal_type, eaten_at, image_path, ai_request_id, source, note)
  on public.meals to authenticated;
grant update (meal_type, eaten_at, image_path, note) on public.meals to authenticated;

create policy meals_select_own on public.meals
  for select to authenticated using (user_id = (select auth.uid()));

-- image_path phải nằm trong thư mục của mình: chặn việc trỏ tới ảnh người khác
-- rồi nhờ backend cấp signed URL. ai_request_id phải là lượt gọi AI của mình.
create policy meals_insert_own on public.meals
  for insert to authenticated
  with check (user_id = (select auth.uid())
              and (image_path is null or image_path like (select auth.uid())::text || '/%')
              and (ai_request_id is null or exists (
                     select 1 from public.ai_requests r
                     where r.id = ai_request_id and r.user_id = (select auth.uid()))));

create policy meals_update_own on public.meals
  for update to authenticated
  using (user_id = (select auth.uid()))
  with check (user_id = (select auth.uid())
              and (image_path is null or image_path like (select auth.uid())::text || '/%'));

create policy meals_delete_own on public.meals
  for delete to authenticated using (user_id = (select auth.uid()));

-- ---------------------------------------------------------------------
-- 6. meal_items: không có cột user_id -> kiểm tra qua bữa ăn cha
-- ---------------------------------------------------------------------
grant select, delete on public.meal_items to authenticated;
grant insert (meal_id, food_id, name_snapshot, ai_label, grams, kcal, protein, carb, fat, ai_confidence)
  on public.meal_items to authenticated;
grant update (food_id, name_snapshot, grams, kcal, protein, carb, fat)
  on public.meal_items to authenticated;

create policy meal_items_select_own on public.meal_items
  for select to authenticated
  using (exists (select 1 from public.meals m
                 where m.id = meal_id and m.user_id = (select auth.uid())));

-- food_id phải là món mình nhìn thấy (không gắn được món riêng của người khác)
create policy meal_items_insert_own on public.meal_items
  for insert to authenticated
  with check (exists (select 1 from public.meals m
                      where m.id = meal_id and m.user_id = (select auth.uid()))
              and (food_id is null or exists (select 1 from public.foods f where f.id = food_id)));

create policy meal_items_update_own on public.meal_items
  for update to authenticated
  using (exists (select 1 from public.meals m
                 where m.id = meal_id and m.user_id = (select auth.uid())))
  with check (food_id is null or exists (select 1 from public.foods f where f.id = food_id));

create policy meal_items_delete_own on public.meal_items
  for delete to authenticated
  using (exists (select 1 from public.meals m
                 where m.id = meal_id and m.user_id = (select auth.uid())));

-- ---------------------------------------------------------------------
-- 7. water_logs, weight_logs: toàn quyền trên dữ liệu của mình
-- ---------------------------------------------------------------------
grant select, delete on public.water_logs, public.weight_logs to authenticated;
grant insert (user_id, amount_ml, logged_at) on public.water_logs  to authenticated;
grant update (amount_ml, logged_at)          on public.water_logs  to authenticated;
grant insert (user_id, weight_kg, logged_at) on public.weight_logs to authenticated;
grant update (weight_kg, logged_at)          on public.weight_logs to authenticated;

create policy water_logs_own on public.water_logs
  for all to authenticated
  using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()));
create policy weight_logs_own on public.weight_logs
  for all to authenticated
  using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()));

-- ---------------------------------------------------------------------
-- 8. Dữ liệu do backend sinh ra (gọi AI): người dùng chỉ ĐỌC của mình.
--    Backend ghi bằng khóa secret, nên người dùng không thể tự tạo
--    "câu trả lời của chatbot" hay lượt gọi AI giả.
-- ---------------------------------------------------------------------
grant select on public.ai_requests, public.ai_feedback, public.ai_reviews to authenticated;

create policy ai_requests_select_own on public.ai_requests
  for select to authenticated using (user_id = (select auth.uid()));
create policy ai_feedback_select_own on public.ai_feedback
  for select to authenticated using (user_id = (select auth.uid()));
create policy ai_reviews_select_own on public.ai_reviews
  for select to authenticated using (user_id = (select auth.uid()));

-- chat_messages: đọc, xóa lịch sử của mình (U15), báo cáo tin nhắn (A08)
grant select, delete on public.chat_messages to authenticated;
grant update (is_reported, report_reason) on public.chat_messages to authenticated;

create policy chat_messages_select_own on public.chat_messages
  for select to authenticated using (user_id = (select auth.uid()));
create policy chat_messages_update_own on public.chat_messages
  for update to authenticated
  using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()));
create policy chat_messages_delete_own on public.chat_messages
  for delete to authenticated using (user_id = (select auth.uid()));

-- ---------------------------------------------------------------------
-- 9. Hỗ trợ, thông báo, nội dung
-- ---------------------------------------------------------------------
grant select on public.support_tickets to authenticated;
grant insert (user_id, type, content) on public.support_tickets to authenticated;

create policy support_tickets_select_own on public.support_tickets
  for select to authenticated using (user_id = (select auth.uid()));
create policy support_tickets_insert_own on public.support_tickets
  for insert to authenticated with check (user_id = (select auth.uid()));

grant select on public.user_notifications to authenticated;
grant update (read_at) on public.user_notifications to authenticated;

create policy user_notifications_select_own on public.user_notifications
  for select to authenticated using (user_id = (select auth.uid()));
create policy user_notifications_update_own on public.user_notifications
  for update to authenticated
  using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()));

-- Bài viết đã đăng: mọi người dùng đăng nhập đều đọc được
grant select on public.articles to authenticated;
create policy articles_select_published on public.articles
  for select to authenticated using (status = 'published');

-- notifications, audit_logs, app_settings: KHÔNG cấp quyền, không có policy.
-- Chỉ backend (service_role) đọc / ghi.

-- ---------------------------------------------------------------------
-- 10. Policy RESTRICTIVE: tài khoản bị khóa không truy cập được bảng nào
--     (RESTRICTIVE được AND với các policy trên, không phải OR)
-- ---------------------------------------------------------------------
do $$
declare t text;
begin
  foreach t in array array['goals','foods','food_aliases','meals','meal_items',
                           'water_logs','weight_logs','ai_requests','ai_feedback',
                           'ai_reviews','chat_messages','support_tickets',
                           'user_notifications','articles']
  loop
    execute format(
      'create policy %I on public.%I as restrictive for all to authenticated
         using ((select public.is_active_user())) with check ((select public.is_active_user()))',
      t || '_active_user_only', t);
  end loop;
end $$;
