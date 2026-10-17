"""Gợi ý thực đơn (U16): AI chọn món trong danh sách ứng viên, backend tính số liệu. Xem app/services/menu_service.py.

Thêm vào nhật ký: dùng endpoint riêng POST /menu/{id}/add-to-diary thay vì để app gọi POST /meals, vì:
- backend lấy món + số gam từ THỰC ĐƠN ĐÃ LƯU (app không gửi lại danh sách món, không sửa được số liệu);
- đánh dấu bữa đã thêm, chặn bấm 2 lần thêm trùng (409, muốn thêm lại thì force=true);
- vẫn dùng CHUNG đường ghi bữa ăn của POST /meals (meal_service.build_item_rows + insert_meal): số liệu tính lại
  từ bảng foods ở thời điểm thêm. Chỉ ghi khi người dùng bấm (không tự ghi nhật ký).
"""
from datetime import datetime, timezone
from typing import Annotated

from fastapi import APIRouter, Path, Query, Response, status

from app.api.deps import CurrentUserDep
from app.api.routes.assistant_deps import ConsentDep, EXEMPT_ROLES, LlmDep, RepoDep, SettingsDep
from app.core.errors import AppError
from app.schemas.ai import MealItemIn, MealOut
from app.schemas.assistant import AddToDiaryIn, MenuPlanOut, MenuSuggestIn, MenuSummary, SwapIn
from app.services import meal_service as ms
from app.services import menu_service, idempotency
from app.services.daytime import today_local

router = APIRouter(prefix="/menu", tags=["Thực đơn gợi ý"])
MenuIdPath = Annotated[int, Path(ge=1)]


def _load(repo, menu_id: int) -> dict:
    plan = repo.get_menu(menu_id)
    if plan is None:   # không có HOẶC của người khác (RLS ẩn)
        raise AppError(404, "MENU_NOT_FOUND", "Không tìm thấy thực đơn")
    return plan


@router.post("/suggest", response_model=MenuPlanOut, summary="Tạo thực đơn 1 hoặc 7 ngày (U16)")
def suggest(body: MenuSuggestIn, user: CurrentUserDep, repo: RepoDep, llm: LlmDep, settings: SettingsDep, consent: ConsentDep):
    def work():
        today = today_local(settings.app_timezone)
        start = body.start_date or today
        if not 0 <= (start - today).days <= 14:
            raise AppError(422, "VALIDATION_ERROR", "Ngày bắt đầu phải từ hôm nay đến 14 ngày tới")
        req = {**body.model_dump(mode="json", exclude={"client_message_id"}), "start_date": start.isoformat(),
               "avoid_food_ids": sorted(set(body.avoid_food_ids)), "exempt": user.role in EXEMPT_ROLES}
        return menu_service.generate(repo, llm, settings, req)
    return idempotency.execute(repo, "menu", body.client_message_id,
                               body.model_dump(mode="json", exclude={"client_message_id"}), work)



@router.get("", response_model=list[MenuSummary], summary="Các thực đơn đã tạo gần đây")
def list_menus(repo: RepoDep, limit: Annotated[int, Query(ge=1, le=50)] = 10):
    return [MenuSummary(id=r["id"], start_date=r["start_date"], days_count=r["days_count"], off_target=r["off_target"],
                        target_kcal=r["target"]["kcal"], created_at=r["created_at"]) for r in repo.list_menus(limit)]


@router.get("/{menu_id}", response_model=MenuPlanOut, summary="Mở lại thực đơn đã lưu (không gọi AI)")
def get_menu(repo: RepoDep, menu_id: MenuIdPath):
    plan = _load(repo, menu_id)
    reason = menu_service.stale_reason(plan, repo.profile(), repo.active_goal())
    return {**plan, "cached": True, "stale": reason is not None, "stale_reason": reason}


@router.delete("/{menu_id}", status_code=status.HTTP_204_NO_CONTENT, summary="Xóa thực đơn")
def delete_menu(repo: RepoDep, menu_id: MenuIdPath):
    if not repo.delete_menu(menu_id):
        raise AppError(404, "MENU_NOT_FOUND", "Không tìm thấy thực đơn")
    return Response(status_code=status.HTTP_204_NO_CONTENT)


@router.post("/{menu_id}/swap", response_model=MenuPlanOut, summary="Đổi một món bằng món tương đương (không gọi AI)")
def swap(body: SwapIn, repo: RepoDep, menu_id: MenuIdPath):
    plan = _load(repo, menu_id)
    return {**menu_service.swap(repo, plan, body.day_index, body.meal_type, body.food_id, set(body.exclude_food_ids)),
            "cached": False}


@router.post("/{menu_id}/add-to-diary", response_model=MealOut, status_code=status.HTTP_201_CREATED,
             summary="Thêm một bữa của thực đơn vào nhật ký (chỉ khi người dùng bấm)")
def add_to_diary(body: AddToDiaryIn, repo: RepoDep, settings: SettingsDep, menu_id: MenuIdPath):
    plan = _load(repo, menu_id)
    day = next((d for d in plan["days"] if d["day_index"] == body.day_index), None)
    meal = next((m for m in (day or {}).get("meals", []) if m["meal_type"] == body.meal_type), None)
    if not meal or not meal["items"]:
        raise AppError(404, "MEAL_NOT_IN_MENU", "Thực đơn không có bữa này")
    if not body.force and any(a["day_index"] == body.day_index and a["meal_type"] == body.meal_type
                              for a in plan.get("added") or []):
        raise AppError(409, "ALREADY_ADDED", "Bữa này đã được thêm vào nhật ký. Gửi force=true nếu muốn thêm lần nữa.")
    if day["date"] > today_local(settings.app_timezone).isoformat():
        raise AppError(422, "MENU_DAY_IN_FUTURE", "Chỉ thêm được vào nhật ký khi đã đến ngày của thực đơn")
    eaten_at = body.eaten_at or menu_service.default_eaten_at(day["date"], body.meal_type, settings.app_timezone)
    ms.check_eaten_at(eaten_at)
    items = [MealItemIn(food_id=i["food_id"], grams=i["grams"]) for i in meal["items"]]
    created = repo.add_meal(body.meal_type, eaten_at, items)
    added = [*(plan.get("added") or []), {"day_index": body.day_index, "meal_type": body.meal_type,
                                          "meal_id": created["id"], "at": datetime.now(timezone.utc).isoformat()}]
    repo.update_menu(menu_id, {"added": added})
    return MealOut(**repo.meal_out(created["id"]))
