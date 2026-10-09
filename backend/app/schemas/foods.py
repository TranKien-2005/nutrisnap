"""Kiểu dữ liệu trả về của API món ăn (cũng là tài liệu cho Swagger và app Android)."""
from datetime import datetime

from pydantic import BaseModel, Field, model_validator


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


class Serving(BaseModel):
    label: str = Field(description="'1 chén', '1 tô', '100 g'")
    grams: float
    is_default: bool = False


class FoodDetail(FoodBase):
    status: str
    aliases: list[str] = Field(default_factory=list, description="Các tên gọi khác")
    servings: list[Serving] = Field(default_factory=list,
                                    description="Khẩu phần để chọn (U08): khẩu phần mẫu, các khẩu phần thêm, luôn có 100 g")


# ---------- Món tự tạo, đề xuất món (U09) ----------

class ServingIn(BaseModel):
    label: str = Field(min_length=1, max_length=40)
    grams: float = Field(gt=0, le=5000)


class CustomFoodIn(BaseModel):
    """Số liệu nhập THEO KHẨU PHẦN (ví dụ 1 cái bánh 60 g = 250 kcal) như trên bao bì;
    backend đổi ra / 100 g để lưu. Muốn nhập theo 100 g thì đặt serving_g = 100."""
    name_vi: str = Field(min_length=1, max_length=120)
    name_en: str | None = Field(None, max_length=120)
    category: str | None = Field(None, max_length=50)
    serving_label: str = Field("1 phần", min_length=1, max_length=40)
    serving_g: float = Field(gt=0, le=2000, description="Khối lượng của khẩu phần (gam)")
    kcal: float = Field(ge=0, le=5000, description="Calo của khẩu phần")
    protein: float | None = Field(None, ge=0, le=1000)
    carb: float | None = Field(None, ge=0, le=1000)
    fat: float | None = Field(None, ge=0, le=1000)
    fiber: float | None = Field(None, ge=0, le=1000)
    extra_servings: list[ServingIn] = Field(default_factory=list, max_length=10)
    allow_duplicate: bool = Field(False, description="true: vẫn tạo dù trùng tên món đã có (đã xem gợi ý)")


class SuggestIn(BaseModel):
    """Đề xuất đưa món vào CSDL chung: gửi món mới (food) HOẶC đề xuất một món riêng đã có (from_food_id)."""
    food: CustomFoodIn | None = None
    from_food_id: int | None = Field(None, ge=1)
    source_ref: str | None = Field(None, max_length=300, description="Nguồn số liệu: bao bì, website... để admin kiểm tra")

    @model_validator(mode="after")
    def exactly_one(self):
        if (self.food is None) == (self.from_food_id is None):
            raise ValueError("Gửi đúng một trong hai: food hoặc from_food_id")
        return self


class SimilarFood(BaseModel):
    id: int
    name_vi: str
    is_custom: bool
    kcal_100g: float | None = None
    match_rank: int


class MyFood(BaseModel):
    id: int
    name_vi: str
    name_en: str | None = None
    category: str | None = None
    kcal_100g: float | None = None
    protein_100g: float | None = None
    carb_100g: float | None = None
    fat_100g: float | None = None
    fiber_100g: float | None = None
    default_serving_g: float | None = None
    serving_label: str | None = None
    kind: str = Field(description="custom: món riêng · suggestion: đã gửi đề xuất")
    status: str = Field(description="approved (món riêng dùng được ngay) | pending | rejected")
    reject_reason: str | None = None
    source_ref: str | None = None
    suggested_at: datetime | None = None
    reviewed_at: datetime | None = None
    created_at: datetime
    servings: list[Serving] = Field(default_factory=list)


class CustomFoodResult(BaseModel):
    food: MyFood
    warnings: list[str] = Field(default_factory=list, description="Cảnh báo không chặn (calo lệch macro...)")
    similar: list[SimilarFood] = Field(default_factory=list, description="Món gần giống đã có, gợi ý dùng lại")
