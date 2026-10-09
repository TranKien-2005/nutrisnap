# 13. Giai đoạn 7B: Thống kê, biểu đồ, nước uống, cân nặng (Android)

Bàn giao theo mục 12 (GĐ7, phần app): U12 (thống kê theo khoảng ngày), U13 (nước uống), U14 (cân nặng).
Backend: GĐ7A (`docs/12_giai_doan_7a.md`). Lần này backend chỉ sửa câu chữ (13.8), không đổi API.

## 13.1. Chọn thư viện biểu đồ

| Phương án | Nhận xét |
|---|---|
| **MPAndroidChart v3.1.0** (PhilJay, Apache-2.0) | **Chọn.** View truyền thống (hợp Java + XML), đủ cột / đường / tròn / kết hợp, đường mốc (LimitLine), tài liệu và ví dụ rất nhiều. Bản 3.1.0 (2019) đã dùng ổn định nhiều năm |
| MPAndroidChart v3.2.0 / v4.0.x | Phát hành 26–28/09/2026, **quá mới** (chưa đủ 2 tuần, chưa có phản hồi lỗi). v4 viết lại bằng Kotlin, đổi API |
| Vico, AAChartCore… | Vico thiên về Jetpack Compose; AAChartCore chạy WebView (nặng, khó tiếp cận) |
| Tự vẽ bằng Canvas | Tốn công, khó làm chú thích / chạm / tiếp cận, không đáng cho đồ án |

Tình trạng bảo trì: repo nhiều năm ít cập nhật (tới cuối 09/2026 mới có bản mới), nhưng 3.1.0 không phụ thuộc thư
viện ngoài, chỉ là View, nên rủi ro thấp. Toàn bộ code dùng thư viện gom trong **một file** `ui/stats/Charts.java`;
phần biến đổi dữ liệu (`utils/ChartData.java`) **không** phụ thuộc thư viện, nên đổi thư viện sau này chỉ sửa 1 file.

Thư viện nằm trên JitPack. `settings.gradle.kts` giới hạn JitPack **chỉ** cho group `com.github.PhilJay`
(`content { includeGroup(...) }`), để không tải nhầm thư viện khác từ JitPack (giảm rủi ro chuỗi cung ứng).

## 13.2. Các file (theo thứ tự nên đọc)

| File | Vai trò |
|---|---|
| `settings.gradle.kts`, `gradle/libs.versions.toml`, `app/build.gradle.kts` | JitPack (giới hạn group), MPAndroidChart v3.1.0 |
| `data/model/StatsModels.java` | Kiểu dữ liệu `/stats/range`, `/stats/summary`, `/water`, `/weight`, gợi ý mục tiêu |
| `data/remote/ApiService.java`, `data/repository/StatsRepository.java` | 12 API mới |
| `data/BodyChanges.java` | "Phiên bản" dữ liệu nước / cân nặng (giống `MealChanges`) để màn hình khác tự tải lại |
| `utils/ChartData.java` | **Thuần Java**: dữ liệu backend → điểm biểu đồ, ngày không ghi, đường mục tiêu theo ngày, nhãn ngày, định dạng số kiểu Việt Nam |
| `utils/WaterTally.java` | Tổng nước cập nhật lạc quan: số server + các thao tác đang chờ (13.5) |
| `viewmodel/StatsViewModel.java` | Khoảng 7 / 30 / tùy chọn (SavedStateHandle), tải song song range + summary + cân nặng |
| `viewmodel/WaterViewModel.java`, `WeightViewModel.java` | Màn nước, màn cân nặng |
| `viewmodel/HomeViewModel.java` | Thêm thẻ nước +200 / +500 ml, Hoàn tác |
| `ui/stats/Charts.java` | Cấu hình MPAndroidChart (màu, chú thích chữ, trục, mốc) |
| `ui/stats/StatsFragment.java` | Tab Thống kê (thay `StatsPlaceholderFragment`, đã xóa) |
| `ui/stats/WaterActivity.java`, `WeightActivity.java` | Nước uống, cân nặng |
| `ui/main/HomeFragment.java`, `ui/profile/MeFragment.java` | Thẻ nước ở trang chủ; nút Cân nặng / Nước uống ở Hồ sơ |
| `res/layout/`: `fragment_stats`, `item_stat_tile`, `activity_water`, `activity_weight`, `item_log_row`, `dialog_number_input`, `fragment_home`, `fragment_me` | Giao diện |
| `res/values*/colors.xml`, `dimens.xml`, `strings.xml`, `drawable/ic_edit.xml` | Màu biểu đồ (sáng / tối), chuỗi |
| `test/.../ChartDataTest.java`, `test/.../viewmodel/StatsWaterViewModelTest.java` | 15 unit test mới |

## 13.3. Biểu đồ được dựng thế nào

`ChartData` nhận đúng mảng `days[]` của `/stats/range` (một phần tử / ngày, kể cả ngày không ghi) và trả về:

- **Cột calo**: chỉ những ngày `logged = true`, trục X là **chỉ số ngày** trong khoảng (0, 1, 2…), không phải thứ tự
  cột. Nhờ vậy ngày không ghi để **trống đúng chỗ**, không làm các cột dồn lại.
- **Màu cột theo `status` của backend** (Đạt ±10% / Vượt / Thấp hơn); app không tự so sánh với mục tiêu.
- **Đường mục tiêu theo từng ngày**: mỗi ngày là một đoạn ngang x ± 0,45 ở mức `goal.kcal` **của ngày đó**, nên khi
  đổi mục tiêu giữa khoảng thì đường "bậc thang" (ví dụ 2.000 → 1.700 ngày 17/09). Ngày chưa có mục tiêu: ngắt đường.
- **Nhãn ngày**: ≤ 10 ngày dùng "T6 09" (thứ + ngày), dài hơn dùng "09/10"; trục tự giãn nhãn.
- **Nước**: cột ml + đường mục tiêu nước theo ngày; ngày 0 ml không vẽ cột.
- **Cân nặng**: điểm đặt theo **ngày thật** (lần cân cách 10 ngày thì cách 10 ô), mốc cân nặng mục tiêu là đường
  nét đứt kèm chữ, trục Y tự co giãn ±1 kg quanh dữ liệu.
- **Macro**: biểu đồ tròn dùng **nguyên % của backend** (`macro_energy_pct`, cộng đúng 100), không tính lại.

Số liệu hiển thị (trung bình, số ngày đạt, mục tiêu trung bình, top món) **đều lấy từ backend**; app chỉ vẽ.

## 13.4. Ngày không ghi khác ngày 0 kcal

| | Ngày không ghi bữa nào | Ngày có ghi nhưng 0 kcal (chỉ nước lọc) |
|---|---|---|
| Backend | `logged = false`, `status = not_logged` | `logged = true`, `kcal = 0` |
| Biểu đồ | **Không vẽ cột** (khoảng trống) | Cột cao 0 ở đúng vị trí |
| Trung bình | **Không tính** | Có tính |
| Chữ dưới biểu đồ | "Không ghi (không vẽ cột, không tính vào trung bình): 12/09, 19/09…" | "Có ghi nhưng 0 kcal: 31/08" |

Không chỉ dựa vào màu: chú thích có chữ (Đạt / Vượt / Thấp hơn / Mục tiêu), dòng đếm "Đạt: 5 ngày · Vượt: 0 ·
Thấp hơn: 1", và biểu đồ có `contentDescription` tóm tắt để TalkBack đọc.

## 13.5. Nước uống: cập nhật lạc quan

Bấm +200 ml: tổng tăng **ngay** (không chờ mạng), rồi gửi `POST /water`.

- `WaterTally` giữ `serverTotal` + danh sách thao tác **đang chờ** (`pending`). Tổng hiển thị = server + chờ.
- Thành công: bỏ khỏi `pending`, lấy tổng mới backend trả về. Lỗi / mất mạng: bỏ khỏi `pending` → tổng **về đúng
  số trước khi bấm**, hiện thông báo lỗi.
- Chạm đúp cùng lượng trong 0,8 giây bị bỏ qua (tránh ghi 2 lần do chạm nhầm); lượng khác vẫn được.
- Tải lại từ backend khi còn thao tác chờ: chỉ thay `serverTotal`, phần chờ vẫn cộng, không nhảy số.
- **Hoàn tác**: Snackbar 5 giây "Đã thêm 200 ml · Hoàn tác" xóa **đúng lần ghi vừa thêm** (id backend trả về).
  Thời gian mặc định của Snackbar (≈ 2,75 giây) quá ngắn để kịp bấm nên đặt 5 giây.
- Xóa một lần uống trong lịch sử: có hộp xác nhận "Xóa 200 ml lúc 23:50?".
- Mục tiêu nước: gợi ý 35 ml × kg (backend), người dùng tự đặt 500–6.000 ml. Mục tiêu có lịch sử: đặt mới chỉ áp
  dụng từ hôm nay, ngày cũ vẫn so với mục tiêu cũ (biểu đồ 7 ngày thấy đường mục tiêu đổi bậc).
- Xem ngày cũ thì ẩn nút thêm (chỉ ghi cho hôm nay), vẫn xóa được lần ghi nhầm.

## 13.6. Cân nặng: hỏi lại, không tự đổi mục tiêu

- Lưu cân nặng chênh bất thường (≥ 2 kg trong ≤ 2 ngày, hoặc ≥ 5% trong ≤ 30 ngày): backend trả **409**, app hỏi
  **"Có nhập nhầm không?"** với lý do cụ thể. "Nhập lại" giữ nguyên ô nhập; "Số này đúng" gửi lại kèm
  `confirm_unusual = true`. Không chặn cứng, vì giảm / tăng nhanh có thể là thật (ốm, phù).
- Lưu xong, nếu backend gợi ý tính lại mục tiêu (lệch ≥ 50 kcal), app hiện **số hiện tại và số theo công thức**,
  hai nút "Để sau" / "Cập nhật mục tiêu". Mục tiêu **chỉ đổi khi người dùng bấm Cập nhật** (`POST /me/goal/recalculate`).
  Đã kiểm tra: bấm "Để sau" → bảng `goals` không có dòng mới, vẫn 1.700 kcal.
- Giọng văn trung tính: chỉ số liệu ("Đã lưu 55,9 kg · thay đổi −0,3 kg so với lần trước"), không khen / chê,
  không "còn X kg nữa là đạt". Mốc cân nặng mục tiêu chỉ là đường tham chiếu trên biểu đồ.
- Lịch sử: sửa (hộp nhập, số cũ được chọn sẵn), xóa (hộp xác nhận). Cân nặng hồ sơ luôn theo lần ghi mới nhất (backend).

## 13.7. Làm mới dữ liệu, giữ trạng thái

- `StatsViewModel` ghép khóa = khoảng ngày + phiên bản `MealChanges` + phiên bản `BodyChanges`. Quay lại tab
  Thống kê mà không có gì thay đổi → **không gọi mạng**; ghi bữa / nước / cân nặng ở màn khác → tự tải lại.
- 3 yêu cầu (`/stats/range`, `/stats/summary`, `/weight`) chạy **song song**; cân nặng lỗi thì vẫn hiện phần còn lại.
- Đang tải giữ số cũ (`Resource.loading(old)`), lỗi giữ số cũ + Snackbar; chưa có dữ liệu thì thẻ lỗi + Thử lại;
  khoảng ngày không có bữa nào → trạng thái trống có hướng dẫn.
- Khoảng ngày (7 / 30 / tùy chọn), ngày đang xem ở màn nước, số ngày ở màn cân nặng: lưu trong `SavedStateHandle`
  / `onSaveInstanceState` → xoay màn hình, app bị hệ thống thu hồi vẫn giữ.
- Khoảng tùy chọn bị kẹp: không quá hôm nay, tối đa 365 ngày (khớp giới hạn backend).
- Ngày giờ dùng `java.time` (desugaring), "hôm nay" theo giờ Việt Nam: qua 00:00 thì 7 ngày tự trượt sang khoảng mới.

## 13.8. Sửa nhỏ trong lần này

- **Số kiểu Việt Nam ở mọi nơi**: trục biểu đồ, % macro, cân nặng ("2.500", "56,7", "21,5%", "−0,6 kg") thay vì lẫn
  kiểu Mỹ ("2,500", "56.7"). Trước đó chuỗi `%.1f` theo ngôn ngữ máy nên trên máy tiếng Anh ra dấu chấm.
- **Backend** (`body_service.py`): câu lý do cũng theo kiểu Việt Nam, khoảng dưới 1 ngày tính bằng giờ:
  "Chênh 5,9 kg so với lần ghi cách khoảng 17 giờ" (trước: "cách 0.7 ngày"). Có unit test.
- Hộp gợi ý mục tiêu bỏ câu lý do lặp lại hai con số đã hiện ở trên.
- Hộp nhập số chọn sẵn số cũ: gõ số mới là thay luôn (trước đó con trỏ ở đầu → "252000").

## 13.9. Cách chạy và kiểm tra

**Unit test:**
```powershell
.\gradlew.bat testDebugUnitTest        # 72 test (15 mới cho GĐ7B)
cd backend; .venv\Scripts\python -m pytest -q     # 155 test
```

**Dữ liệu mẫu** (tài khoản test riêng, không dùng tài khoản thật):
```powershell
cd backend
.venv\Scripts\python scripts\seed_stats_demo.py --email demo@nutrisnap.test --create --days 45
```
Script in mật khẩu tạo ngẫu nhiên và danh sách ngày đặc biệt. Đăng nhập tài khoản này trên **emulator**
(không đăng nhập trên điện thoại cá nhân vì sẽ đăng xuất tài khoản thật).

**Thử trên app:**
1. Tab **Thống kê** → 7 ngày: đối chiếu 4 ô số, cột ngày không ghi để trống, đường mục tiêu, dòng "Không ghi…".
2. **30 ngày**: đường mục tiêu đổi bậc 2.000 → 1.700 ở ngày đổi mục tiêu; **Tùy chọn** → chọn khoảng → số liệu đổi theo.
3. Kéo xuống: macro (% cộng 100), món thường gặp, nước theo ngày, cân nặng với mốc mục tiêu.
4. Trang chủ → thẻ nước **+500 ml** → số tăng ngay; **+200 ml** → bấm **Hoàn tác** trong 5 giây → về số cũ.
5. Hồ sơ → **Nước uống** → xóa một lần uống → tổng giảm; **Đặt mục tiêu nước** → hôm nay đổi, hôm qua giữ mục tiêu cũ.
6. Hồ sơ → **Cân nặng** → nhập lệch xa lần trước (ví dụ 50) → hộp "Có nhập nhầm không?" → **Số này đúng** →
   hộp gợi ý mục tiêu → **Để sau** → Hồ sơ vẫn mục tiêu cũ. Xóa lần ghi vừa rồi.
7. Tắt mạng → bấm +200 ml → số tăng rồi **về lại** và có thông báo lỗi.

**Dọn:** `seed_stats_demo.py --email demo@nutrisnap.test --clean`, rồi xóa tài khoản trong Supabase → Authentication.

## 13.10. Kết quả kiểm thử trên emulator (Pixel 8, backend Render, 09–10/10/2026)

Tài khoản `gd7b-demo@nutrisnap.test`, 45 ngày mẫu (26/08–09/10). Đã xóa tài khoản sau khi thử.

| # | Kịch bản | Kết quả |
|---|---|---|
| 1 | Thống kê 7 ngày (03–09/10) | 1.683 kcal TB / ngày có ghi; 6/7 ngày ghi; 5/6 đạt; mục tiêu TB 1.700; 03/10 không có cột, ghi rõ "Không ghi … 03/10"; nhãn "T7 03 … T6 09" |
| 2 | Macro, món thường gặp | 21,5% / 44,6% / 33,9% (cộng 100); Cơm trắng 6 lần (6 ngày)… |
| 3 | 30 ngày (11/09–10/10) | 25/30 ngày ghi, 12/25 đạt; đường mục tiêu 2.000 → 1.700 từ 17/09; 5 ngày không ghi liệt kê đủ |
| 4 | Tùy chọn 20/09–05/10 | 14/16 ngày ghi; không ghi 26/09, 03/10; lịch không cho chọn ngày tương lai |
| 5 | Nước ở trang chủ | +500 → 2.200 hiện ngay, backend xác nhận; +200 → Hoàn tác → backend 2.400 |
| 6 | Màn nước | Xóa 200 ml lúc 23:50 → 2.200; đặt mục tiêu 2.500 → hôm nay 0 / 2.500, hôm qua giữ 2.000, biểu đồ đổi bậc |
| 7 | Qua 00:00 khi đang mở | Màn nước đổi thành "Hôm qua", ẩn nút thêm (không ghi nhầm ngày); Thống kê trượt sang 04–10/10 |
| 8 | Cân nặng 50 kg (lần trước 55,9) | 409 → "Có nhập nhầm không?" → Số này đúng → gợi ý 1.700 → 1.387 kcal → Để sau → `goals` vẫn 1.700 |
| 9 | Xóa lần cân 50 kg | Biểu đồ và cân nặng hồ sơ về 55,9 kg |

## 13.11. Checklist nghiệm thu Giai đoạn 7

- [x] Biểu đồ 7 ngày khớp dữ liệu mẫu (số trung bình, ngày đạt, ngày không ghi)
- [x] Ngày không ghi không vẽ cột và không tính vào trung bình; ngày 0 kcal vẫn có cột 0
- [x] Đường mục tiêu dùng mục tiêu **của từng ngày** (đổi mục tiêu giữa khoảng hiện đúng)
- [x] Không chỉ dựa vào màu: chú thích chữ, dòng đếm, contentDescription
- [x] Nước uống cộng / hoàn tác / xóa đúng và khớp backend; mất mạng thì tự trả về số cũ
- [x] Ghi cân nặng **không** tự đổi mục tiêu calo; chênh bất thường hỏi lại
- [x] Đang tải / trống / lỗi đều có giao diện; giữ trạng thái khi xoay màn hình
- [x] Không gọi mạng thừa khi quay lại tab (có unit test)
- [x] Unit test: biến đổi dữ liệu biểu đồ, nhãn ngày, cập nhật lạc quan, ViewModel
- [ ] Thử lại trên điện thoại thật

## 13.12. Giới hạn, việc để sau

- Biểu đồ chưa cho chạm vào cột để xem chi tiết ngày (P2); đã có giá trị trên cột khi ≤ 10 ngày.
- Lịch chọn khoảng ngày (MaterialDatePicker) theo ngôn ngữ máy; máy tiếng Việt sẽ hiện tiếng Việt.
- Báo cáo tuần bằng chữ (`weekly_text` ở backend) để dành cho GĐ8.
- Màn nước đang mở qua nửa đêm không tự nhảy sang hôm nay (người dùng bấm › hoặc mở lại); an toàn vì nút thêm bị ẩn.

## 13.13. Điểm quan trọng khi bảo vệ

1. **Chọn thư viện có lý do:** MPAndroidChart 3.1.0 ổn định, bản mới quá mới; gói gọn trong 1 file; JitPack giới hạn group.
2. **Dữ liệu ↔ hình tách riêng:** `ChartData` thuần Java nên unit test được (ngày không ghi, đường mục tiêu, nhãn).
3. **Không ghi ≠ 0 kcal:** giải thích bảng 13.4 và vì sao trung bình chỉ tính ngày có ghi.
4. **Cập nhật lạc quan có hoàn nguyên:** `WaterTally` (server + chờ), chống chạm đúp, Hoàn tác đúng lần ghi.
5. **Tôn trọng người dùng:** cân lệch thì hỏi chứ không chặn; mục tiêu chỉ đổi khi người dùng bấm; giọng trung tính.
6. **Một nguồn sự thật:** mọi con số tổng hợp lấy từ backend; app chỉ vẽ và định dạng.
