# GĐ10 — Tiện ích và hoàn thiện

Phạm vi: U19 (nhắc nhở, thông báo), U21 (cài đặt, xuất và xóa dữ liệu), chế độ tối, đa ngôn ngữ. Không cần migration mới.

## 1. API

| API | Ý nghĩa |
|---|---|
| GET `/notifications` | Thông báo của chính người dùng và số chưa đọc; RLS bảo đảm không đọc được của người khác |
| POST `/notifications/{id}/read` | Đánh dấu đã đọc; thông báo của người khác trả 404 |
| GET `/me/export` | File JSON dữ liệu cá nhân, đọc bằng token người dùng; tối đa 5 lần/giờ; không kèm file ảnh |
| GET `/stats/streak` | Chuỗi ngày hiện tại, dài nhất và 5 huy hiệu, tính trong 366 ngày gần nhất |
| DELETE `/me` `{password}` | Xóa tài khoản, ảnh và dữ liệu sau khi xác nhận mật khẩu; tối đa 5 lần/5 phút |

## 2. Quyết định để bảo vệ đồ án

- **Thứ tự xóa tài khoản:** xác nhận mật khẩu → xóa `ai_feedback` và `support_tickets` (hai bảng chỉ SET NULL nên sẽ còn nội dung) → xóa ảnh → xóa người dùng Auth. Lỗi trước bước cuối giữ tài khoản để thử lại, không để sót ảnh của người đã xóa. Các bảng còn lại xóa theo cascade.
- **Tài khoản admin không tự xóa được:** phải hạ vai trò trước. Việc chặn nằm trước bước xóa ảnh, vì trigger bảo vệ super_admin cuối chỉ chạy ở bước cuối.
- **Audit:** `audit_logs` giữ nguyên theo quy tắc bất biến; `ai_requests` giữ số liệu với `user_id` NULL.
- **Nhắc nhở cục bộ:** dùng WorkManager, mỗi lần chạy tự đặt lần kế tiếp. Nội dung cố định, không chứa dữ liệu sức khỏe. Mặc định tắt, chỉ xin quyền thông báo khi người dùng bật. Giờ nhắc có thể lệch vài phút do Android tối ưu pin.
- **Huy hiệu (U22):** server tính từ `stats_days`, không lưu thêm dữ liệu. Hôm nay chưa ghi không làm mất chuỗi. Chỉ thưởng ghi đều, đủ protein và đủ nước, không có huy hiệu cho ăn ít calo để tránh khuyến khích ăn kiêng quá mức.
- **Thông báo:** app đọc khi mở màn hình, không dùng Firebase (kế hoạch ghi FCM là P3).

## 3. Giới hạn

| Mục | Hiện trạng |
|---|---|
| Đa ngôn ngữ | Toàn bộ `strings.xml` có bản tiếng Anh. Còn khoảng 200 chuỗi tiếng Việt viết thẳng trong Java, toàn bộ khu quản trị và thông báo lỗi từ backend, nên giao diện tiếng Anh vẫn lẫn tiếng Việt |
| Đơn vị kg/lb, cm/ft (U21) | Chưa làm |
| Ảnh trong file xuất | Chỉ có đường dẫn, không kèm file ảnh |
| Tùy chọn của kế hoạch | Chưa làm: quét mã vạch, giọng nói, offline (U23), FCM |
| Thông báo từ admin (A10) | Sinh viên quyết định không làm; hiện chỉ có thông báo kết quả duyệt món |
| Huy hiệu | Tính trong 366 ngày gần nhất, nên thành tích cũ hơn có thể không còn được tính |

## 4. Kiểm thử

| Bộ kiểm thử | Kết quả | Ý nghĩa |
|---|---|---|
| `backend/tests/test_gd10_account.py` | Đạt, trong bộ offline | Sai mật khẩu, admin, lỗi Storage, thứ tự xóa, xuất dữ liệu |
| `backend/tests_live/test_gd10_account_live.py` | 4/4 trên `nutrisnap-test` | RLS thông báo, chỉ xuất dữ liệu của mình, xóa kèm ảnh thật, chuỗi ngày theo giờ Việt Nam |
| `backend/tests/test_gd10_streak.py` | Đạt, trong bộ offline | Chuỗi ngày, ngày bỏ trống, huy hiệu, yêu cầu đăng nhập |
| `BadgesScreenTest` | Đạt trên emulator | Hiển thị chuỗi, huy hiệu đã đạt và tiến độ |
| `ReminderSchedulerTest` | Đạt | Tính giờ nhắc kế tiếp |
| `SettingsScreensTest` | 3/3 trên emulator | Mở màn Cài đặt, lưu chế độ tối, xóa tài khoản phải nhập mật khẩu |

Lượt đầu của `SettingsScreensTest` hỏng 3/3 vì hộp thoại "System UI isn't responding" của emulator che màn hình, không phải lỗi app.

**Trên backend thật (Render + Supabase production, ngày 01/11):** `backend/scripts/check_gd10_render.py` dùng tài khoản tạm, chạy qua API và UI app trên emulator: đăng ký, ghi bữa, chuỗi ngày, xuất dữ liệu, màn Thành tích, Thông báo, đổi giao diện, xóa tài khoản sai rồi đúng mật khẩu. [Báo cáo](eval/gd10_render_live.json). Lượt này phát hiện file xuất lẫn cả danh mục món chung; đã sửa.

Chưa kiểm thử: nhắc nhở hiện thật theo giờ, đổi ngôn ngữ khi chạy, nút xuất dữ liệu lưu file trên app, thông báo có nội dung thật, điện thoại thật.
