# 10. Giai đoạn 6A: Nhật ký, thống kê ngày, món tự tạo (backend)

Bàn giao theo mục 12 (GĐ6, phần backend): U08 (tìm món, khẩu phần), U09 (món tự tạo, đề xuất),
U10 (nhật ký: xem, sửa, xóa, sao chép), U11 (số liệu trang chủ). App Android là GĐ6B.

## 10.1. Quyết định thiết kế quan trọng

| Vấn đề | Quyết định | Lý do |
|---|---|---|
| **Múi giờ** | `?date=2026-10-10` = khoảng **[00:00, 24:00) giờ Việt Nam**, đổi ra UTC: `[2026-10-09 17:00Z, 2026-10-10 17:00Z)` rồi lọc `eaten_at` (kiểu `timestamptz`). Khoảng nửa mở: 00:00:00 thuộc ngày mới | Lọc theo ngày UTC thì bữa lúc 00:30 sáng (= 17:30 UTC hôm trước) bị tính nhầm sang hôm trước. Mọi endpoint theo ngày dùng chung `services/daytime.py` |
| **Nguồn tổng** | Tổng **bữa** = cột `meals.total_*` do **trigger CSDL** `recalc_meal_totals` cộng từ `meal_items` sau mọi lần thêm / sửa / xóa món. Tổng **ngày** = cộng `meals.total_*` của **đúng tập bữa** mà `GET /meals?date=` trả về (cùng hàm `meals_in_range`, cùng khoảng giờ) | Không có "bộ đếm" riêng nào để lệch: xóa bữa thì bữa biến mất khỏi cả hai; sửa món thì trigger cập nhật tổng bữa trong cùng transaction. Không tính lại từ `meal_items` ở API để truy vấn trang chủ nhẹ (chỉ đọc vài cột) |
| **Sửa món trong bữa** | Hàm SQL `replace_meal_items` xóa và thêm món **trong một transaction** | Lỗi giữa chừng thì hoàn tác hết, không bao giờ còn bữa mất món hoặc món nhân đôi |
| **Lịch sử khi admin sửa số liệu món gốc** | `meal_items` lưu `name_snapshot` + kcal / macro **tại thời điểm ghi**. Sửa bữa mà món **không đổi `food_id` và số gam** thì giữ nguyên số đã ghi; đổi số gam / đổi món thì tính theo số liệu **hiện tại**. Sao chép bữa tính theo số liệu hiện tại | Lịch sử không bị đổi ngầm (thống kê tuần trước không tự thay đổi); khi người dùng chủ động sửa thì dùng số liệu mới nhất. Món riêng bị xóa thì **xóa mềm** để bữa cũ vẫn trỏ được tới món |
| **Món nhập tay** | Cột mới `meal_items.is_manual` | Trước đây chỉ suy ra qua `food_id is null`, sai với món có trong CSDL nhưng chưa có số liệu (nước mía) |
| **Mục tiêu trong ngày** | Bản ghi `goals` mới nhất được tạo **trước khi ngày đó kết thúc**; chưa có thì dùng mục tiêu đang hoạt động | Đổi mục tiêu hôm nay không làm đổi kết quả "còn lại / vượt" của hôm qua |
| **Món riêng / đề xuất** | Cùng là dòng `foods` với `owner_id` = người tạo. Món riêng: `status = approved`, `suggested_at` null. Đề xuất: `status = pending`, `suggested_at` = lúc gửi | Tận dụng RLS sẵn có của GĐ2: chỉ người tạo thấy. Người dùng không có quyền ghi cột `status` nên không tự duyệt được |
| **Xóa bữa có ảnh** | Xóa dòng `meals` trước (món xóa theo `ON DELETE CASCADE`), rồi xóa file trong Storage | Nếu xóa ảnh trước mà xóa bữa lỗi, bữa còn lại trỏ tới ảnh không tồn tại. Ảnh trong `ai_feedback` cũng mất theo: quyền xóa dữ liệu của người dùng được ưu tiên |
| **Sao chép bữa** | Bữa mới không mang ảnh, `ai_request_id`, `ai_label`; `source = manual` | Hai bữa dùng chung một file thì xóa bữa này làm hỏng ảnh bữa kia; bản sao không phải một lượt nhận diện |

## 10.2. Migration `supabase/07_gd6.sql`

Chạy lại nhiều lần được (`IF NOT EXISTS`, `CREATE OR REPLACE`, `DROP POLICY IF EXISTS`); cách hoàn tác ở cuối file.

| Thay đổi | Vì sao schema cũ không đủ |
|---|---|
| `meal_items.is_manual boolean` (+ cập nhật dữ liệu cũ) | Ghi rõ nguồn "nhập tay" theo yêu cầu (xem 10.1) |
| `foods.suggested_at timestamptz` | Phân biệt món riêng và đề xuất; sau khi admin duyệt vẫn biết món từng là đề xuất. Cấp thêm quyền ghi `source_ref` để người đề xuất ghi nguồn số liệu |
| Bảng `food_servings(food_id, label, grams, sort_order)` + RLS | `foods.default_serving_g / serving_label` chỉ chứa **một** khẩu phần; U08 cần chọn chén / tô / đĩa. Không tự bịa khối lượng: chỉ hiện khẩu phần đã lưu, cộng "100 g" luôn có |
| Hàm `replace_meal_items(meal_id, items jsonb)` (SECURITY INVOKER) | Thay danh sách món trong một transaction; RLS vẫn áp dụng |

## 10.3. API mới / thay đổi

| Phương thức | Đường dẫn | Ghi chú |
|---|---|---|
| GET | `/meals?date=YYYY-MM-DD` | Mọi bữa trong ngày (giờ VN), cũ → mới, kèm món, signed URL ảnh (1 giờ), `totals` của ngày |
| GET | `/meals?from=&to=&page=&page_size=` | Khoảng ngày (tối đa 92 ngày), mới → cũ, phân trang (≤ 50 / trang), `total`, `has_more` |
| GET | `/meals/{id}` | Thêm `image_url`, `items[].is_manual` |
| PUT | `/meals/{id}` | Đổi `meal_type`, `eaten_at` (được sang ngày khác), `note`, `items` (danh sách **mới đầy đủ**; món cũ gửi kèm `id`) |
| DELETE | `/meals/{id}` | 204; xóa luôn ảnh trong Storage |
| POST | `/meals/{id}/copy` | `{"eaten_at": "...", "meal_type": null}` → 201, tính lại theo số liệu hiện tại |
| GET | `/stats/daily?date=` | Đã ăn, mục tiêu, còn lại, vượt, % calo, tổng theo loại bữa, số bữa, nước đã uống |
| GET | `/foods/{id}` | Thêm `servings` (khẩu phần mẫu, khẩu phần thêm, 100 g) |
| POST | `/foods/custom` | Món riêng; nhập **theo khẩu phần** như trên bao bì, backend đổi ra / 100 g |
| PUT / DELETE | `/foods/custom/{id}` | Chỉ chủ món; DELETE là xóa mềm |
| POST | `/foods/suggest` | `{"food": {...}}` (món mới) hoặc `{"from_food_id": 12}` (món riêng đã có), kèm `source_ref` → `pending` |
| GET | `/foods/mine?kind=all\|custom\|suggestion` | Món riêng và đề xuất của tôi, kèm `status`, `reject_reason` |

`GET /foods?q=` (U08) giữ nguyên từ GĐ3: không dấu, tên gọi khác, chịu sai chính tả nhẹ, index trigram.
App gợi ý nhanh bằng `page_size=8` và gọi sau khi người dùng ngừng gõ ~300 ms (đã làm ở GĐ5B).

**Kiểm tra món tự tạo:**

| Kiểm tra | Xử lý |
|---|---|
| Số âm, quá lớn | 422 (schema: kcal ≤ 5000 / khẩu phần, khẩu phần ≤ 2000 g) |
| Quy ra / 100 g vượt giới hạn (kcal > 900, protein / carb / fat > 100 g) hoặc protein + carb + fat > 100 g trên 100 g | 422 `NUTRITION_OUT_OF_RANGE` (không có thực phẩm nào như vậy, thường do nhập sai khối lượng) |
| kcal lệch > 25% **và** > 20 kcal so với 4×P + 4×C + 9×F | **Cảnh báo** trong `warnings`, vẫn lưu (số trên bao bì có thể làm tròn, có chất xơ / rượu) |
| Thiếu macro | Cảnh báo: thống kê macro sẽ thiếu món này |
| Trùng tên chính xác với món đã có | 409 `DUPLICATE_FOOD` kèm `details.existing` để gợi ý dùng món sẵn có; gửi lại `allow_duplicate: true` nếu vẫn muốn tạo. Đề xuất trùng món chung: luôn 409 |
| Tên gần giống | Trả `similar` (không chặn) |
| Giới hạn | 20 món mới / người / ngày, tối đa 300 món riêng, 5 đề xuất / người / ngày → 429 |

**Mã lỗi:** `MEAL_NOT_FOUND` 404 (cả bữa của người khác), `ITEM_NOT_FOUND` / `FOOD_NOT_FOUND` / `FOOD_NO_DATA` /
`EATEN_AT_IN_FUTURE` / `RANGE_TOO_LONG` 422, `DUPLICATE_FOOD` / `ALREADY_SUGGESTED` 409, `CUSTOM_FOOD_LIMIT` /
`CUSTOM_FOOD_DAILY_LIMIT` / `SUGGEST_DAILY_LIMIT` 429.

## 10.4. Các file

| File | Vai trò |
|---|---|
| `supabase/07_gd6.sql` | Migration (10.2) |
| `backend/app/services/daytime.py` | Ngày giờ VN ↔ khoảng UTC |
| `backend/app/services/meal_service.py` | Tính dinh dưỡng từng món (giữ / tính lại), đọc bữa theo khoảng, cộng tổng, ảnh |
| `backend/app/services/custom_food_service.py` | Đổi số liệu ra / 100 g, kiểm tra, trùng tên, giới hạn, khẩu phần |
| `backend/app/api/routes/meals.py` | POST / GET / PUT / DELETE / copy bữa ăn |
| `backend/app/api/routes/stats.py` | `/stats/daily` |
| `backend/app/api/routes/custom_foods.py` | Món riêng, đề xuất, món của tôi (include trước `foods.router`) |
| `backend/app/schemas/meals.py`, `schemas/foods.py`, `schemas/ai.py` | Dữ liệu vào / ra |
| `backend/tests/test_gd6_logic.py` | 20 unit test (không cần mạng) |
| `backend/tests_live/` | 7 test tích hợp với Supabase thật |
| `backend/pytest.ini` | `pytest` mặc định chỉ chạy `tests/` |

## 10.5. Cách thử

**Swagger** (`https://nutrisnap-api-7oc3.onrender.com/docs`): đăng nhập `POST /auth/login` → **Authorize** → thử
theo thứ tự `POST /meals` → `GET /meals?date=` → `GET /stats/daily` (so `consumed.kcal` với `totals.kcal`) →
`PUT /meals/{id}` → `POST /meals/{id}/copy` → `DELETE /meals/{id}` → `GET /stats/daily` lần nữa.

**curl:**
```bash
H="Authorization: Bearer $TOKEN"
curl "$URL/meals?date=2026-10-09" -H "$H"
curl "$URL/stats/daily?date=2026-10-09" -H "$H"
curl -X PUT "$URL/meals/20" -H "$H" -H "Content-Type: application/json" \
     -d '{"items":[{"id":31,"food_id":15,"grams":500}],"meal_type":"dinner"}'
curl -X POST "$URL/meals/20/copy" -H "$H" -H "Content-Type: application/json" -d '{"eaten_at":"2026-10-10T12:00:00+07:00"}'
curl -X DELETE "$URL/meals/20" -H "$H"
curl -X POST "$URL/foods/custom" -H "$H" -H "Content-Type: application/json" \
     -d '{"name_vi":"Bánh bông lan nhà làm","serving_label":"1 miếng","serving_g":60,"kcal":250,"protein":4,"carb":30,"fat":12.5}'
curl -X POST "$URL/foods/suggest" -H "$H" -H "Content-Type: application/json" -d '{"from_food_id":245,"source_ref":"Bao bì"}'
curl "$URL/foods/mine" -H "$H"
```

**Test tự động** (thư mục `backend`):
```powershell
.venv\Scripts\python -m pytest -q                                   # 138 unit test, không cần mạng
$env:RUN_LIVE_TESTS=1; .venv\Scripts\python -m pytest tests_live -v  # 7 test với Supabase thật (~3 phút)
```
Test tích hợp tạo 2 tài khoản tạm `gd6-*@nutrisnap.test`, chạy app thật với `.env` thật, xóa sạch tài khoản,
bữa ăn, món riêng và ảnh khi chạy xong.

## 10.6. Kết quả kiểm thử (09/10/2026)

- Unit test: **138 passed** (118 cũ + 20 mới).
- Tích hợp với Supabase thật: **7 passed** (171 s); sau khi chạy không còn tài khoản / món test nào.

| Test tích hợp | Kiểm tra |
|---|---|
| `test_daily_totals_match_meals_through_add_edit_delete_copy` | Sau mỗi bước thêm 2 bữa → sửa gam 400 → 500 → sao chép sang ngày sau 00:00 → đổi giờ ăn về ngày trước → xóa: `stats.consumed` = `meals.totals` = Σ `total_kcal` các bữa = Σ kcal các món, ở **cả hai ngày** |
| `test_midnight_meals_belong_to_correct_vietnam_day` | Bữa 00:30 và 23:59:59 thuộc đúng ngày; không xuất hiện ở ngày trước / sau |
| `test_user_b_cannot_read_edit_delete_or_copy_meal_of_a` | B nhận 404 cho GET / PUT / copy / DELETE bữa của A; bữa của A không đổi |
| `test_delete_meal_removes_image` | Bữa có ảnh trả signed URL; xóa bữa thì file biến mất khỏi Storage |
| `test_custom_food_private_and_suggestion_pending` | Món riêng: A tìm thấy, B không (tìm, xem, sửa, xóa, gắn vào bữa đều bị chặn); trùng "Phở bò" → 409 kèm gợi ý; đề xuất → `pending`; đề xuất món chung → 409; xóa mềm → hết trong tìm kiếm |
| `test_custom_food_in_meal_keeps_history_after_edit` | Sửa số liệu món gốc: bữa đã ghi giữ 300 kcal; sửa bữa không đổi gam → giữ; đổi gam → tính theo số liệu mới |
| `test_range_listing_paginates` | `from/to` phân trang, mới → cũ, `from > to` → 422 |

## 10.7. Checklist nghiệm thu GĐ6A

- [x] Tổng `/stats/daily` luôn bằng tổng các bữa của `GET /meals` cùng ngày sau chuỗi thêm, sửa, xóa, sao chép
- [x] Không lệch ngày quanh nửa đêm (00:30, 23:59:59, 00:00 thuộc đúng ngày giờ VN)
- [x] RLS đúng giữa hai người dùng: B không xem / sửa / xóa / sao chép bữa của A
- [x] Xóa bữa xóa ảnh trong Storage
- [x] Sửa số gam tính lại đúng; lịch sử không đổi ngầm khi số liệu món gốc thay đổi
- [x] Món riêng không lộ (không lọt vào kết quả tìm, chi tiết, bữa ăn của người khác)
- [x] Đề xuất ở trạng thái `pending`, có trong `/foods/mine`
- [x] Migration chạy lại được nhiều lần, có cách hoàn tác
- [ ] (Tùy chọn) "Bữa thường ăn" để thêm nhanh: chưa làm, có thể dùng `POST /meals/{id}/copy` thay thế

## 10.8. Điểm quan trọng khi bảo vệ

1. **Một nguồn sự thật cho con số trang chủ:** trigger CSDL giữ tổng bữa = tổng món; `/stats/daily` cộng đúng tập bữa
   mà nhật ký hiển thị bằng cùng một hàm, nên "trang chủ khớp nhật ký" là hệ quả của thiết kế, không phải do may mắn.
   Có test tự động kiểm tra sau từng thao tác.
2. **Múi giờ:** lưu UTC (`timestamptz`), hiển thị và gom theo ngày giờ Việt Nam; giải thích được ví dụ 00:30.
3. **Không tin app:** app chỉ gửi `food_id` + số gam; backend tính dinh dưỡng; món nhập tay được đánh dấu `is_manual`.
4. **Lịch sử bất biến:** snapshot trong `meal_items`; xóa mềm món riêng; sửa có chủ đích mới dùng số liệu mới.
5. **Bảo mật bằng RLS, không bằng `if` trong code:** mọi truy vấn chạy bằng token người dùng, nên kể cả quên lọc
   `user_id` cũng không lộ dữ liệu; trả 404 (không phải 403) để không tiết lộ bữa / món của người khác có tồn tại.
6. **Transaction:** thay danh sách món bằng một hàm SQL để không có trạng thái nửa vời.
