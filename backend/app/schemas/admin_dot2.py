"""Hợp đồng và kiểm tra cấu hình của GĐ9 Đợt 2."""
from typing import Literal

from pydantic import BaseModel, ConfigDict, Field

from app.core.errors import AppError
from app.schemas.admin import FoodWrite, Reason


class SuggestionApprove(FoodWrite):
    """Admin có thể sửa số liệu trước khi đưa vào danh mục chung, nên dùng đủ quy tắc của FoodWrite."""


class SuggestionMerge(BaseModel):
    model_config = ConfigDict(extra="forbid")
    target_id: int = Field(gt=0)


class FeedbackReview(BaseModel):
    model_config = ConfigDict(extra="forbid", str_strip_whitespace=True)
    status: Literal["accepted", "rejected"]
    correct_label: str | None = Field(default=None, min_length=1, max_length=120)
    in_training: bool = False


class SettingWrite(BaseModel):
    model_config = ConfigDict(extra="forbid")
    value: object


class PromptPreview(BaseModel):
    model_config = ConfigDict(extra="forbid")
    content: str = Field(min_length=1, max_length=8000)
    mode: Literal["normal", "cautious", "crisis"] = "normal"


def _invalid(message: str) -> AppError:
    return AppError(422, "INVALID_SETTING", message)


def _number(value, lo: float, hi: float, integer: bool = False):
    if isinstance(value, bool) or not isinstance(value, (int, float)) or not lo <= value <= hi:
        raise _invalid(f"Giá trị phải là số trong khoảng {lo:g}–{hi:g}")
    if integer and int(value) != value:
        raise _invalid("Giá trị phải là số nguyên")
    return int(value) if integer else value


def _bool(value):
    if not isinstance(value, bool):
        raise _invalid("Giá trị phải là true hoặc false")
    return value


def _prompt(value):
    if not isinstance(value, str) or not 1 <= len(value.strip()) <= 8000:
        raise _invalid("Prompt dài 1–8000 ký tự")
    return value.strip()


def _topics(value):
    if not isinstance(value, list) or not 1 <= len(value) <= 50 or any(
            not isinstance(t, str) or not 1 <= len(t.strip()) <= 200 for t in value):
        raise _invalid("Cần 1–50 chủ đề, mỗi chủ đề dài 1–200 ký tự")
    return [t.strip() for t in value]


def _min_kcal(value):
    if not isinstance(value, dict) or set(value) != {"male", "female"}:
        raise _invalid("Cần đủ male và female")
    return {k: _number(v, 800, 3000, True) for k, v in value.items()}


def _crisis(value):
    """Mỗi nhóm tuổi bắt buộc có ít nhất một số điện thoại, nếu không người dùng khủng hoảng không có nơi gọi."""
    if not isinstance(value, dict) or set(value) != {"adult", "minor"}:
        raise _invalid("Cần đủ nhóm adult và minor")
    for group in value.values():
        lines = group.get("lines") if isinstance(group, dict) else None
        if not isinstance(lines, list) or not lines:
            raise _invalid("Mỗi nhóm phải có số cấp cứu")
        for line in lines:
            number = line.get("number") if isinstance(line, dict) else None
            if not isinstance(number, str) or not number.isdigit() or not 3 <= len(number) <= 15:
                raise _invalid("Số cấp cứu chỉ gồm 3–15 chữ số")
    return value


# Chỉ gồm khóa backend thực sự đọc; gemini_model, maintenance_mode, min_app_version chưa có code dùng nên không cho chỉnh.
SETTING_RULES = {
    "chatbot_enabled": _bool,
    "daily_chat_limit": lambda v: _number(v, 0, 1000, True),
    "chat_max_chars": lambda v: _number(v, 50, 4000, True),
    "chat_history_turns": lambda v: _number(v, 0, 20, True),
    "chat_system_prompt": _prompt,
    "chat_refuse_topics": _topics,
    "menu_daily_limit": lambda v: _number(v, 0, 100, True),
    "ai_daily_budget": lambda v: _number(v, 0, 100000, True),
    "daily_scan_limit": lambda v: _number(v, 0, 1000, True),
    "min_kcal": _min_kcal,
    "crisis_support": _crisis,
    "food_kcal_warning_ratio": lambda v: _number(v, 0, 2),
    "food_kcal_warning_abs": lambda v: _number(v, 0, 920),
}


def validate_setting(key: str, value):
    rule = SETTING_RULES.get(key)
    if rule is None:
        raise AppError(404, "UNKNOWN_SETTING", "Khóa cấu hình không được phép chỉnh")
    return rule(value)


__all__ = ["SuggestionApprove", "SuggestionMerge", "Reason", "FeedbackReview", "SettingWrite", "PromptPreview",
           "SETTING_RULES", "validate_setting"]
