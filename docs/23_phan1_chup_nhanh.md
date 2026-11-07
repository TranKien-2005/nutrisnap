# Phần 1 — Khung app mới và chụp nhanh

Ngày 07/11/2026. Phần đầu tiên trong kế hoạch 5 phần chống nhàm chán. Sơ đồ: [use case](images/usecase_p1_chup_nhanh.png), [hoạt động](images/act_p1_chup_nhanh.png).

## 1. Vấn đề

Sinh viên dùng app 2 ngày thì không muốn chụp nữa. Chụp một bữa tốn khoảng 7 chạm: nút chụp → "Chụp" → app camera ngoài → chụp → ✓ → quay lại, chờ → sửa gam → "Lưu". Phần thưởng sau ngần ấy bước chỉ là một Toast.

## 2. Mục tiêu và tiêu chí đạt

- Mở app → bấm chụp → "Lưu bữa": 2 chạm khi mọi món đều có số liệu.
- Không lưu số tự đoán: món chưa có số liệu dinh dưỡng thì không cho lưu nhanh, phải qua màn chỉnh sửa (U07) như cũ.
- Lưu xong có phản hồi nhìn thấy được (ảnh rơi xuống mâm, tô calo dâng) và Hoàn tác trong 5 giây.
- Chỉ sửa Android. Backend giữ nguyên `/ai/recognize`, `POST /meals`, `DELETE /meals/{id}`.

## 3. Bố cục

Đã cân nhắc 3 kiểu: vuốt 4 hướng quanh camera (Snapchat, bỏ vì thao tác bị ẩn khó phát hiện), dòng thời gian ảnh + nút nổi (Ate, gần giống bản cũ), và kiểu kết hợp. Chọn kiểu kết hợp:

- **Thanh tab dưới có chữ: Hôm nay | Nhật ký | Tôi.** Bỏ nút chụp nổi giữa thanh. Thống kê chuyển vào tab Tôi (mở màn Thống kê riêng). Ô Bản đồ thêm ở Phần 4.
- **Tab Hôm nay:** đầu trang (chuỗi, trợ lý, hỗ trợ) → **khung chụp** → mâm hôm nay (tô calo, macro, nước, các bữa đã ghi) như cũ.
- **Khung chụp:** camera trực tiếp (CameraX) với 4 góc khung ngắm, nút chụp tròn ở giữa, chọn ảnh thư viện bên trái, nhập tay bên phải, chip loại bữa tự chọn theo giờ ở trên.
  - Chưa cấp quyền camera: hiện cảnh bàn ăn minh hoạ (`MealSceneView`) + nút "Bật camera". Từ chối hẳn: nút mở Cài đặt; thư viện ảnh và nhập tay vẫn dùng được.
  - Chưa đồng ý AI: nút chụp đổi thành "Bật nhận diện AI" mở màn đồng ý hiện có.
  - Camera chỉ chạy khi tab Hôm nay đang hiện và app ở tiền cảnh; chuyển tab, mở màn khác hay khi thẻ kết quả đang hiện thì tắt.

## 4. Luồng chụp

1. Bấm chụp → CameraX ghi ảnh vào `cache/captures` → ảnh đứng yên trong khung, hiệu ứng vạch quét chạy, nút Hủy.
2. Tự gửi `/ai/recognize` (đã có trong `CaptureViewModel`), không có nút "Nhận diện".
3. Thẻ kết quả trượt lên trên ảnh: từng món (tên, gam, calo hoặc "chưa có số liệu"), nhãn "AI chưa chắc" cho món độ tin cậy thấp, tổng calo.
   - Mọi món có số liệu → nút chính **Lưu bữa**, nút phụ **Sửa**.
   - Có món thiếu số liệu → nút chính **Hoàn tất** mở màn chỉnh sửa (U07).
   - **Chụp lại** bỏ kết quả, bật lại camera.
4. Lưu bữa → `POST /meals` với đúng dữ liệu mà màn U07 sẽ gửi (giờ ăn = lúc bấm, loại bữa đang chọn, `image_path`, `ai_request_id`) → ảnh thu nhỏ rơi xuống, trang chủ tải lại (tô dâng) → Snackbar "Đã lưu … · Hoàn tác" 5 giây → Hoàn tác gọi `DELETE /meals/{id}`.
5. Lỗi: mất mạng / quá thời gian → giữ ảnh, "Thử lại" + "Nhập tay"; hết lượt quét / ảnh hỏng → không có Thử lại; không phải đồ ăn → báo rồi bật lại camera.

Kết quả nhận diện đang chờ được giữ trong `SavedStateHandle`, nên xoay màn hình hay app bị tắt ngầm không mất.

## 5. Thành phần

| Thành phần | Việc |
|---|---|
| `ui/main/SnapPanelFragment` (mới) | Khung chụp lồng trong `HomeFragment`: CameraX, quyền, thẻ kết quả, lưu nhanh, hoàn tác |
| `viewmodel/CaptureViewModel` | Thêm nhận ảnh từ CameraX, giữ kết quả chờ, lưu nhanh, hoàn tác |
| `utils/QuickSaveRule` (mới) | Hàm thuần: được lưu nhanh không, dựng `MealCreate` từ kết quả nhận diện |
| `ui/stats/StatsActivity` (mới) | Chứa `StatsFragment` cũ, mở từ tab Tôi |
| `MainShellActivity`, `menu_bottom_nav`, `activity_main_shell` | 3 tab, bỏ nút chụp nổi |
| `HomeFragment`, `fragment_home` | Gắn khung chụp, các lối vào `CaptureActivity` cũ đổi thành cuộn lên khung chụp |
| `CaptureActivity` | Giữ lại cho nút camera trong chat |

Thư viện mới: CameraX 1.5.0 (`camera-camera2`, `camera-lifecycle`, `camera-view`). Quyền mới: `CAMERA` (xin khi bấm "Bật camera", không xin lúc mở app).

## 6. Kiểm thử

- JUnit `QuickSaveRuleTest`: được/không được lưu nhanh, dựng request đúng món, đúng gam, đúng `ai_request_id`.
- Chạy lại toàn bộ `testDebugUnitTest`, `assembleDebug`, `lintDebug`.
- Trên máy ảo với backend thật (tài khoản tạm): chụp → lưu → hoàn tác; món thiếu số liệu → màn chỉnh sửa; từ chối quyền camera; chuyển tab tắt camera; xoay màn hình khi thẻ kết quả đang hiện.

### Kết quả (07/11/2026)

- `QuickSaveRuleTest`, toàn bộ `testDebugUnitTest`, `assembleDebug`, `lintDebug` (0 lỗi; sửa kèm 2 lỗi NewApi có từ trước ở `IdleLoop`, `StreakFlameView`): đạt.
- Máy ảo + Render production, tài khoản tạm (`backend/scripts/check_p1_render.py`, ảnh trong `docs/images/p1/`): mở app vào tab Hôm nay có khung chụp và 3 tab; xin quyền camera; camera chạy trong khung; sang tab Nhật ký camera đóng; bấm chụp → ảnh gửi `/ai/recognize` trả 200 sau 6,4 s, tự quay lại camera khi không phải đồ ăn.
- Lỗi tìm thấy và đã sửa: vừa quay lại tab, bấm chụp khi camera chưa gắn xong thì không có gì xảy ra → nút chụp mờ, không bấm được cho tới khi camera sẵn sàng.
- Camera máy ảo chỉ quay cảnh phòng giả, nên chụp món thật do sinh viên thử trên điện thoại thật.
- Ghi chú công cụ: uiautomator không đọc được giao diện khi vạch quét đang chạy (hoạt ảnh lặp), script đọc logcat thay thế.

## 7. Kế hoạch

1. Thêm CameraX, quyền camera; `QuickSaveRule` + test.
2. Mở rộng `CaptureViewModel`.
3. `SnapPanelFragment` + layout + chuỗi vi/en.
4. Gắn vào `HomeFragment`; 3 tab; `StatsActivity`; mục Thống kê trong tab Tôi.
5. Build, test, lint; cài vào app chính và thử trên máy ảo.
