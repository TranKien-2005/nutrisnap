"""Dữ liệu vào / ra của chatbot (U15), thực đơn (U16), nhận xét (U17)."""
from datetime import date, datetime
from typing import Literal
from uuid import UUID

from pydantic import BaseModel, Field, field_validator

MealType = Literal["breakfast", "lunch", "dinner", "snack"]


# ---------- Chat ----------

class ChatIn(BaseModel):
    client_message_id: UUID | None = None
    # Giới hạn cứng 4000 ký tự ở đây; giới hạn thật (mặc định 1000) đọc từ app_settings.chat_max_chars
    message: str = Field(min_length=1, max_length=4000)


class ChatMessageOut(BaseModel):
    id: int
    role: Literal["user", "assistant"]
    content: str
    created_at: datetime
    is_reported: bool = False
    flags: list[str] = Field(default=[], deprecated=True, description="Giữ tên trường cho client cũ, luôn rỗng; cờ nội bộ không xuất ra API")
    safety_mode: str = "normal"
    support: "CrisisSupport | None" = None


class SupportLine(BaseModel):
    name: str
    number: str = Field(description="Số để app mở trình gọi điện (tel:)")
    note: str | None = None


class CrisisSupport(BaseModel):
    group: Literal["minor", "adult", "unknown"] = Field(description="Nhóm tuổi dùng để chọn số hỗ trợ")
    lines: list[SupportLine]
    context_lines: list[SupportLine] = Field(default=[], description="Số nhắc trong hướng dẫn phụ; backend cung cấp, app không suy đoán")


class ChatReply(BaseModel):
    user_message: ChatMessageOut
    reply: ChatMessageOut
    safety_mode: str = Field(description="normal | cautious | medical | risk | crisis")
    used_ai: bool = Field(description="false: câu trả lời soạn sẵn (khủng hoảng), không gọi AI, không trừ lượt")
    limit: int
    remaining: int
    support: CrisisSupport | None = Field(None, description="Chỉ có khi safety_mode = crisis")


class ChatHistory(BaseModel):
    max_chars: int = 1000
    messages: list[ChatMessageOut] = Field(description="Mới nhất trước")
    has_more: bool
    next_before_id: int | None = Field(None, description="Gửi lại làm before_id để lấy trang cũ hơn")
    limit: int
    remaining: int
    enabled: bool


class ReportIn(BaseModel):
    reason: str | None = Field(None, max_length=300)


# ---------- Thực đơn ----------

class MenuSuggestIn(BaseModel):
    client_message_id: UUID | None = None
    days: Literal[1, 7] = 1
    meal_types: list[MealType] = Field(default=["breakfast", "lunch", "dinner"], min_length=1, max_length=4)
    preferences: str | None = Field(None, max_length=200, description="Sở thích, ví dụ: thích món nước, ít dầu mỡ")
    avoid_food_ids: list[int] = Field(default=[], max_length=50)
    avoid_terms: list[str] = Field(default=[], max_length=20, description="Món / nguyên liệu muốn tránh, ví dụ: lòng")
    start_date: date | None = Field(None, description="Mặc định hôm nay")
    refresh: bool = Field(False, description="true: tạo mới dù hôm nay đã có thực đơn cùng yêu cầu")

    @field_validator("avoid_terms")
    @classmethod
    def clean_terms(cls, v: list[str]) -> list[str]:
        return [t.strip()[:40] for t in v if t and t.strip()]


class MenuItem(BaseModel):
    food_id: int
    name: str
    serving_label: str | None = None
    servings: float
    grams: float
    kcal: float
    protein: float
    carb: float
    fat: float
    may_contain: list[str] = Field([], description="Có thể chứa (theo tên món / công thức phổ biến)")


class Totals(BaseModel):
    kcal: float
    protein: float
    carb: float
    fat: float


class MenuMeal(BaseModel):
    meal_type: MealType
    label: str
    target_kcal: float
    items: list[MenuItem]
    totals: Totals


class MenuDay(BaseModel):
    day_index: int
    date: date
    meals: list[MenuMeal]
    totals: Totals
    kcal_diff_pct: float
    within_tolerance: bool


class MenuPlanOut(BaseModel):
    id: int
    start_date: date
    days_count: int
    target: dict
    days: list[MenuDay]
    warnings: list[str]
    notes: list[str]
    off_target: bool = Field(description="true: có ngày lệch mục tiêu quá dung sai sau khi đã chỉnh")
    added: list[dict]
    model: str | None = None
    ai_attempts: int
    cached: bool = False
    stale: bool = Field(False, description="true: dị ứng / chế độ ăn / mục tiêu đã đổi sau khi tạo (nên tạo lại)")
    stale_reason: str | None = None
    created_at: datetime


class MenuSummary(BaseModel):
    id: int
    start_date: date
    days_count: int
    off_target: bool
    target_kcal: float
    created_at: datetime


class SwapIn(BaseModel):
    day_index: int = Field(ge=1, le=7)
    meal_type: MealType
    food_id: int = Field(ge=1, description="Món cần đổi")
    exclude_food_ids: list[int] = Field(default=[], max_length=50, description="Món đã thử, không muốn được gợi ý lại")


class AddToDiaryIn(BaseModel):
    day_index: int = Field(ge=1, le=7)
    meal_type: MealType
    eaten_at: datetime | None = Field(None, description="Mặc định: ngày của thực đơn, giờ thường lệ của bữa")
    force: bool = Field(False, description="true: thêm lại dù bữa này đã được thêm trước đó")


# ---------- Nhận xét ----------

class InsightOut(BaseModel):
    can_refresh: bool = False
    period: Literal["day", "week"]
    period_start: date
    period_end: date
    partial: bool = Field(description="Ngày / tuần chưa kết thúc")
    status: Literal["ok", "insufficient_data"]
    message: str | None = None
    good: list[str]
    attention: list[str]
    suggestion: str | None
    source: Literal["ai", "rule"] | None = Field(None, description="rule: nhận xét theo quy tắc (AI lỗi / vi phạm)")
    cached: bool
    stale: bool = Field(description="true: nhật ký đã đổi sau khi tạo nhận xét và CHƯA tạo lại được (chờ / hết lượt)."
                                    " App hiện nhận xét kèm dòng báo lỗi thời")
    next_refresh_at: datetime | None = Field(None, description="Khi stale: thời điểm mở lại sẽ tự tạo nhận xét mới")
    generated_at: datetime | None = None
    refresh_remaining: int
    data: dict = Field(description="Số liệu tổng hợp đã dùng (do backend tính)")
