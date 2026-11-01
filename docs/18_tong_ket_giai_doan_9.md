# Tổng kết GĐ9 — Đã làm và công việc còn lại

Cập nhật: **01/11/2026**. Phạm vi: quản trị backend (GĐ9A) và quản trị trong ứng dụng Android (GĐ9B).

**Trạng thái chung: GĐ9 chốt ngày 01/11/2026 theo phạm vi đồ án.** Đã triển khai A01–A08 (trừ phần ghi ở mục 5), A11, A12, A13 và deploy lên production (`bac7058`). Sinh viên quyết định bỏ nghiệm thu thủ công trên production và A14 vì đây là đồ án môn học, không có người dùng thật. Vì vậy GĐ9 **đã hoàn thành về chức năng và kiểm thử trên môi trường test, nhưng chưa nghiệm thu trên production**.

## 1. GĐ9A — Backend đã làm được gì?

- **A01 — Đăng nhập, phân quyền:** bảo vệ các API quản trị; phân biệt `super_admin`, `content_admin`, `support` và người dùng thường; kiểm tra quyền hiện tại từ database, kể cả với JWT cũ; MFA/TOTP cho super_admin theo cấu hình.
- **A02 — Tổng quan:** API thống kê người dùng, lượt quét, tỷ lệ thành công, chuỗi theo ngày, món phổ biến và số yêu cầu AI đã dùng/ngân sách yêu cầu.
- **A03 — Người dùng:** danh sách, tìm kiếm, chi tiết tối thiểu, khóa/mở khóa và đổi vai trò theo quyền; thu hồi phiên; yêu cầu gửi email đặt lại mật khẩu. Không cung cấp ảnh bữa ăn, chat hay hồ sơ sức khỏe qua màn quản lý người dùng.
- **A04 — Món ăn:** danh sách/bộ lọc, thêm/sửa, xóa mềm/khôi phục, alias, kiểm tra dinh dưỡng, cảnh báo và trùng lặp; xem trước và xác nhận nhập CSV với tính nguyên tử, chống ghi lặp và kiểm tra dữ liệu thay đổi sau preview; xử lý ảnh bỏ thông tin EXIF.
- **A12 — Audit:** ghi lại các thao tác quản trị, truy vấn/lọc lịch sử và bảo vệ audit khỏi sửa/xóa qua các luồng quản trị.
- Có migration 12, rollback, kiểm thử SQL/RLS và công cụ nghiệm thu. Migration production và backend Render commit `37adc96` có bằng chứng ngày 27/10; MFA production đã kiểm chứng. Đây là bằng chứng triển khai lịch sử, chưa phải xác nhận trạng thái dịch vụ trực tiếp ngày 01/11.

Chi tiết: [tài liệu GĐ9A](16_giai_doan_9a.md), [triển khai production](eval/gd9a_production_deploy.json).

## 2. GĐ9B — Android đã làm được gì?

- Có lối vào **Hồ sơ → Quản trị**, lấy quyền từ server và chỉ hiển thị menu phù hợp từng vai trò.
- Có màn TOTP: nhập mã, xử lý mã sai/hết hạn, tạo challenge mới, lưu phiên aal2 và kiểm tra lại quyền trước khi mở quản trị.
- Có dashboard, danh sách/bộ lọc món, form thêm/sửa, alias, xóa/khôi phục, chọn file CSV, xem trước và xác nhận nhập.
- Có danh sách/chi tiết người dùng, khóa/mở khóa, đổi vai trò và nút gửi email reset; người dùng nhập mã trong thư admin gửi mà không phải yêu cầu thêm email.
- Có danh sách audit, bộ lọc và xem thay đổi trước/sau.
- Có giao diện Material, trạng thái tải/rỗng/lỗi và thử lại; giữ draft form khi xoay màn hình. Dữ liệu quản trị giữ trong RAM, xóa khi hết phiên/đăng xuất; màn quản trị dùng `FLAG_SECURE`.
- Đã sửa lỗi NPE khi đổi mục/đọc trạng thái khóa, lỗi kết nối cũ sau TOTP; retry kết nối một lần chỉ cho GET trong điều kiện cho phép, không tự gửi lại thao tác ghi.
- Có unit test, UI test bằng dữ liệu giả, kiểm tra 5 tài khoản Supabase test và công cụ điều khiển UI thật. Có test chụp cây view bằng dữ liệu giả để soát giao diện, không tắt `FLAG_SECURE`.

Chi tiết: [tài liệu GĐ9B](17_giai_doan_9b.md).

## 3. Kiểm chứng đã có và giới hạn

| Bằng chứng | Kết quả và giới hạn |
|---|---|
| Backend offline chạy ngày 01/11 | **310/310 đạt**, có 4 cảnh báo thư viện/khóa giả trong test. Không gọi live suite. |
| Android kiểm tra ngày 01/11 | `testDebugUnitTest` và `compileDebugAndroidTestJavaWithJavac` thành công; task unit test dùng kết quả còn hợp lệ (`UP-TO-DATE`). Chưa chạy UI trên thiết bị trong lượt này. |
| GĐ9A test ngày 31/10 | Offline 310/310, live API 16/16, không skip; bằng chứng SQL do sinh viên chạy, có đối chiếu PostgREST. Xem [báo cáo nghiệm thu](eval/gd9a_acceptance.json) và [bằng chứng SQL](eval/gd9a_supabase_sql_acceptance.json). |
| Android theo báo cáo 30/10 | Unit 122/122, lint 0 lỗi, UI dữ liệu giả 17/17; đây là lịch sử, không phải lượt chạy lại ngày 01/11. Xem [đồng bộ bằng chứng](eval/gd9_dong_bo_bang_chung.json). |
| TOTP trên emulator + Supabase test | Có lượt thành công aal1 → mã sai → mã đúng → aal2 → menu admin; có lịch sử lỗi mạng. Xem [báo cáo MFA](eval/gd9b_mfa_android_test.json). |
| Thao tác UI thật ngày 01/11 | **7/7 phần đạt** (matrix, foods, CSV, users, audit, permission, session), gồm chờ thật 10 phút không thao tác; dọn hết fixture. Môi trường: emulator Android 17, backend loopback `ADMIN_REQUIRE_MFA=false`, Supabase test; mã chưa commit trên nền `8d69c5b`. Không thay thế nghiệm thu trên Render/thiết bị thật. Bước `role_granted_while_running` chỉ ghi nhận, không kiểm tra: lượt đạt ghi nút Quản trị chưa hiện sau 6 giây quay lại app, lượt trước ghi có hiện. Xem [báo cáo UI thật](eval/gd9b_app_live.json). |
| Android kiểm tra ngày 01/11, sau bản sửa | UI dữ liệu giả 33 ca: 27 đạt, 6 bỏ qua (cần tài khoản thật), 0 lỗi; lint 0 lỗi. Lượt đầu cùng ngày hỏng 16 ca vì emulator bị offline, chạy lại trên emulator ổn định thì hết. |
| Lỗi phát hiện và sửa ngày 01/11 | (1) Backend trả 503 khi Supabase đóng kết nối dùng chung lúc rảnh, làm ẩn nút Quản trị: nay đọc lại một lần (`retry_stale_connection`). Có thể liên quan các lần 503 ngày 25/10 nhưng chưa chứng minh. (2) App báo "Kết nối bị gián đoạn" sau khi chọn file: nay bỏ kết nối rảnh sau 4 giây; nguyên nhân là suy luận, lỗi không tái hiện ở lượt sau. (3) Ô tìm món ghi "tên hoặc mã" nhưng backend chỉ tìm theo tên/alias: đã sửa dòng gợi ý, chưa thêm tìm theo mã. |

Bốn lần lỗi 503/timeout ngày 25/10 vẫn được ghi mở; một số nguyên nhân chưa xác định. Các lượt chạy sau đạt chỉ chứng minh không tái hiện trong lượt đó, không chứng minh đã sửa nguyên nhân. Xem [phân tích live](eval/gd9a_live_ket_qua.md).

## 4. Chưa kiểm chứng khi chốt GĐ9

Các mục dưới đây không làm theo quyết định ngày 01/11, không được hiểu là đã đạt. Nên thử lại trước buổi bảo vệ nếu sẽ demo phần tương ứng; GĐ12 cũng có kiểm thử tổng thể.

- Các màn hình Đợt 2 **chưa từng chạy với backend thật**: giao diện chỉ thử bằng dữ liệu giả, backend thử riêng trên project test. Có thể còn lỗi khi ghép nối, nhất là xuất file và xem ảnh.
- Migration 13 trên production do sinh viên chạy; Claude chỉ xác nhận Render có route mới và trả 401 khi chưa đăng nhập, chưa gọi được khi đã đăng nhập.
- Đổi mật khẩu bằng mã trong email do admin gửi.
- Hồi quy app nối Render, gồm trợ lý AI; thiết bị thật khi mạng yếu và Render ngủ.
- CSV: preview hết hạn và dữ liệu đổi sau preview trên app. Bước cấp quyền khi app đang mở chỉ được ghi nhận, không kiểm tra.
- UI test có lúc lỗi rồi tự hết khi chạy lại (`resetEmailNeedsReasonAndUsesResetEndpoint`, `superAdminMenuSecureFlagAndRotation`), chưa rõ nguyên nhân.
- Bốn lần 503/timeout ngày 25/10 chưa chứng minh được nguyên nhân.

## 5. Đợt 2

Chi tiết và giới hạn: [tài liệu Đợt 2](19_giai_doan_9_dot2.md). Đã làm A05, A06, A07, A08, A11, A13. Chưa làm: A14, A09, A10, chọn mô hình AI, chế độ bảo trì, phiên bản app tối thiểu, xuất PDF.
