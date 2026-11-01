"""Thống kê khoảng ngày (U12) và tóm tắt 7 ngày (dùng lại cho chatbot GĐ8).

Nguồn số liệu: hàm SQL stats_days (08_gd7.sql) cộng meals.total_* theo ngày giờ Việt Nam, CÙNG nguồn với
GET /stats/daily và GET /meals (GĐ6), nên tổng mỗi ngày luôn khớp. Phần còn lại ở đây là tính toán thuần
trên ≤ 366 dòng đã gom sẵn (unit test được, không cần CSDL).

Quy ước quan trọng:
- logged = ngày có ÍT NHẤT 1 bữa. Ngày không ghi KHÔNG được tính vào trung bình (khác với "ghi 0 kcal":
  ví dụ chỉ uống nước lọc -> logged = true, kcal = 0, vẫn tính).
- Đạt mục tiêu: |đã ăn − mục tiêu| ≤ dung sai % × mục tiêu (app_settings.goal_tolerance_pct, mặc định 10).
"""
import logging
import time
from datetime import date, timedelta

from app.core.supabase_client import get_admin_client
from app.services.daytime import today_local

logger = logging.getLogger(__name__)
NUTRIENTS = ("kcal", "protein", "carb", "fat")
DEFAULT_TOLERANCE_PCT = 10.0
_tol_cache: tuple[float, float] | None = None   # (giá trị, thời điểm đọc)


def goal_tolerance_pct() -> float:
    """Dung sai "đạt mục tiêu" (%), admin chỉnh ở app_settings; cache 10 phút."""
    global _tol_cache
    if _tol_cache and time.monotonic() - _tol_cache[1] < 600:
        return _tol_cache[0]
    value = DEFAULT_TOLERANCE_PCT
    try:
        row = get_admin_client().table("app_settings").select("value").eq("key", "goal_tolerance_pct").limit(1).execute()
        if row.data:
            value = float(row.data[0]["value"])
    except Exception:
        logger.warning("Không đọc được goal_tolerance_pct, dùng mặc định %s", value)
    _tol_cache = (value, time.monotonic())
    return value


def fetch_days(db, first: date, last: date, tz: str) -> list[dict]:
    """Gọi hàm SQL stats_days bằng USER client (RLS + auth.uid(): chỉ số của chính người gọi)."""
    return db.rpc("stats_days", {"p_from": first.isoformat(), "p_to": last.isoformat(), "p_tz": tz}).execute().data or []


def fetch_top_foods(db, first: date, last: date, tz: str, limit: int = 5) -> list[dict]:
    return db.rpc("stats_top_foods", {"p_from": first.isoformat(), "p_to": last.isoformat(), "p_tz": tz,
                                      "p_limit": limit}).execute().data or []


# ---------- Tính toán thuần ----------

STREAK_WINDOW_DAYS = 366  # Giới hạn của hàm SQL stats_days.


def streak_summary(rows: list[dict], today: date) -> dict:
    """Chuỗi ngày và huy hiệu (U22) từ các dòng stats_days.

    Hôm nay chưa ghi không làm mất chuỗi vì ngày chưa kết thúc. Chỉ thưởng việc ghi đều và đạt protein, nước;
    không có huy hiệu cho ăn ít calo để tránh khuyến khích ăn kiêng quá mức.
    """
    logged = {date.fromisoformat(str(r["day"])) for r in rows if int(r["meal_count"]) > 0}
    current, day = 0, today if today in logged else today - timedelta(days=1)
    while day in logged:
        current += 1
        day -= timedelta(days=1)
    longest = run = 0
    previous = None
    for day in sorted(logged):
        run = run + 1 if previous and day - previous == timedelta(days=1) else 1
        longest = max(longest, run)
        previous = day
    protein = sum(1 for r in rows if int(r["meal_count"]) > 0 and r.get("goal_protein")
                  and float(r.get("protein") or 0) >= float(r["goal_protein"]))
    water = sum(1 for r in rows if r.get("goal_water_ml") and int(r.get("water_ml") or 0) >= int(r["goal_water_ml"]))
    badges = [("first_meal", len(logged), 1), ("streak_7", longest, 7), ("streak_30", longest, 30),
              ("protein_7", protein, 7), ("water_7", water, 7)]
    return {"current_streak": current, "longest_streak": longest, "logged_days": len(logged),
            "badges": [{"id": badge, "progress": min(value, target), "target": target, "earned": value >= target}
                       for badge, value, target in badges]}


def _f(v) -> float | None:
    return float(v) if v is not None else None


def day_out(row: dict, tolerance_pct: float) -> dict:
    """Một dòng của stats_days -> dữ liệu 1 ngày cho app (kèm trạng thái so với mục tiêu của chính ngày đó)."""
    logged = int(row["meal_count"]) > 0
    consumed = {n: round(float(row[n] or 0), 1) for n in NUTRIENTS}
    goal = None
    if row.get("goal_id") is not None:
        goal = {"goal_id": row["goal_id"], "goal_type": row["goal_type"], "kcal": float(row["goal_kcal"]),
                "protein": _f(row.get("goal_protein")), "carb": _f(row.get("goal_carb")), "fat": _f(row.get("goal_fat")),
                "water_ml": row.get("goal_water_ml")}
    status = "not_logged"
    diff = None
    if logged and goal:
        diff = round(consumed["kcal"] - goal["kcal"], 1)
        if abs(diff) <= tolerance_pct / 100 * goal["kcal"]:
            status = "on_target"
        else:
            status = "over" if diff > 0 else "under"
    elif logged:
        status = "no_goal"
    return {"date": row["day"], "logged": logged, "meal_count": int(row["meal_count"]), **consumed,
            "water_ml": int(row.get("water_ml") or 0), "goal": goal, "status": status, "diff_kcal": diff}


def macro_percentages(protein_g: float, carb_g: float, fat_g: float) -> dict | None:
    """Tỷ lệ % NĂNG LƯỢNG từ protein (4 kcal/g), carb (4) và fat (9); cộng lại ĐÚNG 100,0.
    Làm tròn 1 chữ số theo phương pháp phần dư lớn nhất (largest remainder) để tổng không thành 99,9 / 100,1."""
    energy = {"protein": protein_g * 4, "carb": carb_g * 4, "fat": fat_g * 9}
    total = sum(energy.values())
    if total <= 0:
        return None
    tenths = {k: v / total * 1000 for k, v in energy.items()}   # đơn vị 0,1 %
    floored = {k: int(v) for k, v in tenths.items()}
    left = 1000 - sum(floored.values())
    for k in sorted(tenths, key=lambda k: tenths[k] - floored[k], reverse=True)[:left]:
        floored[k] += 1
    return {k: v / 10 for k, v in floored.items()}


def summarize(days: list[dict], top_foods: list[dict], tolerance_pct: float) -> dict:
    """days: kết quả day_out(). Trung bình CHỈ trên ngày có ghi (ngày không ghi không bị tính là 0 kcal)."""
    logged = [d for d in days if d["logged"]]
    n = len(logged)
    totals = {k: round(sum(d[k] for d in logged), 1) for k in NUTRIENTS}
    with_goal = [d for d in logged if d["goal"]]
    out = {
        "days_total": len(days), "days_logged": n, "days_not_logged": len(days) - n,
        "totals": totals,
        "average_per_logged_day": {k: round(totals[k] / n, 1) for k in NUTRIENTS} if n else None,
        "days_with_goal": len(with_goal),
        "days_on_target": sum(1 for d in with_goal if d["status"] == "on_target"),
        "days_over": sum(1 for d in with_goal if d["status"] == "over"),
        "days_under": sum(1 for d in with_goal if d["status"] == "under"),
        "average_goal_kcal": round(sum(d["goal"]["kcal"] for d in with_goal) / len(with_goal), 1) if with_goal else None,
        "macro_energy_pct": macro_percentages(totals["protein"], totals["carb"], totals["fat"]),
        "tolerance_pct": tolerance_pct,
        "water": {
            "days_logged": sum(1 for d in days if d["water_ml"] > 0),
            "average_ml_per_logged_day": (round(sum(d["water_ml"] for d in days) / max(1, sum(1 for d in days if d["water_ml"] > 0)))
                                          if any(d["water_ml"] > 0 for d in days) else None),
        },
        "top_foods": [{"food_id": t.get("food_id"), "name": t["name"], "times": t["times"], "days": t["days"],
                       "total_kcal": round(float(t["total_kcal"] or 0), 1)} for t in top_foods],
    }
    return out


# ---------- Tóm tắt 7 ngày (service dùng lại, GĐ8 chatbot gọi để lấy ngữ cảnh cá nhân hóa) ----------

def weekly_summary(db, tz: str, today: date | None = None) -> dict:
    """7 ngày gần nhất, TÍNH CẢ hôm nay (hôm nay có thể chưa ăn xong: đánh dấu `today_partial`).
    db là USER client của người cần tóm tắt (RLS bảo đảm chỉ đọc số của người đó)."""
    today = today or today_local(tz)
    first = today - timedelta(days=6)
    tol = goal_tolerance_pct()
    days = [day_out(r, tol) for r in fetch_days(db, first, today, tz)]
    summary = summarize(days, fetch_top_foods(db, first, today, tz, 3), tol)
    summary.update({"from": first.isoformat(), "to": today.isoformat(), "today_partial": True,
                    "days": [{k: d[k] for k in ("date", "logged", "kcal", "status")} for d in days]})
    summary["text"] = weekly_text(summary)
    return summary


def weekly_text(s: dict) -> str:
    """Câu tóm tắt tiếng Việt, trung tính, chỉ dùng số đã lưu (để đưa vào ngữ cảnh chatbot)."""
    if not s["days_logged"]:
        return f"7 ngày qua ({s['from']} đến {s['to']}) người dùng chưa ghi bữa ăn nào."
    avg = s["average_per_logged_day"]
    parts = [f"7 ngày qua ({s['from']} đến {s['to']}): ghi bữa ăn {s['days_logged']}/7 ngày, "
             f"trung bình {avg['kcal']:.0f} kcal/ngày (P {avg['protein']:.0f} g, C {avg['carb']:.0f} g, F {avg['fat']:.0f} g)."]
    if s["days_with_goal"]:
        parts.append(f"Mục tiêu trung bình {s['average_goal_kcal']:.0f} kcal; trong ±{s['tolerance_pct']:.0f}%: "
                     f"{s['days_on_target']} ngày, vượt: {s['days_over']} ngày, thấp hơn: {s['days_under']} ngày.")
    if s["macro_energy_pct"]:
        m = s["macro_energy_pct"]
        parts.append(f"Tỷ lệ năng lượng: protein {m['protein']}%, carb {m['carb']}%, fat {m['fat']}%.")
    if s["top_foods"]:
        parts.append("Món ăn nhiều nhất: " + ", ".join(f"{t['name']} ({t['times']} lần)" for t in s["top_foods"]) + ".")
    parts.append("Hôm nay có thể chưa kết thúc.")
    return " ".join(parts)
