# Thiết kế lại giao diện NutriSnap — 09/11/2026

Bản hiện tại dùng bố cục mới với tiêu đề Fraunces, số liệu Be Vietnam Pro, ảnh món ăn riêng, vòng tiến độ và thanh điều hướng nổi. Gam màu sáng gồm kem trắng, bạc hà, vàng bơ, xanh lam nhạt và cam đào; các mảng xanh đậm lớn đã được thay bằng nền sáng theo yêu cầu. Chế độ tối vẫn là lựa chọn riêng của người dùng.

Mốc khôi phục trước khi chỉnh: commit `030c281`, đã push lên nhánh `restore/pre-nov7-2026`.

## Nguồn tham khảo

- [Lifesum](https://lifesum.com/): tham khảo cách đưa hình món ăn và theo dõi dinh dưỡng vào một trải nghiệm gần gũi.
- [Yazio](https://www.yazio.com/en): tham khảo cách trình bày ứng dụng theo dõi bữa ăn và thói quen.
- [Oura — App experience](https://ouraring.com/blog/new-oura-app-experience/): phân cấp thông tin trong ngày và xu hướng dài hạn.
- [Mealligram](https://www.mealligram.com/en/): mối liên hệ giữa bữa ăn, thói quen và cộng đồng.
- [Material Design — Color roles](https://m3.material.io/styles/color/roles): tách vai trò màu nền, chữ, trạng thái và nút.

Hình ảnh và mã giao diện của các sản phẩm tham khảo không được sao chép vào ứng dụng.

## Bảng màu sáng

| Vai trò | Màu |
| --- | --- |
| Nền kem | `#FAF7EE` |
| Thẻ / thanh điều hướng | `#FFFFFF` |
| Bạc hà | `#E5F4B3` |
| Thẻ năng lượng vàng bơ | `#F0F5DC` |
| Cam đào của nút quét | `#FFD1B4` |
| Xanh lam của nước uống | `#DCEAF1` |
| Chữ chính | `#172F25` |

Các cặp màu chữ/nền có tài nguyên riêng theo chế độ sáng/tối. Màu trạng thái không thay thế nhãn chữ hoặc số liệu.

## Những thay đổi về bố cục

| Màn / thành phần | Thiết kế hiện tại |
| --- | --- |
| Trang chủ | Tiêu đề kiểu tạp chí; thẻ năng lượng sáng với ảnh bữa ăn trong vòng tiến độ; dải dinh dưỡng ngang; nước và nhịp khỏe đặt cạnh nhau; phần bữa ăn bên dưới. |
| Điều hướng | Thanh trắng nổi có góc bo, dấu nền cho tab đang chọn và nút quét cam đào; các danh sách có khoảng trống cuối để cuộn nội dung qua thanh điều hướng. |
| Nhật ký | Tiêu đề mới, lịch tuần bạc hà, thẻ tổng ngày sáng và nhãn calo nổi bật trên từng bữa. |
| Thống kê | Một chỉ số chính lớn trên thẻ vàng bơ, ba chỉ số bổ sung phía dưới, phần giải thích biểu đồ mở/đóng theo nhu cầu. |
| Hồ sơ | Tiêu đề serif, thẻ cá nhân bạc hà, danh sách chức năng bỏ khối trắng lớn và chia nhóm rõ hơn. |
| AI | Tiêu đề lớn trên nền bạc hà, hành động chính sáng, trạng thái và bộ lọc có khu vực riêng. |
| Cộng đồng | Tiêu đề toàn chiều rộng và ô đăng bài bạc hà; tiêu đề/ô đăng tự thu gọn khi cuộn để ưu tiên bảng tin. |
| Viết bài | Bỏ phần dẫn trong thẻ lớn, thay bằng tiêu đề ngắn; ô nhập lớn và nút đăng sáng cố định ở đáy. |
| Đã lưu / bài của tôi / thành viên | Thanh tiêu đề và thẻ giới thiệu theo kiểu chữ mới; thẻ giới thiệu sáng, hồ sơ thành viên có dải bạc hà. |
| Nhập / sửa bữa | Thẻ tổng năng lượng nổi bật, slider khẩu phần bỏ dãy chấm dày, thanh lưu cố định cùng phong cách. |

Giữ nguyên hợp đồng API và dữ liệu dinh dưỡng. Vòng tiến độ hiển thị tỷ lệ từ phản hồi thống kê ngày; ảnh trong vòng là hình trang trí, không được dùng để tính hoặc đại diện cho bữa ăn đã ghi. Tên chất dinh dưỡng tiếng Việt được làm rõ ở những vùng đã rà soát.

## Ảnh minh họa tạo riêng

- Công cụ: built-in **imagegen**, không dùng CLI/API fallback.
- Tệp dùng trong app: [studio_meal_hero.png](../../app/src/main/res/drawable-nodpi/studio_meal_hero.png).
- Ảnh PNG được giữ nguyên kênh alpha và chép vào dự án; không phụ thuộc tệp bên ngoài workspace.
- Prompt sử dụng:

> Create a production bitmap asset for a premium Vietnamese nutrition tracking Android app. A photorealistic overhead studio photograph of one generously filled shallow ivory ceramic bowl with balanced healthy Vietnamese-inspired lunch: sliced grilled chicken, brown rice, avocado fan, cucumber, cherry tomatoes, purple cabbage and fresh mint leaves. Perfect circular generous bowl, entire bowl visible, centered with ample transparent margin on all sides. Vivid natural fresh ingredient colors, refined editorial food photography, appetizing, tactile ceramic, subtle realistic soft shadow immediately underneath. True transparent background, no table, no props outside the bowl, no text, no numbers, no icons, no UI, no watermarks. The bowl must read beautifully at small 180dp size as the hero of a bold cream-and-forest-green nutrition app. Square image, crisp detailed food, overhead view.

## Ảnh chụp và kiểm tra

Mở [bộ ảnh giao diện](app_refresh_gallery.html). Các ảnh được chụp từ Activity/Fragment thật trên máy giả lập với repository giả lập. Không dùng tài khoản cá nhân hoặc gửi dữ liệu lên API/AI production.

- Build APK và APK kiểm thử thành công; 156 bài kiểm thử JVM đạt.
- Bộ hồi quy trên máy giả lập: 48/48 bài đạt. Sau chỉnh màu chữ cuối cùng, hai bài kiểm tra giao diện sáng/tối cũng đạt.
- Android lint: 0 lỗi, 244 cảnh báo; vẫn cần xử lý các cảnh báo trong những đợt bảo trì tiếp theo.
- Có kiểm tra chiều rộng 320dp với chữ 130%, và chế độ tối; cấu hình máy giả lập được khôi phục sau khi chạy.
- Các luồng hồi quy gồm Cộng đồng, AI, Cài đặt, trang chủ, nhật ký, thống kê, nhập bữa ăn và hồ sơ.

Chưa kiểm tra trực quan đầy đủ trên điện thoại vật lý, máy tính bảng hoặc mọi màn quản trị. Bộ kiểm thử offline không thay thế nghiệm thu API, upload và kiểm duyệt AI production.
