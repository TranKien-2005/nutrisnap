"""Dữ liệu vào / ra của API hồ sơ (/me) và mục tiêu (/me/goal)."""
from datetime import date
from typing import Literal

from pydantic import BaseModel, Field, field_validator

ActivityLevel = Literal["sedentary", "light", "moderate", "active", "very_active"]
GoalType = Literal["lose", "maintain", "gain", "muscle"]
HealthFlag = Literal["pregnant", "breastfeeding", "chronic_condition"]


class ProfileUpdate(BaseModel):
    """PUT /me: chỉ các cột người dùng được sửa (khớp GRANT theo cột ở 02_rls.sql)."""
    display_name: str | None = Field(None, max_length=50)
    gender: Literal["male", "female"] | None = None
    birth_date: date | None = None
    height_cm: float | None = Field(None, ge=100, le=250)
    weight_kg: float | None = Field(None, ge=25, le=300)
    activity_level: ActivityLevel | None = None
    diet_type: str | None = Field(None, max_length=50)
    allergies: list[str] | None = Field(None, max_length=30)
    health_flags: list[HealthFlag] | None = None
    share_images_for_training: bool | None = None

    @field_validator("birth_date")
    @classmethod
    def reasonable_age(cls, v: date | None) -> date | None:
        if v is None:
            return v
        today = date.today()
        age = today.year - v.year - ((today.month, today.day) < (v.month, v.day))
        if not 13 <= age <= 100:                      # BR04
            raise ValueError("Tuổi phải từ 13 đến 100")
        return v

    @field_validator("allergies")
    @classmethod
    def clean_allergies(cls, v: list[str] | None) -> list[str] | None:
        if v is None:
            return v
        return [a.strip()[:50] for a in v if a and a.strip()]


class GoalUpdate(BaseModel):
    """PUT /me/goal: kết quả CalorieCalculator trên app (U04). Backend kiểm tra lại các giới hạn an toàn."""
    goal_type: GoalType
    target_weight_kg: float | None = Field(None, ge=25, le=300)
    pace_kg_per_week: float | None = Field(None, ge=0, le=1)
    bmr: float | None = Field(None, ge=500, le=5000)
    tdee: float | None = Field(None, ge=500, le=8000)
    daily_kcal: float = Field(ge=800, le=6000)
    protein_g: float | None = Field(None, ge=0, le=600)
    carb_g: float | None = Field(None, ge=0, le=1000)
    fat_g: float | None = Field(None, ge=0, le=400)
    water_ml: int | None = Field(None, ge=0, le=10000)


class Goal(BaseModel):
    id: int
    goal_type: str
    target_weight_kg: float | None = None
    pace_kg_per_week: float | None = None
    bmr: float | None = None
    tdee: float | None = None
    daily_kcal: float
    protein_g: float | None = None
    carb_g: float | None = None
    fat_g: float | None = None
    water_ml: int | None = None
    created_at: str | None = None


class Profile(BaseModel):
    display_name: str | None = None
    avatar_path: str | None = None
    gender: str | None = None
    birth_date: date | None = None
    height_cm: float | None = None
    weight_kg: float | None = None
    activity_level: str | None = None
    diet_type: str | None = None
    allergies: list[str] = []
    health_flags: list[str] = []
    share_images_for_training: bool = False


class MeResponse(BaseModel):
    id: str
    email: str | None
    role: str
    profile: Profile
    goal: Goal | None = Field(None, description="Mục tiêu đang dùng (null nếu chưa thiết lập)")
    profile_completed: bool
    avatar_url: str | None = Field(None, description="Link xem ảnh đại diện, hết hạn sau 1 giờ")
