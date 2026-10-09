"""Nghiệp vụ hồ sơ dùng chung cho /auth và /me."""
from datetime import date

from app.core.supabase_client import get_admin_client

REQUIRED_PROFILE_FIELDS = ("gender", "birth_date", "height_cm", "weight_kg", "activity_level")
RESTRICTED_FLAGS = {"pregnant", "breastfeeding", "chronic_condition"}


def is_profile_completed(profile: dict | None, goal: dict | None) -> bool:
    """Đã đủ thông tin cơ bản và có mục tiêu đang dùng -> app vào thẳng trang chủ."""
    return bool(profile) and goal is not None and all(profile.get(f) not in (None, "")
                                                      for f in REQUIRED_PROFILE_FIELDS)


def profile_completed_for(user_id: str) -> bool:
    """Dùng sau khi đăng nhập (chưa có user client) -> đọc bằng admin client."""
    db = get_admin_client()
    prof = db.table("profiles").select(",".join(REQUIRED_PROFILE_FIELDS)).eq("id", user_id).limit(1).execute()
    goal = db.table("goals").select("id").eq("user_id", user_id).eq("is_active", True).limit(1).execute()
    return is_profile_completed(prof.data[0] if prof.data else None, goal.data[0] if goal.data else None)


def age_on(birth: date, today: date | None = None) -> int:
    today = today or date.today()
    return today.year - birth.year - ((today.month, today.day) < (birth.month, birth.day))


def min_kcal_for(gender: str | None) -> float:
    """Mức calo tối thiểu (BR08), admin chỉnh trong app_settings."""
    row = get_admin_client().table("app_settings").select("value").eq("key", "min_kcal").limit(1).execute()
    values = row.data[0]["value"] if row.data else {"male": 1500, "female": 1200}
    return float(values.get(gender or "female", 1200))
