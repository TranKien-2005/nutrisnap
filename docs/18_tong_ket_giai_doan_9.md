# Tổng kết GĐ9 — Đã làm và công việc còn lại

Cập nhật: **01/11/2026**. Phạm vi: quản trị backend (GĐ9A) và quản trị trong ứng dụng Android (GĐ9B).

**Trạng thái chung:** đã triển khai chức năng Đợt 1 (A01, A02, A03, A04, A12), có kiểm thử tự động và bằng chứng trên môi trường test. **Chưa hoàn tất GĐ9:** nghiệm thu thao tác thực tế Đợt 1 còn thiếu; Đợt 2 chưa bắt đầu. Có mã nguồn hoặc test đạt không đồng nghĩa đã nghiệm thu toàn bộ trên production.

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

## 4. Cần làm để chốt Đợt 1

- [ ] Thử đổi mật khẩu bằng **mã của đúng email admin đã gửi**. Việc thư đã đến hộp thư thật chưa đủ; lần đổi bằng thư do người dùng tự yêu cầu không thay thế bước này.
- [ ] Hoàn tất bảng thao tác app với đủ 5 tài khoản: 3 vai trò admin, 2 user; kiểm tra menu/quyền và mọi thao tác ghi với backend đã triển khai.
- [x] Xử lý và chạy lại các phần UI thật đang thất bại; phân biệt lỗi công cụ tìm ô/chọn file với lỗi app/backend (01/11, trên project test).
- [ ] Deploy bản sửa backend 01/11 lên Render và cài APK mới; các bản sửa này chưa có trên production.
- [ ] Thử nhiều CSV thật qua bộ chọn file Android: hợp lệ, sai định dạng, quá cỡ, trùng, preview hết hạn và dữ liệu đổi sau preview; đối chiếu database trước/sau và audit, kiểm tra không ghi lặp khi thử lại.
- [ ] Thử thay đổi quyền/khóa/thu hồi phiên khi app đang mở; đăng xuất, hết phiên, nền và quay lại, idle 10 phút, process death, Recents.
- [ ] Kiểm tra trên thiết bị thật khi mạng yếu/mất mạng và Render ngủ; xác nhận trạng thái lỗi/thử lại, không làm lộ dữ liệu quản trị.
- [ ] Hoàn tất hồi quy app nối Render, gồm trợ lý AI còn thiếu, và xác nhận lại hợp đồng API/MFA của bản triển khai sử dụng để nghiệm thu.
- [ ] Lưu bằng chứng theo ngày, commit, môi trường và kết quả thật. Khi cần nghiệm thu live mới, chạy lại SQL/live suite đúng project; bằng chứng SQL phải còn trong 72 giờ và khớp hash migration/test, không sửa thời gian để hợp thức hóa.
- [ ] Chốt nghiệm thu Đợt 1 trước khi triển khai Đợt 2 theo kế hoạch hiện tại.

## 5. Đợt 2 — Phần còn lại để hoàn thành GĐ9

Các mục dưới đây **chưa triển khai trong phạm vi Đợt 1**; cần hoàn thiện backend, giao diện Android tương ứng và kiểm thử quyền/dữ liệu thật.

| Mục | Công việc cần làm |
|---|---|
| A05 — Đề xuất món | Duyệt, từ chối, gộp đề xuất và phản ánh trạng thái đúng trên app. |
| A06 — Phản hồi nhận diện/ảnh huấn luyện | Xem ảnh bằng signed URL theo consent hoặc lý do hỗ trợ có audit; duyệt nhãn, xuất dữ liệu bỏ EXIF/GPS. Khi rút consent huấn luyện: loại ảnh khỏi tập huấn luyện, chặn xem/xuất cho mục đích này, giữ ảnh trong nhật ký người dùng. |
| A07 — Giám sát AI | Usage theo loại/ngày, mã lỗi, độ trễ p95, fallback và định nghĩa/tính tỷ lệ chỉnh sửa. |
| A08 — Chatbot/prompt | Chỉ xem chat bị báo cáo theo quyền; version, preview, restore prompt; giữ cố định `SECURITY_FRAME`. |
| A13 — Cấu hình hệ thống | Allowlist khóa, kiểm tra kiểu/khoảng giá trị; `crisis_support` chỉ super_admin và bắt buộc số cấp cứu. |
| A11 — Báo cáo | Báo cáo ẩn danh và bảo vệ xuất CSV trước công thức độc hại. |
| A14 — Tùy chọn theo kế hoạch | Nếu đưa vào phạm vi, chỉ giữ thời điểm yêu cầu/hoàn tất; xác nhận phạm vi trước khi chốt GĐ9. |

- [ ] Có kiểm thử thực tế cho consent và export training, chặn chat không bị báo cáo, quyền cài đặt; không chỉ dùng mock.
- [ ] Nghiệm thu backend và Android Đợt 2, chạy hồi quy các chức năng cũ, cập nhật tài liệu/cấu hình/thứ tự migration và bằng chứng triển khai.
- [ ] Chốt phạm vi tính năng bắt buộc/tùy chọn theo tài liệu kế hoạch; chỉ tuyên bố **GĐ9 hoàn tất** khi Đợt 1 và các mục Đợt 2 đã chốt đều đạt.

## 6. Thứ tự tiếp tục đề xuất

1. Chốt luồng email reset và sửa/hoàn tất kiểm thử UI thật Đợt 1.
2. Nghiệm thu 5 tài khoản trên bản triển khai, thiết bị thật và hồi quy app.
3. Triển khai từng nhóm Đợt 2 theo quyền và quy tắc riêng tư đã thống nhất.
4. Nghiệm thu toàn GĐ9, hoàn thiện tài liệu bàn giao và bằng chứng theo đúng phiên bản.
