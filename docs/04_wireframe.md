# 4. Wireframe các màn hình chính

Wireframe được làm trực tiếp bằng **layout XML Android** (Material Components 3). Lý do:
- Xem ngay trong tab **Design / Split** của Android Studio, đổi giao diện sáng / tối, đổi kích thước máy.
- Từ GĐ4 trở đi chỉ cần viết Activity / Fragment / ViewModel và gắn dữ liệu, không phải vẽ lại.
- Dữ liệu mẫu dùng thuộc tính `tools:text`, `tools:listitem`: chỉ hiện trong Preview, không có trong APK.

Sơ đồ điều hướng: `diagrams/dieu_huong_man_hinh.puml`.

## 4.1. Danh sách màn hình

| # | Màn hình | File layout | Use case | Thành phần chính |
|---|---|---|---|---|
| 1 | Đăng nhập | `activity_login.xml` | U02 | Email, mật khẩu (ẩn / hiện), quên mật khẩu, vùng lỗi, tiến trình |
| 2 | Đăng ký | `activity_register.xml` | U01 | Email, mật khẩu + gợi ý quy tắc, xác nhận, ô đồng ý điều khoản (nêu rõ ảnh gửi tới AI) |
| 3 | Thiết lập hồ sơ | `activity_profile_setup.xml` | U03, U04 | Giới tính, ngày sinh, chiều cao, cân nặng, mức vận động, mục tiêu, tốc độ, chế độ ăn, dị ứng, cờ sức khỏe; thẻ kết quả BMI / BMR / TDEE / calo / macro + cảnh báo |
| 4 | Khung chính | `activity_main_shell.xml` + `menu/menu_bottom_nav.xml` | — | BottomNavigation 4 tab, nút "Chụp món" nổi |
| 5 | Trang chủ | `fragment_home.xml` | U11, U13, U17, U18 | Vòng calo còn lại, 3 thanh macro, nước +200 ml, nhận xét, danh sách bữa hôm nay |
| 6 | Chụp ảnh | `activity_capture.xml` | U06 | Xem trước ảnh, gợi ý cách chụp, chọn loại bữa, chụp / thư viện, lớp phủ "đang nhận diện" + Hủy, lối thoát nhập tay |
| 7 | Kết quả nhận diện | `activity_recognize_result.xml` + `item_recognized_food.xml` | U06, U07, U20 | Ảnh, lưu ý "ước lượng", tổng calo, mỗi món: tên (bấm để đổi), độ tin cậy, thanh trượt + ô gram, xóa; thêm món; loại bữa, giờ ăn; "Kết quả sai?"; Chụp lại / Lưu |
| 8 | Nhật ký | `fragment_diary.xml` + `item_meal.xml` | U10, U08 | Chọn ngày (lùi / tiến / lịch), tổng ngày, danh sách bữa, nhập thủ công |
| 9 | Thống kê | `fragment_stats.xml` | U12, U14 | 7 / 30 ngày, trung bình, số ngày đạt mục tiêu, 3 vùng biểu đồ (cột, tròn, đường), cập nhật cân nặng, món thường gặp |
| 10 | Chatbot | `fragment_chat.xml` + `item_chat_user.xml`, `item_chat_bot.xml` | U15 | Phụ đề lưu ý an toàn, danh sách tin nhắn, "đang trả lời", câu hỏi gợi ý, ô nhập giới hạn 500 ký tự |
| 11 | Hồ sơ | `activity_profile.xml` | U05, U21 | Ảnh đại diện, chỉ số và mục tiêu hiện tại, sửa hồ sơ, đổi mật khẩu, cài đặt, công tắc chia sẻ ảnh (mặc định tắt), đăng xuất, tuyên bố miễn trừ |

## 4.2. Quy ước giao diện

| Hạng mục | Quy ước |
|---|---|
| Màu chủ đạo | Xanh lá `brand_primary` (#2E7D32, tối: #81C784) |
| Màu macro | Protein xanh dương, Carb vàng, Fat đỏ; dùng thống nhất ở trang chủ, kết quả, thống kê |
| Cảnh báo | Nền vàng nhạt `status_warning_bg` cho món độ tin cậy thấp, lưu ý, nhận xét; đỏ `status_over` khi vượt calo |
| Khoảng cách | Lưới 8dp (`dimens.xml`); lề màn hình 16dp |
| Chế độ tối | Theme `Material3.DayNight`; màu tối riêng trong `values-night/colors.xml` |
| Chuỗi | Toàn bộ chữ cố định nằm trong `strings.xml` (dễ thêm tiếng Anh ở GĐ10) |
| Trạng thái | Mỗi màn có trạng thái: đang tải (progress), rỗng (`tvEmpty…`), lỗi (`tvError` / Snackbar) |

## 4.3. Cách xem wireframe

1. Mở project bằng Android Studio, chờ Gradle sync.
2. Mở một file trong `app/src/main/res/layout/`, chọn chế độ **Split** hoặc **Design** ở góc trên bên phải.
3. Đổi thiết bị (Pixel, máy nhỏ), bấm biểu tượng mặt trăng để xem chế độ tối.
4. Chụp màn hình Preview để dán vào báo cáo / gửi giảng viên duyệt.

## 4.4. Các màn hình để sau (không cần duyệt ở GĐ1)

Tìm món thủ công (U08) dùng `SearchView` + danh sách; cài đặt (U21); quên mật khẩu (hộp thoại); hộp thoại sửa / xóa / sao chép bữa; web admin (GĐ9, dùng mẫu dashboard có sẵn).
