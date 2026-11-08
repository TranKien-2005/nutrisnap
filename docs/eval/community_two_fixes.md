# Kiểm chứng hai bản sửa cộng đồng — 08/11/2026

## Thay đổi

- Đăng, sửa hoặc xóa bài thành công phát thông báo thay đổi chung. Bảng tin và các danh sách nhận thông báo theo vòng đời màn hình và tự tải lại, kể cả đăng từ chức năng chia sẻ nhật ký. Giữ bài cũ khi đang tải và bỏ phản hồi cũ về trễ.
- Mở lại tab Cộng đồng tự lấy bảng tin mới. Đây không phải cập nhật realtime khi đang đứng yên trong bảng tin.
- Dịch 5 chủ đề mặc định qua tài nguyên vi/en ở bộ lọc, ô chọn chủ đề khi soạn/sửa và nhãn trên thẻ bài. Tên tùy chỉnh của admin giữ nguyên; ID gửi API không đổi.

## Kiểm thử sau sửa

- `testDebugUnitTest`: 156 ca đạt, 0 lỗi, 0 bỏ qua. Thêm 3 ca cho tự tải lại theo phiên bản dữ liệu, giữ danh sách cũ, bỏ kết quả mạng cũ và giữ bộ lọc.
- `lintDebug`: 0 lỗi, 197 cảnh báo.
- `assembleDebug`, `assembleDebugAndroidTest`: thành công.
- Instrumentation trên `emulator-5554`: 5/5 ca đạt (`CommunityTopicsTest`, `CommunityPostingRefreshTest`, `CommunityPostCardTest`).
- Ca đăng bài mở màn soạn thật trên màn danh sách, bấm đăng, repository trả kết quả thành công, quay về thấy bài mới mà không kéo tải lại. API được giả lập, không đăng dữ liệu production.
- Kiểm ngôn ngữ dùng context vi/en, xác nhận cả 5 bản dịch, giữ tên chủ đề tùy chỉnh, nhãn tiếng Anh trên thẻ bài và tên hiển thị trong adapter ô chọn chủ đề.

Lượt đầu ca luồng đăng bài lỗi vì `ActivityScenario.launch` tạo task mới làm mất màn trước; sửa test để mở màn soạn từ Activity hiện tại. Lượt cuối đạt cả 5 ca.

## Bàn giao

APK mới đã cài đè trên máy ảo, giữ dữ liệu ứng dụng. Chưa thử đăng bài thật bằng tài khoản người dùng sau bản sửa; không có thay đổi backend/SQL/Render trong đợt này.

Kiểm tra tay: đăng một bài hợp lệ từ Cộng đồng hoặc chia sẻ nhật ký rồi quay lại bảng tin; chuyển ngôn ngữ sang English và kiểm tra bộ lọc, ô chọn chủ đề và nhãn chủ đề trên bài. Bài còn đang kiểm tra/bị chặn không được xuất hiện công khai; bài ngoài chủ đề đang lọc chỉ hiện khi chọn bộ lọc tương ứng hoặc Tất cả.
