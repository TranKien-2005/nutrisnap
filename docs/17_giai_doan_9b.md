# GĐ9B — Đợt 1: quản trị trong cùng ứng dụng Android

Đợt này triển khai A01, A02, A03, A04 và A12. Đợt 2 (duyệt đề xuất, phản hồi ảnh, giám sát AI, chatbot, cài đặt, báo cáo) ở [tài liệu riêng](19_giai_doan_9_dot2.md). Mã Java 11/XML, ViewModel + LiveData, Retrofit + Gson và MPAndroidChart có sẵn; không cần thêm thư viện.

## Trạng thái và bằng chứng

- **Mới nhất, 30/10 trên `0590d59`** ([đồng bộ bằng chứng](eval/gd9_dong_bo_bang_chung.json)): backend offline 310/310, unit 122/122, lint 0 lỗi, UI 17/17 dữ liệu giả (lượt đầu 16/17 ngay sau khởi động nguội, chạy lại đạt, nguyên nhân chưa chứng minh). Các mục dưới đây là lịch sử theo ngày ghi, không phải kết quả của mã mới.
- 27/10: backend offline 305 test đạt. Backend live: 16 test đạt, không skip; dự án `nutrisnap-test`, không phải production. Bao gồm hai người dùng thường không thể tự nâng quyền qua PostgREST hoặc `/me`, không thể gọi RPC đặc quyền, và mọi endpoint admin được bảo vệ.
- [Kết quả 9A](eval/gd9a_acceptance.json): test API/Auth/Storage thật, MFA aal1/aal2, kiểm tra quyền từ database trên JWT cũ, khóa/thu hồi phiên, CSV atomic/idempotent, audit bất biến. Bằng chứng SQL là lượt chạy đã xác minh ngày 25/10, không phải tuyên bố chạy lại SQL trong lượt 9B.
- [Kiểm thử curl/HTTP](eval/gd9b_http.json): 5 tài khoản giả được tạo, đăng nhập, thử qua HTTP thật và xóa; 3 admin tương ứng 3 vai trò và 2 người dùng thường. Mỗi người dùng thường bị 403 trên mọi phương thức `/admin/*` có Bearer; `/admin/login` được thử riêng trong bộ live 9A. Token truyền cho curl qua stdin, không đặt trong dòng lệnh hay báo cáo.
- [Hợp đồng Render](eval/gd9a_render_contract.json): ngày 27/10 Render đã chạy backend 9A commit `37adc96` trên Supabase production, `check_gd9a_render.py` verified, `ADMIN_REQUIRE_MFA` bật ([bằng chứng 9A](eval/gd9a_production_deploy.json)). Android Đợt 1 chưa nghiệm thu trên Render.
- Email reset: có nút trong app từ `276e253`, nhập mã không gửi thêm thư từ `6fe788c`. Thư đã đến hộp thư thật 28/10; chưa thử đổi mật khẩu bằng mã từ thư admin gửi.
- Kết quả Android cuối cùng ghi tại [nghiệm thu 9B](eval/gd9b_android.json). Test UI dùng dữ liệu tổng hợp, tách biệt với 5 tài khoản Supabase thật trong kiểm thử curl.
- Lượt 27/10 (emulator Android 17): 118 unit test đạt, lint 0 lỗi, `AdminScreensTest` 7/7, backend offline 310 đạt. Đã sửa lỗi đổi mục trong `AdminActivity` (vẽ dữ liệu Tổng quan cũ khi sang Món ăn/Người dùng gây `NullPointerException`), có unit test hồi quy. APK dùng Render và publishable key đã cài lên emulator. TOTP và bảng thủ công **chưa xác minh**.
- Lượt 27/10 tối: TOTP trong app đạt trên project test (emulator, backend loopback bật `ADMIN_REQUIRE_MFA`): aal1 → màn TOTP → mã sai bị từ chối → challenge mới → mã đúng → aal2 → `/admin/me` 200 → menu super_admin ([báo cáo kèm lịch sử mọi lượt chạy](eval/gd9b_mfa_android_test.json)). Đã sửa lỗi app: gọi lại `/admin/me` sau khi nhập mã dùng kết nối keep-alive server đã đóng, client admin không gửi lại nên hiện "Kết nối bị gián đoạn". Nay `IdempotentRetryInterceptor` gửi lại **một lần, chỉ GET** khi kết nối bị đứt (không cho timeout, call đã hủy, thao tác ghi); `AdminHttpRetryTest` tái hiện lỗi trước khi sửa. Sau sửa: unit 120/120, lint 0 lỗi, backend offline 310/310; APK Render production đã cài lại. Hai lượt thất bại sau sửa do mạng tới Supabase test chập chờn (backend 503, app hiện lỗi + Thử lại đúng thiết kế), được ghi trong báo cáo.
- 21:31: `AdminScenariosTest` (9) + `AdminScreensTest` (7) đạt 16/16 trên emulator, **dữ liệu giả** (chuyển mục, lỗi mạng/thử lại, CSV xác nhận/khóa idempotency khi thử lại, CSV lỗi/quá cỡ, nền, mất quyền khi ở nền, idle timeout, process death, hết phiên). Lượt đầu phát hiện NPE ở chi tiết người dùng khi `is_locked` thiếu; đã sửa app đọc boolean an toàn (thiếu trạng thái thì không hiện nút khóa) và fixture trả đúng 6 trường. Unit 121/121. Không thay thế thử với Supabase thật.
- Script ngoài repo `admin_totp.ps1`: thử trên project test xác nhận token sao chép khi trả lời `y` là token aal2 (`/admin/me` 200); 403 `MFA_REQUIRED` trong Swagger chỉ xảy ra với token aal1. Script nay đọc lại clipboard, từ chối nếu không phải aal2, nhắc Logout ô Authorize trước khi dán và không thêm `Bearer `; thông báo mã sai không còn bị nuốt.
- `AdminLiveAccountsTest` bổ sung kiểm tra cổng và menu trong app bằng 5 phiên Supabase thật do script tạo; chỉ chạy khi script cung cấp fixture tạm và backend loopback, không đọc tài khoản cá nhân.

## Xác thực TOTP của super_admin trong app

Production bật `ADMIN_REQUIRE_MFA`, nên `/admin/me` trả **403 `MFA_REQUIRED`** cho super_admin có phiên aal1 (chỉ đăng nhập mật khẩu). Support và content_admin không bị yêu cầu (đúng `backend/app/api/admin_deps.py`).

- `MeFragment` hiện mục **Quản trị** khi server trả 200 có quyền admin, hoặc 403 `MFA_REQUIRED`; mọi lỗi khác ẩn mục này. Không đọc vai trò từ bộ nhớ máy.
- `AdminMfaActivity` (FLAG_SECURE, không hiển thị dữ liệu quản trị) gọi Supabase Auth: `GET /auth/v1/user` để lấy factor TOTP đã xác minh, `POST /auth/v1/factors/{id}/challenge`, `POST .../verify`. Client chỉ gửi **publishable key** (`apikey`) và access token của chính người dùng; không có secret/service_role key trong APK. Gradle chặn build nếu khóa bắt đầu bằng `sb_secret_`.
- Mã sai: báo lỗi, xóa ô nhập, lần sau tạo challenge mới. Challenge hết hạn (theo `expires_at` hoặc server báo): tạo lại **một lần** rồi gửi lại cùng mã. Nút **Lấy mã mới** tạo challenge mới. 429 báo đợi vài phút.
- Thành công: token aal2 lưu bằng `SessionManager.saveRefreshedSession`, không khôi phục phiên nếu người dùng đã đăng xuất giữa chừng. Refresh sau đó giữ aal2 vì Supabase giữ mức xác thực của phiên. Sau đó mở `AdminActivity`, nơi `/admin/me` được gọi lại; chỉ 200 mới hiện nội dung.
- `BaseAdminActivity` chuyển 403 `MFA_REQUIRED` sang màn TOTP; 403 khác vẫn báo không đủ quyền và về màn người dùng.
- Đăng ký TOTP lần đầu ngoài phạm vi đợt này: dùng script `admin_totp.ps1 -Mode enroll` (ngoài repo).
- Cấu hình trong `local.properties` (Git bỏ qua): `nutrisnap.supabasePublishableKey=sb_publishable_...`, tùy chọn `nutrisnap.supabaseUrl`. Thiếu khóa thì màn TOTP báo chưa cấu hình, không gọi mạng.
- Kiểm thử tự động: `AdminMfaViewModelTest` (12 test, repository giả; chưa thay cho thử TOTP thật: thành công, mã sai, hết hạn từ server/cục bộ, không lặp vô hạn, lấy mã mới, định dạng, chưa đăng ký, phiên đã kết thúc, 401, ánh xạ lỗi Supabase, chưa cấu hình).

## Thứ tự file và kiến trúc

1. `data/remote/admin/AdminApi.java`, `AdminModels.java`: hợp đồng `/admin/me`, quyền, danh sách, chi tiết, ghi dữ liệu, CSV. Các phản hồi món/audit dùng `JsonObject` để giữ đúng trường của backend, không suy diễn mô hình có dữ liệu riêng tư.
2. `AdminRepository.java`, `AdminMemory.java`, `AdminFoodForm.java`: gọi mạng, chặn phản hồi từ phiên đã xóa, giữ dữ liệu chỉ trong RAM, kiểm tra form.
3. `ApiClient.java`, `ServiceLocator.java`, `SessionManager.java`, `TokenAuthenticator.java`, `AuthRepository.java`: client admin không log URL/body/header, timeout Render; xóa RAM khi logout/expire; refresh đến muộn không làm sống lại phiên đã xóa.
4. `viewmodel/admin/AdminGateViewModel.java`, `AdminListViewModel.java`, `AdminFoodViewModel.java`: cổng quyền, bộ lọc/trang, thống kê, chi tiết, draft form, preview và commit. Không lưu PII/role/preview token vào SavedStateHandle/Bundle.
5. `ui/admin/BaseAdminActivity.java`, `AdminViews.java`, `AdminActivity.java`, `FoodEditorActivity.java`; `res/layout/activity_admin.xml`, `res/values/admin.xml`: bảo vệ chung, các màn hình và thành phần Material.
6. `ui/main/MainShellActivity.java`, `ui/profile/MeFragment.java`, `res/layout/fragment_me.xml`, `AndroidManifest.xml`: mục **Hồ sơ → Quản trị**, gọi lại `/admin/me` khi về foreground, Activity admin không exported.
7. `app/src/test/.../admin/AdminViewModelsTest.java`, `app/src/androidTest/.../AdminScreensTest.java`, `backend/tests_live/test_gd9a_admin_live.py`, `backend/scripts/check_gd9b_http.py`: unit, UI và HTTP thật.
8. Tài liệu này, báo cáo `docs/eval/gd9b_*`, và [mã đầy đủ từng file](gd9b_ma_nguon.md). Script `backend/scripts/export_gd9b_sources.py` tạo lại bản mã; bao gồm manifest và dependencies dù không phải thêm thư viện.

Điều hướng dùng Activity/Intent như cấu trúc sẵn có, không thêm một hệ thống Navigation Component song song. Quản trị nằm riêng trong `ui.admin`, `viewmodel.admin`, `data.remote.admin`.

## Hợp đồng được đối chiếu từ mã backend

| API | Dữ liệu/điều kiện Android sử dụng |
|---|---|
| `GET /admin/me` | `role`, `permissions`; người dùng thường nhận 403 |
| `GET /admin/stats/overview?from=YYYY-MM-DD&to=YYYY-MM-DD` | `total_users`, `new_users`, `scans`, `successful_scans`, `success_rate` (có thể null), `daily`, `top_foods`, `ai_today.used/budget` |
| `GET /admin/foods` | `q`, `category`, `status`, `is_deleted`, `page_size=20`, `offset`; kết quả `items`, `total` |
| `GET /admin/foods/{id}` | Chi tiết món và `aliases:[{id,alias}]` |
| `POST/PUT /admin/foods[/{id}]` | `FoodWrite` trong `backend/app/schemas/admin.py`; trả `food`, `warnings`, `duplicates` |
| `DELETE /admin/foods/{id}`, `POST .../restore` | Xóa mềm/khôi phục, có xác nhận đối tượng |
| `POST .../aliases`, `DELETE .../aliases/{alias_id}` | Thêm/xóa alias, xóa có xác nhận |
| `POST /admin/foods/import/preview` | Multipart `file`, CSV tối đa 2 MiB / 1.000 dòng; `rows[].line/code/action/errors/warnings/duplicates`, `can_commit`, `preview_token`, `expires_in=900`; action là `add/update/error` |
| `POST /admin/foods/import/commit` | Token preview và UUID idempotency; chỉ gọi khi người dùng xác nhận. Thử lại lỗi mạng dùng cùng UUID |
| `GET /admin/users`, `GET /admin/users/{id}` | Chỉ `id,display_name,email,role,is_locked,created_at`; không ảnh/chat/bữa ăn/sức khỏe |
| `PUT /admin/users/{id}/lock` | `is_locked`, `reason` dài 5–500; support xử lý user, super_admin theo bảo vệ backend |
| `PUT /admin/users/{id}/role` | `role`, `reason` dài 5–500; chỉ super_admin |
| `GET /admin/audit-logs` | Lọc `actor_id/action/entity/from/to`, trang `items/total`; so sánh `before/after` theo từng khóa; không có API UI sửa/xóa |

`ai_today.budget` hiện là **số yêu cầu AI**, không có trường chi phí tiền. Android hiển thị đúng đơn vị này; nếu cần ngân sách tiền phải bổ sung hợp đồng server. Preview trả mã món và số dòng, không có tên món riêng; app không tự bịa trường tên. Server phân tích số dòng CSV, kể cả dòng có nội dung trong dấu ngoặc kép; app không đếm bằng số ký tự xuống dòng.

## Chạy và kiểm tra

Tại thư mục gốc, dùng PowerShell:

```powershell
.\gradlew.bat assembleDebug testDebugUnitTest lintDebug
.\gradlew.bat connectedDebugAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=com.example.nutrisnap.AdminScreensTest'
```

Để thử backend 9A local trên emulator, dùng môi trường test đã có migration 12, giữ cấu hình trong file `.env.*` bị Git bỏ qua. Không dùng khóa production và không nới `ADMIN_REQUIRE_MFA` trên production. Tùy chọn `ADMIN_REQUIRE_MFA=false` chỉ dành bộ RBAC test; backend vẫn có test MFA riêng.

```powershell
adb reverse tcp:8000 tcp:8000
.\gradlew.bat assembleDebug '-PnutrisnapDebugBaseUrl=http://127.0.0.1:8000/'
```

Khởi động backend từ `backend/` bằng `python -m uvicorn app.main:app --reload` sau khi nạp cấu hình test vào tiến trình. Bản debug có network-security config cho loopback; release dùng HTTPS Render. Khi đã thử local xong, build lại không truyền `nutrisnapDebugBaseUrl` trước khi phát APK dùng Render.

Chạy lại backend (đường dẫn Python tùy môi trường):

```powershell
cd backend
.\.venv\Scripts\python.exe -m pytest tests -q
.\.venv\Scripts\python.exe scripts/accept_gd9a.py --live --test-project --env-file .env.gd9a-test --sql-evidence ../docs/eval/gd9a_supabase_sql_acceptance.json
.\.venv\Scripts\python.exe scripts/check_gd9b_http.py --env-file .env.gd9a-test
.\.venv\Scripts\python.exe scripts/check_gd9b_http.py --env-file .env.gd9a-test --android-tests
```

Evidence SQL chỉ hợp lệ trong 72 giờ và phải khớp SHA-256 migration/test cùng project. Khi hết hạn phải thực sự chạy lại SQL suite; không sửa thời gian báo cáo để vượt kiểm tra. Token test hết hạn phải đăng nhập lại qua quy trình test, không đưa token vào Git. Script curl tự mở FastAPI trên loopback, tạo/xóa fixture, giữ nguyên audit của các thao tác theo quy tắc 9A.

Build debug với `nutrisnapDebugBaseUrl` bắt buộc kèm `nutrisnapDebugSupabaseUrl` và `nutrisnapDebugSupabasePublishableKey` của project test (Gradle chặn URL production và khóa không phải publishable), để bước TOTP gọi cùng project với backend thử. Hai script dưới tự truyền qua biến môi trường `ORG_GRADLE_PROJECT_*`.

```powershell
.\.venv\Scripts\python.exe scripts/check_gd9b_mfa_android.py --env-file .env.gd9a-test
```

Script TOTP Android tạo super_admin tạm có TOTP, build/cài APK thử, điều khiển giao diện thật bằng `adb`/uiautomator, rồi xóa tài khoản và `pm clear` app. Báo cáo không chứa mật khẩu/token/khóa; ô nhập không được ghi vào phần chẩn đoán.

Tùy chọn `--android-tests` cần `adb` và emulator đã khởi động. Script giữ 5 tài khoản fixture đến khi test app xong, truyền phiên bằng file tạm bị Git bỏ qua và file shell trên emulator, rồi xóa cả hai và tài khoản. Sau lượt này, build lại `assembleDebug` **không truyền backend override** để APK giao lại dùng Render. Đây là test cổng/menu bằng phiên thật, không thay thế toàn bộ thao tác thủ công CSV/khóa/alias trong bảng dưới.

## Bảng thử thủ công (5 tài khoản giả)

| Tài khoản | Vai trò | Cổng Quản trị | Tổng quan | Món/CSV | Người dùng | Đổi vai trò | Audit |
|---|---|---|---|---|---|---|---|
| Admin 1 | super_admin | Có | Có | Có | Có | Có, lý do bắt buộc | Có, chỉ đọc |
| Admin 2 | content_admin | Có | Có | Có | Ẩn / API 403 | Ẩn / API 403 | Ẩn / API 403 |
| Admin 3 | support | Có | Có | Ẩn / API 403 | Có; không xử lý admin | Ẩn / API 403 | Ẩn / API 403 |
| User 1 | user | Ẩn | API 403 | API 403 | API 403 | API 403 | API 403 |
| User 2 | user | Ẩn | API 403 | API 403 | API 403 | API 403 | API 403 |

1. Đăng nhập lần lượt bằng 5 tài khoản dữ liệu giả. Mở Hồ sơ, kiểm tra menu, thử cả đổi quyền từ backend khi app đang ở nền. Trở lại app phải ẩn quyền cũ trong lúc gọi lại `/admin/me`.
2. Tổng quan: chuyển 7/30 ngày; đối chiếu Swagger. Thẻ không tự tính tổng, biểu đồ lấy `daily[].scans`; tỷ lệ null phải hiển thị chưa có lượt quét. Ngân sách ghi rõ số yêu cầu.
3. Món: tìm “pho” thay “phở”, lọc nhóm/trạng thái/đã xóa; đổi trang; mở món, sửa dinh dưỡng, nhập giá trị âm/NaN/tổng macro quá 100,5; xác nhận cảnh báo kcal server. Tạo tên `<b>Món thử</b>` phải hiện nguyên chữ, không in đậm/không thành link.
4. Món: thêm alias, xóa alias có xác nhận, xóa mềm và tìm ở bộ lọc đã xóa, khôi phục; đối chiếu audit bằng super_admin. Form giữ draft khi xoay; hộp thoại xác nhận đóng khi rời màn hình, không tự thực hiện thao tác.
5. CSV: chọn bằng trình chọn file hệ thống; thử >2 MiB, >1.000 dòng, thiếu cột, trùng mã, cảnh báo kcal, ký tự HTML. Preview chỉ hiển thị, đối chiếu database chưa ghi. Tìm/lọc `add/update/error/warning`, xác nhận nhập toàn bộ các dòng preview (kể cả đang bị bộ lọc ẩn). Thử hủy, preview hết 15 phút, mất mạng lúc commit và bấm thử lại; không ghi trùng.
6. Người dùng: tìm/lọc vai trò và trạng thái khóa; mở chi tiết, chỉ thấy 6 trường tối thiểu. Khóa/mở khóa cần lý do 5–500 ký tự. Đổi vai trò chỉ hiện với super_admin. Thử tự khóa, hạ admin cuối cùng và support khóa admin; server phải chặn.
7. Audit: lọc actor/action/entity/thời gian ISO có múi giờ; đổi trang; đọc từng trường trước/sau, kiểm tra không có nút sửa/xóa. Kiểm tra các thao tác ghi ở bước 3–6 có audit tương ứng.
8. Trong admin thử chụp màn hình và xem Recents; phải bị bảo vệ. Để yên 10 phút, kể cả để app nền, trở lại phải đăng nhập lại. Đổi `admin_idle_minutes` trong `res/values/admin.xml` để rút ngắn khi kiểm thử. Tương tác trong hộp thoại cũng gia hạn thời gian. Sau khi tiến trình bị hủy, mở admin bằng token lưu sẵn cũng yêu cầu đăng nhập lại.
9. Đăng xuất, đăng nhập tài khoản khác: không được thấy trang/draft/preview của tài khoản cũ. Mất quyền giữa lúc gọi món/users/audit: 403 thông báo rồi quay về phần người dùng, xóa RAM admin.
10. Tắt mạng/Render ngủ: có thông báo đang tải/khởi động, lỗi và nút thử lại; không treo luồng UI. Không tự lặp thao tác ghi có thể đã được xử lý.

## Giải thích để bảo vệ

- **Vì sao backend phải kiểm quyền?** APK chứa mã menu và địa chỉ API; người dùng có thể bỏ qua giao diện bằng curl. `/admin/*` kiểm quyền từ `profiles.role` ở backend và RPC SQL kiểm lại actor/quyền. Vai trò không lấy từ form đăng ký hay cờ lưu trên máy.
- **403:** cổng trên app thường coi là không có menu. Trong khu admin, mọi kết quả 403 đóng khu quản trị, xóa RAM, báo không đủ quyền và về MainShell. 401 không khắc phục được đưa về đăng nhập.
- **FLAG_SECURE:** đặt ngay khi tạo mọi Activity admin, bảo vệ cả món/audit lẫn người dùng. Dữ liệu và form không được tự lưu vào trạng thái Activity; các hộp thoại nhạy cảm đóng khi pause. Đây là bảo vệ bổ sung cho màn hình, không thay thế quyền server.
- **Khóa không hoạt động:** dùng đồng hồ đơn điệu `elapsedRealtime`, so với lần tương tác cuối, kiểm tra trước khi gia hạn và khi resume. Quá hạn xóa phiên token và RAM, yêu cầu đăng nhập thật; auto refresh không mở khóa. Mốc 10 phút nằm trong resource cấu hình, không phải quyền truy cập. Trạng thái xác thực admin chỉ sống trong RAM, mất tiến trình yêu cầu đăng nhập lại.
- **Không lưu admin role:** Access chỉ ở LiveData trong RAM và bị thay bằng loading khi gọi lại server. `loginVerified` chỉ là điều kiện yêu cầu đăng nhập lại; nó không chứa vai trò và không cấp quyền nếu `/admin/me` từ chối.
- **Đăng ký không gửi role:** kiểm tra `AuthModels.RegisterRequest`, `AuthRepository.register`, `RegisterActivity`; trường gửi chỉ là email/password/accepted_terms/display_name. Có unit test JSON xác nhận không có `role` hoặc `permissions`.
- **Sao lưu/log:** `allowBackup=false`; backup/data extraction rules loại toàn bộ vùng lưu. Client admin tách khỏi logging interceptor thường vì query URL có thể chứa email. Không tạo file cache PII/CSV preview, không ghi token/PII vào báo cáo.

## Checklist nghiệm thu

- [x] Hai người dùng thường bị 403 khi gọi trực tiếp mọi endpoint admin trong bộ live và curl.
- [x] Hai người dùng thường không thể tự nâng quyền qua PostgREST, API `/me`, RPC đặc quyền.
- [x] Backend kiểm lại role từ server cho JWT cũ, audit và bảo vệ admin cuối cùng.
- [x] Unit test cổng có quyền/không quyền/403, ánh xạ menu, danh sách foods/users loading/rỗng/lỗi/thành công, phản hồi cũ và CSV preview/commit.
- [x] Code đăng ký và JSON không có vai trò; không thêm bí mật admin thật vào source.
- [x] Test UI cổng/menu/FLAG_SECURE/xoay/403/hộp thoại khóa bằng repository giả (`AdminScreensTest` 7/7, 27/10).
- [x] TOTP super_admin trong app trên project test: aal1 → mã sai bị từ chối → Lấy mã mới → mã đúng → aal2 → `/admin/me` 200 → nội dung admin ([báo cáo](eval/gd9b_mfa_android_test.json), 27/10).
- [x] Xác minh TOTP super_admin trong app với Supabase production qua Render: sinh viên tự nhập mật khẩu và mã, app vào Tổng quan với đủ 4 mục (28/10, Claude quan sát).
- [ ] Hoàn tất bảng thao tác thủ công trên đủ 5 tài khoản trong app nối backend 9A đã triển khai, kèm ảnh UI phù hợp chính sách FLAG_SECURE.
- [ ] Thử SAF với nhiều CSV thật, xác nhận toàn bộ before/after và audit sau từng thao tác ghi.
- [ ] Thử nền/timeout 10 phút, process death, Recents, mạng yếu và Render ngủ trên thiết bị thực.
- [ ] Triển khai đúng backend 9A lên Render theo quy trình 9A rồi kiểm tra lại hợp đồng; chỉ nghiệm thu Đợt 2 sau khi Đợt 1 được duyệt. (Render đã chạy `37adc96` và hợp đồng verified ngày 27/10, nhưng chưa kiểm tra lại từ app Android nên ô này chưa đánh dấu.)

Các ô thủ công chưa đánh dấu không được suy ra là đạt từ unit test hoặc test UI với repository giả.
