"""U07: lưu bữa ăn sau khi người dùng xác nhận / chỉnh kết quả AI (hoặc nhập tay).

Backend TỰ TÍNH LẠI dinh dưỡng từ food_id + số gam bằng số liệu trong bảng foods, không tin số calo
app gửi lên (app có thể bị sửa đổi, hoặc gửi số đã làm tròn sai). Món nhập tay (không có food_id)
dùng số liệu người dùng tự nhập và được ghi rõ là nhập tay.
Tổng của bữa do trigger CSDL tự cộng (recalc_meal_totals, GĐ2).
"""
from datetime import datetime, timezone
from typing import Annotated

from fastapi import APIRouter, Path, status
from postgrest.exceptions import APIError

from app.api.deps import CurrentUserDep
from app.core.errors import AppError
from app.core.supabase_client import get_admin_client, get_user_client
from app.core.text import normalize_text
from app.schemas.ai import MealCreate, MealOut
from app.services.food_matching import FOOD_COLUMNS, nutrition_for

router = APIRouter(prefix="/meals", tags=["Bữa ăn"])

MEAL_COLUMNS = ("id, meal_type, eaten_at, image_path, source, note, total_kcal, total_protein, total_carb, "
                "total_fat, meal_items(id, food_id, name_snapshot, ai_label, grams, kcal, protein, carb, fat, ai_confidence)")


def _db_error(exc: APIError) -> AppError:
    if exc.code == "42501":   # vi phạm RLS: ai_request_id / image_path không thuộc người dùng
        return AppError(403, "FORBIDDEN", "Dữ liệu gửi lên không thuộc tài khoản của bạn")
    if exc.code in ("23503", "23514"):
        return AppError(422, "VALIDATION_ERROR", "Dữ liệu bữa ăn không hợp lệ")
    return AppError(500, "DATABASE_ERROR", "Không lưu được bữa ăn, vui lòng thử lại")


def _load_meal(db, meal_id: int) -> dict:
    rows = db.table("meals").select(MEAL_COLUMNS).eq("id", meal_id).limit(1).execute().data
    if not rows:
        raise AppError(404, "MEAL_NOT_FOUND", "Không tìm thấy bữa ăn")
    meal = rows[0]
    meal["items"] = sorted(meal.pop("meal_items") or [], key=lambda i: i["id"])
    return meal


@router.post("", response_model=MealOut, status_code=status.HTTP_201_CREATED, summary="Lưu bữa ăn (U07)")
def create_meal(body: MealCreate, user: CurrentUserDep):
    db = get_user_client(user.access_token)

    if body.image_path and not body.image_path.startswith(f"{user.id}/"):
        raise AppError(403, "FORBIDDEN", "Ảnh không thuộc tài khoản của bạn")

    # 1. Lấy số liệu các món có food_id (RLS: chỉ món chung + món riêng của mình)
    ids = sorted({i.food_id for i in body.items if i.food_id})
    foods = {}
    if ids:
        rows = db.table("foods").select(FOOD_COLUMNS).in_("id", ids).eq("is_deleted", False).execute().data or []
        foods = {r["id"]: r for r in rows}

    # 2. Tính lại dinh dưỡng từng món
    item_rows = []
    for idx, it in enumerate(body.items, start=1):
        if it.food_id:
            food = foods.get(it.food_id)
            if food is None:
                raise AppError(422, "FOOD_NOT_FOUND", f"Món thứ {idx} không tồn tại")
            n = nutrition_for(food, it.grams)
            if n is None:   # món chưa có số liệu: bắt buộc người dùng nhập tay, không tự điền
                if it.manual_kcal is None:
                    raise AppError(422, "FOOD_NO_DATA",
                                   f"Món \"{food['name_vi']}\" chưa có số liệu dinh dưỡng, vui lòng nhập calo")
                n = _manual(it)
            name = food["name_vi"]
        else:
            n = _manual(it)
            name = it.name.strip()
        item_rows.append({"food_id": it.food_id, "name_snapshot": name, "ai_label": it.ai_label,
                          "grams": it.grams, "ai_confidence": it.ai_confidence, **n})

    # 3. Ghi bữa ăn rồi các món (RLS kiểm tra ai_request_id và image_path thuộc người dùng)
    is_ai = body.ai_request_id is not None or any(i.ai_label for i in body.items)
    try:
        meal = db.table("meals").insert({
            "user_id": user.id, "meal_type": body.meal_type,
            "eaten_at": (body.eaten_at or datetime.now(timezone.utc)).isoformat(),
            "image_path": body.image_path, "ai_request_id": body.ai_request_id,
            "source": "ai" if is_ai else "manual", "note": body.note,
        }).execute().data[0]
    except APIError as exc:
        raise _db_error(exc)
    try:
        db.table("meal_items").insert([{**r, "meal_id": meal["id"]} for r in item_rows]).execute()
    except APIError as exc:
        db.table("meals").delete().eq("id", meal["id"]).execute()    # không để lại bữa ăn rỗng
        raise _db_error(exc)

    # 4. Phản hồi nhận diện sai (U07 / BR16): người dùng đổi tên món so với AI và đã bật chia sẻ
    feedback = _record_feedback(db, user.id, meal["id"], body, item_rows)

    out = _load_meal(db, meal["id"])
    return MealOut(**out, feedback_created=feedback)


@router.get("/{meal_id}", response_model=MealOut, summary="Xem một bữa ăn")
def get_meal(user: CurrentUserDep, meal_id: Annotated[int, Path(ge=1)]):
    return MealOut(**_load_meal(get_user_client(user.access_token), meal_id))


def _manual(it) -> dict:
    """Món nhập tay: dùng số liệu người dùng cung cấp cho phần ăn này."""
    return {"kcal": round(it.manual_kcal or 0, 1), "protein": round(it.manual_protein or 0, 1),
            "carb": round(it.manual_carb or 0, 1), "fat": round(it.manual_fat or 0, 1)}


def _record_feedback(db, user_id: str, meal_id: int, body: MealCreate, item_rows: list[dict]) -> int:
    changed = [r for r in item_rows
               if r["ai_label"] and normalize_text(r["ai_label"]) != normalize_text(r["name_snapshot"])]
    if not changed:
        return 0
    prof = db.table("profiles").select("share_images_for_training").limit(1).execute().data
    if not prof or not prof[0].get("share_images_for_training"):
        return 0    # chưa bật chia sẻ -> không ghi (quyền riêng tư, mặc định tắt)
    rows = [{"user_id": user_id, "meal_id": meal_id, "ai_request_id": body.ai_request_id,
             "image_path": body.image_path, "ai_label": r["ai_label"], "correct_label": r["name_snapshot"],
             "can_use_for_training": True, "status": "pending"} for r in changed]
    try:
        get_admin_client().table("ai_feedback").insert(rows).execute()   # người dùng không có quyền ghi bảng này
        return len(rows)
    except APIError:
        return 0
