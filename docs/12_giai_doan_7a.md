# 12. Giai đoạn 7A: Thống kê, nước uống, cân nặng (backend)

Bàn giao theo mục 12 (GĐ7, phần backend): U12 (thống kê, biểu đồ), U13 (nước uống), U14 (cân nặng).
App Android (biểu đồ MPAndroidChart) là GĐ7B.

## 12.1. Quyết định thiết kế quan trọng

| Vấn đề | Quyết định | Lý do |
|---|---|---|
| **Nguồn tổng** | Hàm SQL `stats_days` cộng `meals.total_*` theo ngày giờ Việt Nam: CÙNG nguồn với `/stats/daily` và `/meals` của GĐ6 (tổng bữa do trigger CSDL cộng từ `meal_items`) | Mọi màn hình cùng một con số; test tích hợp đối chiếu từng ngày với số tính tay từ dòng thô |
| **Gom ở đâu** | `GROUP BY` trong PostgreSQL (hàm `stats_days`, `stats_top_foods`, `weight_days`), Python chỉ xử lý ≤ 366 dòng đã gom | 1 năm ≈ 1.000+ bữa, 5.000+ món: kéo hết về Render (512 MB, CPU yếu) sẽ chậm; gom sẵn chỉ còn 366 dòng |
| **Mục tiêu theo ngày** | Mục tiêu của ngày D = bản ghi `goals` **mới nhất được tạo trước khi ngày D kết thúc** (giờ VN). Ngày trước cả mục tiêu đầu tiên: dùng mục tiêu đang hoạt động (giống `/stats/daily`) | `goals` giữ lịch sử (đổi mục tiêu = thêm dòng mới, tắt dòng cũ), nên ngày cũ luôn so với mục tiêu lúc đó. Đổi mục tiêu lúc 12:00 thì cả ngày đó dùng mục tiêu mới |
| **Ngày không ghi** | `logged = false` khi ngày không có bữa nào; **không tính vào trung bình**. Ngày chỉ uống nước lọc (0 kcal) là `logged = true, kcal = 0` và CÓ tính | Không ghi ≠ không ăn; nếu tính là 0 kcal thì trung bình bị kéo thấp sai lệch |
| **Đạt mục tiêu** | \|đã ăn − mục tiêu\| ≤ **10%** × mục tiêu (`app_settings.goal_tolerance_pct`, admin chỉnh ở A13). Biên đúng 10% vẫn tính đạt | Sai số ước lượng khẩu phần / nhận diện AI thường 10–20%: đòi khớp tuyệt đối là không thực tế; ±20% thì "đạt" mất ý nghĩa |
| **Tỷ lệ macro** | % năng lượng: protein × 4, carb × 4, fat × 9 kcal/g; làm tròn 1 chữ số bằng phương pháp **phần dư lớn nhất** để tổng **đúng 100,0** | Làm tròn từng số riêng có thể ra 99,9 hoặc 100,1 |
| **Top món** | Món trong CSDL gom theo `food_id`; món nhập tay gom theo tên đã chuẩn hóa (không dấu, chữ thường) | "Bánh nhà làm" và "banh nha lam" là một món |
| **Nhiều lần cân / ngày** | Lưu **mọi** lần ghi; biểu đồ dùng **lần ghi cuối của ngày** (`weight_days`). `profiles.weight_kg` = lần ghi **mới nhất theo thời gian** (ghi bù ngày cũ không đè cân nặng hiện tại; xóa lần mới nhất thì hồ sơ quay về lần trước) | Giữ lịch sử đầy đủ mà biểu đồ vẫn 1 điểm / ngày |
| **Cân nặng bất thường** | Chênh ≥ 2 kg trong ≤ 2 ngày, hoặc ≥ 5% cân nặng trong ≤ 30 ngày → 409 `WEIGHT_UNUSUAL` để app hỏi "có nhập nhầm không?"; gửi lại `confirm_unusual: true` là lưu | Dao động nước trong ngày ~1–2 kg là bình thường; vượt ngưỡng thường là gõ nhầm. Không chặn cứng |
| **Không tự đổi mục tiêu** | `POST /weight` chỉ trả `goal_suggestion` (mục tiêu tính theo công thức với cân nặng mới, chênh bao nhiêu, có nên tính lại: chênh ≥ 50 kcal). Đổi khi người dùng xác nhận: `POST /me/goal/recalculate` | Mục tiêu là quyết định của người dùng; giữ lịch sử để thống kê cũ không đổi |
| **Thông tin cân nặng** | Chỉ trả giá trị, chênh lệch, khoảng cách tới mục tiêu (số dương: còn giảm, âm: còn tăng). Không có lời khen / chê | Tránh tạo áp lực, phù hợp hướng dẫn an toàn (mục 11 tài liệu kế hoạch) |
| **Mục tiêu nước** | `goals.water_ml` nếu có. Chưa có: **gợi ý 35 ml × kg** (BR11, làm tròn 50 ml, kẹp 1.500–4.000 ml), ghi rõ là **mức tham khảo**. Người dùng tự đặt: `PUT /me/goal/water` (500–6.000 ml) | Xem 12.3 |
| **Công thức mục tiêu ở server** | `services/goal_calculator.py` = bản Python của `CalorieCalculator.java`, CÙNG công thức và cách làm tròn (Java `Math.round` = làm tròn nửa lên; Python `round()` làm tròn về số chẵn nên phải tự viết `round_half_up`) | Test đối chiếu đúng 6 ví dụ của test Android |

## 12.2. Migration `supabase/08_gd7.sql`

Chạy lại nhiều lần được; hoàn tác ở cuối file. Không đổi bảng / cột nào (bảng `water_logs`, `weight_logs`,
`goals`, index `user_id + thời gian` đã có từ GĐ2).

| Thay đổi | Vai trò |
|---|---|
| `app_settings.goal_tolerance_pct = 10` | Dung sai "đạt mục tiêu" |
| Hàm `stats_days(from, to, tz)` | Mỗi ngày 1 dòng: kcal / macro, số bữa, nước, mục tiêu của ngày đó (`LEFT JOIN LATERAL` lấy goals theo thời điểm hiệu lực). Từ chối khoảng > 366 ngày |
| Hàm `stats_top_foods(from, to, tz, limit)` | Món ghi nhiều nhất |
| Hàm `weight_days(from, to, tz)` | Lần cân cuối mỗi ngày (`row_number() over (partition by ngày order by logged_at desc)`) |

Cả 3 hàm là SECURITY INVOKER và lọc `auth.uid()`: gọi bằng token người dùng nên RLS áp dụng, B không đọc được số của A.

## 12.3. Mục tiêu nước: công thức và nguồn

- **35 ml × kg cân nặng** (BR11 của dự án): quy ước thực hành phổ biến dạng "30–35 ml/kg/ngày" cho người trưởng thành
  (ví dụ [OncoLink – Determining Fluid Requirements](https://www.oncolink.org/blogs/determining-fluid-requirements)).
  Nhóm **không tìm được hướng dẫn gốc chính thức** đặt ra đúng con số này, nên app ghi rõ "mức tham khảo".
- Đối chiếu: **EFSA (2010)** khuyến nghị lượng nước đủ (Adequate Intake) **2,0 L/ngày cho nữ, 2,5 L/ngày cho nam**,
  tính TỔNG nước gồm cả nước trong thức ăn, ở điều kiện nhiệt độ và vận động vừa phải
  ([EFSA Journal 2010;8(3):1459](https://dx.doi.org/10.2903/j.efsa.2010.1459)). Ví dụ 52 kg × 35 = 1.820 → 1.800 ml,
  65 kg → 2.300 ml: cùng khoảng với EFSA.
- Kẹp gợi ý trong 1.500–4.000 ml; câu lưu ý luôn kèm trong phản hồi (người có bệnh tim, thận hỏi bác sĩ).

## 12.4. API mới

| Phương thức | Đường dẫn | Ghi chú |
|---|---|---|
| GET | `/stats/range?from=&to=` | Mỗi ngày: `logged`, kcal / macro, `meal_count`, `water_ml`, `goal` của ngày đó, `status` (not_logged / no_goal / under / on_target / over), `diff_kcal`. Mặc định 7 ngày gần nhất; tối đa 366 ngày; `to` không ở tương lai |
| GET | `/stats/summary?from=&to=` | `days_logged`, `days_not_logged`, `totals`, `average_per_logged_day`, `days_on_target / over / under`, `average_goal_kcal`, `macro_energy_pct`, `water`, `top_foods` |
| POST | `/water` | `{"amount_ml": 250, "logged_at": null}`; 1–2.000 ml / lần, tổng ngày ≤ 10.000 ml (422 `WATER_DAY_LIMIT`); trả cả ngày |
| GET | `/water?date=` | Các lần ghi, tổng, mục tiêu (`source`: goal / suggested), còn lại |
| DELETE | `/water/{id}` | 204; hoàn tác lần ghi nhầm |
| GET | `/water/range?from=&to=` | Tổng mỗi ngày + mục tiêu nước của ngày đó (biểu đồ) |
| POST | `/weight` | `{"weight_kg": 56.4, "logged_at": null, "confirm_unusual": false}`; 25–300 kg (khớp ràng buộc CSDL); trả `change`, `distance_to_target_kg`, `profile_weight_updated`, `goal_suggestion` |
| GET | `/weight?from=&to=` | Mặc định 30 ngày: `entries` (mọi lần ghi), `days` (1 điểm / ngày), đầu / cuối / chênh / min / max, khoảng cách tới mục tiêu |
| PUT / DELETE | `/weight/{id}` | Sửa / xóa; hồ sơ tự đồng bộ cân nặng mới nhất |
| POST | `/me/goal/recalculate` | Tính lại calo / macro theo cân nặng hiện tại, GIỮ loại mục tiêu, tốc độ, cân nặng mục tiêu, mục tiêu nước; thêm dòng goals mới (giữ lịch sử). 422 `TARGET_REACHED` nếu đang giảm cân mà đã tới mục tiêu |
| PUT | `/me/goal/water` | Tự đặt mục tiêu nước (sao chép mục tiêu hiện tại với `water_ml` mới) |

**Service dùng lại cho chatbot (GĐ8):** `stats_service.weekly_summary(db, tz)` trả 7 ngày gần nhất (tính cả hôm nay,
đánh dấu `today_partial`) kèm câu `text` tiếng Việt trung tính, ví dụ:
*"7 ngày qua (… đến …): ghi bữa ăn 6/7 ngày, trung bình 1.912 kcal/ngày (P 78 g, C 260 g, F 55 g). Mục tiêu trung bình
1.700 kcal; trong ±10%: 2 ngày, vượt: 4 ngày, thấp hơn: 0 ngày. Tỷ lệ năng lượng: … Món ăn nhiều nhất: …"*.
Chưa có endpoint riêng.

## 12.5. Các file

| File | Vai trò |
|---|---|
| `supabase/08_gd7.sql` | Migration (12.2) |
| `backend/app/services/stats_service.py` | Gọi hàm SQL; `day_out`, `summarize`, `macro_percentages`, `weekly_summary` |
| `backend/app/services/body_service.py` | Mục tiêu nước, cân nặng bất thường, khoảng cách mục tiêu, gợi ý tính lại |
| `backend/app/services/goal_calculator.py` | BR05–BR11 bản Python |
| `backend/app/api/routes/stats.py` | Thêm `/stats/range`, `/stats/summary`, `check_range` |
| `backend/app/api/routes/water.py`, `weight.py` | Nước, cân nặng |
| `backend/app/api/routes/me.py` | Thêm `/me/goal/recalculate`, `/me/goal/water` |
| `backend/app/schemas/body.py` | Dữ liệu vào / ra |
| `backend/scripts/seed_stats_demo.py` | Dữ liệu mẫu 30–60 ngày + dọn (chỉ tài khoản `@nutrisnap.test`) |
| `backend/tests/test_gd7_logic.py` | 16 unit test |
| `backend/tests_live/test_gd7_live.py` | 8 test tích hợp |

## 12.6. Dữ liệu mẫu

```powershell
cd backend
.venv\Scripts\python scripts\seed_stats_demo.py --email demo@nutrisnap.test --create --days 45   # tạo tài khoản + dữ liệu
.venv\Scripts\python scripts\seed_stats_demo.py --email demo@nutrisnap.test --days 45            # tạo lại (xóa dữ liệu cũ trước)
.venv\Scripts\python scripts\seed_stats_demo.py --email demo@nutrisnap.test --clean              # chỉ dọn
```

Script từ chối mọi email không kết thúc bằng `@nutrisnap.test`. Dữ liệu tạo ra: 3–4 bữa / ngày từ 11 món có số liệu
thật (số dinh dưỡng tính từ `foods`), mỗi ngày thứ 4 trong chu kỳ 7 ngày **không ghi gì**, 1 ngày **chỉ uống nước lọc
(0 kcal)**, ngày chia hết cho 9 có bữa phụ gà rán (**vượt mục tiêu**), **đổi mục tiêu** 2.000 → 1.700 kcal lúc 12:00
ngày giữa khoảng, bữa **23:59** và **00:01** ở hai ngày liền nhau, nước 4–8 ly / ngày, cân nặng 2 ngày / lần
(58 → ~56 kg) có 1 ngày cân 2 lần. Script in ra danh sách các ngày đặc biệt để đối chiếu.

## 12.7. Cách thử

**Swagger:** đăng nhập tài khoản demo → Authorize → `GET /stats/range` (để trống from / to = 7 ngày) →
`GET /stats/summary?from=…&to=…` → `POST /water` `{"amount_ml": 250}` → `DELETE /water/{id}` →
`POST /weight` `{"weight_kg": 70}` (chênh lớn → 409) → gửi lại với `"confirm_unusual": true` →
xem `goal_suggestion` → `POST /me/goal/recalculate` nếu muốn áp dụng.

**curl:**
```bash
curl "$URL/stats/range?from=2026-09-01&to=2026-09-30" -H "$H"
curl "$URL/stats/summary?from=2026-09-01&to=2026-09-30" -H "$H"
curl -X POST "$URL/water" -H "$H" -H "Content-Type: application/json" -d '{"amount_ml":250}'
curl "$URL/water/range?from=2026-09-24&to=2026-09-30" -H "$H"
curl -X POST "$URL/weight" -H "$H" -H "Content-Type: application/json" -d '{"weight_kg":56.4}'
curl -X POST "$URL/me/goal/recalculate" -H "$H"
```

**Test tự động** (thư mục `backend`):
```powershell
.venv\Scripts\python -m pytest -q                                   # 154 unit test
$env:RUN_LIVE_TESTS=1; .venv\Scripts\python -m pytest tests_live -v  # 15 test tích hợp (GĐ6 + GĐ7), ~2 phút
```

## 12.8. Kết quả kiểm thử (09/10/2026)

- Unit test: **154 passed** (138 cũ + 16 mới).
- Tích hợp: **15 passed** (7 GĐ6 + 8 GĐ7), không còn tài khoản test sau khi chạy.

| Test tích hợp GĐ7 | Kiểm tra |
|---|---|
| `test_range_matches_hand_totals_daily_and_meals` | 40 ngày: kcal, protein, số bữa từng ngày của `/stats/range` = cộng tay từ dòng `meals` thô theo ngày giờ VN; 7 ngày đại diện (nửa đêm, 0 kcal, ngày đổi mục tiêu, không ghi, vượt, hôm nay) còn khớp `/stats/daily` và `/meals` |
| `test_not_logged_vs_zero_kcal_and_average` | Ngày không ghi: `logged = false`; ngày nước lọc: `logged = true, kcal = 0`; trung bình = tổng ÷ số ngày CÓ ghi; macro cộng 100; đạt + vượt + thấp = số ngày có mục tiêu |
| `test_old_goal_kept_after_goal_change` | Trước ngày đổi: 2.000 kcal, từ ngày đổi: 1.700 kcal |
| `test_midnight_meals_in_right_day` | 23:59 thuộc ngày trước, 00:01 thuộc ngày sau |
| `test_water_add_delete_limits` | Ghi 300 ml tăng tổng; 0 và 2.500 ml → 422; xóa → tổng về như cũ; `/water/range` khớp |
| `test_weight_never_changes_goals_and_recalculate_on_confirm` | Ghi cân nặng: goals KHÔNG đổi, hồ sơ cập nhật, có gợi ý; 10 / 400 kg → 422; chênh 5 kg → 409, xác nhận → lưu; xóa lần mới nhất → hồ sơ quay về; `recalculate` thêm đúng 1 goals, ngày cũ vẫn 2.000 kcal; ngày cân 2 lần: lưu 2, biểu đồ 1 điểm |
| `test_user_b_cannot_read_or_change_a` | B: range / summary / nước / cân nặng đều rỗng; xóa nước, sửa / xóa cân nặng của A → 404, dữ liệu A còn nguyên |
| `test_range_validation` | > 366 ngày, `from > to`, `to` tương lai → 422 |

**Chạy thật trên Render** (tài khoản tạm, 45 ngày dữ liệu mẫu 26/08–09/10/2026, đã xóa sau khi thử):
40 ngày có ghi / 5 ngày không ghi; đạt 13, vượt 5, thấp hơn 22 ngày; trung bình 1.692,6 kcal / ngày có ghi;
macro 22,5% / 43,3% / 34,2% (= 100%); top món: Cơm trắng 39, Rau muống xào tỏi 39, Phở bò 23 lần;
cân nặng 30 ngày 57,5 → 55,9 kg (14 lần ghi, 13 điểm biểu đồ), cách mục tiêu 0,9 kg; `POST /weight` trả gợi ý
1.464 kcal so với 1.700 hiện tại (mục tiêu mẫu đặt tay, không theo công thức, nên chênh lớn) và **không** đổi goals.

**Ví dụ tính tay** (unit test `test_not_logged_days_excluded_but_zero_kcal_logged_day_counts`): 4 ngày với mục tiêu
2.000 kcal: 2.000 kcal (đạt), không ghi, 0 kcal (có ghi, thấp hơn), 2.600 kcal (vượt) → `days_logged = 3`,
trung bình = (2.000 + 0 + 2.600) ÷ 3 = **1.533,3** kcal (không phải ÷ 4 = 1.150); đạt 1, vượt 1, thấp 1.

## 12.9. Checklist nghiệm thu GĐ7A

- [x] Dữ liệu mẫu cho thống kê khớp tính tay (40 ngày, từng ngày) và khớp `/stats/daily`, `/meals`
- [x] Ngày không ghi được xử lý đúng (không tính vào trung bình; khác ngày ghi 0 kcal)
- [x] Mục tiêu cũ không bị đổi ngầm (ngày cũ giữ mục tiêu lúc đó, kể cả sau `recalculate`)
- [x] Tỷ lệ macro cộng đúng 100%
- [x] Bữa 23:59 và 00:01 vào đúng ngày
- [x] RLS đúng giữa hai người dùng (thống kê, nước, cân nặng)
- [x] Ghi cân nặng không tự đổi goals; chỉ đổi khi gọi `/me/goal/recalculate`
- [x] Giá trị ngoài khoảng bị từ chối; chênh bất thường được hỏi lại (không chặn cứng)
- [x] Xóa lần ghi nước cập nhật đúng tổng ngày
- [x] Migration chạy lại được, có hoàn tác; truy vấn gom bằng SQL, có index user_id + thời gian

## 12.10. Điểm quan trọng khi bảo vệ

1. **Ngày không ghi ≠ 0 kcal:** giải thích bằng ví dụ 1.533 vs 1.150 kcal ở 12.8.
2. **Mục tiêu theo thời điểm hiệu lực:** `goals` chỉ thêm, không sửa; truy vấn `LATERAL ... created_at < cuối ngày
   ORDER BY created_at DESC LIMIT 1`.
3. **Gom bằng SQL:** 366 dòng thay vì hàng nghìn; index `(user_id, eaten_at desc)` dùng cho lọc theo khoảng thời gian.
4. **Một nguồn số liệu:** range / summary / daily / meals cùng cộng `meals.total_*`, có test đối chiếu từng ngày.
5. **Tôn trọng người dùng:** cân nặng chỉ thông tin trung tính; không tự đổi mục tiêu; số bất thường thì hỏi lại chứ không chặn.
6. **Không bịa số:** mọi tổng từ dữ liệu đã lưu; dữ liệu mẫu cũng tính từ bảng `foods`; mục tiêu nước ghi rõ nguồn và "tham khảo".
