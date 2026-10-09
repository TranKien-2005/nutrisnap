"""GĐ7A: logic thuần (không cần CSDL): công thức mục tiêu (đối chiếu Android), tỷ lệ macro, ngày không ghi,
đạt mục tiêu, mục tiêu nước, cân nặng bất thường, gợi ý tính lại mục tiêu.
Phần cần CSDL thật (hàm SQL, RLS) ở tests_live/test_gd7_live.py."""
import random
from datetime import date, datetime, timedelta, timezone

import pytest

from app.services import body_service as bs
from app.services import goal_calculator as gc
from app.services import stats_service as ss

# ---------- Công thức mục tiêu: khớp CalorieCalculatorTest (Android) ----------


@pytest.mark.parametrize("args, kcal, macros", [
    (("male", 25, 170, 65, "moderate", "lose", 0.5), 1918, (144, 192, 64)),
    (("female", 30, 155, 48, "sedentary", "lose", 0.75), 1200, None),          # nâng lên mức tối thiểu nữ
    (("male", 30, 180, 100, "sedentary", "lose", 1.0), 1980, None),            # không thấp hơn BMR
    (("female", 40, 160, 55, "light", "maintain", 0), 1635, (82, 204, 55)),    # 54.5 -> 55 (làm tròn nửa lên)
    (("male", 22, 175, 60, "very_active", "gain", 0), 3319, None),
    (("male", 28, 178, 72, "active", "muscle", 0), 3178, (238, 358, 88)),      # 357.5 -> 358
])
def test_goal_calculator_matches_android(args, kcal, macros):
    r = gc.calculate(*args, min_kcal=1500 if args[0] == "male" else 1200)
    assert r.daily_kcal == kcal
    if macros:
        assert (r.protein_g, r.carb_g, r.fat_g) == macros


def test_water_formula_br11():
    assert gc.water_ml_for(65) == 2300        # 2275 -> làm tròn 50 ml
    assert gc.water_ml_for(52) == 1800        # 1820 -> 1800


# ---------- Tỷ lệ macro ----------

def test_macro_percent_sums_to_exactly_100():
    m = ss.macro_percentages(10, 10, 10)      # năng lượng 40 / 40 / 90
    assert m == {"protein": 23.5, "carb": 23.5, "fat": 53.0}
    rnd = random.Random(7)
    for _ in range(500):
        m = ss.macro_percentages(rnd.uniform(0, 200), rnd.uniform(0, 400), rnd.uniform(0, 150))
        assert round(sum(m.values()), 1) == 100.0
    assert ss.macro_percentages(0, 0, 0) is None


# ---------- Ngày không ghi, đạt mục tiêu ----------

def row(day, kcal, meals, goal_kcal=2000.0, p=0, c=0, f=0, water=0, goal_id=1):
    return {"day": day, "kcal": kcal, "protein": p, "carb": c, "fat": f, "meal_count": meals, "water_ml": water,
            "goal_id": goal_id if goal_kcal else None, "goal_type": "maintain", "goal_kcal": goal_kcal,
            "goal_protein": 100, "goal_carb": 250, "goal_fat": 67, "goal_water_ml": 2000}


def test_day_status_with_tolerance():
    assert ss.day_out(row("2026-10-01", 2200, 3), 10)["status"] == "on_target"      # +10% đúng biên: đạt
    assert ss.day_out(row("2026-10-01", 2201, 3), 10)["status"] == "over"
    assert ss.day_out(row("2026-10-01", 1799, 3), 10)["status"] == "under"
    assert ss.day_out(row("2026-10-01", 0, 0), 10)["status"] == "not_logged"
    assert ss.day_out(row("2026-10-01", 500, 1, goal_kcal=None), 10)["status"] == "no_goal"


def test_not_logged_days_excluded_but_zero_kcal_logged_day_counts():
    days = [ss.day_out(r, 10) for r in [
        row("2026-10-01", 2000, 3, p=100, c=250, f=67),
        row("2026-10-02", 0, 0),                     # KHÔNG ghi: không tính vào trung bình
        row("2026-10-03", 0, 1),                     # ghi 0 kcal (chỉ uống nước lọc): CÓ tính
        row("2026-10-04", 2600, 4, p=120, c=300, f=90),
    ]]
    s = ss.summarize(days, [], 10)
    assert s["days_logged"] == 3 and s["days_not_logged"] == 1
    assert s["average_per_logged_day"]["kcal"] == round(4600 / 3, 1)      # 1533.3, không phải 4600 / 4
    assert (s["days_on_target"], s["days_over"], s["days_under"]) == (1, 1, 1)
    assert round(sum(s["macro_energy_pct"].values()), 1) == 100.0


def test_old_goal_kept_per_day():
    days = [ss.day_out(row("2026-10-01", 1900, 2, goal_kcal=2000, goal_id=1), 10),
            ss.day_out(row("2026-10-20", 1900, 2, goal_kcal=1700, goal_id=2), 10)]
    assert days[0]["goal"]["kcal"] == 2000 and days[0]["status"] == "on_target"   # 1900 so với mục tiêu CŨ
    assert days[1]["goal"]["kcal"] == 1700 and days[1]["status"] == "over"
    assert ss.summarize(days, [], 10)["average_goal_kcal"] == 1850


def test_weekly_text_neutral_and_uses_numbers():
    days = [ss.day_out(row(f"2026-10-0{i}", 1800 + 50 * i, 2, p=90, c=220, f=60), 10) for i in range(1, 6)]
    s = ss.summarize(days, [{"food_id": 1, "name": "Phở bò", "times": 4, "days": 4, "total_kcal": 1700}], 10)
    s.update({"from": "2026-10-01", "to": "2026-10-07"})
    text = ss.weekly_text(s)
    assert "ghi bữa ăn 5/7 ngày" in text and "Phở bò (4 lần)" in text


# ---------- Nước ----------

def test_water_goal_sources():
    assert bs.water_goal(2300, 70) == {"goal_ml": 2300, "source": "goal", "note": bs.WATER_NOTE}
    s = bs.water_goal(None, 52)
    assert s["goal_ml"] == 1800 and s["source"] == "suggested" and "tham khảo" in s["note"]
    assert bs.water_goal(None, 30)["goal_ml"] == 1500          # kẹp mức thấp nhất
    assert bs.water_goal(None, 150)["goal_ml"] == 4000         # kẹp mức cao nhất
    assert bs.water_goal(None, None)["goal_ml"] is None


# ---------- Cân nặng ----------

T0 = datetime(2026, 10, 1, 7, 0, tzinfo=timezone.utc)


def test_weight_unusual_rules():
    prev = {"weight_kg": 60.0, "logged_at": T0}
    assert bs.weight_change(None, 60, T0)["unusual"] is False
    assert bs.weight_change(prev, 61.5, T0 + timedelta(days=1))["unusual"] is False      # 1,5 kg / 1 ngày: dao động nước
    assert bs.weight_change(prev, 62.0, T0 + timedelta(days=1))["unusual"] is True       # 2 kg / 1 ngày
    assert bs.weight_change(prev, 57.5, T0 + timedelta(days=10))["unusual"] is False     # 4,2% / 10 ngày
    c = bs.weight_change(prev, 56.9, T0 + timedelta(days=10))                             # 5,2% / 10 ngày
    assert c["unusual"] is True and c["change_kg"] == -3.1
    assert bs.weight_change(prev, 54.0, T0 + timedelta(days=60))["unusual"] is False     # 10% / 2 tháng: hợp lý


def test_target_distance_is_neutral_number():
    assert bs.target_distance({"target_weight_kg": 55}, 58.4) == 3.4
    assert bs.target_distance({"target_weight_kg": None}, 58.4) is None


PROFILE = {"gender": "male", "birth_date": "2001-03-15", "height_cm": 170, "weight_kg": 65, "activity_level": "moderate"}
GOAL = {"goal_type": "lose", "pace_kg_per_week": 0.5, "target_weight_kg": 60, "daily_kcal": 1918}


def test_goal_suggestion_only_suggests():
    goal = dict(GOAL)
    s = bs.goal_suggestion(PROFILE, goal, 65.2, 1500, date(2026, 10, 9))
    assert s["should_recalculate"] is False                      # tăng 0,2 kg: mục tiêu chênh < 50 kcal
    s = bs.goal_suggestion(PROFILE, goal, 60.5, 1500, date(2026, 10, 9))
    assert s["should_recalculate"] is True and s["suggested_kcal"] < 1918 and "chênh" in s["reason"]
    assert goal == GOAL                                          # không sửa mục tiêu đầu vào
    assert bs.goal_suggestion(PROFILE, None, 60, 1500, date(2026, 10, 9))["should_recalculate"] is False
    assert bs.goal_suggestion({"gender": "male"}, goal, 60, 1500, date(2026, 10, 9))["suggested_kcal"] is None


def test_reason_text_vietnamese_format():
    from app.services.body_service import vn_num, gap_text
    assert vn_num(5.9) == "5,9" and vn_num(1387, 0) == "1.387"
    assert gap_text(0.7) == "khoảng 17 giờ" and gap_text(2.0) == "2 ngày" and gap_text(1.5) == "1,5 ngày"
