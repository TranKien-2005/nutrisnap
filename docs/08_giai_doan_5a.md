# 8. Giai đoạn 5A: Nhận diện món bằng AI (backend)

Bàn giao theo mục 12 (GĐ5, phần backend): gửi ảnh nhận về danh sách món + dinh dưỡng; lưu bữa ăn sau khi
người dùng chỉnh. Phần app Android là GĐ5B.

## 8.1. Tài liệu Gemini đã dùng (đối chiếu ngày 09/10/2026)

| Nội dung | Kết luận | Nguồn |
|---|---|---|
| Mô hình | `gemini-2.0-flash` đã ngừng; **`gemini-2.5-flash-lite` chỉ còn cho người dùng cũ** (gọi thử bằng khóa của dự án: lỗi 404 *"no longer available to new users"*); tài liệu khuyên dự án mới dùng `gemini-3.5-flash-lite` hoặc `gemini-3.8-flash`. Chọn **`gemini-3.5-flash-lite`** (bản stable, nhanh, rẻ) | [Models](https://ai.google.dev/gemini-api/docs/models) |
| SDK | `pip install google-genai` (bản 2.29.0), API **`client.interactions.create`** | [Libraries](https://ai.google.dev/gemini-api/docs/libraries) |
| Gửi ảnh | `{"type": "image", "data": <base64>, "mime_type": "image/jpeg"}`; tổng request < 20 MB; hỗ trợ JPEG, PNG, WebP, HEIC, HEIF | [Image understanding](https://ai.google.dev/gemini-api/docs/image-understanding) |
| Ép JSON | `response_format={"type": "text", "mime_type": "application/json", "schema": <JSON Schema>}` | [Structured output](https://ai.google.dev/gemini-api/docs/structured-output) |
| Hạn mức free | Không công bố số cố định trên tài liệu; xem tại AI Studio. Tính **theo dự án**, không theo khóa; reset 0 giờ giờ Thái Bình Dương; vượt hạn mức trả 429. **Dự án của nhóm (AI Studio, 09/10/2026): `gemini-3.5-flash-lite` 15 RPM · 250.000 TPM · 500 RPD** | [Rate limits](https://ai.google.dev/gemini-api/docs/rate-limits), [AI Studio](https://aistudio.google.com/rate-limit) |

Mẫu code ở mục 5.2 của tài liệu kế hoạch (`generate_content`, `gemini-2.5-flash-lite`) đã cũ; code GĐ5A dùng
API và mô hình theo tài liệu hiện hành. Đổi mô hình chỉ cần đổi biến môi trường `GEMINI_MODEL`.

## 8.2. API

### `POST /ai/recognize` (multipart)

| Trường | Kiểu | Ghi chú |
|---|---|---|
| `image` | file | JPEG / PNG / WebP, tối đa 8 MB (app đã nén về ~1024 px) |
| `meal_type` | text | `breakfast` / `lunch` / `dinner` / `snack`; bỏ trống thì tự chọn theo giờ Việt Nam |

Luồng xử lý: kiểm tra hạn mức → kiểm tra & chuẩn hóa ảnh → lưu Storage `meal-images/{user_id}/{yyyy}/{mm}/{uuid}.jpg`
→ gọi Gemini → ghi `ai_requests` → khớp `foods` → tính dinh dưỡng → trả kết quả. **Chưa lưu bữa ăn** (người dùng xác nhận ở U07).

Phản hồi (rút gọn, kết quả thật với ảnh phở):

```json
{
  "is_food": true, "meal_type": "lunch",
  "image_path": "7f0e.../2026/10/3c1a....jpg", "image_url": "https://...supabase.co/storage/v1/object/sign/...",
  "ai_request_id": 41, "model": "gemini-3.5-flash-lite",
  "items": [{
    "ai_name": "Phở bò", "confidence": 0.95, "low_confidence": false, "grams": 550,
    "status": "matched", "food_id": 11, "food_name": "Phở bò", "matched_by": "dataset_label",
    "kcal": 429.0, "protein": 26.9, "carb": 47.1, "fat": 13.2
  }],
  "total_kcal": 429.0, "has_unresolved": false, "scans_left_today": 19,
  "disclaimer": "Kết quả là ước lượng, hãy kiểm tra trước khi lưu."
}
```

`status` của từng món:

| status | Nghĩa | Số liệu |
|---|---|---|
| `matched` | Khớp món có số liệu | kcal, protein, carb, fat = số liệu / 100 g × số gam |
| `no_data` | Khớp món nhưng món chưa có số liệu (nước mía, lạp xưởng...) | **để trống**, app yêu cầu nhập tay |
| `not_found` | Không có trong CSDL | **để trống**, app cho chọn món khác hoặc nhập tay |

Mã lỗi: 401 chưa đăng nhập · 413 `IMAGE_TOO_LARGE` · 415 `UNSUPPORTED_IMAGE` · 429 `SCAN_LIMIT_REACHED` ·
502 `AI_BAD_RESPONSE` · 503 `AI_QUOTA_EXCEEDED` / `AI_UNAVAILABLE` / `AI_NOT_CONFIGURED` · 504 `AI_TIMEOUT`.

### `POST /meals` (JSON)

```json
{
  "meal_type": "lunch", "eaten_at": "2026-10-09T12:15:00+07:00",
  "image_path": "<image_path từ /ai/recognize>", "ai_request_id": 41, "note": null,
  "items": [
    {"food_id": 11, "grams": 400, "ai_label": "Phở bò", "ai_confidence": 0.95},
    {"food_id": 210, "grams": 300, "manual_kcal": 180},
    {"name": "Bánh nhà làm", "grams": 120, "manual_kcal": 350, "manual_protein": 6}
  ]
}
```

- Món có `food_id` và có số liệu: backend **tự tính lại** từ CSDL, bỏ qua mọi số calo app gửi.
- Món có `food_id` nhưng chưa có số liệu: bắt buộc `manual_kcal` (không thì 422 `FOOD_NO_DATA`).
- Món nhập tay (không `food_id`): bắt buộc `name` + `manual_kcal`.
- `image_path` phải nằm trong thư mục của chính người dùng; `ai_request_id` phải là lượt gọi AI của người dùng (RLS kiểm tra).
- Tổng của bữa do trigger CSDL tự cộng. Có thêm `GET /meals/{id}`.
- Món bị đổi tên so với AI **và** người dùng đã bật "Cho phép dùng ảnh để cải thiện AI" → ghi `ai_feedback` (pending).

## 8.3. Các file

| File | Vai trò |
|---|---|
| `app/services/image_service.py` | Kiểm tra nội dung ảnh, chặn bom giải nén, xoay theo EXIF, thu nhỏ, mã hóa lại JPEG (xóa EXIF / GPS) |
| `app/services/gemini_service.py` | Prompt mục 5.2, JSON Schema, gọi Gemini, thử lại, phân loại lỗi |
| `app/services/food_matching.py` | Khớp món: nhãn dataset → khớp chính xác / đầu chuỗi → tên AI chứa alias → gần giống → tên tiếng Anh |
| `app/services/ai_usage.py` | Hạn mức / ngày, ghi `ai_requests`, Storage (tải lên, xóa, signed URL) |
| `app/api/routes/ai.py`, `meals.py` | Hai endpoint |
| `app/schemas/ai.py` | Dữ liệu vào / ra (hiện trong Swagger) |
| `tests/test_ai_recognition.py` | 33 test, Gemini / Storage / CSDL giả lập |
| `scripts/eval_recognition.py` | Đánh giá trên bộ ảnh thật, xuất CSV + tỷ lệ đúng |

## 8.4. Độ ổn định với gói free

| Cơ chế | Cách làm |
|---|---|
| Thử lại | 429 / `RESOURCE_EXHAUSTED` / 5xx / timeout: tối đa 3 lần, chờ 1 s, 2 s, 4 s (+ ngẫu nhiên); 401 / 403 / 404 (khóa sai, mô hình sai) không thử lại |
| JSON hỏng | Thử lại đúng 1 lần; vẫn hỏng → 502 `AI_BAD_RESPONSE` |
| Thời gian | Mỗi lần gọi tối đa 25 s, tổng tất cả lần thử tối đa 50 s (giữ request dưới ~60 s) |
| Hạn mức người dùng | 20 lượt **thành công** / người / ngày (500 RPD của dự án ≈ 25 người dùng hết lượt mỗi ngày; 15 RPM nên script đánh giá giữ `--delay` ≥ 4 s) (giờ Việt Nam), sửa trong `app_settings.daily_scan_limit`; lượt lỗi do AI không bị trừ; tài khoản admin không giới hạn (để chạy đánh giá) |
| Ghi nhận | Mỗi lần gọi ghi 1 dòng `ai_requests`: người dùng, mô hình, `success` / `error` / `quota`, độ trễ, mã lỗi. **Không lưu ảnh hay nội dung trả lời** |
| Dọn ảnh | Ảnh không phải đồ ăn / nhận diện lỗi bị xóa ngay. Ảnh của lượt nhận diện mà người dùng không lưu bữa ăn vẫn còn: cần job dọn dẹp (đề xuất ở GĐ10) |

**Rủi ro Render gói free:** lần gọi đầu sau khi "ngủ" mất tới ~1 phút để khởi động, cộng thời gian Gemini (thường 6–11 s,
có lần lên 33 s do lần đầu quá thời gian rồi thử lại). App đặt timeout đọc 60 s (GĐ4) nên lần gọi đầu tiên sau khi
máy chủ ngủ có thể quá thời gian; app sẽ báo và cho thử lại. Xử lý ảnh trên server nhẹ (ảnh ≤ 1024 px, vài chục ms),
không có nguy cơ hết RAM 512 MB.

## 8.5. Kết quả đánh giá thử (8 ảnh, Wikimedia Commons)

`scripts/eval_recognition.py`, backend chạy với Gemini thật, `gemini-3.5-flash-lite`:

| Ảnh | Nhãn đúng | AI trả | Kết quả |
|---|---|---|---|
| pho_bo_1, pho_bo_2 | Phở bò | Phở bò (0,95) | Đúng |
| com_tam | Cơm tấm sườn bì chả | Cơm tấm sườn chả bì trứng (0,95) | Sai ¹ |
| banh_mi | Bánh mì thịt | Bánh mì thịt (0,95) | Đúng |
| bun_bo_hue | Bún bò Huế | Phở bò (0,95) | **Sai (AI nhầm)** |
| cha_gio | Chả giò | Chả giò chiên (0,95) | Đúng ² |
| banh_xeo | Bánh xèo | Bánh xèo (0,95) | Đúng |
| ban_phim (bàn phím) | không phải đồ ăn | is_food = false | Đúng |

**Top-1: 6/8 = 75%; độ trễ trung vị ~6,9 s.** Mẫu quá nhỏ để kết luận; báo cáo cần ≥ 30 ảnh tự chụp (mục 12).

Những điều học được từ lần đánh giá này (nên đưa vào báo cáo):
1. ¹ AI đảo thứ tự từ ("sườn chả bì" thay vì "sườn bì chả") nên khớp vào "cơm tấm sườn". Đã bổ sung 6 tên gọi khác
   cho món cơm tấm sườn bì chả; kiểm tra lại thì khớp đúng.
2. ² Lần chạy đầu "Chả giò chiên" bị khớp nhầm sang **"Gà rán"** (tìm gần giống chọn "gà chiên giòn"). Đã sửa thuật
   toán: ưu tiên tên gọi dài nhất nằm trọn trong tên AI ("**chả giò** chiên" → chả giò) trước khi tìm gần giống;
   thêm test hồi quy `test_match_ai_name_longer_than_alias`.
3. Nhãn dữ liệu cũng có thể sai: ảnh tên "gỏi cuốn" trên Wikimedia thực ra là chả giò chiên; ảnh "cơm tấm" có đủ bì chả.
   Phải xem ảnh trước khi kết luận AI sai.
4. Lỗi thật của AI: bún bò Huế bị nhận thành phở bò (đều là bún / phở nước bò). Đây là nhóm món dễ nhầm, phù hợp
   để bàn ở chương Đánh giá và là lý do có bước người dùng xác nhận (U07).

Nguồn ảnh (giấy phép tự do, chỉ dùng để đánh giá, không đưa vào repo): Wikimedia Commons — "Beef Pho (M) - Milk No Sugar.jpg" (CC0),
"Pho Bo by Banh & Mee in Kirkgate Market.jpg" (CC0), "Com-Tam-2008.jpg" (CC BY-SA 3.0), "Banh mi thit Nhu Lan.jpg"
(CC BY-SA 2.0), "Bun-Bo-Hue-from-Huong-Giang-2011.jpg" (CC BY 3.0), "Rollos goi cuon, Mazatlán, 31 de mayo de 2023.jpg"
(CC0), "Bánh xèo 1.jpg" (CC BY-SA 2.0), "Backlit keyboard.jpg" (CC BY-SA 4.0).

## 8.6. Cách thử

**Swagger** (`https://nutrisnap-api-7oc3.onrender.com/docs`):
1. `POST /auth/login` → *Try it out* → nhập email / mật khẩu → copy `access_token`.
2. Bấm **Authorize** (góc trên phải) → dán token → Authorize.
3. `POST /ai/recognize` → chọn ảnh → Execute. Copy `image_path`, `ai_request_id`, `food_id`.
4. `POST /meals` → dán JSON như mục 8.2 → Execute → kiểm tra `kcal` do backend tính.

**curl:**
```bash
TOKEN=$(curl -s -X POST $URL/auth/login -H "Content-Type: application/json" \
  -d '{"email":"ban@gmail.com","password":"..."}' | python -c "import sys,json;print(json.load(sys.stdin)['access_token'])")
curl -X POST $URL/ai/recognize -H "Authorization: Bearer $TOKEN" -F "image=@pho.jpg" -F "meal_type=lunch"
```

**Test tự động:** `.venv\Scripts\python -m pytest -q` (118 passed).

**Đánh giá trên bộ ảnh của nhóm** (dùng tài khoản admin để không bị giới hạn 20 lượt / ngày):
```powershell
# labels.csv: filename,expected   (expected = code món trong data/foods/foods_vn.csv, hoặc not_food)
.venv\Scripts\python scripts\eval_recognition.py --images D:\anh_test --labels D:\anh_test\labels.csv `
    --backend-url https://nutrisnap-api-7oc3.onrender.com --email <admin> --password <...> --out ketqua.csv
```
CSV kết quả: file, nhãn đúng, nhãn AI, code món khớp, status, đúng / sai top-1, có trong kết quả, độ tin cậy, độ trễ, mọi món AI trả.

## 8.7. Checklist nghiệm thu GĐ5A

- [x] Ảnh phở / cơm tấm trả JSON đúng cấu trúc, món + gam + calo (backend chạy local với Gemini thật)
- [x] Ảnh không phải đồ ăn trả `is_food = false`, danh sách rỗng, ảnh bị xóa khỏi Storage
- [x] Món chưa có số liệu không bị điền số (nhận diện: `no_data`, số trống; lưu bữa: 422 `FOOD_NO_DATA` nếu không nhập tay)
- [x] Vượt giới hạn trả 429 thân thiện, không tốn lượt gọi AI
- [x] `ai_requests` có bản ghi (mô hình, trạng thái, độ trễ; không có ảnh)
- [x] Khóa không có trong log (0 lần) và không có trong Git (kể cả lịch sử)
- [x] `/meals` tự tính lại dinh dưỡng (gửi `manual_kcal` sai vẫn lưu đúng 312 kcal cho 400 g phở)
- [x] Trên Render: đã đổi `GEMINI_MODEL` thành `gemini-3.5-flash-lite`; thử thật ngày 09/10/2026: ảnh phở → Phở bò (0,95, 12,2 s), ảnh bàn phím → `is_food = false` (7,3 s)
- [ ] Đánh giá ≥ 30 ảnh món Việt tự chụp (số liệu cho báo cáo)

## 8.8. Việc cần làm trên Render

(Đã làm xong.) Lúc đầu biến `GEMINI_MODEL` trên Render là `gemini-2.5-flash-lite` (giá trị cũ từ lần tạo Blueprint; sửa `render.yaml`
không tự cập nhật biến đã có). Render → service **nutrisnap-api** → **Environment** → sửa `GEMINI_MODEL` =
`gemini-3.5-flash-lite` → **Save Changes**. Kiểm tra: `/health?deep=true` phải hiện `"ai": {"model": "gemini-3.5-flash-lite", ...}`.

## 8.9. Điểm quan trọng khi bảo vệ

1. **Vì sao backend tự tính lại dinh dưỡng:** app có thể bị sửa đổi hoặc gửi số đã làm tròn; nguồn sự thật duy nhất
   là bảng `foods` (có trích dẫn nguồn). AI chỉ nhận diện món và ước lượng gam, không tự đưa ra calo (mục 1 tài liệu kế hoạch).
2. **Không bịa số liệu:** món chưa có số liệu trả `no_data` với số trống; người dùng phải tự nhập, và món nhập tay được ghi rõ.
3. **Hết hạn mức:** thử lại có độ trễ tăng dần (tránh dồn dập làm tình trạng tệ hơn), giới hạn tổng thời gian,
   phân biệt lỗi tạm thời (429 / 5xx, thử lại) với lỗi cấu hình (404 mô hình sai, không thử lại);
   giới hạn 20 lượt / người / ngày để một người không dùng hết hạn mức của cả dự án.
4. **Riêng tư:** chỉ gửi ảnh + prompt cố định cho Gemini (không tên, email, user_id); ảnh được mã hóa lại nên mất toàn bộ
   EXIF (tọa độ GPS, hãng máy); bucket private, xem qua signed URL hết hạn sau 1 giờ; ảnh không phải đồ ăn bị xóa ngay;
   `ai_requests` không lưu ảnh; phản hồi nhận diện sai chỉ ghi khi người dùng bật chia sẻ (mặc định tắt).
5. **Kiểm tra file bằng nội dung:** đổi đuôi `.exe` thành `.jpg` vẫn bị từ chối (415) vì Pillow đọc chữ ký file.
6. **Đánh giá trung thực:** phân biệt lỗi AI, lỗi khớp món và lỗi nhãn; ví dụ thật "chả giò chiên → gà rán" được phát hiện
   nhờ script đánh giá và đã có test hồi quy.
