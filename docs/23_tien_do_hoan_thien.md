# Tiến độ hoàn thiện và checklist bàn giao

Cập nhật: **02/11/2026**, sau commit `f48c50a`. Mốc 1/5: chốt hiện trạng. Chưa sửa chức năng trong mốc này.

Tài liệu này đối chiếu yêu cầu (`01_dac_ta_yeu_cau.md`, kế hoạch `NutriSnap_TaiLieu_KeHoach.md`) với **mã nguồn hiện tại**, không chỉ với báo cáo giai đoạn. Mỗi mục có tiêu chí hoàn thành và bằng chứng. Bằng chứng ghi ngày; bằng chứng trước 02/11 là **lịch sử**, không phải kết quả chạy lại.

## 0. Ký hiệu trạng thái

| Ký hiệu | Nghĩa |
|---|---|
| ✅ Đã kiểm thử | Có code và có bằng chứng chạy thật (Render/Supabase hoặc emulator) ghi trong `docs/eval/` hoặc tài liệu giai đoạn |
| 🟦 Đã triển khai | Có code (và có thể có test giả lập), nhưng chưa có bằng chứng chạy trên backend thật hoặc trên app |
| 🟨 Một phần | Chỉ làm được một phần tiêu chí; phần thiếu ghi ở cột Ghi chú |
| ⬜ Chưa làm | Trong phạm vi nhưng chưa có code |
| ⛔ Ngoài phạm vi | Đã quyết định không làm hoặc hoãn; ghi vào phạm vi bàn giao, không tính là hoàn thành |
| 👤 Cần người dùng | Chỉ sinh viên làm được (email thật, điện thoại thật, chạy SQL production, khóa ký...) |

## 1. Hiện trạng môi trường ngày 02/11

| Mục | Trạng thái |
|---|---|
| Git | `main` trùng `origin/main` (`f48c50a`); chỉ có thay đổi `.idea/` của IDE |
| Render | `/health` trả `ok`; OpenAPI có 91 đường dẫn, **đã có** `/me/avatar`, `/support/*`, `/admin/tickets*` → backend Render đã chạy code của 3 commit ngày 02/11 (kiểm tra chỉ đọc, 02/11) |
| Supabase production | **Chưa biết** `14_support.sql` đã chạy chưa. Máy này không có `backend/.env` hay publishable key trong `local.properties` nên không kiểm tra được. Nếu chưa chạy, `/support/*` và `/admin/tickets*` sẽ lỗi trên production 👤 |
| Backend local | Đã tạo `backend/.venv` (trên ổ D) nhưng **chưa cài thư viện**; chưa chạy được pytest trên máy này (vẫn đúng ngày 02/11 tối) |
| Android | Emulator `emulator-5554` (AVD ở `D:\Android_AVD`); SDK `D:\AndroidSDK`, Gradle home `D:\GradleHome`. Build Android chạy bằng Gradle dòng lệnh với TEMP/`java.io.tmpdir` trỏ `D:\tmp` chỉ trong lệnh (không đổi file cấu hình repo) |
| Ổ C | 02/11 sáng còn khoảng 26 MB; tối dao động **0,3–2,25 GB** (người dùng đã giải phóng một phần, nhưng dung lượng vẫn tụt trong lúc build dù TEMP của build ở D, có thể do tiến trình khác). TEMP của hệ thống vẫn ở C — đặt TEMP trên D chỉ là biện pháp tạm cho từng lệnh |
| VS Code | Tiện ích Java của VS Code báo thiếu `javals.gradle`. Đây là lỗi của language server trong editor, **không phải** lỗi build Android: Gradle dòng lệnh build thành công. Chưa xử lý, chưa xóa cache |
| Điện thoại thật | Không có → giới hạn kiểm chứng, ghi ở mục 7 |

## 2. Ưu tiên rủi ro (làm trước ở Mốc 2–4)

| # | Rủi ro | Loại | Việc cần làm |
|---|---|---|---|
| R1 | `14_support.sql` có thể chưa chạy trên production trong khi Render đã deploy code hỗ trợ | Lỗi chức năng trên bản demo | Sinh viên xác nhận trong SQL Editor (truy vấn chỉ đọc ở Mốc 3); nếu chưa có, chạy theo thứ tự ở mục 6 |
| R2 | Hỗ trợ và ảnh đại diện (02/11) **chưa có bằng chứng chạy thật** nào: chỉ có test offline viết cùng commit, chưa ai chạy lại; `support_test.sql` chưa có bằng chứng đã chạy | Chưa kiểm chứng | Chạy pytest, SQL test trên Supabase test, thử trên emulator |
| R3 | Ghép món AI đổi sang khớp chặt (b993b36) và dữ liệu 230 → 483 món: dữ liệu mới đã nhập vào production chưa? | Sai dinh dưỡng / không khớp món | Đối chiếu số món trên production qua `GET /foods` khi đăng nhập; kiểm tra lại `recipes.csv` bằng `food_data_report.py` |
| R4 | Cảnh báo dị ứng (U18) chỉ có ở thực đơn gợi ý; màn kết quả nhận diện và nhập tay không cảnh báo món chứa chất dị ứng của người dùng | Thiếu an toàn | Xem xét thêm cảnh báo ở màn kết quả (Mốc 2), dữ liệu nhãn dị ứng đã có |
| R5 | Bốn lần 503/timeout ngày 25/10 chưa rõ nguyên nhân; Render gói free ngủ | Không đăng nhập được khi demo | Kịch bản đánh thức Render trước demo, kiểm tra thông báo "máy chủ chậm" (`SlowServerNotice`) |
| R6 | Tiếng Anh: khoảng **500 chuỗi tiếng Việt viết thẳng trong Java** (khoảng 300 ở khu quản trị) và lỗi từ backend luôn tiếng Việt | Hoàn thiện | Chuyển chuỗi phía người dùng sang `strings.xml`; khu quản trị có thể ghi giới hạn |

## 3. Chức năng người dùng

| Mã | Chức năng | Trạng thái | Tiêu chí hoàn thành | Bằng chứng | Ghi chú / còn thiếu |
|---|---|---|---|---|---|
| U01 | Đăng ký, đồng ý điều khoản | ✅ | Đăng ký đúng BR01/BR02, lỗi hiện rõ | GĐ12 API 170/170 và UI 27/27 (01/11, [api](eval/gd12_render_api.json), [ui](eval/gd12_render_ui.json)) | |
| U02 | Đăng nhập, đăng xuất, làm mới token | ✅ | Sai mật khẩu báo lỗi; token hết hạn tự làm mới; hết phiên về màn đăng nhập | GĐ12 (01/11); `TokenAuthenticator` | Quên mật khẩu bằng email thật **chưa thử** 👤 |
| U03–U04 | Hồ sơ, mục tiêu, BMI/BMR/TDEE/macro | ✅ | Công thức BR05–BR10; chặn `lose` cho nhóm hạn chế | `CalorieCalculatorTest`; GĐ12 API | Chưa chạy lại unit test ngày 02/11 |
| U05 | Sửa hồ sơ, đổi mật khẩu | ✅ | Lưu được; đổi mật khẩu cần mật khẩu cũ | GĐ12 API (01/11) | |
| U05 | **Ảnh đại diện + màn cắt ảnh** (mới 02/11) | 🟦 | Chọn ảnh → cắt tròn → lưu; ảnh cũ bị xóa; bỏ EXIF; ảnh hiện ở tab Hồ sơ và màn Hồ sơ; xóa tài khoản xóa cả ảnh | `test_avatar.py`, `CropMathTest` (viết cùng commit, **chưa chạy lại**); Render có `/me/avatar` | Chưa thử trên emulator; chưa thử xoay màn cắt ảnh; bucket `avatars` đã có từ `03_storage.sql` (giới hạn 2 MB, ảnh lưu 512 px nên đủ) |
| U06 | Chụp/chọn ảnh, AI nhận diện | 🟨 | Chụp và chọn ảnh chạy trên app; ảnh không phải món ăn bị từ chối; lỗi mạng/429 không crash | GĐ12: chỉ qua **API** với 1 ảnh món + 1 ảnh không phải món (01/11) | **Chưa bấm thử trên app**; quyền camera bị từ chối chưa thử |
| U07 | Xác nhận, chỉnh kết quả, lưu bữa | 🟨 | Đổi món, đổi gram, thêm/xóa món; BR12/BR13; lưu không trùng (idempotency) | API GĐ12; `MealEditDraftTest`, `MealNutritionTest` | Chưa bấm thử trên app sau thay đổi khớp món ngày 02/11 |
| U08 | Tìm món không dấu, alias, nhập tay | 🟨 | Tìm "pho" ra "Phở"; nhập tay tính đúng calo | API GĐ12 | Nhập bữa tay chưa bấm trên app |
| U09 | Món riêng, đề xuất món | ✅ | Tạo/sửa/xóa món riêng; đề xuất vào hàng chờ admin | GĐ12 API + UI (Món của tôi) | |
| U10 | Nhật ký: xem, sửa, xóa, sao chép | 🟨 | Xóa hỏi xác nhận (BR17); sao chép sang ngày khác | API GĐ12 | Sửa/xóa bữa chưa bấm trên app |
| U11 | Trang chủ hôm nay | ✅ | Calo, macro, nước, bữa, chuỗi ngày đúng số liệu | GĐ12 UI; `HomeNoticeTest`, `StreakRuleTest` | Hoạt ảnh mới 02/11 (bé lửa, cảnh bàn ăn, tai nghe) chưa có lượt UI chạy lại |
| U12 | Thống kê 7/30 ngày | ✅ | Biểu đồ đúng số; không crash khi có/không có dữ liệu | GĐ12 (đã sửa crash `Charts.java`) | |
| U13 | Nước uống | ✅ | Thêm, hoàn tác, mục tiêu BR11 | GĐ12 UI | |
| U14 | Cân nặng, hỏi tính lại mục tiêu | ✅ | Thêm/sửa/xóa; hỏi lại, không tự đổi mục tiêu | GĐ12 UI | |
| U15 | Chatbot | ✅ | Câu miễn trừ BR20; câu khủng hoảng hiện số cứu trợ; báo cáo tin; hết lượt | GĐ12 với Gemini thật; [bộ 20 câu](eval/chat_eval_ket_qua.md) | |
| U16 | Gợi ý thực đơn | 🟨 | Chỉ món trong `foods`, né dị ứng, thêm vào nhật ký, đổi món | API GĐ12 | Tab Thực đơn chưa bấm trên app |
| U17 | Nhận xét ngày/tuần | 🟨 | Có cache; nội dung dựa trên số backend tính | API GĐ12 | Tab Nhận xét chưa bấm trên app |
| U18 | Cảnh báo vượt calo, thiếu protein, dị ứng | 🟨 | Ba loại cảnh báo đều hiện | Calo/protein qua `HomeInsight`, nhận xét | **Cảnh báo dị ứng khi ghi bữa chưa có** (R4) |
| — | Đồng ý / rút đồng ý AI | ✅ | Chưa đồng ý thì không gọi AI; rút đồng ý chặn ảnh huấn luyện | GĐ12 API + UI | |
| U19 | Nhắc nhở cục bộ, màn Thông báo | 🟨 | Bật nhắc → xin quyền → thông báo hiện đúng giờ; đọc thông báo | `ReminderSchedulerTest`; màn Thông báo GĐ10/GĐ12 | Nhắc nhở hiện đúng giờ **chưa thử**; thông báo từ admin (A10) ⛔ |
| U20 | Báo nhận diện sai | 🟨 | Người dùng sửa món khác `ai_label` → tự tạo `ai_feedback` (BR16) | API GĐ12, duyệt ở A06 | Không có nút "báo sai" riêng và không có `POST /feedback/recognition` như kế hoạch; cách làm hiện tại là tự ghi khi sửa. Commit `bfe6254` gắn nhầm mã U20 cho chức năng hỗ trợ |
| — | **Hỗ trợ người dùng–admin** (mới 02/11) | 🟦 | Tạo yêu cầu (bug/feedback), trao đổi nhiều lượt, nhận thông báo khi admin trả lời; không đọc được yêu cầu người khác; không gửi vào yêu cầu đã đóng | `test_support.py`, `supabase/tests/support_test.sql` (viết cùng commit, **chưa chạy lại / chưa có bằng chứng SQL**) | Phụ thuộc `14_support.sql` (R1). Android chưa có test cho `SupportViewModel` |
| U21 | Cài đặt, xuất dữ liệu, xóa tài khoản | 🟨 | Xuất JSON; xóa tài khoản cần mật khẩu và xóa ảnh | GĐ10 Render live (01/11, [báo cáo](eval/gd10_render_live.json)); `SettingsScreensTest` | Nút xuất dữ liệu lưu file trên app chưa thử; đơn vị kg/lb chưa làm (⛔ đề xuất ghi giới hạn) |
| U22 | Thành tích, chuỗi ngày | ✅ | Chuỗi theo giờ VN; 5 huy hiệu | GĐ10 live 4/4; `BadgesScreenTest` | |
| U23 | Offline + đồng bộ | ⛔ | — | Quyết định hoãn (GĐ10) | Ghi trong phạm vi bàn giao |
| — | Mã vạch, giọng nói, FCM | ⛔ | — | Quyết định hoãn (GĐ10) | |
| — | Chế độ tối | 🟨 | Mọi màn đọc được ở chế độ tối | `values-night/` có; ảnh `docs/images/ui_2026_toi.png` | Màn mới 02/11 (hỗ trợ, cắt ảnh) chưa soát ở chế độ tối |
| — | Tiếng Anh | 🟨 | Màn phía người dùng không lẫn tiếng Việt | `values-en/strings.xml` đủ khóa (thiếu 2 khóa tên ngôn ngữ, cố ý) | Khoảng 500 chuỗi viết thẳng trong Java (R6); đổi ngôn ngữ khi chạy chưa thử |
| — | Trạng thái tải/rỗng/lỗi, thử lại, xoay màn hình, hết phiên | 🟨 | Mỗi màn có 3 trạng thái; xoay không mất dữ liệu nhập; 401 → đăng nhập lại | Có ở khu quản trị (GĐ9B, kể cả chờ 10 phút hết phiên) | Chưa rà từng màn người dùng, nhất là màn mới 02/11 |

## 4. Chức năng quản trị (trong app Android)

Quản trị nằm ở **Hồ sơ → Quản trị** trong app Android, **không có website quản trị**.

| Mã | Chức năng | Trạng thái | Tiêu chí hoàn thành | Bằng chứng | Ghi chú |
|---|---|---|---|---|---|
| A01 | Phân quyền, TOTP super_admin | ✅ | `user` gọi `/admin/*` → 403; menu đúng vai trò; aal1 → `MFA_REQUIRED` | GĐ9A live 16/16, MFA production (27/10); GĐ12 4 vai trò (01/11) | Super_admin thật của sinh viên chưa thử TOTP trên app 👤 |
| A02 | Dashboard | ✅ | Số liệu tổng quan | GĐ9B UI 7/7, GĐ12 | |
| A03 | Người dùng: tìm, khóa/mở, đổi vai trò, gửi email reset | 🟨 | Khóa có lý do; đổi vai trò chỉ super_admin | GĐ12 API; GĐ9B UI | Khóa người dùng chưa bấm trên app nối Render; email reset hộp thư thật chưa thử 👤 |
| A04 | Món ăn CRUD, xóa mềm, alias, CSV | 🟨 | Preview → commit nguyên tử; CSV lỗi báo dòng | GĐ9A, GĐ9B UI (Supabase test) | Nhập CSV chưa bấm trên app nối Render; tìm theo mã món chưa có |
| A05 | Duyệt món đề xuất | ✅ | Duyệt/từ chối/gộp, nhãn dị ứng | GĐ9 Đợt 2 live 8/8, GĐ12 UI | |
| A06 | Phản hồi nhận diện, xuất ảnh | ✅ | Xem ảnh chỉ khi còn đồng ý; ZIP bỏ EXIF | Đợt 2 live, GĐ12 | |
| A07 | Giám sát AI | 🟨 | Lượt, lỗi, độ trễ | GĐ12 UI | Chọn mô hình ⛔; số "dự phòng" luôn 0 vì bỏ GĐ11 |
| A08 | Chatbot: prompt, tin bị báo cáo | ✅ | Phiên bản, xem trước, khôi phục | Đợt 2 live, GĐ12 (chỉ lưu lại giá trị cũ) | Không đổi prompt production |
| A11 | Báo cáo, xuất CSV ẩn danh | 🟨 | CSV chống công thức | GĐ12 UI lưu file | PDF ⛔ |
| A12 | Audit (chỉ đọc) | ✅ | Mọi thao tác ghi có log, không sửa/xóa được | GĐ9A SQL, GĐ12 | |
| A13 | Cấu hình | 🟨 | Allowlist, kiểm kiểu | Đợt 2 live | Bảo trì, phiên bản app tối thiểu ⛔ |
| A14 | **Hỗ trợ (tickets)** (mới 02/11) | 🟦 | support và super_admin xem, trả lời, đổi trạng thái; content_admin bị 403; có audit (không chép nội dung); người dùng nhận thông báo | `test_support.py`, `test_gd9_dot2.py` (chưa chạy lại); SQL `admin_execute_support` | **Tài liệu 18/19 ghi A14 "bỏ khỏi phạm vi" đã lỗi thời.** Yêu cầu xóa dữ liệu không đi qua ticket mà tự phục vụ ở Cài đặt (U21) |
| A09 | Bài viết, FAQ | ⛔ | — | Quyết định không làm | |
| A10 | Gửi thông báo | ⛔ | — | Quyết định không làm | Chỉ có thông báo tự động (duyệt món, hỗ trợ) |

## 4b. Nâng cấp giao diện quản trị (bổ sung phạm vi ngày 02/11)

**Skill thiết kế:** môi trường không có `frontend-design` hay skill thiết kế Android tương đương (chỉ có skill thiết kế cho trang web Artifact, không áp dụng). Phần này làm bằng thành phần Material/Android sẵn có của dự án.

**Đánh giá trước khi sửa:** mỗi dòng danh sách là một thẻ bo 20dp riêng nên trang dài và giống mẫu; dashboard chỉ có 4 thẻ số và không cho biết việc đang chờ; ký hiệu ⚠ ✕ ≈ dùng thay chữ; khoảng 300 chuỗi tiếng Việt viết cứng trong Java nên giao diện tiếng Anh bị lẫn; hỗ trợ A14 trả lời trong hộp thoại, khó đọc luồng trao đổi.

**Hướng đã chọn — "bảng điều hành gọn":** cùng bảng màu NutriSnap (xanh rừng, nền dịu); danh sách là một khối có đường kẻ giữa các dòng thay vì nhiều thẻ; bo góc 12dp; không gradient, không đổ bóng, không emoji; cam chỉ dùng cho số việc đang chờ và luôn đi kèm chữ; tiêu đề nhóm nhỏ ngoài khối; trạng thái luôn là nhãn chữ.

**Không đổi:** API, phân quyền (server vẫn kiểm), TOTP, `FLAG_SECURE` (kể cả hộp thoại), giữ dữ liệu form khi xoay, idempotency CSV, khóa phiên 10 phút. Dashboard dùng lại API danh sách sẵn có (`page_size=1`, đọc `total`), chỉ gọi mục vai trò được phép; không có số liệu hay biểu đồ giả.

| Màn | Đã làm | Tiêu chí hoàn thành | Trạng thái | Bằng chứng |
|---|---|---|---|---|
| Thành phần chung | `AdminViews`: `group`, `section`, `row` phẳng, `rowCount`, `pager` (Trước · Trang x/y · Sau), `quote`, `notice`, `steps`; `admin_row/metric/group.xml`; màu `admin_attention`, `admin_bubble_*` có bản tối | Dùng chung ở mọi màn; vùng chạm ≥ 48–56dp; nhãn chữ cho trạng thái | ✅ | Build, lint, 26 ca UI |
| Dashboard | Thứ tự: Cần xử lý (hỗ trợ mới, món chờ duyệt, phản hồi chờ, tin bị báo cáo) → tác vụ nhanh → lưới 4 số trong một khối + tỷ lệ quét + ngân sách AI → biểu đồ (dữ liệu thật) → món phổ biến | Số đếm đúng từ server; lỗi một mục chỉ ghi ở dòng đó; vai trò thiếu quyền không thấy mục | 🟦 | Ảnh preview sáng/tối |
| Danh sách món, người dùng | Khối danh sách; món có loại · nhóm · kcal/100 g, nhãn Đã duyệt/Chờ duyệt/Từ chối/Cần xác minh/Đã xóa mềm; người dùng có vai trò, khóa/hoạt động, ngày tạo; rỗng do lọc có nút Xóa bộ lọc | Tìm, lọc, phân trang dùng được trên điện thoại; chữ dài không vỡ dòng | ✅ | `AdminScenariosTest`, `AdminScreensTest` — đạt (lượt 9) |
| Form món | Tiêu đề nhóm ngoài thẻ, đơn vị ở hậu tố, lỗi tại đúng trường; thao tác xóa mềm/khôi phục tách thành khối riêng cuối form | Nút Lưu và thao tác nguy hiểm phân biệt rõ | ✅ | Ảnh preview; `content_admin_11_food_new_errors` |
| Nhập CSV | Thanh bước "Bước x/3 · Chọn file / Xem trước / Xác nhận"; nhãn "Chưa ghi dữ liệu"; dòng lỗi "Lỗi: …" thay "✕" | Biết đang ở bước nào; chưa xác nhận thì không ghi | ✅ | `AdminScenariosTest` CSV — đạt (lượt 9) |
| Duyệt món, phản hồi AI, tin bị báo cáo | Nội dung cần xem nằm trong khối trích dẫn; phản hồi hiện "AI nhận là / Người dùng sửa thành"; form duyệt báo lỗi số ở đúng ô (trước đây dồn về ô Chất béo) | Quyết định Duyệt/Từ chối/Gộp rõ ràng | ✅ | `AdminSectionScreensTest` — đạt (lượt 9) |
| Hỗ trợ A14 | Danh sách có trạng thái + "Cần trả lời"; màn trao đổi thay hộp thoại: nội dung, tin có nhãn người gửi, ô trả lời giữ nháp khi xoay, Đánh dấu hoàn tất (có xác nhận) / Mở lại | Trả lời, đóng, mở lại; không gửi khi rỗng | ✅ | 2 test mới `ticketThreadValidatesReplyThenSends`, `closedTicketOffersReopenOnly` — đạt |
| Audit, cấu hình, prompt, báo cáo, giám sát AI | Cấu hình thành khối dòng có giá trị dạng mono; prompt có xác nhận khôi phục; báo cáo theo kỳ thành dòng gọn; mã lỗi AI có số đếm | Giữ đủ chức năng cũ | ✅ | `AdminSectionScreensTest` |
| Tiếng Anh | 353 khóa mới trong `values/admin_ui.xml` và `values-en/admin_ui.xml`; tên mục Thêm theo ngôn ngữ app | Không còn chuỗi tiếng Việt viết cứng trong `AdminActivity`, `AdminSectionActivity`, `FoodEditorActivity` (trừ dấu phân cách) | 🟨 | Còn chuỗi cứng ở `BaseAdminActivity`, `AdminMfaActivity`, `AdminModels`, `MfaRepository` |
| Chế độ tối, cỡ chữ lớn, bàn phím | Màu mới có bản tối | Đọc được ở chế độ tối và cỡ chữ 1,3 | 🟨 | Chế độ tối: 58 ảnh preview; cỡ chữ lớn chưa soát |

**Lỗi tìm thấy khi chạy test giao diện ngày 02/11:**

| Lỗi | Loại | Xử lý |
|---|---|---|
| NPE `access.moreSections()` trong `onAuthorized` khi API trả 403 ngay lúc tải (denied() đặt `access = null`) → **app crash** | Lỗi do bản nâng cấp gây ra | Kiểm tra `access != null` trước khi tải số việc chờ |
| 8 ca test so khớp chữ tiếng Việt hỏng vì emulator để locale en-US nên app hiện tiếng Anh (trước đây nhãn viết cứng tiếng Việt nên không lộ ra) | Cách viết test | Thêm `AppLocaleRule("vi")` cho các test quản trị; app vẫn theo ngôn ngữ hệ thống như cũ |

## 5. Phi chức năng và đánh giá

| Mã | Yêu cầu | Trạng thái | Bằng chứng / còn thiếu |
|---|---|---|---|
| NF01 | Nhận diện ≤ 10 s | ⬜ | Chưa đo trên 30 ảnh |
| NF03 | Không có secret trong APK/Git | 🟦 | `build.gradle.kts` chặn `sb_secret_`; `.gitignore` chặn `.env`. **`.gitignore` chưa chặn `*.jks`/`*.keystore`** (cần trước khi tạo khóa ký). Chưa grep APK release |
| NF04 | A không đọc được dữ liệu B | ✅ | RLS test, GĐ12 "chặn đọc dữ liệu người khác" (01/11). Bảng `support_messages` mới chưa có bằng chứng |
| NF06 | `user` gọi `/admin/*` → 403 | ✅ | GĐ9A live |
| NF08 | Mất mạng/401/429/5xx không crash | 🟨 | Có ở khu quản trị; luồng người dùng chưa thử bật chế độ máy bay |
| NF09 | Tiếng Việt, chế độ tối | 🟨 | Xem mục 3 |
| — | **Độ chính xác Gemini** | ⬜ | Có script `backend/scripts/eval_recognition.py` (top-1, có trong kết quả) nhưng **chưa có bộ ảnh có nhãn** và chưa chạy; GĐ12 chỉ thử 1 ảnh. Cần sinh viên chuẩn bị ảnh 👤 |
| — | Kiểm thử tự động | 🟦 | Lịch sử: backend offline 394/394 (01/11), Android unit + lint 0 lỗi (01/11). **Chưa chạy lại sau 3 commit ngày 02/11** |

## 6. Cấu hình và SQL cần có cho code hiện tại

Thứ tự SQL: `01` → `02` → `03` → `05` → `06` → `07` → `08` → `09` → `10` → `11` → `12` → `13` → **`14_support.sql`**. `04_make_admin.sql` chạy khi cần cấp super_admin đầu tiên. Rollback có cho 12, 13, 14.

| Thay đổi 02/11 | Cần gì | Đã xác nhận trên production? |
|---|---|---|
| Hỗ trợ | `14_support.sql` (bảng `support_messages`, `admin_has_permission` thêm `tickets.manage`, hàm `admin_execute_support`) | **Chưa** 👤 |
| Ảnh đại diện | Bucket `avatars` (đã có từ `03_storage.sql`), cột `profiles.avatar_path` (đã có từ `01`) | Có bucket theo GĐ2; chưa thử upload thật |
| Dữ liệu 483 món, nhãn dị ứng | Chạy `backend/scripts/import_foods.py` (và gắn nhãn) lên production | **Chưa rõ** 👤 |

## 7. Tài liệu đã lỗi thời so với code

| Tài liệu | Chỗ lỗi thời | Sửa ở Mốc 5 |
|---|---|---|
| `01_dac_ta_yeu_cau.md` | Admin dùng kênh "Web admin"; còn tác nhân "Mô hình HF" (GĐ11 đã bỏ) | Đổi sang "App Android (khu Quản trị)"; bỏ/ghi chú HF |
| `02_dac_ta_use_case.md`, `04_wireframe.md` | Nhắc web admin | Như trên |
| `docs/diagrams/kien_truc.puml`, `usecase_tong_quat.puml`, `usecase_nguoi_dung.puml`, `seq_u06_u07_chup_anh.puml` | Web admin, HF fallback | Sửa sơ đồ và render lại PNG |
| `NutriSnap_TaiLieu_KeHoach.md` | Kế hoạch ban đầu (web admin, HF) | Giữ nguyên làm lịch sử, thêm ghi chú đầu file trỏ tới tài liệu này |
| `18_tong_ket_giai_doan_9.md`, `19_giai_doan_9_dot2.md` | "A14 bỏ khỏi phạm vi" | Ghi A14 đã làm ngày 02/11 |
| `20_giai_doan_10.md` | Chỉ có thông báo kết quả duyệt món | Thêm thông báo trả lời hỗ trợ |
| `docs/README.md` | Chưa có mục cho hỗ trợ, ảnh đại diện, khớp món mới, tài liệu 22, 23 | Cập nhật mục lục |
| `gd8b_ma_nguon.md`, `gd9a_ma_nguon.md`, `gd9b_ma_nguon.md` | Bản chụp mã cũ | Ghi rõ là bản chụp lịch sử, không sửa |

## 8. Việc cần người dùng (sinh viên)

1. Xác nhận `14_support.sql` đã chạy trên Supabase production (truy vấn chỉ đọc sẽ chuẩn bị ở Mốc 3).
2. Cung cấp cấu hình cho máy này để chạy test: `backend/.env` của project **test** (không phải production) và publishable key trong `local.properties`. Không gửi khóa qua chat.
3. Chuẩn bị bộ ảnh có nhãn cho đánh giá Gemini (đề xuất ≥ 50 ảnh, khoảng 15–20 món, có ảnh không phải món ăn).
4. Thử email thật: quên mật khẩu và email reset do admin gửi.
5. Giải phóng ổ C (hiện còn khoảng 26 MB); emulator và Gradle có thể vẫn ghi file tạm lên C.
6. Quyết định khóa ký APK release (Mốc 5).

## 8b. Phạm vi thu hẹp ngày 02/11 (tối) — theo yêu cầu sinh viên

Chỉ làm: (1) hoàn tất kiểm thử và sửa lỗi quản trị, (2) đồng bộ mã và Render nếu cần, (3) chụp giao diện, (4) cập nhật kết quả. **Các việc khác trong tài liệu này hoãn theo yêu cầu**, gồm: rủi ro R1–R6 chưa xử lý ngoài phần admin, cảnh báo dị ứng U18, tiếng Anh phía người dùng, đánh giá Gemini, APK release đã ký, hướng dẫn bàn giao, kịch bản demo, offline, mã vạch, giọng nói, huấn luyện mô hình, slide, báo cáo đồ án.

| Việc | Kết quả | Bằng chứng |
|---|---|---|
| Test quản trị (dữ liệu giả) | Lượt 11 (03/11): 26/26 đạt. Ca lúc lỗi lúc đạt đã tìm ra nguyên nhân (emulator biến tap thành nhấn giữ, có logcat) và sửa bằng `TapActions`; lượt 11 không có sự kiện nhấn giữ nên nhánh bấm lại chưa được kiểm chứng thật | [admin_final.md](eval/admin_final.md) |
| Unit test, lint, build | 145/145; lint 0 lỗi; build sạch thành công | Như trên |
| Backend offline | 449/449 | Như trên |
| Lỗi đã sửa | NPE 403 (crash), `NewApi` Android 7 (crash), test để lộ `MainShellActivity`, chip không viền, nút xuống dòng | Như trên |
| Render | Không có backend mới cần deploy: không đổi `backend/`, `supabase/`; OpenAPI Render đủ 37/37 endpoint admin app gọi | Mục C trong báo cáo cuối |
| 14_support.sql trên production | **Chưa xác minh đầy đủ.** Bằng chứng phụ 03/11: tạo yêu cầu và đọc chi tiết (có `support_messages`) thành công trên app nối production → bảng và quyền phía người dùng hoạt động; hàm và quyền admin chưa kiểm | Sinh viên chạy `supabase/tests/support_migration_check.sql` (chỉ đọc, 19 hạng mục) |
| Ảnh giao diện | 193 ảnh: người dùng 77 chạy thật (68 sáng, 9 tối) (tên, email, chỉ số sức khỏe đã che), admin 116 preview (3 vai trò + dùng chung, sáng + tối); đã soát từng ảnh | [docs/images/README.md](images/README.md) |
| Ảnh người dùng còn thiếu | Kết quả nhận diện ảnh, cắt ảnh đại diện (máy ảo không có ảnh, camera ảo không có hình); đồng ý AI lần đầu, cân nặng có dữ liệu, thông báo có nội dung, admin trả lời (không đổi dữ liệu thật để lấy ảnh). 03/11: đã có ảnh món ăn trong máy ảo nhưng phiên hiện tại là tài khoản chưa hoàn tất hồ sơ nên nhận diện và cắt ảnh đại diện vẫn chưa chụp | Mục "Chưa chụp được" trong mục lục ảnh |
| Sơ đồ hệ thống (bổ sung 03/11) | 30 sơ đồ PlantUML A–E: ngữ cảnh, kiến trúc hệ thống/phần mềm, triển khai, điều hướng người dùng/quản trị, 3 use case, 5 ERD, 12 tuần tự, 3 hoạt động + 1 trạng thái; render PNG + SVG, đã mở xem từng ảnh và sửa bố cục (B3, A5, E2, E3, ghi chú). Đối chiếu mã nguồn và SQL trong repo; **chưa đối chiếu database đang chạy**. Sơ đồ GĐ1 giữ làm lịch sử | [docs/diagrams/README.md](diagrams/README.md) |

Bảng 4b: các màn quản trị đã có test dữ liệu giả và ảnh preview; chế độ tối đã soát qua ảnh preview. Cỡ chữ lớn chưa soát.

## 9. Nhật ký theo mốc

| Mốc | Ngày | Kết quả |
|---|---|---|
| 1 — Chốt hiện trạng | 02/11 | Tạo tài liệu này. Không sửa code, không cài thư viện, không chạy test. Kiểm tra chỉ đọc Render `/health` và OpenAPI |
| Bổ sung — Giao diện quản trị | 02/11 | Nâng cấp giao diện, sửa lỗi, test và ảnh (mục 4b, 8b) |
| 2 — Luồng người dùng | — | Hoãn theo yêu cầu (02/11 tối) |
| 3 — Quản trị, tích hợp | 02/11 | Phần quản trị làm trong phạm vi thu hẹp (mục 8b) |
| 4 — Kiểm thử | 02/11 | Chỉ phần quản trị (mục 8b) |
| 5 — Bàn giao | — | Hoãn theo yêu cầu, trừ ảnh giao diện |
