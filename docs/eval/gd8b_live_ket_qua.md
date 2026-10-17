# Kiểm tra GĐ8B trên môi trường thật — 13/10/2026

## Supabase thật, backend local 8A.1, Gemini giả

Lần đầu chạy toàn bộ `tests_live`: **22 passed, 1 skipped**, 253,92 giây. Test nhận xét tuần bị bỏ qua vì đầu tuần chưa đủ 4 ngày có ghi.

Đã sửa test để chọn tuần đã kết thúc nếu tuần hiện tại chưa đủ dữ liệu, thêm test rút đồng ý AI trên Supabase thật, rồi chạy riêng hai case: **2 passed**, 33,50 giây. Tổng cộng **24 case khác nhau đã đạt qua hai lượt chạy**.

Đã xác nhận:

- Schema/RPC migration 11 hoạt động: cùng user/UUID chỉ thực hiện một lượt, gửi lại nhận đúng kết quả; request đồng thời trả REQUEST_IN_PROGRESS.
- Không xóa lịch sử khi chat còn processing; xóa xong thì replay mã cũ trả 410 và không khôi phục nội dung.
- User không tự ghi đồng ý hoặc gọi RPC dành cho service_role; không đọc được đồng ý/lịch sử/thực đơn/nhận xét của người khác.
- Rút đồng ý lưu revoked_at thật, chặn chat, tạo thực đơn, nhận xét và nhận diện ảnh; đọc lịch sử/thực đơn đã lưu vẫn được. Người dùng khác không bị rút đồng ý theo.
- Nhận xét tuần đã kết thúc được lưu cache, mở lại không gọi Gemini giả; RLS giữa hai người đúng.
- Các kiểm tra GĐ6–7 vẫn đạt: bữa ăn, tính dinh dưỡng, thống kê, nước uống, cân nặng và Storage.

Các tài khoản test tạm được xóa qua fixture teardown. Bộ này dùng mã backend trong workspace với Supabase thật, **không phải mã Python đang triển khai trên Render**.

## Android trên Pixel_8 có cửa sổ

Đã mở máy ảo ở chế độ có cửa sổ, tiêu đề `Android Emulator - Pixel_8:5554`, và chạy lại **9/9 test UI đạt** trên Android 17. Các test UI dùng repository giả, không gọi Gemini hoặc tài khoản cá nhân.

Các case bao gồm: gửi/khóa gửi trùng, xoay khi đang chờ, lỗi mạng/gửi lại cùng mã, hai loại hết lượt, crisis/ACTION_DIAL, đồng ý AI, đổi món/thêm nhật ký cần xác nhận, nhận xét và cờ refresh, xóa/rút đồng ý, đồng ý bị rút từ thiết bị khác.

Đã cài lại APK debug sau khi runner gỡ package và mở NutriSnap ở màn đăng nhập. Cửa sổ emulator được giữ mở. [Ảnh màn hình](../images/gd8b_phone_login.png). Chỉ có emulator đang kết nối, chưa có điện thoại vật lý qua ADB.

## Render hiện tại: chưa tương thích GĐ8B

Đã gọi trực tiếp `https://nutrisnap-api-7oc3.onrender.com/` và kiểm tra bằng tài khoản test tạm:

| Kiểm tra | Kết quả |
|---|---|
| GET /health | 200, service hoạt động |
| POST /auth/login | 200, đăng nhập tài khoản test thành công |
| GET /ai/consent | **404** |
| POST /chat trước đồng ý | **200** — chưa có lớp kiểm tra đồng ý 8A.1 |
| Chat khủng hoảng | 200, safety_mode=crisis, used_ai=false; không cần gọi Gemini |
| Gửi lại cùng client_message_id | **id phản hồi khác**, tạo tổng cộng 4 tin thay vì cùng một cặp tin |
| GET /chat/history | Chưa có max_chars; các tin chưa có safety_mode/support |
| GET /menu | 200 |
| DELETE /chat/history | 204 |

OpenAPI trên Render cũng thiếu `client_message_id` ở ChatIn và `can_refresh` ở InsightOut. [Báo cáo JSON](gd8b_render_live_check.json) chỉ lưu trạng thái/mã lỗi/boolean kiểm tra, không có token, mật khẩu hoặc nội dung lịch sử. Tài khoản test Render đã được xóa.

Migration 11 đã được xác minh. **Bước còn lại là cập nhật mã backend 8A.1 và redeploy Render**, rồi kiểm tra lại hợp đồng API và Android với dịch vụ đó. Chạy SQL không tự cập nhật mã Python đang chạy. Chưa thể nghiệm thu toàn bộ luồng Android → Render → Gemini với bản Render hiện tại.

Lệnh chạy lại probe Render (tự tạo/xóa tài khoản test, không in credentials):

```powershell
Set-Location backend
.venv\Scripts\python.exe scripts/check_gd8b_render.py
```

Exit code 0: tương thích hợp đồng GĐ8B; 2: dịch vụ chạy nhưng thiếu hợp đồng/hành vi bắt buộc; 1: lỗi kiểm tra hoặc cleanup. Các test với backend local có thể đạt trong khi Render vẫn chạy mã cũ; cần giữ hai kết quả này riêng biệt.
