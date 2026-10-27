"""Hợp đồng admin riêng, không thay đổi hợp đồng Android."""
from typing import Literal
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field, model_validator


class FoodWrite(BaseModel):
    model_config = ConfigDict(extra="forbid", str_strip_whitespace=True, allow_inf_nan=False)

    code: str = Field(pattern=r"^[a-z0-9]+(-[a-z0-9]+)*$", max_length=120)
    name_vi: str = Field(min_length=1, max_length=120)
    name_en: str | None = Field(default=None, max_length=120)
    category: str = Field(min_length=1, max_length=120)
    food_kind: Literal["dish", "ingredient", "drink", "snack"] = "dish"
    kcal_100g: float = Field(ge=0, le=920)
    protein_100g: float = Field(ge=0, le=100)
    carb_100g: float = Field(ge=0, le=100)
    fat_100g: float = Field(ge=0, le=100)
    fiber_100g: float | None = Field(default=None, ge=0, le=100)
    sodium_mg_100g: float | None = Field(default=None, ge=0, le=100000)
    default_serving_g: float = Field(default=100, gt=0, le=5000)
    serving_label: str | None = Field(default=None, max_length=120)
    source: Literal["VN_FCT", "USDA", "custom", "recipe"]
    source_ref: str = Field(min_length=1, max_length=1000)
    needs_verification: bool = False
    ingredient_tags: list[Literal["meat", "poultry", "fish", "shellfish", "egg", "milk", "peanut",
                                 "tree_nut", "soy", "gluten", "sesame"]] = Field(default_factory=list, max_length=11)
    aliases: list[str] = Field(default_factory=list, max_length=50)

    @model_validator(mode="after")
    def valid_aliases(self):
        if self.protein_100g + self.carb_100g + self.fat_100g > 100.5:
            raise ValueError("Tổng protein + carb + fat không được vượt 100,5 g/100 g")
        self.aliases = list(dict.fromkeys(a.strip() for a in self.aliases))
        if any(not a or len(a) > 120 for a in self.aliases):
            raise ValueError("Tên gọi khác phải dài 1–120 ký tự")
        return self


class Reason(BaseModel):
    model_config = ConfigDict(extra="forbid", str_strip_whitespace=True)
    reason: str = Field(min_length=5, max_length=500)


class LockWrite(Reason):
    is_locked: bool


class RoleWrite(Reason):
    role: Literal["user", "support", "content_admin", "super_admin"]


class AliasWrite(BaseModel):
    model_config = ConfigDict(extra="forbid", str_strip_whitespace=True)
    alias: str = Field(min_length=1, max_length=120)


class ImportCommit(BaseModel):
    model_config = ConfigDict(extra="forbid")
    idempotency_key: UUID
    preview_token: str = Field(min_length=1, max_length=6_000_000)
