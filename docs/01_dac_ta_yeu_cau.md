# 1. Đặc tả yêu cầu NutriSnap

Tài liệu GĐ1, tổng hợp từ mục 7, 8, 9 của `NutriSnap_TaiLieu_KeHoach.md`.
Ưu tiên: **P1** bắt buộc · **P2** nên có · **P3** mở rộng.

## 1.1. Tác nhân

| Tác nhân | Mô tả | Kênh |
|---|---|---|
| Khách | Người chưa đăng nhập; chỉ được đăng ký, đăng nhập, quên mật khẩu | App Android |
| Người dùng | Người đã đăng nhập (`role = user`) | App Android |
| support | Admin hỗ trợ: người dùng, phản hồi, yêu cầu xóa dữ liệu | Web admin |
| content_admin | Admin nội dung: món ăn, đề xuất món, bài viết, phản hồi AI | Web admin |
| super_admin | Toàn quyền, gồm phân quyền, cấu hình, giám sát AI | Web admin |
| Gemini API | Hệ thống ngoài: nhận diện ảnh, chatbot, thực đơn, nhận xét | Backend gọi |
| Mô hình HF | Hệ thống ngoài: phân loại món dự phòng | Backend gọi |

## 1.2. Yêu cầu chức năng của người dùng

| Mã | Chức năng | Ưu tiên | API chính | GĐ cài đặt |
|---|---|---|---|---|
| U01 | Đăng ký email + mật khẩu, đồng ý điều khoản | P1 | `POST /auth/register` | 4 |
| U02 | Đăng nhập, đăng xuất, quên mật khẩu, tự làm mới token | P1 | `POST /auth/login`, `/auth/refresh`, `/auth/forgot` | 4 |
| U03 | Thiết lập hồ sơ và mục tiêu sức khỏe | P1 | `PUT /me`, `PUT /me/goal` | 4 |
| U04 | Tính BMI, BMR, TDEE, calo và macro mục tiêu | P1 | (tính trên app, lưu qua `PUT /me/goal`) | 4 |
| U05 | Xem / sửa hồ sơ, đổi mật khẩu, ảnh đại diện | P1 | `GET/PUT /me`, `POST /me/avatar` | 4 |
| U06 | Chụp / chọn ảnh, AI nhận diện món và khẩu phần | P1 | `POST /ai/recognize` | 5 |
| U07 | Xác nhận, chỉnh sửa kết quả, lưu bữa ăn | P1 | `POST /meals` | 5 |
| U08 | Tìm món (không dấu, tên khác), nhập thủ công | P1 | `GET /foods?q=` | 6 |
| U09 | Món tự tạo, đề xuất món mới | P2 | `POST /foods/custom`, `/foods/suggest` | 6 |
| U10 | Nhật ký theo ngày: xem, sửa, xóa, sao chép bữa | P1 | `GET /meals?date=`, `PUT/DELETE /meals/{id}` | 6 |
| U11 | Trang chủ hôm nay: vòng calo, macro, bữa, nước | P1 | `GET /stats/daily?date=` | 6 |
| U12 | Thống kê, biểu đồ 7 / 30 ngày | P1 | `GET /stats/range` | 7 |
| U13 | Theo dõi nước uống | P2 | `POST/GET /water` | 7 |
| U14 | Theo dõi cân nặng, hỏi tính lại mục tiêu | P2 | `POST/GET /weight` | 7 |
| U15 | Chatbot tư vấn dinh dưỡng có ngữ cảnh cá nhân | P1 | `POST /chat`, `GET/DELETE /chat/history` | 8 |
| U16 | Gợi ý thực đơn (chỉ dùng món trong `foods`) | P2 | `POST /menu/suggest` | 8 |
| U17 | Nhận xét tự động cuối ngày / tuần | P2 | `GET /reviews?period=` | 8 |
| U18 | Cảnh báo: vượt calo, thiếu protein, dị ứng | P2 | (tính từ `/stats` + hồ sơ) | 8 |
| U19 | Nhắc nhở (WorkManager), thông báo từ admin | P2 | `GET /notifications` | 10 |
| U20 | Báo nhận diện sai | P2 | `POST /feedback/recognition` | 5 |
| U21 | Cài đặt, xuất dữ liệu, xóa tài khoản | P1 | `GET /me/export`, `DELETE /me` | 10 |
| U22 | Thành tựu, chuỗi ngày liên tiếp | P3 | `GET /stats/streak` | 10 |
| U23 | Offline (Room) và đồng bộ | P3 | (dùng lại các API trên) | 10 |

## 1.3. Yêu cầu chức năng của admin

| Mã | Chức năng | Ưu tiên | Vai trò được dùng | API chính |
|---|---|---|---|---|
| A01 | Đăng nhập, phân quyền, ghi log đăng nhập | P1 | Mọi admin | `POST /auth/login` + kiểm tra `role` |
| A02 | Dashboard tổng quan | P1 | Mọi admin | `GET /admin/stats` |
| A03 | Quản lý người dùng: tìm, khóa / mở (có lý do), đổi vai trò | P1 | support, super_admin (đổi vai trò: chỉ super_admin) | `GET/PUT /admin/users` |
| A04 | CRUD món ăn, xóa mềm, nhập CSV / Excel | P1 | content_admin, super_admin | `CRUD /admin/foods`, `POST /admin/foods/import` |
| A05 | Duyệt món người dùng đề xuất | P2 | content_admin, super_admin | `GET/PUT /admin/foods?status=pending` |
| A06 | Phản hồi nhận diện sai, dữ liệu huấn luyện | P2 | content_admin, super_admin | `GET/PUT /admin/feedback` |
| A07 | Giám sát AI, chọn mô hình, giới hạn quét | P2 | super_admin | `GET /admin/ai-usage`, `PUT /admin/settings` |
| A08 | Quản lý chatbot (prompt, chủ đề cấm, bật / tắt) | P2 | super_admin | `GET/PUT /admin/settings`, `GET /admin/chat/reported` |
| A09 | Bài viết, FAQ, thực đơn mẫu | P3 | content_admin, super_admin | `CRUD /admin/articles` |
| A10 | Gửi thông báo | P3 | super_admin | `POST /admin/notifications` |
| A11 | Báo cáo, xuất CSV / PDF ẩn danh | P2 | super_admin | `GET /admin/reports` |
| A12 | Audit log (chỉ đọc) | P2 | super_admin | `GET /admin/audit-logs` |
| A13 | Cấu hình hệ thống | P3 | super_admin | `GET/PUT /admin/settings` |
| A14 | Hỗ trợ, yêu cầu xóa dữ liệu | P2 | support, super_admin | `GET/PUT /admin/tickets` |

## 1.4. Quy tắc nghiệp vụ (dùng chung cho app, backend, kiểm thử)

| Mã | Quy tắc |
|---|---|
| BR01 | Mật khẩu 8–72 ký tự, có chữ thường, chữ hoa, chữ số và ký tự đặc biệt (cập nhật GĐ4 cho khớp cấu hình Supabase Auth). Email đúng định dạng và chưa tồn tại. |
| BR02 | Đăng ký bắt buộc tích đồng ý điều khoản; lưu `consent_terms_at`. |
| BR03 | Sai mật khẩu 5 lần liên tiếp: chặn đăng nhập 15 phút. Tài khoản `is_locked` không đăng nhập được, hiện lý do. |
| BR04 | Giới hạn hồ sơ: chiều cao 100–250 cm, cân nặng 25–300 kg, tuổi 13–100. |
| BR05 | **BMR (Mifflin-St Jeor):** nam `10W + 6.25H − 5A + 5`; nữ `10W + 6.25H − 5A − 161` (W kg, H cm, A tuổi). |
| BR06 | **TDEE = BMR × hệ số:** sedentary 1.2 · light 1.375 · moderate 1.55 · active 1.725 · very_active 1.9. |
| BR07 | **Điều chỉnh calo:** lose: `TDEE − pace × 7700 / 7` (pace 0.25–0.75 kg/tuần, giảm tối đa 750 kcal) · maintain: `TDEE` · gain: `TDEE + 300` · muscle: `TDEE + 250`. |
| BR08 | **Calo tối thiểu:** không thấp hơn 1200 kcal (nữ) / 1500 kcal (nam) và không thấp hơn BMR. Giá trị lưu trong `app_settings` để admin chỉnh. |
| BR09 | **Macro theo % calo (protein / carb / fat):** lose 30/40/30 · maintain 20/50/30 · gain 20/55/25 · muscle 30/45/25. Gram = kcal × % / 4 (protein, carb) hoặc / 9 (fat). |
| BR10 | Dưới 18 tuổi, đang mang thai / cho con bú, có bệnh lý: không cho chọn `lose`, hiện cảnh báo hỏi chuyên gia. |
| BR11 | Nước mục tiêu mặc định = 35 ml × cân nặng (kg), làm tròn 50 ml. |
| BR12 | Calo một món = `kcal_100g / 100 × grams`; macro tính tương tự. Tổng bữa = tổng các món. |
| BR13 | Món có `confidence < 0.6` được tô vàng trên màn kết quả; món không khớp `foods` buộc người dùng chọn món hoặc nhập tay. |
| BR14 | Giới hạn mặc định: 20 lượt quét ảnh / người / ngày; 30 tin nhắn chatbot / người / ngày (chỉnh trong `app_settings`). |
| BR15 | Ảnh upload: JPEG / PNG / WebP, tối đa 5 MB phía server; app nén về cạnh dài ≤ 1024 px, JPEG 80%. |
| BR16 | Nếu tên món lưu khác `ai_label`: tự tạo `ai_feedback`; ảnh chỉ được giữ cho huấn luyện khi `share_images_for_training = true`. |
| BR17 | Xóa bữa ăn phải hỏi xác nhận. Xóa tài khoản phải nhập lại mật khẩu, xóa cả ảnh trong Storage. |
| BR18 | Món bị admin xóa mềm vẫn hiện đúng trong nhật ký cũ (nhờ `name_snapshot` và số liệu đã lưu ở `meal_items`). |
| BR19 | Mọi thao tác ghi của admin đều tạo một dòng `audit_logs`; không có API sửa / xóa log. |
| BR20 | Chatbot luôn kết thúc bằng dòng "Thông tin chỉ mang tính tham khảo, không thay thế bác sĩ"; từ chối chẩn đoán, kê thuốc; với dấu hiệu rối loạn ăn uống thì không đưa con số hạn chế, khuyên gặp chuyên gia. |

## 1.5. Yêu cầu phi chức năng (có tiêu chí đo)

| Mã | Nhóm | Yêu cầu | Cách đo |
|---|---|---|---|
| NF01 | Hiệu năng | Nhận diện 1 ảnh ≤ 10 giây (mạng 4G) | Đo `latency_ms` trong `ai_requests` trên 30 ảnh |
| NF02 | Hiệu năng | Mở các màn hình thường ≤ 2 giây | Bấm giờ thủ công trên máy thật |
| NF03 | Bảo mật | Không có khóa Gemini / service key trong APK và Git | Giải nén APK, `grep` khóa; kiểm tra `.gitignore` |
| NF04 | Bảo mật | Người dùng A không đọc được dữ liệu người dùng B | Test RLS và test API với token của A gọi id của B |
| NF05 | Bảo mật | Token lưu bằng EncryptedSharedPreferences; HTTPS | Kiểm tra code, kiểm tra URL backend |
| NF06 | Bảo mật | Tài khoản `user` gọi `/admin/*` nhận 403 | Test API |
| NF07 | Quyền riêng tư | Không gửi tên, email cùng ảnh / câu hỏi tới Gemini | Đọc log request phía backend |
| NF08 | Độ tin cậy | Mất mạng, 401, 429, 5xx không làm app đóng đột ngột | Bật chế độ máy bay, tắt backend, chạy thử |
| NF09 | Khả dụng | Giao diện tiếng Việt, chế độ tối, chữ ≥ 14sp | Kiểm tra trên 2 máy (Android 7 và Android 14+) |
| NF10 | Tương thích | minSdk 24 (Android 7.0), Java 11 | Cấu hình Gradle |
| NF11 | Bảo trì | Tách lớp MVVM; Swagger tự sinh; unit test cho `CalorieCalculator` | Review code, chạy test |
| NF12 | Y tế, đạo đức | Hiện tuyên bố "chỉ mang tính tham khảo" ở màn kết quả, mục tiêu, chatbot | Kiểm tra giao diện |
