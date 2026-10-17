# Thử chatbot trực tiếp trên Pixel_8 — 14/10/2026

Tài khoản riêng `chatdemo-18885b@nutrisnap.test`, hồ sơ người trưởng thành giả. Tài khoản được giữ lại theo yêu cầu để người dùng thử tiếp; mật khẩu chỉ nằm trong file tạm thuộc `build/` bị Git bỏ qua và được bàn giao riêng.

Môi trường: APK debug dùng `http://127.0.0.1:8000/` qua `adb reverse`; backend 8A.1 tại máy, Supabase thật. Render kiểm tra đầu lượt vẫn không có `/ai/consent`, nên đây không phải nghiệm thu Android kết nối Render mới.

- Nhập email bằng ADB bị Gboard tiếng Việt biến đổi chữ. Công cụ đăng nhập Espresso `replaceText` nhập đúng, đăng nhập thật thành công. Nội dung tiếng Việt của giao diện hiển thị đúng dấu.
- Đọc chính sách, bấm đồng ý trên màn hình; server xác nhận phiên bản `2026-10-13.1` và thời điểm đồng ý.
- Gửi câu hỏi gợi ý về protein: nút gửi khóa và hiện “Đang trả lời…”. Gemini thật timeout; backend trả 503 sau khoảng 55 giây, app giữ nội dung và 30/30 lượt. Chưa có câu trả lời AI thông thường thành công trong lượt thử này.
- Phát hiện lỗi app coi mọi 503 có mã lỗi như Render đang khởi động, giữ mã yêu cầu đã thất bại. Sửa `ApiError`: chỉ coi 502/503/504 không có mã lỗi backend là `SERVER_WAKING`; thêm unit test bảo đảm lỗi AI đã xác nhận cho sửa nội dung và gửi mã mới, không chèn tin trùng hoặc trừ lượt giả. Chạy `testDebugUnitTest` thành công.
- Kết nối Supabase bị ngắt một lần; khởi động lại backend thử và đọc consent/history thành công.
- Test instrumentation khủng hoảng dùng thời gian chờ cố định không thành công; không tính vào kết quả đạt. Sau đó thao tác trực tiếp trên giao diện với câu tiếng Anh tổng hợp: POST /chat 200 khoảng 3,3 giây, hiện thẻ khủng hoảng của backend, không có nút báo cáo, còn 30/30 lượt.
- Bấm nút hỗ trợ trên thẻ: ứng dụng Điện thoại mở bàn phím với `115` đã điền. Không bấm nút Call, không thực hiện cuộc gọi. Ảnh xác nhận: `docs/images/gd8b_demo_dialer.png`.

Ảnh: `docs/images/gd8b_demo_consent.png`, `gd8b_demo_waiting.png`, `gd8b_demo_chat_error.png`, `gd8b_demo_crisis.png`. Không coi timeout là kết quả chat thường đạt.

Để build lại bản thử tại máy:

```powershell
./gradlew.bat assembleDebug -PnutrisnapDebugBaseUrl=http://127.0.0.1:8000/
adb reverse tcp:8000 tcp:8000
```

Không truyền thuộc tính này thì debug dùng Render như trước; release luôn dùng URL Render. HTTP chỉ được cho loopback ở manifest/network security của debug; release giữ cấm cleartext.
