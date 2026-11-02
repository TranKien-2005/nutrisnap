"""Kiểm thử phần kiểm tra dữ liệu CSV món ăn và hàm bỏ dấu."""
import csv
from pathlib import Path

import pytest

from app.core.text import normalize_text, slugify
from app.services.food_import import COLUMNS, missing_columns, validate_rows

DATA_FILE = Path(__file__).resolve().parents[2] / "data" / "foods" / "foods_vn.csv"
LABELS_FILE = DATA_FILE.with_name("dataset_labels.csv")


def row(**over):
    base = {c: "" for c in COLUMNS}
    base.update(code="com-trang", name_vi="Cơm trắng", category="Cơm", food_kind="ingredient",
                kcal_100g="130", protein_100g="2.69", carb_100g="28.17", fat_100g="0.28",
                source="USDA", source_ref="USDA FDC 168878", needs_verification="false")
    base.update(over)
    return base


def messages(result):
    return " | ".join(i.message for i in result.issues)


# ---------- Bỏ dấu ----------
@pytest.mark.parametrize("text, expected", [
    ("Phở bò", "pho bo"),
    ("  Bún   BÒ Huế ", "bun bo hue"),
    ("Bánh đúc", "banh duc"),
    ("ĐẬU HŨ", "dau hu"),          # chữ Đ không tách được bằng NFD, phải xử lý riêng
    ("Cơm tấm sườn bì chả", "com tam suon bi cha"),
    ("", ""),
])
def test_normalize_text(text, expected):
    assert normalize_text(text) == expected


def test_slugify():
    assert slugify("Bún đậu mắm tôm") == "bun-dau-mam-tom"


# ---------- Kiểm tra dòng ----------
def test_valid_row():
    r = validate_rows([row()])
    assert not r.issues and len(r.valid_rows) == 1
    assert r.valid_rows[0]["food"]["kcal_100g"] == 130.0
    assert r.valid_rows[0]["food"]["status"] == "approved"


def test_missing_columns():
    assert "source_ref" in missing_columns(["code", "name_vi"])
    assert missing_columns(COLUMNS) == []


def test_negative_number():
    r = validate_rows([row(protein_100g="-1")])
    assert r.errors and "bị âm" in messages(r)


def test_not_a_number_and_comma_decimal():
    assert "không phải số" in messages(validate_rows([row(fat_100g="abc")]))
    ok = validate_rows([row(protein_100g="2,69")])            # dấu phẩy kiểu Excel tiếng Việt
    assert not ok.errors and ok.valid_rows[0]["food"]["protein_100g"] == 2.69


def test_duplicate_code_and_name_without_accents():
    r = validate_rows([row(), row(code="com-trang"), row(code="com-trang-2", name_vi="COM TRANG")])
    text = messages(r)
    assert "trùng code" in text and "trùng tên" in text
    assert len(r.valid_rows) == 1


def test_kcal_mismatch_is_error_unless_confirmed():
    bad = validate_rows([row(kcal_100g="300")])               # 4P+4C+9F ≈ 126
    assert bad.errors and "lệch" in messages(bad)
    ok = validate_rows([row(kcal_100g="300", note="[kcal-ok] đã đối chiếu")])
    assert not ok.errors and ok.issues[0].level == "WARN"


def test_small_absolute_difference_allowed_for_low_kcal_food():
    # Rau 12 kcal, ước tính 15: lệch 25% nhưng chỉ 3 kcal -> chấp nhận
    r = validate_rows([row(kcal_100g="12", protein_100g="1.5", carb_100g="2", fat_100g="0.2")])
    assert not r.errors


def test_unverified_row_may_have_no_numbers_but_needs_source():
    r = validate_rows([row(code="pho-bo", name_vi="Phở bò", kcal_100g="", protein_100g="", carb_100g="",
                           fat_100g="", source="VN_FCT", source_ref="CẦN XÁC MINH: Bảng TPTP VN",
                           needs_verification="true")])
    assert not r.errors
    assert r.valid_rows[0]["food"]["kcal_100g"] is None
    assert validate_rows([row(source_ref="")]).errors           # thiếu nguồn luôn là lỗi


def test_verified_row_must_have_numbers_and_real_source():
    assert "thiếu số liệu" in messages(validate_rows([row(kcal_100g="")]))
    assert "CẦN XÁC MINH" in messages(validate_rows([row(source_ref="CẦN XÁC MINH: ...")]))


def test_invalid_enums_and_code():
    text = messages(validate_rows([row(food_kind="monan", source="google", code="Phở Bò",
                                       needs_verification="yes")]))
    assert "food_kind" in text and "source" in text and "code chỉ gồm" in text and "needs_verification" in text


def test_aliases_split():
    r = validate_rows([row(aliases="cơm | cơm tẻ||")])
    assert r.valid_rows[0]["aliases"] == ["cơm", "cơm tẻ"]


# ---------- Kiểm tra chính file dữ liệu của dự án ----------
def test_project_food_file_is_valid():
    with open(DATA_FILE, encoding="utf-8-sig", newline="") as f:
        reader = csv.DictReader(f)
        assert missing_columns(reader.fieldnames) == []
        rows = list(reader)
    result = validate_rows(rows)
    assert not result.errors, messages(result)
    assert len(rows) >= 100
    assert all(r["source_ref"].strip() for r in rows), "có dòng thiếu nguồn"


def test_every_dataset_label_maps_to_a_food_in_file():
    with open(DATA_FILE, encoding="utf-8-sig", newline="") as f:
        codes = {r["code"] for r in csv.DictReader(f)}
    with open(LABELS_FILE, encoding="utf-8-sig", newline="") as f:
        labels = list(csv.DictReader(f))
    missing = [l["label"] for l in labels if l["food_code"] not in codes]
    assert not missing, f"nhãn chưa có món: {missing}"
    assert sum(l["dataset"] == "30VNFoods" for l in labels) == 30
    assert sum(l["dataset"] == "VinaFood21" for l in labels) == 21


def test_recipes_use_only_verified_ingredients():
    """Công thức chỉ được dùng nguyên liệu có số liệu đã xác minh, và món tính từ công thức phải ghi nguồn 'recipe'."""
    with open(DATA_FILE, encoding="utf-8-sig", newline="") as f:
        foods = {r["code"]: r for r in csv.DictReader(f)}
    with open(DATA_FILE.with_name("recipes.csv"), encoding="utf-8-sig", newline="") as f:
        recipes = list(csv.DictReader(f))
    dishes = {r["dish_code"] for r in recipes}
    problems = []
    for r in recipes:
        ing = foods.get(r["ingredient_code"])
        if ing is None:
            problems.append(f"{r['dish_code']}: thiếu nguyên liệu {r['ingredient_code']}")
        elif ing["needs_verification"] != "false" or ing["source"] == "recipe":
            problems.append(f"{r['dish_code']}: nguyên liệu {r['ingredient_code']} chưa có số liệu gốc")
        if float(r["grams"]) <= 0:
            problems.append(f"{r['dish_code']}: số gam không hợp lệ")
    for d in dishes:
        if foods[d]["source"] != "recipe" or foods[d]["needs_verification"] != "false":
            problems.append(f"{d}: chưa chạy recipe_calc.py")
    assert not problems, problems


def test_new_foods_have_expected_allergy_tags():
    """Thẻ dị ứng suy theo tên: món mới có thành phần tên không nói ra thì phải khai trong KNOWN_DISHES."""
    from app.services.food_tags import infer_tags
    assert {"meat"} <= infer_tags("Xíu mại")
    assert {"meat", "gluten"} <= infer_tags("Hamburger")
    assert {"shellfish", "peanut"} <= infer_tags("Gỏi đu đủ")
    assert {"gluten", "egg", "milk"} <= infer_tags("Bánh donut")
    assert "shellfish" in infer_tags("Chem chép (chín)")
    assert "gluten" not in infer_tags("Khoai mì (củ sắn)")
    assert "meat" not in infer_tags("Nước tăng lực", ["bò húc"])
    assert "meat" not in infer_tags("Bánh sừng bò")
