# Nghiệm thu GĐ9A Đợt 1 — 24/10/2026

**Kết luận cập nhật: chưa đủ điều kiện nghiệm thu toàn bộ GĐ9A.** Offline và bộ SQL security trên Supabase test thật đã đạt sau sửa lỗi JSON. Test API còn chờ cấu hình; Supabase production và Render chưa triển khai GĐ9A. Các mục đầu ghi quá trình kiểm tra ban đầu; kết quả mới nhất nằm cuối báo cáo.

## Kết quả đã kiểm tra

| Môi trường | Bằng chứng | Kết quả |
|---|---|---|
| Backend workspace | `scripts/accept_gd9a.py --offline` | 288 passed, 0 failures, 0 errors, 0 skipped |
| Render `https://nutrisnap-api-7oc3.onrender.com` | GET `/health` | 200 |
| Render | GET `/openapi.json` | 200, 43 đường dẫn |
| Render | Toàn bộ đường dẫn `/admin/*` trong OpenAPI | Chỉ `/admin/ping`, `/admin/super-ping` |
| Render | `/ai/consent` trong OpenAPI | Có; khác với lần kiểm tra GĐ8B ngày 13/10 |
| Supabase | Kiểm tra cấu hình, không xuất giá trị bí mật | `backend/.env` còn URL và khóa mẫu; không có biến live cần thiết trong tiến trình |

Render thiếu các route GĐ9A như `/admin/login`, `/admin/me`, `/admin/foods`, `/admin/users`, `/admin/audit-logs`, `/admin/stats/overview`. Kiểm tra OpenAPI chỉ xác minh hợp đồng được công bố, chưa kiểm tra hành vi phân quyền trên Render. Không suy ra phiên bản commit từ kết quả này.

Bộ nghiệm thu live dừng ở bước kiểm tra cấu hình, chưa gọi Supabase. Báo cáo máy đọc được: [offline](gd9a_offline_acceptance.json), [live](gd9a_acceptance.json). Không có migration, bootstrap vai trò, thay đổi cấu hình Render hoặc deploy nào được thực hiện trong lượt kiểm tra này.

## Việc còn lại

1. Kết nối dashboard Supabase và Render đã đăng nhập, hoặc cấu hình truy cập môi trường test bằng kênh bí mật. Phiên browser của công cụ hiện không có trình duyệt/tab kết nối.
2. Xác minh đúng project test và migration 01–11; sao lưu, chạy migration 12 hai lần, thử rollback/bật lại theo tài liệu GĐ9A. Chưa xác minh trạng thái migration hiện tại trên Supabase.
3. Chuẩn bị phiên super_admin test, DSN SQL test và `psycopg[binary]`; chỉ bật `RUN_LIVE_TESTS=1`, `GD9_SQL_TESTS=1` cho tiến trình kiểm thử đã xác định đúng project test. Chạy live suite, giữ bằng chứng cleanup và SQL rollback.
4. Triển khai mã backend GĐ9A lên Render sau migration, rồi kiểm tra API trực tiếp trên Render. Mã GĐ9A trong workspace hiện chưa được commit; không thể coi thao tác redeploy commit HEAD là triển khai mã này.
5. Thử riêng MFA aal1/aal2, upload `food-images` và email reset theo checklist. Không đánh dấu các mục này đạt bằng kết quả offline hoặc OpenAPI.

## Bổ sung sau khi kết nối Chrome ngày 24/10

Đã truy cập được cả hai dashboard bằng phiên đăng nhập của người dùng.

- Render xác nhận service `nutrisnap-api` đang Live tại commit `1853eb8f2d67a6cb9b49735a4d82624c942690fa` (GĐ8B), repo `TranKien-2005/nutrisnap`, nhánh `main`. Đây cũng là HEAD local; mã GĐ9A vẫn là thay đổi chưa commit.
- Supabase project `nutrisnap` (`rlxveokuxybxexhglyto`), nhánh `main`, được dashboard gắn nhãn `PRODUCTION`. Nhãn này chưa xác định dữ liệu có phải dữ liệu test hay không; đang chờ người dùng phân loại môi trường.
- Truy vấn SELECT trong SQL Editor trả `admin_imports=NULL`, `admin_rate_windows=NULL`, `session_column=false`, `admin_rpc=false`. Các thành phần cốt lõi migration 12 chưa có trên database này.
- Truy vấn chỉ đọc metadata, không đọc dữ liệu hồ sơ hoặc thay đổi dữ liệu ứng dụng. Snippet kiểm tra riêng: `ca8a33a9-d8ca-4a10-b400-e55229cfebc3`; giữ nguyên snippet SQL cũ.

Chặn truy cập dashboard trước đó đã được giải quyết. Chưa chạy migration, rollback, bootstrap admin hoặc deploy; cần xác định môi trường trước các bài test tạm thay đổi vai trò. Các thiếu hụt cấu hình local trong báo cáo JSON vẫn còn.

## Xác nhận production và điều kiện triển khai

Người dùng đã xác nhận lựa chọn **B: project đang dùng thật**, cần giữ dữ liệu hiện có. Không dùng project này cho `gd9a_admin_test.sql` hoặc live suite tạo/xóa fixture và tạm thay đổi quyền.

Đã chạy truy vấn chỉ đọc metadata tương ứng [gd9a_production_preflight.sql](../../supabase/tests/gd9a_production_preflight.sql). SQL Editor trả 14 dòng; các dòng quan sát được xác nhận:

- `food-images` tồn tại và là bucket public.
- `public.normalize_text(text)` và `extensions.similarity(text,text)` tồn tại.
- Chỉ mục `foods_public_name_unique` là unique và valid.
- RLS bật trên `profiles`, `ai_consents`, `ai_operations`.
- Bảng `ai_consents` tồn tại. Đây là kiểm tra điều kiện cần, chưa phải xác minh đầy đủ từng migration 01–11.

Trang Database → Backups hiển thị **“Free Plan does not include project backups.”** Chưa có bằng chứng bản sao lưu ngoài hệ thống hoặc đã thử khôi phục. Không tự nâng gói dịch vụ.

Điều kiện chưa hoàn tất trước khi triển khai production:

1. Project test riêng cho kiểm tra migration chạy lại, rollback và bộ bảo mật live. Đã hỏi người dùng về project test hiện có.
2. Bản sao lưu trước migration và cách khôi phục đã xác minh. Truy cập dashboard không tự cung cấp mật khẩu database cho `pg_dump`.
3. Mã GĐ9A được đưa vào commit triển khai sau khi test; không push HEAD GĐ8B hoặc bấm redeploy rồi báo GĐ9A đã lên.

Migration 12 tạo RPC và thay đổi quyền database/RLS, còn backend mới phụ thuộc cột `sessions_revoked_before` và RPC rate-limit. Vì vậy phải chạy migration trước code backend mới. Rollback tính năng giữ các bảo vệ, cột, audit và bảng import/rate; không phải khôi phục toàn bộ database về trạng thái trước migration. Chưa thực hiện bước nào trong các thay đổi production này.

Tiêu chí chi tiết và thứ tự triển khai: [GĐ9A](../16_giai_doan_9a.md). Đợt 2 tiếp tục chờ nghiệm thu Đợt 1.

## Project test đã được tạo

Người dùng đã tạo `nutrisnap-test`, project ref `xlyfwvknsbxtdkyujfdc`, khác production `rlxveokuxybxexhglyto`. Dashboard báo Healthy; region Seoul (`ap-northeast-2`). Không cần đổi region để chạy nghiệm thu quyền.

Đã chuẩn bị SQL từ file gốc, kiểm tra cú pháp bằng pglast và đặt bản khởi tạo vào SQL Editor của **project test**, chưa bấm Run:

- Baseline gồm 01, 02, 03, 05–11 trong một transaction, chặn chạy nếu `public.profiles` đã tồn tại. Bỏ 04 vì đó là mẫu cấp vai trò cho email cụ thể, không phải migration bắt buộc.
- Các bước kế tiếp đã chuẩn bị: migration 12 lần đầu, chạy lại 12, rollback tính năng, bật lại 12, bộ SQL security test có ROLLBACK.
- Artifact tạm và SHA-256 từng nguồn/bước: `backend/.tools/gd9a_acceptance/test_setup/manifest.json` (không đưa vào Git).
- SQL Editor chờ chạy: `https://supabase.com/dashboard/project/xlyfwvknsbxtdkyujfdc/sql/2897b44e-ec4d-473b-b27d-4f44a72d3dd0`.

Đang chờ xác nhận tại thời điểm thực thi vì SQL khởi tạo và migration có GRANT/RLS/RPC làm thay đổi quyền truy cập database. Chưa lấy khóa API test, chưa tạo admin lâu dài, chưa chạy live API hoặc thay đổi Render/production. Không coi việc project Healthy hoặc chuẩn bị SQL là test đã đạt.

## Kết quả SQL sau khi được cho phép thực thi

Người dùng đã cho phép khởi tạo schema/phân quyền, chạy migration và kiểm thử GĐ9A trên `nutrisnap-test`.

1. Baseline 01–11 chạy thành công; SELECT xác nhận 23 bảng public.
2. Migration 12 lần đầu tạo được `admin_imports` và `admin_execute(uuid,text,jsonb,text)`.
3. Bộ test SQL bắt lỗi thật `22P02`: `item->'food'-array[...]` bị phân tích theo ưu tiên toán tử không như mong muốn. Sửa thành `(item->'food')-array[...]` tại `jsonb_populate_record`; không thay đổi danh sách trường bị loại. Đã cập nhật file gốc và bản gom mã.
4. Migration đã sửa chạy thành công, rồi chạy lại và rollback. SELECT xác nhận `admin_rpc_removed=true`, `session_guard_kept=true`, `imports_kept=true`.
5. Chạy migration để bật lại và toàn bộ `supabase/tests/gd9a_admin_test.sql`. Kết quả cuối: `restored_and_sql_security_passed`, `remaining_profiles=0`, `remaining_foods=0`, `remaining_audits=0`.
6. Chạy lại offline sau sửa: 288 passed, 0 failed/error/skipped. Kiểm tra cú pháp PL/pgSQL của migration đạt.

Một lần chạy gộp trước đó gặp `Failed to fetch (api.supabase.com)`; không được tính là đạt. Đã kiểm tra trạng thái và chạy lại các bước có kết quả SQL rõ ràng như trên.

SQL test hiện có bao gồm GRANT chống tự nâng quyền/gọi RPC, bảo vệ last-admin/tự khóa, denial audit, preview không ghi dữ liệu, import idempotent/atomic, snapshot bữa ăn và audit bất biến/ép audit lỗi. Kết quả SQL không thay thế test FastAPI, Auth/PostgREST và Storage thật.

## Chạy lại khi triển khai Android GĐ9B — 26/10/2026

Bộ offline đạt 305/305, bộ live API/Auth/Storage trên `nutrisnap-test` đạt 16/16, không lỗi và không skip. Fixture RBAC được mở rộng thành 5 tài khoản tạm: super_admin, content_admin, support, user và user_b. Cả hai người dùng thường được thử chống tự nâng quyền qua PostgREST/`/me`/RPC và thử mọi phương thức API admin. Lỗi 503 của lần chạy trước không còn xuất hiện trong lượt chạy đạt này.

Ngoài FastAPI TestClient, script `backend/scripts/check_gd9b_http.py` đã mở server HTTP loopback và dùng curl với 5 tài khoản Supabase thật được tạo riêng cho kiểm thử. Lượt kiểm tra HTTP đầu tiên đạt 69 kiểm tra mã phản hồi; tài khoản thử được xóa sau khi chạy. Không dùng dữ liệu cá nhân, không ghi token hoặc mật khẩu vào báo cáo. Bằng chứng: [9A acceptance](gd9a_acceptance.json), [9B HTTP](gd9b_http.json).

Bằng chứng SQL ngày 25/10 vẫn khớp migration và test khi được script xác minh trong thời hạn 72 giờ; không tuyên bố chạy lại SQL ở lượt 9B. Email reset vẫn cần nghiệm thu thủ công. Render kiểm tra lại ngày 26/10 vẫn thiếu các route 9A; chưa triển khai production và không được coi kết quả project test là bằng chứng Render đã sẵn sàng.

[Báo cáo SQL máy đọc được](gd9a_supabase_sql_acceptance.json) ghi SHA-256 migration đã chạy. Tab kết quả:
`https://supabase.com/dashboard/project/xlyfwvknsbxtdkyujfdc/sql/bc8c1d5b-04bd-4da0-b9a1-f5e22e6df019`.

Chưa lấy/lưu khóa API test hoặc tạo admin lâu dài. Bước tiếp theo cần dùng publishable/secret key sẵn có của **project test** cho backend local; dự kiến lưu tại `backend/.env.gd9a-test`, đã xác minh bị Git bỏ qua. Production và Render vẫn chưa thay đổi.

## Cập nhật ngày 25/10 qua Supabase và Render connector

- Đã xác nhận hai project khỏe và đúng ref qua connector. Test có 25 bảng public, 0 profiles/foods; production có 6 tài khoản (đều role user), 230 món theo số liệu ước lượng của table inventory.
- Render `/health` và `/openapi.json` đều 200, vẫn chỉ có `/admin/ping` và `/admin/super-ping`. [Báo cáo hợp đồng Render](gd9a_render_contract.json). Service lấy repo `TranKien-2005/nutrisnap`, nhánh `main`, auto-deploy theo commit; không kích hoạt redeploy mã cũ.
- Security Advisor bắt quyền `anon` gọi `is_active_user()`. Đã thêm REVOKE cho PUBLIC/anon trong migration 12 và assertion tương ứng trong SQL test. Áp dụng trên test, chạy lại, rollback/bật lại và toàn bộ SQL security test qua connector đều đạt. Kết quả sau cùng: RPC admin tồn tại, anon_helper_execute=false, profiles/foods/audit_logs đều 0.
- Advisor còn cảnh báo `authenticated` gọi `is_active_user()` là có chủ đích cho RLS. Các thông báo RLS bật nhưng không có policy ở bảng nội bộ cũng có chủ đích để user không truy cập trực tiếp. Tham khảo [lint 0029](https://supabase.com/docs/guides/database/database-linter?lint=0029_authenticated_security_definer_function_executable) và [lint 0008](https://supabase.com/docs/guides/database/database-linter?lint=0008_rls_enabled_no_policy).
- Đã bổ sung test live cho mọi route admin từ chối user, denial 401 có audit, JWT cũ nhận vai trò mới, support không reset admin, upload Storage thật và TOTP aal1/aal2. Chưa tính các test mới là đạt khi chưa thực thi live.
- Script nghiệm thu hỗ trợ env test riêng và bằng chứng SQL đã chạy thật (cùng project/hash, trong 72 giờ), kiểm tra DSN đúng project và không chấp nhận publishable key trong trường secret. Test gate đã chạy 23/23; offline toàn bộ trước bổ sung gate cuối đạt 302/302.
- Người dùng đã cho phép dùng khóa của riêng test và tạo/xóa fixture. Đã lấy URL/publishable key qua connector, cấu hình file Git-ignored `backend/.env.gd9a-test`. Trường secret hiện đang chứa publishable key nên Auth admin trả 401/no_authorization; đã yêu cầu thay bằng secret key đúng. Chưa tạo được root test hoặc chạy suite API. Không lưu giá trị khóa vào báo cáo.

Production chưa có tài khoản quản trị. Việc chọn tài khoản thật để bootstrap và kiểm tra MFA trước rollout vẫn cần được xác định; không tự cấp quyền cho một trong các tài khoản hiện có. Chưa thực hiện thay đổi production hoặc deploy Render.

## Kiểm tra tiếp ngày 25/10 — lỗi đồng hồ máy chạy test

- Cấu hình test hiện đã có secret key hợp lệ và tài khoản root test. Đã làm mới phiên root thành công; thông tin chặn cấu hình key ở các mục trước là lịch sử.
- Chạy offline đạt 303/303 trước thay đổi lần này. Test gate bổ sung cho lệch giờ đạt 24/24; kết quả offline mới nằm trong `gd9a_offline_acceptance.json`.
- Lần live với phiên root mới chạy 12 case, 10 fail, 0 skip. Chẩn đoán JWT thật: ES256, issuer/audience đúng, nhưng `iat` ở tương lai khoảng 61 giây so với máy Windows, PyJWT trả `ImmatureSignatureError`. Không coi đây là bộ live đã đạt.
- `w32tm /resync` báo dịch vụ giờ chưa bật; thử bật `W32Time` bị Windows từ chối quyền. Cần người dùng đồng bộ giờ hệ điều hành. Không nới leeway, tắt kiểm tra `iat`, hoặc giả lập đồng hồ trong test để báo đạt.
- `accept_gd9a.py` đã thêm kiểm tra giờ từ phản hồi HTTPS của Supabase trước khi chạy suite; lệch hơn 10 giây sẽ dừng với `blocked_configuration`, không tạo fixture.
- Bổ sung 3 ca live: CRUD/alias/tìm không dấu/phân trang/xóa mềm/khôi phục có audit; preview cũ trả 409 không ghi đè; dashboard tổng hợp và user list tối thiểu. Các ca mới chưa được tính đạt khi chưa thực thi live.
- Dashboard bổ sung `new_users`, `scans`, `successful_scans`, `success_rate` ở cấp tổng cho khoảng ngày; `success_rate=null` khi chưa có lượt quét. Android dùng trực tiếp số server, không tự cộng `daily`.
- Đã áp dụng migration mới trên **nutrisnap-test**, chạy lại, rollback/bật lại và chạy bộ SQL security có assertion dashboard thành công. Trước/sau suite đều 1 profile root test, 0 food, 36 audit; fixture SQL còn 0. Audit cũ được giữ nguyên. Bằng chứng SQL đã cập nhật hash đúng mã hiện tại.

Sau khi đồng bộ giờ: làm mới phiên root bằng công cụ cục bộ, chạy lại lệnh `--live` mục 7 của tài liệu GĐ9A. Chỉ sau khi API/Auth/PostgREST/Storage/TOTP thật đạt mới chốt Đợt 1. Email reset tới hộp thư thật và rollout production/Render vẫn phải có bằng chứng riêng. Chưa bắt đầu Android GĐ9B theo yêu cầu hoàn tất 9A trước.

## Nghiệm thu live 31/10 và đối chiếu các lượt thất bại

Lệnh `accept_gd9a.py --live --test-project --sql-evidence` trên `nutrisnap-test`: offline 310/310, live API 16/16, không skip; lệch giờ 3,44 giây. Email reset vẫn chờ thủ công; production/Render không thay đổi. Không sửa assertion hay thêm retry vào test.
Chạy lặp riêng 5 lượt `stale_preview`, `role_change_rechecks`, `food_image_upload` (ngoài báo cáo nghiệm thu): 15/15 đạt, stale preview khoảng 6 giây. **Đây chỉ là không tái hiện, không phải bằng chứng đã sửa.**

Các lượt thất bại theo JUnit trong `backend/.tools/gd9a_acceptance/` (giờ UTC, thư mục này không vào Git):

| Lượt 25/10 | Test | Tín hiệu | Phân loại |
|---|---|---|---|
| 00:29 | 10/12 test | `INVALID_TOKEN`, 401 | Môi trường chạy test, suy ra: cùng mẫu với lượt 10:48 |
| 10:46:00 | 12/12, lỗi ở setup | `RATE_LIMIT_UNAVAILABLE` | Chưa xác định: nhánh này gom cả `APIError` và lỗi HTTP, JUnit không còn loại lỗi |
| 10:46:44 | 12/12, lỗi ở setup | `TOKEN_EXPIRED` | Công cụ kiểm thử: token root hết hạn |
| 10:48 | 10/12 test | `INVALID_TOKEN`, 401 | Môi trường: đồng hồ máy lệch khoảng 61 giây (`ImmatureSignatureError`) theo chẩn đoán đã ghi |
| 11:08 | `stale_preview` (140,8 giây) | 503 `ADMIN_DATABASE_UNAVAILABLE`, nhánh `httpx.HTTPError` | Mạng/kết nối backend tới Supabase; không rõ loại lỗi HTTP cụ thể |
| 11:18 | `role_change_rechecks` (19,3 giây), `food_image_upload` (34,9 giây) | `503 == 200`, không còn mã lỗi | Chưa xác định: JUnit chỉ có status |
| 11:27 | `stale_preview` (138,4 giây) | 503, `httpx.ReadTimeout` khi `app.api.deps` đọc `profiles` | Mạng/độ trễ tới Supabase |

Không có lượt nào chứng minh được lỗi logic backend. Chưa loại trừ phía Supabase chậm, vì log chỉ thấy phía client.
`stale_preview` thất bại 2/6 lần có trong JUnit (kể cả lượt chẩn đoán nếu có chứa test này), chưa tính 5 lượt chạy lặp; các lượt lặp đạt nhưng không phủ điều kiện mạng xấu. Lượt 10:46:00 và 11:18 chưa có nguyên nhân gốc do log không giữ loại lỗi.

### Tổng hợp 4 lần thất bại 503/timeout (25/10, giờ UTC)

Số dòng trong JUnit thuộc phiên bản test lúc đó, không còn khớp hoàn toàn file hiện tại vì mã chỉ được commit từ 27/10.

| Lượt | Test | Bước thất bại | Mã lỗi | Nguyên nhân có bằng chứng |
|---|---|---|---|---|
| 11:08 | `test_real_stale_preview_rejected_without_overwriting_new_data` | Commit import cũ, dòng 233, kỳ vọng 409 | 503 `ADMIN_DATABASE_UNAVAILABLE`, "Không kết nối được", request `cf0858237da5` | Backend gặp `httpx.HTTPError` khi gọi admin RPC. Loại lỗi cụ thể: chưa xác định |
| 11:18 | `test_real_role_change_rechecks_existing_jwt` | Dòng 87, kỳ vọng 200; traceback có thêm dòng 93. Bước chính xác: chưa xác định | 503, mã lỗi không được ghi | Chưa xác định |
| 11:18 | `test_real_food_image_upload_strips_exif_and_invalid_image_leaves_no_object` | Dòng 365, kỳ vọng 200. Bước chính xác: chưa xác định | 503, mã lỗi không được ghi | Chưa xác định |
| 11:27 | `test_real_stale_preview_rejected_without_overwriting_new_data` | Đọc lại món sau commit, dòng 236, kỳ vọng 200 | 503, request `5914e7ced76c` | `httpx.ReadTimeout` khi `app.api.deps` đọc `profiles`, sau khoảng 125 giây. Commit trước đó trả `PT409` đúng kỳ vọng |

Đánh giá: không chặn nghiệm thu tự động vì không có bằng chứng sai logic, nhưng vẫn mở vì 2/4 chưa có nguyên nhân. Log hiện có không đủ phân loại thêm; không chạy lại thêm để tìm nguyên nhân. Nếu tái diễn, lưu loại lỗi và request_id của lượt đó.
