-- =====================================================================
-- NutriSnap - 04_make_admin.sql  (chạy khi cần, trong SQL Editor)
-- Cấp vai trò admin cho một tài khoản ĐÃ đăng ký. Chỉ làm được bằng SQL Editor
-- hoặc backend (khóa secret): người dùng không tự đổi được cột role (xem 02_rls.sql).
-- Sửa email bên dưới rồi bấm Run.
-- =====================================================================
update public.profiles
set role = 'super_admin'          -- hoặc 'content_admin', 'support'
where id = (select id from auth.users where email = 'email-cua-ban@example.com')
returning id, display_name, role;
