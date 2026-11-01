# GĐ12 phần 1 — Kiểm thử trên backend thật; bỏ huấn luyện mô hình của GĐ11

Ngày 01/11/2026. Môi trường: Render + Supabase production. UI chạy trên emulator Android, APK trỏ Render.

## 1. Thay đổi phạm vi: GĐ11

Sinh viên quyết định không làm phần huấn luyện mô hình và endpoint dự phòng, vì môn Phát triển ứng dụng không chấm nặng về học máy. Kế hoạch cũng xếp phần này là cộng điểm.

- Không huấn luyện mô hình, không có so sánh Gemini với mô hình tự huấn luyện.
- `ai_requests.is_fallback` và số liệu "mô hình dự phòng" ở màn Giám sát AI luôn bằng 0.
- Báo cáo đồ án ghi mô hình dự phòng là hướng phát triển.
- Đánh giá độ chính xác Gemini trên bộ ảnh có nhãn **chưa làm**; lượt này chỉ thử một ảnh.

## 2. Kết quả

| Bộ kiểm thử | Kết quả | Bằng chứng |
|---|---|---|
| API, `backend/scripts/check_gd12_render.py` | 170/170 bước đạt | [gd12_render_api.json](eval/gd12_render_api.json) |
| Bấm thật trên app, `backend/scripts/check_gd12_ui.py` | 27/27 bước đạt, logcat không có crash | [gd12_render_ui.json](eval/gd12_render_ui.json) |
| Backend offline | 394/394 đạt | Chạy lại sau bản sửa |
| Android unit test, lint | Thành công, 0 lỗi lint | Chạy lại sau bản sửa |

Hai script dùng tài khoản tạm: user, content_admin, support và super_admin có TOTP tự sinh. Tài khoản, món và ảnh thử đã xóa hết (`accounts_left: 0`). Các dòng audit giữ lại theo quy tắc bất biến.

**Dùng khóa secret:** script đọc `SUPABASE_SECRET_KEY` trong `backend/.env` để tạo tài khoản, cấp vai trò và dọn dữ liệu, theo yêu cầu của sinh viên. Thao tác nghiệp vụ đều đi qua HTTP hoặc giao diện thật.

**Dấu vết audit:** việc cấp và hạ vai trò tài khoản tạm có `actor_id` là super_admin thật đang có trên production, vì trigger chỉ cho đổi vai trò qua RPC của một super_admin. Lý do ghi "Tài khoản tạm kiểm thử GĐ12".

## 3. Lỗi tìm thấy và đã sửa

| Lỗi | Hậu quả | Cách sửa |
|---|---|---|
| Biểu đồ đặt chú thích tùy chỉnh mà không tính lại bố cục (`Charts.java`) | **App crash** khi có dữ liệu ở màn Nước uống; biểu đồ calo dùng cùng cách viết | Gọi `notifyDataSetChanged()` sau `setCustom` |

Các lỗi khác trong các lượt chạy đều ở script kiểm thử, không phải app.

## 4. Đã bao phủ

- **Tài khoản:** đăng ký, đăng nhập, sai mật khẩu, làm mới token, đổi mật khẩu, đăng xuất, xuất dữ liệu, xóa tài khoản.
- **Hồ sơ, món, bữa ăn:** cập nhật hồ sơ và mục tiêu, tìm không dấu, món riêng, đề xuất, tạo/sửa/sao chép/xóa bữa, chặn đọc dữ liệu người khác.
- **Thống kê:** ngày, khoảng ngày, tổng hợp, chuỗi ngày, nước, cân nặng.
- **AI với Gemini thật:** đồng ý và rút đồng ý, chat có câu miễn trừ, câu khủng hoảng hiện số cứu trợ, báo cáo tin, thực đơn, thêm vào nhật ký, đổi món, nhận xét ngày/tuần, nhận diện ảnh món ăn và ảnh không phải món ăn.
- **Quản trị:** quyền của 3 vai trò, TOTP, món, alias, xóa mềm, CSV, người dùng, khóa/mở khóa, đổi vai trò, audit; duyệt/từ chối/gộp đề xuất, phản hồi và xuất ảnh, rút đồng ý, giám sát AI, tin bị báo cáo, cấu hình, prompt, báo cáo, xuất CSV.
- **Trên giao diện app:** đăng nhập, 4 tab chính, Nước, Cân nặng, Món của tôi, Thành tích, Thông báo, Cài đặt, Hồ sơ, đồng ý AI, gửi chat; TOTP, 5 tab quản trị, từ chối và duyệt món kèm nhãn dị ứng, xem ảnh, giám sát AI, cấu hình, lưu file báo cáo.

## 5. Chưa kiểm chứng

Các mục này không được hiểu là đã đạt:

- **Chỉ thử qua API, chưa bấm trên app:** nhập bữa tay, sửa/xóa bữa, chụp hoặc chọn ảnh để nhận diện, tab Thực đơn và Nhận xét, nhập CSV, khóa người dùng, nút xuất dữ liệu cá nhân.
- **Email thật:** quên mật khẩu, email reset do admin gửi. Không chạy để tránh gửi thư tới địa chỉ giả.
- **Tài khoản super_admin thật có TOTP của sinh viên.**
- **Lưu cấu hình thật:** chỉ lưu lại đúng giá trị cũ qua API; trên app chỉ mở rồi hủy. Không đổi prompt, số cấp cứu.
- **Thiết bị:** điện thoại thật, mạng yếu, Render ngủ, nhắc nhở hiện đúng giờ, đổi ngôn ngữ, màu chế độ tối.
- **Độ chính xác Gemini:** một ảnh không đủ để kết luận.

Kết quả này cho thấy các luồng trên hoạt động ở thời điểm chạy, không bảo đảm app không còn lỗi nào.
