# Kiểm thử cộng đồng phía người dùng — 08/11/2026

## Phạm vi và cách chạy

Chạy Espresso/instrumentation trên `emulator-5554`, Android 17, giao diện thật. API được thay bằng repository/dữ liệu thử trong bộ nhớ, không sử dụng hay thay đổi tài khoản, bài viết, bình luận, danh sách chặn hoặc hạn chế trên production.

Các lớp: `CommunityCompleteFlowsTest` (kế thừa 8 ca từ `CommunityUserFlowsTest`), `CommunityTopicsTest`, `CommunityPostingRefreshTest`, `CommunityPostCardTest`.

Log cuối: `build/community-complete-flows-result.txt`. Ảnh: `docs/images/community_user_qa/`.

## Danh mục đã kiểm

| Nhóm | Hành vi/assertion |
|---|---|
| Nội quy | Cổng nội quy; mở nội quy và bấm đồng ý; hiện bảng tin sau thành công. |
| Bảng tin | Hiển thị bài; trạng thái trống; chọn chủ đề không có bài; quay lại Tất cả. |
| Đăng bài | Chặn bài trống/chưa chọn chủ đề; gửi bài chữ; nhận kết quả thành công; quay về danh sách thấy bài mới không cần kéo tải. |
| Kiểm duyệt | Hiển thị lý do bài bị chặn; trạng thái đang kiểm tra/cần xem xét trong Bài của tôi. Phản hồi kiểm duyệt được giả lập. |
| Sửa/xóa bài | Mở sửa từ menu, thay nội dung, lưu, quay về thấy nội dung mới; xác nhận xóa và cập nhật danh sách trống. |
| Bữa ăn | Xem trước tên món/calo; bữa không có ảnh không làm tăng bộ đếm; gửi ID bữa và các trường chia sẻ đã chọn. Không kiểm lại SQL snapshot trong ca UI. |
| Ảnh | Đưa URI ảnh JPEG thử vào callback nhận ảnh; chạy xử lý ảnh Android thật, hiện xem trước, đếm ảnh, bấm bỏ ảnh. Không xác nhận thao tác chọn trong picker hệ thống. |
| Bản nháp | Tạo lại Activity và kiểm nội dung/chủ đề còn nguyên. |
| Thích/lưu | Bấm thích/bỏ thích, số đếm; lưu/bỏ lưu và mô tả nút; bỏ lưu trong danh sách Đã lưu làm thẻ biến mất. |
| Bình luận | Chặn gửi rỗng; gửi mới và xóa ô nhập; mở sửa, lưu nội dung mới; xác nhận xóa và gỡ khỏi danh sách; hiển thị lý do bình luận bị chặn. |
| Thành viên | Hiển thị hồ sơ và bài; chặn có xác nhận; đổi nút thành Bỏ chặn; bỏ chặn và hiện lại bài. |
| Danh sách chặn | Hiển thị thành viên; bỏ chặn; hiển thị danh sách trống. |
| Báo cáo | Mở hộp thoại; gửi lựa chọn spam; xác nhận target_type/target_id/reason đúng ở repository. |
| Khiếu nại | Không gửi lý do rỗng; gửi lý do hợp lệ; hiển thị trạng thái chờ xử lý sau phản hồi thành công. |
| Hạn chế | Banner cấm đăng hiện lý do; bấm Viết bài không mở màn soạn; chi tiết bài hiện thông báo cấm bình luận. |
| Lỗi dữ liệu/mạng | 404 hiện thông báo không tồn tại và ẩn khung bình luận; lỗi mạng hiện thông báo trên bảng tin. |
| Ngôn ngữ | 5 chủ đề mặc định vi/en, tên tùy chỉnh giữ nguyên, metadata bài tiếng Anh, adapter chọn chủ đề đúng bản dịch. |
| Nút thẻ bài | Các nút gọi đúng hành động; bài bị chặn không cho thích/lưu. |

## Kết quả các bộ kiểm độc lập

- Lượt instrumentation cuối: **31/31 ca đạt, 0 lỗi**, 103,633 giây. Đây là kết quả giao diện với API giả, không phải nghiệm thu production.
- Sau khi xem ảnh bằng chứng, bổ sung assertion chờ Glide tải drawable ảnh xem trước; chạy riêng ca ảnh đạt **1/1** trong 14,515 giây (`build/community-image-result.txt`). Không chạy lại cả 31 ca vì chỉ thay đổi assertion trong ca ảnh.
- Android JVM toàn dự án: **156 đạt, 0 lỗi, 0 bỏ qua**.
- Android lint: **0 lỗi, 197 cảnh báo**.
- Backend offline toàn dự án: **479 đạt**, 4 cảnh báo thư viện. Đây không phải kiểm thử Supabase/Gemini thật.
- APK kiểm thử build thành công.

## Giới hạn nghiệm thu

Không thể dùng kết quả UI với API giả để kết luận mọi chức năng đã được nghiệm thu end-to-end trên production. Lượt này chưa xác minh lại:

- AI Gemini thật, chất lượng phân loại ảnh/văn bản và tải ảnh lên Storage thật qua giao diện.
- Chọn ảnh trong giao diện Photo Picker hệ thống: công cụ ActivityMonitor không chuyển kết quả chọn về như mong đợi. Ca xử lý URI sau picker được kiểm riêng.
- Khiếu nại thành công trên production khi trước đó đã gặp HTTP 429; không reset hay bỏ qua limiter production. Ca UI chỉ kiểm đường phản hồi thành công.
- Phân trang với dữ liệu lớn, nhiều người tương tác đồng thời, cập nhật realtime, độ trễ thực tế trên Render.
- Cả chuỗi thông báo từ thao tác admin thật → cơ sở dữ liệu → app người dùng. Ca hiện tại chỉ kiểm banner/thông báo hạn chế khi API trả dữ liệu.
- Phân quyền, RLS giữa nhiều tài khoản và các chức năng quản trị cộng đồng không được nghiệm thu lại trong lượt UI phía người dùng này.

Điểm cần cải thiện qua đọc code: hạn chế bình luận hiện thông báo nhưng ô nhập/nút gửi chưa bị khóa tại UI; backend vẫn phải kiểm và từ chối thao tác. Chưa coi đây là bằng chứng vượt quyền backend.

## Ghi chú về công cụ kiểm thử

Lượt đầu có lỗi bộ chọn tên thành viên trùng, dữ liệu giả trả đồng bộ và chia sẻ cùng đối tượng không giống JSON qua Retrofit; đã sửa fixture dùng callback bất đồng bộ và bản sao dữ liệu. Một lượt bị dừng vì ca giả lập Photo Picker bị kẹt. Các lỗi công cụ này không được ghi là lỗi ứng dụng.
