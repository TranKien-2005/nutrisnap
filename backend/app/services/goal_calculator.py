"""Tính mục tiêu calo / macro / nước (BR05–BR11, docs/01) phía server.

Bản Python của app/src/main/java/.../utils/CalorieCalculator.java, CÙNG công thức và CÙNG cách làm tròn
(Java Math.round = làm tròn nửa lên, khác round() của Python là làm tròn về số chẵn).
Dùng để gợi ý tính lại mục tiêu khi cân nặng thay đổi (GĐ7) và POST /me/goal/recalculate.
Có test đối chiếu với đúng các ví dụ của CalorieCalculatorTest trên Android.
"""
import math
from dataclasses import dataclass, field

ACTIVITY_FACTORS = {"sedentary": 1.2, "light": 1.375, "moderate": 1.55, "active": 1.725, "very_active": 1.9}
MACRO_PCT = {   # protein / carb / fat theo % calo (BR09)
    "lose": (0.30, 0.40, 0.30), "maintain": (0.20, 0.50, 0.30),
    "gain": (0.20, 0.55, 0.25), "muscle": (0.30, 0.45, 0.25),
}
KCAL_PER_KG_FAT = 7700
MAX_DEFICIT = 750
GAIN_SURPLUS = 300
MUSCLE_SURPLUS = 250
WATER_ML_PER_KG = 35          # BR11


def round_half_up(x: float) -> int:
    return int(math.floor(x + 0.5))


@dataclass
class GoalResult:
    bmr: float
    tdee: float
    raw_kcal: float
    daily_kcal: int
    raised_to_minimum: bool
    protein_g: int
    carb_g: int
    fat_g: int
    water_ml: int
    warnings: list[str] = field(default_factory=list)


def bmr(gender: str, weight_kg: float, height_cm: float, age: int) -> float:
    """Mifflin-St Jeor (BR05)."""
    base = 10 * weight_kg + 6.25 * height_cm - 5 * age
    return base + 5 if gender == "male" else base - 161


def water_ml_for(weight_kg: float) -> int:
    """BR11: 35 ml × kg, làm tròn tới 50 ml."""
    return round_half_up(weight_kg * WATER_ML_PER_KG / 50.0) * 50


def calculate(gender: str, age: int, height_cm: float, weight_kg: float, activity: str, goal_type: str,
              pace_kg_per_week: float = 0, min_kcal: float = 1200) -> GoalResult:
    if activity not in ACTIVITY_FACTORS or goal_type not in MACRO_PCT:
        raise ValueError("Thiếu hoặc sai mức vận động / loại mục tiêu")
    b = bmr(gender, weight_kg, height_cm, age)
    t = b * ACTIVITY_FACTORS[activity]
    warnings = []
    if goal_type == "lose":
        deficit = (pace_kg_per_week or 0) * KCAL_PER_KG_FAT / 7
        if deficit > MAX_DEFICIT:
            deficit = MAX_DEFICIT
            warnings.append("Tốc độ giảm đã được giới hạn ở mức thâm hụt 750 kcal/ngày")
        raw = t - deficit
    elif goal_type == "gain":
        raw = t + GAIN_SURPLUS
    elif goal_type == "muscle":
        raw = t + MUSCLE_SURPLUS
    else:
        raw = t
    floor = max(min_kcal, b)          # BR08: không thấp hơn mức tối thiểu và không thấp hơn BMR
    raised = raw < floor
    target = round_half_up(floor if raised else raw)
    if raised:
        warnings.append(f"Mức calo đã được nâng lên {target} kcal để đảm bảo an toàn")
    p, c, f = MACRO_PCT[goal_type]
    return GoalResult(bmr=b, tdee=t, raw_kcal=raw, daily_kcal=target, raised_to_minimum=raised,
                      protein_g=round_half_up(target * p / 4), carb_g=round_half_up(target * c / 4),
                      fat_g=round_half_up(target * f / 9), water_ml=water_ml_for(weight_kg), warnings=warnings)
