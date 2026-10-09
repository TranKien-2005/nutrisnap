"""Món tự tạo và đề xuất món (U09), khẩu phần (U08).

Món riêng và đề xuất đều là dòng trong `foods` với owner_id = người tạo (RLS: chỉ người tạo thấy):
- Món riêng:  status = 'approved', suggested_at = null -> dùng được ngay, chỉ mình thấy
- Đề xuất:    status = 'pending',  suggested_at = lúc gửi -> admin duyệt / từ chối kèm lý do ở GĐ9
"""
from datetime import datetime, timezone

from app.core.errors import AppError
from app.core.text import normalize_text
from app.services.daytime import day_bounds_utc, today_local

FOOD_LIMITS_100G = {"kcal": 900, "protein": 100, "carb": 100, "fat": 100, "fiber": 100}
MACRO_TOLERANCE_PCT = 0.25     # calo lệch > 25% so với 4P + 4C + 9F -> cảnh báo
MACRO_TOLERANCE_KCAL = 20      # ...và lệch > 20 kcal / khẩu phần (tránh báo động với món rất ít calo)
MINE_COLUMNS = ("id, name_vi, name_en, category, kcal_100g, protein_100g, carb_100g, fat_100g, fiber_100g, "
                "default_serving_g, serving_label, status, reject_reason, source_ref, suggested_at, reviewed_at, "
                "created_at, food_servings(label, grams, sort_order)")


# ---------- Kiểm tra số liệu (thuần, unit test được) ----------

def convert_to_100g(data) -> tuple[dict, list[str]]:
    """Số liệu theo khẩu phần -> / 100 g. Trả (dòng foods, cảnh báo). Lỗi chặn -> AppError 422."""
    factor = 100.0 / data.serving_g
    per100 = {
        "kcal_100g": round(data.kcal * factor, 1),
        "protein_100g": _scaled(data.protein, factor),
        "carb_100g": _scaled(data.carb, factor),
        "fat_100g": _scaled(data.fat, factor),
        "fiber_100g": _scaled(data.fiber, factor),
    }
    for key, limit in FOOD_LIMITS_100G.items():
        v = per100[f"{key}_100g"]
        if v is not None and v > limit:
            raise AppError(422, "NUTRITION_OUT_OF_RANGE",
                           f"Số liệu không hợp lý: {key} quy ra {v} / 100 g (tối đa {limit}). "
                           "Kiểm tra lại khối lượng khẩu phần hoặc số calo")
    macro_g = sum(per100[k] or 0 for k in ("protein_100g", "carb_100g", "fat_100g"))
    if macro_g > 100.5:   # 100 g thức ăn không thể chứa hơn 100 g đạm + bột + béo
        raise AppError(422, "NUTRITION_OUT_OF_RANGE",
                       f"Tổng protein + carb + fat là {round(macro_g, 1)} g trên 100 g, vượt khối lượng món")

    warnings = []
    if None not in (data.protein, data.carb, data.fat):
        expected = 4 * data.protein + 4 * data.carb + 9 * data.fat
        diff = abs(data.kcal - expected)
        if diff > MACRO_TOLERANCE_KCAL and diff > MACRO_TOLERANCE_PCT * max(data.kcal, expected):
            warnings.append(f"Calo ({round(data.kcal)} kcal) lệch nhiều so với tính từ macro "
                            f"4×P + 4×C + 9×F ≈ {round(expected)} kcal. Hãy kiểm tra lại số liệu")
    else:
        warnings.append("Chưa nhập đủ protein, carb, fat: thống kê macro sẽ thiếu món này")
    return per100, warnings


def _scaled(v, factor):
    return round(v * factor, 1) if v is not None else None


def servings_for(food: dict) -> list[dict]:
    """Danh sách khẩu phần để chọn: khẩu phần mẫu của món, các khẩu phần thêm (food_servings), luôn có 100 g.
    Không tự bịa khối lượng "1 chén / 1 tô" cho món chưa có: chỉ dùng số đã lưu."""
    out, seen = [], set()

    def add(label, grams, is_default=False):
        key = normalize_text(label)
        if key and key not in seen and grams:
            seen.add(key)
            out.append({"label": label, "grams": float(grams), "is_default": is_default})

    if food.get("default_serving_g"):
        add(food.get("serving_label") or "1 phần", food["default_serving_g"], True)
    for s in sorted(food.get("food_servings") or [], key=lambda s: (s.get("sort_order") or 0, s["grams"])):
        add(s["label"], s["grams"])
    add("100 g", 100)
    return out


# ---------- Trùng tên, giới hạn ----------

def find_similar(user_db, name: str) -> tuple[list[dict], list[dict]]:
    """(trùng tên, gần giống) trong các món người dùng NHÌN THẤY (search_foods chịu RLS)."""
    rows = user_db.rpc("search_foods", {"q": name, "page_size": 5}).execute().data or []
    exact = [r for r in rows if r["match_rank"] == 1]
    similar = [r for r in rows if r["match_rank"] in (2, 3) or (r.get("score") or 0) >= 0.6]
    similar = [r for r in similar if r not in exact]
    return exact, similar


def to_similar(rows: list[dict]) -> list[dict]:
    return [{"id": r["id"], "name_vi": r["name_vi"], "is_custom": r["is_custom"],
             "kcal_100g": r.get("kcal_100g"), "match_rank": r["match_rank"]} for r in rows]


def check_limits(user_db, user_id: str, tz: str, *, total_limit: int, daily_limit: int,
                 suggest_daily_limit: int | None = None) -> None:
    start, _ = day_bounds_utc(today_local(tz), tz)
    total = (user_db.table("foods").select("id", count="exact").eq("owner_id", user_id)
             .eq("is_deleted", False).limit(1).execute().count or 0)
    if total >= total_limit:
        raise AppError(429, "CUSTOM_FOOD_LIMIT", f"Bạn đã có {total} món riêng (tối đa {total_limit}). "
                                                 "Hãy xóa bớt món không dùng")
    today = (user_db.table("foods").select("id", count="exact").eq("owner_id", user_id)
             .gte("created_at", start.isoformat()).limit(1).execute().count or 0)
    if today >= daily_limit:
        raise AppError(429, "CUSTOM_FOOD_DAILY_LIMIT", f"Mỗi ngày tạo tối đa {daily_limit} món. Hãy thử lại vào ngày mai")
    if suggest_daily_limit is not None:
        suggested = (user_db.table("foods").select("id", count="exact").eq("owner_id", user_id)
                     .gte("suggested_at", start.isoformat()).limit(1).execute().count or 0)
        if suggested >= suggest_daily_limit:
            raise AppError(429, "SUGGEST_DAILY_LIMIT",
                           f"Mỗi ngày gửi tối đa {suggest_daily_limit} đề xuất. Hãy thử lại vào ngày mai")


def my_food_out(row: dict) -> dict:
    row = dict(row)
    servings = servings_for(row)
    row.pop("food_servings", None)
    row["kind"] = "suggestion" if row.get("suggested_at") else "custom"
    return {**row, "servings": servings}


def now_iso() -> str:
    return datetime.now(timezone.utc).isoformat()
