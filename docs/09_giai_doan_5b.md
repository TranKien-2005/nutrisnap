# 9. Giai đoạn 5B: Chụp ảnh và nhận diện món trên Android

Bàn giao theo mục 12 (GĐ5, phần app): U06 (chụp / chọn ảnh, nhận diện), U07 (xác nhận, sửa, lưu bữa ăn),
U08 (phần tìm món và nhập tay). Backend dùng lại `/ai/recognize`, `/foods`, `/meals` của GĐ5A.

## 9.1. Tài liệu Android đã đối chiếu (09/10/2026)

| Nội dung | Kết luận | Nguồn |
|---|---|---|
| Chọn ảnh | **Photo Picker** qua `ActivityResultContracts.PickVisualMedia` (androidx.activity ≥ 1.7). Không cần quyền đọc bộ nhớ. Android 4.4–10 có bản backport qua Google Play services (khai báo `ModuleDependencies` trong manifest); máy không có picker thì thư viện tự dùng `ACTION_OPEN_DOCUMENT` | [Photo picker](https://developer.android.com/training/data-storage/shared/photo-picker) |
| Chụp ảnh | `ActivityResultContracts.TakePicture` (= `ACTION_IMAGE_CAPTURE` + `EXTRA_OUTPUT`) ghi ảnh full-size vào Uri `content://` do **FileProvider** cấp | [Camera intents](https://developer.android.com/media/camera/camera-intents), [FileProvider](https://developer.android.com/reference/androidx/core/content/FileProvider) |
| Quyền camera | Mở camera hệ thống **không cần** quyền CAMERA. Nhưng nếu app có khai báo CAMERA mà chưa được cấp thì `ACTION_IMAGE_CAPTURE` bị `SecurityException`, nên NutriSnap **không khai báo** quyền này | [MediaStore.ACTION_IMAGE_CAPTURE](https://developer.android.com/reference/android/provider/MediaStore#ACTION_IMAGE_CAPTURE) |
| Package visibility | Android 11+: khai báo `<queries>` cho `IMAGE_CAPTURE`; máy không có app camera thì bắt `ActivityNotFoundException` | [Package visibility](https://developer.android.com/training/package-visibility) |

## 9.2. Thay đổi hợp đồng API

Hợp đồng GĐ5A **thiếu** số liệu / 100 g của món đã khớp, nên app không tự tính lại được khi người dùng đổi số gam.
Đã bổ sung vào `RecognizedItem` của `POST /ai/recognize` (backend commit `946f503`, đã deploy):
`kcal_100g`, `protein_100g`, `carb_100g`, `fat_100g` (null khi `no_data` / `not_found`). Số tính trên app chỉ để xem trước;
`POST /meals` vẫn tự tính lại từ CSDL.

## 9.3. Các file (theo thứ tự nên đọc)

| File | Vai trò |
|---|---|
| `gradle/libs.versions.toml`, `app/build.gradle.kts` | Thêm Glide 4.16.0, ExifInterface 1.3.7, lifecycle-viewmodel-savedstate |
| `AndroidManifest.xml`, `res/xml/file_paths.xml` | FileProvider (chỉ chia sẻ `cache/captures/`), `<queries>`, backport Photo Picker, 2 Activity mới |
| `data/model/MealModels.java` | Dữ liệu `/ai/recognize`, `/foods`, `/meals` |
| `data/model/MealItemDraft.java` | Một món đang sửa: tính dinh dưỡng, kiểm tra đủ điều kiện lưu, tạo request |
| `data/remote/ApiService.java`, `ApiClient.java` | 3 API mới; timeout đọc riêng 120 s cho request nhận diện |
| `data/repository/MealRepository.java` | Gửi multipart, tìm món, lưu bữa ăn, đánh thức máy chủ |
| `utils/ImageUtils.java` | Xoay theo EXIF, thu nhỏ ≤ 1024 px, nén JPEG 80% (xóa EXIF / GPS) |
| `utils/NutritionCalculator.java`, `utils/MealTypes.java` | Tính theo gam (làm tròn giống backend); loại bữa theo giờ |
| `viewmodel/CaptureViewModel.java` | Uri ảnh trong SavedStateHandle, xử lý ảnh ở luồng nền, gửi / hủy / thử lại, dọn file tạm |
| `viewmodel/MealResultViewModel.java` | Danh sách món đang sửa (lưu JSON vào SavedStateHandle), tìm món, lưu bữa |
| `ui/meal/CaptureActivity.java` | U06 bước 1 |
| `ui/meal/RecognizeResultActivity.java` | U06 kết quả + U07 |
| `ui/meal/FoodSearchDialog.java`, `ManualItemDialog.java` | U08: đổi / thêm món, nhập tay |
| `res/layout/activity_capture.xml`, `activity_recognize_result.xml`, `item_recognized_food.xml`, `dialog_food_search.xml`, `item_food_search.xml`, `dialog_manual_item.xml` | Giao diện |
| `test/.../ImageUtilsTest.java`, `MealNutritionTest.java` | 16 unit test |

## 9.4. Luồng dữ liệu từ chụp đến lưu

```
Chụp món (FAB) -> CaptureActivity
  ├─ Chụp ảnh: CaptureViewModel.newCameraUri() tạo cache/captures/camera_x.jpg, lưu Uri vào SavedStateHandle
  │            -> TakePicture(uri) -> app camera ghi ảnh vào Uri -> onCameraResult(true)
  └─ Thư viện: PickVisualMedia -> Uri ảnh (quyền đọc tạm thời)
     -> (luồng nền) ImageUtils.prepareForUpload: EXIF -> inSampleSize -> thu nhỏ + xoay -> JPEG 80% (~100–250 KB)
     -> POST /ai/recognize (multipart image + meal_type, có token) -> xóa file nén
     -> is_food = false: hộp thoại "Không thấy món ăn" (gợi ý chụp lại)
     -> có món: xóa ảnh chụp tạm, mở RecognizeResultActivity (kết quả dạng JSON trong Intent)
RecognizeResultActivity (MealResultViewModel)
  -> sửa gam (ô số / thanh trượt): tính lại ngay = số liệu / 100 g × gam
  -> đổi món / thêm món: GET /foods?q=  · món chưa có dữ liệu: nhập tay calo / macro của phần ăn
  -> Lưu: POST /meals (food_id + gam; món nhập tay gửi manual_*) -> backend tính lại -> về trang chủ, báo tổng kcal backend trả
```

## 9.5. Giải thích ngắn

**Vì sao dùng FileProvider.** Từ Android 7, đưa `file://` cho app khác bị chặn (`FileUriExposedException`). FileProvider
biến file riêng của NutriSnap thành Uri `content://` và cấp cho app camera quyền ghi tạm thời vào đúng file đó.
NutriSnap không cần quyền bộ nhớ, ảnh nằm trong `cache/` nên không hiện trong thư viện ảnh và bị xóa sau khi gửi
(hoặc khi gỡ app). `file_paths.xml` chỉ mở thư mục `captures/`.

**Vì sao thu nhỏ ảnh trước khi gửi.** Ảnh 12–50 MP nặng 3–10 MB: gửi lâu bằng 4G, dễ quá giới hạn 8 MB của backend,
tốn RAM Render 512 MB, và Gemini cũng không cần độ phân giải đó để nhận ra món. Sau xử lý còn khoảng 100–250 KB
(1024 px, JPEG 80%). Giải mã bằng `inSampleSize` để không phải đưa cả ảnh 50 MP vào RAM. Ảnh mới ghi bằng
`Bitmap.compress` **không có EXIF**, nên tọa độ GPS và thông tin máy không rời khỏi điện thoại; backend vẫn xóa EXIF lần nữa.

**Vì sao phải xoay theo EXIF.** Camera thường lưu ảnh chụp dọc ở dạng nằm ngang kèm cờ "xoay 90°". Bỏ qua cờ này thì
ảnh gửi đi bị nằm ngang (AI vẫn nhận được nhưng hiển thị sai và giảm độ chính xác).

**Khi hệ thống tắt app lúc đang ở app camera** (máy ít RAM). Uri file đang chờ ghi nằm trong `SavedStateHandle`;
Activity Result API giao kết quả cho Activity mới tạo lại, ViewModel đọc lại Uri, nên ảnh không bị mất.
Danh sách món đang sửa ở màn kết quả cũng lưu (JSON) vào `SavedStateHandle` sau mỗi thay đổi.

**Thời gian chờ và thử lại.**

| Tình huống | Cách xử lý |
|---|---|
| Render đang ngủ (502/503/504 trang HTML) | `RetryInterceptor` (GĐ4) tự thử lại 2 lần: an toàn vì request chưa tới app |
| Nhận diện lâu | Timeout đọc riêng 120 s, tổng 180 s. Quá 15 s hiện "Máy chủ đang khởi động hoặc AI đang bận…" |
| Hết thời gian chờ POST | Không tự gửi lại (tránh trừ 2 lượt); hiện lỗi + nút **Thử lại** với cùng ảnh |
| Đánh thức sớm | Mở màn chụp là gọi `/health`, Render khởi động trong lúc người dùng chụp |
| Nút **Hủy** | Hủy request Retrofit, bỏ kết quả của lần gửi cũ (đếm `attempt`), xóa file nén |

**Thông báo lỗi** (không đóng app): mất mạng, quá thời gian chờ, hết lượt hôm nay (429: câu của server, ẩn nút Thử lại,
gợi ý nhập thủ công), AI quá tải (503 `AI_QUOTA_EXCEEDED`), ảnh quá lớn / sai định dạng, ảnh hỏng không đọc được,
máy không có app camera, không phải đồ ăn. Token hết hạn: `TokenAuthenticator` tự làm mới rồi gửi lại ảnh
(RequestBody đọc từ file nên gửi lại được); refresh cũng hết hạn thì `BaseActivity` đưa về màn đăng nhập.

## 9.6. Cách chạy và kiểm tra

**Unit test:** Android Studio → chuột phải `app/src/test` → Run Tests, hoặc
`.\gradlew.bat testDebugUnitTest` (34 test: 16 test mới + 18 test của GĐ4).

**Emulator:**
1. Đưa ảnh món ăn vào máy ảo: kéo thả file ảnh vào cửa sổ emulator (vào thư mục Download), hoặc
   `adb push pho.jpg /sdcard/Pictures/` rồi `adb shell content call --method scan_volume --uri content://media --arg external_primary`.
2. Đăng nhập → **Chụp món** → **Thư viện** → chọn ảnh → chờ kết quả.
3. Camera của emulator là cảnh ảo (căn phòng / ngôi nhà): dùng để thử luồng chụp ảnh và luồng "không phải đồ ăn".
4. Thử máy ít RAM: mở camera, chạy `adb shell am kill com.example.nutrisnap`, rồi chụp và bấm ✓: app phải nhận được ảnh.
5. Thử mất mạng: `adb shell svc wifi disable` và `adb shell svc data disable` (bật lại bằng `enable`).
6. Thử xoay màn hình ở màn kết quả sau khi đã sửa số gam: số gam và tổng calo phải giữ nguyên.

**Điện thoại thật:** bật *Tùy chọn nhà phát triển* → *Gỡ lỗi USB*, cắm cáp, chọn máy trong Android Studio → Run.
Chụp món thật từ trên xuống, đủ sáng. Nên thử thêm: tắt Wi-Fi giữa chừng, bật "Không giữ hoạt động"
(Don't keep activities) trong Tùy chọn nhà phát triển rồi chụp ảnh (giả lập hệ thống tắt Activity).

## 9.7. Kết quả kiểm thử (emulator Pixel 8, Android 17, backend Render)

| # | Kịch bản | Kết quả |
|---|---|---|
| 1 | Chọn ảnh phở bằng Photo Picker | Phở bò 0,95, 550 g, 429 kcal (khớp backend); hiện lớp phủ "Đang nhận diện…" + Hủy; quá 15 s hiện dòng "Máy chủ đang khởi động…" |
| 2 | Sửa 550 → 400 g | Tính lại ngay 312 kcal, P 26,4 · C 38,4 · F 5,2 |
| 3 | Xoay ngang rồi dọc | Giữ nguyên 400 g / 312 kcal |
| 4 | Ảnh cơm tấm | AI "Cơm tấm sườn chả bì" → khớp "Cơm tấm sườn bì chả" (`no_data`): viền đỏ, "Chưa có dữ liệu", tổng không cộng món này |
| 5 | Tìm "com trang", "nuoc mia" (không dấu) | Ra Cơm trắng, Nước mía…, hiện kcal / 100 g và khẩu phần mẫu |
| 6 | Thêm Nước mía (chưa có dữ liệu) rồi bấm Lưu | Bị chặn: "Còn 1 món chưa có dữ liệu…" |
| 7 | Nhập tay 180 kcal, C 45 g rồi Lưu | Về trang chủ; CSDL: bữa tối 492 kcal (backend tự tính phở 312 + nhập tay 180), `source = ai`, giờ ăn 19:24 +07 |
| 8 | Ảnh bàn phím | Hộp thoại "Không thấy món ăn" + nút Chụp lại |
| 9 | Mở camera → hủy (X) | Quay lại màn chụp, không lỗi; thư mục `cache/captures` trống |
| 10 | Mở camera → `am kill` app → tắt mạng → chụp ✓ | App được tạo lại, **vẫn nhận ảnh**, báo "Không có kết nối mạng…" + Thử lại |
| 11 | Bật mạng → Thử lại | Gửi lại cùng ảnh, nhận kết quả (cảnh ảo → không phải đồ ăn) |
| 12 | Đã dùng hết 20 lượt | "Bạn đã dùng hết 20 lượt nhận diện ảnh hôm nay…", không có nút Thử lại |

**Lỗi thật phát hiện khi chạy thử và đã sửa:** mọi món đều hiện "Chưa có dữ liệu" kể cả cơm trắng. Nguyên nhân: Gson
`LOWER_CASE_WITH_UNDERSCORES` đổi `kcal100g` thành `"kcal100g"` (không chèn `_` trước chữ số) nên không đọc được
`kcal_100g`. Sửa bằng `@SerializedName("kcal_100g")`, thêm test hồi quy `gson_readsPer100gFieldsWithDigits`.
Bài học: unit test với đối tượng dựng sẵn không bắt được lỗi ánh xạ JSON; cần test đọc JSON thật.

## 9.8. Bảng đánh giá ≥ 30 ảnh món Việt (nhóm tự điền)

Chụp bằng điện thoại thật, ghi theo mẫu (hoặc chạy `backend/scripts/eval_recognition.py` trên cùng bộ ảnh để có CSV):

| # | Ảnh | Món thật | AI trả (top-1) | Độ tin cậy | Gam AI / gam thật (cân) | Đúng top-1? | Ghi chú (sai do AI / khớp món / dữ liệu) |
|---|---|---|---|---|---|---|---|
| 1 | | | | | | | |
| … | | | | | | | |
| 30 | | | | | | | |

Gợi ý chọn ảnh: ≥ 10 món khác nhau, mỗi món 2–4 ảnh (góc, ánh sáng khác nhau), 2–3 ảnh nhiều món trên mâm,
2–3 ảnh không phải đồ ăn; các cặp dễ nhầm: phở / bún bò, cơm tấm / cơm sườn, chả giò / nem chua rán.
Mỗi ngày tài khoản thường có 20 lượt: dùng tài khoản admin (không giới hạn) hoặc chia 2 ngày.

## 9.9. Checklist nghiệm thu GĐ5B

- [x] Chụp ảnh (camera hệ thống) và chọn ảnh (Photo Picker) đều nhận được kết quả
- [x] Sửa số gam (ô số + thanh trượt) tính lại calo, macro ngay; đổi món bằng tìm kiếm không dấu; xóa món; thêm món bị sót
- [x] Món AI không chắc chắn tô vàng; món "Chưa có dữ liệu" viền đỏ, nhập tay được, chặn lưu khi chưa xử lý
- [x] Chọn loại bữa (mặc định theo giờ), chỉnh giờ ăn; dòng nhắc "Kết quả là ước lượng…" luôn hiện
- [x] Lưu bữa ăn qua `POST /meals` (backend tự tính lại), quay về trang chủ
- [x] Mất mạng, ảnh không phải đồ ăn, hết lượt, hủy camera, app bị tắt ngầm: không đóng app đột ngột
- [x] Giữ trạng thái khi xoay màn hình (ViewModel + SavedStateHandle)
- [x] Unit test ImageUtils và tính lại dinh dưỡng (34 test pass)
- [ ] Thử trên điện thoại thật (chụp món thật, ảnh dọc có cờ EXIF xoay)
- [ ] Bảng đánh giá ≥ 30 ảnh món Việt tự chụp (mục 9.8)

## 9.10. Giới hạn, việc để sau

- Trang chủ chưa hiện bữa đã lưu (GĐ6: `GET /meals?date=` + nhật ký).
- Món nhập tay có calo cố định, không tự nhân khi đổi số gam (số người dùng nhập là của cả phần ăn).
- Nút "Kết quả sai?" (U20) chưa làm; đổi món so với AI đã được backend ghi `ai_feedback` nếu người dùng bật chia sẻ ảnh.
- CameraX (xem trước trong app, hướng dẫn khung chụp) để sau nghiệm thu nếu còn thời gian.
- Ảnh nhận diện xong nhưng không lưu bữa vẫn còn trên Storage (job dọn dẹp ở GĐ10, như ghi chú GĐ5A).

## 9.11. Điểm quan trọng khi bảo vệ

1. **Intent camera thay vì CameraX:** ít code, không cần quyền CAMERA, dùng app camera tốt nhất của máy (HDR, lấy nét);
   đổi lại không tùy biến được giao diện chụp. Phù hợp phạm vi đồ án.
2. **Photo Picker:** cách Android khuyến nghị hiện nay; người dùng chỉ cấp quyền cho đúng ảnh được chọn,
   app không cần `READ_MEDIA_IMAGES`, qua được chính sách Google Play.
3. **Số trên app chỉ để xem trước:** backend nhận `food_id` + gam và tự tính từ bảng `foods`; app có bị sửa cũng không ghi sai số liệu.
4. **Không bịa số liệu:** món chưa có dữ liệu không được cộng vào tổng và không lưu được cho tới khi người dùng nhập tay
   hoặc chọn món khác.
5. **Trạng thái bền vững:** ViewModel giữ trạng thái qua xoay màn hình; SavedStateHandle giữ qua việc hệ thống tắt app;
   Event chặn việc chuyển màn hình lặp lại khi xoay.
6. **Riêng tư:** ảnh nén mới không mang EXIF / GPS; ảnh tạm nằm trong cache riêng của app và bị xóa ngay sau khi dùng;
   log HTTP chỉ ở mức BASIC (không ghi body ảnh, che header Authorization).
