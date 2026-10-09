# 2. Đặc tả use case chi tiết

Phần này đặc tả các use case P1 quan trọng nhất. Các use case còn lại dùng mô tả ở mục 7, 8 của tài liệu kế hoạch.
Sơ đồ: `diagrams/usecase_tong_quat.puml`, `usecase_nguoi_dung.puml`, `usecase_admin.puml`.

---

## UC-U01. Đăng ký tài khoản

| Mục | Nội dung |
|---|---|
| Tác nhân | Khách |
| Tiền điều kiện | Chưa đăng nhập, có mạng |
| Kích hoạt | Bấm "Tạo tài khoản" ở màn đăng nhập |
| Hậu điều kiện | Có `auth.users` + `profiles`; token được lưu; chuyển sang màn thiết lập hồ sơ |
| Sơ đồ tuần tự | `diagrams/seq_u01_u02_xac_thuc.puml` |

**Luồng chính**
1. Khách nhập email, mật khẩu, xác nhận mật khẩu và tích ô đồng ý điều khoản.
2. App kiểm tra dữ liệu theo BR01, BR02 ngay trên máy.
3. App gửi `POST /auth/register`.
4. Backend tạo tài khoản ở Supabase Auth, tạo dòng `profiles` với `consent_terms_at = now()`.
5. Backend trả token; app lưu token mã hóa và chuyển sang U03.

**Luồng ngoại lệ**
- 2a. Dữ liệu sai: báo lỗi dưới ô tương ứng, nút Đăng ký vẫn bấm được.
- 4a. Email đã tồn tại: backend trả 409, app báo "Email đã được sử dụng".
- 3a. Mất mạng: báo "Không có kết nối mạng", giữ nguyên dữ liệu đã nhập.

---

## UC-U02. Đăng nhập, đăng xuất, quên mật khẩu

| Mục | Nội dung |
|---|---|
| Tác nhân | Khách (đăng nhập), Người dùng (đăng xuất) |
| Hậu điều kiện | Đăng nhập: có token; đăng xuất: token cục bộ bị xóa |

**Luồng chính (đăng nhập)**
1. Nhập email, mật khẩu, bấm Đăng nhập.
2. App gửi `POST /auth/login`.
3. Backend xác thực qua Supabase Auth, kiểm tra `profiles.is_locked`.
4. Trả `access_token`, `refresh_token`, `profile_completed`.
5. App lưu token; `profile_completed = false` thì sang U03, ngược lại sang trang chủ.

**Luồng thay thế, ngoại lệ**
- 3a. Sai mật khẩu: báo lỗi chung "Email hoặc mật khẩu không đúng" (không tiết lộ email có tồn tại hay không).
- 3b. Sai 5 lần: 429, khóa 15 phút (BR03).
- 3c. Tài khoản bị khóa: 403, hiện lý do khóa.
- Quên mật khẩu: nhập email, gọi `POST /auth/forgot`; luôn báo "Nếu email tồn tại, bạn sẽ nhận được thư đặt lại mật khẩu".
- Token hết hạn khi đang dùng: `AuthInterceptor` tự gọi `/auth/refresh`; refresh hết hạn thì về màn đăng nhập.

---

## UC-U03 + U04. Thiết lập hồ sơ và tính mục tiêu

| Mục | Nội dung |
|---|---|
| Tác nhân | Người dùng |
| Tiền điều kiện | Đã đăng nhập |
| Hậu điều kiện | `profiles` được cập nhật; một dòng `goals` mới với `is_active = true` (dòng cũ chuyển `false`) |

**Luồng chính**
1. Người dùng nhập: tên hiển thị, giới tính, ngày sinh, chiều cao, cân nặng, mức vận động, mục tiêu, cân nặng mục tiêu, tốc độ, chế độ ăn, dị ứng, tình trạng đặc biệt (mang thai, bệnh lý).
2. App kiểm tra BR04, BR10.
3. App tính theo BR05–BR09, BR11 và hiện ngay: BMI, BMR, TDEE, calo mục tiêu, protein / carb / fat, nước.
4. Người dùng bấm "Lưu"; app gọi `PUT /me` rồi `PUT /me/goal`.
5. Chuyển sang trang chủ.

**Luồng ngoại lệ**
- 2a. Dưới 18 tuổi / mang thai / có bệnh lý mà chọn "Giảm cân": ẩn lựa chọn, hiện cảnh báo hỏi chuyên gia (BR10).
- 3a. Calo sau điều chỉnh thấp hơn mức tối thiểu: dùng mức tối thiểu và giải thích lý do (BR08).

**Ví dụ tính tay (dùng làm unit test ở GĐ4)**

Nam, 25 tuổi, 170 cm, 65 kg, vận động vừa (moderate), mục tiêu giảm 0,5 kg/tuần.

| Chỉ số | Công thức | Kết quả |
|---|---|---|
| BMI | 65 / 1,70² | 22,5 (bình thường) |
| BMR | 10×65 + 6,25×170 − 5×25 + 5 | 1592,5 kcal |
| TDEE | 1592,5 × 1,55 | 2468,4 kcal |
| Thâm hụt | 0,5 × 7700 / 7 | 550 kcal |
| Calo mục tiêu | 2468,4 − 550 (≥ 1500, ≥ BMR) | **1918 kcal** |
| Protein 30% | 1918 × 0,30 / 4 | 144 g |
| Carb 40% | 1918 × 0,40 / 4 | 192 g |
| Fat 30% | 1918 × 0,30 / 9 | 64 g |
| Nước | 35 × 65 = 2275, làm tròn 50 | 2300 ml |

Trường hợp chạm mức tối thiểu: nữ, 30 tuổi, 155 cm, 48 kg, ít vận động, giảm 0,75 kg/tuần.
BMR = 480 + 968,75 − 150 − 161 = 1137,75; TDEE = 1365,3; trừ 750 còn 615,3 nên **lấy mức tối thiểu 1200 kcal**.

---

## UC-U06. Chụp ảnh và nhận diện món bằng AI (chức năng cốt lõi)

| Mục | Nội dung |
|---|---|
| Tác nhân | Người dùng; hệ thống ngoài: Gemini API, mô hình HF |
| Tiền điều kiện | Đã đăng nhập; còn lượt quét trong ngày (BR14) |
| Kích hoạt | Bấm nút chụp ảnh nổi trên khung chính |
| Hậu điều kiện | Ảnh nằm ở Storage; có dòng `ai_requests`; màn kết quả hiện danh sách món (chưa lưu bữa ăn) |
| Sơ đồ tuần tự | `diagrams/seq_u06_u07_chup_anh.puml` |

**Luồng chính**
1. Người dùng chọn "Chụp ảnh" hoặc "Chọn từ thư viện"; chọn loại bữa (mặc định theo giờ: trước 10h sáng, 10–14h trưa, 17–21h tối, còn lại bữa phụ).
2. App xin quyền camera (nếu chụp), nhận ảnh, nén theo BR15.
3. App gửi `POST /ai/recognize` (multipart), hiện tiến trình và nút Hủy.
4. Backend kiểm tra JWT, file, số lượt; upload ảnh vào `meal-images/{user_id}/{yyyy}/{mm}/{uuid}.jpg`.
5. Backend gọi Gemini, nhận JSON gồm tên món, gram và confidence.
6. Backend khớp từng món với `foods` / `food_aliases`, tính dinh dưỡng theo BR12, ghi `ai_requests`.
7. App hiện màn kết quả: ảnh, từng món (tên, gram, kcal, macro), tổng calo, nhắc "Kết quả là ước lượng, hãy kiểm tra trước khi lưu".

**Luồng thay thế, ngoại lệ**
- 5a. Gemini hết hạn mức hoặc lỗi: thử lại có độ trễ tăng dần, sau đó gọi mô hình HF (`is_fallback = true`).
- 5b. Cả hai đều lỗi: trả 503; app báo "AI đang quá tải" và gợi ý nhập tay (U08).
- 6a. `is_food = false`: app báo "Không nhận ra món ăn", gợi ý chụp lại.
- 6b. Món không khớp CSDL: hiện "Chưa có dữ liệu", buộc chọn món gần nhất hoặc nhập tay (BR13).
- 7a. Confidence < 0.6: tô vàng món đó (BR13).
- 3a. Mất mạng: báo lỗi, cho thử lại hoặc nhập tay.
- 3b. Hết lượt quét hôm nay: 429, báo số lượt còn lại = 0.
- 3c. Người dùng bấm Hủy: hủy request, quay lại màn chụp.

---

## UC-U07. Xác nhận, chỉnh sửa và lưu bữa ăn

| Mục | Nội dung |
|---|---|
| Tác nhân | Người dùng |
| Tiền điều kiện | Có kết quả từ U06 (hoặc danh sách món từ U08) |
| Hậu điều kiện | Có `meals` + `meal_items`; có `ai_feedback` nếu người dùng sửa tên món |

**Luồng chính**
1. Người dùng rà từng món: đổi tên (chọn từ CSDL), sửa gram bằng thanh trượt hoặc ô số, xóa món sai, thêm món bị sót.
2. App tính lại kcal và macro ngay khi sửa (BR12), không cần gọi server.
3. Người dùng chỉnh loại bữa, giờ ăn nếu cần, bấm "Lưu bữa ăn".
4. App gọi `POST /meals`; backend lưu `meals` và `meal_items` trong một transaction.
5. Nếu tên món khác `ai_label`, backend tạo `ai_feedback` (BR16).
6. App về trang chủ, tổng calo hôm nay được cập nhật.

**Ngoại lệ**
- 1a. Danh sách món rỗng: nút Lưu bị vô hiệu hóa.
- 4a. Lỗi mạng khi lưu: giữ nguyên dữ liệu trên màn hình, cho bấm lưu lại.

---

## UC-U15. Chatbot tư vấn dinh dưỡng

| Mục | Nội dung |
|---|---|
| Tác nhân | Người dùng; Gemini API |
| Tiền điều kiện | Đã đăng nhập; chatbot đang bật (A08); còn lượt hỏi (BR14) |
| Hậu điều kiện | 2 dòng `chat_messages` (câu hỏi, trả lời), 1 dòng `ai_requests` |
| Sơ đồ tuần tự | `diagrams/seq_u15_chatbot.puml` |

**Luồng chính**
1. Người dùng nhập câu hỏi, bấm Gửi.
2. Backend ghép system prompt, ngữ cảnh ẩn danh (mục tiêu, calo, tóm tắt 7 ngày, dị ứng, chế độ ăn) và 10 tin nhắn gần nhất.
3. Gemini trả lời; backend gắn dòng lưu ý cuối (BR20), lưu lịch sử.
4. App hiện câu trả lời.

**Ngoại lệ**
- Câu hỏi về chẩn đoán, thuốc, ăn kiêng cực đoan: chatbot từ chối nhẹ nhàng, khuyên gặp chuyên gia.
- Hết lượt: 429. Chatbot bị admin tắt: 503 kèm thông báo bảo trì.

---

## UC-A04. Quản lý cơ sở dữ liệu món ăn (admin)

| Mục | Nội dung |
|---|---|
| Tác nhân | content_admin, super_admin |
| Tiền điều kiện | Đăng nhập web admin với vai trò phù hợp |
| Hậu điều kiện | `foods`, `food_aliases` thay đổi; có `audit_logs` |

**Luồng chính (thêm / sửa)**
1. Admin nhập tên Việt / Anh, tên gọi khác, nhóm, khẩu phần mẫu, dinh dưỡng trên 100 g, nguồn.
2. Backend kiểm tra: số không âm; `|kcal − (4P + 4C + 9F)| / kcal ≤ 15%`, nếu lệch hơn thì cảnh báo nhưng vẫn cho lưu khi admin xác nhận.
3. Backend lưu món, sinh `alias_unaccent` cho từng tên gọi, ghi `audit_logs` (giá trị trước / sau).

**Nhập CSV / Excel**
1. Admin tải file lên; backend phân tích và trả bản xem trước kèm danh sách dòng lỗi (thiếu cột, số âm, trùng tên).
2. Admin xác nhận; backend nhập các dòng hợp lệ trong một transaction.

**Xóa:** chỉ xóa mềm (`is_deleted = true`), món không còn hiện khi tìm nhưng nhật ký cũ không đổi (BR18).

---

## UC-A01. Đăng nhập và phân quyền admin

1. Admin đăng nhập bằng email / mật khẩu (dùng chung Supabase Auth).
2. Backend đọc `profiles.role`; nếu là `user` thì trả 403 cho mọi `/admin/*`.
3. Mỗi lần đăng nhập thành công hay thất bại đều ghi `audit_logs` (`action = 'admin.login'`, kèm IP).
4. Ma trận quyền: xem bảng 1.3 trong `01_dac_ta_yeu_cau.md`.
