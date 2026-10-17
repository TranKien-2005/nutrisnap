# Giai đoạn 8B: Android — chatbot, thực đơn, nhận xét

Đã triển khai trong workspace, ngày 13/10/2026. Java 11, minSdk 24, XML, MVVM, Material Components, Retrofit/Gson. Backend vẫn là nguồn của nội dung an toàn, dinh dưỡng và quyền sử dụng AI.

## Thứ tự đọc và các file

1. **Bản vá 8A.1 trước Android:** `supabase/11_gd8a1.sql`; `backend/app/schemas/assistant.py`; `services/ai_policy.py`, `assistant_contract.py`, `idempotency.py`, `ai_repo.py`; `api/routes/ai_consent.py`, `assistant_deps.py`, `chat.py`, `menu.py`, `insights.py`, `ai.py`; `services/insight_service.py`, `safety.py`; `app/main.py`. Chi tiết hợp đồng tại [14_giai_doan_8a.md](14_giai_doan_8a.md), mục 14.16.
2. **Android dữ liệu và mạng:** `data/model/AssistantModels.java`, `data/remote/ApiService.java`, `ApiClient.java`, `RetryInterceptor.java`, `data/repository/AssistantRepository.java`, `ServiceLocator.java`.
3. **Logic hiển thị:** `utils/AssistantDisplay.java`, `CodePointLimit.java`.
4. **ViewModel:** `AiConsentViewModel.java`, `ChatViewModel.java`, `MenuViewModel.java`, `InsightsViewModel.java`.
5. **Giao diện:** `ui/assistant/AssistantActivity.java`, `ChatAdapter.java`, `ChatPanel.java`, `MenuPanel.java`, `InsightsPanel.java`, `AssistantUi.java`.
6. **XML:** `activity_assistant.xml`, `fragment_chat.xml`, `fragment_ai_menu.xml`, `fragment_ai_insights.xml`, `fragment_ai_settings.xml`, `item_chat_crisis.xml`, `item_ai_card.xml`. Bong bóng thường dùng lại `item_chat_user.xml`, `item_chat_bot.xml`, `bg_chat_user.xml`, `bg_chat_bot.xml`. Chuỗi mới nằm cuối `strings.xml`.
7. **Điều hướng và sao lưu:** `HomeFragment.java`, `MeFragment.java`, `CaptureActivity.java`, layout tương ứng; `AndroidManifest.xml`, `backup_rules.xml`, `data_extraction_rules.xml`.
8. **Kiểm thử:** `AssistantViewModelsTest.java`, `AssistantScreensTest.java`; backend `test_gd8a1.py`, cập nhật test 8A/nhận diện và `tests_live/test_gd8a1_live.py`.

Đường dẫn Java phía Android đều bắt đầu bằng `app/src/main/java/com/example/nutrisnap/`; XML bằng `app/src/main/res/`. Không cần dependency mới: Lifecycle SavedState, RecyclerView, Material, Retrofit/Gson, core-testing và Espresso đã có. [gd8b_ma_nguon.md](gd8b_ma_nguon.md) chứa **toàn bộ nội dung các file**, ghi đường dẫn trước từng khối code, cả dependencies và tài nguyên dùng lại. [eval/gd8b_api_examples.json](eval/gd8b_api_examples.json) chứa JSON request/response sinh từ API chạy với dữ liệu giả.

## Hành vi trên ứng dụng

- Mở **Tư vấn dinh dưỡng AI** từ trang chủ hoặc hồ sơ. Bốn tab riêng: Chat, Thực đơn, Nhận xét, Cài đặt AI. Các panel chỉ ẩn/hiện; ViewModel giữ kết quả nên chuyển tab/xoay màn hình không gửi lại POST.
- Lần đầu có nút đọc chính sách. Nội dung và phiên bản lấy từ server; chỉ phản hồi POST đồng ý thành công mới mở gửi AI. Cài đặt hiển thị phiên bản/thời điểm đồng ý, rút lại và xóa lịch sử. Không coi checkbox đăng ký GĐ4 là đồng ý phiên bản AI mới.
- Chat tải 30 tin/trang, sắp xếp theo id tăng dần. Nút Tin cũ hơn dùng `next_before_id`; ghép bằng id tránh chèn trùng. Giữ anchor khi thêm tin cũ, chỉ tự cuộn khi đang gần cuối. SavedStateHandle giữ bản nháp, UUID đang chờ và vị trí cuộn; tin lịch sử giữ trong RAM và tải lại từ server sau khi process bị hủy.
- Giới hạn nhập lấy `max_chars` và đếm Unicode code point giống Python; emoji không bị đếm sai hai ký tự. Khi đang chờ, khóa gửi và sửa bản nháp. Chỉ chèn cặp tin **đã lưu** từ backend, không tạo bong bóng người dùng giả rồi thêm lần hai khi thử lại.
- Sau mất mạng/timeout/chưa biết kết quả, giữ UUID và nội dung. Người dùng bấm gửi lại để kiểm tra cùng yêu cầu. Lỗi nghiệp vụ đã xác định giải phóng UUID, giữ bản nháp để người dùng sửa hoặc thử một yêu cầu mới. HTTP 429 cá nhân và HTTP 503 ngân sách hệ thống có hai thông báo khác nhau.
- `safety_mode=crisis` của tin assistant tạo thẻ riêng. Nhóm risk vẫn là bong bóng thường. Không dùng từ khóa trong văn bản để phân loại. Thẻ khủng hoảng không có thao tác báo cáo; tin assistant bình thường nhấn giữ để báo cáo có xác nhận.
- Văn bản dùng `TextView.setText`, không HTML/WebView/Linkify. Chỉ các số backend cung cấp trong `support.lines`/`context_lines` được tạo nút và span để mở `ACTION_DIAL`. Lọc cú pháp số điện thoại chỉ để ngăn URI không hợp lệ, không phải đánh giá an toàn. Không khai báo `CALL_PHONE`, không tự gọi.
- Thực đơn chọn 1/7 ngày; tổng kcal/macro, mục tiêu và phần trăm lệch đều lấy nguyên từ response. Cảnh báo có chữ và biểu tượng. Nút thực đơn đã lưu dùng GET, không gọi AI; đổi món dùng `/swap`. Thêm vào nhật ký chỉ xảy ra sau khi xác nhận **bữa và ngày**; không tự thêm cả tuần. Ngày tương lai/đã thêm/thực đơn lỗi thời đều khóa nút tương ứng.
- Hiển thị bộ lọc hồ sơ hiện tại (dị ứng/chế độ ăn), có nút sửa hồ sơ. Thực đơn cũ báo `stale` khi bộ lọc/mục tiêu thay đổi; không cho thêm/đổi trên bản lỗi thời.
- Nhận xét có màn riêng ngày/tuần. Nhãn calo đọc `data.danh_gia_calo`, không tính lại ngưỡng. Hiển thị kỳ chưa kết thúc, chưa đủ dữ liệu, điểm tốt, điều cần chú ý, một gợi ý và nhận xét lỗi thời. Làm mới chỉ bật khi `can_refresh=true`; Kiểm tra dữ liệu mới dùng `auto_refresh=false` khi đã có nhận xét để hỏi backend mà không tự sinh lại AI. Khi chưa có dữ liệu đã lưu, GET vẫn cần tạo nhận xét lần đầu.
- Màn chụp ảnh đọc đồng ý server và dẫn tới Cài đặt AI nếu chưa đồng ý. Nhập món thủ công vẫn hoạt động.

## Chạy và kiểm tra

### Đưa bản mới vào sử dụng

1. Trong SQL Editor Supabase, chạy **11_gd8a1.sql sau file 10**. File 09 không cần sửa; file 10 chuyển cấu hình khủng hoảng theo tuổi. File 11 thêm hai bảng và hai RPC, không cấp quyền user tự ghi đồng ý/claim.
2. Triển khai backend mới lên Render hiện tại: `https://nutrisnap-api-7oc3.onrender.com/`. Chưa triển khai từ phiên làm việc này.
3. Mở Swagger `/docs`, đăng nhập lấy token của **tài khoản test**, GET `/ai/consent`, POST cùng URL với `{ "version": "2026-10-13.1" }`. Server trả timestamp và `accepted=true`.
4. Build APK debug rồi cài trên emulator/điện thoại. Bản APK trong `app/build/outputs/apk/debug/app-debug.apk`.

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
backend\.venv\Scripts\python.exe -m pytest backend/tests -q
```

### Kiểm thử giao diện với dữ liệu giả, không gọi Gemini

Khởi động AVD Pixel_8 hoặc kết nối điện thoại đã bật USB debugging, kiểm tra bằng `adb devices`. Chạy:

```powershell
.\gradlew.bat :app:connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.class=com.example.nutrisnap.AssistantScreensTest"
```

`AssistantScreensTest.Fake` thay repository chỉ trong APK kiểm thử. Nó tạo đồng ý, phản hồi thường/khủng hoảng, thực đơn, nhận xét giả và giữ callback chat để mô phỏng mạng chậm. Không cần thay URL Render, khóa API hoặc tài khoản thật. Không có bản giả trong giao diện release. Các test mới về mạng xác nhận POST chat/menu và GET nhận xét có thể sinh AI không tự gửi lại khi proxy lỗi hoặc timeout; người dùng chủ động kiểm tra lại kết quả.

Chín test: xoay khi đang chờ (không gửi lần hai); crisis mở ACTION_DIAL được chặn bằng ActivityMonitor (không gọi thật); mạng lỗi giữ draft/UUID; hai loại hết lượt có thông báo riêng; phải đồng ý server; swap không gọi tạo mới và ghi nhật ký cần xác nhận; nhận xét dùng phân loại/can_refresh; xóa lịch sử và rút lại đồng ý. App cũng tải lại trạng thái khi backend báo đồng ý đã bị rút từ thiết bị khác; hộp thoại đồng ý gắn với đúng phiên bản vừa hiển thị.

### Supabase thật, Gemini giả

Sau migration 11, dùng bộ tích hợp độc lập (không chạy chung với tests/, vì tests/ đặt môi trường giả):

```powershell
Set-Location backend
$env:RUN_LIVE_TESTS = '1'
.venv\Scripts\python.exe -m pytest tests_live -v
```

Bộ test dùng `.env` backend, tạo hai tài khoản tạm `@nutrisnap.test`, xóa khi xong. Kiểm tra RPC chống trùng giữa hai request đồng thời, RLS đồng ý của từng người, user không tự gọi RPC service_role, xóa cả dữ liệu replay. Gemini được thay bằng ScriptLlm. **Đã chạy với Supabase thật:** 22 case đạt ở lượt đầu; nhận xét tuần đã kết thúc và rút đồng ý chạy thêm 2 case đạt. Tổng 24 case khác nhau đã đạt qua hai lượt. Xem [báo cáo môi trường thật](eval/gd8b_live_ket_qua.md).

### Kiểm tra thủ công sau triển khai

| Luồng | Thao tác và kết quả cần thấy |
|---|---|
| Chính sách | Tài khoản mới mở AI, chưa được gửi; đọc chính sách, đồng ý, thấy timestamp server |
| Chat thường | Gửi một câu hỏi, có chỉ báo đang trả lời, backend trả hai tin và remaining |
| Gửi trùng | Bấm nhanh liên tiếp và xoay khi chờ; chỉ một POST/UUID và một cặp tin |
| Mất mạng | Tắt Wi-Fi/dữ liệu khi gửi; draft giữ nguyên. Bật lại và gửi lại; UUID không đổi |
| Timeout | Test giả giữ callback hoặc tạo độ trễ proxy trên môi trường test; không tự gửi POST lần hai |
| Lịch sử | Tạo hơn 30 tin bằng test giả, tải trang cũ, giữ anchor; xoay không mất vị trí |
| Khủng hoảng | Dùng tài khoản test và câu mẫu của bộ 8A, hoặc test giả `respond("crisis")`; thấy thẻ riêng và mở bàn phím gọi, không gọi thật |
| Nhóm risk | Câu mẫu ăn kiêng cực đoan từ bộ 8A; bong bóng hiển thị đúng backend, app không thêm con số |
| Cá nhân hết lượt | Test giả trả `429 CHAT_LIMIT_REACHED`/`MENU_LIMIT_REACHED`; tránh thay app_settings toàn hệ thống đang dùng |
| Hệ thống hết lượt | Test giả trả `503 AI_BUDGET_EXHAUSTED` hoặc `AI_QUOTA_EXCEEDED`; thông báo khác lượt cá nhân |
| Thực đơn | Chọn ngày/tuần, so tổng và lệch với JSON; swap không tăng lượt tạo; mở lại dùng GET |
| Ghi nhật ký | Chỉ sau OK trong xác nhận bữa/ngày mới ghi. Trở về Nhật ký thấy bữa. Nút đã thêm bị khóa |
| Nhận xét | Ngày đủ 2 bữa/tuần đủ 4 ngày, so `danh_gia_calo`; kiểm tra thiếu dữ liệu, stale và can_refresh |
| Rút đồng ý | Chọn rút lại; POST chat/menu và GET insights/recognize bị server chặn. Lịch sử và nhập tay còn dùng được |
| Phiên hết hạn | Dùng token test hết hạn/refresh bị thu hồi; BaseActivity đưa về đăng nhập, không văng app |
| Báo cáo/xóa | Nhấn giữ tin assistant thường, xác nhận; crisis không có báo cáo. Xóa có xác nhận và server xóa cả bản replay |

## Sao lưu và cách kiểm tra

`allowBackup=false` trong manifest. `fullBackupContent` loại trừ toàn bộ các miền dữ liệu cho Android 11 trở xuống; `dataExtractionRules` loại trừ các miền tương ứng trong **cloud-backup và device-transfer** cho Android 12+. Gồm SharedPreferences token, file, database, root, external và các miền device-protected. Chat không có database cục bộ; draft/UUID/vị trí chỉ giữ qua SavedStateHandle. Cache và noBackupFilesDir cũng không thuộc Auto Backup theo tài liệu Android.

Quyết định dùng cả cờ manifest lẫn XML vì một số hãng Android 12+ vẫn cho chuyển thiết bị khi chỉ tắt allowBackup. Đối chiếu [Auto Backup — Android Developers](https://developer.android.com/identity/data/autobackup), đọc 13/10/2026. Dự án chưa có app iOS và không cấu hình ghép cặp chuyển đa nền tảng.

Kiểm tra:

1. Android Studio → Merged Manifest hoặc `app/build/intermediates/merged_manifests/debug/processDebugManifest/AndroidManifest.xml`: allowBackup=false và hai resource đúng.
2. Đã xác minh XML qua Lint và cài APK lên emulator: `adb shell dumpsys package com.example.nutrisnap`: flags không có ALLOW_BACKUP.
3. Đã thử trên Pixel_8: `bmgr backupnow` trả **Backup is not allowed**. Trên máy test, `adb shell bmgr backupnow com.example.nutrisnap`: không được sao lưu cloud; transport của máy có thể trả trạng thái không hỗ trợ/không cho phép. Không dùng gỡ cài đặt để thử trên máy chứa dữ liệu thật.
4. Kiểm tra chuyển thiết bị trên hai điện thoại test thuộc hãng mục tiêu. Không kỳ vọng token/draft/database được khôi phục; người dùng phải đăng nhập và tải dữ liệu từ server. **Chưa kiểm tra chuyển thiết bị thật trong phiên này.**

Nội dung chính sách mô tả gói miễn phí có thể dùng input/output để cải thiện dịch vụ, phù hợp [điều khoản Gemini API](https://ai.google.dev/gemini-api/terms). `store=False` không đồng nghĩa dữ liệu không được nhà cung cấp xử lý theo điều khoản. Bản này chưa được đánh giá cho phát hành công khai.

## Giải thích ngắn để bảo vệ

**Vì sao app không tự đánh giá an toàn?** Backend đã có ba lớp và ngữ cảnh hồ sơ. Nếu Android suy từ từ khóa hoặc tự thêm lời khuyên, hai nơi có thể mâu thuẫn. App chỉ ánh xạ safety_mode sang giao diện.

**Chống trùng thế nào?** ViewModel chặn bấm và giữ request khi xoay. UUID trong SavedStateHandle giải quyết lần gửi lại sau mất kết nối. PostgreSQL unique và RPC giải quyết nhiều worker/thiết bị dùng cùng UUID. Chỉ khóa nút là chưa đủ khi server đã lưu mà response bị mất.

**Xử lý số điện thoại?** Dữ liệu có cấu trúc của backend xác định số nào được phép bấm. Android kiểm tra cú pháp rồi dùng ACTION_DIAL, để người dùng quyết định có gọi. Không tự nhận dạng số hay liên kết tùy ý từ văn bản AI.

**Vì sao không HTML?** Nội dung mô hình và người dùng là dữ liệu không tin cậy. Văn bản thuần tránh nội dung giả mạo, script/WebView và liên kết tùy ý; ngoại lệ duy nhất là span số hỗ trợ có cấu trúc từ server.

## Kết quả và checklist

Kết quả đã xác minh: **230 test backend**, **95 unit test Android** (23 test mới GĐ8B), **9 test UI trên Pixel_8 / Android 17**; build debug và Lint thành công. Lint còn cảnh báo về dependency mới, plural, tối ưu layout và tài nguyên chưa dùng, không có lỗi chặn. Không dùng Gemini thật trong các lần kiểm thử này.

- [x] Đồng ý AI từ server mở quyền sử dụng; rút lại khóa yêu cầu mới.
- [x] Chat gửi/nhận, chặn gửi hai lần, giữ yêu cầu khi xoay.
- [x] Mất mạng giữ draft và gửi lại cùng UUID.
- [x] Hai loại hết lượt có thông báo khác nhau.
- [x] Crisis lấy đúng nội dung backend, không có báo cáo, số bấm ACTION_DIAL.
- [x] Nhóm risk dùng phản hồi backend, không bổ sung con số calo.
- [x] Thực đơn hiển thị số backend; swap không gọi tạo; ghi chỉ sau xác nhận.
- [x] Nhận xét dùng nhãn backend; nút refresh tôn trọng can_refresh.
- [x] Xóa lịch sử/rút đồng ý có xác nhận và hoạt động trong kiểm thử.
- [x] Build/Lint/test không có lỗi chặn; các luồng lỗi được kiểm thử không làm app đóng.
- [x] Migration 11 trên Supabase được xác minh bằng RPC/RLS thật.
- [ ] Triển khai mã backend 8A.1 trên Render: kiểm tra hiện tại vẫn là mã cũ.
- [x] Chạy RPC/RLS thật, chống trùng đồng thời, rút đồng ý và cache nhận xét tuần.
- [ ] Thử toàn bộ Android với Render sau khi cập nhật mã 8A.1.
- [ ] Nghiệm thu phân trang/cuộn trên dữ liệu thật và nhiều độ phân giải/Android.
- [ ] Thử trên điện thoại thật và kiểm tra sao lưu/chuyển thiết bị.

Giới hạn cần biết: worker chết sau khi gọi AI có thể để operation ở processing; không tự mở khóa theo timeout vì có nguy cơ gọi lại. Quản trị viên cần đối chiếu dữ liệu trước khi khôi phục. Sau khi xóa lịch sử, UUID chat cũ trả 410 thay vì phục hồi nội dung đã xóa. Endpoint thêm nhật ký chưa có UUID riêng: app đọc lại thực đơn sau lỗi và không tự lặp POST; cần kiểm tra trên server nếu lỗi xảy ra giữa bước ghi bữa và ghi dấu added.


## Cập nhật kiểm tra môi trường thật

Ngày 13/10/2026: **24 case tích hợp khác nhau đã đạt qua hai lượt**, backend local 8A.1 + Supabase thật + Gemini giả; **9/9 UI test** trên Pixel_8 có cửa sổ. Render /health và đăng nhập hoạt động, nhưng /ai/consent còn 404 và replay cùng client_message_id còn tạo trùng. Xem [báo cáo chi tiết](eval/gd8b_live_ket_qua.md) và [JSON probe Render](eval/gd8b_render_live_check.json). APK đã cài lại, emulator đang mở màn đăng nhập; chưa có điện thoại vật lý kết nối.
