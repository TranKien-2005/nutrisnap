-- =====================================================================
-- NutriSnap - 07_gd6.sql  (GĐ6A: nhật ký, nhập tay, món tự tạo / đề xuất)
-- Chạy SAU 01-06 trong SQL Editor. CHẠY LẠI NHIỀU LẦN ĐƯỢC (idempotent):
-- mọi câu đều dùng IF NOT EXISTS / CREATE OR REPLACE / DROP ... IF EXISTS.
-- Lý do từng thay đổi: docs/10_giai_doan_6a.md mục 10.2. Cách hoàn tác: cuối file.
-- =====================================================================
begin;

-- ---------------------------------------------------------------------
-- 1. meal_items.is_manual: đánh dấu RÕ món có số liệu do người dùng tự nhập
--    (món không có trong CSDL, hoặc món trong CSDL nhưng chưa có số liệu).
--    Trước đây chỉ suy ra được qua food_id null -> sai với món no_data có food_id.
-- ---------------------------------------------------------------------
alter table public.meal_items add column if not exists is_manual boolean not null default false;

-- Dữ liệu cũ: món không có food_id, hoặc gắn với món chưa có số liệu, là nhập tay
update public.meal_items mi
set is_manual = true
where not mi.is_manual
  and (mi.food_id is null
       or exists (select 1 from public.foods f where f.id = mi.food_id and f.kcal_100g is null));

grant insert (is_manual) on public.meal_items to authenticated;
grant update (is_manual, ai_label, ai_confidence) on public.meal_items to authenticated;

-- ---------------------------------------------------------------------
-- 2. foods.suggested_at: phân biệt "món riêng" và "đề xuất đưa vào CSDL chung" (U09).
--    Cả hai đều là owner_id = người tạo. Đề xuất: suggested_at có giá trị, status pending.
--    Khi admin duyệt (GĐ9) trạng thái chuyển approved nhưng vẫn biết đó từng là đề xuất.
--    source_ref: người đề xuất ghi nguồn số liệu (bao bì, website...) để admin kiểm tra.
-- ---------------------------------------------------------------------
alter table public.foods add column if not exists suggested_at timestamptz;
create index if not exists foods_owner_created on public.foods(owner_id, created_at desc)
  where owner_id is not null;
grant insert (suggested_at, source_ref) on public.foods to authenticated;

-- ---------------------------------------------------------------------
-- 3. food_servings: nhiều khẩu phần cho một món (U08: chén, tô, đĩa...).
--    foods.default_serving_g / serving_label chỉ chứa ĐƯỢC MỘT khẩu phần nên không đủ.
--    "100 g" không lưu ở đây: API luôn tự thêm.
-- ---------------------------------------------------------------------
create table if not exists public.food_servings (
  id bigint generated always as identity primary key,
  food_id bigint not null references public.foods(id) on delete cascade,
  label text not null check (char_length(label) between 1 and 40),   -- '1 chén', '1 tô lớn'
  grams numeric(6,1) not null check (grams > 0 and grams <= 5000),
  sort_order smallint not null default 0,
  unique (food_id, label)
);
create index if not exists food_servings_food on public.food_servings(food_id);

alter table public.food_servings enable row level security;
grant select on public.food_servings to authenticated;
grant insert (food_id, label, grams, sort_order), update (label, grams, sort_order), delete
  on public.food_servings to authenticated;
grant all on public.food_servings to service_role;

-- Thấy khẩu phần của món mình được phép thấy (câu con trên foods chịu RLS của foods)
drop policy if exists food_servings_select on public.food_servings;
create policy food_servings_select on public.food_servings
  for select to authenticated
  using (exists (select 1 from public.foods f where f.id = food_id));

-- Chỉ thêm / sửa / xóa khẩu phần cho món riêng của mình; món chung do admin (service_role)
drop policy if exists food_servings_write_own on public.food_servings;
create policy food_servings_write_own on public.food_servings
  for all to authenticated
  using (exists (select 1 from public.foods f where f.id = food_id and f.owner_id = (select auth.uid())))
  with check (exists (select 1 from public.foods f where f.id = food_id and f.owner_id = (select auth.uid())));

drop policy if exists food_servings_active_user_only on public.food_servings;
create policy food_servings_active_user_only on public.food_servings
  as restrictive for all to authenticated
  using ((select public.is_active_user())) with check ((select public.is_active_user()));

-- ---------------------------------------------------------------------
-- 4. replace_meal_items: thay TOÀN BỘ món của một bữa trong MỘT transaction (PUT /meals/{id}).
--    Xóa rồi thêm trong cùng hàm: lỗi ở bước thêm thì hoàn tác cả bước xóa, không bao giờ
--    còn bữa ăn mất món. SECURITY INVOKER (mặc định): RLS của meal_items vẫn áp dụng,
--    người dùng không thay được món trong bữa của người khác.
--    Dinh dưỡng trong p_items do BACKEND tính (từ foods hoặc số nhập tay), trigger
--    recalc_meal_totals cộng lại tổng của bữa.
-- ---------------------------------------------------------------------
create or replace function public.replace_meal_items(p_meal_id bigint, p_items jsonb)
returns setof public.meal_items
language plpgsql
set search_path = ''
as $$
begin
  if not exists (select 1 from public.meals m where m.id = p_meal_id) then
    raise exception 'meal % not found', p_meal_id using errcode = 'P0002';
  end if;
  if jsonb_typeof(p_items) <> 'array' or jsonb_array_length(p_items) = 0 then
    raise exception 'items must be a non-empty array' using errcode = '22023';
  end if;

  delete from public.meal_items where meal_id = p_meal_id;

  return query
  insert into public.meal_items (meal_id, food_id, name_snapshot, ai_label, grams,
                                 kcal, protein, carb, fat, ai_confidence, is_manual)
  select p_meal_id, x.food_id, x.name_snapshot, x.ai_label, x.grams,
         x.kcal, x.protein, x.carb, x.fat, x.ai_confidence, coalesce(x.is_manual, false)
  from jsonb_to_recordset(p_items) as x(
         food_id bigint, name_snapshot text, ai_label text, grams numeric,
         kcal numeric, protein numeric, carb numeric, fat numeric,
         ai_confidence numeric, is_manual boolean)
  returning *;
end;
$$;

revoke execute on function public.replace_meal_items(bigint, jsonb) from public, anon;
grant execute on function public.replace_meal_items(bigint, jsonb) to authenticated, service_role;

commit;

-- =====================================================================
-- HOÀN TÁC (chạy tay nếu cần quay lại trạng thái trước GĐ6A):
-- begin;
--   drop function if exists public.replace_meal_items(bigint, jsonb);
--   drop table if exists public.food_servings;
--   drop index if exists public.foods_owner_created;
--   alter table public.foods drop column if exists suggested_at;
--   alter table public.meal_items drop column if exists is_manual;
-- commit;
-- (Quyền theo cột tự mất khi xóa cột. Hoàn tác làm mất dấu "nhập tay" và khẩu phần đã thêm.)
-- =====================================================================
