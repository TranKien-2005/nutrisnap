# Thiết kế đồng bộ Cộng đồng — 09/11/2026

Giao diện Android native của toàn bộ chức năng Cộng đồng dùng chung nền xanh rất nhạt, thẻ theo màu sáng/tối, chữ Be Vietnam Pro, góc bo 20dp và nút chính xanh đậm ở chế độ sáng. Màu cam dành cho lời mời chia sẻ, lượt thích và thông tin bữa ăn.

## Nguồn tham khảo và cách áp dụng

- [Mealligram](https://www.mealligram.com/en/): chia sẻ bữa ăn và hành trình sức khỏe, giữ thông tin dinh dưỡng gần nội dung chia sẻ.
- [Dribbble — Healthy mobile app](https://dribbble.com/search/healthy-mobile-app): tham khảo bố cục ứng dụng dinh dưỡng, khoảng cách và phân cấp chữ. Không sử dụng hình ảnh hay tài sản thiết kế của tác giả trong app.
- [Material Design — Cards](https://m1.material.io/components/cards.html): phân tách tác giả, nội dung, thông tin bổ sung và hành động trong thẻ bài.
- [Material Components Android — Bottom sheets](https://github.com/material-components/material-components-android/blob/master/docs/components/BottomSheet.md): bảng thao tác mở từ dưới cho menu cộng đồng, bài viết và bình luận.

## Các màn đã thay đổi

| Màn / thành phần | Thay đổi |
| --- | --- |
| Bảng tin | Ô mở trình đăng bài, lọc chủ đề dạng viên, thẻ bài đồng bộ và trạng thái trống. |
| Thẻ bài / chi tiết | Avatar tròn, ảnh lớn theo chiều rộng màn hình, thẻ bữa ăn, số lượt thích/bình luận riêng, hàng hành động có nhãn; bài dài có nút Xem thêm dẫn tới chi tiết. |
| Viết / sửa bài | Phần giới thiệu, chọn chủ đề, ô nội dung lớn, vùng thêm ảnh với ảnh xem trước 120dp; nút gửi cố định dưới màn hình. |
| Chia sẻ bữa ăn | Thẻ chọn thông tin công khai và bản xem trước dùng cùng kiểu thẻ; giữ nguyên lựa chọn dữ liệu chia sẻ. |
| Bình luận / sửa bình luận | Bong bóng có viền nhẹ, avatar tròn, menu thao tác và ô nhập cố định; nút gửi rõ ràng. |
| Bài của tôi | Phần giới thiệu riêng, bộ lọc trạng thái, nhãn kiểm duyệt và lý do. |
| Đã lưu | Phần giới thiệu bộ sưu tập, thẻ bài và trạng thái trống. |
| Trang thành viên | Thẻ hồ sơ có dải xanh đậm, avatar, số bài công khai, chặn/bỏ chặn và báo cáo. |
| Người đã chặn | Danh sách RecyclerView có thể cuộn, từng người có avatar và nút bỏ chặn. |
| Menu | Bảng mở từ dưới với biểu tượng và vùng chạm lớn; phân biệt thao tác xóa bằng màu. |
| Nội quy / báo cáo / khiếu nại / xác nhận | Hộp thoại chung, biểu tượng, nội dung hướng dẫn và ô nhập có kiểm tra hợp lệ. |
| Xem ảnh | Ảnh toàn màn hình có nút đóng nhìn thấy được. |

Ô nhập và nút gửi bình luận được vô hiệu hóa khi API trả hạn chế `no_comment`, đồng thời vẫn hiện lý do. Các nút đăng bài tiếp tục kiểm tra hạn chế `no_post`.

## Ảnh giao diện

Mở [bộ ảnh xem trước](community_design_gallery.html). Ảnh chụp trực tiếp từ máy giả lập Pixel 8, dùng repository giả lập và nội dung mẫu. Các số đếm, tên thành viên và trạng thái trong ảnh không phải dữ liệu production. Màn bảng tin được chạy trong host kiểm thử nên không có thanh điều hướng chính của ứng dụng.

## Kiểm tra

Lệnh build: `assembleDebug assembleDebugAndroidTest testDebugUnitTest lintDebug --no-configuration-cache`, sử dụng JDK Android Studio. Cấu hình lựa chọn JDK tạm thời được khôi phục sau khi chạy.

Các lớp instrumentation: `CommunityCompleteFlowsTest`, `CommunityTopicsTest`, `CommunityPostingRefreshTest`, `CommunityPostCardTest`; ba phương thức của `CommunityDesignTest` kiểm tra các màn sáng/tối và việc khóa ô bình luận.

- Build APK và APK kiểm thử: thành công.
- Instrumentation trên máy giả lập: **34/34 ca đạt, 0 lỗi**, 153,049 giây. Log: `build/community-design-suite.txt`.
- JVM: **156 ca đạt, 0 lỗi**.
- Android lint: **0 lỗi, 207 cảnh báo** trên toàn dự án; các cảnh báo chưa được xử lý hết.
- Kiểm tra bộ ảnh: 14 ảnh, các liên kết trong gallery đều trỏ tới tệp tồn tại.

Kiểm thử UI dùng dữ liệu giả lập, không thay thế kiểm thử upload, kiểm duyệt AI hoặc API production. Chưa kiểm tra trực quan trên điện thoại vật lý, thiết bị màn hình nhỏ hoặc ở cỡ chữ lớn.
