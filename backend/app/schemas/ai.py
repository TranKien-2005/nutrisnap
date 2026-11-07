"""Dữ liệu trả về của POST /ai/recognize và dữ liệu vào / ra của /meals."""
from datetime import datetime
from typing import Literal

from pydantic import BaseModel, Field, model_validator

MatchStatus = Literal["matched", "not_found", "no_data"]
MealType = Literal["breakfast", "lunch", "dinner", "snack"]


class RecognizedItem(BaseModel):
    ai_name: str = Field(description="Tên món AI nhận diện (tiếng Việt)")
    ai_name_en: str | None = None
    confidence: float = Field(ge=0, le=1)
    low_confidence: bool = Field(description="true nếu confidence < ngưỡng (BR13) -> app tô vàng")
    grams: float = Field(description="Số gam AI ước lượng")
    status: MatchStatus = Field(description="matched: có số liệu · no_data: có món nhưng chưa có số liệu · "
                                            "not_found: không có trong CSDL")
    food_id: int | None = None
    food_name: str | None = Field(None, description="Tên món trong CSDL (khi matched / no_data)")
    matched_by: str | None = Field(None, description="dataset_label | name_vi | alias_in_name | name_en")
    default_serving_g: float | None = None
    serving_label: str | None = None
    # Số liệu / 100 g của món đã khớp (null khi no_data / not_found): app dùng để tính lại ngay khi người dùng
    # sửa số gam (chỉ để xem trước; khi lưu, POST /meals vẫn tự tính lại từ CSDL)
    kcal_100g: float | None = None
    protein_100g: float | None = None
    carb_100g: float | None = None
    fat_100g: float | None = None
    # Chỉ có khi status = matched; no_data / not_found để trống, app yêu cầu người dùng nhập
    kcal: float | None = None
    protein: float | None = None
    carb: float | None = None
    fat: float | None = None
    notes: str | None = None
    shared: bool = Field(False, description="Món dùng chung giữa mâm: app chia số gam theo số người ăn (Phần 2)")


class RecognizeResponse(BaseModel):
    is_food: bool
    meal_type: MealType
    image_path: str | None = Field(None, description="Đường dẫn ảnh trong Storage, gửi lại khi lưu bữa ăn (null nếu không phải đồ ăn)")
    image_url: str | None = Field(None, description="Signed URL xem ảnh, hết hạn sau 1 giờ")
    ai_request_id: int | None = None
    model: str
    items: list[RecognizedItem]
    total_kcal: float = Field(description="Tổng calo các món matched")
    total_protein: float
    total_carb: float
    total_fat: float
    has_unresolved: bool = Field(description="true nếu có món no_data / not_found cần người dùng xử lý")
    scans_left_today: int | None = None
    comment: str | None = Field(None, description="Một câu lời bình về bữa ăn (đã lọc), null nếu không có / bị lọc")
    diners_hint: int | None = Field(None, description="Số người ăn AI đoán theo số chén / bộ đũa (1–12)")
    disclaimer: str = "Kết quả là ước lượng, hãy kiểm tra trước khi lưu."


class MealItemIn(BaseModel):
    """Một món khi lưu bữa ăn. Có food_id: backend tự tính dinh dưỡng từ CSDL.
    Không có food_id (món nhập tay): bắt buộc name + manual_kcal (tổng của phần ăn này)."""
    food_id: int | None = Field(None, ge=1)
    name: str | None = Field(None, max_length=120, description="Bắt buộc khi nhập tay")
    grams: float = Field(gt=0, le=5000)
    manual_kcal: float | None = Field(None, ge=0, le=10000)
    manual_protein: float | None = Field(None, ge=0, le=1000)
    manual_carb: float | None = Field(None, ge=0, le=2000)
    manual_fat: float | None = Field(None, ge=0, le=1000)
    ai_label: str | None = Field(None, max_length=120, description="Tên AI gốc (nếu món đến từ nhận diện)")
    ai_confidence: float | None = Field(None, ge=0, le=1)

    @model_validator(mode="after")
    def check_manual(self):
        if self.food_id is None and (not self.name or self.manual_kcal is None):
            raise ValueError("Món nhập tay cần có tên (name) và calo (manual_kcal)")
        return self


class MealCreate(BaseModel):
    meal_type: MealType
    eaten_at: datetime | None = Field(None, description="Mặc định: bây giờ")
    image_path: str | None = Field(None, max_length=300)
    ai_request_id: int | None = Field(None, ge=1)
    note: str | None = Field(None, max_length=500)
    items: list[MealItemIn] = Field(min_length=1, max_length=30)


class MealItemOut(BaseModel):
    id: int
    food_id: int | None
    name_snapshot: str
    ai_label: str | None = None
    grams: float
    kcal: float
    protein: float
    carb: float
    fat: float
    ai_confidence: float | None = None
    is_manual: bool = Field(False, description="true: số liệu do người dùng tự nhập (không tính từ CSDL)")
    # Số liệu / 100 g HIỆN TẠI của món gốc, để app xem trước khi sửa số gam (null: món đã xóa / chưa có số liệu)
    kcal_100g: float | None = None
    protein_100g: float | None = None
    carb_100g: float | None = None
    fat_100g: float | None = None


class MealOut(BaseModel):
    id: int
    meal_type: str
    eaten_at: datetime
    image_path: str | None
    image_url: str | None = Field(None, description="Signed URL xem ảnh, hết hạn sau 1 giờ")
    source: str
    note: str | None = None
    total_kcal: float
    total_protein: float
    total_carb: float
    total_fat: float
    items: list[MealItemOut]
    feedback_created: int = Field(0, description="Số bản ghi ai_feedback được tạo (món bị đổi tên so với AI)")
