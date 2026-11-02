# Kiểm thử quản trị — bản cuối (02/11/2026)

**Phiên bản code:** nền `f48c50a` + nâng cấp giao diện quản trị (commit kèm tài liệu này).
**Môi trường:** emulator `Pixel_8` (Android 17, 1080×2400), ngôn ngữ app `vi` đặt bằng `adb shell cmd locale set-app-locales com.example.nutrisnap --locales vi`, chế độ sáng, hoạt ảnh hệ thống tắt. Gradle dòng lệnh, `GRADLE_USER_HOME=D:\GradleHome`, TEMP trỏ `D:\tmp`.

## 1. Kết quả

| Bộ kiểm thử | Loại | Kết quả | Ghi chú |
|---|---|---|---|
| Android unit test (`testDebugUnitTest`) | JVM | **145/145 đạt**, 0 bỏ qua | Sau build sạch (`clean`) |
| Android lint (`lintDebug`) | Tĩnh | **0 lỗi**, 171 cảnh báo | Trước khi sửa có 2 lỗi `NewApi` (xem mục 2) |
| `assembleDebug`, `assembleDebugAndroidTest` | Build | Thành công | APK: `app/build/outputs/apk/debug/app-debug.apk` |
| `AdminSectionScreensTest` + `AdminScreensTest` + `AdminScenariosTest` | UI, **dữ liệu giả** | Lượt 9: **26/26 đạt**, 0 bỏ qua. Lượt 10 (sau sửa chip/nhãn): 25/26 | Ca lỗi ở lượt 10 xem mục 3 |
| `AdminScenariosTest#backgroundHides…` chạy riêng | UI, dữ liệu giả | 5/5 đạt | |
| `AdminUiCaptureTest` (sáng + tối) | Vẽ cây view, dữ liệu giả | 4/4 + 4/4 đạt, 116 ảnh | Ảnh `_preview`, không phải bằng chứng nghiệp vụ |
| Backend `pytest` offline (`backend/tests`) | Python, Supabase/Gemini giả | **449/449 đạt**, 4 cảnh báo thư viện | Gồm `test_support.py`, `test_gd9_dot2.py`, `test_gd9a_admin.py` |
| Hợp đồng API Android ↔ Render | Đọc OpenAPI thật | 37/37 endpoint admin của app có trên Render | `PUT admin/users/{id}/{operation}` khớp `/lock` và `/role` |

**Phạm vi theo vai trò (test dữ liệu giả):** `supportMenuHasNoFoodOrAudit`, `contentMenuAndHtmlIsLiteral`, `superAdminMenuSecureFlagAndRotation`, 2 ca người dùng thường bị chặn, `api403ReturnsToUserAndClearsAdminMemory`, `roleRevokedWhileInBackgroundReturnsToUser`, `missingPermissionClosesSection`, hết phiên (`expiredSessionDuringListGoesToLogin`, `idleTimeoutRequiresRealLogin` — chạy thật khi emulator đã bật > 11 phút), khôi phục sau process death, CSV (xác nhận, khóa idempotency khi thử lại, dòng lỗi, quá cỡ), hỗ trợ (kiểm tra nội dung trả lời, gửi, đóng/mở lại).

**Không chạy lần này:** test tích hợp backend thật (`tests_live`, `AdminLiveAccountsTest`) vì máy này không có `backend/.env` của project test và không có tài khoản quản trị test. Bằng chứng backend thật cho phân quyền là lịch sử: GĐ9A live 16/16 (31/10), GĐ12 API 170/170 và UI 27/27 trên Render (01/11). Chưa có bằng chứng chạy thật cho hỗ trợ A14 trên production.

## 2. Lỗi tìm thấy và đã sửa

| Lỗi | Hậu quả | Sửa |
|---|---|---|
| `access.moreSections()` khi `/admin/me` hoặc API danh sách trả 403 ngay lúc tải | App crash (NPE) | Kiểm tra `access != null` (`AdminActivity.onAuthorized`, `openSection`); xác nhận bằng `api403ReturnsToUserAndClearsAdminMemory` đạt |
| `ValueAnimator.areAnimatorsEnabled()` (API 26) ở hoạt ảnh trang chủ, `minSdk 24` | Crash trên Android 7.x khi mở trang chủ | `IdleLoop.animatorsEnabled()` đọc `ANIMATOR_DURATION_SCALE` trên Android 7 |
| `missingPermissionClosesSection` để `MainShellActivity` thật mở, gọi Render bằng token giả, nhận 401 rồi mở Đăng nhập **bất đồng bộ** đè lên test sau | `closedTicketOffersReopenOnly` lỗi ở lượt 8 (cây view đang ở màn Đăng nhập) | Chặn `MainShellActivity` bằng `ActivityMonitor` như các test khác; thêm khẳng định màn quản trị DESTROYED và chuyển về phía người dùng đúng 1 lần |
| Test so khớp chữ tiếng Việt nhưng emulator en-US | 8 ca hỏng sau khi nhãn chuyển vào `strings.xml` | Đặt ngôn ngữ app trước khi chạy; `AppLocaleRule` chỉ kiểm tra và báo lệnh cần chạy (đổi ngôn ngữ trong test làm Activity tạo lại giữa chừng) |
| Chip lọc chưa chọn không có viền trên nền thẻ trắng; hai hàng chip cách nhau ~45dp | Khó nhận ra chip bấm được | Viền `colorOutlineVariant` 1dp, khoảng dọc 0 (vùng chạm 48dp giữ nguyên) |
| Nút "Đánh dấu hoàn tất" xuống 2 dòng cạnh "Gửi trả lời" | Bố cục vỡ | Nút ghi "Hoàn tất"; hộp thoại xác nhận giữ tiêu đề đầy đủ |

## 3. Còn mở

- `AdminScenariosTest#backgroundHidesContentRechecksServerAndClosesDialogs`: lượt chạy cả bộ số 10 lỗi vì lần bấm tab Món ăn đầu tiên sau khi mở màn không chuyển tab; lượt 9 cùng bộ đạt; chạy riêng 5/5 đạt. **Chưa xác định nguyên nhân gốc**, không tính là đạt. Tài liệu GĐ9 đã ghi hiện tượng UI test quản trị lúc lỗi lúc đạt từ trước.
- Dashboard đếm "Yêu cầu hỗ trợ mới" chỉ tính trạng thái `open`; yêu cầu `in_progress` có tin mới của người dùng không được đếm ở đây (vẫn hiện nhãn "Cần trả lời" trong danh sách).
- Còn chuỗi tiếng Việt viết cứng ở `BaseAdminActivity`, `AdminMfaActivity`, `MfaRepository`, `AdminModels`.
