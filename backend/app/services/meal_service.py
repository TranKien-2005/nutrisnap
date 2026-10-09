"""Nghiệp vụ bữa ăn dùng chung cho POST / PUT / copy /meals, nhật ký và thống kê ngày.

Nguồn sự thật của số liệu:
- Từng món (meal_items): BACKEND tính từ foods (số liệu / 100 g × gam) lúc ghi, hoặc số người dùng
  nhập tay (is_manual = true). Số này được LƯU LẠI (snapshot) cùng name_snapshot: admin sửa số liệu
  món gốc sau này KHÔNG làm đổi lịch sử đã ghi.
- Tổng của bữa (meals.total_*): trigger CSDL recalc_meal_totals cộng từ meal_items sau MỌI lần
  thêm / sửa / xóa món -> không thể lệch với các món.
- Tổng của ngày: cộng meals.total_* của đúng tập bữa mà GET /meals?date= trả về (cùng hàm
  meals_in_range) -> trang chủ và nhật ký luôn cùng một con số.
"""
import logging
from datetime import datetime, timedelta, timezone

from postgrest.exceptions import APIError

from app.core.errors import AppError
from app.core.supabase_client import get_admin_client
from app.services.food_matching import FOOD_COLUMNS, nutrition_for

logger = logging.getLogger(__name__)

BUCKET = "meal-images"
ITEM_COLUMNS = ("id, food_id, name_snapshot, ai_label, grams, kcal, protein, carb, fat, ai_confidence, is_manual, "
                "foods(kcal_100g, protein_100g, carb_100g, fat_100g)")
MEAL_COLUMNS = ("id, meal_type, eaten_at, image_path, source, note, total_kcal, total_protein, total_carb, "
                f"total_fat, meal_items({ITEM_COLUMNS})")
TOTAL_COLUMNS = "id, meal_type, total_kcal, total_protein, total_carb, total_fat"
NUTRIENTS = ("kcal", "protein", "carb", "fat")
FUTURE_TOLERANCE = timedelta(minutes=10)   # lệch đồng hồ điện thoại


def db_error(exc: APIError) -> AppError:
    if exc.code == "42501":   # vi phạm RLS
        return AppError(403, "FORBIDDEN", "Dữ liệu gửi lên không thuộc tài khoản của bạn")
    if exc.code == "P0002":
        return AppError(404, "MEAL_NOT_FOUND", "Không tìm thấy bữa ăn")
    if exc.code in ("23503", "23514", "22023", "22P02"):
        return AppError(422, "VALIDATION_ERROR", "Dữ liệu bữa ăn không hợp lệ")
    logger.warning("Lỗi CSDL bữa ăn: %s", exc.code)
    return AppError(500, "DATABASE_ERROR", "Không lưu được bữa ăn, vui lòng thử lại")


def check_eaten_at(eaten_at: datetime | None) -> None:
    if eaten_at is None:
        return
    ts = eaten_at if eaten_at.tzinfo else eaten_at.replace(tzinfo=timezone.utc)
    if ts > datetime.now(timezone.utc) + FUTURE_TOLERANCE:
        raise AppError(422, "EATEN_AT_IN_FUTURE", "Giờ ăn không được ở tương lai")


# ---------- Tính dinh dưỡng từng món ----------

def manual_nutrition(it) -> dict:
    """Món nhập tay: số liệu người dùng cung cấp cho CẢ phần ăn này."""
    return {"kcal": round(it.manual_kcal or 0, 1), "protein": round(it.manual_protein or 0, 1),
            "carb": round(it.manual_carb or 0, 1), "fat": round(it.manual_fat or 0, 1)}


def load_foods(db, ids) -> dict[int, dict]:
    """Món theo id bằng USER client: RLS chỉ cho món chung + món riêng của chính người dùng."""
    ids = sorted({i for i in ids if i})
    if not ids:
        return {}
    rows = db.table("foods").select(FOOD_COLUMNS).in_("id", ids).eq("is_deleted", False).execute().data or []
    return {r["id"]: r for r in rows}


def build_item_rows(db, items, old_by_id: dict[int, dict] | None = None) -> list[dict]:
    """Từ danh sách món app gửi lên -> các dòng meal_items với dinh dưỡng DO BACKEND TÍNH.

    old_by_id (khi sửa bữa): món gửi kèm `id` cũ, KHÔNG đổi food_id / số gam và không gửi số nhập tay
    -> giữ nguyên số đã ghi (không đổi ngầm lịch sử khi số liệu món gốc vừa được admin sửa).
    """
    old_by_id = old_by_id or {}
    foods = load_foods(db, [i.food_id for i in items])
    rows = []
    for idx, it in enumerate(items, start=1):
        old = None
        item_id = getattr(it, "id", None)
        if item_id is not None:
            old = old_by_id.get(item_id)
            if old is None:
                raise AppError(422, "ITEM_NOT_FOUND", f"Món thứ {idx} không thuộc bữa ăn này")
        has_manual = it.manual_kcal is not None
        if old and old["food_id"] == it.food_id and float(old["grams"]) == float(it.grams) and not has_manual:
            rows.append({k: old[k] for k in ("food_id", "name_snapshot", "ai_label", "grams",
                                             "ai_confidence", "is_manual", *NUTRIENTS)})
            continue

        if it.food_id:
            food = foods.get(it.food_id)
            if food is None:
                raise AppError(422, "FOOD_NOT_FOUND", f"Món thứ {idx} không tồn tại")
            n = nutrition_for(food, it.grams)
            is_manual = n is None
            if n is None:   # món chưa có số liệu: bắt buộc người dùng nhập, không tự điền
                if not has_manual:
                    raise AppError(422, "FOOD_NO_DATA",
                                   f"Món \"{food['name_vi']}\" chưa có số liệu dinh dưỡng, vui lòng nhập calo")
                n = manual_nutrition(it)
            name = food["name_vi"]
        else:
            n, is_manual, name = manual_nutrition(it), True, it.name.strip()
        rows.append({"food_id": it.food_id, "name_snapshot": name,
                     "ai_label": it.ai_label if it.ai_label is not None else (old or {}).get("ai_label"),
                     "ai_confidence": it.ai_confidence if it.ai_confidence is not None else (old or {}).get("ai_confidence"),
                     "grams": it.grams, "is_manual": is_manual, **n})
    return rows


def copy_item_rows(db, items: list[dict]) -> list[dict]:
    """Sao chép bữa: tính lại theo số liệu HIỆN TẠI của món gốc. Món đã bị xóa / không còn số liệu /
    nhập tay thì giữ số đã ghi và đánh dấu nhập tay (không bịa số mới)."""
    foods = load_foods(db, [i["food_id"] for i in items if not i.get("is_manual")])
    rows = []
    for it in items:
        food = foods.get(it["food_id"]) if not it.get("is_manual") else None
        n = nutrition_for(food, float(it["grams"])) if food else None
        if n is not None:
            rows.append({"food_id": food["id"], "name_snapshot": food["name_vi"], "grams": float(it["grams"]),
                         "is_manual": False, "ai_label": None, "ai_confidence": None, **n})
        else:
            rows.append({"food_id": it["food_id"] if food or it.get("is_manual") else None,
                         "name_snapshot": it["name_snapshot"], "grams": float(it["grams"]),
                         "is_manual": True, "ai_label": None, "ai_confidence": None,
                         **{k: float(it[k]) for k in NUTRIENTS}})
    return rows


def insert_meal(db, user_id: str, *, meal_type: str, eaten_at: datetime, item_rows: list[dict],
                source: str = "manual", image_path: str | None = None, ai_request_id: int | None = None,
                note: str | None = None) -> dict:
    """Ghi bữa ăn + các món (USER client, RLS kiểm tra quyền). Dùng chung cho POST /meals và
    "thêm vào nhật ký" từ thực đơn gợi ý. Lỗi khi ghi món thì xóa bữa vừa tạo (không để bữa rỗng)."""
    try:
        meal = db.table("meals").insert({
            "user_id": user_id, "meal_type": meal_type, "eaten_at": eaten_at.isoformat(),
            "image_path": image_path, "ai_request_id": ai_request_id, "source": source, "note": note,
        }).execute().data[0]
    except APIError as exc:
        raise db_error(exc)
    try:
        db.table("meal_items").insert([{**r, "meal_id": meal["id"]} for r in item_rows]).execute()
    except APIError as exc:
        db.table("meals").delete().eq("id", meal["id"]).execute()
        raise db_error(exc)
    return meal


def replace_items(db, meal_id: int, rows: list[dict]) -> None:
    """Thay toàn bộ món của bữa trong MỘT transaction (hàm SQL replace_meal_items, 07_gd6.sql)."""
    try:
        db.rpc("replace_meal_items", {"p_meal_id": meal_id, "p_items": rows}).execute()
    except APIError as exc:
        raise db_error(exc)


# ---------- Đọc bữa ăn ----------

def normalize_meal(meal: dict) -> dict:
    items = sorted(meal.pop("meal_items", None) or [], key=lambda i: i["id"])
    for it in items:
        # Số liệu / 100 g HIỆN TẠI của món gốc (null nếu món đã xóa / chưa có số liệu / nhập tay):
        # app dùng để xem trước khi người dùng đổi số gam ở màn sửa bữa. Số đã ghi vẫn là kcal / protein...
        food = it.pop("foods", None) or {}
        for k in ("kcal_100g", "protein_100g", "carb_100g", "fat_100g"):
            it[k] = food.get(k)
    meal["items"] = items
    return meal


def load_meal(db, meal_id: int) -> dict:
    rows = db.table("meals").select(MEAL_COLUMNS).eq("id", meal_id).limit(1).execute().data
    if not rows:   # không có HOẶC của người khác (RLS ẩn) -> cùng một lỗi
        raise AppError(404, "MEAL_NOT_FOUND", "Không tìm thấy bữa ăn")
    return normalize_meal(rows[0])


def meals_in_range(db, user_id: str, start: datetime, end: datetime, *, columns: str = MEAL_COLUMNS,
                   descending: bool = False, offset: int = 0, limit: int | None = None):
    """Các bữa có eaten_at trong [start, end). Hàm DUY NHẤT để lấy bữa theo ngày cho cả
    GET /meals và /stats/daily. Lọc thêm user_id (ngoài RLS) để dùng index meals_user_eaten."""
    q = (db.table("meals").select(columns, count="exact" if limit else None)
         .eq("user_id", user_id)
         .gte("eaten_at", start.isoformat()).lt("eaten_at", end.isoformat())
         .order("eaten_at", desc=descending).order("id", desc=descending))
    if limit:
        q = q.range(offset, offset + limit - 1)
    res = q.execute()
    return res.data or [], res.count


def sum_totals(meals: list[dict]) -> dict:
    """Cộng total_* của các bữa. Mỗi số có 1 chữ số thập phân -> làm tròn 1 chữ số là chính xác."""
    return {n: round(sum(float(m[f"total_{n}"] or 0) for m in meals), 1) for n in NUTRIENTS}


# ---------- Ảnh ----------

def attach_image_urls(meals: list[dict], ttl_s: int) -> list[dict]:
    """Signed URL có thời hạn cho ảnh private; ký nhiều ảnh trong 1 lần gọi Storage."""
    paths = [m["image_path"] for m in meals if m.get("image_path")]
    urls: dict[str, str] = {}
    if paths:
        try:
            res = get_admin_client().storage.from_(BUCKET).create_signed_urls(paths, ttl_s)
            for r in res or []:
                url = r.get("signedURL") or r.get("signedUrl")
                if r.get("path") and url:
                    urls[r["path"]] = url
        except Exception:
            logger.warning("Không tạo được signed URL cho ảnh bữa ăn")
    for m in meals:
        m["image_url"] = urls.get(m.get("image_path") or "")
    return meals


def delete_image(path: str | None, user_id: str) -> bool:
    """Xóa ảnh của bữa đã xóa. Chỉ xóa trong thư mục của chính người dùng."""
    if not path or not path.startswith(f"{user_id}/"):
        return False
    try:
        get_admin_client().storage.from_(BUCKET).remove([path])
        return True
    except Exception:
        logger.warning("Không xóa được ảnh của bữa ăn đã xóa")
        return False
