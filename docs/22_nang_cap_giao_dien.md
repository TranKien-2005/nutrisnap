# Nâng cấp giao diện Android (01/11/2026)

Chỉ đổi giao diện: không đổi API, không có migration SQL, không đổi cấu hình.

![Giao diện sáng](images/ui_2026_sang.png)
![Giao diện tối](images/ui_2026_toi.png)

## Hai phong cách, hai theme

| Khu vực | Theme | Phong cách |
|---|---|---|
| Khởi động, đăng nhập, đăng ký, quên mật khẩu | `Theme.NutriSnap.Auth` | Bàn ăn minh hoạ tự vẽ (`illus_*`, `AuthHeroView`), nền giấy, tiêu đề Fraunces, ô nhập một đường kẻ |
| Trong app | `Theme.NutriSnap` | Nền xanh nhạt `#EBF0E7`, thẻ trắng, thẻ calo xanh rừng đậm, điểm nhấn cam `#FF5A1F`, font Be Vietnam Pro |

## Nguyên tắc trong app

Đúc kết từ cách các app được đánh giá cao tổ chức màn hình (Cal AI, Foodnoms):

- Trang chủ chỉ trả lời "hôm nay thế nào": calo còn lại, macro, nước, bữa đã ăn. Trợ lý AI chuyển thành icon ở đầu trang.
- Một con số lớn nhất trên màn; mỗi thẻ chỉ một việc.
- Số liệu kể bằng hình: tô đồ ăn đầy dần theo calo và tràn khi vượt mục tiêu (`BowlView`), ống macro tràn khỏi miệng ống (`MacroTubeView`), ly nước đầy dần và lấp lánh khi vượt, không báo đỏ (`WaterGlassView`). Luôn có số và chữ đi kèm, không chỉ dựa vào hình hay màu.
- Protein vượt mục tiêu không tô cảnh báo; carb và fat vượt có chữ màu cam đỏ.
- Trạng thái trống là lời mời làm bước tiếp theo, không phải khoảng trắng: trang chủ hỏi theo giờ ("Trưa nay bạn ăn gì?") kèm nút mở camera; mỗi tab có hình riêng (`spot_*`), không lặp lại tô phở.
- Dòng bữa ăn không có ảnh hiện ô giờ ăn thay cho icon lặp lại.
- Đầu trang chủ: chuỗi ngày thay cho lời chào (lửa sáng khi hôm nay đã ghi, 7 chấm cho 7 ngày gần nhất, bấm mở Thành tích), bên dưới là thông báo đổi mỗi lần mở app, dựng từ số liệu thật (`HomeNotice`); thông báo chưa đọc và nhắc giữ chuỗi sau 18 giờ được ưu tiên.
- Chi tiết nhỏ: số chạy tới giá trị mới, thanh tiến độ có chuyển động, thẻ lún nhẹ khi chạm, rung nhẹ khi thêm nước và khi đổi ngày.
- Mục đang chọn (chip, ô khoảng ngày, tab) luôn nền đậm, nổi hơn mục chưa chọn.

Khi thêm màn mới: dùng `Widget.NutriSnap.Card`, `Widget.NutriSnap.TextInput`, `?attr/textAppearance*`; không đặt `textStyle="bold"` cùng kiểu chữ đã gắn sẵn độ đậm (sẽ thành chữ đậm giả).

## Thay đổi hành vi hiển thị

- Điều hướng: 4 tab, nút chụp tròn ở giữa chỉ còn icon, vẫn có `contentDescription`.
- Trang chủ: macro hiện `50 / 100 g`, tên macro nằm trên thẻ (chuỗi `macro_value`, `macro_value_eaten`); thêm thanh tiến độ nước; ẩn nhận xét khi chưa có bữa nào.
- Nhật ký: dải tuần `WeekStripView` thay nút lùi / tiến ngày (chạm chọn ngày, vuốt đổi tuần, nút lịch để nhảy xa); nút thêm bữa nhập tay lên đầu trang; ẩn dòng tổng khi ngày trống.
- Hồ sơ: các nút thành danh sách trong thẻ; màn chi tiết có chữ cái đầu tên và ô chiều cao, cân nặng, BMI.
- Trợ lý AI: tab dạng viên tròn; đầu trang có trạng thái (đã nắm nhật ký hôm nay / đang đọc); lời chào và câu hỏi gợi ý khi chưa có tin; tin vừa gửi hiện ngay kèm ba chấm chờ; câu trả lời trong thẻ trắng có ảnh đại diện, sao chép và báo cáo; tin cuối có thẻ tiến độ hôm nay (số thật từ `/stats/daily`) và nút ghi bữa; nút máy ảnh trong ô soạn mở màn ghi bữa. Backend chat chỉ trả văn bản, nên chưa có thẻ từng món kèm calo; `**đậm**` và gạch đầu dòng hiển thị đúng (`ChatText`, vẫn là văn bản thuần); Tải lại và Xóa lịch sử chuyển vào menu; số lượt chỉ hiện khi còn từ 5 lượt trở xuống hoặc có lỗi.
- Thống kê: khoảng ngày chưa có dữ liệu chỉ hiện lời mời, ẩn cả biểu đồ nước và cân nặng (vẫn xem được từ tab Hồ sơ).
- Thành tích: huy hiệu có màu khi đạt, xám kèm thanh tiến độ khi chưa đạt.
- Cài đặt: nhắc nhở và quyền riêng tư vào thẻ, xóa tài khoản thành dòng chữ đỏ.
- Biểu đồ: cột mảnh hơn, vòng macro bỏ số trên lát (số % ở dòng chữ dưới biểu đồ), đường cân nặng có vùng tô, nước có màu riêng.
- Sửa lỗi cũ: chữ thanh trạng thái trắng trên nền sáng; `android:padding` đè mất khoảng trống cuối danh sách.

## Hiệu năng

Từ mở app đến màn đăng nhập trên emulator đang tải cao (bản debug): bản mới 16–18 giây, bản trước khi đổi giao diện 18–21 giây; sau khi biên dịch trước còn khoảng 7 giây ở cả hai. Thiết kế mới không làm chậm hơn. Minh hoạ màn đăng nhập được vẽ sẵn thành bitmap một lần.

## Giấy phép

Be Vietnam Pro và Fraunces (SIL OFL 1.1), Phosphor Icons (MIT): `docs/licenses/`.
