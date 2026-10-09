"""Bữa ăn: lưu (U07), nhật ký theo ngày, sửa, xóa, sao chép (U10).

- Backend TỰ TÍNH LẠI dinh dưỡng từ food_id + số gam bằng số liệu trong bảng foods, không tin số calo
  app gửi lên. Món nhập tay dùng số người dùng cung cấp và được đánh dấu is_manual = true.
- Tổng của bữa do trigger CSDL tự cộng (recalc_meal_totals); tổng của ngày cộng từ đúng tập bữa
  của GET /meals?date= (xem app/services/meal_service.py).
- Mọi truy vấn dùng USER client: RLS bảo đảm chỉ đọc / sửa / xóa được bữa của chính mình.
"""
from datetime import date, datetime, timezone
from typing import Annotated

from fastapi import APIRouter, Depends, Path, Query, Response, status
from postgrest.exceptions import APIError

from app.api.deps import CurrentUserDep
from app.core.config import Settings, get_settings
from app.core.errors import AppError
from app.core.supabase_client import get_admin_client, get_user_client
from app.core.text import normalize_text
from app.schemas.ai import MealCreate, MealOut
from app.schemas.meals import MealCopy, MealListResponse, MealUpdate
from app.services import meal_service as ms
from app.services.daytime import day_bounds_utc, range_bounds_utc

router = APIRouter(prefix="/meals", tags=["Bữa ăn"])
SettingsDep = Annotated[Settings, Depends(get_settings)]
MealIdPath = Annotated[int, Path(ge=1)]


@router.post("", response_model=MealOut, status_code=status.HTTP_201_CREATED, summary="Lưu bữa ăn (U07)")
def create_meal(body: MealCreate, user: CurrentUserDep, settings: SettingsDep):
    db = get_user_client(user.access_token)
    if body.image_path and not body.image_path.startswith(f"{user.id}/"):
        raise AppError(403, "FORBIDDEN", "Ảnh không thuộc tài khoản của bạn")
    ms.check_eaten_at(body.eaten_at)

    item_rows = ms.build_item_rows(db, body.items)

    # Ghi bữa ăn rồi các món (RLS kiểm tra ai_request_id và image_path thuộc người dùng)
    is_ai = body.ai_request_id is not None or any(i.ai_label for i in body.items)
    try:
        meal = db.table("meals").insert({
            "user_id": user.id, "meal_type": body.meal_type,
            "eaten_at": (body.eaten_at or datetime.now(timezone.utc)).isoformat(),
            "image_path": body.image_path, "ai_request_id": body.ai_request_id,
            "source": "ai" if is_ai else "manual", "note": body.note,
        }).execute().data[0]
    except APIError as exc:
        raise ms.db_error(exc)
    try:
        db.table("meal_items").insert([{**r, "meal_id": meal["id"]} for r in item_rows]).execute()
    except APIError as exc:
        db.table("meals").delete().eq("id", meal["id"]).execute()    # không để lại bữa ăn rỗng
        raise ms.db_error(exc)

    # Phản hồi nhận diện sai (U07 / BR16): người dùng đổi tên món so với AI và đã bật chia sẻ
    feedback = _record_feedback(db, user.id, meal["id"], body, item_rows)
    out = ms.attach_image_urls([ms.load_meal(db, meal["id"])], settings.signed_url_ttl_s)[0]
    return MealOut(**out, feedback_created=feedback)


@router.get("", response_model=MealListResponse, summary="Nhật ký: bữa ăn theo ngày hoặc khoảng ngày (U10)")
def list_meals(
    user: CurrentUserDep,
    settings: SettingsDep,
    day: Annotated[date | None, Query(alias="date", description="Một ngày (giờ Việt Nam), trả mọi bữa, cũ -> mới")] = None,
    from_date: Annotated[date | None, Query(alias="from", description="Từ ngày (tính cả ngày này)")] = None,
    to_date: Annotated[date | None, Query(alias="to", description="Đến ngày (tính cả ngày này)")] = None,
    page: Annotated[int, Query(ge=1, le=1000)] = 1,
    page_size: Annotated[int, Query(ge=1, le=50)] = 20,
):
    db = get_user_client(user.access_token)
    tz = settings.app_timezone

    if day is not None:
        if from_date or to_date:
            raise AppError(422, "VALIDATION_ERROR", "Dùng date HOẶC from/to, không dùng cả hai")
        start, end = day_bounds_utc(day, tz)
        meals, _ = ms.meals_in_range(db, user.id, start, end)
        meals = [ms.normalize_meal(m) for m in meals]
        ms.attach_image_urls(meals, settings.signed_url_ttl_s)
        return MealListResponse(date=day, timezone=tz, page=1, page_size=len(meals), total=len(meals),
                                has_more=False, meals=meals, totals=ms.sum_totals(meals))

    if not from_date or not to_date:
        raise AppError(422, "VALIDATION_ERROR", "Cần ?date=YYYY-MM-DD hoặc cả ?from=&to=")
    if from_date > to_date:
        raise AppError(422, "VALIDATION_ERROR", "from phải trước hoặc bằng to")
    if (to_date - from_date).days + 1 > settings.meals_range_max_days:
        raise AppError(422, "RANGE_TOO_LONG", f"Khoảng ngày tối đa {settings.meals_range_max_days} ngày")
    start, end = range_bounds_utc(from_date, to_date, tz)
    meals, total = ms.meals_in_range(db, user.id, start, end, descending=True,
                                     offset=(page - 1) * page_size, limit=page_size)
    meals = [ms.normalize_meal(m) for m in meals]
    ms.attach_image_urls(meals, settings.signed_url_ttl_s)
    total = total or 0
    return MealListResponse(from_date=from_date, to_date=to_date, timezone=tz, page=page, page_size=page_size,
                            total=total, has_more=page * page_size < total, meals=meals)


@router.get("/{meal_id}", response_model=MealOut, summary="Xem một bữa ăn")
def get_meal(user: CurrentUserDep, settings: SettingsDep, meal_id: MealIdPath):
    meal = ms.load_meal(get_user_client(user.access_token), meal_id)
    return MealOut(**ms.attach_image_urls([meal], settings.signed_url_ttl_s)[0])


@router.put("/{meal_id}", response_model=MealOut, summary="Sửa bữa ăn: món, số gam, loại bữa, giờ ăn (U10)")
def update_meal(body: MealUpdate, user: CurrentUserDep, settings: SettingsDep, meal_id: MealIdPath):
    db = get_user_client(user.access_token)
    meal = ms.load_meal(db, meal_id)          # 404 nếu không có / của người khác
    ms.check_eaten_at(body.eaten_at)

    # 1. Món: thay cả danh sách trong MỘT transaction, dinh dưỡng tính lại ở backend
    if body.items is not None:
        old_by_id = {i["id"]: i for i in meal["items"]}
        rows = ms.build_item_rows(db, body.items, old_by_id)
        ms.replace_items(db, meal_id, rows)

    # 2. Thông tin bữa: chỉ đổi trường được gửi lên (note gửi null = xóa ghi chú)
    fields = {}
    sent = body.model_fields_set
    if "meal_type" in sent and body.meal_type:
        fields["meal_type"] = body.meal_type
    if "eaten_at" in sent and body.eaten_at:
        fields["eaten_at"] = body.eaten_at.isoformat()
    if "note" in sent:
        fields["note"] = body.note
    if fields:
        try:
            db.table("meals").update(fields).eq("id", meal_id).execute()
        except APIError as exc:
            raise ms.db_error(exc)

    out = ms.load_meal(db, meal_id)
    return MealOut(**ms.attach_image_urls([out], settings.signed_url_ttl_s)[0])


@router.delete("/{meal_id}", status_code=status.HTTP_204_NO_CONTENT, summary="Xóa bữa ăn và ảnh (U10)")
def delete_meal(user: CurrentUserDep, meal_id: MealIdPath):
    db = get_user_client(user.access_token)
    try:
        # Xóa bữa trước (món tự xóa theo ON DELETE CASCADE), rồi mới xóa ảnh: nếu xóa ảnh trước mà
        # xóa bữa lỗi thì bữa còn lại sẽ trỏ tới ảnh không tồn tại
        deleted = db.table("meals").delete().eq("id", meal_id).execute().data
    except APIError as exc:
        raise ms.db_error(exc)
    if not deleted:   # không có HOẶC của người khác (RLS: xóa 0 dòng)
        raise AppError(404, "MEAL_NOT_FOUND", "Không tìm thấy bữa ăn")
    ms.delete_image(deleted[0].get("image_path"), user.id)
    return Response(status_code=status.HTTP_204_NO_CONTENT)


@router.post("/{meal_id}/copy", response_model=MealOut, status_code=status.HTTP_201_CREATED,
             summary="Sao chép bữa ăn sang ngày / giờ khác (U10)")
def copy_meal(body: MealCopy, user: CurrentUserDep, settings: SettingsDep, meal_id: MealIdPath):
    db = get_user_client(user.access_token)
    src = ms.load_meal(db, meal_id)           # 404 nếu là bữa của người khác
    ms.check_eaten_at(body.eaten_at)
    rows = ms.copy_item_rows(db, src["items"])

    # Bữa mới không mang ảnh (tránh 2 bữa dùng chung 1 file: xóa bữa này làm hỏng ảnh bữa kia)
    # và không mang ai_request_id / ai_label (không tính là một lượt nhận diện, không sinh phản hồi AI)
    try:
        new = db.table("meals").insert({
            "user_id": user.id, "meal_type": body.meal_type or src["meal_type"],
            "eaten_at": body.eaten_at.isoformat(), "source": "manual", "note": src.get("note"),
        }).execute().data[0]
    except APIError as exc:
        raise ms.db_error(exc)
    try:
        ms.replace_items(db, new["id"], rows)
    except AppError:
        db.table("meals").delete().eq("id", new["id"]).execute()
        raise
    return MealOut(**ms.load_meal(db, new["id"]))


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
