"""API hồ sơ (U03, U04, U05).

Đọc / ghi bằng USER client (token người dùng) -> RLS + GRANT theo cột áp dụng: người dùng chỉ
sửa được hồ sơ của mình và không sửa được role / is_locked dù có gửi lên.
"""
from datetime import date

from fastapi import APIRouter

from app.api.deps import CurrentUserDep
from app.core.errors import AppError
from app.core.supabase_client import get_user_client
from app.schemas.profile import GoalUpdate, MeResponse, ProfileUpdate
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
                      profile_completed=is_profile_completed(profile, active_goal))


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
