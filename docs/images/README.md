# Ảnh giao diện NutriSnap

Các ảnh và sơ đồ cũ trong thư mục này (`ui_2026_*.png`, `gd8b_*`, sơ đồ PlantUML) giữ nguyên. Mục dưới đây là bộ ảnh bản cuối.

## Bộ ảnh bản cuối (02/11/2026)

| Mục | Giá trị |
|---|---|
| Ngày chụp | 02/11/2026 |
| Phiên bản code | Nền `f48c50a` + nâng cấp giao diện quản trị (commit kèm mục lục này) |
| Thiết bị | Emulator `Pixel_8`, Android 17, 1080×2400, hướng dọc |
| Ngôn ngữ / theme | Tiếng Việt; bộ chính chế độ sáng, bổ sung chế độ tối |
| Nén | PNG 256 màu để giảm dung lượng repo (không đổi bố cục) |

**Hai loại ảnh:**

- **Chạy thật** (không có hậu tố `_preview`): `adb exec-out screencap` trên app thật trỏ Render. Chỉ có ở phía người dùng.
- **Preview** (hậu tố `_preview`): màn quản trị đặt `FLAG_SECURE` nên ảnh chụp hệ thống bị loại. Ảnh được vẽ từ chính cây view của app trong `AdminUiCaptureTest` với **dữ liệu giả** (`-e adminCapture true`). Đây là ảnh minh họa bố cục, **không phải bằng chứng chạy nghiệp vụ thật**. `FLAG_SECURE` không bị tắt.

**Quyền trong preview** lấy đúng `ROLE_PERMISSIONS` của `backend/app/services/admin_service.py`:

| Vai trò | Tab dưới | Mục trong "Thêm" | Khác biệt đáng chú ý |
|---|---|---|---|
| support | Tổng quan, Người dùng, Thêm | Hỗ trợ người dùng | Khóa/mở khóa và gửi email đặt lại chỉ với tài khoản `user`; tài khoản admin chỉ xem; không đổi vai trò; không có món ăn, nhật ký |
| content_admin | Tổng quan, Món ăn, Thêm | Duyệt món đề xuất, Phản hồi nhận diện | Thêm/sửa/xóa mềm món, CSV, xuất tập huấn luyện; không có người dùng, nhật ký, hỗ trợ |
| super_admin | Tổng quan, Món ăn, Người dùng, Nhật ký, Thêm | Hỗ trợ, Duyệt món, Phản hồi, Giám sát AI, Tin bị báo cáo, Cấu hình và chatbot, Báo cáo | Cần TOTP; đổi vai trò; cấu hình, prompt |

Ảnh menu không chứng minh phân quyền. Bằng chứng kiểm thử: [docs/eval/admin_final.md](../eval/admin_final.md).

**Tổng:** 126 ảnh — người dùng 10 (chạy thật), support 26, content_admin 30, super_admin 44, dùng chung 16 (preview; mỗi màn có bản sáng và tối).

### Chưa chụp được

| Phần | Lý do | Bước tiếp |
|---|---|---|
| Toàn bộ màn người dùng sau đăng nhập (hồ sơ/mục tiêu, cắt ảnh đại diện, trang chủ, nhật ký, chụp/nhận diện, tìm món, nhập tay, món riêng, thống kê, nước, cân nặng, trợ lý AI, thực đơn, nhận xét, thành tích, thông báo, cài đặt, nhắc nhở, hỗ trợ phía người dùng) | Máy này không có tài khoản demo; không tự tạo tài khoản trên production | Sinh viên đăng nhập tài khoản demo `@nutrisnap.test` trên emulator rồi chụp theo cùng quy cách vào `ui_user/*` |
| Admin chạy thật trên Render | `FLAG_SECURE`; chỉ có preview | Không cần cho bàn giao giao diện; nghiệp vụ xem bằng chứng kiểm thử |
| Hộp thoại chọn file CSV của hệ thống | Thuộc trình chọn file Android, không phải app | — |

### Người dùng — tài khoản (10 ảnh)

| Màn / trạng thái | Theme | Loại | Ảnh |
|---|---|---|---|
| Quên mật khẩu — gửi mã | sáng | chạy thật | [<img src="ui_user/auth/user_forgot_password_light.png" width="120">](ui_user/auth/user_forgot_password_light.png) |
| Đăng nhập | tối | chạy thật | [<img src="ui_user/auth/user_login_dark.png" width="120">](ui_user/auth/user_login_dark.png) |
| Đăng nhập | sáng | chạy thật | [<img src="ui_user/auth/user_login_light.png" width="120">](ui_user/auth/user_login_light.png) |
| Đăng nhập — lỗi nhập liệu | sáng | chạy thật | [<img src="ui_user/auth/user_login_validation_light.png" width="120">](ui_user/auth/user_login_validation_light.png) |
| Đăng ký | tối | chạy thật | [<img src="ui_user/auth/user_register_dark.png" width="120">](ui_user/auth/user_register_dark.png) |
| Đăng ký | sáng | chạy thật | [<img src="ui_user/auth/user_register_light.png" width="120">](ui_user/auth/user_register_light.png) |
| Đăng ký — hộp thoại điều khoản | sáng | chạy thật | [<img src="ui_user/auth/user_register_terms_dialog_light.png" width="120">](ui_user/auth/user_register_terms_dialog_light.png) |
| Đăng ký — lỗi nhập liệu | sáng | chạy thật | [<img src="ui_user/auth/user_register_validation_light.png" width="120">](ui_user/auth/user_register_validation_light.png) |
| Quên mật khẩu — nhập mã, mật khẩu mới | sáng | chạy thật | [<img src="ui_user/auth/user_reset_code_light.png" width="120">](ui_user/auth/user_reset_code_light.png) |
| Khởi động | sáng | chạy thật | [<img src="ui_user/auth/user_splash_light.png" width="120">](ui_user/auth/user_splash_light.png) |

### support (26 ảnh)

| Màn / trạng thái | Theme | Loại | Ảnh |
|---|---|---|---|
| Tổng quan | tối | preview | [<img src="ui_admin/support/support_01_dashboard_dark_preview.png" width="120">](ui_admin/support/support_01_dashboard_dark_preview.png) |
| Tổng quan | sáng | preview | [<img src="ui_admin/support/support_01_dashboard_light_preview.png" width="120">](ui_admin/support/support_01_dashboard_light_preview.png) |
| Danh sách người dùng | tối | preview | [<img src="ui_admin/support/support_02_users_dark_preview.png" width="120">](ui_admin/support/support_02_users_dark_preview.png) |
| Danh sách người dùng | sáng | preview | [<img src="ui_admin/support/support_02_users_light_preview.png" width="120">](ui_admin/support/support_02_users_light_preview.png) |
| Người dùng — bộ lọc | tối | preview | [<img src="ui_admin/support/support_03_users_filters_dark_preview.png" width="120">](ui_admin/support/support_03_users_filters_dark_preview.png) |
| Người dùng — bộ lọc | sáng | preview | [<img src="ui_admin/support/support_03_users_filters_light_preview.png" width="120">](ui_admin/support/support_03_users_filters_light_preview.png) |
| Chi tiết người dùng | tối | preview | [<img src="ui_admin/support/support_04_user_detail_dark_preview.png" width="120">](ui_admin/support/support_04_user_detail_dark_preview.png) |
| Chi tiết người dùng | sáng | preview | [<img src="ui_admin/support/support_04_user_detail_light_preview.png" width="120">](ui_admin/support/support_04_user_detail_light_preview.png) |
| Gửi email đặt lại mật khẩu — xác nhận | tối | preview | [<img src="ui_admin/support/support_05_reset_dialog_dark_preview.png" width="120">](ui_admin/support/support_05_reset_dialog_dark_preview.png) |
| Gửi email đặt lại mật khẩu — xác nhận | sáng | preview | [<img src="ui_admin/support/support_05_reset_dialog_light_preview.png" width="120">](ui_admin/support/support_05_reset_dialog_light_preview.png) |
| Chi tiết tài khoản admin — chỉ xem | tối | preview | [<img src="ui_admin/support/support_06_admin_detail_readonly_dark_preview.png" width="120">](ui_admin/support/support_06_admin_detail_readonly_dark_preview.png) |
| Chi tiết tài khoản admin — chỉ xem | sáng | preview | [<img src="ui_admin/support/support_06_admin_detail_readonly_light_preview.png" width="120">](ui_admin/support/support_06_admin_detail_readonly_light_preview.png) |
| Tab Thêm (mục theo quyền) | tối | preview | [<img src="ui_admin/support/support_07_more_dark_preview.png" width="120">](ui_admin/support/support_07_more_dark_preview.png) |
| Tab Thêm (mục theo quyền) | sáng | preview | [<img src="ui_admin/support/support_07_more_light_preview.png" width="120">](ui_admin/support/support_07_more_light_preview.png) |
| Hỗ trợ — danh sách yêu cầu | tối | preview | [<img src="ui_admin/support/support_08_tickets_dark_preview.png" width="120">](ui_admin/support/support_08_tickets_dark_preview.png) |
| Hỗ trợ — danh sách yêu cầu | sáng | preview | [<img src="ui_admin/support/support_08_tickets_light_preview.png" width="120">](ui_admin/support/support_08_tickets_light_preview.png) |
| Hỗ trợ — trao đổi | tối | preview | [<img src="ui_admin/support/support_09_ticket_thread_dark_preview.png" width="120">](ui_admin/support/support_09_ticket_thread_dark_preview.png) |
| Hỗ trợ — trao đổi | sáng | preview | [<img src="ui_admin/support/support_09_ticket_thread_light_preview.png" width="120">](ui_admin/support/support_09_ticket_thread_light_preview.png) |
| Hỗ trợ — soạn trả lời | tối | preview | [<img src="ui_admin/support/support_10_ticket_reply_dark_preview.png" width="120">](ui_admin/support/support_10_ticket_reply_dark_preview.png) |
| Hỗ trợ — soạn trả lời | sáng | preview | [<img src="ui_admin/support/support_10_ticket_reply_light_preview.png" width="120">](ui_admin/support/support_10_ticket_reply_light_preview.png) |
| Hỗ trợ — trả lời rỗng | tối | preview | [<img src="ui_admin/support/support_11_ticket_reply_error_dark_preview.png" width="120">](ui_admin/support/support_11_ticket_reply_error_dark_preview.png) |
| Hỗ trợ — trả lời rỗng | sáng | preview | [<img src="ui_admin/support/support_11_ticket_reply_error_light_preview.png" width="120">](ui_admin/support/support_11_ticket_reply_error_light_preview.png) |
| Hỗ trợ — xác nhận hoàn tất | tối | preview | [<img src="ui_admin/support/support_12_ticket_done_dialog_dark_preview.png" width="120">](ui_admin/support/support_12_ticket_done_dialog_dark_preview.png) |
| Hỗ trợ — xác nhận hoàn tất | sáng | preview | [<img src="ui_admin/support/support_12_ticket_done_dialog_light_preview.png" width="120">](ui_admin/support/support_12_ticket_done_dialog_light_preview.png) |
| Hỗ trợ — yêu cầu đã đóng, mở lại | tối | preview | [<img src="ui_admin/support/support_13_ticket_closed_dark_preview.png" width="120">](ui_admin/support/support_13_ticket_closed_dark_preview.png) |
| Hỗ trợ — yêu cầu đã đóng, mở lại | sáng | preview | [<img src="ui_admin/support/support_13_ticket_closed_light_preview.png" width="120">](ui_admin/support/support_13_ticket_closed_light_preview.png) |

### content_admin (30 ảnh)

| Màn / trạng thái | Theme | Loại | Ảnh |
|---|---|---|---|
| Tổng quan | tối | preview | [<img src="ui_admin/content_admin/content_admin_01_dashboard_dark_preview.png" width="120">](ui_admin/content_admin/content_admin_01_dashboard_dark_preview.png) |
| Tổng quan | sáng | preview | [<img src="ui_admin/content_admin/content_admin_01_dashboard_light_preview.png" width="120">](ui_admin/content_admin/content_admin_01_dashboard_light_preview.png) |
| Danh sách món | tối | preview | [<img src="ui_admin/content_admin/content_admin_02_foods_dark_preview.png" width="120">](ui_admin/content_admin/content_admin_02_foods_dark_preview.png) |
| Danh sách món | sáng | preview | [<img src="ui_admin/content_admin/content_admin_02_foods_light_preview.png" width="120">](ui_admin/content_admin/content_admin_02_foods_light_preview.png) |
| Món — bộ lọc | tối | preview | [<img src="ui_admin/content_admin/content_admin_03_foods_filters_dark_preview.png" width="120">](ui_admin/content_admin/content_admin_03_foods_filters_dark_preview.png) |
| Món — bộ lọc | sáng | preview | [<img src="ui_admin/content_admin/content_admin_03_foods_filters_light_preview.png" width="120">](ui_admin/content_admin/content_admin_03_foods_filters_light_preview.png) |
| CSV — xem trước (bước 3/3) | tối | preview | [<img src="ui_admin/content_admin/content_admin_04_csv_preview_dark_preview.png" width="120">](ui_admin/content_admin/content_admin_04_csv_preview_dark_preview.png) |
| CSV — xem trước (bước 3/3) | sáng | preview | [<img src="ui_admin/content_admin/content_admin_04_csv_preview_light_preview.png" width="120">](ui_admin/content_admin/content_admin_04_csv_preview_light_preview.png) |
| CSV — xác nhận nhập | tối | preview | [<img src="ui_admin/content_admin/content_admin_05_csv_confirm_dark_preview.png" width="120">](ui_admin/content_admin/content_admin_05_csv_confirm_dark_preview.png) |
| CSV — xác nhận nhập | sáng | preview | [<img src="ui_admin/content_admin/content_admin_05_csv_confirm_light_preview.png" width="120">](ui_admin/content_admin/content_admin_05_csv_confirm_light_preview.png) |
| Tab Thêm (mục theo quyền) | tối | preview | [<img src="ui_admin/content_admin/content_admin_06_more_dark_preview.png" width="120">](ui_admin/content_admin/content_admin_06_more_dark_preview.png) |
| Tab Thêm (mục theo quyền) | sáng | preview | [<img src="ui_admin/content_admin/content_admin_06_more_light_preview.png" width="120">](ui_admin/content_admin/content_admin_06_more_light_preview.png) |
| Form món (1/3) | tối | preview | [<img src="ui_admin/content_admin/content_admin_07_food_edit_1_dark_preview.png" width="120">](ui_admin/content_admin/content_admin_07_food_edit_1_dark_preview.png) |
| Form món (1/3) | sáng | preview | [<img src="ui_admin/content_admin/content_admin_07_food_edit_1_light_preview.png" width="120">](ui_admin/content_admin/content_admin_07_food_edit_1_light_preview.png) |
| Form món (2/3) | tối | preview | [<img src="ui_admin/content_admin/content_admin_08_food_edit_2_dark_preview.png" width="120">](ui_admin/content_admin/content_admin_08_food_edit_2_dark_preview.png) |
| Form món (2/3) | sáng | preview | [<img src="ui_admin/content_admin/content_admin_08_food_edit_2_light_preview.png" width="120">](ui_admin/content_admin/content_admin_08_food_edit_2_light_preview.png) |
| Form món (3/3): alias, trạng thái, xóa mềm | tối | preview | [<img src="ui_admin/content_admin/content_admin_09_food_edit_3_dark_preview.png" width="120">](ui_admin/content_admin/content_admin_09_food_edit_3_dark_preview.png) |
| Form món (3/3): alias, trạng thái, xóa mềm | sáng | preview | [<img src="ui_admin/content_admin/content_admin_09_food_edit_3_light_preview.png" width="120">](ui_admin/content_admin/content_admin_09_food_edit_3_light_preview.png) |
| Xóa mềm món — xác nhận | tối | preview | [<img src="ui_admin/content_admin/content_admin_10_food_delete_dialog_dark_preview.png" width="120">](ui_admin/content_admin/content_admin_10_food_delete_dialog_dark_preview.png) |
| Xóa mềm món — xác nhận | sáng | preview | [<img src="ui_admin/content_admin/content_admin_10_food_delete_dialog_light_preview.png" width="120">](ui_admin/content_admin/content_admin_10_food_delete_dialog_light_preview.png) |
| Thêm món — lỗi tại trường | tối | preview | [<img src="ui_admin/content_admin/content_admin_11_food_new_errors_dark_preview.png" width="120">](ui_admin/content_admin/content_admin_11_food_new_errors_dark_preview.png) |
| Thêm món — lỗi tại trường | sáng | preview | [<img src="ui_admin/content_admin/content_admin_11_food_new_errors_light_preview.png" width="120">](ui_admin/content_admin/content_admin_11_food_new_errors_light_preview.png) |
| Duyệt món đề xuất | tối | preview | [<img src="ui_admin/content_admin/content_admin_12_suggestions_dark_preview.png" width="120">](ui_admin/content_admin/content_admin_12_suggestions_dark_preview.png) |
| Duyệt món đề xuất | sáng | preview | [<img src="ui_admin/content_admin/content_admin_12_suggestions_light_preview.png" width="120">](ui_admin/content_admin/content_admin_12_suggestions_light_preview.png) |
| Đề xuất — từ chối cần lý do | tối | preview | [<img src="ui_admin/content_admin/content_admin_13_suggestion_reject_dark_preview.png" width="120">](ui_admin/content_admin/content_admin_13_suggestion_reject_dark_preview.png) |
| Đề xuất — từ chối cần lý do | sáng | preview | [<img src="ui_admin/content_admin/content_admin_13_suggestion_reject_light_preview.png" width="120">](ui_admin/content_admin/content_admin_13_suggestion_reject_light_preview.png) |
| Đề xuất — duyệt (nhãn dị ứng) | tối | preview | [<img src="ui_admin/content_admin/content_admin_14_suggestion_approve_dark_preview.png" width="120">](ui_admin/content_admin/content_admin_14_suggestion_approve_dark_preview.png) |
| Đề xuất — duyệt (nhãn dị ứng) | sáng | preview | [<img src="ui_admin/content_admin/content_admin_14_suggestion_approve_light_preview.png" width="120">](ui_admin/content_admin/content_admin_14_suggestion_approve_light_preview.png) |
| Phản hồi nhận diện | tối | preview | [<img src="ui_admin/content_admin/content_admin_15_feedback_dark_preview.png" width="120">](ui_admin/content_admin/content_admin_15_feedback_dark_preview.png) |
| Phản hồi nhận diện | sáng | preview | [<img src="ui_admin/content_admin/content_admin_15_feedback_light_preview.png" width="120">](ui_admin/content_admin/content_admin_15_feedback_light_preview.png) |

### super_admin (44 ảnh)

| Màn / trạng thái | Theme | Loại | Ảnh |
|---|---|---|---|
| Xác thực TOTP (mã giả) | tối | preview | [<img src="ui_admin/super_admin/super_admin_01_totp_dark_preview.png" width="120">](ui_admin/super_admin/super_admin_01_totp_dark_preview.png) |
| Xác thực TOTP (mã giả) | sáng | preview | [<img src="ui_admin/super_admin/super_admin_01_totp_light_preview.png" width="120">](ui_admin/super_admin/super_admin_01_totp_light_preview.png) |
| TOTP — mã sai | tối | preview | [<img src="ui_admin/super_admin/super_admin_02_totp_error_dark_preview.png" width="120">](ui_admin/super_admin/super_admin_02_totp_error_dark_preview.png) |
| TOTP — mã sai | sáng | preview | [<img src="ui_admin/super_admin/super_admin_02_totp_error_light_preview.png" width="120">](ui_admin/super_admin/super_admin_02_totp_error_light_preview.png) |
| Tổng quan (1/3) | tối | preview | [<img src="ui_admin/super_admin/super_admin_03_dashboard_1_dark_preview.png" width="120">](ui_admin/super_admin/super_admin_03_dashboard_1_dark_preview.png) |
| Tổng quan (1/3) | sáng | preview | [<img src="ui_admin/super_admin/super_admin_03_dashboard_1_light_preview.png" width="120">](ui_admin/super_admin/super_admin_03_dashboard_1_light_preview.png) |
| Tổng quan (2/3) | tối | preview | [<img src="ui_admin/super_admin/super_admin_04_dashboard_2_dark_preview.png" width="120">](ui_admin/super_admin/super_admin_04_dashboard_2_dark_preview.png) |
| Tổng quan (2/3) | sáng | preview | [<img src="ui_admin/super_admin/super_admin_04_dashboard_2_light_preview.png" width="120">](ui_admin/super_admin/super_admin_04_dashboard_2_light_preview.png) |
| Tổng quan (3/3) | tối | preview | [<img src="ui_admin/super_admin/super_admin_05_dashboard_3_dark_preview.png" width="120">](ui_admin/super_admin/super_admin_05_dashboard_3_dark_preview.png) |
| Tổng quan (3/3) | sáng | preview | [<img src="ui_admin/super_admin/super_admin_05_dashboard_3_light_preview.png" width="120">](ui_admin/super_admin/super_admin_05_dashboard_3_light_preview.png) |
| Danh sách người dùng | tối | preview | [<img src="ui_admin/super_admin/super_admin_06_users_dark_preview.png" width="120">](ui_admin/super_admin/super_admin_06_users_dark_preview.png) |
| Danh sách người dùng | sáng | preview | [<img src="ui_admin/super_admin/super_admin_06_users_light_preview.png" width="120">](ui_admin/super_admin/super_admin_06_users_light_preview.png) |
| Chi tiết người dùng | tối | preview | [<img src="ui_admin/super_admin/super_admin_07_user_detail_dark_preview.png" width="120">](ui_admin/super_admin/super_admin_07_user_detail_dark_preview.png) |
| Chi tiết người dùng | sáng | preview | [<img src="ui_admin/super_admin/super_admin_07_user_detail_light_preview.png" width="120">](ui_admin/super_admin/super_admin_07_user_detail_light_preview.png) |
| Đổi vai trò — chọn vai trò | tối | preview | [<img src="ui_admin/super_admin/super_admin_08_role_pick_dark_preview.png" width="120">](ui_admin/super_admin/super_admin_08_role_pick_dark_preview.png) |
| Đổi vai trò — chọn vai trò | sáng | preview | [<img src="ui_admin/super_admin/super_admin_08_role_pick_light_preview.png" width="120">](ui_admin/super_admin/super_admin_08_role_pick_light_preview.png) |
| Khóa tài khoản — xác nhận | tối | preview | [<img src="ui_admin/super_admin/super_admin_09_lock_dialog_dark_preview.png" width="120">](ui_admin/super_admin/super_admin_09_lock_dialog_dark_preview.png) |
| Khóa tài khoản — xác nhận | sáng | preview | [<img src="ui_admin/super_admin/super_admin_09_lock_dialog_light_preview.png" width="120">](ui_admin/super_admin/super_admin_09_lock_dialog_light_preview.png) |
| Khóa — thiếu lý do | tối | preview | [<img src="ui_admin/super_admin/super_admin_10_lock_reason_error_dark_preview.png" width="120">](ui_admin/super_admin/super_admin_10_lock_reason_error_dark_preview.png) |
| Khóa — thiếu lý do | sáng | preview | [<img src="ui_admin/super_admin/super_admin_10_lock_reason_error_light_preview.png" width="120">](ui_admin/super_admin/super_admin_10_lock_reason_error_light_preview.png) |
| Nhật ký (audit) | tối | preview | [<img src="ui_admin/super_admin/super_admin_11_audit_dark_preview.png" width="120">](ui_admin/super_admin/super_admin_11_audit_dark_preview.png) |
| Nhật ký (audit) | sáng | preview | [<img src="ui_admin/super_admin/super_admin_11_audit_light_preview.png" width="120">](ui_admin/super_admin/super_admin_11_audit_light_preview.png) |
| Audit — thay đổi trước/sau | tối | preview | [<img src="ui_admin/super_admin/super_admin_12_audit_diff_dark_preview.png" width="120">](ui_admin/super_admin/super_admin_12_audit_diff_dark_preview.png) |
| Audit — thay đổi trước/sau | sáng | preview | [<img src="ui_admin/super_admin/super_admin_12_audit_diff_light_preview.png" width="120">](ui_admin/super_admin/super_admin_12_audit_diff_light_preview.png) |
| Audit — bộ lọc | tối | preview | [<img src="ui_admin/super_admin/super_admin_13_audit_filters_dark_preview.png" width="120">](ui_admin/super_admin/super_admin_13_audit_filters_dark_preview.png) |
| Audit — bộ lọc | sáng | preview | [<img src="ui_admin/super_admin/super_admin_13_audit_filters_light_preview.png" width="120">](ui_admin/super_admin/super_admin_13_audit_filters_light_preview.png) |
| Tab Thêm (mục theo quyền) | tối | preview | [<img src="ui_admin/super_admin/super_admin_14_more_dark_preview.png" width="120">](ui_admin/super_admin/super_admin_14_more_dark_preview.png) |
| Tab Thêm (mục theo quyền) | sáng | preview | [<img src="ui_admin/super_admin/super_admin_14_more_light_preview.png" width="120">](ui_admin/super_admin/super_admin_14_more_light_preview.png) |
| Giám sát AI | tối | preview | [<img src="ui_admin/super_admin/super_admin_15_ai_dark_preview.png" width="120">](ui_admin/super_admin/super_admin_15_ai_dark_preview.png) |
| Giám sát AI | sáng | preview | [<img src="ui_admin/super_admin/super_admin_15_ai_light_preview.png" width="120">](ui_admin/super_admin/super_admin_15_ai_light_preview.png) |
| Tin nhắn bị báo cáo | tối | preview | [<img src="ui_admin/super_admin/super_admin_17_chat_dark_preview.png" width="120">](ui_admin/super_admin/super_admin_17_chat_dark_preview.png) |
| Tin nhắn bị báo cáo | sáng | preview | [<img src="ui_admin/super_admin/super_admin_17_chat_light_preview.png" width="120">](ui_admin/super_admin/super_admin_17_chat_light_preview.png) |
| Cấu hình và chatbot | tối | preview | [<img src="ui_admin/super_admin/super_admin_19_settings_dark_preview.png" width="120">](ui_admin/super_admin/super_admin_19_settings_dark_preview.png) |
| Cấu hình và chatbot | sáng | preview | [<img src="ui_admin/super_admin/super_admin_19_settings_light_preview.png" width="120">](ui_admin/super_admin/super_admin_19_settings_light_preview.png) |
| Phiên bản system prompt | tối | preview | [<img src="ui_admin/super_admin/super_admin_20_prompt_versions_dark_preview.png" width="120">](ui_admin/super_admin/super_admin_20_prompt_versions_dark_preview.png) |
| Phiên bản system prompt | sáng | preview | [<img src="ui_admin/super_admin/super_admin_20_prompt_versions_light_preview.png" width="120">](ui_admin/super_admin/super_admin_20_prompt_versions_light_preview.png) |
| Báo cáo (1/2) | tối | preview | [<img src="ui_admin/super_admin/super_admin_21_reports_dark_preview.png" width="120">](ui_admin/super_admin/super_admin_21_reports_dark_preview.png) |
| Báo cáo (1/2) | sáng | preview | [<img src="ui_admin/super_admin/super_admin_21_reports_light_preview.png" width="120">](ui_admin/super_admin/super_admin_21_reports_light_preview.png) |
| Báo cáo (2/2) | tối | preview | [<img src="ui_admin/super_admin/super_admin_22_reports_2_dark_preview.png" width="120">](ui_admin/super_admin/super_admin_22_reports_2_dark_preview.png) |
| Báo cáo (2/2) | sáng | preview | [<img src="ui_admin/super_admin/super_admin_22_reports_2_light_preview.png" width="120">](ui_admin/super_admin/super_admin_22_reports_2_light_preview.png) |
| Hỗ trợ — danh sách yêu cầu | tối | preview | [<img src="ui_admin/super_admin/super_admin_23_tickets_dark_preview.png" width="120">](ui_admin/super_admin/super_admin_23_tickets_dark_preview.png) |
| Hỗ trợ — danh sách yêu cầu | sáng | preview | [<img src="ui_admin/super_admin/super_admin_23_tickets_light_preview.png" width="120">](ui_admin/super_admin/super_admin_23_tickets_light_preview.png) |
| Sửa cấu hình — hộp thoại | tối | preview | [<img src="ui_admin/super_admin/super_admin_25_setting_edit_dark_preview.png" width="120">](ui_admin/super_admin/super_admin_25_setting_edit_dark_preview.png) |
| Sửa cấu hình — hộp thoại | sáng | preview | [<img src="ui_admin/super_admin/super_admin_25_setting_edit_light_preview.png" width="120">](ui_admin/super_admin/super_admin_25_setting_edit_light_preview.png) |

### Dùng chung (trạng thái) (16 ảnh)

| Màn / trạng thái | Theme | Loại | Ảnh |
|---|---|---|---|
| Tổng quan — không có việc chờ | tối | preview | [<img src="ui_admin/shared/shared_dashboard_pending_empty_dark_preview.png" width="120">](ui_admin/shared/shared_dashboard_pending_empty_dark_preview.png) |
| Tổng quan — không có việc chờ | sáng | preview | [<img src="ui_admin/shared/shared_dashboard_pending_empty_light_preview.png" width="120">](ui_admin/shared/shared_dashboard_pending_empty_light_preview.png) |
| Tổng quan — lỗi đếm việc chờ | tối | preview | [<img src="ui_admin/shared/shared_dashboard_pending_error_dark_preview.png" width="120">](ui_admin/shared/shared_dashboard_pending_error_dark_preview.png) |
| Tổng quan — lỗi đếm việc chờ | sáng | preview | [<img src="ui_admin/shared/shared_dashboard_pending_error_light_preview.png" width="120">](ui_admin/shared/shared_dashboard_pending_error_light_preview.png) |
| Món — rỗng | tối | preview | [<img src="ui_admin/shared/shared_foods_empty_dark_preview.png" width="120">](ui_admin/shared/shared_foods_empty_dark_preview.png) |
| Món — rỗng | sáng | preview | [<img src="ui_admin/shared/shared_foods_empty_light_preview.png" width="120">](ui_admin/shared/shared_foods_empty_light_preview.png) |
| Món — lỗi, thử lại | tối | preview | [<img src="ui_admin/shared/shared_foods_error_dark_preview.png" width="120">](ui_admin/shared/shared_foods_error_dark_preview.png) |
| Món — lỗi, thử lại | sáng | preview | [<img src="ui_admin/shared/shared_foods_error_light_preview.png" width="120">](ui_admin/shared/shared_foods_error_light_preview.png) |
| Món — đang tải | tối | preview | [<img src="ui_admin/shared/shared_foods_loading_dark_preview.png" width="120">](ui_admin/shared/shared_foods_loading_dark_preview.png) |
| Món — đang tải | sáng | preview | [<img src="ui_admin/shared/shared_foods_loading_light_preview.png" width="120">](ui_admin/shared/shared_foods_loading_light_preview.png) |
| Hỗ trợ — rỗng | tối | preview | [<img src="ui_admin/shared/shared_tickets_empty_dark_preview.png" width="120">](ui_admin/shared/shared_tickets_empty_dark_preview.png) |
| Hỗ trợ — rỗng | sáng | preview | [<img src="ui_admin/shared/shared_tickets_empty_light_preview.png" width="120">](ui_admin/shared/shared_tickets_empty_light_preview.png) |
| Hỗ trợ — lỗi, thử lại | tối | preview | [<img src="ui_admin/shared/shared_tickets_error_dark_preview.png" width="120">](ui_admin/shared/shared_tickets_error_dark_preview.png) |
| Hỗ trợ — lỗi, thử lại | sáng | preview | [<img src="ui_admin/shared/shared_tickets_error_light_preview.png" width="120">](ui_admin/shared/shared_tickets_error_light_preview.png) |
| Hỗ trợ — đang tải | tối | preview | [<img src="ui_admin/shared/shared_tickets_loading_dark_preview.png" width="120">](ui_admin/shared/shared_tickets_loading_dark_preview.png) |
| Hỗ trợ — đang tải | sáng | preview | [<img src="ui_admin/shared/shared_tickets_loading_light_preview.png" width="120">](ui_admin/shared/shared_tickets_loading_light_preview.png) |

