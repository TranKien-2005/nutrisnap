"""Dữ liệu vào / ra của nhật ký bữa ăn (U10) và thống kê ngày (U11)."""
from datetime import date as Date, datetime

from pydantic import BaseModel, Field

from app.schemas.ai import MealItemIn, MealOut, MealType


class MealItemUpdate(MealItemIn):
    """Một món khi sửa bữa. Có `id`: món cũ (không đổi food_id / gam thì giữ nguyên số đã ghi).
    Không có `id`: món mới thêm vào bữa."""
    id: int | None = Field(None, ge=1)


class MealUpdate(BaseModel):
    """PUT /meals/{id}: chỉ trường nào gửi lên mới được đổi. `items` gửi lên = danh sách món MỚI ĐẦY ĐỦ
    (món cũ không có trong danh sách sẽ bị xóa khỏi bữa)."""
    meal_type: MealType | None = None
    eaten_at: datetime | None = Field(None, description="Được đổi sang ngày khác")
    note: str | None = Field(None, max_length=500)
    items: list[MealItemUpdate] | None = Field(None, min_length=1, max_length=30)


class MealCopy(BaseModel):
    eaten_at: datetime = Field(description="Ngày giờ của bữa mới, ví dụ 2026-10-10T12:00:00+07:00")
    meal_type: MealType | None = Field(None, description="Bỏ trống: giữ loại bữa cũ")


class Nutrients(BaseModel):
    kcal: float
    protein: float
    carb: float
    fat: float


class MealListResponse(BaseModel):
    date: Date | None = Field(None, description="Có khi gọi ?date=")
    from_date: Date | None = None
    to_date: Date | None = None
    timezone: str
    page: int
    page_size: int
    total: int
    has_more: bool
    meals: list[MealOut]
    totals: Nutrients | None = Field(None, description="Tổng các bữa trong ngày (chỉ có khi gọi ?date=); "
                                                      "luôn bằng /stats/daily cùng ngày")


class GoalTargets(BaseModel):
    goal_id: int
    goal_type: str
    kcal: float
    protein: float | None = None
    carb: float | None = None
    fat: float | None = None
    water_ml: int | None = None


class MealTypeSummary(Nutrients):
    meal_count: int


class DailyStats(BaseModel):
    date: Date
    timezone: str
    consumed: Nutrients = Field(description="Đã ăn = tổng total_* các bữa trong ngày")
    goal: GoalTargets | None = Field(None, description="Mục tiêu có hiệu lực trong ngày; null nếu chưa đặt")
    remaining: Nutrients | None = Field(None, description="max(mục tiêu - đã ăn, 0); null nếu chưa có mục tiêu")
    over: Nutrients | None = Field(None, description="max(đã ăn - mục tiêu, 0)")
    kcal_percent: float | None = Field(None, description="% calo so với mục tiêu (có thể > 100)")
    is_over_kcal: bool = False
    by_meal_type: dict[MealType, MealTypeSummary]
    meal_count: int
    water_ml: int = Field(0, description="Nước đã uống trong ngày (water_logs)")
