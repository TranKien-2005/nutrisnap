"""Dữ liệu vào của chức năng cộng đồng (U23–U30, A15–A23)."""
from typing import Annotated, Literal
from uuid import UUID

from pydantic import BaseModel, Field, StringConstraints

Reason = Annotated[str, StringConstraints(strip_whitespace=True, min_length=3, max_length=500)]
MealField = Literal["items", "grams", "kcal", "macros", "photo"]


class CommentWrite(BaseModel):
    content: Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=500)]


class MealPreview(BaseModel):
    meal_id: int = Field(gt=0)
    fields: list[MealField] = Field(default_factory=lambda: ["items", "kcal", "photo"], max_length=5)


class ReportCreate(BaseModel):
    target_type: Literal["post", "comment", "user"]
    target_id: Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=64)]
    reason: Literal["spam", "sexual", "violence", "hate", "self_harm", "privacy", "misinformation", "other"]
    detail: Annotated[str, StringConstraints(strip_whitespace=True, max_length=500)] | None = None


class AppealCreate(BaseModel):
    target_type: Literal["post", "comment", "restriction"]
    target_id: int = Field(gt=0)
    reason: Annotated[str, StringConstraints(strip_whitespace=True, min_length=10, max_length=1000)]


# ---------- Admin ----------
class AdminReason(BaseModel):
    reason: Reason


class ReviewDecision(BaseModel):
    decision: Literal["allow", "block"]
    reason: Reason | None = None


class ReportDecision(BaseModel):
    outcome: Literal["dismiss", "hide", "warn"]
    reason: Reason | None = None


class AppealDecision(BaseModel):
    outcome: Literal["uphold", "reverse"]
    reason: Reason


class RestrictionCreate(BaseModel):
    user_id: UUID
    kind: Literal["warning", "no_post", "no_comment"]
    days: int | None = Field(None, ge=1, le=3650)     # None = vô thời hạn (chỉ super_admin)
    reason: Reason


class TopicWrite(BaseModel):
    name: Annotated[str, StringConstraints(strip_whitespace=True, min_length=2, max_length=40)]
    sort_order: int = Field(0, ge=0, le=1000)
    is_active: bool = True


class RulesWrite(BaseModel):
    text: Annotated[str, StringConstraints(strip_whitespace=True, min_length=20, max_length=5000)]
