# 3. Thiết kế cơ sở dữ liệu

- Sơ đồ ERD: `diagrams/erd.puml`
- Script tạo bảng: `../supabase/01_schema.sql` (bản GĐ2, đã rà soát thêm; RLS ở `02_rls.sql`, Storage ở `03_storage.sql`)

## 3.1. Nhóm bảng

| Nhóm | Bảng | Phục vụ |
|---|---|---|
| Tài khoản | `profiles`, `goals` | U01–U05, A03 |
| Thực phẩm | `foods`, `food_aliases` | U08, U09, A04, A05 |
| Bữa ăn | `meals`, `meal_items` | U06, U07, U10, U11, U12 |
| Theo dõi | `water_logs`, `weight_logs` | U13, U14 |
| AI | `ai_requests`, `ai_feedback`, `chat_messages`, `ai_reviews` | U06, U15, U17, U20, A06, A07, A08 |
| Hỗ trợ, nội dung | `support_tickets`, `notifications`, `user_notifications`, `articles` | U19, U20, U21, A05, A09, A10, A14 |
| Hệ thống | `audit_logs`, `app_settings` | A01, A12, A13 |

## 3.2. Các quan hệ chính

- `auth.users` 1–1 `profiles`: Supabase Auth giữ email và mật khẩu đã băm; `profiles` giữ thông tin nghiệp vụ.
- `profiles` 1–n `goals`: giữ lịch sử mục tiêu; chỉ một dòng `is_active = true` cho mỗi người (unique index có điều kiện).
- `meals` 1–n `meal_items` (n ≥ 1); `meal_items` n–1 `foods` (có thể null khi nhập tay món không có trong CSDL).
- `ai_requests` 1–n `meals`, `ai_feedback`: lần gọi AI nào sinh ra bữa ăn / phản hồi nào, phục vụ đo chất lượng (A07).
- `foods.owner_id`: null là món chung; có giá trị là món riêng của người dùng đó.

## 3.3. Điều chỉnh so với mục 10 của tài liệu kế hoạch

Khi đối chiếu từng use case với schema ban đầu, nhóm phát hiện một số dữ liệu cần lưu nhưng chưa có chỗ chứa:

| # | Thay đổi | Lý do (use case) |
|---|---|---|
| 1 | `profiles.avatar_path` | U05 đổi ảnh đại diện. Lưu path thay vì URL vì bucket private, backend cấp signed URL |
| 2 | `profiles.health_flags` | U03 / BR10: cần biết mang thai, bệnh lý để chặn mục tiêu giảm cân |
| 3 | `profiles.consent_terms_at` | U01: bằng chứng người dùng đã đồng ý điều khoản, lúc nào |
| 4 | `profiles.locked_reason`, `updated_at` | A03: khóa tài khoản bắt buộc có lý do; U02 hiển thị lý do |
| 5 | `goals.pace_kg_per_week`, `bmr`, `tdee`, `is_active` | U03 có "tốc độ mong muốn"; lưu BMR/TDEE để giải thích con số; giữ lịch sử mục tiêu |
| 6 | `foods.created_by`, `reject_reason`, `reviewed_by`, `reviewed_at`, `updated_at` | U09 / A05: từ chối kèm lý do, thông báo kết quả cho người đề xuất |
| 7 | `meals.ai_request_id`, `note`, `updated_at` | A07 đo tỷ lệ phải chỉnh sửa; U10 sửa bữa ăn |
| 8 | `meal_items.ai_label` | U07 / BR16: so sánh tên AI và tên người dùng chọn để tạo phản hồi |
| 9 | `ai_requests.is_fallback`, FK `user_id` (`on delete set null`) | A07: tỷ lệ dùng mô hình dự phòng; giữ số liệu thống kê khi người dùng xóa tài khoản |
| 10 | `ai_feedback.ai_request_id`, `image_path` | A06: admin cần xem ảnh (chỉ khi người dùng đồng ý) |
| 11 | `chat_messages.report_reason` | A08: xem hội thoại bị báo cáo và lý do |
| 12 | Bảng `ai_reviews` | U17: lưu nhận xét đã tạo, không gọi AI lại nhiều lần |
| 13 | Bảng `support_tickets` | U20 báo lỗi, U21 / A14 yêu cầu xuất / xóa dữ liệu, có thời điểm hoàn tất |
| 14 | Bảng `user_notifications` | A05 báo kết quả duyệt món; A10 thông báo tới từng người |
| 15 | `articles.category` | A09 gồm bài viết, FAQ, thực đơn mẫu |
| 16 | `audit_logs.ip` | A01 ghi nhật ký đăng nhập |
| 17 | Thêm `check`, `not null`, index | Chặn dữ liệu sai ngay ở CSDL; tăng tốc truy vấn nhật ký theo ngày, đếm lượt quét, tìm món |

## 3.4. Các quyết định thiết kế đáng chú ý

- **Lưu số liệu dinh dưỡng vào `meal_items`** (kcal, protein…) thay vì chỉ lưu `food_id` + gram: khi admin sửa số liệu món, nhật ký cũ không bị đổi theo (BR18). Đây là phi chuẩn hóa có chủ đích.
- **Lưu tổng ở `meals`** (`total_kcal`…): trang chủ và thống kê đọc nhanh, không phải cộng lại từng món. Backend cập nhật tổng mỗi khi thêm / sửa / xóa món.
- **Xóa mềm `foods`**: món cũ vẫn tham chiếu được từ `meal_items`.
- **Tìm kiếm không dấu**: `food_aliases.alias_unaccent = lower(unaccent(alias))` + chỉ mục trigram, nên "pho bo" tìm ra "Phở bò", gõ thiếu chữ vẫn tìm được.
- **Khóa ngoại khi xóa tài khoản**: dữ liệu cá nhân `on delete cascade` (xóa theo người dùng); dữ liệu thống kê / log `on delete set null` (giữ số liệu ẩn danh).
- **Ảnh**: chỉ lưu đường dẫn trong Storage, không lưu URL công khai; bucket `meal-images` là private.
