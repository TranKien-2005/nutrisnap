# GĐ9A — Backend admin, Đợt 1

Phạm vi: A01, A12, A04, A03, A02. Nghiệm thu tự động trên Supabase test đạt ngày 27/10 (mục 9); ngày 27/10 đã chạy migration 12 trên Supabase production và deploy commit `37adc96` lên Render ([bằng chứng](eval/gd9a_production_deploy.json)); MFA production đã kiểm chứng; email reset thật đã đến hộp thư, còn thiếu thử mã từ thư admin gửi; hồi quy app mới một phần ([đồng bộ bằng chứng 30/10](eval/gd9_dong_bo_bang_chung.json)). Đợt 2 đã làm sau đó, xem [tài liệu Đợt 2](19_giai_doan_9_dot2.md).
Tài liệu nền: `NutriSnap_TaiLieu_KeHoach.md` mục 8, 10, 11 và `14_giai_doan_8a.md`.

## 1. Ma trận quyền

`GET /admin/me` trả `role` và `permissions`; cùng ma trận được kiểm tra lại trong PostgreSQL cho các RPC nghiệp vụ.

| Chức năng / permission | user | support | content_admin | super_admin |
|---|---|---|---|---|
| Hồ sơ quản trị `admin.me` | — | Có | Có | Có |
| Dashboard `stats.read` | — | Có | Có | Có |
| Danh sách/chi tiết tài khoản tối thiểu `users.read` | — | Có | — | Có |
| Khóa/mở khóa `users.lock` | — | Chỉ tài khoản user | — | Có, trừ tự khóa/last admin |
| Email reset `users.reset_password` | — | Chỉ tài khoản user | — | Có |
| Đổi vai trò `users.role` | — | — | — | Có, trừ last admin |
| Xem món chung `foods.read` | — | — | Có | Có |
| CRUD, alias, ảnh minh họa `foods.write` | — | — | Có | Có |
| Preview/commit `foods.import` | — | — | Có | Có |
| Xuất CSV `foods.export` | — | — | Có | Có |
| Audit `audit.read` | — | — | — | Có |

Đợt 1 không có endpoint xem ảnh bữa ăn, phản hồi nhận diện, hay chat của người khác. Quyền Đợt 2 chưa được cấp ngầm.
Admin vẫn dùng endpoint cá nhân như người dùng bình thường, với RLS của chính mình.

## 2. Các quyết định bảo mật để bảo vệ đồ án

1. **JWT chứng minh danh tính, database quyết định quyền.** Mỗi request đọc `profiles.role/is_locked`, không cache vai trò.
   Dependency ở router ngăn quên kiểm tra đăng nhập; dependency từng route kiểm tra permission. RPC SQL kiểm tra lại role/lock,
   giữ khóa chia sẻ trên dòng actor tới cuối giao dịch. Không tin role từ metadata/JWT.
2. **Chống tự nâng quyền tại database.** Thu hồi quyền UPDATE cả bảng của `authenticated`, cấp lại danh sách cột hồ sơ an toàn.
   Trigger còn chặn thay đổi `role/is_locked/locked_reason/sessions_revoked_before` từ `authenticated/anon` nếu có GRANT nhầm.
   Backend `/me` không ghi các trường đó; giữ cách xử lý trường dư hiện tại để không đổi hợp đồng Android.
3. **Super_admin cuối cùng là tài khoản super_admin còn hoạt động.** Khóa giao dịch chung tuần tự hóa các thao tác bảo mật;
   trigger chặn hạ vai trò, khóa hoặc xóa cuối cùng, kể cả cascade từ `auth.users`. Support không khóa/reset tài khoản admin.
   Không có endpoint xóa người dùng trong Đợt 1.
4. **Thu hồi phiên bằng trạng thái server, miễn phí.** Thêm `profiles.sessions_revoked_before` vì schema cũ chỉ có trạng thái khóa,
   không phân biệt phiên cũ sau mở khóa. Khi khóa và khi chuyển từ khóa sang mở, lưu mốc thu hồi trong cùng transaction với audit.
   Backend và `is_active_user()` kiểm tra `session_id` cùng `auth.sessions.created_at`; phiên tạo trước mốc không dùng được nữa,
   kể cả khi refresh tạo JWT mới. Admin còn phải có session thực sự tồn tại. Không UPDATE/DELETE trực tiếp bảng Auth.
   Đây là **thu hồi quyền truy cập của phiên tại NutriSnap**, không tuyên bố đã xóa refresh token ở GoTrue.
   Gọi Auth trực tiếp có thể vẫn đổi được token, nhưng token đó không đọc/ghi dữ liệu NutriSnap được.
   Phiên ký URL ảnh đã cấp không thu hồi tức thời: URL còn hiệu lực tới hết TTL hiện có.
5. **Audit và thay đổi SQL cùng transaction.** Một request ghi gọi một RPC; trigger AFTER ghi before/after, actor, action,
   entity/id, request_id, `created_at`. Audit lỗi làm rollback food/alias/profile/import. Không ghi log bằng request PostgREST riêng sau UPDATE.
   User list/detail cũng ghi log trước khi trả dữ liệu; denial 401/403 được ghi ở exception handler hoặc ngay trong RPC.
   Nếu audit không ghi được, trả 503. Denial trực tiếp PostgREST được Supabase ghi ở log nền tảng;
   PostgreSQL không thể vừa RAISE/rollback vừa giữ audit trong chính transaction bị hủy.
   Script/bảo trì SQL đổi món chung hoặc cột bảo mật hồ sơ cũng có log `db.<bảng>.<thao tác>`, actor NULL (hệ thống);
   thay đổi hồ sơ/món riêng thông thường của user không bị đưa vào audit quản trị.
6. **Audit bất biến.** Thu hồi UPDATE/DELETE/TRUNCATE của service_role và trigger chặn cả owner thông thường.
   Bỏ ngoại lệ sửa actor thành NULL. Bỏ FK `audit_logs.actor_id → profiles` để xóa tài khoản không buộc sửa log;
   giữ UUID actor làm dấu vết, không lưu email/tên/sức khỏe/token/URL ảnh vào audit mới.
   Database owner vẫn có thể thay trigger/schema: đây là ranh giới vận hành, không có cơ chế SQL nào chống chủ DB toàn quyền.
7. **Tối thiểu dữ liệu.** User detail chỉ có id, email, display_name, role, is_locked, created_at.
   Không trả avatar, ngày sinh, cân nặng, ảnh, chat hoặc nhật ký. Lý do bắt buộc của khóa/mở khóa/đổi vai trò/reset
   được lưu trong `after.reason` của audit (chỉ super_admin đọc được), vì nếu không thì lý do mở khóa và đổi vai trò bị mất hoàn toàn.
   Admin không được ghi dữ liệu sức khỏe hay mật khẩu vào ô lý do; ngoài lý do, audit hồ sơ chỉ có role/is_locked.
   Dashboard chỉ tổng hợp, top foods chỉ lấy món chung để không làm lộ tên món riêng.
8. **Storage/email là dịch vụ ngoài transaction PostgreSQL.** Ghi audit ý định trước upload/email, ghi kết quả sau.
   URL ảnh chỉ gắn vào food sau RPC có audit; lỗi SQL thì xóa ảnh vừa upload. Worker chết giữa hai dịch vụ có thể để lại ảnh mồ côi
   nhưng đã có log ý định; không cam kết distributed transaction. Email có thể đã gửi dù ghi log kết quả lỗi; log ý định vẫn còn.

Nguồn xác minh phiên: [Supabase sessions](https://supabase.com/docs/guides/auth/sessions),
[Supabase signout](https://supabase.com/docs/guides/auth/signout). Không dùng `sign_out()` với JWT của actor để đăng xuất nhầm actor
thay cho tài khoản cần khóa. Không dùng tính năng timeout/single-session yêu cầu gói trả phí.

## 3. Migration và triển khai

1. Sao lưu database và xác nhận đã chạy migration 01–11 đúng repo. Dùng project Supabase riêng cho kiểm thử quyền.
2. SQL Editor: chạy `supabase/12_gd9a_admin.sql`. Chạy lại file để kiểm tra idempotent.
3. Nếu chưa có super_admin: đăng ký một tài khoản, rồi chạy bằng SQL Editor:

```sql
update public.profiles set role='super_admin'
where id='<UUID tài khoản của bạn>';
```

Chỉ dùng bước bootstrap bằng SQL Editor; service_role sửa trực tiếp các cột bảo mật bị trigger chặn, phải qua RPC.
4. Backend giữ biến môi trường theo `.env.example`, secret/service_role chỉ ở backend. Chạy migration trước khi deploy code
   vì `load_profile` cần cột mới và đăng nhập dùng bộ đếm SQL. Không cần thêm thư viện runtime.
5. Chạy offline và live như mục 7; kiểm tra `/docs`, rồi mới deploy Render bằng quy trình đang dùng của dự án.

Hoàn tác tính năng: tắt include `admin.router` và `admin.login_router`; chạy `12_gd9a_admin_rollback.sql`.
Giữ code kiểm tra phiên trong `api/deps.py`, `routes/auth.py`, các helper audit/session/rate cần thiết.
Rollback giữ cột mới, audit, kết quả import và các trigger bảo mật; không tự mở lại quyền sửa audit hay tự nâng quyền.
Sau rollback, muốn bật lại admin thì chạy lại migration 12 và khôi phục include router.
Không chạy lại nguyên file `02_rls.sql` sau migration 12: script cũ cấp lại quyền rộng và có CREATE policy một lần.

## 4. MFA TOTP cho super_admin

**TOTP dùng được trên gói Free**, bật mặc định cho Supabase Auth; không cần SMS.
Đây là MFA của tài khoản NutriSnap, khác MFA đăng nhập dashboard Supabase.
Nguồn: [TOTP](https://supabase.com/docs/guides/auth/auth-mfa/totp),
[MFA enroll](https://supabase.com/docs/reference/javascript/auth-mfa-enroll).

Trong client Supabase dùng publishable key và phiên của chính super_admin:

```javascript
const { data, error } = await supabase.auth.mfa.enroll({ factorType: 'totp', friendlyName: 'NutriSnap admin' });
// Hiển thị data.totp.qr_code riêng cho chủ tài khoản; không log QR/secret.
const { error: verifyError } = await supabase.auth.mfa.challengeAndVerify({
  factorId: data.id, code: '<mã 6 số trong ứng dụng xác thực>'
});
const { data: { session } } = await supabase.auth.getSession();
// Dùng access_token mới (aal2) trong Swagger/backend.
```

Kiểm tra lỗi của từng bước. Sau khi enroll/verify và thử thành công, đặt `ADMIN_REQUIRE_MFA=true` trên backend.
Đăng nhập chỉ tạo phiên aal1 để thực hiện challenge; các route quản trị trả 403 `MFA_REQUIRED` cho super_admin chưa đạt aal2.
Đợt 1 cung cấp kiểm tra backend và hướng dẫn; màn hình enroll/challenge thuộc client admin sau này.

## 5. API và quy tắc dữ liệu

Body request admin tối đa 8 MiB, kể cả truyền chunked, chặn trước khi multipart ghi file tạm.
Giới hạn từng file ảnh/CSV/XLSX vẫn là 2 MiB.

| API | Ý nghĩa |
|---|---|
| POST `/admin/login` | Email/password, trả hợp đồng token hiện có; xác nhận role trước khi trả |
| GET `/admin/me`, `/admin/ping`, `/admin/super-ping` | Quyền và kiểm tra tương thích route cũ |
| GET `/admin/foods` | q không dấu qua aliases, category/source/status/is_deleted, sort, page_size/offset |
| GET `/admin/foods/{id}` | Món chung và aliases dạng `{id, alias}` |
| POST `/admin/foods`, PUT `/admin/foods/{id}` | Tạo/thay các trường quản lý trong `FoodWrite`, không đổi owner/status |
| DELETE `/admin/foods/{id}`, POST `/{id}/restore` | Xóa mềm/khôi phục |
| POST `/admin/foods/{id}/aliases`, DELETE `/{id}/aliases/{alias_id}` | Thêm/xóa tên gọi |
| POST `/admin/foods/{id}/image` | multipart `file`, ảnh thật JPEG/PNG/WebP ≤2 MiB; mã hóa lại và bỏ EXIF |
| POST `/admin/foods/import/preview` | CSV UTF-8 hoặc XLSX sheet1, giá trị thuần, ≤2 MiB/1000 dòng/40 cột |
| POST `/admin/foods/import/commit` | `{preview_token, idempotency_key: UUID}` |
| GET `/admin/foods/export` | CSV BOM UTF-8, cùng bộ lọc tìm kiếm, ≤1000 món, chống formula injection |
| GET `/admin/users`, GET `/admin/users/{uuid}` | q theo tên/email, role/is_locked, phân trang; dữ liệu tối thiểu |
| PUT `/admin/users/{uuid}/lock` | `{is_locked, reason}`; lý do 5–500 ký tự kể cả mở khóa |
| PUT `/admin/users/{uuid}/role` | `{role, reason}`; chỉ super_admin |
| POST `/admin/users/{uuid}/reset-password` | `{reason}`; gửi email qua Supabase Auth, không trả recovery link |
| GET `/admin/audit-logs` | actor_id/action/entity/from/to/page_size/offset; timestamp có múi giờ, to loại trừ |
| GET `/admin/stats/overview?from=YYYY-MM-DD&to=YYYY-MM-DD` | Ngày VN, gồm cả hai ngày, tối đa 366 ngày |

Danh sách món ở A04 là **món chung** (`owner_id IS NULL`), luôn approved theo CHECK hiện có.
Lọc pending/rejected hiện trả rỗng; xử lý món đề xuất riêng/pending thuộc A05 Đợt 2.
PUT là đầy đủ trường `FoodWrite`; aliases trong payload chỉ bổ sung, muốn bỏ tên gọi dùng DELETE alias.
Aliases tên mặc định vẫn được trigger thêm khi đổi tên; giữ tên cũ giúp tìm món cũ.

Nguồn `source` và trích dẫn `source_ref` bắt buộc, không nhận chuỗi trống. Từ chối âm/NaN/Infinity, macro >100g,
tổng macro >100,5g, kcal >920, khẩu phần >5000g. Kcal lệch `4P+4C+9F` chỉ cảnh báo.
Ngưỡng nằm trong `app_settings.food_kcal_warning_ratio` (mặc định 0.2) và `food_kcal_warning_abs` (30 kcal).
Đợt 1 chỉnh ngưỡng bằng SQL Editor, kiểu số JSON; API settings thuộc Đợt 2. Preview dùng cache settings hiện có tối đa 60 giây,
commit đọc giá trị trong SQL. Trùng tên không dấu món chung đang hoạt động bị unique index chặn; gần giống (trigram >0.45) cảnh báo.

Preview không ghi food, alias, audit hoặc bản nháp import; chỉ bộ đếm tần suất của request thay đổi.
Token HMAC ràng buộc actor, nội dung và hạn 15 phút; không thể đổi dòng sau khi xem trước.
Preview kiểm tra từng dòng, số dòng tính tiêu đề là dòng 1. Có bất kỳ lỗi nào thì không phát token commit; sửa file rồi preview lại.
Commit toàn bộ hoặc rollback toàn bộ; cùng actor/key/nội dung trả kết quả cũ, không tạo log/món trùng.
Dữ liệu cũ thay đổi sau preview hoặc dùng lại key với nội dung khác trả 409; phải preview lại.
Code làm khóa cập nhật; đổi code bằng API PUT, không dùng CSV để suy đoán đổi code.
Chỉ nhận XLSX thuần, không nhận XLS, macro, công thức, liên kết ngoài hoặc file ZIP giải nén quá giới hạn.
Các cột `aliases/ingredient_tags` dùng dấu `|`; export giữ cả hai để không mất nhãn dị ứng khi nhập lại.
CSV export thêm dấu `'` trước ô bắt đầu `= + - @`, kể cả sau khoảng trắng/tab/xuống dòng.

Dashboard: total_users và pending_feedback là tổng hiện tại. `daily` điền đủ ngày không dữ liệu bằng 0;
`success_rate=null` khi không có lượt quét, còn lại là success/tất cả request nhận diện (gồm error/quota).
`active_users`: số user khác nhau có **tạo bữa ăn hoặc ghi một ai_request** trong khoảng ngày; không coi đăng nhập là hoạt động.
Top foods đếm số dòng meal_items của món chung theo eaten_at; không xuất tên món riêng.
`ai_today.used`: số dòng ai_requests hôm nay giờ VN, mọi loại/trạng thái, cùng đơn vị đếm budget hiện có;
đây là telemetry đã ghi, không phải hóa đơn/token thực tế từ Google. Một SQL gộp, không tải dữ liệu cá nhân sang Python.

Giới hạn dùng chung worker qua `admin_rate_windows`: admin 120 request/user/phút, 240/IP/phút;
admin login 5/email/5 phút và 10/IP/5 phút; login chung 10/email/5 phút và 30/IP/5 phút để không đi vòng qua `/auth/login`;
reset email 2/tài khoản/giờ. Trả 429 theo định dạng lỗi cũ. Chỉ băm khóa đếm, dọn khóa >1 ngày từng đợt 100 dòng.
Không đọc trực tiếp X-Forwarded-For; `request.client` phụ thuộc cấu hình proxy tin cậy của Uvicorn/Render.

## 6. Thử Swagger/curl

Khởi động từ `backend/`: `.venv\Scripts\python -m uvicorn app.main:app --reload`.
Swagger `http://127.0.0.1:8000/docs`: đăng nhập lấy access_token, Authorize bằng Bearer token; đổi token cho từng vai trò.
Các lệnh dưới dùng PowerShell và `curl.exe` để tránh alias curl của Windows.

```powershell
$api = 'http://127.0.0.1:8000'
# Đăng nhập bằng Swagger hoặc POST /admin/login; không lưu token/mật khẩu vào Git.
$token = '<access_token của vai trò đang thử>'
curl.exe "$api/admin/me" -H "Authorization: Bearer $token"
curl.exe "$api/admin/foods?q=pho&sort=updated_desc&page_size=20&offset=0" -H "Authorization: Bearer $token"
curl.exe "$api/admin/users?page_size=10" -H "Authorization: Bearer $token"
curl.exe "$api/admin/stats/overview?from=2026-10-01&to=2026-10-19" -H "Authorization: Bearer $token"
curl.exe "$api/admin/audit-logs?action=permission.denied&page_size=20" -H "Authorization: Bearer $token"
curl.exe -X POST "$api/admin/foods/import/preview" -H "Authorization: Bearer $token" -F 'file=@foods.csv'
curl.exe "$api/admin/foods/export?category=gd9-test" -H "Authorization: Bearer $token" -o foods-export.csv
```

Tạo `foods.csv` UTF-8:

```csv
code,name_vi,category,kcal_100g,protein_100g,carb_100g,fat_100g,source,source_ref,aliases,ingredient_tags
gd9-demo-pho,Phở demo,gd9-test,100,5,10,4,custom,Nguồn demo đã xác minh,pho demo,meat
```

Swagger commit: dán preview_token, sinh UUID làm idempotency_key, Execute hai lần; cùng kết quả và chỉ một food.
Đổi kcal thành -1 rồi preview: báo lỗi đúng dòng và `can_commit=false`.
Với user gọi mọi API quản trị phải 403; support đọc users nhưng sửa food/role 403;
content_admin quản lý food nhưng users/audit 403; super_admin đổi role được, tự khóa 403.
Thử khóa user rồi dùng token cũ: 403; mở khóa, token cũ: 401 SESSION_REVOKED; đăng nhập lại: 200.

## 7. Kiểm thử tự động và trạng thái

Lệnh nghiệm thu có chống báo đạt giả khi test bị skip:

```powershell
cd backend
.venv\Scripts\python scripts/accept_gd9a.py --offline
# Sau khi cấu hình project TEST và các biến live bên dưới:
.venv\Scripts\python scripts/accept_gd9a.py --live --test-project
# Nếu bộ SQL đã chạy thật qua SQL Editor/connector, dùng báo cáo cùng project/mã nguồn:
.venv\Scripts\python scripts/accept_gd9a.py --live --test-project --env-file .env.gd9a-test --sql-evidence ../docs/eval/gd9a_supabase_sql_acceptance.json
```

Kết quả riêng cho [offline](eval/gd9a_offline_acceptance.json) và [nghiệm thu live](eval/gd9a_acceptance.json).
Script không in khóa/token, không chạy test thật khi thiếu cấu hình hoặc chưa xác nhận project test riêng.
Live bắt buộc có cả test quyền qua API/PostgREST và test SQL đặc quyền; bất kỳ test nào bị skip đều chưa đạt.
Bằng chứng SQL thay thế DSN chỉ hợp lệ trong 72 giờ, đúng project, đúng SHA-256 của migration và SQL test, có kết quả chạy lại/rollback/bật lại và cleanup thành công.
Khi dùng bằng chứng này, chỉ case SQL đã có bằng chứng được deselect; toàn bộ test API, TOTP và Storage vẫn phải chạy thật và không skip.
`GD9_TEST_PROJECT_REF` phải khớp URL project test; nếu dùng DSN thì host/tenant PostgreSQL cũng phải thuộc đúng project đó.
`--env-file` nạp cấu hình test riêng, không sửa `backend/.env`; từ chối publishable key đặt nhầm vào trường secret.
Báo cáo JUnit chi tiết ở `backend/.tools/gd9a_acceptance/` được Git bỏ qua.
Suite live đã bổ sung TOTP thật (aal1 bị chặn, aal2 được phép) và upload `food-images`/xóa EXIF/không để lại object từ file giả ảnh.
Chỉ bỏ hai mục pending tương ứng sau khi suite live chạy đạt. Email reset vẫn cần kiểm tra riêng việc gửi email thực tế.

```powershell
cd backend
.venv\Scripts\python -m pytest -q
.venv\Scripts\python -m compileall -q app tests tests_live
```

Supabase thật: copy `.env.example` thành `.env`, điền project TEST đã chạy 01–12. Không dùng fake env của `tests/conftest.py`.
Dùng token super_admin của project test; nếu bật MFA token phải aal2. Tạo sẵn một super_admin bootstrap giữ lại sau cleanup.

```powershell
$env:RUN_LIVE_TESTS = '1'
$env:ADMIN_REQUIRE_MFA = 'false' # Chỉ tiến trình test RBAC tạo admin tạm; thử MFA riêng sau đó.
$env:GD9_SUPER_ADMIN_ACCESS_TOKEN = '<token super_admin trên project test>'
.venv\Scripts\python -m pytest tests_live/test_gd9a_admin_live.py -v
```

Các test tạo/xóa tài khoản tạm và food UUID riêng, giữ audit tương ứng. Không gọi Gemini;
bộ test GĐ8 hiện có vẫn giả Gemini cho hồi quy. Không chạy test live ngoài ý muốn khi chưa có RUN_LIVE_TESTS=1.

Test last-super-admin, rollback khi audit lỗi và GRANT/trigger privileged chạy bằng
`supabase/tests/gd9a_admin_test.sql` trong SQL Editor **trên project test riêng**.
Script tạm hạ các admin khác trong một transaction rồi ROLLBACK, không giữ thay đổi; không chạy script này trên project đang phục vụ người dùng.
Có thể tự động hóa bằng pytest với driver psycopg chỉ dùng dev:

```powershell
.venv\Scripts\python -m pip install 'psycopg[binary]>=3.2,<4'
$env:GD9_SQL_TESTS = '1'
$env:GD9_SQL_TEST_DATABASE_URL = '<DSN PostgreSQL project TEST, không ghi vào repo>'
.venv\Scripts\python -m pytest tests_live/test_gd9a_admin_live.py -k sql_last_admin -v
```

Trạng thái ngày 24/10: **288 test offline đạt, không skip** sau bản sửa SQL. Trên Supabase `nutrisnap-test`, đã khởi tạo schema nền,
chạy migration 12, chạy lại, rollback/bật lại và chạy thành công `supabase/tests/gd9a_admin_test.sql`.
Test thật phát hiện lỗi ưu tiên toán tử ở `jsonb_populate_record`; đã thêm ngoặc quanh `(item->'food')`, cập nhật migration trên test và chạy lại đạt.
Sau rollback fixture, còn 0 profiles/foods/audit_logs. [Bằng chứng SQL](eval/gd9a_supabase_sql_acceptance.json),
[báo cáo môi trường thật](eval/gd9a_live_ket_qua.md). Test API/PostgREST, MFA, upload và email vẫn chưa hoàn tất;
backend local chưa được cấu hình khóa project test và phiên super_admin. Supabase production và Render chưa thay đổi.

Cập nhật 25/10: bộ chặn nghiệm thu có thêm test cho bằng chứng SQL, file env riêng và DSN sai project; bộ offline đã đạt 302 case trước lần bổ sung kiểm tra publishable key đặt nhầm trường secret.
Đã áp dụng migration hiện tại trên project test qua connector, kiểm tra chạy lại/rollback/bật lại và bộ SQL test đạt; `anon` không còn quyền gọi `is_active_user()`.
Quyền `authenticated` gọi helper này là có chủ đích để các policy RLS kiểm tra chính phiên người gọi, không nhận user_id tùy ý.
Các bảng audit/import/rate/settings không có policy cho user cũng là chủ đích: user không đọc/ghi trực tiếp.

Rà soát bổ sung: import gặp món chung không còn tồn tại dùng exception SQL để rollback toàn bộ,
không trả một object lỗi rồi vô tình commit các dòng trước. So phiên bản preview sau khi lấy khóa dòng
để không ghi đè thay đổi từ script khác. SQL test có tình huống dòng thứ hai bị mất hoặc đã thay đổi,
kiểm tra dòng thứ nhất và audit của nó đều không còn sau lỗi.

Rà soát 27/10 (sửa lỗi, không đổi hợp đồng endpoint đang dùng):

- Lý do khóa/mở khóa/đổi vai trò/reset trước đây bắt buộc nhập nhưng không lưu ở đâu (mở khóa xóa `locked_reason`, đổi vai trò bỏ hẳn). Nay lưu vào audit `after.reason`.
- `DELETE /admin/foods/{id}/aliases/{alias_id}` với alias không tồn tại trả 404 thay vì `ok: true`.
- `top_foods` của dashboard sắp xếp trong `jsonb_agg(... order by ...)`; ORDER BY trong CTE không đảm bảo thứ tự.
- Preview import báo cảnh báo khi dòng cập nhật một món đang xóa mềm (commit không tự khôi phục món).
- `/admin/login` sai mật khẩu chỉ ghi một audit `admin.login.failed`, không ghi thêm `permission.denied` trùng.
- Lỗi CHECK khi lưu món trả 422 mà không ghi nhầm `admin.operation.denied`; chỉ last-admin/tự khóa mới là denial.
- Lỗi Storage khi upload ảnh trả 503 `IMAGE_UPLOAD_FAILED` thay vì 500 không định dạng.

Vì `12_gd9a_admin.sql` và `supabase/tests/gd9a_admin_test.sql` đã đổi, SHA-256 trong bằng chứng SQL cũ không còn khớp:
cần chạy lại migration 12 (idempotent) và bộ SQL test trên project test rồi tạo lại bằng chứng trước khi nghiệm thu live.

## 8. Thứ tự file và mã đầy đủ

| Thứ tự | File | Trách nhiệm |
|---|---|---|
| 1 | `supabase/12_gd9a_admin.sql` | GRANT/RLS, guard, audit, rate, import và SQL tổng hợp |
| 2 | `supabase/12_gd9a_admin_rollback.sql` | Hoàn tác tính năng, giữ bảo vệ |
| 3 | `backend/app/schemas/admin.py` | Validate payload, nguồn và số liệu |
| 4 | `backend/app/services/admin_service.py` | RPC, audit, rate, ký/kiểm preview |
| 5 | `backend/app/services/admin_import.py` | CSV/XLSX và CSV injection |
| 6 | `backend/app/api/admin_deps.py` | Ma trận permission và MFA |
| 7 | `backend/app/api/routes/admin.py` | Hợp đồng endpoint admin |
| 8 | `backend/app/api/deps.py`, `api/routes/auth.py`, `core/errors.py` | Phiên cũ, rate đường chung, denial audit |
| 9 | `backend/app/core/admin_body_limit.py`, `main.py`, `core/config.py`, `backend/.env.example` | Chặn body trước multipart, router/cấu hình MFA |
| 10 | `backend/tests/test_gd9a_admin.py`, `tests/conftest.py` | Offline và thay IO mới bằng fake |
| 11 | `backend/tests_live/test_gd9a_admin_live.py`, `tests_live/conftest.py` | Supabase thật, opt-in |
| 12 | `supabase/tests/gd9a_admin_test.sql` | Test SQL có rollback, gồm last-admin và audit thất bại |
| 13 | `backend/scripts/accept_gd9a.py`, `backend/tests/test_gd9a_acceptance.py` | Lệnh nghiệm thu, chặn test skip hoặc thiếu cấu hình bị coi là đạt |

Mã đầy đủ theo đường dẫn được gom tại [gd9a_ma_nguon.md](gd9a_ma_nguon.md); file gốc trong repo là nguồn chuẩn.
Tạo lại bản gom: từ backend chạy `.venv\Scripts\python scripts/export_gd9a_sources.py`.
`.gitignore` thêm `.tools/` để công cụ kiểm tra SQL cục bộ không vào Git.

## 9. Checklist nghiệm thu

Cập nhật kiểm tra tiếp 25/10: secret key test đã hợp lệ, root test đăng nhập được.
Live hiện bị chặn bởi đồng hồ Windows chậm khoảng 61 giây (`ImmatureSignatureError`);
cần đồng bộ giờ hệ điều hành, không nới kiểm tra JWT. Lệnh nghiệm thu kiểm tra lệch giờ
trước khi tạo fixture. Xem phần cuối [báo cáo](eval/gd9a_live_ket_qua.md).
Dashboard hiện trả thêm `new_users`, `scans`, `successful_scans`, `success_rate` tổng hợp
cho khoảng ngày từ SQL; tỷ lệ là `null` nếu chưa có lượt quét. Migration mới đã qua
chạy lại/rollback/bật lại và bộ SQL security trên project test.

Nghiệm thu tự động ngày 27/10 trên `nutrisnap-test` (không phải production):
`accept_gd9a.py --live --test-project --sql-evidence` đạt **offline 310/310, live API 16/16, không skip** ([báo cáo](eval/gd9a_acceptance.json));
`check_gd9b_http.py` đạt 5/5 tài khoản qua HTTP thật ([báo cáo](eval/gd9b_http.json)).
**Bộ `supabase/tests/gd9a_admin_test.sql` và migration 12 do sinh viên chạy trên SQL Editor và xác nhận đạt**; Claude không có DSN nên không quan sát trực tiếp,
chỉ kiểm chứng độc lập qua PostgREST: trạng thái sau rollback (hàm admin bị gỡ, bảo vệ phiên/bảng import còn), rồi bật lại đúng phiên bản
(preview trả `deleted`, không ghi audit), fixture SQL đã dọn ([bằng chứng SQL](eval/gd9a_supabase_sql_acceptance.json), mục `provenance`).
Ký hiệu nguồn: **[SQL]** bộ SQL test do sinh viên chạy; **[live]** test API/Auth/Storage thật; **[offline]** test không mạng.

- [x] Migration 12 chạy hai lần và rollback/bật lại trên project test. [SQL] + kiểm chứng PostgREST 27/10
- [x] User gọi mọi `/admin/*` quản trị nhận 403; thiếu token 401; denial có audit. [live] + HTTP 5 tài khoản
- [x] support/content_admin/super_admin đúng ma trận và support không khóa/reset admin. [live] + HTTP 5 tài khoản
- [x] Role đổi tại DB có hiệu lực request kế tiếp; JWT cũ không giữ quyền cũ. [live]
- [x] `/me` và PostgREST không tự sửa role/is_locked/mốc thu hồi phiên. [live] + [SQL]
- [x] Hạ vai trò/khóa/xóa last super_admin bị chặn; tự khóa bị chặn. [SQL] (last admin) + [live] (tự khóa)
- [x] Khóa chặn API/RLS ngay, mở khóa/refresh không khôi phục phiên cũ; đăng nhập mới dùng được. [live]
- [x] Audit không UPDATE/DELETE/TRUNCATE; actor_id không thể sửa NULL; mọi mutation có before/after. [SQL] + [live]
- [x] Ép audit INSERT lỗi thì food/alias/profile không commit. [SQL]
- [x] Lý do khóa/mở khóa/đổi vai trò/reset nằm trong audit; alias không tồn tại trả 404. [SQL]
- [x] User list/detail có log và không trả sức khỏe/ảnh/chat/nhật ký. [live]
- [x] Preview không ghi dữ liệu nghiệp vụ; lỗi đúng dòng; commit lặp không tạo trùng; stale preview 409. [live] + [SQL] + [offline]
- [x] CSV vô hiệu `= + - @`; XLSX công thức/ZIP quá lớn/file giả ảnh bị chặn. [offline] + [live] (ảnh giả, xóa EXIF)
- [x] Thay món gốc không đổi snapshot bữa ăn cũ. [live] + [SQL]
- [x] Dashboard chỉ aggregate, không tên món riêng, thống nhất đơn vị budget. [live] + [SQL]
- [x] MFA TOTP Free thử aal1 bị chặn, aal2 được phép sau bật cấu hình. [live]
- [x] Không có route admin đọc chat/ảnh bữa ăn không được phép; rate cả hai đường login. [live] + [offline]
- [x] Email đặt lại mật khẩu đến hộp thư thật. 28/10 trên production: admin gửi một lệnh, audit `users.reset.requested/sent` lúc 11:05, sinh viên xác nhận nhận thư.
- [ ] Đổi mật khẩu bằng **mã trong thư admin gửi**. Lần đổi 28/10 đạt nhưng dùng mã từ thư người dùng tự yêu cầu (`/auth/forgot` trước mỗi `/auth/reset`).
- [x] Nghiệm thu live chạy lại trên mã hiện tại, 31/10 trên `nutrisnap-test`: offline 310/310, live API 16/16, không skip. Migration chạy hai lần, rollback/bật lại và bộ SQL do sinh viên chạy; Claude kiểm chứng trạng thái qua PostgREST. [Bằng chứng SQL](eval/gd9a_supabase_sql_acceptance.json), [báo cáo](eval/gd9a_acceptance.json). Bốn lần 503/timeout ngày 25/10 vẫn mở, xem [báo cáo live](eval/gd9a_live_ket_qua.md).

Triển khai production (Supabase production + Render):

- [x] Xác định project Supabase production mà Render dùng (`rlxveokuxybxexhglyto`), sao lưu trước migration; khôi phục thử cục bộ khớp 58/58 bảng. [Claude] + xác nhận Render Environment
- [x] Chạy `supabase/tests/gd9a_production_preflight.sql` (14/14 true), migration 12 hai lần trên production, bootstrap super_admin production. [SQL] do sinh viên chạy; chạy thử trước trên bản khôi phục cục bộ
- [x] Deploy backend GĐ9A (`37adc96`) lên Render, `check_gd9a_render.py` verified; health/deep 200; thiếu token và sai mật khẩu 401; super_admin `GET /admin/me` 200.
- [ ] Hồi quy thao tác app Android trên Render. Đăng nhập user thường, trang chủ, nhật ký, hồ sơ đạt 28/10; **trợ lý AI chưa thử**.
- [x] MFA production: super_admin đã đăng ký TOTP; phiên aal2 gọi `/admin/me` 200 (11 quyền), phiên chỉ mật khẩu 403 `MFA_REQUIRED`. Sinh viên chạy, [bằng chứng](eval/gd9a_production_deploy.json)

Đợt 2 đã triển khai ngày 01/11, không chờ nghiệm thu Đợt 1 theo quyết định của sinh viên; [tài liệu Đợt 2](19_giai_doan_9_dot2.md) và [tổng kết](18_tong_ket_giai_doan_9.md) là nguồn trạng thái mới. Danh sách yêu cầu ban đầu:

- [ ] A05 duyệt/từ chối/gộp đề xuất, trạng thái đúng trên app.
- [ ] A06 signed URL theo consent/lý do hỗ trợ có audit; export training bỏ EXIF/GPS. Rút consent huấn luyện: loại ảnh khỏi tập huấn luyện, chặn xem/xuất cho mục đích này, giữ nguyên ảnh nhật ký (sinh viên chốt 31/10).
- [ ] A07 usage theo loại/ngày, mã lỗi, p95/fallback và định nghĩa tỷ lệ chỉnh sửa.
- [ ] A08 chỉ chat bị báo cáo; version/preview/restore prompt, giữ SECURITY_FRAME cố định.
- [ ] A13 allowlist/type/range settings, crisis_support chỉ super_admin và bắt buộc số cấp cứu.
- [ ] A11 báo cáo ẩn danh, CSV injection; A14 tùy chọn chỉ giữ thời điểm yêu cầu/hoàn tất.
- [ ] Bộ test thực tế cho consent/export training, chat không báo cáo và cài đặt, không chỉ mock.
