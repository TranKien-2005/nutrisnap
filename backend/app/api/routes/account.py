"""GĐ10: thông báo (U19), xuất dữ liệu và xóa tài khoản (U21, BR17)."""
import json
import logging
from datetime import datetime, timezone

from fastapi import APIRouter, Query
from fastapi.responses import Response
from pydantic import BaseModel, Field
from supabase_auth.errors import AuthApiError

from app.api.deps import CurrentUserDep
from app.core.errors import AppError
from app.core.supabase_client import get_admin_client, get_user_client, new_auth_client
from app.services import admin_service

logger = logging.getLogger(__name__)
router = APIRouter(tags=["Tài khoản"])

PAGE = 1000
IMAGE_BUCKETS = ("meal-images", "avatars", "community-images")
# Đọc bằng token người dùng nên RLS bảo đảm chỉ có dữ liệu của chính họ.
EXPORT_TABLES = {
    "profile": ("profiles", "*"), "goals": ("goals", "*"), "custom_foods": ("foods", "*"),
    "meals": ("meals", "*, meal_items(*)"), "water_logs": ("water_logs", "*"), "weight_logs": ("weight_logs", "*"),
    "chat_messages": ("chat_messages", "*"), "reviews": ("ai_reviews", "*"), "menu_plans": ("menu_plans", "*"),
    "ai_feedback": ("ai_feedback", "*"), "ai_consent": ("ai_consents", "*"), "support_tickets": ("support_tickets", "*"),
    "support_messages": ("support_messages", "*"),
    "notifications": ("user_notifications", "*"),
}


class DeleteAccountRequest(BaseModel):
    password: str = Field(min_length=1, max_length=128)


# ---------- U19 ----------
@router.get("/notifications", summary="Thông báo của tôi (U19)")
def notifications(user: CurrentUserDep, limit: int = Query(50, ge=1, le=100), offset: int = Query(0, ge=0, le=100000)):
    db = get_user_client(user.access_token)
    rows = (db.table("user_notifications").select("id, title, body, read_at, created_at")
            .order("created_at", desc=True).range(offset, offset + limit - 1).execute().data)
    unread = (db.table("user_notifications").select("id", count="exact").is_("read_at", "null").limit(1).execute().count or 0)
    return {"items": rows, "unread": unread}


@router.post("/notifications/{notification_id}/read", summary="Đánh dấu đã đọc")
def read_notification(notification_id: int, user: CurrentUserDep):
    rows = (get_user_client(user.access_token).table("user_notifications")
            .update({"read_at": datetime.now(timezone.utc).isoformat()}).eq("id", notification_id).execute().data)
    if not rows:
        raise AppError(404, "NOT_FOUND", "Không tìm thấy thông báo")
    return {"ok": True}


# ---------- U21 ----------
def _all_rows(db, table: str, columns: str, user_id: str) -> list[dict]:
    rows, start = [], 0
    while True:
        query = db.table(table).select(columns)
        if table == "foods":
            # RLS cho phép đọc cả danh mục món chung; file xuất chỉ gồm món của người dùng.
            query = query.eq("owner_id", user_id)
        page = query.order("user_id" if table == "ai_consents" else "id")\
            .range(start, start + PAGE - 1).execute().data
        rows += page
        if len(page) < PAGE:
            return rows
        start += PAGE


@router.get("/me/export", summary="Xuất dữ liệu cá nhân (U21)")
def export_me(user: CurrentUserDep):
    admin_service.check_rate("account-export:" + user.id, 5, 3600)
    db = get_user_client(user.access_token)
    data = {"exported_at": datetime.now(timezone.utc).isoformat(), "user_id": user.id, "email": user.email,
            "note": "Ảnh bữa ăn không nằm trong file này; image_path là vị trí lưu ảnh."}
    for name, (table, columns) in EXPORT_TABLES.items():
        data[name] = _all_rows(db, table, columns, user.id)
    return Response(json.dumps(data, ensure_ascii=False, indent=1, default=str), media_type="application/json; charset=utf-8",
                    headers={"Content-Disposition": 'attachment; filename="nutrisnap_du_lieu.json"'})


def _storage_paths(bucket, folder: str) -> list[str]:
    paths, start = [], 0
    while True:
        entries = bucket.list(folder, {"limit": PAGE, "offset": start}) or []
        for entry in entries:
            path = f"{folder}/{entry['name']}"
            # Thư mục ảo trong Storage không có id.
            paths += [path] if entry.get("id") else _storage_paths(bucket, path)
        if len(entries) < PAGE:
            return paths
        start += PAGE


def _remove_images(user_id: str) -> int:
    removed = 0
    for name in IMAGE_BUCKETS:
        bucket = get_admin_client().storage.from_(name)
        paths = _storage_paths(bucket, user_id)
        for start in range(0, len(paths), 100):
            bucket.remove(paths[start:start + 100])
        removed += len(paths)
    return removed


@router.delete("/me", summary="Xóa tài khoản và toàn bộ dữ liệu (U21, BR17)")
def delete_me(body: DeleteAccountRequest, user: CurrentUserDep):
    admin_service.check_rate("account-delete:" + user.id, 5, 300)
    if user.role != "user":
        # Chặn trước khi xóa ảnh: trigger bảo vệ admin chỉ chạy ở bước cuối, lúc đó ảnh đã mất.
        raise AppError(409, "ADMIN_ACCOUNT", "Tài khoản quản trị phải được hạ vai trò trước khi xóa")
    if not user.email:
        raise AppError(400, "NO_EMAIL", "Tài khoản không có email")
    try:
        new_auth_client().auth.sign_in_with_password({"email": user.email, "password": body.password})
    except AuthApiError as exc:
        if getattr(exc, "status", 400) == 429:
            raise AppError(429, "RATE_LIMITED", "Thao tác quá nhiều lần, vui lòng thử lại sau")
        raise AppError(400, "WRONG_PASSWORD", "Mật khẩu không đúng")
    db = get_admin_client()
    try:
        # Hai bảng này chỉ SET NULL khi xóa hồ sơ, sẽ còn lại nội dung và đường dẫn ảnh nếu không xóa trước.
        db.table("ai_feedback").delete().eq("user_id", user.id).execute()
        db.table("support_tickets").delete().eq("user_id", user.id).execute()
        # Xóa ảnh trước: lỗi ở đây giữ nguyên tài khoản để thử lại, không để sót ảnh của người đã xóa.
        removed = _remove_images(user.id)
    except Exception as exc:
        logger.warning("Không xóa được ảnh tài khoản: type=%s", type(exc).__name__)
        raise AppError(503, "DELETE_FAILED", "Chưa xóa được tài khoản, vui lòng thử lại") from exc
    try:
        db.auth.admin.delete_user(user.id)
    except AuthApiError as exc:
        logger.warning("Không xóa được người dùng Auth: status=%s", getattr(exc, "status", "-"))
        raise AppError(503, "DELETE_FAILED", "Chưa xóa được tài khoản, vui lòng thử lại") from exc
    logger.info("Đã xóa tài khoản, ảnh=%s", removed)
    return {"ok": True}
