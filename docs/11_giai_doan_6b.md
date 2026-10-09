# 11. Giai đoạn 6B: Trang chủ, nhật ký, nhập tay, món tự tạo (Android)

Bàn giao theo mục 12 (GĐ6, phần app): U08 (tìm món, chọn khẩu phần, nhập tay), U09 (món của tôi, đề xuất),
U10 (nhật ký: xem, sửa, xóa, sao chép), U11 (trang chủ). Backend: GĐ6A (`docs/10_giai_doan_6a.md`).

## 11.1. Bổ sung hợp đồng API

Món trong `GET /meals` (và `GET /meals/{id}`) thiếu số liệu / 100 g **hiện tại** của món gốc, nên màn sửa bữa không
xem trước được khi người dùng đổi số gam. Đã thêm `kcal_100g`, `protein_100g`, `carb_100g`, `fat_100g` vào
`items[]` (backend commit `b5f8d7f`, đã deploy, có test tích hợp). Số đã ghi (`kcal`, `protein`…) vẫn là số
hiển thị chừng nào món chưa bị đổi (xem 11.4).

## 11.2. Các file (theo thứ tự nên đọc)

| File | Vai trò |
|---|---|
| `gradle/libs.versions.toml`, `app/build.gradle.kts` | Core library desugaring (java.time trên minSdk 24), SwipeRefreshLayout, core-testing (test LiveData) |
| `data/model/MealModels.java`, `MealItemDraft.java` | Kiểu dữ liệu mới; món của bữa đã lưu (giữ số đã ghi) |
| `data/remote/ApiService.java`, `ApiError.java` | 12 API mới; đọc `details` của lỗi 409 (món trùng tên) |
| `data/repository/MealRepository.java`, `FoodRepository.java` | Gọi API nhật ký / thống kê / món tự tạo |
| `data/MealChanges.java` | "Phiên bản" dữ liệu bữa ăn để các màn hình tự tải lại (11.5) |
| `utils/DateUtils.java` | Ngày giờ theo giờ Việt Nam bằng java.time (11.6) |
| `utils/PortionCalculator.java`, `HomeInsight.java`, `CustomFoodValidator.java` | Xem trước khẩu phần, câu nhận xét theo quy tắc, kiểm tra form món |
| `viewmodel/HomeViewModel.java`, `DiaryViewModel.java`, `MealActionsViewModel.java` | Trang chủ, nhật ký, xóa / sao chép bữa |
| `viewmodel/MyFoodsViewModel.java`, `CustomFoodViewModel.java` | Món của tôi, tạo / sửa món |
| `viewmodel/MealResultViewModel.java` | Thêm chế độ SỬA bữa (PUT), chọn ngày + giờ, khẩu phần, "Lưu thành món của tôi" |
| `ui/main/MainShellActivity.java` | 4 tab (Hôm nay, Nhật ký, Thống kê, Hồ sơ) + nút Chụp món; giữ trạng thái tab; xử lý Sửa / Sao chép / Xóa |
| `ui/main/HomeFragment.java`, `StatsPlaceholderFragment.java`, `ui/profile/MeFragment.java` | Trang chủ, chỗ giữ Thống kê (GĐ7), tab Hồ sơ |
| `ui/diary/DiaryFragment.java`, `MealAdapter.java`, `MealDetailSheet.java`, `MealActionHost.java` | Nhật ký, danh sách bữa (dùng chung), chi tiết bữa |
| `ui/meal/ServingPickerDialog.java` (+ sửa `FoodSearchDialog`, `ManualItemDialog`, `RecognizeResultActivity`) | Chọn khẩu phần × số lượng; lưu món nhập tay thành món của tôi; sửa bữa |
| `ui/food/MyFoodsActivity.java`, `CustomFoodActivity.java` | Món của tôi (trạng thái đề xuất), tạo / sửa món |
| `res/layout/*`: `fragment_home`, `fragment_diary`, `item_meal_header`, `sheet_meal_detail`, `dialog_serving_picker`, `fragment_me`, `fragment_placeholder`, `activity_my_foods`, `item_my_food`, `activity_custom_food`, `dialog_suggest_source` | Giao diện |
| `test/.../DateUtilsTest`, `PortionAndInsightTest`, `MealEditDraftTest`, `HomeDiaryViewModelTest` | 23 unit test mới |

## 11.3. Vì sao tổng lấy từ backend

- Trang chủ hiển thị **nguyên** `GET /stats/daily`; nhật ký hiển thị `totals` của `GET /meals?date=`. Hai số này
  backend tính từ **cùng một tập bữa** (GĐ6A), nên luôn bằng nhau. App **không tự cộng** ở bất kỳ đâu.
- Nếu app tự cộng: dễ lệch do làm tròn, do danh sách đang hiển thị là bản cũ, do bữa ăn được ghi từ thiết bị khác,
  hoặc do món chưa có dữ liệu. Một nguồn duy nhất thì không có hai con số để "khớp".
- Số tính trên app chỉ dùng để **xem trước** khi đang sửa (khẩu phần, số gam); lưu xong thì hiển thị lại số backend trả.

## 11.4. Sửa bữa đã lưu: giữ hay tính lại

Giống quy tắc backend: món cũ **chưa đổi món, số gam, số nhập tay** thì hiển thị đúng số đã ghi và chỉ gửi
`id + food_id + grams` (backend giữ nguyên); đổi rồi mới xem trước theo số liệu / 100 g hiện tại. Đổi số gam rồi
đổi lại như cũ thì lại về số đã ghi. Món gốc đã bị xóa mà người dùng đổi số gam thì buộc nhập tay (không bịa số).

## 11.5. Làm mới dữ liệu giữa các màn hình

| Cơ chế | Cách làm |
|---|---|
| `MealChanges` | Bộ đếm toàn app, tăng sau MỖI lần lưu / sửa / xóa / sao chép bữa thành công |
| `refreshIfStale()` | Trang chủ / nhật ký nhớ "phiên bản" và ngày đã tải; chỉ gọi mạng khi phiên bản đổi, sang ngày mới, hoặc ngày đang xem đổi |
| Khi nào kiểm tra | Màn hình hiện lại (`onResume`), chuyển lại tab (`onHiddenChanged`), `MealChanges` đổi (khi tab đang hiện) |
| Kéo để làm mới / Thử lại | Luôn tải lại |
| Giữ dữ liệu cũ | Đang tải lại hoặc lỗi khi đã có dữ liệu: vẫn hiện số cũ + vòng xoay / Snackbar, không làm trắng màn hình |
| Kết quả cũ về muộn | Mỗi lần tải có mã; người dùng đã chuyển ngày thì kết quả của ngày trước bị bỏ (test `diary_ignoresStaleResponseOfPreviousDay`) |

Kết quả: không bao giờ hiện dữ liệu cũ sau khi thêm / sửa / xóa, và chuyển tab qua lại không gọi mạng thừa
(test `home_refreshIfStale_noExtraCallUntilMealsChange`).

## 11.6. Múi giờ và ngày giờ

- **java.time** (`LocalDate`, `ZonedDateTime`) qua **core library desugaring** vì minSdk 24 < 26
  ([tài liệu Android](https://developer.android.com/studio/write/java8-support): `isCoreLibraryDesugaringEnabled = true`
  + `coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")`).
- Ngày luôn theo **Asia/Ho_Chi_Minh**, không theo múi giờ điện thoại. Gửi `?date=yyyy-MM-dd`; giờ ăn gửi
  `2026-10-10T00:01:00+07:00`; backend trả UTC (`…+00:00`) thì đổi về giờ VN trước khi lấy ngày / giờ.
- **MaterialDatePicker** trả mốc 00:00 **UTC** của ngày chọn: phải đổi bằng `ZoneOffset.UTC` (đổi bằng giờ VN sẽ lệch
  1 ngày). Có test `datePickerUsesUtcMidnight_roundTripNoOffByOne`.
- Hiển thị tiếng Việt tự viết thứ ("Thứ Sáu", "Hôm nay", "Hôm qua") để không phụ thuộc ngôn ngữ máy.

## 11.7. Trang chủ (U11)

Vòng calo (`CircularProgressIndicator`), "kcal còn lại" hoặc khi vượt: vòng + số **đổi đỏ VÀ đổi chữ** thành
"kcal vượt mục tiêu" + dòng "⚠ Vượt 140 kcal"; 3 thanh macro (`LinearProgressIndicator`) kèm "(vượt 29 g)" khi vượt;
nước đã uống; câu nhận xét theo quy tắc cố định (`HomeInsight`, không gọi AI: chưa đặt mục tiêu → chưa ghi bữa →
vượt calo → thiếu protein sau 15 giờ → sắp đạt → còn X kcal); danh sách bữa hôm nay; trạng thái đang tải (kèm
"Máy chủ đang khởi động…" sau 5 giây), rỗng, lỗi + Thử lại, kéo để làm mới.

## 11.8. Cách chạy và kiểm tra

**Unit test:** `.\gradlew.bat testDebugUnitTest` → 57 test (23 mới).

**Emulator / điện thoại:**
1. Đăng nhập → tab **Hôm nay**: đối chiếu "Đã ăn" với tab **Nhật ký** cùng ngày.
2. Nhật ký → **Thêm bữa nhập tay** → **Thêm món bị sót** → gõ `pho bo` → chọn **Phở bò** → chọn khẩu phần **1 tô**,
   số lượng 2 → xem trước → **Thêm** → **Lưu bữa ăn** → kiểm tra trang chủ và nhật ký cùng tăng đúng.
3. Bấm một bữa → **Sửa** → đổi số gam và **Giờ ăn** sang ngày hôm qua → Lưu → cả hai ngày cập nhật.
4. Bấm một bữa → **Sao chép** → chọn ngày + giờ → bữa mới xuất hiện ở ngày đó.
5. Bấm một bữa → **Xóa** → hộp xác nhận → tổng giảm.
6. Ghi một bữa lúc 23:59 và một bữa lúc 00:01 (sửa giờ ăn) → mỗi bữa nằm đúng ngày.
7. Tab **Hồ sơ** → **Món của tôi** → **Tạo món** → nhập calo lệch macro (thấy cảnh báo) → bật **Gửi đề xuất** → Lưu →
   món hiện "Chờ duyệt". Đăng nhập tài khoản khác: không tìm thấy món này.
8. Tắt mạng rồi kéo để làm mới: số cũ vẫn còn, có thông báo lỗi; mở app lần đầu khi mất mạng: thẻ lỗi + Thử lại.

## 11.9. Kết quả kiểm thử trên emulator (Pixel 8, backend Render, 09/10/2026)

Dữ liệu mẫu: phở 00:01 hôm nay (312 kcal), cơm 07:30 hôm nay (260), cơm 23:59 hôm qua (195), mục tiêu 1.700 kcal.

| # | Kịch bản | Kết quả |
|---|---|---|
| 1 | Trang chủ | Đã ăn 572 = 312 + 260 (bữa 23:59 hôm qua không tính); còn 1.128; nhận xét thiếu 53 g protein |
| 2 | Nhật ký hôm nay / hôm qua | 572 (nhóm Bữa sáng, Bữa phụ) / 195 (chỉ bữa 23:59): đúng ngày quanh nửa đêm |
| 3 | Sửa bữa 23:59 hôm qua: 150 → 300 g, giờ 20:59 hôm nay | Xem trước 390 kcal; lưu xong hôm qua còn 0, trang chủ 962 (tự tải lại, không cần kéo) |
| 4 | Thêm 2 tô phở bằng chọn khẩu phần | Hộp khẩu phần "1 tô (563 g)" / "100 g", 1 tô = 439 kcal; lưu 878 kcal |
| 5 | Vượt mục tiêu | 1.840 / 1.700: vòng và số đỏ, "kcal vượt mục tiêu", "⚠ Vượt 140 kcal", macro "(vượt 29 g)" |
| 6 | Xóa bữa 878 kcal | Hộp "Xóa bữa ăn? (878 kcal)…" → nhật ký và trang chủ về 962 |
| 7 | Tạo món + đề xuất | Cảnh báo "Calo lệch nhiều… ≈ 249 kcal" hiện ngay khi gõ; lưu → "Đã gửi đề xuất"; danh sách: "Chờ duyệt" |

Giới hạn thử trên emulator: máy phát triển chỉ 7,3 GB RAM nên emulator chạy 2 GB, đôi khi "System UI isn't
responding" (lỗi của emulator, không phải app). Nên thử lại trên điện thoại thật.

## 11.10. Checklist nghiệm thu Giai đoạn 6

- [x] Tổng calo trang chủ luôn khớp tổng các bữa trong nhật ký sau khi thêm, sửa, xóa (kể cả sửa sang ngày khác)
- [x] Bữa lúc 23:59 và 00:01 nằm đúng ngày (giờ Việt Nam)
- [x] Xóa bữa có hộp xác nhận
- [x] Món tự tạo chỉ mình thấy (test tích hợp GĐ6A với 2 tài khoản)
- [x] Đề xuất hiện đúng trạng thái (Chờ duyệt / Đã duyệt / Bị từ chối + lý do)
- [x] Mất mạng hoặc server chậm không làm app đóng đột ngột (thẻ lỗi + Thử lại, giữ số cũ, thông báo máy chủ khởi động)
- [x] Giữ trạng thái khi xoay màn hình / quay lại (ViewModel + SavedStateHandle; ngày nhật ký, bữa đang sửa)
- [x] Unit test: xem trước khẩu phần, ngày giờ quanh nửa đêm, ViewModel đang tải / rỗng / lỗi / thành công
- [x] Thử lại toàn bộ trên điện thoại thật (Redmi Note 13, Android 15, 09/10/2026: đạt)

## 11.11. Giới hạn, việc để sau

- Tab Thống kê là chỗ giữ (GĐ7); nút "+200 ml" nước làm ở GĐ7 (trang chủ đã hiện số nước từ `/stats/daily`).
- "Bữa thường ăn" (P2) chưa làm; dùng **Sao chép** thay thế.
- Khẩu phần thêm cho món chung (chén / đĩa…) cần admin nhập vào `food_servings` (GĐ9); hiện mỗi món có khẩu phần mẫu + 100 g.
- Màu thanh Fat (đỏ cam) gần màu "vượt"; đã có chữ "(vượt … g)" nên không nhầm, có thể đổi màu ở GĐ11.

## 11.12. Điểm quan trọng khi bảo vệ

1. **Một nguồn sự thật:** app không cộng; trang chủ và nhật ký lấy số từ backend, backend lấy từ cùng tập bữa.
2. **Làm mới có kiểm soát:** `MealChanges` + `refreshIfStale` → không dữ liệu cũ, không gọi mạng thừa; có test chứng minh.
3. **Múi giờ:** lưu UTC, hiển thị / gom ngày theo giờ VN; giải thích bẫy MaterialDatePicker (UTC) và ví dụ 00:01.
4. **Tiếp cận:** vượt mục tiêu không chỉ đổi màu mà có chữ, người mù màu vẫn hiểu.
5. **Giữ trạng thái:** 4 tab ẩn / hiện thay vì tạo lại; ViewModel + SavedStateHandle cho ngày đang xem và bữa đang sửa.
6. **Kiểm tra đầu vào hai lớp:** app báo lỗi / cảnh báo ngay khi gõ, backend kiểm tra lại (không tin app).
