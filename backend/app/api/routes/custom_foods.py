"""Món tự tạo, đề xuất món mới (U09).

Mọi truy vấn dùng USER client -> RLS foods: chỉ người tạo thấy / sửa / xóa món riêng của mình,
người khác không tìm thấy (search_foods là SECURITY INVOKER). Người dùng không có quyền ghi cột
status (02_rls.sql cấp quyền theo cột), nên không tự "duyệt" được đề xuất của mình.

Router này phải được include TRƯỚC foods.router: đường dẫn /foods/mine phải khớp trước /foods/{food_id}.
"""
from typing import Annotated

from fastapi import APIRouter, Depends, Path, Query, Response, status
from postgrest.exceptions import APIError

from app.api.deps import CurrentUserDep
from app.core.config import Settings, get_settings
from app.core.errors import AppError
from app.core.supabase_client import get_admin_client, get_user_client
from app.schemas.foods import CustomFoodIn, CustomFoodResult, MyFood, SuggestIn
from app.services import custom_food_service as cf

router = APIRouter(prefix="/foods", tags=["Món tự tạo"])
SettingsDep = Annotated[Settings, Depends(get_settings)]
FoodIdPath = Annotated[int, Path(ge=1)]


@router.get("/mine", response_model=list[MyFood], summary="Món riêng và đề xuất của tôi (kèm trạng thái)")
def my_foods(
    user: CurrentUserDep,
    kind: Annotated[str, Query(pattern="^(all|custom|suggestion)$")] = "all",
):
    q = (get_user_client(user.access_token).table("foods").select(cf.MINE_COLUMNS)
         .eq("owner_id", user.id).eq("is_deleted", False))
    if kind == "custom":
        q = q.is_("suggested_at", "null")
    elif kind == "suggestion":
        q = q.not_.is_("suggested_at", "null")
    rows = q.order("created_at", desc=True).limit(500).execute().data or []
    return [cf.my_food_out(r) for r in rows]


@router.post("/custom", response_model=CustomFoodResult, status_code=status.HTTP_201_CREATED,
             summary="Tạo món riêng (chỉ mình thấy)")
def create_custom(body: CustomFoodIn, user: CurrentUserDep, settings: SettingsDep):
    return _create(user, settings, body, suggest=False, source_ref=None)


@router.post("/suggest", response_model=CustomFoodResult, status_code=status.HTTP_201_CREATED,
             summary="Đề xuất đưa món vào CSDL chung (chờ admin duyệt)")
def suggest_food(body: SuggestIn, user: CurrentUserDep, settings: SettingsDep):
    if body.food is not None:
        return _create(user, settings, body.food, suggest=True, source_ref=body.source_ref)

    # Đề xuất một món riêng đã có: chuyển sang chờ duyệt. Người dùng không có quyền ghi cột status
    # nên backend đổi bằng khóa secret, SAU KHI đã xác nhận món thuộc người gọi (đọc bằng user client).
    db = get_user_client(user.access_token)
    row = _load_mine(db, user.id, body.from_food_id)
    if row["status"] == "pending":
        raise AppError(409, "ALREADY_SUGGESTED", "Món này đang chờ duyệt")
    cf.check_limits(db, user.id, settings.app_timezone, total_limit=10**9, daily_limit=10**9,
                    suggest_daily_limit=settings.suggest_daily_limit)
    exact, similar = cf.find_similar(db, row["name_vi"])
    public_dup = [r for r in exact if not r["is_custom"]]
    if public_dup:
        raise AppError(409, "DUPLICATE_FOOD", "Món này đã có trong cơ sở dữ liệu chung",
                       details={"existing": cf.to_similar(public_dup)})
    (get_admin_client().table("foods")
     .update({"status": "pending", "suggested_at": cf.now_iso(), "reject_reason": None,
              "source_ref": body.source_ref or row.get("source_ref")})
     .eq("id", row["id"]).eq("owner_id", user.id).execute())
    return {"food": cf.my_food_out(_load_mine(db, user.id, row["id"])), "warnings": [],
            "similar": cf.to_similar([r for r in similar if r["id"] != row["id"]])}


@router.put("/custom/{food_id}", response_model=CustomFoodResult, summary="Sửa món riêng / đề xuất của mình")
def update_custom(body: CustomFoodIn, user: CurrentUserDep, food_id: FoodIdPath):
    db = get_user_client(user.access_token)
    old = _load_mine(db, user.id, food_id)
    per100, warnings = cf.convert_to_100g(body)
    exact, similar = cf.find_similar(db, body.name_vi)
    exact = [r for r in exact if r["id"] != food_id]
    if exact and not body.allow_duplicate:
        raise AppError(409, "DUPLICATE_FOOD", "Đã có món trùng tên, bạn có thể dùng món sẵn có",
                       details={"existing": cf.to_similar(exact)})
    try:
        db.table("foods").update({
            "name_vi": body.name_vi.strip(), "name_en": body.name_en, "category": body.category,
            "default_serving_g": body.serving_g, "serving_label": body.serving_label, **per100,
        }).eq("id", food_id).eq("owner_id", user.id).execute()
        db.table("food_servings").delete().eq("food_id", food_id).execute()
        _insert_servings(db, food_id, body)
    except APIError as exc:
        raise _food_error(exc)
    # Lịch sử bữa ăn KHÔNG đổi: meal_items giữ name_snapshot + số liệu lúc ghi
    return {"food": cf.my_food_out(_load_mine(db, user.id, old["id"])), "warnings": warnings,
            "similar": cf.to_similar([r for r in similar if r["id"] != food_id])}


@router.delete("/custom/{food_id}", status_code=status.HTTP_204_NO_CONTENT,
               summary="Xóa món riêng / rút đề xuất (xóa mềm, lịch sử bữa ăn giữ nguyên)")
def delete_custom(user: CurrentUserDep, food_id: FoodIdPath):
    db = get_user_client(user.access_token)
    _load_mine(db, user.id, food_id)
    # Xóa MỀM: meal_items cũ vẫn trỏ được tới món (food_id), món không còn hiện khi tìm
    db.table("foods").update({"is_deleted": True}).eq("id", food_id).eq("owner_id", user.id).execute()
    return Response(status_code=status.HTTP_204_NO_CONTENT)


# ---------- Nội bộ ----------

def _create(user, settings: Settings, body: CustomFoodIn, *, suggest: bool, source_ref: str | None) -> dict:
    db = get_user_client(user.access_token)
    per100, warnings = cf.convert_to_100g(body)

    exact, similar = cf.find_similar(db, body.name_vi)
    public_dup = [r for r in exact if not r["is_custom"]]
    if suggest and public_dup:   # đề xuất món đã có trong CSDL chung là vô ích
        raise AppError(409, "DUPLICATE_FOOD", "Món này đã có trong cơ sở dữ liệu chung",
                       details={"existing": cf.to_similar(public_dup)})
    if exact and not body.allow_duplicate:
        raise AppError(409, "DUPLICATE_FOOD", "Đã có món trùng tên, bạn có thể dùng món sẵn có "
                                              "(gửi lại với allow_duplicate = true nếu vẫn muốn tạo)",
                       details={"existing": cf.to_similar(exact)})

    cf.check_limits(db, user.id, settings.app_timezone, total_limit=settings.custom_food_total_limit,
                    daily_limit=settings.custom_food_daily_limit,
                    suggest_daily_limit=settings.suggest_daily_limit if suggest else None)
    row = {"name_vi": body.name_vi.strip(), "name_en": body.name_en, "category": body.category,
           "default_serving_g": body.serving_g, "serving_label": body.serving_label, **per100,
           "source": "custom", "owner_id": user.id, "created_by": user.id,
           "status": "pending" if suggest else "approved"}
    if suggest:
        row |= {"suggested_at": cf.now_iso(), "source_ref": source_ref}
    try:
        food = db.table("foods").insert(row).execute().data[0]
        _insert_servings(db, food["id"], body)
    except APIError as exc:
        raise _food_error(exc)
    return {"food": cf.my_food_out(_load_mine(db, user.id, food["id"])), "warnings": warnings,
            "similar": cf.to_similar(similar)}


def _insert_servings(db, food_id: int, body: CustomFoodIn) -> None:
    rows, seen = [], {cf.normalize_text(body.serving_label), "100 g"}
    for i, s in enumerate(body.extra_servings):
        key = cf.normalize_text(s.label)
        if key not in seen:
            seen.add(key)
            rows.append({"food_id": food_id, "label": s.label.strip(), "grams": s.grams, "sort_order": i})
    if rows:
        db.table("food_servings").insert(rows).execute()


def _load_mine(db, user_id: str, food_id: int) -> dict:
    rows = (db.table("foods").select(cf.MINE_COLUMNS).eq("id", food_id).eq("owner_id", user_id)
            .eq("is_deleted", False).limit(1).execute().data)
    if not rows:   # món chung, món của người khác, món đã xóa -> cùng một lỗi
        raise AppError(404, "FOOD_NOT_FOUND", "Không tìm thấy món của bạn")
    return rows[0]


def _food_error(exc: APIError) -> AppError:
    if exc.code == "42501":
        return AppError(403, "FORBIDDEN", "Bạn không có quyền với món này")
    if exc.code in ("23514", "23505", "22003"):
        return AppError(422, "VALIDATION_ERROR", "Số liệu món ăn không hợp lệ")
    return AppError(500, "DATABASE_ERROR", "Không lưu được món ăn, vui lòng thử lại")
