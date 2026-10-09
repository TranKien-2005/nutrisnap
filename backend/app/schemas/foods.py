"""Kiểu dữ liệu trả về của API món ăn (cũng là tài liệu cho Swagger và app Android)."""
from pydantic import BaseModel, Field


class FoodBase(BaseModel):
    id: int
    code: str | None = Field(None, description="Mã ổn định của món chung; null với món riêng")
    name_vi: str
    name_en: str | None = None
    category: str | None = None
    food_kind: str = Field(description="dish | ingredient | drink | snack")
    kcal_100g: float | None = Field(None, description="null khi món chưa có số liệu (needs_verification)")
    protein_100g: float | None = None
    carb_100g: float | None = None
    fat_100g: float | None = None
    fiber_100g: float | None = None
    sodium_mg_100g: float | None = None
    default_serving_g: float | None = Field(None, description="Khẩu phần mẫu (gam)")
    serving_label: str | None = Field(None, description="Ví dụ: '1 tô', '1 chén'")
    source: str | None = None
    source_ref: str | None = Field(None, description="Trích dẫn nguồn số liệu")
    needs_verification: bool = Field(description="true: chưa có số liệu đã xác minh, app phải cho nhập tay")
    is_custom: bool = Field(description="true: món riêng của chính người dùng")


class FoodSearchItem(FoodBase):
    matched_alias: str = Field(description="Tên / tên gọi khác khớp với từ khóa")
    match_rank: int = Field(description="1 chính xác, 2 khớp đầu, 3 chứa chuỗi, 4 gần giống")


class FoodSearchResponse(BaseModel):
    query: str
    page: int
    page_size: int
    total: int
    has_more: bool
    items: list[FoodSearchItem]


class FoodDetail(FoodBase):
    status: str
    aliases: list[str] = Field(default_factory=list, description="Các tên gọi khác")
