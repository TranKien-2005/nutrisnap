"""API hồ sơ (U03, U04, U05).

Đọc / ghi bằng USER client (token người dùng) -> RLS + GRANT theo cột áp dụng: người dùng chỉ
sửa được hồ sơ của mình và không sửa được role / is_locked dù có gửi lên.
"""
from datetime import date

from typing import Annotated

from fastapi import APIRouter, File, UploadFile

from app.api.deps import CurrentUserDep
from app.core.errors import AppError
from app.core.supabase_client import get_user_client
from app.schemas.body import WaterGoalIn
from app.schemas.profile import GoalUpdate, MeResponse, ProfileUpdate
from app.core.config import get_settings
from app.services import admin_service, avatar_service, body_service
from app.services.daytime import today_local
from app.services.profile_service import RESTRICTED_FLAGS, age_on, is_profile_completed, min_kcal_for

router = APIRouter(prefix="/me", tags=["Hồ sơ"])

PROFILE_COLUMNS = ("display_name, avatar_path, gender, birth_date, height_cm, weight_kg, activity_level, "
                   "diet_type, allergies, health_flags, share_images_for_training")
GOAL_COLUMNS = ("id, goal_type, target_weight_kg, pace_kg_per_week, bmr, tdee, daily_kcal, protein_g, "
                "carb_g, fat_g, water_ml, created_at")


def _load_me(user) -> MeResponse:
    db = get_user_client(user.access_token)
    prof = db.table("profiles").select(PROFILE_COLUMNS).limit(1).execute()
    if not prof.data:
        raise AppError(404, "PROFILE_NOT_FOUND", "Chưa có hồ sơ")
    goal = db.table("goals").select(GOAL_COLUMNS).eq("is_active", True).limit(1).execute()
    profile, active_goal = prof.data[0], (goal.data[0] if goal.data else None)
    return MeResponse(id=user.id, email=user.email, role=user.role, profile=profile, goal=active_goal,
                      profile_completed=is_profile_completed(profile, active_goal),
                      avatar_url=avatar_service.signed_url(user.id, profile.get("avatar_path")))


@router.get("", response_model=MeResponse, summary="Hồ sơ + mục tiêu hiện tại")
def get_me(user: CurrentUserDep):
    return _load_me(user)


@router.put("", response_model=MeResponse, summary="Cập nhật hồ sơ (U03, U05)")
def update_me(body: ProfileUpdate, user: CurrentUserDep):
    # exclude_unset: chỉ ghi các trường app gửi lên, trường không gửi giữ nguyên
    changes = body.model_dump(exclude_unset=True, mode="json")
    if changes:
        res = get_user_client(user.access_token).table("profiles").update(changes).eq("id", user.id).execute()
        if not res.data:
            raise AppError(404, "PROFILE_NOT_FOUND", "Chưa có hồ sơ")
    return _load_me(user)


def _set_avatar(db, user_id: str, path: str | None) -> None:
    db.table("profiles").update({"avatar_path": path}).eq("id", user_id).execute()


def _current_avatar(db) -> str | None:
    rows = db.table("profiles").select("avatar_path").limit(1).execute().data
    return rows[0]["avatar_path"] if rows else None


@router.post("/avatar", response_model=MeResponse, summary="Đổi ảnh đại diện (U05)")
def upload_avatar(user: CurrentUserDep, image: Annotated[UploadFile, File(description="Ảnh JPEG / PNG / WebP, tối đa 8 MB")]):
    admin_service.check_rate("avatar:" + user.id, 10, 3600)
    limit = int(get_settings().max_upload_mb * 1024 * 1024)
    raw = image.file.read(limit + 1)
    if len(raw) > limit:
        raise AppError(413, "IMAGE_TOO_LARGE", f"Ảnh quá lớn (tối đa {limit // (1024 * 1024)} MB)")
    data = avatar_service.prepare(raw)
    db = get_user_client(user.access_token)
    old = _current_avatar(db)
    path = avatar_service.new_path(user.id)
    try:
        avatar_service.upload(path, data)
    except Exception as exc:
        raise AppError(503, "STORAGE_UNAVAILABLE", "Không lưu được ảnh, vui lòng thử lại") from exc
    try:
        _set_avatar(db, user.id, path)
    except Exception as exc:
        avatar_service.remove(user.id, path)       # không để sót tệp mồ côi, ảnh cũ vẫn còn dùng được
        raise AppError(503, "STORAGE_UNAVAILABLE", "Không lưu được ảnh, vui lòng thử lại") from exc
    avatar_service.remove(user.id, old)
    return _load_me(user)


@router.delete("/avatar", response_model=MeResponse, summary="Xóa ảnh đại diện (U05)")
def delete_avatar(user: CurrentUserDep):
    db = get_user_client(user.access_token)
    old = _current_avatar(db)
    _set_avatar(db, user.id, None)
    avatar_service.remove(user.id, old)
    return _load_me(user)


@router.put("/goal", response_model=MeResponse, summary="Đặt mục tiêu mới (U04), giữ lịch sử mục tiêu cũ")
def set_goal(body: GoalUpdate, user: CurrentUserDep):
    db = get_user_client(user.access_token)
    prof = db.table("profiles").select("gender, birth_date, weight_kg, health_flags").limit(1).execute()
    if not prof.data:
        raise AppError(404, "PROFILE_NOT_FOUND", "Chưa có hồ sơ")
    profile = prof.data[0]

    # Kiểm tra an toàn phía server (BR08, BR10): không tin hoàn toàn vào app
    if body.goal_type == "lose":
        birth = profile.get("birth_date")
        if birth and age_on(date.fromisoformat(birth)) < 18:
            raise AppError(422, "GOAL_NOT_ALLOWED", "Người dưới 18 tuổi không nên đặt mục tiêu giảm cân")
        if RESTRICTED_FLAGS & set(profile.get("health_flags") or []):
            raise AppError(422, "GOAL_NOT_ALLOWED",
                           "Với tình trạng sức khỏe đã khai báo, hãy hỏi ý kiến chuyên gia trước khi giảm cân")
        if body.target_weight_kg and profile.get("weight_kg") and body.target_weight_kg >= profile["weight_kg"]:
            raise AppError(422, "VALIDATION_ERROR", "Cân nặng mục tiêu phải nhỏ hơn cân nặng hiện tại")
    minimum = min_kcal_for(profile.get("gender"))
    if body.daily_kcal < minimum:
        raise AppError(422, "KCAL_TOO_LOW", f"Mức calo mỗi ngày không được thấp hơn {minimum:.0f} kcal")

    # Giữ lịch sử: tắt mục tiêu cũ rồi thêm mục tiêu mới (unique index đảm bảo chỉ 1 mục tiêu active)
    db.table("goals").update({"is_active": False}).eq("user_id", user.id).eq("is_active", True).execute()
    db.table("goals").insert({**body.model_dump(mode="json"), "user_id": user.id, "is_active": True}).execute()
    return _load_me(user)


GOAL_COPY = ("goal_type, target_weight_kg, pace_kg_per_week, bmr, tdee, daily_kcal, protein_g, carb_g, fat_g, water_ml")


def _active_goal_row(db, user_id: str) -> dict:
    rows = db.table("goals").select(GOAL_COPY).eq("user_id", user_id).eq("is_active", True).limit(1).execute().data
    if not rows:
        raise AppError(422, "NO_GOAL", "Bạn chưa đặt mục tiêu")
    return rows[0]


def _replace_goal(db, user_id: str, row: dict) -> None:
    """Giữ lịch sử: tắt mục tiêu cũ rồi thêm mục tiêu mới (thống kê ngày cũ vẫn dùng mục tiêu cũ)."""
    db.table("goals").update({"is_active": False}).eq("user_id", user_id).eq("is_active", True).execute()
    db.table("goals").insert({**row, "user_id": user_id, "is_active": True}).execute()


@router.post("/goal/recalculate", response_model=MeResponse,
             summary="Tính lại mục tiêu theo cân nặng hiện tại (chỉ khi người dùng xác nhận)")
def recalculate_goal(user: CurrentUserDep):
    """Gọi SAU KHI người dùng đồng ý với gợi ý trả về từ POST /weight. Giữ nguyên loại mục tiêu, tốc độ,
    cân nặng mục tiêu, mục tiêu nước (có thể do người dùng tự đặt); tính lại calo, macro theo BR05–BR09."""
    db = get_user_client(user.access_token)
    prof = db.table("profiles").select("gender, birth_date, height_cm, weight_kg, activity_level, health_flags").limit(1).execute()
    profile = prof.data[0] if prof.data else {}
    if any(not profile.get(k) for k in ("gender", "birth_date", "height_cm", "weight_kg", "activity_level")):
        raise AppError(422, "PROFILE_INCOMPLETE", "Hồ sơ chưa đủ thông tin để tính lại mục tiêu")
    goal = _active_goal_row(db, user.id)
    weight = float(profile["weight_kg"])
    if goal["goal_type"] == "lose":
        if goal.get("target_weight_kg") and weight <= float(goal["target_weight_kg"]):
            raise AppError(422, "TARGET_REACHED", "Cân nặng hiện tại đã bằng hoặc thấp hơn cân nặng mục tiêu. "
                                                  "Hãy chọn mục tiêu mới trong phần Sửa hồ sơ và mục tiêu")
        if age_on(date.fromisoformat(profile["birth_date"])) < 18 or RESTRICTED_FLAGS & set(profile.get("health_flags") or []):
            raise AppError(422, "GOAL_NOT_ALLOWED", "Với hồ sơ hiện tại, hãy chọn lại mục tiêu trong phần Sửa hồ sơ")
    r = body_service.calculate_for(profile, goal, weight, min_kcal_for(profile.get("gender")),
                                    today_local(get_settings().app_timezone))
    _replace_goal(db, user.id, {
        "goal_type": goal["goal_type"], "target_weight_kg": goal.get("target_weight_kg"),
        "pace_kg_per_week": goal.get("pace_kg_per_week"), "bmr": round(r.bmr, 1), "tdee": round(r.tdee, 1),
        "daily_kcal": r.daily_kcal, "protein_g": r.protein_g, "carb_g": r.carb_g, "fat_g": r.fat_g,
        "water_ml": goal.get("water_ml") or r.water_ml,
    })
    return _load_me(user)


@router.put("/goal/water", response_model=MeResponse, summary="Tự đặt mục tiêu nước (U13)")
def set_water_goal(body: WaterGoalIn, user: CurrentUserDep):
    """Sao chép mục tiêu hiện tại với water_ml mới (giữ lịch sử, không sửa đè)."""
    db = get_user_client(user.access_token)
    goal = _active_goal_row(db, user.id)
    _replace_goal(db, user.id, {**goal, "water_ml": body.water_ml})
    return _load_me(user)
