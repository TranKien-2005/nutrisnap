"""Nước uống (U13): ghi, xem theo ngày, xóa lần ghi nhầm, tổng theo ngày cho biểu đồ.

Ngày theo giờ Việt Nam (services/daytime.py). Mọi truy vấn bằng USER client: RLS water_logs_own bảo đảm
chỉ đọc / xóa được nước của chính mình.
"""
from datetime import date, datetime, timezone
from typing import Annotated

from fastapi import APIRouter, Depends, Path, Query, Response, status
from postgrest.exceptions import APIError

from app.api.deps import CurrentUserDep
from app.api.routes.stats import FromQ, ToQ, check_range, goal_for_day
from app.core.config import Settings, get_settings
from app.core.errors import AppError
from app.core.supabase_client import get_user_client
from app.schemas.body import WaterDay, WaterIn, WaterRange
from app.services import body_service as bs
from app.services import stats_service as ss
from app.services.daytime import day_bounds_utc, local_date, today_local
from app.services.meal_service import check_eaten_at

router = APIRouter(prefix="/water", tags=["Nước uống"])
SettingsDep = Annotated[Settings, Depends(get_settings)]


def _day_view(db, user_id: str, day: date, tz: str) -> dict:
    start, end = day_bounds_utc(day, tz)
    entries = (db.table("water_logs").select("id, amount_ml, logged_at").eq("user_id", user_id)
               .gte("logged_at", start.isoformat()).lt("logged_at", end.isoformat())
               .order("logged_at").execute().data or [])
    total = sum(int(e["amount_ml"]) for e in entries)
    goal = goal_for_day(db, user_id, end.isoformat())
    prof = db.table("profiles").select("weight_kg").limit(1).execute().data
    g = bs.water_goal(goal.get("water_ml") if goal else None, prof[0].get("weight_kg") if prof else None)
    return {"date": day, "timezone": tz, "total_ml": total, "entries": entries, "goal": g,
            "remaining_ml": max(g["goal_ml"] - total, 0) if g["goal_ml"] else None}


@router.post("", response_model=WaterDay, status_code=status.HTTP_201_CREATED, summary="Ghi một lần uống nước")
def add_water(body: WaterIn, user: CurrentUserDep, settings: SettingsDep):
    tz = settings.app_timezone
    logged_at = body.logged_at or datetime.now(timezone.utc)
    check_eaten_at(logged_at)                 # không ghi ở tương lai
    day = local_date(logged_at, tz)
    db = get_user_client(user.access_token)
    current = _day_view(db, user.id, day, tz)["total_ml"]
    if current + body.amount_ml > bs.WATER_DAY_MAX_ML:
        raise AppError(422, "WATER_DAY_LIMIT",
                       f"Tổng nước trong ngày không vượt quá {bs.WATER_DAY_MAX_ML} ml (đã ghi {current} ml)")
    try:
        db.table("water_logs").insert({"user_id": user.id, "amount_ml": body.amount_ml,
                                       "logged_at": logged_at.isoformat()}).execute()
    except APIError:
        raise AppError(422, "VALIDATION_ERROR", "Không ghi được lượng nước")
    return _day_view(db, user.id, day, tz)


@router.get("", response_model=WaterDay, summary="Nước uống một ngày: các lần ghi, tổng, mục tiêu")
def water_of_day(user: CurrentUserDep, settings: SettingsDep,
                 day: Annotated[date | None, Query(alias="date", description="YYYY-MM-DD, mặc định hôm nay")] = None):
    tz = settings.app_timezone
    return _day_view(get_user_client(user.access_token), user.id, day or today_local(tz), tz)


@router.delete("/{log_id}", status_code=status.HTTP_204_NO_CONTENT, summary="Xóa một lần ghi nước (hoàn tác / ghi nhầm)")
def delete_water(user: CurrentUserDep, log_id: Annotated[int, Path(ge=1)]):
    deleted = get_user_client(user.access_token).table("water_logs").delete().eq("id", log_id).execute().data
    if not deleted:   # không có HOẶC của người khác (RLS: xóa 0 dòng)
        raise AppError(404, "WATER_NOT_FOUND", "Không tìm thấy lần ghi nước")
    return Response(status_code=status.HTTP_204_NO_CONTENT)


@router.get("/range", response_model=WaterRange, summary="Tổng nước mỗi ngày trong khoảng (biểu đồ)")
def water_range(user: CurrentUserDep, settings: SettingsDep, first: FromQ = None, last: ToQ = None):
    first, last = check_range(first, last, settings)
    rows = ss.fetch_days(get_user_client(user.access_token), first, last, settings.app_timezone)
    return {"from_date": first, "to_date": last, "timezone": settings.app_timezone,
            "days": [{"date": r["day"], "total_ml": int(r["water_ml"] or 0), "goal_ml": r.get("goal_water_ml")}
                     for r in rows]}

