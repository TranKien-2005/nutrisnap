# 5. Giai đoạn 2: Hạ tầng và cơ sở dữ liệu

Bàn giao theo mục 12: CSDL chạy được (schema, RLS, Storage), backend FastAPI có Swagger,
bản thử chạy trên Render. Nghiệm thu: **người dùng A không đọc được dữ liệu người dùng B**.

## 5.1. Cấu trúc repo

```
NutriSnap/                      (monorepo, git init ở thư mục này)
├── app/                        App Android (GĐ1 wireframe, GĐ4 trở đi)
├── backend/                    FastAPI
│   ├── app/
│   │   ├── main.py             Tạo app, CORS, middleware request_id + log, gắn router
│   │   ├── core/
│   │   │   ├── config.py       Đọc biến môi trường (.env), khóa dùng SecretStr
│   │   │   ├── security.py     Xác thực JWT Supabase (JWKS, dự phòng HS256)
│   │   │   ├── supabase_client.py  admin client (khóa secret) / user client (RLS)
│   │   │   ├── errors.py       Định dạng lỗi thống nhất {"error": {code, message, request_id}}
│   │   │   └── logging.py      Log 1 dòng / sự kiện, kèm request_id, che token
│   │   └── api/
│   │       ├── deps.py         get_current_user, require_roles (kiểm tra admin)
│   │       └── routes/         health.py, me.py, admin.py
│   ├── tests/                  pytest: 17 test xác thực, phân quyền, lỗi, CORS
│   ├── scripts/rls_e2e_check.py  Kiểm thử RLS trên dự án Supabase thật
│   ├── Dockerfile, .dockerignore, requirements*.txt, .env.example
├── supabase/
│   ├── 01_schema.sql           Bảng, ràng buộc, index, trigger, hàm tìm kiếm
│   ├── 02_rls.sql              GRANT theo cột + RLS cho tất cả bảng
│   ├── 03_storage.sql          Bucket + chính sách Storage
│   ├── 04_make_admin.sql       Cấp vai trò admin cho một tài khoản
│   └── tests/rls_test.sql      Kiểm thử RLS bằng SQL (35 phép thử)
├── render.yaml                 Cấu hình triển khai Render (Blueprint)
├── .github/workflows/keepalive.yml  Ping mỗi 3 ngày để Supabase free không bị tạm dừng
└── docs/
```

## 5.2. Rà soát schema mục 10.1 và quyết định sửa

Một phần đã sửa ở GĐ1 (xem `03_thiet_ke_csdl.md` mục 3.3, 17 thay đổi về trường còn thiếu).
GĐ2 rà soát thêm theo góc độ **an toàn, toàn vẹn dữ liệu và hiệu năng**:

### a) Lỗi thiết kế

| # | Vấn đề trong mục 10.1 | Hậu quả | Cách sửa |
|---|---|---|---|
| 1 | `profiles` phải do app tự insert sau khi đăng ký | Đăng ký xong mà mất mạng thì có user không có profile; app phải có quyền insert profiles | Trigger `on_auth_user_created` trên `auth.users` tự tạo profile (SECURITY DEFINER, `search_path = ''`) |
| 2 | `role`, `is_locked` nằm trong `profiles`, mà người dùng được sửa profile của mình | **Leo thang đặc quyền**: RLS chỉ lọc theo dòng, người dùng tự `update profiles set role='super_admin'` được | GRANT UPDATE **theo cột**: chỉ cho sửa các cột hồ sơ, không có `role`, `is_locked`, `locked_reason` |
| 3 | `meals.total_*` do app / backend tự cộng | Tổng ngày có thể lệch tổng các món (vi phạm nghiệm thu GĐ6) | Trigger `recalc_meal_totals` trên `meal_items`; người dùng không có quyền ghi cột `total_*` |
| 4 | `food_aliases.alias_unaccent` phải tự điền | Dễ quên / điền sai, tìm không ra món | Cột sinh tự động `generated always as (normalize_text(alias)) stored` |
| 5 | `unaccent()` là hàm STABLE | Không tạo index được trên biểu thức có `unaccent` | Hàm bọc `normalize_text()` IMMUTABLE (chỉ định rõ từ điển) |
| 6 | Policy foods mẫu: `owner_id is null and status = 'approved' or owner_id = auth.uid()` | Đúng nhờ thứ tự ưu tiên AND/OR nhưng khó đọc; **thiếu `is_deleted`**; `auth.uid()` bị gọi lại cho từng dòng | Thêm ngoặc, thêm `not is_deleted`, dùng `(select auth.uid())` |
| 7 | Policy meals mẫu `for all` | Người dùng ghi được mọi cột, kể cả `total_*`, `image_path` trỏ sang ảnh người khác | Tách policy theo thao tác + GRANT theo cột + kiểm tra `image_path` nằm trong thư mục của mình |
| 8 | `audit_logs` có thể sửa / xóa | Mất tác dụng kiểm toán (A12 yêu cầu không cho sửa, xóa) | Trigger chặn UPDATE / DELETE, kể cả với khóa secret |
| 9 | `foods.owner_id` và `status` độc lập nhau | Có thể tồn tại "món chung đang chờ duyệt" | `check (owner_id is not null or status = 'approved')` |
| 10 | Extension cài vào schema `public` (mặc định) | Hàm extension lộ ra qua API; Supabase cảnh báo trong Security Advisor | Cài vào schema `extensions` |
| 11 | Chỉ có RLS mẫu cho `meals`, `foods` | Các bảng khác hoặc mở hoàn toàn, hoặc khóa hoàn toàn | RLS cho **tất cả** 18 bảng (mục 5.3) |

### b) Thiếu ràng buộc

| Loại | Đã thêm |
|---|---|
| NOT NULL | `user_id` ở mọi bảng dữ liệu cá nhân (trước đây null được, tạo ra dữ liệu không chủ), `goal_type`, `daily_kcal`, `meal_type`, `source`, `content`... |
| CHECK miền giá trị | `meal_type`, `goal_type`, `activity_level`, `gender`, `source`, mọi cột `status`, `health_flags` |
| CHECK khoảng hợp lý | chiều cao 100–250, cân nặng 25–300, `daily_kcal` 800–6000, `grams` > 0, `kcal_100g` 0–900, `ai_confidence` 0–1, độ dài văn bản |
| CHECK nhất quán | Khóa tài khoản phải có lý do; từ chối món phải có lý do; ticket `done` phải có `resolved_at` |
| UNIQUE | 1 mục tiêu active / người (`goals_one_active`); không trùng tên món chung; không trùng alias trong 1 món; 1 nhận xét / người / kỳ |
| FOREIGN KEY | `ai_requests.user_id`, `audit_logs.actor_id`, `reviewed_by`, `handled_by` (trước không có); chọn rõ `cascade` / `set null` |
| Kiểu số | `numeric` không giới hạn đổi thành `numeric(p,s)` |

### c) Thiếu index

PostgreSQL **không tự tạo index cho khóa ngoại**. Đã thêm index cho các truy vấn thực tế:

| Index | Phục vụ |
|---|---|
| `meals(user_id, eaten_at desc)` | Nhật ký theo ngày, thống kê (U10, U11, U12) |
| `meal_items(meal_id)`, `meal_items(food_id)` | Lấy món của bữa; RLS của meal_items; món phổ biến |
| `food_aliases using gin (alias_unaccent gin_trgm_ops)` | Tìm món không dấu, gần đúng (U08) |
| `ai_requests(user_id, kind, created_at)` | Đếm lượt quét / tin nhắn hôm nay (BR14) |
| `chat_messages(user_id, created_at desc)` | Lịch sử chat, ngữ cảnh 10 tin gần nhất |
| `water_logs`, `weight_logs (user_id, logged_at desc)` | U13, U14 |
| `foods(owner_id)`, `foods(...) where status='pending'` | Món riêng; hàng chờ duyệt A05 |
| `ai_feedback(status, created_at)`, `support_tickets(status, created_at)` | Hàng chờ của admin (A06, A14) |
| `audit_logs(created_at desc)`, `audit_logs(actor_id, ...)` | Tra cứu log (A12) |

### d) Các chỗ đổi tên / kiểu so với tài liệu (theo yêu cầu "nêu rõ chỗ đã đổi")

| Chỗ đổi | Lý do |
|---|---|
| `bigserial` → `bigint generated always as identity` | Chuẩn SQL, PostgreSQL khuyến nghị thay `serial`; kiểu vẫn là `bigint`, tên cột giữ nguyên |
| `profiles.avatar_url` (GĐ1) → `avatar_path` | Bucket private: lưu đường dẫn, backend cấp signed URL khi hiển thị |
| Thêm bucket `avatars` (ngoài `meal-images`, `food-images`) | Ảnh đại diện (U05) là dữ liệu cá nhân, tách khỏi ảnh bữa ăn để dễ xóa / thống kê |
| Thêm hàm `normalize_text`, `search_foods`, `is_active_user` | Tìm kiếm không dấu; chặn tài khoản bị khóa ở tầng CSDL |

## 5.3. Mô hình phân quyền

```
App Android ──(token người dùng)──> FastAPI ──user client: publishable key + token──> PostgREST ──> RLS áp dụng
                                       └──admin client: secret key──────────────────> bỏ qua RLS (chỉ việc admin / hệ thống)
```

| Bảng | Người dùng (authenticated) được | Ghi chú |
|---|---|---|
| profiles | Xem, sửa hồ sơ **của mình**, trừ `role`, `is_locked` | Tạo bằng trigger, xóa qua backend |
| goals | Xem, thêm; chỉ đổi `is_active` | Giữ lịch sử mục tiêu |
| foods | Xem món chung + món riêng của mình; tạo / sửa / xóa món riêng | Không tạo được món chung |
| food_aliases | Xem alias của món nhìn thấy được; thêm / xóa alias món riêng | |
| meals, meal_items | Toàn quyền trên dữ liệu của mình, trừ cột `total_*` | `image_path` phải thuộc thư mục của mình |
| water_logs, weight_logs | Toàn quyền trên dữ liệu của mình | |
| ai_requests, ai_feedback, ai_reviews | Chỉ đọc của mình | Backend ghi (không giả mạo được) |
| chat_messages | Đọc, xóa, báo cáo của mình | Backend ghi câu trả lời chatbot |
| support_tickets | Đọc, tạo của mình | |
| user_notifications | Đọc, đánh dấu đã đọc | |
| articles | Đọc bài đã đăng | |
| notifications, audit_logs, app_settings | **Không** | Chỉ backend |
| Tài khoản bị khóa | **Không** truy cập bảng nào | Policy RESTRICTIVE |
| anon (chưa đăng nhập) | **Không** truy cập bảng nào | |

Storage: `meal-images`, `avatars` private, mỗi người chỉ đọc / ghi / xóa trong thư mục `{user_id}/...`;
`food-images` public chỉ đọc, chỉ backend được tải lên.

## 5.4. Các bước làm trên giao diện (không làm được bằng code)

### Bước 1. Tạo dự án Supabase
1. Vào https://supabase.com, **Start your project**, đăng nhập bằng GitHub.
2. **New project**: chọn Organization (gói Free), đặt tên `nutrisnap`.
3. **Database Password**: bấm *Generate a password*, lưu vào trình quản lý mật khẩu (không lưu vào repo).
4. **Region**: chọn **Southeast Asia (Singapore)**. Bấm **Create new project**, đợi khoảng 2 phút.

### Bước 2. Chạy các script SQL
Vào **SQL Editor** > **New query**, dán và **Run** lần lượt từng file, file trước chạy xong mới chạy file sau:
1. `supabase/01_schema.sql`
2. `supabase/02_rls.sql`
3. `supabase/03_storage.sql`
4. `supabase/tests/rls_test.sql`: kết quả hiện dưới dạng **thông báo lỗi có chủ đích** `KET QUA RLS: 35/35 PASS`. Bấm vào lỗi để xem danh sách từng phép thử (phần DETAIL). Lỗi này dùng để hủy toàn bộ dữ liệu thử, không phải lỗi thật.

Sau đó vào **Advisors > Security Advisor**, bấm *Rerun linter*: không được còn cảnh báo "RLS disabled".

### Bước 3. Kiểm tra kiểu ký JWT và lấy khóa
1. **Project Settings > JWT Keys**: nếu thấy khóa đang dùng (*Current key*) là **ECC (P-256)** hoặc **RSA**, backend xác thực bằng JWKS, không cần làm gì thêm.
   Nếu chỉ có **Legacy JWT secret**, bấm *Migrate JWT secret* rồi *Rotate keys* (theo hướng dẫn trong trang). Hoặc tạm điền `SUPABASE_JWT_SECRET` vào `.env`.
2. **Project Settings > API Keys**: copy **Publishable key** (`sb_publishable_...`) và **Secret key** (`sb_secret_...`).
   Nếu chưa có, bấm *Create new API Keys*. Dự án chỉ có anon / service_role kiểu cũ vẫn chạy được: điền anon vào `SUPABASE_PUBLISHABLE_KEY`, service_role vào `SUPABASE_SECRET_KEY`.
3. **Project URL**: lấy ở **Project Settings > Data API** (dạng `https://xxxx.supabase.co`).

### Bước 4. Cấu hình Auth
**Authentication > Sign In / Providers > Email**:
- Bật *Confirm email* (U01: gửi email xác nhận). Khi phát triển có thể tạm tắt cho nhanh.
- *Minimum password length*: **8**; *Password requirements*: **letters and digits** (BR01).

**Authentication > Rate Limits**: để mặc định (đã có giới hạn đăng nhập sai).

### Bước 5. Chạy backend trên máy
```powershell
cd backend
py -3.11 -m venv .venv
.venv\Scripts\pip install -r requirements-dev.txt
copy .env.example .env        # rồi mở .env điền URL và 2 khóa ở Bước 3
.venv\Scripts\python -m pytest -q          # 17 passed
.venv\Scripts\uvicorn app.main:app --reload
```
Mở http://localhost:8000/health và http://localhost:8000/docs.
Chạy kiểm thử RLS qua API thật: `.venv\Scripts\python scripts\rls_e2e_check.py`

### Bước 6. Đưa code lên GitHub
```powershell
cd D:\NutriSnap
git status            # KHÔNG được thấy backend/.env trong danh sách
git add .
git commit -m "GĐ2: schema, RLS, storage, khung FastAPI"
git remote add origin https://github.com/<tai-khoan>/nutrisnap.git
git push -u origin main
```

### Bước 7. Triển khai lên Render (gói Free)
1. Vào https://render.com, đăng nhập bằng GitHub.
2. **New > Blueprint**, chọn repo `nutrisnap`. Render đọc `render.yaml` và hỏi các biến có `sync: false`.
   Dán `SUPABASE_URL`, `SUPABASE_PUBLISHABLE_KEY`, `SUPABASE_SECRET_KEY`; để trống `SUPABASE_JWT_SECRET`, `GEMINI_API_KEY`, `CORS_ORIGINS` nếu chưa dùng.
3. Bấm **Apply**. Render build Dockerfile trong `backend/`, khoảng 3–5 phút.
4. Mở `https://nutrisnap-api.onrender.com/health` (tên miền thật xem ở trang service).

Cách giữ khóa an toàn: khóa chỉ nằm trong tab **Environment** của Render (được mã hóa, không hiện trong log build), không nằm trong Git hay Dockerfile. Nếu lỡ lộ: vào Supabase > API Keys, tạo khóa secret mới, xóa khóa cũ, cập nhật lại trên Render.

Lưu ý gói Free của Render: service "ngủ" sau khoảng 15 phút không có truy cập, lần gọi đầu mất tới 1 phút. Trước buổi demo hãy mở `/health` trước vài phút.

### Bước 8. Giữ dự án luôn hoạt động
GitHub repo > **Settings > Secrets and variables > Actions** > *New repository secret*: `BACKEND_URL` = URL Render.
Workflow `keepalive.yml` sẽ gọi `/health?deep=true` mỗi 3 ngày. Bấm *Run workflow* ở tab Actions để thử ngay.

### Bước 9. Tạo tài khoản admin đầu tiên
Đăng ký một tài khoản (Authentication > Users > *Add user*), sửa email trong `supabase/04_make_admin.sql` rồi chạy.

## 5.5. Kiểm thử RLS và cách đọc kết quả

| Bộ kiểm thử | Chạy ở đâu | Kiểm tra | Kết quả mong đợi |
|---|---|---|---|
| `supabase/tests/rls_test.sql` | SQL Editor | Đóng vai A, B bằng `set role authenticated` + JWT giả lập; 35 phép thử: đọc / sửa / xóa / chèn mạo danh, nâng quyền, sửa tổng kcal, Storage, tài khoản bị khóa, anon, audit log | `KET QUA RLS: 35/35 PASS` |
| `backend/scripts/rls_e2e_check.py` | Máy cá nhân | Tạo 2 tài khoản thật, đăng nhập thật, tấn công qua REST API + Storage API của Supabase (download, signed URL, list, upload, xóa ảnh của B); tùy chọn `--backend-url` để thử cả backend đã deploy | `Kết quả: n/n PASS`, mã thoát 0 |
| `backend/tests` (pytest) | Máy cá nhân | Xác thực JWT (hết hạn, sai aud / iss, sai khóa, `alg: none`, HS256 giả), phân quyền admin, tài khoản khóa, định dạng lỗi, CORS | `17 passed` |

Đọc kết quả: dòng `[PASS]` nghĩa là thao tác tấn công bị chặn (lỗi `permission denied` / `row-level security`, hoặc không có dòng nào bị ảnh hưởng). Chỉ cần một dòng `[FAIL]` là có lỗ hổng: đọc cột chi tiết để biết thao tác nào lọt qua.

## 5.6. Checklist nghiệm thu GĐ2

- [ ] 3 script SQL chạy không lỗi; Security Advisor không còn cảnh báo "RLS disabled"
- [ ] `rls_test.sql`: **35/35 PASS**
- [ ] `rls_e2e_check.py`: tất cả PASS (A không đọc / sửa / xóa được dữ liệu và ảnh của B)
- [ ] `pytest`: 17 passed
- [ ] `https://<render-url>/health` trả `{"status": "ok", ...}`; `/health?deep=true` có `"database": {"status": "ok"}`
- [ ] `https://<render-url>/docs` hiển thị Swagger với 3 nhóm: Health, Hồ sơ, Admin
- [ ] `rls_e2e_check.py --backend-url https://<render-url>`: `/me` đúng người, `/admin/ping` trả 403 với người dùng thường
- [ ] Không lộ khóa: `git ls-files | findstr /i ".env"` chỉ ra `backend/.env.example`; `git grep -n "sb_secret_"` chỉ ra dòng mẫu `sb_secret_xxxx...`
- [ ] App Android không chứa khóa Supabase / Gemini nào (app chỉ gọi backend)

## 5.7. Điểm quan trọng khi bảo vệ

1. **Vì sao vẫn cần RLS khi app đã đi qua backend?** Phòng thủ nhiều lớp. Backend dùng *user client* (token của người dùng) cho dữ liệu cá nhân, nên dù code có lỗi quên lọc `user_id`, CSDL vẫn chỉ trả dữ liệu của người gọi. Khóa publishable được thiết kế là công khai, ai có nó + một tài khoản bất kỳ đều gọi thẳng được API của Supabase; RLS là thứ duy nhất chặn họ.
2. **RLS lọc dòng, GRANT lọc cột.** Chỉ dùng RLS thì người dùng tự sửa `role` của mình thành `super_admin` được (phép thử số 16 trong `rls_test.sql` chứng minh đã chặn).
3. **Xác thực JWT bằng JWKS (khóa bất đối xứng)**: backend chỉ giữ khóa công khai, không có bí mật nào để lộ; Supabase đổi khóa thì backend tự tải lại. Kiểm tra đủ chữ ký, `exp`, `iss`, `aud`; chặn `alg: none` và token HS256 giả.
4. **Vai trò admin đọc từ CSDL, không từ JWT**: khóa tài khoản / đổi vai trò có hiệu lực ngay, không phải đợi token hết hạn (tối đa 1 giờ).
5. **Trigger SECURITY DEFINER + `search_path = ''`**: chạy với quyền cao nhưng tên đối tượng đầy đủ (`public.profiles`), không bị chèn hàm giả mạo qua search_path.
6. **`(select auth.uid())`**: Postgres tính một lần cho cả câu truy vấn thay vì từng dòng, nhanh hơn nhiều trên bảng lớn (khuyến nghị của Supabase).
7. **Tổng calo do CSDL tính** (trigger): mọi đường ghi dữ liệu (app, backend, admin) đều cho tổng đúng.
8. **Xóa ảnh phải qua Storage API**: xóa dòng trong `storage.objects` bằng SQL không xóa file thật. Khi xóa tài khoản (U21), backend xóa ảnh trong `meal-images/{user_id}` và `avatars/{user_id}` trước, rồi mới xóa user.

Nguồn tham khảo (đã đối chiếu ngày 09/10/2026):
[Supabase JWTs](https://supabase.com/docs/guides/auth/jwts) ·
[JWT Signing Keys](https://supabase.com/docs/guides/auth/signing-keys) ·
[API Keys](https://supabase.com/docs/guides/api/api-keys) ·
[Storage Access Control](https://supabase.com/docs/guides/storage/security/access-control)
