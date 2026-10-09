"""API món ăn (U08): tìm món không dấu, xem chi tiết.

Dùng USER client (token người gọi) -> RLS của bảng foods quyết định món nào được thấy:
món chung đã duyệt + món riêng của chính người gọi. Backend không tự lọc owner_id,
nên không thể "quên lọc" làm lộ món riêng của người khác.
"""
from typing import Annotated

from fastapi import APIRouter, Path, Query

from app.api.deps import CurrentUserDep
from app.core.errors import AppError
from app.core.supabase_client import get_user_client
from app.core.text import normalize_text
from app.schemas.foods import FoodDetail, FoodSearchItem, FoodSearchResponse
from app.services.custom_food_service import servings_for

router = APIRouter(prefix="/foods", tags=["Món ăn"])

DETAIL_COLUMNS = ("id, code, name_vi, name_en, category, food_kind, kcal_100g, protein_100g, "
                  "carb_100g, fat_100g, fiber_100g, sodium_mg_100g, default_serving_g, serving_label, "
                  "source, source_ref, needs_verification, owner_id, status, food_aliases(alias), "
                  "food_servings(label, grams, sort_order)")


@router.get("", response_model=FoodSearchResponse, summary="Tìm món ăn (không dấu, chịu sai chính tả nhẹ)")
def search_foods(
    user: CurrentUserDep,
    q: Annotated[str, Query(min_length=1, max_length=100, description="Từ khóa, ví dụ: pho bo, com tam")],
    page: Annotated[int, Query(ge=1, le=1000)] = 1,
    page_size: Annotated[int, Query(ge=1, le=50)] = 20,
):
    if not normalize_text(q):
        raise AppError(422, "VALIDATION_ERROR", "Từ khóa không được để trống")

    res = get_user_client(user.access_token).rpc("search_foods", {
        "q": q,
        "page_size": page_size,
        "page_offset": (page - 1) * page_size,
    }).execute()
    rows = res.data or []
    total = rows[0]["total_count"] if rows else 0
    return FoodSearchResponse(
        query=q,
        page=page,
        page_size=page_size,
        total=total,
        has_more=page * page_size < total,
        items=[FoodSearchItem(**r) for r in rows],
    )


@router.get("/{food_id}", response_model=FoodDetail, summary="Chi tiết một món")
def get_food(user: CurrentUserDep, food_id: Annotated[int, Path(ge=1)]):
    res = (get_user_client(user.access_token).table("foods")
           .select(DETAIL_COLUMNS)
           .eq("id", food_id).eq("is_deleted", False)
           .limit(1).execute())
    if not res.data:
        # Không có HOẶC là món riêng của người khác (RLS ẩn) -> cùng một lỗi, không tiết lộ gì
        raise AppError(404, "FOOD_NOT_FOUND", "Không tìm thấy món ăn")
    row = res.data[0]
    aliases = sorted({a["alias"] for a in row.pop("food_aliases", None) or []} - {row["name_vi"]})
    is_custom = row.pop("owner_id") is not None
    servings = servings_for(row)       # khẩu phần mẫu + khẩu phần thêm + 100 g (U08)
    row.pop("food_servings", None)
    return FoodDetail(**row, is_custom=is_custom, aliases=aliases, servings=servings)
