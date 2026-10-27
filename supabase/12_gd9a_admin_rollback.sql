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
