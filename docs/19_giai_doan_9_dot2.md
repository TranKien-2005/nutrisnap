# GĐ9 Đợt 2 — Quản trị mở rộng

Phạm vi: A05, A06, A07, A08, A11, A13. Commit `bac7058`, ngày 01/11/2026. Quyết định phạm vi và giới hạn kiểm chứng: [tổng kết GĐ9](18_tong_ket_giai_doan_9.md).

## 1. Quyền

| Chức năng / permission | support | content_admin | super_admin |
|---|---|---|---|
| Duyệt món đề xuất `suggestions.review` | — | Có | Có |
| Phản hồi nhận diện `feedback.review` | — | Có | Có |
| Xuất tập huấn luyện `feedback.export` | — | Có | Có |
| Giám sát AI `ai.read` | — | — | Có |
| Tin bị báo cáo `chat.reported` | — | — | Có |
| Cấu hình, prompt `settings.write` | — | — | Có |
| Báo cáo `reports.read` | — | — | Có |

Backend kiểm quyền ở route, hàm SQL `admin_execute_dot2` kiểm lại từ `profiles.role`.

## 2. API

| API | Ý nghĩa |
|---|---|
| GET `/admin/suggestions` | Món đề xuất đang chờ, kèm món có thể trùng; không trả `owner_id`, `created_by` |
| POST `/admin/suggestions/{id}/approve` | Đưa vào danh mục chung, dùng đủ quy tắc `FoodWrite`, gồm nhãn dị ứng |
| POST `/admin/suggestions/{id}/reject` | Từ chối kèm lý do 5–500 ký tự |
| POST `/admin/suggestions/{id}/merge` | Gộp: thêm tên làm alias của món đích, món riêng vẫn thuộc người đề xuất |
| GET `/admin/feedback`, PUT `/admin/feedback/{id}` | Hàng chờ phản hồi và xử lý; không trả `user_id`, `meal_id`, `image_path` |
| GET `/admin/feedback/{id}/image` | Signed URL 5 phút, chỉ khi còn đồng ý, có audit |
| GET `/admin/feedback/export` | ZIP `nhãn/id.jpg`, tối đa 200 ảnh, mã hóa lại để bỏ EXIF/GPS |
| GET `/admin/ai-usage` | Theo loại/ngày, mã lỗi, độ trễ trung bình và p95, mô hình dự phòng, tỷ lệ chỉnh sửa |
| GET `/admin/chat/reported`, POST `.../{id}/review` | Chỉ tin đã bị báo cáo, không kèm danh tính |
| GET `/admin/prompts`, POST `/admin/prompts/preview`, POST `/admin/prompts/{id}/restore` | Phiên bản, xem trước, khôi phục prompt |
| GET `/admin/settings`, PUT `/admin/settings/{key}` | Cấu hình trong allowlist, kiểm kiểu và khoảng giá trị |
| GET `/admin/reports`, GET `/admin/reports/export` | Báo cáo tuần/tháng ẩn danh, CSV chống công thức độc hại |

## 3. Quyết định để bảo vệ đồ án

- **Tách hàm SQL:** Đợt 2 không sửa `admin_execute` của Đợt 1 nên không làm mất hiệu lực bằng chứng SQL cũ.
- **Rút đồng ý:** trigger trên `profiles` đặt `can_use_for_training` và `in_training` thành false, chặn xem và xuất. Ảnh trong nhật ký không đổi. Bật lại đồng ý không tự đưa phản hồi cũ vào tập huấn luyện.
- **Tỷ lệ chỉnh sửa:** số món có `ai_label` khác `name_snapshot` chia cho tổng số món có `ai_label`, sau khi bỏ dấu.
- **Prompt:** `SECURITY_FRAME` nằm trong mã và luôn được nối sau prompt admin, không có API sửa. Khôi phục tạo một phiên bản mới, không xóa lịch sử.
- **Khủng hoảng:** `crisis_support` bắt buộc đủ nhóm `adult`, `minor`, mỗi nhóm có ít nhất một số 3–15 chữ số.
- **Báo cáo:** chỉ có số tổng hợp, món riêng của người dùng không vào danh sách món phổ biến.

## 4. Giới hạn theo phạm vi

| Mục | Hiện trạng |
|---|---|
| A07 chọn mô hình | Không có; mô hình lấy từ biến môi trường `GEMINI_MODEL` |
| A13 bảo trì, phiên bản app tối thiểu | Không cho chỉnh vì backend chưa dùng hai khóa này |
| A06 xem ảnh | Chỉ theo đồng ý, chưa có lối xem bằng lý do hỗ trợ |
| A11 | Chỉ CSV, chưa có PDF |
| A14 | Bỏ khỏi phạm vi ngày 01/11 |
| Thông báo kết quả duyệt | Ghi vào `user_notifications`; chưa xác nhận app có màn hình đọc bảng này |
| Tìm món theo mã (A04) | Backend chỉ tìm theo tên/alias |

## 5. Migration và triển khai

1. Sao lưu database.
2. Chạy `supabase/13_gd9_dot2.sql` trong SQL Editor, chạy lại được.
3. Deploy backend sau migration; nếu ngược lại, route Đợt 2 trả 503.

Hoàn tác: chạy `supabase/13_gd9_dot2_rollback.sql` và tắt `admin_dot2.router`. Rollback giữ cột mới, bảng phiên bản prompt, audit và dữ liệu đã duyệt.

## 6. Kiểm thử

```powershell
cd backend
.\.venv\Scripts\python.exe -m pytest tests -q
```

| Bộ kiểm thử | Kết quả 01/11 | Ý nghĩa |
|---|---|---|
| `backend/tests/test_gd9_dot2.py` trong bộ offline | 380/380 toàn bộ | Quyền route, kiểm tra cấu hình, EXIF, CSV |
| `backend/tests_live/test_gd9_dot2_live.py` | 8/8 trên `nutrisnap-test` | Duyệt/từ chối/gộp, đồng ý, chat báo cáo, cấu hình, quyền SQL, báo cáo |
| `AdminSectionScreensTest` | Đạt, dữ liệu giả | 7 tình huống giao diện |

Bộ live cần `RUN_LIVE_TESTS=1` và cấu hình từ `backend/.env.gd9a-test`.
