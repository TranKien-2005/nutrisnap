"""Nước uống (U13) và cân nặng (U14): các quy tắc thuần (unit test được, không gọi CSDL).

Mọi thông tin cân nặng trả về là TRUNG TÍNH (giá trị, chênh lệch, khoảng cách tới mục tiêu),
không kèm lời khen / chê.
"""
from datetime import date, datetime

from app.services import goal_calculator

# ----- Nước -----
WATER_ENTRY_MIN_ML = 1
WATER_ENTRY_MAX_ML = 2000          # 1 lần ghi: tối đa 2 lít (một bình lớn); hơn thế gần như chắc chắn nhập nhầm
WATER_DAY_MAX_ML = 10000           # tổng 1 ngày: trên 10 lít là bất thường / nguy hiểm, không nhận
WATER_SUGGEST_MIN_ML = 1500        # kẹp mức gợi ý trong khoảng hợp lý cho người trưởng thành
WATER_SUGGEST_MAX_ML = 4000
WATER_NOTE = ("Mức tham khảo theo quy ước 35 ml × kg cân nặng (BR11). Để đối chiếu: EFSA (2010) khuyến nghị tổng "
              "nước 2,0 lít/ngày với nữ và 2,5 lít/ngày với nam, gồm cả nước trong thức ăn. Nhu cầu tăng khi trời "
              "nóng, vận động nhiều; người có bệnh tim, thận nên hỏi bác sĩ.")

# ----- Cân nặng -----
WEIGHT_MIN_KG = 25                 # khớp ràng buộc CSDL weight_logs.weight_kg between 25 and 300
WEIGHT_MAX_KG = 300
UNUSUAL_SHORT_DAYS = 2             # trong ≤ 2 ngày mà chênh ≥ 2 kg: thường là nhập nhầm
UNUSUAL_SHORT_KG = 2.0
UNUSUAL_LONG_DAYS = 30             # trong ≤ 30 ngày mà chênh ≥ 5% cân nặng: hỏi lại
UNUSUAL_LONG_PCT = 5.0
RECALC_MIN_DIFF_KCAL = 50          # mục tiêu mới lệch ≥ 50 kcal mới gợi ý tính lại


def vn_num(x: float, digits: int = 1) -> str:
    """Số kiểu Việt Nam cho câu hiển thị: 5.9 -> "5,9"; 1387 -> "1.387"."""
    t = f"{x:,.{digits}f}"
    return t.translate(str.maketrans(",.", ".,"))   # đổi chỗ dấu phẩy / dấu chấm


def gap_text(days: float) -> str:
    """Khoảng cách giữa 2 lần ghi, dễ đọc: dưới 1 ngày tính theo giờ."""
    if days < 1:
        return f"khoảng {max(1, round(days * 24))} giờ"
    return f"{vn_num(days, 1).removesuffix(',0')} ngày"


def water_goal(goal_water_ml: int | None, weight_kg: float | None) -> dict:
    """Mục tiêu nước: goals.water_ml nếu có (người dùng đã đặt / app đã tính); chưa có thì GỢI Ý theo cân nặng."""
    if goal_water_ml:
        return {"goal_ml": int(goal_water_ml), "source": "goal", "note": WATER_NOTE}
    if weight_kg:
        ml = goal_calculator.water_ml_for(float(weight_kg))
        ml = max(WATER_SUGGEST_MIN_ML, min(WATER_SUGGEST_MAX_ML, ml))
        return {"goal_ml": ml, "source": "suggested", "note": WATER_NOTE}
    return {"goal_ml": None, "source": None, "note": "Nhập cân nặng hoặc tự đặt mục tiêu nước. " + WATER_NOTE}


def weight_change(prev: dict | None, new_kg: float, new_at: datetime) -> dict:
    """So với lần ghi TRƯỚC thời điểm new_at. Bất thường -> app hỏi "có nhập nhầm không?" (không chặn cứng)."""
    if not prev:
        return {"previous_kg": None, "previous_at": None, "change_kg": None, "days_between": None,
                "unusual": False, "reason": None}
    prev_at = prev["logged_at"] if isinstance(prev["logged_at"], datetime) else datetime.fromisoformat(prev["logged_at"])
    prev_kg = float(prev["weight_kg"])
    change = round(new_kg - prev_kg, 1)
    days = abs((new_at - prev_at).total_seconds()) / 86400
    reason = None
    if days <= UNUSUAL_SHORT_DAYS and abs(change) >= UNUSUAL_SHORT_KG:
        reason = f"Chênh {vn_num(abs(change))} kg so với lần ghi cách {gap_text(days)}"
    elif days <= UNUSUAL_LONG_DAYS and abs(change) >= UNUSUAL_LONG_PCT / 100 * prev_kg:
        reason = f"Chênh {vn_num(abs(change))} kg (≥ {UNUSUAL_LONG_PCT:.0f}% cân nặng) trong {gap_text(days)}"
    return {"previous_kg": prev_kg, "previous_at": prev_at.isoformat(), "change_kg": change,
            "days_between": round(days, 1), "unusual": reason is not None, "reason": reason}


def target_distance(goal: dict | None, weight_kg: float) -> float | None:
    """Khoảng cách tới cân nặng mục tiêu (dương: còn phải giảm, âm: còn phải tăng). Trung tính."""
    if not goal or goal.get("target_weight_kg") is None:
        return None
    return round(weight_kg - float(goal["target_weight_kg"]), 1)


def goal_suggestion(profile: dict, goal: dict | None, new_weight: float, min_kcal: float, today: date) -> dict:
    """Gợi ý CÓ NÊN tính lại mục tiêu calo với cân nặng mới. KHÔNG ghi gì vào goals:
    chỉ đổi khi người dùng xác nhận qua POST /me/goal/recalculate."""
    if not goal:
        return {"should_recalculate": False, "reason": "Chưa có mục tiêu", "current_kcal": None, "suggested_kcal": None}
    need = ("gender", "birth_date", "height_cm", "activity_level")
    if any(not profile.get(k) for k in need):
        return {"should_recalculate": False, "reason": "Hồ sơ chưa đủ thông tin để tính lại",
                "current_kcal": float(goal["daily_kcal"]), "suggested_kcal": None}
    r = calculate_for(profile, goal, new_weight, min_kcal, today)
    current = float(goal["daily_kcal"])
    diff = r.daily_kcal - current
    should = abs(diff) >= RECALC_MIN_DIFF_KCAL
    sign = "+" if diff >= 0 else "−"
    reason = (f"Với cân nặng {vn_num(new_weight)} kg, mục tiêu tính theo công thức là {vn_num(r.daily_kcal, 0)} "
              f"kcal/ngày (hiện tại {vn_num(current, 0)} kcal, chênh {sign}{vn_num(abs(diff), 0)} kcal).")
    if not should:
        reason += f" Chênh dưới {RECALC_MIN_DIFF_KCAL} kcal nên chưa cần đổi."
    return {"should_recalculate": should, "reason": reason, "current_kcal": current,
            "suggested_kcal": r.daily_kcal, "diff_kcal": round(diff, 1)}


def calculate_for(profile: dict, goal: dict, weight_kg: float, min_kcal: float, today: date):
    from app.services.profile_service import age_on
    birth = profile["birth_date"]
    birth = birth if isinstance(birth, date) else date.fromisoformat(birth)
    return goal_calculator.calculate(
        gender=profile["gender"], age=age_on(birth, today), height_cm=float(profile["height_cm"]),
        weight_kg=float(weight_kg), activity=profile["activity_level"], goal_type=goal["goal_type"],
        pace_kg_per_week=float(goal.get("pace_kg_per_week") or 0), min_kcal=min_kcal)
