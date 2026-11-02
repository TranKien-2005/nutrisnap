# Ảnh giao diện NutriSnap

Các ảnh và sơ đồ cũ trong thư mục này (`ui_2026_*.png`, `gd8b_*`, sơ đồ PlantUML) giữ nguyên. Mục dưới đây là bộ ảnh bản cuối.

## Bộ ảnh bản cuối (02–03/11/2026)

| Mục | Giá trị |
|---|---|
| Ngày chụp | 02/11/2026 (đăng xuất, admin preview) và 03/11/2026 00:00–00:25 (người dùng đăng nhập) |
| Phiên bản code | APK debug build từ mã app của commit `1115740` (nâng cấp quản trị); sau commit này chỉ đổi mã kiểm thử và tài liệu |
| Thiết bị | Emulator `Pixel_8`, Android 17, 1080×2400, hướng dọc |
| Ngôn ngữ / theme | Tiếng Việt; bộ chính chế độ sáng, bổ sung chế độ tối |
| Nén | PNG 256 màu để giảm dung lượng repo (không đổi bố cục) |

**Hai loại ảnh:**

- **Chạy thật** (không có hậu tố `_preview`): `adb exec-out screencap` trên app thật trỏ Render, tài khoản demo do sinh viên đăng nhập. Chỉ có ở phía người dùng.
- **Dữ liệu cá nhân đã che** (khối xám): tên hiển thị, email, tuổi, ngày sinh, chiều cao, cân nặng, BMI, cân nặng mục tiêu của tài khoản demo. Vùng che lấy theo cây giao diện lúc chụp; ảnh hộp thoại phủ lên màn có dữ liệu được che thủ công và đã soát lại.
- **Dữ liệu demo tạo ra khi chụp** (trên production, tài khoản demo): 1 bữa nhập tay "Phở bò" ngày 02/11, 1 yêu cầu hỗ trợ "Demo chup anh…", 1 thực đơn 1 ngày (1 lượt gọi AI). Không xóa tài khoản, không gửi email, không rút đồng ý AI, không ghi cân nặng, không đổi hồ sơ hay mật khẩu.
- Ảnh món ăn đưa vào máy ảo để thử: "Pho-Beef-Noodles-2008.jpg" của Kham Tran, Wikimedia Commons, giấy phép CC BY 3.0 (đã bỏ metadata); không nằm trong repo.
- Ảnh thiết lập hồ sơ ban đầu (03/11) chụp trên một tài khoản khác chưa hoàn tất hồ sơ, chỉ xem, không nhập và không lưu; tên hiển thị đã che.
- Tài khoản demo có vai trò quản trị nên tab Hồ sơ hiện mục "Quản trị"; tài khoản `user` thường không có mục này.
- **Preview** (hậu tố `_preview`): màn quản trị đặt `FLAG_SECURE` nên ảnh chụp hệ thống bị loại. Ảnh được vẽ từ chính cây view của app trong `AdminUiCaptureTest` với **dữ liệu giả** (`-e adminCapture true`). Đây là ảnh minh họa bố cục, **không phải bằng chứng chạy nghiệp vụ thật**. `FLAG_SECURE` không bị tắt.

**Quyền trong preview** lấy đúng `ROLE_PERMISSIONS` của `backend/app/services/admin_service.py`:

| Vai trò | Tab dưới | Mục trong "Thêm" | Khác biệt đáng chú ý |
|---|---|---|---|
| support | Tổng quan, Người dùng, Thêm | Hỗ trợ người dùng | Khóa/mở khóa và gửi email đặt lại chỉ với tài khoản `user`; tài khoản admin chỉ xem; không đổi vai trò; không có món ăn, nhật ký |
| content_admin | Tổng quan, Món ăn, Thêm | Duyệt món đề xuất, Phản hồi nhận diện | Thêm/sửa/xóa mềm món, CSV, xuất tập huấn luyện; không có người dùng, nhật ký, hỗ trợ |
| super_admin | Tổng quan, Món ăn, Người dùng, Nhật ký, Thêm | Hỗ trợ, Duyệt món, Phản hồi, Giám sát AI, Tin bị báo cáo, Cấu hình và chatbot, Báo cáo | Cần TOTP; đổi vai trò; cấu hình, prompt |

Ảnh menu không chứng minh phân quyền. Bằng chứng kiểm thử: [docs/eval/admin_final.md](../eval/admin_final.md).

**Tổng:** 193 ảnh — người dùng 77 (chạy thật; 68 sáng, 9 tối), support 26, content_admin 30, super_admin 44, dùng chung 16 (116 preview; mỗi màn có bản sáng và tối).

### Chưa chụp được

| Phần | Lý do | Bước tiếp |
|---|---|---|
| Kết quả nhận diện ảnh (món khớp, độ tin cậy thấp, không phải món ăn), đang nhận diện | 03/11: đã có ảnh món ăn trong `Pictures` của máy ảo và MediaStore đã nhận; nhưng phiên trên máy ảo đã chuyển sang một tài khoản **chưa hoàn tất hồ sơ**, nên không vào được nút chụp nếu không lưu hồ sơ (ghi dữ liệu). Camera ảo không có hình | Đăng nhập lại tài khoản demo đã có hồ sơ rồi chọn ảnh `pho_bo_demo.jpg` (sẽ gọi Gemini 1 lần) |
| Màn cắt ảnh đại diện, hồ sơ sau khi đổi ảnh | Màn Hồ sơ nằm sau bước thiết lập hồ sơ của tài khoản đang đăng nhập | Như trên (hủy trước khi lưu ảnh) |
| Màn đồng ý AI lần đầu | Tài khoản đã đồng ý; không rút đồng ý thật để lấy ảnh | Dùng tài khoản mới chưa đồng ý |
| Cân nặng có dữ liệu, hỏi tính lại mục tiêu | Không ghi dữ liệu sức khỏe thật để lấy ảnh | Tài khoản demo có sẵn cân nặng |
| Thông báo có nội dung, trao đổi có trả lời của admin | Chưa có thông báo; admin chưa trả lời yêu cầu demo | Admin trả lời yêu cầu #2 rồi chụp lại |
| Lưu file xuất dữ liệu, hộp thoại chọn file CSV, camera | Màn của hệ thống Android, không phải app | — |
| Admin chạy thật trên Render | `FLAG_SECURE`; chỉ có preview | Nghiệp vụ xem bằng chứng kiểm thử |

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

### Người dùng — hồ sơ, mục tiêu (11 ảnh)

| Màn / trạng thái | Theme | Loại | Ảnh |
|---|---|---|---|
| Đổi mật khẩu | sáng | chạy thật | [<img src="ui_user/profile/user_change_password_dialog_light.png" width="120">](ui_user/profile/user_change_password_dialog_light.png) |
| Hồ sơ (tên, email, chỉ số đã che) | tối | chạy thật | [<img src="ui_user/profile/user_profile_detail_dark.png" width="120">](ui_user/profile/user_profile_detail_dark.png) |
| Hồ sơ (tên, email, chỉ số đã che) | sáng | chạy thật | [<img src="ui_user/profile/user_profile_detail_light.png" width="120">](ui_user/profile/user_profile_detail_light.png) |
| Sửa hồ sơ và mục tiêu (1/3, đã che) | sáng | chạy thật | [<img src="ui_user/profile/user_profile_edit_1_light.png" width="120">](ui_user/profile/user_profile_edit_1_light.png) |
| Sửa hồ sơ và mục tiêu (2/3) | sáng | chạy thật | [<img src="ui_user/profile/user_profile_edit_2_light.png" width="120">](ui_user/profile/user_profile_edit_2_light.png) |
| Sửa hồ sơ và mục tiêu (3/3): kết quả tính | sáng | chạy thật | [<img src="ui_user/profile/user_profile_edit_3_light.png" width="120">](ui_user/profile/user_profile_edit_3_light.png) |
| Thiết lập hồ sơ ban đầu (1/3, tên đã che) | sáng | chạy thật | [<img src="ui_user/profile/user_profile_setup_1_light.png" width="120">](ui_user/profile/user_profile_setup_1_light.png) |
| Thiết lập hồ sơ ban đầu (2/3) | sáng | chạy thật | [<img src="ui_user/profile/user_profile_setup_2_light.png" width="120">](ui_user/profile/user_profile_setup_2_light.png) |
| Thiết lập hồ sơ ban đầu (3/3) | sáng | chạy thật | [<img src="ui_user/profile/user_profile_setup_3_light.png" width="120">](ui_user/profile/user_profile_setup_3_light.png) |
| Tab Hồ sơ (tên, email đã che) | tối | chạy thật | [<img src="ui_user/profile/user_profile_tab_dark.png" width="120">](ui_user/profile/user_profile_tab_dark.png) |
| Tab Hồ sơ (tên, email đã che) | sáng | chạy thật | [<img src="ui_user/profile/user_profile_tab_light.png" width="120">](ui_user/profile/user_profile_tab_light.png) |

### Người dùng — trang chủ, nhật ký (13 ảnh)

| Màn / trạng thái | Theme | Loại | Ảnh |
|---|---|---|---|
| Nhật ký | tối | chạy thật | [<img src="ui_user/home_diary/user_diary_dark.png" width="120">](ui_user/home_diary/user_diary_dark.png) |
| Nhật ký — chọn ngày trên lịch | sáng | chạy thật | [<img src="ui_user/home_diary/user_diary_pick_date_light.png" width="120">](ui_user/home_diary/user_diary_pick_date_light.png) |
| Nhật ký — ngày trống | sáng | chạy thật | [<img src="ui_user/home_diary/user_diary_today_light.png" width="120">](ui_user/home_diary/user_diary_today_light.png) |
| Nhật ký — có bữa ăn | sáng | chạy thật | [<img src="ui_user/home_diary/user_diary_with_meal_light.png" width="120">](ui_user/home_diary/user_diary_with_meal_light.png) |
| Trang chủ — phần dưới (cuộn) | sáng | chạy thật | [<img src="ui_user/home_diary/user_home_today_empty_2_light.png" width="120">](ui_user/home_diary/user_home_today_empty_2_light.png) |
| Trang chủ — chưa có bữa hôm nay | tối | chạy thật | [<img src="ui_user/home_diary/user_home_today_empty_dark.png" width="120">](ui_user/home_diary/user_home_today_empty_dark.png) |
| Trang chủ — chưa có bữa hôm nay | sáng | chạy thật | [<img src="ui_user/home_diary/user_home_today_empty_light.png" width="120">](ui_user/home_diary/user_home_today_empty_light.png) |
| Trang chủ — có bữa ăn (tên đã che) | sáng | chạy thật | [<img src="ui_user/home_diary/user_home_with_meal_light.png" width="120">](ui_user/home_diary/user_home_with_meal_light.png) |
| Sao chép bữa — chọn ngày | sáng | chạy thật | [<img src="ui_user/home_diary/user_meal_copy_dialog_light.png" width="120">](ui_user/home_diary/user_meal_copy_dialog_light.png) |
| Xóa bữa — xác nhận | sáng | chạy thật | [<img src="ui_user/home_diary/user_meal_delete_confirm_light.png" width="120">](ui_user/home_diary/user_meal_delete_confirm_light.png) |
| Chi tiết bữa (bottom sheet) | sáng | chạy thật | [<img src="ui_user/home_diary/user_meal_detail_sheet_light.png" width="120">](ui_user/home_diary/user_meal_detail_sheet_light.png) |
| Sửa bữa — xác nhận bỏ thay đổi | sáng | chạy thật | [<img src="ui_user/home_diary/user_meal_edit_discard_dialog_light.png" width="120">](ui_user/home_diary/user_meal_edit_discard_dialog_light.png) |
| Sửa bữa | sáng | chạy thật | [<img src="ui_user/home_diary/user_meal_edit_light.png" width="120">](ui_user/home_diary/user_meal_edit_light.png) |

### Người dùng — ghi món (10 ảnh)

| Màn / trạng thái | Theme | Loại | Ảnh |
|---|---|---|---|
| Ghi bữa ăn (chụp / thư viện / nhập tay) | tối | chạy thật | [<img src="ui_user/food_recognition/user_capture_dark.png" width="120">](ui_user/food_recognition/user_capture_dark.png) |
| Ghi bữa ăn (chụp / thư viện / nhập tay) | sáng | chạy thật | [<img src="ui_user/food_recognition/user_capture_light.png" width="120">](ui_user/food_recognition/user_capture_light.png) |
| Tạo món riêng / đề xuất | sáng | chạy thật | [<img src="ui_user/food_recognition/user_custom_food_form_light.png" width="120">](ui_user/food_recognition/user_custom_food_form_light.png) |
| Tìm món — trống | sáng | chạy thật | [<img src="ui_user/food_recognition/user_food_search_empty_light.png" width="120">](ui_user/food_recognition/user_food_search_empty_light.png) |
| Tìm món không dấu ("pho") | sáng | chạy thật | [<img src="ui_user/food_recognition/user_food_search_results_light.png" width="120">](ui_user/food_recognition/user_food_search_results_light.png) |
| Nhập tay món ăn | sáng | chạy thật | [<img src="ui_user/food_recognition/user_manual_item_dialog_light.png" width="120">](ui_user/food_recognition/user_manual_item_dialog_light.png) |
| Nhập bữa — chưa có món | sáng | chạy thật | [<img src="ui_user/food_recognition/user_manual_meal_empty_light.png" width="120">](ui_user/food_recognition/user_manual_meal_empty_light.png) |
| Nhập bữa — đã có món, chỉnh gam | sáng | chạy thật | [<img src="ui_user/food_recognition/user_meal_draft_one_item_light.png" width="120">](ui_user/food_recognition/user_meal_draft_one_item_light.png) |
| Món của tôi — trống | sáng | chạy thật | [<img src="ui_user/food_recognition/user_my_foods_light.png" width="120">](ui_user/food_recognition/user_my_foods_light.png) |
| Chọn khẩu phần | sáng | chạy thật | [<img src="ui_user/food_recognition/user_serving_picker_light.png" width="120">](ui_user/food_recognition/user_serving_picker_light.png) |

### Người dùng — thống kê, nước, cân nặng (10 ảnh)

| Màn / trạng thái | Theme | Loại | Ảnh |
|---|---|---|---|
| Thống kê 7 ngày (2/3) | sáng | chạy thật | [<img src="ui_user/stats/user_stats_7days_2_light.png" width="120">](ui_user/stats/user_stats_7days_2_light.png) |
| Thống kê 7 ngày (3/3) | sáng | chạy thật | [<img src="ui_user/stats/user_stats_7days_3_light.png" width="120">](ui_user/stats/user_stats_7days_3_light.png) |
| Thống kê 7 ngày (1/3) | sáng | chạy thật | [<img src="ui_user/stats/user_stats_7days_light.png" width="120">](ui_user/stats/user_stats_7days_light.png) |
| Thống kê 7 ngày | tối | chạy thật | [<img src="ui_user/stats/user_stats_dark.png" width="120">](ui_user/stats/user_stats_dark.png) |
| Thống kê — khoảng không có dữ liệu | sáng | chạy thật | [<img src="ui_user/stats/user_stats_empty_range_light.png" width="120">](ui_user/stats/user_stats_empty_range_light.png) |
| Thống kê — chọn khoảng ngày | sáng | chạy thật | [<img src="ui_user/stats/user_stats_range_picker_light.png" width="120">](ui_user/stats/user_stats_range_picker_light.png) |
| Nước uống — 7 ngày | sáng | chạy thật | [<img src="ui_user/stats/user_water_7days_light.png" width="120">](ui_user/stats/user_water_7days_light.png) |
| Nước — nhập số ml | sáng | chạy thật | [<img src="ui_user/stats/user_water_custom_dialog_light.png" width="120">](ui_user/stats/user_water_custom_dialog_light.png) |
| Nước uống | sáng | chạy thật | [<img src="ui_user/stats/user_water_light.png" width="120">](ui_user/stats/user_water_light.png) |
| Cân nặng — chưa có dữ liệu | sáng | chạy thật | [<img src="ui_user/stats/user_weight_light.png" width="120">](ui_user/stats/user_weight_light.png) |

### Người dùng — trợ lý AI (13 ảnh)

| Màn / trạng thái | Theme | Loại | Ảnh |
|---|---|---|---|
| Chính sách bảo mật | sáng | chạy thật | [<img src="ui_user/assistant/user_ai_privacy_dialog_light.png" width="120">](ui_user/assistant/user_ai_privacy_dialog_light.png) |
| Rút đồng ý AI — xác nhận | sáng | chạy thật | [<img src="ui_user/assistant/user_ai_revoke_confirm_light.png" width="120">](ui_user/assistant/user_ai_revoke_confirm_light.png) |
| Cài đặt AI — trạng thái đồng ý | sáng | chạy thật | [<img src="ui_user/assistant/user_ai_settings_consent_light.png" width="120">](ui_user/assistant/user_ai_settings_consent_light.png) |
| Trợ lý — trò chuyện có lịch sử | tối | chạy thật | [<img src="ui_user/assistant/user_chat_history_dark.png" width="120">](ui_user/assistant/user_chat_history_dark.png) |
| Trợ lý — trò chuyện có lịch sử | sáng | chạy thật | [<img src="ui_user/assistant/user_chat_history_light.png" width="120">](ui_user/assistant/user_chat_history_light.png) |
| Trợ lý — menu Tải lại / Xóa lịch sử | sáng | chạy thật | [<img src="ui_user/assistant/user_chat_overflow_menu_light.png" width="120">](ui_user/assistant/user_chat_overflow_menu_light.png) |
| Báo cáo câu trả lời | sáng | chạy thật | [<img src="ui_user/assistant/user_chat_report_dialog_light.png" width="120">](ui_user/assistant/user_chat_report_dialog_light.png) |
| Nhận xét ngày | sáng | chạy thật | [<img src="ui_user/assistant/user_insights_tab_light.png" width="120">](ui_user/assistant/user_insights_tab_light.png) |
| Thực đơn — đang tạo | sáng | chạy thật | [<img src="ui_user/assistant/user_menu_generating_light.png" width="120">](ui_user/assistant/user_menu_generating_light.png) |
| Thực đơn 1 ngày (2/3): đổi món, dị ứng | sáng | chạy thật | [<img src="ui_user/assistant/user_menu_result_2_light.png" width="120">](ui_user/assistant/user_menu_result_2_light.png) |
| Thực đơn 1 ngày (3/3): thêm vào nhật ký | sáng | chạy thật | [<img src="ui_user/assistant/user_menu_result_3_light.png" width="120">](ui_user/assistant/user_menu_result_3_light.png) |
| Thực đơn 1 ngày (1/3) | sáng | chạy thật | [<img src="ui_user/assistant/user_menu_result_light.png" width="120">](ui_user/assistant/user_menu_result_light.png) |
| Thực đơn — chưa có | sáng | chạy thật | [<img src="ui_user/assistant/user_menu_tab_light.png" width="120">](ui_user/assistant/user_menu_tab_light.png) |

### Người dùng — tiện ích, hỗ trợ (10 ảnh)

| Màn / trạng thái | Theme | Loại | Ảnh |
|---|---|---|---|
| Thành tích, chuỗi ngày | sáng | chạy thật | [<img src="ui_user/settings_support/user_badges_light.png" width="120">](ui_user/settings_support/user_badges_light.png) |
| Xóa tài khoản — nhập mật khẩu (đã hủy) | sáng | chạy thật | [<img src="ui_user/settings_support/user_delete_account_confirm_light.png" width="120">](ui_user/settings_support/user_delete_account_confirm_light.png) |
| Thông báo — trống | sáng | chạy thật | [<img src="ui_user/settings_support/user_notifications_light.png" width="120">](ui_user/settings_support/user_notifications_light.png) |
| Nhắc nhở — chọn giờ | sáng | chạy thật | [<img src="ui_user/settings_support/user_reminder_time_light.png" width="120">](ui_user/settings_support/user_reminder_time_light.png) |
| Cài đặt (giao diện, ngôn ngữ, nhắc nhở, quyền riêng tư) | sáng | chạy thật | [<img src="ui_user/settings_support/user_settings_1_light.png" width="120">](ui_user/settings_support/user_settings_1_light.png) |
| Hỗ trợ — chưa có yêu cầu | sáng | chạy thật | [<img src="ui_user/settings_support/user_support_list_light.png" width="120">](ui_user/settings_support/user_support_list_light.png) |
| Hỗ trợ — danh sách có yêu cầu | sáng | chạy thật | [<img src="ui_user/settings_support/user_support_list_with_ticket_light.png" width="120">](ui_user/settings_support/user_support_list_with_ticket_light.png) |
| Hỗ trợ — gửi yêu cầu | sáng | chạy thật | [<img src="ui_user/settings_support/user_support_new_dialog_light.png" width="120">](ui_user/settings_support/user_support_new_dialog_light.png) |
| Hỗ trợ — đã nhập nội dung | sáng | chạy thật | [<img src="ui_user/settings_support/user_support_new_filled_light.png" width="120">](ui_user/settings_support/user_support_new_filled_light.png) |
| Hỗ trợ — trao đổi | sáng | chạy thật | [<img src="ui_user/settings_support/user_support_thread_light.png" width="120">](ui_user/settings_support/user_support_thread_light.png) |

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

## Sơ đồ hệ thống

30 sơ đồ PlantUML vẽ lại theo mã nguồn ngày 03/11/2026; nguồn và giải thích phạm vi ở [../diagrams/README.md](../diagrams/README.md). Mỗi sơ đồ có PNG và SVG trong `diagrams/`.

| Mã | Sơ đồ | Ảnh |
|---|---|---|
| A1 | Ngữ cảnh | [<img src="diagrams/a1_ngu_canh.png" width="160">](diagrams/a1_ngu_canh.png) · [SVG](diagrams/a1_ngu_canh.svg) |
| A2 | Kiến trúc hệ thống | [<img src="diagrams/a2_kien_truc_he_thong.png" width="160">](diagrams/a2_kien_truc_he_thong.png) · [SVG](diagrams/a2_kien_truc_he_thong.svg) |
| A3 | Kiến trúc phần mềm | [<img src="diagrams/a3_kien_truc_phan_mem.png" width="160">](diagrams/a3_kien_truc_phan_mem.png) · [SVG](diagrams/a3_kien_truc_phan_mem.svg) |
| A4 | Triển khai | [<img src="diagrams/a4_trien_khai.png" width="160">](diagrams/a4_trien_khai.png) · [SVG](diagrams/a4_trien_khai.svg) |
| A5 | Điều hướng người dùng | [<img src="diagrams/a5_dieu_huong_nguoi_dung.png" width="160">](diagrams/a5_dieu_huong_nguoi_dung.png) · [SVG](diagrams/a5_dieu_huong_nguoi_dung.svg) |
| A6 | Điều hướng quản trị | [<img src="diagrams/a6_dieu_huong_quan_tri.png" width="160">](diagrams/a6_dieu_huong_quan_tri.png) · [SVG](diagrams/a6_dieu_huong_quan_tri.svg) |
| B1 | Use case tổng quát | [<img src="diagrams/b1_usecase_tong_quat.png" width="160">](diagrams/b1_usecase_tong_quat.png) · [SVG](diagrams/b1_usecase_tong_quat.svg) |
| B2 | Use case người dùng | [<img src="diagrams/b2_usecase_nguoi_dung.png" width="160">](diagrams/b2_usecase_nguoi_dung.png) · [SVG](diagrams/b2_usecase_nguoi_dung.svg) |
| B3 | Use case quản trị | [<img src="diagrams/b3_usecase_quan_tri.png" width="160">](diagrams/b3_usecase_quan_tri.png) · [SVG](diagrams/b3_usecase_quan_tri.svg) |
| C1 | ERD tổng quan | [<img src="diagrams/c1_erd_tong_quan.png" width="160">](diagrams/c1_erd_tong_quan.png) · [SVG](diagrams/c1_erd_tong_quan.svg) |
| C2 | ERD tài khoản | [<img src="diagrams/c2_erd_tai_khoan.png" width="160">](diagrams/c2_erd_tai_khoan.png) · [SVG](diagrams/c2_erd_tai_khoan.svg) |
| C3 | ERD món, bữa ăn | [<img src="diagrams/c3_erd_mon_bua_an.png" width="160">](diagrams/c3_erd_mon_bua_an.png) · [SVG](diagrams/c3_erd_mon_bua_an.svg) |
| C4 | ERD AI | [<img src="diagrams/c4_erd_ai.png" width="160">](diagrams/c4_erd_ai.png) · [SVG](diagrams/c4_erd_ai.svg) |
| C5 | ERD quản trị, hỗ trợ | [<img src="diagrams/c5_erd_quan_tri_ho_tro.png" width="160">](diagrams/c5_erd_quan_tri_ho_tro.png) · [SVG](diagrams/c5_erd_quan_tri_ho_tro.svg) |
| D01 | Xác thực | [<img src="diagrams/d01_seq_xac_thuc.png" width="160">](diagrams/d01_seq_xac_thuc.png) · [SVG](diagrams/d01_seq_xac_thuc.svg) |
| D02 | Hồ sơ, mục tiêu | [<img src="diagrams/d02_seq_ho_so_muc_tieu.png" width="160">](diagrams/d02_seq_ho_so_muc_tieu.png) · [SVG](diagrams/d02_seq_ho_so_muc_tieu.svg) |
| D03 | Nhận diện, lưu bữa | [<img src="diagrams/d03_seq_nhan_dien_luu_bua.png" width="160">](diagrams/d03_seq_nhan_dien_luu_bua.png) · [SVG](diagrams/d03_seq_nhan_dien_luu_bua.svg) |
| D04 | Sửa/xóa bữa, thống kê | [<img src="diagrams/d04_seq_sua_xoa_bua_thong_ke.png" width="160">](diagrams/d04_seq_sua_xoa_bua_thong_ke.png) · [SVG](diagrams/d04_seq_sua_xoa_bua_thong_ke.svg) |
| D05 | Chatbot | [<img src="diagrams/d05_seq_chatbot.png" width="160">](diagrams/d05_seq_chatbot.png) · [SVG](diagrams/d05_seq_chatbot.svg) |
| D06 | Thực đơn | [<img src="diagrams/d06_seq_thuc_don.png" width="160">](diagrams/d06_seq_thuc_don.png) · [SVG](diagrams/d06_seq_thuc_don.svg) |
| D07 | Vào quản trị, TOTP | [<img src="diagrams/d07_seq_vao_quan_tri.png" width="160">](diagrams/d07_seq_vao_quan_tri.png) · [SVG](diagrams/d07_seq_vao_quan_tri.svg) |
| D08 | Nhập CSV | [<img src="diagrams/d08_seq_nhap_csv.png" width="160">](diagrams/d08_seq_nhap_csv.png) · [SVG](diagrams/d08_seq_nhap_csv.svg) |
| D09 | Đề xuất món | [<img src="diagrams/d09_seq_duyet_de_xuat.png" width="160">](diagrams/d09_seq_duyet_de_xuat.png) · [SVG](diagrams/d09_seq_duyet_de_xuat.svg) |
| D10 | Hỗ trợ | [<img src="diagrams/d10_seq_ho_tro.png" width="160">](diagrams/d10_seq_ho_tro.png) · [SVG](diagrams/d10_seq_ho_tro.svg) |
| D11 | Ảnh đại diện | [<img src="diagrams/d11_seq_anh_dai_dien.png" width="160">](diagrams/d11_seq_anh_dai_dien.png) · [SVG](diagrams/d11_seq_anh_dai_dien.svg) |
| D12 | Xuất, xóa tài khoản | [<img src="diagrams/d12_seq_xuat_xoa_tai_khoan.png" width="160">](diagrams/d12_seq_xuat_xoa_tai_khoan.png) · [SVG](diagrams/d12_seq_xuat_xoa_tai_khoan.svg) |
| E1 | Hoạt động nhận diện | [<img src="diagrams/e1_hd_nhan_dien.png" width="160">](diagrams/e1_hd_nhan_dien.png) · [SVG](diagrams/e1_hd_nhan_dien.svg) |
| E2 | Hoạt động duyệt đề xuất | [<img src="diagrams/e2_hd_duyet_de_xuat.png" width="160">](diagrams/e2_hd_duyet_de_xuat.png) · [SVG](diagrams/e2_hd_duyet_de_xuat.svg) |
| E3 | Trạng thái yêu cầu hỗ trợ | [<img src="diagrams/e3_tt_yeu_cau_ho_tro.png" width="160">](diagrams/e3_tt_yeu_cau_ho_tro.png) · [SVG](diagrams/e3_tt_yeu_cau_ho_tro.svg) |
| E4 | Hoạt động kiểm quyền admin | [<img src="diagrams/e4_hd_kiem_quyen_admin.png" width="160">](diagrams/e4_hd_kiem_quyen_admin.png) · [SVG](diagrams/e4_hd_kiem_quyen_admin.svg) |
