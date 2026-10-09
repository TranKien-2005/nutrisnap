"""GĐ6A: kiểm thử phần logic thuần (không cần CSDL): múi giờ, tổng ngày, kiểm tra món tự tạo,
khẩu phần, giữ / tính lại dinh dưỡng khi sửa và sao chép bữa.
Phần cần CSDL thật (RLS, trigger, Storage) ở tests_live/test_gd6_live.py."""
from datetime import date, datetime, timezone
from types import SimpleNamespace

import pytest

from app.api.routes.stats import build_daily_stats
from app.core.errors import AppError
from app.schemas.foods import CustomFoodIn
from app.schemas.meals import MealItemUpdate
from app.services import meal_service as ms
from app.services.custom_food_service import convert_to_100g, servings_for
from app.services.daytime import day_bounds_utc, local_date, range_bounds_utc

TZ = "Asia/Ho_Chi_Minh"


def in_day(ts: datetime, day: date) -> bool:
    start, end = day_bounds_utc(day, TZ)
    return start <= ts < end


# ---------- Múi giờ: bữa quanh nửa đêm thuộc đúng ngày Việt Nam ----------

def test_day_bounds_are_vietnam_midnight_in_utc():
    start, end = day_bounds_utc(date(2026, 10, 10), TZ)
    assert start == datetime(2026, 10, 9, 17, 0, tzinfo=timezone.utc)
    assert end == datetime(2026, 10, 10, 17, 0, tzinfo=timezone.utc)


def test_meal_at_0030_belongs_to_same_vietnam_day_not_previous_utc_day():
    eaten = datetime.fromisoformat("2026-10-10T00:30:00+07:00")      # = 2026-10-09 17:30 UTC
    assert eaten.astimezone(timezone.utc).date() == date(2026, 10, 9)  # lọc theo ngày UTC sẽ SAI
    assert in_day(eaten, date(2026, 10, 10)) and not in_day(eaten, date(2026, 10, 9))
    assert local_date(eaten, TZ) == date(2026, 10, 10)


def test_meal_at_2359_and_midnight_edges():
    assert in_day(datetime.fromisoformat("2026-10-10T23:59:59+07:00"), date(2026, 10, 10))
    midnight = datetime.fromisoformat("2026-10-11T00:00:00+07:00")    # nửa mở: thuộc ngày mới
    assert not in_day(midnight, date(2026, 10, 10)) and in_day(midnight, date(2026, 10, 11))


def test_range_bounds_include_last_day():
    start, end = range_bounds_utc(date(2026, 10, 1), date(2026, 10, 7), TZ)
    assert start == datetime(2026, 9, 30, 17, tzinfo=timezone.utc)
    assert end == datetime(2026, 10, 7, 17, tzinfo=timezone.utc)


# ---------- Tổng ngày ----------

def meal(t, kcal, p=0, c=0, f=0):
    return {"meal_type": t, "total_kcal": kcal, "total_protein": p, "total_carb": c, "total_fat": f}


def test_sum_totals_exact_to_one_decimal():
    assert ms.sum_totals([meal("lunch", 0.1), meal("dinner", 0.2)])["kcal"] == 0.3   # không ra 0.30000000000000004


def test_daily_stats_remaining_over_and_by_meal_type():
    meals = [meal("breakfast", 400, 20, 50, 10), meal("lunch", 900, 40, 100, 30), meal("lunch", 312, 26.4, 38.4, 5.2)]
    goal = {"id": 7, "goal_type": "maintain", "daily_kcal": 2000, "protein_g": 110, "carb_g": 180, "fat_g": 40,
            "water_ml": 2300}
    s = build_daily_stats(date(2026, 10, 10), TZ, meals, goal, 600)
    assert s["consumed"] == {"kcal": 1612.0, "protein": 86.4, "carb": 188.4, "fat": 45.2}
    assert s["remaining"]["kcal"] == 388.0 and s["over"]["kcal"] == 0
    assert s["over"]["carb"] == 8.4 and s["remaining"]["carb"] == 0       # carb vượt, các macro khác còn
    assert s["by_meal_type"]["lunch"] == {"kcal": 1212.0, "protein": 66.4, "carb": 138.4, "fat": 35.2, "meal_count": 2}
    assert s["by_meal_type"]["snack"]["meal_count"] == 0
    assert s["meal_count"] == 3 and s["water_ml"] == 600 and s["kcal_percent"] == 80.6 and not s["is_over_kcal"]
    # Tổng theo loại bữa cộng lại = tổng ngày
    assert round(sum(v["kcal"] for v in s["by_meal_type"].values()), 1) == s["consumed"]["kcal"]


def test_daily_stats_without_goal_has_no_remaining():
    s = build_daily_stats(date(2026, 10, 10), TZ, [], None, 0)
    assert s["consumed"]["kcal"] == 0 and "goal" not in s and "remaining" not in s and s["meal_count"] == 0


# ---------- Món tự tạo: kiểm tra số liệu ----------

def food_in(**kw):
    base = {"name_vi": "Bánh bông lan nhà làm", "serving_label": "1 miếng", "serving_g": 60,
            "kcal": 250, "protein": 4, "carb": 30, "fat": 12.5}
    return CustomFoodIn(**{**base, **kw})


def test_custom_food_converted_per_100g():
    per100, warnings = convert_to_100g(food_in())
    assert per100 == {"kcal_100g": 416.7, "protein_100g": 6.7, "carb_100g": 50.0, "fat_100g": 20.8, "fiber_100g": None}
    assert warnings == []          # 4×4 + 4×30 + 9×12.5 = 248.5 ≈ 250


def test_custom_food_kcal_mismatch_warns_but_not_blocks():
    _, warnings = convert_to_100g(food_in(kcal=500))      # macro chỉ ra ~248 kcal
    assert any("lệch nhiều" in w for w in warnings)


def test_custom_food_missing_macros_warns():
    _, warnings = convert_to_100g(food_in(protein=None))
    assert any("Chưa nhập đủ" in w for w in warnings)


@pytest.mark.parametrize("kw", [
    {"serving_g": 10, "kcal": 200},                          # 2000 kcal / 100 g: không có thực phẩm nào như vậy
    {"serving_g": 50, "protein": 30, "carb": 30, "fat": 10, "kcal": 330},   # 140 g macro trên 100 g
])
def test_custom_food_impossible_numbers_rejected(kw):
    with pytest.raises(AppError) as e:
        convert_to_100g(food_in(**kw))
    assert e.value.code == "NUTRITION_OUT_OF_RANGE"


def test_negative_values_rejected_by_schema():
    with pytest.raises(Exception):
        food_in(kcal=-5)


# ---------- Khẩu phần (U08) ----------

def test_servings_default_extra_and_100g():
    food = {"default_serving_g": 150, "serving_label": "1 chén",
            "food_servings": [{"label": "1 đĩa", "grams": 250, "sort_order": 1},
                              {"label": "1 chén", "grams": 150, "sort_order": 0}]}
    assert servings_for(food) == [{"label": "1 chén", "grams": 150.0, "is_default": True},
                                  {"label": "1 đĩa", "grams": 250.0, "is_default": False},
                                  {"label": "100 g", "grams": 100.0, "is_default": False}]
    assert servings_for({}) == [{"label": "100 g", "grams": 100.0, "is_default": False}]


# ---------- Sửa / sao chép bữa: tính lại hay giữ nguyên ----------

class FoodsDB:
    """Giả lập db.table('foods').select().in_().eq().execute() trả số liệu HIỆN TẠI của món."""

    def __init__(self, foods):
        self.foods = foods

    def table(self, name):
        return self

    def select(self, *a, **k):
        return self

    def in_(self, col, ids):
        self.ids = ids
        return self

    def eq(self, *a):
        return self

    def execute(self):
        return SimpleNamespace(data=[f for f in self.foods if f["id"] in self.ids])


PHO_NOW = {"id": 1, "name_vi": "Phở bò", "kcal_100g": 80, "protein_100g": 5, "carb_100g": 9, "fat_100g": 2}
OLD_ITEM = {"id": 10, "food_id": 1, "name_snapshot": "Phở bò", "ai_label": "Phở bò", "grams": 400.0,
            "kcal": 312.0, "protein": 20.0, "carb": 36.0, "fat": 8.0, "ai_confidence": 0.95, "is_manual": False}


def upd(**kw):
    return MealItemUpdate(**{"food_id": 1, "grams": 400, **kw})


def test_unchanged_item_keeps_logged_numbers_even_if_food_data_changed():
    # Admin đã sửa phở từ 78 lên 80 kcal / 100 g; món cũ không đổi gam -> GIỮ 312 kcal đã ghi
    rows = ms.build_item_rows(FoodsDB([PHO_NOW]), [upd(id=10)], {10: OLD_ITEM})
    assert rows[0]["kcal"] == 312.0 and rows[0]["ai_label"] == "Phở bò"


def test_changed_grams_recomputed_from_current_data():
    rows = ms.build_item_rows(FoodsDB([PHO_NOW]), [upd(id=10, grams=500)], {10: OLD_ITEM})
    assert rows[0]["kcal"] == 400.0 and rows[0]["protein"] == 25.0 and rows[0]["is_manual"] is False
    assert rows[0]["ai_label"] == "Phở bò"          # giữ tên AI gốc của món


def test_item_from_another_meal_rejected():
    with pytest.raises(AppError) as e:
        ms.build_item_rows(FoodsDB([PHO_NOW]), [upd(id=99)], {10: OLD_ITEM})
    assert e.value.code == "ITEM_NOT_FOUND"


def test_manual_item_marked_and_no_data_requires_kcal():
    sugar = {"id": 2, "name_vi": "Nước mía", "kcal_100g": None}
    rows = ms.build_item_rows(FoodsDB([sugar]), [upd(food_id=2, grams=300, manual_kcal=180),
                                                  upd(food_id=None, name="Bánh nhà làm", grams=60, manual_kcal=250)])
    assert [r["is_manual"] for r in rows] == [True, True] and rows[0]["kcal"] == 180.0
    with pytest.raises(AppError) as e:
        ms.build_item_rows(FoodsDB([sugar]), [upd(food_id=2, grams=300)])
    assert e.value.code == "FOOD_NO_DATA"


def test_copy_recomputes_with_current_data_and_keeps_manual_or_deleted():
    manual = {**OLD_ITEM, "id": 11, "food_id": None, "name_snapshot": "Bánh nhà làm", "kcal": 250.0, "is_manual": True}
    gone = {**OLD_ITEM, "id": 12, "food_id": 3, "name_snapshot": "Món đã xóa", "kcal": 100.0}
    rows = ms.copy_item_rows(FoodsDB([PHO_NOW]), [OLD_ITEM, manual, gone])
    assert rows[0]["kcal"] == 320.0 and rows[0]["ai_label"] is None          # 80 / 100 × 400, số hiện tại
    assert rows[1]["kcal"] == 250.0 and rows[1]["is_manual"] is True
    assert rows[2]["kcal"] == 100.0 and rows[2]["is_manual"] is True and rows[2]["food_id"] is None


def test_eaten_at_in_future_rejected():
    with pytest.raises(AppError) as e:
        ms.check_eaten_at(datetime(2099, 1, 1, tzinfo=timezone.utc))
    assert e.value.code == "EATEN_AT_IN_FUTURE"
