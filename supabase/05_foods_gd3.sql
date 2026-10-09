-- =====================================================================
-- NutriSnap - 05_foods_gd3.sql  (GĐ3, chạy SAU 01-03 trong SQL Editor, chạy 1 lần)
-- Bổ sung cho dữ liệu thực phẩm:
--   1. Cột mới cho foods: code, food_kind, source_ref, needs_verification
--   2. Bảng food_dataset_labels: ánh xạ nhãn dataset (30VNFoods, VinaFood21) -> foods
--   3. Hàm search_foods mới: xếp hạng 4 bậc, phân trang
-- Lý do từng thay đổi: docs/06_giai_doan_3.md mục 6.2
-- Bọc trong transaction: lỗi ở bất kỳ câu nào thì hoàn tác toàn bộ
-- =====================================================================
begin;

-- ---------------------------------------------------------------------
-- 1. Cột mới cho foods
-- ---------------------------------------------------------------------
alter table public.foods
  -- Khóa ổn định, không dấu, để script nhập CSV chạy nhiều lần không tạo trùng
  -- (upsert theo code) và để ánh xạ nhãn dataset. Ví dụ: 'pho-bo', 'com-tam-suon'.
  add column code text,
  -- Phân biệt món chế biến (phụ thuộc công thức) với nguyên liệu thô / đồ uống
  add column food_kind text not null default 'dish'
    check (food_kind in ('dish','ingredient','drink','snack')),
  -- Trích dẫn cụ thể: 'USDA FDC 168878 (SR Legacy)', 'Bảng TPTP VN 2007, tr. 45'
  add column source_ref text,
  -- true = số liệu dinh dưỡng chưa có / chưa xác minh từ nguồn chính thống
  add column needs_verification boolean not null default false;

alter table public.foods
  add constraint foods_code_key unique (code),
  add constraint foods_code_format check (code ~ '^[a-z0-9]+(-[a-z0-9]+)*$');

-- Món chưa có số liệu vẫn phải có trong foods (để mọi nhãn nhận diện đều có bản ghi),
-- nên kcal_100g được phép trống, NHƯNG chỉ khi đã đánh dấu cần xác minh.
alter table public.foods alter column kcal_100g drop not null;
alter table public.foods
  add constraint foods_kcal_or_unverified check (needs_verification or kcal_100g is not null),
  -- Món chung (do admin / script nhập) bắt buộc ghi nguồn cụ thể
  add constraint foods_public_has_source check (owner_id is not null or source_ref is not null);

-- Người dùng tạo món riêng thì không được tự gắn code (code dành cho món chung)
-- -> không cấp quyền insert/update cột code, food_kind, source_ref, needs_verification
--    (02_rls.sql đã cấp quyền theo danh sách cột, các cột mới mặc định không có quyền)

-- ---------------------------------------------------------------------
-- 2. Ánh xạ nhãn dataset -> món (dùng ở GĐ5 khi mô hình HF trả về tên lớp)
-- ---------------------------------------------------------------------
create table public.food_dataset_labels (
  dataset text not null check (dataset in ('30VNFoods','VinaFood21')),
  label text not null,                                   -- đúng chính tả nhãn trong dataset
  food_id bigint not null references public.foods(id) on delete restrict,
  note text,
  primary key (dataset, label)
);
create index food_dataset_labels_food on public.food_dataset_labels(food_id);

alter table public.food_dataset_labels enable row level security;
-- Chỉ backend dùng (khóa secret); người dùng không cần đọc trực tiếp
grant select, insert, update, delete on public.food_dataset_labels to service_role;

-- ---------------------------------------------------------------------
-- 3. search_foods mới: tìm không dấu, chịu viết sai nhẹ, xếp hạng, phân trang
--    Bậc 1: khớp chính xác      ("pho bo"   = "pho bo")
--    Bậc 2: khớp đầu chuỗi      ("pho"      -> "pho bo", "pho ga")
--    Bậc 3: chứa chuỗi          ("bo hue"   -> "bun bo hue")
--    Bậc 4: gần giống (trigram) ("bun bo hu", "phoo bo" -> sai chính tả nhẹ)
--    Trong cùng bậc: độ giống cao hơn đứng trước, rồi tên ngắn hơn, rồi theo ABC.
-- SECURITY INVOKER: RLS của foods vẫn áp dụng (món chung + món riêng của người gọi).
-- ---------------------------------------------------------------------
drop function if exists public.search_foods(text, int);

create or replace function public.search_foods(
  q text,
  page_size int default 20,
  page_offset int default 0
)
returns table (
  id bigint, code text, name_vi text, name_en text, category text, food_kind text,
  kcal_100g numeric, protein_100g numeric, carb_100g numeric, fat_100g numeric,
  fiber_100g numeric, sodium_mg_100g numeric,
  default_serving_g numeric, serving_label text,
  source text, source_ref text, needs_verification boolean,
  is_custom boolean, status text,
  matched_alias text, match_rank int, score real, total_count bigint
)
language sql
stable
set search_path = ''
as $$
  with nq as (
    select public.normalize_text(coalesce(q, '')) as v
  ),
  hits as (
    -- Mỗi alias khớp được chấm bậc + điểm
    select a.food_id, a.alias,
           case
             when a.alias_unaccent = nq.v                 then 1
             when a.alias_unaccent like nq.v || '%'        then 2
             when a.alias_unaccent like '%' || nq.v || '%' then 3
             else 4
           end as rank,
           greatest(extensions.similarity(a.alias_unaccent, nq.v),
                    extensions.word_similarity(nq.v, a.alias_unaccent)) as score
    from public.food_aliases a, nq
    where length(nq.v) > 0
      and (a.alias_unaccent like '%' || nq.v || '%'
           -- <% : word_similarity(nq, alias) >= ngưỡng (mặc định 0.6), dùng index trigram
           or nq.v operator(extensions.<%) a.alias_unaccent
           or a.alias_unaccent operator(extensions.%) nq.v)
  ),
  best as (
    -- Mỗi món chỉ lấy alias khớp tốt nhất
    select distinct on (h.food_id) h.food_id, h.alias, h.rank, h.score
    from hits h
    order by h.food_id, h.rank, h.score desc
  )
  select f.id, f.code, f.name_vi, f.name_en, f.category, f.food_kind,
         f.kcal_100g, f.protein_100g, f.carb_100g, f.fat_100g,
         f.fiber_100g, f.sodium_mg_100g,
         f.default_serving_g, f.serving_label,
         f.source, f.source_ref, f.needs_verification,
         (f.owner_id is not null) as is_custom, f.status,
         b.alias, b.rank, b.score::real,
         count(*) over () as total_count
  from best b
  join public.foods f on f.id = b.food_id
  where not f.is_deleted
    and f.status <> 'rejected'          -- món riêng bị từ chối thì không hiện khi tìm
  order by b.rank, b.score desc, char_length(f.name_vi), f.name_vi
  limit least(greatest(coalesce(page_size, 20), 1), 50)
  offset greatest(coalesce(page_offset, 0), 0);
$$;

revoke execute on function public.search_foods(text, int, int) from public, anon;
grant execute on function public.search_foods(text, int, int) to authenticated, service_role;

commit;
