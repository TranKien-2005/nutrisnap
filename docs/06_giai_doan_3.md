# 6. Giai đoạn 3: Dữ liệu thực phẩm

Bàn giao theo mục 12: file CSV món ăn, endpoint tìm kiếm. Nghiệm thu: gõ "pho bo", "com tam"
tìm ra đúng món; mọi nhãn của dataset nhận diện đều có món tương ứng; không có dòng thiếu nguồn.

## 6.1. Nguyên tắc dữ liệu

1. **Không bịa số liệu.** Mỗi dòng có cột `source` + `source_ref` trích dẫn cụ thể. Dòng chưa có
   số liệu từ nguồn chính thống thì để trống và đánh dấu `needs_verification = true`.
2. **Nguyên liệu thô** (gạo, thịt, rau, trái cây...): lấy từ **USDA FoodData Central – SR Legacy**,
   đọc tự động từ file CSV chính thức bằng `backend/scripts/usda_fill.py`, kèm mã FDC.
   Ai cũng tra lại được tại `https://fdc.nal.usda.gov/food-details/<fdc_id>/nutrients`.
3. **Món chế biến Việt** (phở, bún bò, cơm tấm...): **phụ thuộc công thức** (lượng nước dùng, thịt,
   dầu mỡ khác nhau theo quán), USDA không có. Để trống, chờ điền từ **Bảng thành phần thực phẩm
   Việt Nam** (Viện Dinh dưỡng Quốc gia). App xử lý món chưa có số liệu như BR13: hiện "Chưa có dữ liệu"
   và yêu cầu người dùng chọn món khác hoặc nhập tay.
4. **Sản phẩm đóng gói** (mì gói, nước mắm): lấy theo nhãn dinh dưỡng trên bao bì.
5. Chọn đúng **trạng thái ăn được**: cơm = gạo đã nấu, rau = đã luộc, thịt = đã nấu chín.
   Dòng nào là số liệu dạng sống được ghi rõ trong tên ("Thịt ba chỉ (sống)", "Mực (sống)").

## 6.2. Thay đổi CSDL (`supabase/05_foods_gd3.sql`)

| Thay đổi | Lý do |
|---|---|
| `foods.code` (unique, dạng `pho-bo`) | Khóa ổn định để script nhập CSV **chạy nhiều lần không tạo trùng** (upsert theo code) và để ánh xạ nhãn dataset. Tên tiếng Việt không dùng làm khóa được vì hay bị sửa chính tả |
| `foods.food_kind` (dish / ingredient / drink / snack) | Phân biệt món chế biến (số liệu phụ thuộc công thức) với nguyên liệu thô |
| `foods.source_ref` | `source` chỉ cho biết loại nguồn; `source_ref` ghi cụ thể (mã FDC, số trang Bảng TPTP) |
| `foods.needs_verification` | Cột "cần xác minh" theo yêu cầu |
| `kcal_100g` cho phép NULL + `check (needs_verification or kcal_100g is not null)` | Món chưa có số liệu vẫn phải có trong `foods` để mọi nhãn nhận diện đều có bản ghi, nhưng **chỉ** được trống khi đã đánh dấu cần xác minh |
| `check (owner_id is not null or source_ref is not null)` | Món chung bắt buộc có nguồn |
| Bảng `food_dataset_labels (dataset, label, food_id)` | Ánh xạ tên lớp của mô hình nhận diện (GĐ5, GĐ11) sang món |
| Hàm `search_foods(q, page_size, page_offset)` mới | Xếp hạng 4 bậc + phân trang (mục 6.5) |

Người dùng **không** có quyền ghi 4 cột mới (GRANT theo cột ở GĐ2 không liệt kê), nên món riêng
không thể tự gắn `code` hay giả làm món "đã xác minh".

## 6.3. Template CSV và quy ước

File mẫu: [data/foods/foods_template.csv](../data/foods/foods_template.csv). Dữ liệu thật:
[data/foods/foods_vn.csv](../data/foods/foods_vn.csv) (192 món). Mở được bằng Excel (UTF-8 có BOM).

| Cột | Bắt buộc | Quy ước |
|---|---|---|
| `code` | Có | Chữ thường không dấu, nối bằng `-`, duy nhất. Món: `bun-bo-hue`; biến thể ghi rõ: `com-tam-suon-bi-cha` |
| `name_vi` | Có | Viết hoa chữ đầu, đúng chính tả: "Bún bò Huế". Trạng thái chế biến ghi trong ngoặc: "Ức gà (chín, bỏ da)" |
| `name_en` | Không | Tên tiếng Anh (cũng được dùng làm alias) |
| `category` | Có | Cơm · Bún/Phở/Mì · Bánh · Món mặn · Canh/Súp · Rau · Trái cây · Đồ uống · Ăn vặt/Tráng miệng · Nguyên liệu |
| `food_kind` | Có | `dish` món chế biến · `ingredient` nguyên liệu · `drink` · `snack` |
| `kcal_100g` … `sodium_mg_100g` | Khi đã xác minh | Trên **100 g phần ăn được**. Dấu thập phân `.` hoặc `,` đều được |
| `default_serving_g`, `serving_label` | Không | Khẩu phần mẫu: `500` + `1 tô` |
| `serving_note` | Không | Cách quy đổi, ghi rõ ước lượng hay đã cân: "1 tô ≈ 500 g (ước lượng, cần cân thực tế)" |
| `source` | Có | `VN_FCT` (Bảng TPTP VN) · `USDA` · `custom` (bao bì) |
| `source_ref` | Có | Trích dẫn cụ thể. Chưa có số liệu: "CẦN XÁC MINH: ..." |
| `needs_verification` | Có | `true` / `false` |
| `aliases` | Không | Tên gọi khác, cách nhau bằng `|`: `phở|phở tái|pho bo tai` |
| `note` | Không | Ghi chú; `[kcal-ok]` = đã đối chiếu nguồn dù kcal lệch công thức |

**Quy đổi khẩu phần (ước lượng, cần cân thực tế để chốt):** 1 tô bún / phở ≈ 450–550 g (cả nước);
1 đĩa cơm ≈ 350–450 g; 1 chén cơm ≈ 150 g; 1 ổ bánh mì kẹp ≈ 200 g; 1 chén canh ≈ 250 g;
1 ly nước ≈ 250 ml ≈ 250 g. App tính `kcal = kcal_100g / 100 × số gam`.

## 6.4. Danh sách món (230 dòng)

Gồm 192 món / nguyên liệu người dùng hay tìm + 38 nguyên liệu phụ dùng trong công thức (nước dùng,
bột gạo, nước cốt dừa, pate, hành, tỏi...). Phân theo nguồn số liệu:

| Nhóm | Tổng | USDA (tra trực tiếp) | Tính từ công thức | Cần xác minh |
|---|---|---|---|---|
| Cơm (gồm xôi) | 13 | 3 | 10 | 0 |
| Bún / Phở / Mì | 26 | 3 (gồm mì gói) | 23 | 0 |
| Bánh | 22 | 2 | 20 | 0 |
| Món mặn | 23 | 4 (gà luộc, trứng chiên, gà rán, gà nướng) | 17 | 2 (nem chua, lạp xưởng) |
| Canh / Súp / Cháo | 12 | 0 | 12 | 0 |
| Rau | 36 | 32 | 3 | 1 (dưa cải chua) |
| Trái cây | 15 | 15 | 0 | 0 |
| Đồ uống | 14 | 10 | 3 | 1 (nước mía) |
| Ăn vặt / Tráng miệng | 12 | 4 | 8 | 0 |
| Nguyên liệu (thịt, cá, bột, gia vị, nước dùng...) | 57 | 57 | 0 | 0 |
| **Tổng** | **230** | **130** | **96** | **4** |

Tên gọi: tên Việt, tên Anh tự sinh + 282 tên gọi khác (vùng miền, cách viết).

**4 món còn "cần xác minh"** vì không tính được tin cậy từ nguyên liệu tươi: nước mía (USDA không có),
lạp xưởng (đồ khô, mất nước), nem chua (thịt sống lên men), dưa cải chua (đồ muối). Cần lấy từ
Bảng TPTP Việt Nam hoặc nhãn bao bì.

## 6.5. Tìm kiếm không dấu

**Bỏ dấu tự động:** cột `food_aliases.alias_unaccent` là cột sinh tự động
`generated always as (normalize_text(alias)) stored`, nên chỉ cần lưu tên có dấu. Trigger
`foods_default_aliases` tự thêm `name_vi`, `name_en` làm alias. Phía Python có hàm tương đương
`app/core/text.py::normalize_text` (chú ý chữ `đ` không tách được bằng Unicode NFD, phải thay riêng).

**Xếp hạng** (`search_foods`):

| Bậc | Điều kiện | Ví dụ |
|---|---|---|
| 1 | Khớp chính xác | "pho bo" → Phở bò |
| 2 | Khớp đầu chuỗi | "bun bo hu" → Bún bò Huế |
| 3 | Chứa chuỗi | "bo hue" → Bún bò Huế |
| 4 | Gần giống (trigram) | "phoo bo" → Phở bò |

Trong cùng bậc: độ giống trigram cao hơn trước, tên ngắn hơn trước. Mỗi món chỉ lấy alias khớp tốt nhất.
Index GIN trigram trên `alias_unaccent` giúp tìm nhanh cả với điều kiện `like '%...%'`.

**API** (Swagger: `/docs`, nhóm "Món ăn"):
- `GET /foods?q=pho bo&page=1&page_size=20` → `{query, page, page_size, total, has_more, items[]}`;
  mỗi item có `match_rank`, `matched_alias`, `needs_verification`.
- `GET /foods/{id}` → chi tiết + danh sách tên gọi khác; 404 nếu không có hoặc là món riêng của người khác.

Cả hai dùng token của người gọi nên RLS quyết định món nào được thấy: món chung đã duyệt + món riêng của mình.

## 6.6. Ánh xạ nhãn dataset

File: [data/foods/dataset_labels.csv](../data/foods/dataset_labels.csv), nạp vào bảng `food_dataset_labels`.
Nhãn lấy từ mã nguồn chính thức của 30VNFoods ([ds4v/30VNFoods](https://github.com/ds4v/30VNFoods), file `app.py`).

| Nhãn 30VNFoods | Món | Nhãn 30VNFoods | Món |
|---|---|---|---|
| Bánh bèo | banh-beo | Bún mắm | bun-mam |
| Bánh bột lọc | banh-bot-loc | Bún riêu | bun-rieu |
| Bánh căn | banh-can | Bún thịt nướng | bun-thit-nuong |
| Bánh canh | banh-canh | Cá kho tộ | ca-kho-to |
| Bánh chưng | banh-chung | Canh chua | canh-chua |
| Bánh cuốn | banh-cuon | Cao lầu | cao-lau |
| Bánh đúc | banh-duc | Cháo lòng | chao-long |
| Bánh giò | banh-gio | Cơm tấm | com-tam-suon ¹ |
| Bánh khọt | banh-khot | Gỏi cuốn | goi-cuon |
| Bánh mì | banh-mi-thit ¹ | Hủ tiếu | hu-tieu |
| Bánh pía | banh-pia | Mì Quảng | mi-quang |
| Bánh tét | banh-tet | Nem chua | nem-chua |
| Bánh tráng nướng | banh-trang-nuong | Phở | pho-bo ¹ |
| Bánh xèo | banh-xeo | Xôi xéo | xoi-xeo |
| Bún bò Huế | bun-bo-hue | Bún đậu mắm tôm | bun-dau-mam-tom |

¹ Nhãn chung (mô hình không phân biệt phở bò / phở gà...), ánh xạ về loại phổ biến nhất; người dùng chỉnh ở U07.

**Kết quả 30VNFoods: 30/30 nhãn có món. Lưu ý: cả 30 món này hiện đều "cần xác minh" số liệu.**

**VinaFood21: 21/21 nhãn có món.** Nhãn lấy từ Hình 6 của bài báo (Nguyen và cộng sự, RIVF 2021,
arXiv 2108.02929, trang 4); viết đúng như tên thư mục trong dataset (chữ thường, gạch dưới).

| Nhãn VinaFood21 | Món | Nhãn VinaFood21 | Món |
|---|---|---|---|
| bo_la_lot | bo-la-lot ² | tau_hu | tau-hu-nuoc-duong |
| ha_cao | ha-cao ² | bot_chien | bot-chien ² |
| banh_uot | banh-uot | bo_kho | bo-kho |
| banh_hoi | banh-hoi ² | ga_nuong | ga-nuong ² |
| thit_kho_trung | thit-kho-trung | banh_u | banh-u ² |
| banh_can | banh-can | banh_tet | banh-tet |
| ca_ri | ca-ri-ga ¹ | goi_ga | goi-ga |
| bap_nuong | bap-nuong ² | canh_khoai_mo | canh-khoai-mo ² |
| banh_trang_tron | banh-trang-tron | canh_kho_qua | canh-kho-qua-nhoi |
| hoanh_thanh_nuoc | hoanh-thanh-nuoc ² | banh_mi_chao | banh-mi-chao ² |
| pha_lau | pha-lau ² | | |

² Món mới thêm cho VinaFood21 (11 món), cũng ở trạng thái "cần xác minh".
Hai món có ở cả hai dataset: bánh căn, bánh tét (dùng chung một bản ghi trong `foods`).

## 6.7. Các bước chạy

```powershell
# 1. SQL Editor của Supabase: chạy supabase/05_foods_gd3.sql rồi 06_foods_recipe.sql (mỗi file 1 lần)
cd D:\NutriSnap\backend

# 2. (khi cập nhật số liệu USDA) tải SR Legacy CSV tại https://fdc.nal.usda.gov/download-datasets, giải nén
.venv\Scripts\python scripts\usda_fill.py ..\data\foods\foods_vn.csv --sr-dir <thư mục SR Legacy>

# 2b. Tính dinh dưỡng món chế biến từ công thức (sau khi sửa recipes.csv)
.venv\Scripts\python scripts\recipe_calc.py ..\data\foods\foods_vn.csv ..\data\foods\recipes.csv

# 3. Kiểm tra trước, không ghi CSDL
.venv\Scripts\python scripts\import_foods.py ..\data\foods\foods_vn.csv --dry-run

# 4. Nhập (chạy lại bao nhiêu lần cũng không tạo trùng)
.venv\Scripts\python scripts\import_foods.py ..\data\foods\foods_vn.csv --labels ..\data\foods\dataset_labels.csv

# 5. Báo cáo chất lượng + tìm kiếm nghiệm thu
.venv\Scripts\python scripts\food_data_report.py
```

**Script nhập kiểm tra:** thiếu cột · thiếu giá trị bắt buộc · số âm / không phải số / ngoài khoảng ·
trùng `code` · trùng tên (so sánh không dấu, giống ràng buộc UNIQUE trong CSDL) · kcal lệch quá
`max(20%, 20 kcal)` so với `4P + 4(C − xơ) + 2·xơ + 9F` · "đã xác minh" mà thiếu số liệu hoặc nguồn
vẫn ghi "CẦN XÁC MINH". Dòng lỗi bị bỏ qua và ghi vào `import_report.csv`.

Ví dụ thực tế:
- Dòng **bia** bị bắt vì 43 kcal mà công thức chỉ ra khoảng 16 kcal. Không phải lỗi:
  cồn cho 7 kcal/g, không nằm trong công thức. Đã đối chiếu USDA và ghi `[kcal-ok]` vào note.
- Dòng **mỡ heo** bị bắt vì 902 kcal vượt giới hạn 900. Lần này quy tắc sai chứ không phải dữ liệu:
  chất béo nguyên chất cho khoảng 9,02 kcal/g. Đã nới giới hạn lên 920 ở cả script và CSDL (`06_foods_recipe.sql`).

## 6.8. Tự kiểm tra chất lượng dữ liệu

`food_data_report.py` in ra: số món theo nguồn / loại, danh sách cần xác minh, món thiếu nguồn,
món "đã xác minh" mà không có kcal, độ phủ nhãn dataset, 10 câu tìm kiếm nghiệm thu.
Có thể chạy thêm trong SQL Editor:

```sql
-- Món chung thiếu nguồn (phải rỗng)
select code, name_vi from foods where owner_id is null and coalesce(source_ref, '') = '';
-- Món còn cần xác minh
select category, count(*) from foods where needs_verification group by category order by 2 desc;
-- kcal lệch nhiều so với macro (phải rỗng, trừ dòng có [kcal-ok] như bia)
select code, kcal_100g, round(4*protein_100g + 4*carb_100g + 9*fat_100g) as uoc_tinh
from foods where kcal_100g is not null
  and abs(kcal_100g - (4*protein_100g + 4*carb_100g + 9*fat_100g)) > greatest(0.2*kcal_100g, 20);
-- Món không có alias nào ngoài tên chính
select f.code from foods f left join food_aliases a on a.food_id = f.id
group by f.code having count(a.id) <= 1;
```

## 6.9. Kết quả kiểm thử

| Kiểm thử | Kết quả |
|---|---|
| `pytest` (51 test: 17 GĐ2 + 34 GĐ3) | 51 passed |
| `import_foods.py` chạy 3 lần | foods = 181, aliases = 567, labels = 30 không đổi sau lần 2, 3 |
| `food_data_report.py` | Đạt tất cả tiêu chí (10/10 câu tìm kiếm, 51/51 nhãn, 0 món thiếu nguồn) |
| `rls_e2e_check.py --backend-url ...` | 32/32 PASS (gồm 7 phép thử mới về món riêng và /foods) |

## 6.10. Checklist nghiệm thu GĐ3

- [x] Gõ "pho bo", "com tam", "bun bo hue" ra đúng món đứng đầu (cả khi gõ có dấu, viết hoa, sai nhẹ)
- [x] Mọi nhãn 30VNFoods (30/30) và VinaFood21 (21/21) có món tương ứng trong `foods`
- [x] Không có dòng thiếu nguồn (0/230)
- [x] Script nhập chạy nhiều lần không tạo trùng
- [x] `/foods` chỉ trả món chung + món riêng của người gọi
- [x] 226/230 dòng có số liệu (130 USDA + 96 tính từ công thức)
- [ ] 4 món còn "cần xác minh" (nước mía, lạp xưởng, nem chua, dưa cải chua): lấy từ Bảng TPTP / bao bì
- [ ] Rà công thức ước lượng, cân thực tế ít nhất 5 món chính (mục 6.12) để chốt số liệu cho báo cáo

## 6.11. Điểm quan trọng khi bảo vệ

1. **AI nhận diện, CSDL cung cấp dinh dưỡng.** Số liệu có nguồn, tra lại được; món chưa có số liệu
   thì hệ thống nói rõ là chưa có, không đoán.
2. **Món chế biến khác nguyên liệu thô:** số liệu món phụ thuộc công thức nên phải ghi nguồn và có
   thể sai lệch; nguyên liệu thô có số liệu chuẩn quốc tế (USDA).
3. **Vì sao cần `code`:** upsert cần một khóa ổn định; tên món hay bị sửa, còn id tự tăng thì khác nhau giữa các lần nhập.
4. **Tìm không dấu bằng cột sinh tự động + index trigram:** không phụ thuộc người nhập dữ liệu nhớ
   bỏ dấu; trigram (chia chuỗi thành cụm 3 ký tự) cho phép tìm gần đúng khi gõ sai.
5. **Kiểm tra kcal theo Atwater (4-4-9):** phát hiện lỗi nhập liệu (đánh nhầm cột, thiếu số 0);
   ngoại lệ có lý do (cồn) được ghi nhận thay vì bỏ qua kiểm tra.
6. **Tính từ công thức là phương pháp chuẩn trong dinh dưỡng** (recipe calculation): cộng dinh dưỡng
   từng nguyên liệu theo số gam. Ghi nguyên liệu ở trạng thái đã nấu nên không cần hệ số hao hụt.
   Hạn chế cần nói rõ: lượng nguyên liệu là ước lượng, mỗi quán nấu khác nhau; vì vậy app luôn cho
   người dùng sửa số gam và món.

## 6.12. Tính dinh dưỡng từ công thức

**File:** [data/foods/recipes.csv](../data/foods/recipes.csv), 96 món, 633 dòng
(`dish_code, ingredient_code, grams, note`). Mỗi món là **1 khẩu phần**, nguyên liệu ghi theo
**trạng thái đã nấu**: bánh phở đã trụng, thịt đã chín, nước dùng, dầu thấm khi chiên.

**Cách tính** (`backend/scripts/recipe_calc.py`):

```
dinh dưỡng món / 100 g = Σ (giá trị nguyên liệu / 100 × gam nguyên liệu) / Σ gam × 100
```

Ví dụ phở bò (563 g): bánh phở 200 g + bò tái 50 g + nạm 40 g + nước dùng bò 230 g + hành, giá,
rau mùi 43 g → khoảng 439 kcal / tô (78 kcal / 100 g).

Kiểm tra tự động (script và test `test_recipes_use_only_verified_ingredients`): nguyên liệu phải
tồn tại và có số liệu gốc (USDA), không được là món tính từ công thức khác, số gam > 0.

**Nguyên liệu thay thế** (USDA không có; ghi trong cột `note` của recipes.csv): rau muống → cải bó xôi;
cá tra / basa / cá lóc → cá da trơn (channel catfish); chả lụa, xúc xích → giăm bông; mắm tôm → nước mắm;
bánh tráng → bột gạo khô; lá lốt → xà lách; bì heo → thịt heo vai.

**Nguồn ghi trong CSDL:** `source = 'recipe'`,
`source_ref = "Tính từ công thức ƯỚC LƯỢNG (chưa cân thực tế) ..."`. Khi nhóm đã cân và sửa công thức,
đổi `source_ref` thành "Tính từ công thức đã cân thực tế (ngày ...)".

### Quy trình cân thực tế để chốt số liệu (đề xuất 5–10 món chính)

Ưu tiên: phở bò, bún bò Huế, cơm tấm sườn, bánh mì thịt, bún thịt nướng, cơm gà, hủ tiếu, bánh xèo.

1. Dụng cụ: cân bếp điện tử (độ chia 1 g), tô / hộp rỗng.
2. Mua 1 phần ở 2–3 quán khác nhau để lấy trung bình.
3. Cân tổng phần ăn (trừ khối lượng tô / hộp).
4. Tách và cân riêng từng thành phần: tinh bột (bánh phở, cơm, bún), thịt / cá / trứng, rau,
   nước dùng (đổ sang tô khác để cân), nước chấm.
5. Ghi bảng: tên quán, ngày, từng thành phần (g); tính trung bình các quán.
6. Sửa số gam trong `recipes.csv`, chạy `recipe_calc.py` rồi `import_foods.py`.
7. Sửa `source_ref` các món đã cân; đưa bảng số liệu cân vào phụ lục báo cáo.
