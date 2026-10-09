"""Cân nặng (U14).

Quyết định:
- Một ngày được ghi NHIỀU lần, lưu đủ lịch sử; biểu đồ dùng LẦN GHI CUỐI của ngày (hàm SQL weight_days).
- profiles.weight_kg luôn = lần ghi MỚI NHẤT (theo logged_at). Ghi bù một ngày cũ không đè cân nặng hiện tại.
- Chênh bất thường so với lần trước (≥ 2 kg trong ≤ 2 ngày, hoặc ≥ 5% trong ≤ 30 ngày): trả 409 WEIGHT_UNUSUAL
  để app hỏi "có nhập nhầm không?"; gửi lại với confirm_unusual = true là lưu (không chặn cứng).
- Ghi cân nặng KHÔNG BAO GIỜ tự đổi goals: chỉ trả GỢI Ý; đổi khi người dùng gọi POST /me/goal/recalculate.
- Thông tin trả về trung tính: giá trị, chênh lệch, khoảng cách tới mục tiêu; không đánh giá.
"""
from datetime import datetime, timedelta, timezone
from typing import Annotated

from fastapi import APIRouter, Depends, Path, Response, status
from postgrest.exceptions import APIError

from app.api.deps import CurrentUserDep
from app.api.routes.stats import FromQ, ToQ, check_range
from app.core.config import Settings, get_settings
from app.core.errors import AppError
from app.core.supabase_client import get_user_client
from app.schemas.body import WeightIn, WeightRange, WeightSaved
from app.services import body_service as bs
from app.services.daytime import range_bounds_utc, today_local
from app.services.meal_service import check_eaten_at
from app.services.profile_service import min_kcal_for

router = APIRouter(prefix="/weight", tags=["Cân nặng"])
SettingsDep = Annotated[Settings, Depends(get_settings)]
GOAL_COLUMNS = "id, goal_type, target_weight_kg, pace_kg_per_week, daily_kcal"
PROFILE_COLUMNS = "gender, birth_date, height_cm, weight_kg, activity_level"


def _active_goal(db, user_id: str) -> dict | None:
    rows = db.table("goals").select(GOAL_COLUMNS).eq("user_id", user_id).eq("is_active", True).limit(1).execute().data
    return rows[0] if rows else None


def _previous(db, user_id: str, before: datetime, exclude_id: int | None = None) -> dict | None:
    q = (db.table("weight_logs").select("id, weight_kg, logged_at").eq("user_id", user_id)
         .lt("logged_at", before.isoformat()).order("logged_at", desc=True).limit(2))
    rows = [r for r in (q.execute().data or []) if r["id"] != exclude_id]
    return rows[0] if rows else None


def _sync_profile_weight(db, user_id: str) -> int | None:
    """profiles.weight_kg = lần ghi mới nhất. Trả id của lần ghi mới nhất (None nếu không còn lần ghi nào)."""
    latest = (db.table("weight_logs").select("id, weight_kg").eq("user_id", user_id)
              .order("logged_at", desc=True).order("id", desc=True).limit(1).execute().data)
    if not latest:
        return None
    db.table("profiles").update({"weight_kg": float(latest[0]["weight_kg"])}).eq("id", user_id).execute()
    return latest[0]["id"]


def _saved(db, user_id: str, entry: dict, change: dict) -> dict:
    latest_id = _sync_profile_weight(db, user_id)
    prof = db.table("profiles").select(PROFILE_COLUMNS).limit(1).execute().data
    profile = prof[0] if prof else {}
    goal = _active_goal(db, user_id)
    kg = float(entry["weight_kg"])
    # Gợi ý dựa trên cân nặng HIỆN TẠI của hồ sơ (lần ghi mới nhất), không phải lần ghi bù cũ
    current_kg = float(profile.get("weight_kg") or kg)
    return {
        "entry": entry, "change": change,
        "target_weight_kg": float(goal["target_weight_kg"]) if goal and goal.get("target_weight_kg") else None,
        "distance_to_target_kg": bs.target_distance(goal, kg),
        "profile_weight_updated": latest_id == entry["id"],
        "goal_suggestion": bs.goal_suggestion(profile, goal, current_kg, min_kcal_for(profile.get("gender")),
                                              today_local(get_settings().app_timezone)),
    }


def _check_unusual(change: dict, confirmed: bool) -> None:
    if change["unusual"] and not confirmed:
        raise AppError(409, "WEIGHT_UNUSUAL", f"{change['reason']}. Bạn có nhập nhầm không?",
                       details={k: change[k] for k in ("previous_kg", "change_kg", "days_between")})


@router.post("", response_model=WeightSaved, status_code=status.HTTP_201_CREATED, summary="Ghi cân nặng")
def add_weight(body: WeightIn, user: CurrentUserDep):
    db = get_user_client(user.access_token)
    logged_at = body.logged_at or datetime.now(timezone.utc)
    check_eaten_at(logged_at)
    change = bs.weight_change(_previous(db, user.id, logged_at), body.weight_kg, logged_at)
    _check_unusual(change, body.confirm_unusual)
    try:
        entry = db.table("weight_logs").insert({"user_id": user.id, "weight_kg": body.weight_kg,
                                                "logged_at": logged_at.isoformat()}).execute().data[0]
    except APIError:
        raise AppError(422, "VALIDATION_ERROR", "Cân nặng không hợp lệ")
    return _saved(db, user.id, entry, change)


@router.get("", response_model=WeightRange, summary="Cân nặng trong khoảng: lịch sử, mỗi ngày 1 điểm, thay đổi")
def weight_range(user: CurrentUserDep, settings: SettingsDep, first: FromQ = None, last: ToQ = None):
    tz = settings.app_timezone
    last_day = last or today_local(tz)
    first, last = check_range(first or last_day - timedelta(days=29), last_day, settings)
    db = get_user_client(user.access_token)
    start, end = range_bounds_utc(first, last, tz)
    entries = (db.table("weight_logs").select("id, weight_kg, logged_at").eq("user_id", user.id)
               .gte("logged_at", start.isoformat()).lt("logged_at", end.isoformat())
               .order("logged_at").execute().data or [])
    days = db.rpc("weight_days", {"p_from": first.isoformat(), "p_to": last.isoformat(), "p_tz": tz}).execute().data or []
    values = [float(d["weight_kg"]) for d in days]
    goal = _active_goal(db, user.id)
    out = {"from_date": first, "to_date": last, "timezone": tz, "entries": entries,
           "days": [{"date": d["day"], "weight_kg": float(d["weight_kg"]), "entries": d["entries"]} for d in days],
           "target_weight_kg": float(goal["target_weight_kg"]) if goal and goal.get("target_weight_kg") else None}
    if values:
        out.update(first_kg=values[0], last_kg=values[-1], change_kg=round(values[-1] - values[0], 1),
                   min_kg=min(values), max_kg=max(values), distance_to_target_kg=bs.target_distance(goal, values[-1]))
    return out


@router.put("/{log_id}", response_model=WeightSaved, summary="Sửa một lần ghi cân nặng")
def update_weight(body: WeightIn, user: CurrentUserDep, log_id: Annotated[int, Path(ge=1)]):
    db = get_user_client(user.access_token)
    old = db.table("weight_logs").select("id, logged_at").eq("id", log_id).limit(1).execute().data
    if not old:
        raise AppError(404, "WEIGHT_NOT_FOUND", "Không tìm thấy lần ghi cân nặng")
    logged_at = body.logged_at or datetime.fromisoformat(old[0]["logged_at"])
    check_eaten_at(logged_at)
    change = bs.weight_change(_previous(db, user.id, logged_at, exclude_id=log_id), body.weight_kg, logged_at)
    _check_unusual(change, body.confirm_unusual)
    rows = (db.table("weight_logs").update({"weight_kg": body.weight_kg, "logged_at": logged_at.isoformat()})
            .eq("id", log_id).execute().data)
    if not rows:
        raise AppError(404, "WEIGHT_NOT_FOUND", "Không tìm thấy lần ghi cân nặng")
    return _saved(db, user.id, rows[0], change)


@router.delete("/{log_id}", status_code=status.HTTP_204_NO_CONTENT, summary="Xóa một lần ghi cân nặng")
def delete_weight(user: CurrentUserDep, log_id: Annotated[int, Path(ge=1)]):
    db = get_user_client(user.access_token)
    deleted = db.table("weight_logs").delete().eq("id", log_id).execute().data
    if not deleted:
        raise AppError(404, "WEIGHT_NOT_FOUND", "Không tìm thấy lần ghi cân nặng")
    _sync_profile_weight(db, user.id)    # xóa lần mới nhất -> hồ sơ quay về lần trước đó
    return Response(status_code=status.HTTP_204_NO_CONTENT)

