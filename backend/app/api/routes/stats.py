"""Thống kê ngày cho trang chủ (U11) và thống kê khoảng ngày (U12).

GET /stats/daily là NGUỒN DUY NHẤT của các con số trên trang chủ. "Đã ăn" được cộng từ meals.total_*
của đúng tập bữa mà GET /meals?date= trả về (cùng hàm meal_service.meals_in_range, cùng khoảng giờ
Việt Nam) -> hai màn hình luôn cùng một số sau mọi lần thêm / sửa / xóa.
"""
from datetime import date, timedelta
from typing import Annotated

from fastapi import APIRouter, Depends, Query

from app.api.deps import CurrentUserDep
from app.core.config import Settings, get_settings
from app.core.errors import AppError
from app.core.supabase_client import get_user_client
from app.schemas.body import RangeResponse, SummaryResponse
from app.schemas.meals import DailyStats
from app.services import meal_service as ms
from app.services import stats_service as ss
from app.services.daytime import day_bounds_utc, today_local

router = APIRouter(prefix="/stats", tags=["Thống kê"])

MEAL_TYPES = ("breakfast", "lunch", "dinner", "snack")
GOAL_COLUMNS = "id, goal_type, daily_kcal, protein_g, carb_g, fat_g, water_ml, created_at"


def goal_for_day(db, user_id: str, day_end_iso: str) -> dict | None:
    """Mục tiêu có hiệu lực trong ngày: bản ghi goals MỚI NHẤT được tạo trước khi ngày đó kết thúc.
    Xem ngày cũ thì so với mục tiêu lúc đó (đổi mục tiêu hôm nay không làm đổi kết quả hôm qua).
    Ngày trước cả mục tiêu đầu tiên: dùng mục tiêu đang hoạt động."""
    rows = (db.table("goals").select(GOAL_COLUMNS).eq("user_id", user_id)
            .lt("created_at", day_end_iso).order("created_at", desc=True).limit(1).execute().data)
    if not rows:
        rows = (db.table("goals").select(GOAL_COLUMNS).eq("user_id", user_id).eq("is_active", True)
                .limit(1).execute().data)
    return rows[0] if rows else None


def build_daily_stats(day: date, tz: str, meals: list[dict], goal: dict | None, water_ml: int) -> dict:
    """Phần tính toán thuần (không gọi CSDL) để unit test."""
    consumed = ms.sum_totals(meals)
    by_type = {}
    for t in MEAL_TYPES:
        of_type = [m for m in meals if m["meal_type"] == t]
        by_type[t] = {**ms.sum_totals(of_type), "meal_count": len(of_type)}

    out = {"date": day, "timezone": tz, "consumed": consumed, "by_meal_type": by_type,
           "meal_count": len(meals), "water_ml": water_ml}
    if goal:
        target = {"kcal": float(goal["daily_kcal"]),
                  "protein": _f(goal.get("protein_g")), "carb": _f(goal.get("carb_g")), "fat": _f(goal.get("fat_g"))}
        out["goal"] = {"goal_id": goal["id"], "goal_type": goal["goal_type"], **target,
                       "water_ml": goal.get("water_ml")}
        # Macro chưa đặt mục tiêu thì phần còn lại / vượt là 0 (không tự đặt mục tiêu thay người dùng)
        out["remaining"] = {n: round(max((target[n] or 0) - consumed[n], 0), 1) if target[n] is not None else 0
                            for n in ms.NUTRIENTS}
        out["over"] = {n: round(max(consumed[n] - target[n], 0), 1) if target[n] is not None else 0
                       for n in ms.NUTRIENTS}
        out["kcal_percent"] = round(consumed["kcal"] / target["kcal"] * 100, 1)
        out["is_over_kcal"] = consumed["kcal"] > target["kcal"]
    return out


def _f(v):
    return float(v) if v is not None else None


@router.get("/daily", response_model=DailyStats, summary="Tổng hợp một ngày cho trang chủ (U11)")
def daily_stats(
    user: CurrentUserDep,
    settings: Annotated[Settings, Depends(get_settings)],
    day: Annotated[date | None, Query(alias="date", description="YYYY-MM-DD (giờ Việt Nam); bỏ trống = hôm nay")] = None,
):
    tz = settings.app_timezone
    day = day or today_local(tz)
    start, end = day_bounds_utc(day, tz)
    db = get_user_client(user.access_token)

    # Chỉ lấy cột tổng (nhẹ hơn cả danh sách món), nhưng CÙNG hàm và CÙNG khoảng với GET /meals
    meals, _ = ms.meals_in_range(db, user.id, start, end, columns=ms.TOTAL_COLUMNS)
    goal = goal_for_day(db, user.id, end.isoformat())
    water = (db.table("water_logs").select("amount_ml").eq("user_id", user.id)
             .gte("logged_at", start.isoformat()).lt("logged_at", end.isoformat()).execute().data or [])
    return build_daily_stats(day, tz, meals, goal, sum(int(w["amount_ml"]) for w in water))


# ---------- Khoảng ngày (U12) ----------

def check_range(first: date | None, last: date | None, settings: Settings, default_days: int = 7) -> tuple[date, date]:
    """Mặc định: 7 ngày gần nhất tính cả hôm nay. Không quá stats_range_max_days ngày, không vượt quá hôm nay."""
    today = today_local(settings.app_timezone)
    last = last or today
    first = first or (last - timedelta(days=default_days - 1))
    if first > last:
        raise AppError(422, "VALIDATION_ERROR", "from phải trước hoặc bằng to")
    if last > today:
        raise AppError(422, "VALIDATION_ERROR", "to không được ở tương lai")
    if (last - first).days + 1 > settings.stats_range_max_days:
        raise AppError(422, "RANGE_TOO_LONG", f"Khoảng ngày tối đa {settings.stats_range_max_days} ngày")
    return first, last


FromQ = Annotated[date | None, Query(alias="from", description="YYYY-MM-DD, mặc định 6 ngày trước 'to'")]
ToQ = Annotated[date | None, Query(alias="to", description="YYYY-MM-DD, mặc định hôm nay (giờ Việt Nam)")]


@router.get("/streak", summary="Chuỗi ngày ghi bữa ăn và huy hiệu (U22)")
def stats_streak(user: CurrentUserDep, settings: Annotated[Settings, Depends(get_settings)]):
    today = today_local(settings.app_timezone)
    rows = ss.fetch_days(get_user_client(user.access_token), today - timedelta(days=ss.STREAK_WINDOW_DAYS - 1), today,
                         settings.app_timezone)
    return ss.streak_summary(rows, today)


@router.get("/range", response_model=RangeResponse, summary="Từng ngày trong khoảng: đã ăn, mục tiêu của ngày đó (U12)")
def stats_range(user: CurrentUserDep, settings: Annotated[Settings, Depends(get_settings)],
                first: FromQ = None, last: ToQ = None):
    first, last = check_range(first, last, settings)
    tol = ss.goal_tolerance_pct()
    rows = ss.fetch_days(get_user_client(user.access_token), first, last, settings.app_timezone)
    return {"from_date": first, "to_date": last, "timezone": settings.app_timezone, "tolerance_pct": tol,
            "days": [ss.day_out(r, tol) for r in rows]}


@router.get("/summary", response_model=SummaryResponse, summary="Tổng hợp khoảng ngày: trung bình, ngày đạt mục tiêu, macro, món hay ăn (U12)")
def stats_summary(user: CurrentUserDep, settings: Annotated[Settings, Depends(get_settings)],
                  first: FromQ = None, last: ToQ = None):
    first, last = check_range(first, last, settings)
    db = get_user_client(user.access_token)
    tol = ss.goal_tolerance_pct()
    days = [ss.day_out(r, tol) for r in ss.fetch_days(db, first, last, settings.app_timezone)]
    top = ss.fetch_top_foods(db, first, last, settings.app_timezone, 5)
    return {"from_date": first, "to_date": last, "timezone": settings.app_timezone, **ss.summarize(days, top, tol)}
