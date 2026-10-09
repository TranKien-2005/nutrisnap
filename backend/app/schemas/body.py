"""Dữ liệu vào / ra của thống kê khoảng ngày (U12), nước uống (U13), cân nặng (U14)."""
from datetime import date as Date, datetime

from pydantic import BaseModel, Field

from app.schemas.meals import GoalTargets, Nutrients
from app.services.body_service import WATER_ENTRY_MAX_ML, WATER_ENTRY_MIN_ML, WEIGHT_MAX_KG, WEIGHT_MIN_KG


# ---------- Thống kê ----------

class DayStat(Nutrients):
    date: Date
    logged: bool = Field(description="false: ngày KHÔNG ghi bữa nào (khác ngày ghi 0 kcal); không tính vào trung bình")
    meal_count: int
    water_ml: int
    goal: GoalTargets | None = Field(None, description="Mục tiêu áp dụng cho CHÍNH ngày đó (theo lịch sử goals)")
    status: str = Field(description="not_logged | no_goal | under | on_target | over")
    diff_kcal: float | None = Field(None, description="Đã ăn − mục tiêu (chỉ khi có ghi và có mục tiêu)")


class RangeResponse(BaseModel):
    from_date: Date
    to_date: Date
    timezone: str
    tolerance_pct: float = Field(description="Đạt mục tiêu khi |đã ăn − mục tiêu| ≤ tolerance_pct% mục tiêu")
    days: list[DayStat]


class MacroPct(BaseModel):
    protein: float
    carb: float
    fat: float


class TopFood(BaseModel):
    food_id: int | None = None
    name: str
    times: int
    days: int
    total_kcal: float


class WaterSummary(BaseModel):
    days_logged: int
    average_ml_per_logged_day: float | None = None


class SummaryResponse(BaseModel):
    from_date: Date
    to_date: Date
    timezone: str
    days_total: int
    days_logged: int
    days_not_logged: int
    totals: Nutrients
    average_per_logged_day: Nutrients | None = Field(None, description="Chỉ chia cho số ngày CÓ ghi")
    days_with_goal: int
    days_on_target: int
    days_over: int
    days_under: int
    average_goal_kcal: float | None = None
    macro_energy_pct: MacroPct | None = Field(None, description="% năng lượng từ protein / carb / fat, cộng = 100")
    tolerance_pct: float
    water: WaterSummary
    top_foods: list[TopFood]


# ---------- Nước ----------

class WaterIn(BaseModel):
    amount_ml: int = Field(ge=WATER_ENTRY_MIN_ML, le=WATER_ENTRY_MAX_ML, description="1–2000 ml mỗi lần ghi")
    logged_at: datetime | None = Field(None, description="Mặc định: bây giờ")


class WaterLog(BaseModel):
    id: int
    amount_ml: int
    logged_at: datetime


class WaterGoal(BaseModel):
    goal_ml: int | None = None
    source: str | None = Field(None, description="goal: lấy từ mục tiêu · suggested: gợi ý 35 ml × kg · null: chưa có")
    note: str


class WaterDay(BaseModel):
    date: Date
    timezone: str
    total_ml: int
    entries: list[WaterLog]
    goal: WaterGoal
    remaining_ml: int | None = None


class WaterRangeDay(BaseModel):
    date: Date
    total_ml: int
    goal_ml: int | None = None


class WaterRange(BaseModel):
    from_date: Date
    to_date: Date
    timezone: str
    days: list[WaterRangeDay]


class WaterGoalIn(BaseModel):
    water_ml: int = Field(ge=500, le=6000, description="Mục tiêu nước tự đặt (ml/ngày)")


# ---------- Cân nặng ----------

class WeightIn(BaseModel):
    weight_kg: float = Field(ge=WEIGHT_MIN_KG, le=WEIGHT_MAX_KG, description="25–300 kg")
    logged_at: datetime | None = Field(None, description="Mặc định: bây giờ")
    confirm_unusual: bool = Field(False, description="true: người dùng đã xác nhận số chênh bất thường là đúng")


class WeightLog(BaseModel):
    id: int
    weight_kg: float
    logged_at: datetime


class WeightChange(BaseModel):
    previous_kg: float | None = None
    previous_at: datetime | None = None
    change_kg: float | None = None
    days_between: float | None = None
    unusual: bool = False
    reason: str | None = None


class GoalSuggestion(BaseModel):
    should_recalculate: bool
    reason: str
    current_kcal: float | None = None
    suggested_kcal: float | None = None
    diff_kcal: float | None = None


class WeightSaved(BaseModel):
    entry: WeightLog
    change: WeightChange
    target_weight_kg: float | None = None
    distance_to_target_kg: float | None = Field(None, description="Cân nặng − mục tiêu (dương: còn giảm, âm: còn tăng)")
    profile_weight_updated: bool = Field(description="true: đây là lần ghi mới nhất nên profiles.weight_kg đã cập nhật")
    goal_suggestion: GoalSuggestion = Field(description="CHỈ là gợi ý; goals không bị đổi")


class WeightDay(BaseModel):
    date: Date
    weight_kg: float = Field(description="Lần ghi cuối của ngày")
    entries: int


class WeightRange(BaseModel):
    from_date: Date
    to_date: Date
    timezone: str
    entries: list[WeightLog] = Field(description="Mọi lần ghi (lịch sử đầy đủ)")
    days: list[WeightDay] = Field(description="Mỗi ngày 1 điểm (lần ghi cuối) cho biểu đồ")
    first_kg: float | None = None
    last_kg: float | None = None
    change_kg: float | None = None
    min_kg: float | None = None
    max_kg: float | None = None
    target_weight_kg: float | None = None
    distance_to_target_kg: float | None = None
