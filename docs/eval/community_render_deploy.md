# Triển khai cộng đồng lên Render — 08/11/2026

- Dịch vụ: `nutrisnap-api`, workspace `tea-db45uc7lk1mc73eus830` đã được người dùng xác nhận.
- Commit: `aced82aafd1c51f376a160e1729c40d932ee8468`.
- Deploy: `dep-dboa5hjl550s7394q6c0`, trigger API thủ công.
- Trạng thái xác minh từ Render: **live**, hoàn tất `2026-11-08T16:27:27Z` (23:27 giờ Việt Nam).
- Dashboard: https://dashboard.render.com/web/srv-db462su0tbcc73d91ajg

## Kiểm tra sau triển khai

Chạy `backend/.venv/Scripts/python.exe build/verify_community_render.py`, chỉ đọc, không dùng thông tin đăng nhập và không tạo dữ liệu production.

- `/health?deep=true`: HTTP 200, status `ok`, database `ok`, truy vấn health tới Supabase khoảng 208 ms.
- `/docs`: HTTP 200.
- OpenAPI khớp **48/48 thao tác HTTP** trích từ mã nguồn: **25 thao tác người dùng**, **23 thao tác admin**. Không thiếu endpoint.
- Không đăng nhập, GET `/community/status`, `/community/feed`, `/community/blocks`, `/community/appeals`, `/admin/community/overview` đều trả **401** đúng yêu cầu.
- Không có log mức `error` loại `app` do Render trả về trong khoảng `16:27:00Z` đến `16:27:47Z`. Đây là khoảng quan sát ngắn, không phải bảo đảm không còn lỗi.
- AI đã có cấu hình khóa; kiểm tra health không gọi Gemini và không chứng minh chất lượng kiểm duyệt.

Kết quả máy đọc được: `build/community-render-verification.json`.

## Phạm vi và cấu hình giữ nguyên

Auto-Deploy thực tế đang **tắt**; lần push `main` trước đó không tự tạo deploy. Đã trigger thủ công bản `aced82a`, giữ Auto-Deploy tắt như cấu hình hiện tại.

Không sửa biến môi trường, không thay đổi hay chạy lại migration Supabase. Chưa chạy lại quy trình đăng bài, ảnh, AI kiểm duyệt hoặc thao tác quản trị có đăng nhập trên production trong lần xác minh này.
