# 7. Giai đoạn 4: Tài khoản và hồ sơ trên Android

Bàn giao theo mục 12: app đăng ký, đăng nhập, lưu hồ sơ, hiện mục tiêu calo.
Nghiệm thu: đăng ký tài khoản mới, nhập hồ sơ, con số BMR/TDEE khớp tính tay.

## 7.1. Endpoint bổ sung ở backend

Backend GĐ2 chưa có API tài khoản, nên GĐ4 bổ sung (app chỉ nói chuyện với backend, không giữ khóa Supabase nào):

| Endpoint | Chức năng | Lỗi có thể trả |
|---|---|---|
| `POST /auth/register` | Đăng ký (U01); `requires_email_confirmation` = true nếu dự án bật xác nhận email | 409 `EMAIL_TAKEN`, 422 `VALIDATION_ERROR` / `WEAK_PASSWORD`, 429 `RATE_LIMITED` |
| `POST /auth/login` | Đăng nhập, trả token + `profile_completed` | 401 `INVALID_CREDENTIALS`, 403 `ACCOUNT_LOCKED` / `EMAIL_NOT_CONFIRMED`, 429 |
| `POST /auth/refresh` | Làm mới access token | 401 `REFRESH_INVALID` |
| `POST /auth/forgot` | Gửi mã xác nhận qua email (luôn trả cùng thông báo, không lộ email có tồn tại hay không) | 429 |
| `POST /auth/reset` | Mã trong email (6–10 chữ số) + mật khẩu mới | 400 `INVALID_CODE` |
| `POST /auth/logout` | Thu hồi refresh token của phiên | |
| `POST /auth/change-password` | Đổi mật khẩu, kiểm tra mật khẩu cũ (U05) | 400 `WRONG_PASSWORD`, 422 `SAME_PASSWORD` |
| `GET /me` | Hồ sơ + mục tiêu đang dùng + `profile_completed` | |
| `PUT /me` | Cập nhật hồ sơ (chỉ trường gửi lên; `role`, `is_locked` bị bỏ qua) | 422 |
| `PUT /me/goal` | Lưu mục tiêu mới, giữ lịch sử mục tiêu cũ | 422 `KCAL_TOO_LOW`, `GOAL_NOT_ALLOWED` |

`PUT /me/goal` **kiểm tra an toàn lại ở server** (không tin hoàn toàn vào app): không cho đặt mục tiêu
giảm cân với người dưới 18 tuổi / mang thai / có bệnh lý (BR10), không cho calo dưới mức tối thiểu
trong `app_settings` (BR08), giảm cân thì cân nặng mục tiêu phải nhỏ hơn hiện tại.

## 7.2. Cấu trúc app (MVVM)

```
com.example.nutrisnap
├── NutriSnapApp, ServiceLocator      Khởi tạo, giữ các đối tượng dùng chung
├── data
│   ├── SessionManager                Lưu / xóa phiên, phát sự kiện "phiên hết hạn"
│   ├── local/TokenStore              Lưu token mã hóa AES-GCM bằng khóa Android Keystore
│   ├── model/                        TokenResponse, AuthModels, ProfileModels (DTO)
│   ├── remote/
│   │   ├── ApiService                Khai báo API (Retrofit)
│   │   ├── ApiClient                 Retrofit + OkHttp, Gson snake_case, timeout dài
│   │   ├── AuthInterceptor           Gắn "Authorization: Bearer <token>"
│   │   ├── TokenAuthenticator        401 -> làm mới token -> gửi lại request
│   │   ├── RetryInterceptor          Thử lại khi Render đang khởi động (502/503/504)
│   │   ├── ApiCall, ApiError         Chạy Call, chuẩn hóa lỗi + thông báo tiếng Việt
│   └── repository/                   AuthRepository, ProfileRepository
├── viewmodel/                        AuthViewModel, SplashViewModel, ProfileSetupViewModel, ProfileViewModel
├── ui/
│   ├── common/                       EdgeToEdgeActivity, BaseActivity, SlowServerNotice, Navigator
│   ├── SplashActivity                Màn khởi động: đăng nhập chưa? hồ sơ đủ chưa?
│   ├── auth/                         Login, Register, ForgotPassword
│   ├── profile/                      ProfileSetup (U03-U04), Profile (U05)
│   └── main/                         MainShellActivity + HomeFragment
└── utils/                            Resource, Event, Validators, CalorieCalculator
```

**Luồng MVVM:** Activity chỉ hiển thị và chuyển thao tác cho ViewModel → ViewModel kiểm tra đầu vào,
gọi Repository → Repository gọi API (Retrofit, luồng nền) → kết quả dạng `Resource` (LOADING / SUCCESS / ERROR)
đặt vào `LiveData` → Activity quan sát và cập nhật giao diện.
ViewModel sống qua lần xoay màn hình nên kết quả và trạng thái đang tải không mất.

**Điều hướng:**

```
SplashActivity ─ chưa có token ──────────────> LoginActivity ─> RegisterActivity / ForgotPasswordActivity
      │ có token: GET /me
      ├─ profile_completed = false ──────────> ProfileSetupActivity ─ lưu ─> MainShellActivity
      └─ profile_completed = true ───────────> MainShellActivity (HomeFragment) ─> ProfileActivity
```

## 7.3. Lưu token an toàn: vì sao không dùng EncryptedSharedPreferences

Tra cứu tài liệu Android (09/10/2026): thư viện `androidx.security:security-crypto`
(EncryptedSharedPreferences, MasterKey) ghi trong release notes 1.1.0-alpha07 (04/2025):
*"Deprecated all APIs in favour of existing platform APIs and direct use of Android Keystore."*

Vì vậy `TokenStore` dùng trực tiếp Android Keystore:

1. Tạo khóa AES-256 **trong Keystore** (`KeyGenParameterSpec`, `BLOCK_MODE_GCM`). Khóa không bao giờ rời
   Keystore (phần cứng bảo mật nếu máy có), kể cả app cũng không đọc được giá trị khóa.
2. Mã hóa token bằng AES/GCM (vừa bí mật vừa phát hiện bị sửa); IV ngẫu nhiên mỗi lần;
   lưu `Base64(IV + bản mã)` trong SharedPreferences `secure_session`.
3. Giải mã lỗi (khóa bị vô hiệu sau khi khôi phục máy...) → xóa phiên, coi như chưa đăng nhập.
4. File phiên bị loại khỏi sao lưu (`backup_rules.xml`, `data_extraction_rules.xml`).

Đã kiểm tra trên emulator: file `secure_session.xml` chỉ chứa chuỗi Base64 đã mã hóa, không có token thô.

## 7.4. Luồng token

```
Đăng nhập ─> lưu access_token (1 giờ) + refresh_token (mã hóa)
Mỗi request ─> AuthInterceptor gắn Bearer access_token
Server trả 401 ─> TokenAuthenticator (synchronized, chỉ làm mới 1 lần dù nhiều request cùng lỗi):
      ├─ luồng khác đã làm mới -> dùng token mới, gửi lại
      ├─ POST /auth/refresh thành công -> lưu token mới, gửi lại request cũ (người dùng không biết)
      ├─ refresh 401/403 (hết hạn, đã đăng xuất, bị khóa) -> xóa phiên -> BaseActivity đưa về Đăng nhập
      └─ lỗi mạng / 5xx -> giữ phiên, màn hình hiện lỗi để thử lại
Đăng xuất ─> POST /auth/logout (thu hồi refresh token ở server) -> xóa token trong máy
```

Không ghi log mật khẩu / token: log HTTP chỉ ở bản debug, mức BASIC (dòng "POST /auth/login 200"),
che header `Authorization`.

## 7.5. Xử lý máy chủ Render "ngủ" và lỗi mạng

| Tình huống | App xử lý |
|---|---|
| Lần gọi đầu chậm | Timeout kết nối 30 s, đọc 60 s, tổng 150 s; màn đăng nhập gọi `/health` ngay khi mở để đánh thức máy chủ |
| Chờ quá 5 giây | Hiện "Máy chủ đang khởi động, vui lòng chờ…" (`SlowServerNotice`) |
| Render trả 502/503/504 (HTML) | `RetryInterceptor` tự thử lại 2 lần (chờ 3 s, 6 s); an toàn kể cả với POST vì request chưa tới ứng dụng |
| Backend tự trả 503 (JSON) | Lỗi thật, không thử lại, hiện thông báo |
| Mất mạng | "Không có kết nối mạng…", nút Thử lại; app không bị đóng |
| Bấm nhiều lần | Nút bị khóa khi đang tải; ViewModel bỏ qua yêu cầu khi đang có yêu cầu chạy |

## 7.6. CalorieCalculator và cách tự tính tay

```
BMI  = cân nặng (kg) / chiều cao (m)²                        WHO: <18,5 thiếu cân · <25 bình thường · <30 thừa cân · ≥30 béo phì
BMR  = 10 × W + 6,25 × H − 5 × A + 5     (nam)               Mifflin-St Jeor, W kg, H cm, A tuổi
BMR  = 10 × W + 6,25 × H − 5 × A − 161   (nữ)
TDEE = BMR × hệ số   (1,2 · 1,375 · 1,55 · 1,725 · 1,9)
Mục tiêu: giảm = TDEE − min(tốc độ × 7700 / 7, 750) · duy trì = TDEE · tăng cân = TDEE + 300 · tăng cơ = TDEE + 250
Sàn an toàn = max(1200 nữ / 1500 nam, BMR)
Macro: gram = kcal × % / 4 (protein, carb) hoặc / 9 (fat); % theo mục tiêu (giảm 30/40/30 ...)
Nước = 35 ml × kg, làm tròn 50 ml
```

**Cách tự tính để đối chiếu** (ví dụ nam, 26 tuổi, 170 cm, 65 kg, vận động vừa, giảm 0,5 kg/tuần, đã thử trên emulator):

| Bước | Phép tính | Kết quả | App hiển thị |
|---|---|---|---|
| BMR | 10×65 + 6,25×170 − 5×26 + 5 = 650 + 1062,5 − 130 + 5 | 1587,5 | 1.588 |
| TDEE | 1587,5 × 1,55 | 2460,6 | 2.461 |
| Thâm hụt | 0,5 × 7700 / 7 | 550 | |
| Mục tiêu | 2460,6 − 550 = 1910,6 (≥ 1500, ≥ BMR) | 1911 | 1.911 kcal/ngày |
| Protein | 1911 × 0,30 / 4 | 143 | 143 g |
| Carb | 1911 × 0,40 / 4 | 191 | 191 g |
| Fat | 1911 × 0,30 / 9 | 64 | 64 g |
| Nước | 35 × 65 = 2275 → làm tròn 50 | 2300 | 2.300 ml |

**Unit test** (`app/src/test/.../CalorieCalculatorTest.java`, 14 test, mỗi test ghi phép tính tay trong chú thích):
ví dụ chuẩn của tài liệu; nữ chạm mức tối thiểu 1200; sàn bằng BMR (nam 100 kg); nữ duy trì; nam tăng cân;
nam tăng cơ + chia macro; biên BMI; biên tuổi quanh sinh nhật; quy tắc BR10; cảnh báo; làm tròn nước;
3 trường hợp đầu vào sai. Một chuyện có thật khi viết test: test "nam tăng cân" ban đầu FAIL vì phép
tính tay sai (ghi 1598,75 thay vì 1588,75); code đúng, test bắt được lỗi tính tay.

## 7.7. Thiết lập trên Supabase (bắt buộc trước khi thử đăng ký / quên mật khẩu)

**1. Tắt "Confirm email" khi phát triển và demo.** Authentication > **Sign In / Providers** > phần
**User Signups** (phía trên danh sách nhà cung cấp) > tắt *Confirm email* > **Save changes**.
(Ô này không nằm trong khung cài đặt "Email" của nhà cung cấp.)
Lý do: email gửi tới địa chỉ thử bị trả về làm giảm uy tín gửi thư; dịch vụ email mặc định còn giới hạn
vài email mỗi giờ. App vẫn hỗ trợ cả hai chế độ (`requires_email_confirmation`).

**2. Cấu hình SMTP riêng bằng Gmail (miễn phí).** Gói Free dùng máy chủ email mặc định thì **không sửa được
mẫu email** và chỉ gửi được vài email mỗi giờ. Với SMTP Gmail: khoảng 500 email/ngày, sửa được mẫu.

a) Tạo App Password cho Gmail: https://myaccount.google.com > *Security* > bật **2-Step Verification**
   > tìm **App passwords** > tên ứng dụng `Supabase NutriSnap` > *Create* > copy mật khẩu 16 ký tự
   (chỉ hiện một lần, không gửi cho ai, không lưu vào repo).

b) Supabase > Authentication > **Emails** > tab **SMTP Settings** > bật *Enable custom SMTP*:

| Ô | Giá trị |
|---|---|
| Sender email | địa chỉ Gmail của bạn |
| Sender name | `NutriSnap` |
| Host | `smtp.gmail.com` |
| Port | `465` |
| Username | địa chỉ Gmail của bạn |
| Password | App Password 16 ký tự (bỏ khoảng trắng) |
| Minimum interval between emails | `60` giây (mặc định) |

c) Authentication > **Rate Limits**: sau khi có SMTP riêng, có thể tăng *Rate limit for sending emails*
   (ví dụ 30/giờ) cho buổi demo.

**3. Sửa mẫu email đặt lại mật khẩu để gửi mã số.** Authentication > Emails > Templates > **Reset password**
> chế độ **Source**, thay nội dung bằng:

```html
<h2>Đặt lại mật khẩu NutriSnap</h2>
<p>Mã xác nhận của bạn là:</p>
<h1 style="letter-spacing: 6px">{{ .Token }}</h1>
<p>Nhập mã này trong ứng dụng NutriSnap. Mã có hiệu lực trong 1 giờ.</p>
<p>Nếu bạn không yêu cầu đặt lại mật khẩu, hãy bỏ qua email này.</p>
```

Độ dài mã theo ô **Email OTP length** (Sign In / Providers > Email); app và backend chấp nhận 6–10 chữ số.

## 7.8. Cách chạy và kiểm tra

**Backend** (đã triển khai trên Render, không cần làm gì). Kiểm thử:
```powershell
cd D:\NutriSnap\backend
.venv\Scripts\python -m pytest -q                                   # 85 passed
.venv\Scripts\python scripts\auth_e2e_check.py --backend-url https://nutrisnap-api-7oc3.onrender.com
```

**App trên emulator:**
1. Android Studio > mở `D:\NutriSnap` > chờ Gradle sync.
2. Device Manager > chạy **Pixel_8** > bấm **Run 'app'** (Shift + F10).
3. Unit test: chuột phải `app/src/test/java` > *Run 'Tests in ...'* hoặc `gradlew :app:testDebugUnitTest`.

Lưu ý khi gõ trên emulator: nếu Gboard đang bật tiếng Việt kiểu Telex, chữ "ex" trong "example" sẽ bị
đổi thành "ẽ". Chuyển Gboard sang tiếng Anh (phím quả địa cầu) khi gõ email.

**Kiểm tra từng màn hình:**

| Màn hình | Thử | Mong đợi |
|---|---|---|
| Đăng ký | Email sai định dạng / mật khẩu yếu / xác nhận không khớp / không tích điều khoản | Lỗi hiện dưới đúng ô |
| Đăng ký | Email đã dùng | "Email này đã được dùng để đăng ký…" |
| Đăng ký | Hợp lệ | Chuyển sang Thiết lập hồ sơ |
| Đăng nhập | Sai mật khẩu | "Email hoặc mật khẩu không đúng." |
| Đăng nhập | Đúng, đã có hồ sơ | Vào thẳng trang chủ |
| Quên mật khẩu | Nhập email → Gửi mã → nhập mã trong email + mật khẩu mới | "Đã đặt lại mật khẩu…", đăng nhập bằng mật khẩu mới |
| Thiết lập hồ sơ | Nhập đủ thông tin | Thẻ "Chỉ số của bạn" cập nhật ngay khi sửa từng ô |
| Thiết lập hồ sơ | Ngày sinh dưới 18 tuổi hoặc tích "mang thai" | Chip "Giảm cân" bị khóa + cảnh báo |
| Thiết lập hồ sơ | Kéo tốc độ lên 0,75 | Cảnh báo "giảm khá nhanh" |
| Hồ sơ | Đổi mật khẩu (sai mật khẩu cũ / đúng) | "Mật khẩu hiện tại không đúng." / "Đã đổi mật khẩu" |
| Hồ sơ | Đăng xuất | Về màn đăng nhập |
| Bất kỳ | Bật chế độ máy bay rồi thao tác | Thông báo mất mạng, app không đóng |
| Bất kỳ | Xoay màn hình khi đang nhập | Dữ liệu đang nhập còn nguyên |

## 7.9. Kết quả kiểm thử

| Kiểm thử | Kết quả |
|---|---|
| Backend `pytest` | 85 passed (34 test mới cho /auth và /me) |
| Android unit test | 18 passed (14 CalorieCalculator + 3 Validators + 1 mẫu) |
| Emulator Pixel_8, backend Render thật | Đăng nhập sai báo lỗi đúng; đăng nhập → thiết lập hồ sơ (tên điền sẵn từ trigger) → số liệu khớp tính tay → lưu → trang chủ hiện 1.911 kcal; hồ sơ; đăng xuất → đăng nhập lại vào thẳng trang chủ; tắt app mở lại vẫn đăng nhập; mất mạng hiện lỗi + Thử lại, không crash; xoay màn hình giữ dữ liệu |
| `auth_e2e_check.py` trên Render | 20/20 PASS (đăng ký, đăng nhập sai / đúng, hồ sơ, mục tiêu + lịch sử, refresh, đổi mật khẩu, thu hồi token khi đăng xuất) |
| Lỗi tìm thấy và đã sửa | (1) Tiêu đề bị thanh trạng thái đè trên Android 15 → `EdgeToEdgeActivity` chừa khoảng cho thanh hệ thống và bàn phím; (2) log tiếng Việt lỗi mã hóa trên Windows → đặt UTF-8 cho log; (3) mã OTP của dự án dài 8 số → chấp nhận 6–10 số; (4) đăng ký không nhập tên lưu tên rỗng → không gửi tên rỗng để trigger lấy phần trước @ của email |

## 7.10. Checklist nghiệm thu GĐ4

- [x] Đăng ký tài khoản mới trên app (đã thử trên emulator; CSDL lưu `consent_terms_at`)
- [x] Nhập hồ sơ, con số BMR / TDEE / mục tiêu khớp tính tay (mục 7.6)
- [x] Đăng xuất rồi đăng nhập lại vẫn giữ hồ sơ
- [x] Mất mạng không làm app đóng đột ngột
- [x] Xoay màn hình không mất dữ liệu đang nhập
- [x] Token lưu mã hóa bằng Android Keystore; không có khóa API nào trong app
- [ ] Quên mật khẩu bằng mã trong email (cần SMTP Gmail + sửa mẫu email, mục 7.7, và email thật)

## 7.11. Điểm quan trọng khi bảo vệ

1. **Vì sao app không gọi thẳng Supabase:** app chỉ biết URL backend; mọi khóa nằm ở server. Đổi nhà cung cấp
   đăng nhập sau này chỉ sửa backend, không phải phát hành lại app.
2. **Access token ngắn hạn (1 giờ) + refresh token:** lộ access token thì thiệt hại có giới hạn thời gian;
   refresh token bị thu hồi khi đăng xuất. `TokenAuthenticator` làm mới trong suốt với người dùng.
3. **Keystore thay vì EncryptedSharedPreferences:** thư viện cũ đã bị Google ngừng hỗ trợ; khóa trong Keystore
   không trích xuất được, kể cả khi máy bị root và đọc được file SharedPreferences.
4. **Kiểm tra 2 lớp:** app kiểm tra để phản hồi nhanh; server kiểm tra lại vì app có thể bị sửa đổi
   (ví dụ quy tắc không giảm cân cho người dưới 18 tuổi nằm ở cả `CalorieCalculator` và `PUT /me/goal`).
5. **ViewModel + LiveData + Event:** dữ liệu sống qua xoay màn hình; `Event` đảm bảo chuyển màn hình chỉ xảy ra
   một lần. Cờ `takePrefill()` chỉ điền dữ liệu cũ một lần, không đè lên chữ người dùng đang gõ.
6. **CalorieCalculator thuần Java:** không phụ thuộc Android nên kiểm thử bằng JUnit trên máy tính, chạy trong 1 giây.
