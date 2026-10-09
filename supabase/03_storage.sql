-- =====================================================================
-- NutriSnap - 03_storage.sql  (chạy SAU 02_rls.sql)
-- Tạo bucket và chính sách truy cập ảnh.
-- Quy ước đường dẫn: {user_id}/{yyyy}/{mm}/{uuid}.jpg
--   -> phần tử đầu tiên của đường dẫn (thư mục gốc) là user_id của chủ ảnh.
-- =====================================================================

-- file_size_limit và allowed_mime_types được Storage kiểm tra ở phía server (BR15)
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values
  -- Ảnh bữa ăn: PRIVATE, xem qua signed URL có thời hạn do backend cấp
  ('meal-images', 'meal-images', false, 5242880, array['image/jpeg','image/png','image/webp']),
  -- Ảnh đại diện (U05): PRIVATE, cùng quy tắc thư mục theo user_id
  ('avatars',     'avatars',     false, 2097152, array['image/jpeg','image/png','image/webp']),
  -- Ảnh minh họa món ăn chung do admin tải lên: PUBLIC (chỉ đọc), không phải dữ liệu cá nhân
  ('food-images', 'food-images', true,  2097152, array['image/jpeg','image/png','image/webp'])
on conflict (id) do update
  set public             = excluded.public,
      file_size_limit    = excluded.file_size_limit,
      allowed_mime_types = excluded.allowed_mime_types;

-- ---------------------------------------------------------------------
-- meal-images và avatars: mỗi người chỉ đọc / ghi / xóa trong thư mục <user_id>/ của mình
-- storage.foldername('abc/2026/10/x.jpg') = {abc,2026,10}  -> phần tử [1] = 'abc'
-- ---------------------------------------------------------------------
create policy "user_images_select_own" on storage.objects
  for select to authenticated
  using (bucket_id in ('meal-images', 'avatars')
         and (storage.foldername(name))[1] = (select auth.uid())::text);

create policy "user_images_insert_own" on storage.objects
  for insert to authenticated
  with check (bucket_id in ('meal-images', 'avatars')
              and (storage.foldername(name))[1] = (select auth.uid())::text);

-- upsert (ghi đè file) cần cả quyền UPDATE
create policy "user_images_update_own" on storage.objects
  for update to authenticated
  using (bucket_id in ('meal-images', 'avatars')
         and (storage.foldername(name))[1] = (select auth.uid())::text)
  with check (bucket_id in ('meal-images', 'avatars')
              and (storage.foldername(name))[1] = (select auth.uid())::text);

create policy "user_images_delete_own" on storage.objects
  for delete to authenticated
  using (bucket_id in ('meal-images', 'avatars')
         and (storage.foldername(name))[1] = (select auth.uid())::text);

-- ---------------------------------------------------------------------
-- food-images: bucket public nên ai cũng tải được qua URL công khai.
-- KHÔNG tạo policy insert/update/delete: chỉ backend (khóa secret, bỏ qua RLS)
-- mới tải lên / xóa được, sau khi đã kiểm tra vai trò content_admin.
-- ---------------------------------------------------------------------
