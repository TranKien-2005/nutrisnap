"""GĐ9A Đợt 1: route có dependency và SQL kiểm tra lại quyền."""
import hashlib
import json
import uuid
from datetime import date, datetime, time, timedelta
from typing import Annotated, Literal
from zoneinfo import ZoneInfo

from fastapi import APIRouter, Depends, File, Query, Request, UploadFile
from fastapi.responses import Response
from supabase_auth.errors import AuthError

from app.api.admin_deps import admin_access, admin_request_rate, require_permission
from app.api.deps import CurrentUser
from app.api.routes.auth import login as user_login
from app.core.errors import AppError
from app.core.supabase_client import get_admin_client, new_auth_client
from app.schemas.admin import AliasWrite, FoodWrite, ImportCommit, LockWrite, Reason, RoleWrite
from app.schemas.auth import LoginRequest
from app.services import admin_import, admin_service as service, settings_service
from app.services.image_service import normalize_image

router = APIRouter(prefix="/admin", tags=["Admin"],
                   dependencies=[Depends(admin_request_rate), Depends(admin_access)])
# Đăng nhập không cần Bearer, giới hạn IP + email qua SQL dùng chung worker.
login_router = APIRouter(prefix="/admin", tags=["Admin"])


@login_router.post("/login")
def admin_login(body: LoginRequest, request: Request):
    ip = request.client.host if request.client else "unknown"
    service.check_rate("admin-login-ip:" + ip, 10, 300)
    service.check_rate("admin-login-email:" + body.email.lower(), 5, 300)
    try:
        result = user_login(body, request)
    except AppError as exc:
        service.audit_event(None, "admin.login.failed")
        exc.audit_recorded = True  # Không để exception handler ghi thêm một dòng denial trùng.
        raise
    try:
        service.rpc(result.user.id, "me")
    except AppError:
        get_admin_client().auth.admin.sign_out(result.access_token, "local")
        raise
    service.audit_event(result.user.id, "admin.login.success")
    return result


@router.get("/me")
def admin_me(user: Annotated[CurrentUser, Depends(require_permission("admin.me"))]):
    result = service.rpc(user.id, "me")
    return {**result, "permissions": list(service.PERMISSIONS[result["role"]])}


@router.get("/ping")
def ping(user: Annotated[CurrentUser, Depends(require_permission("admin.me"))]):
    return {"ok": True, "admin_id": user.id, "role": user.role}


@router.get("/super-ping")
def super_ping(user: Annotated[CurrentUser, Depends(require_permission("users.role"))]):
    return {"ok": True, "admin_id": user.id, "role": user.role}


@router.get("/foods")
def foods_list(user: Annotated[CurrentUser, Depends(require_permission("foods.read"))],
               q: str = Query("", max_length=120), category: str | None = Query(None, max_length=120),
               source: Literal["VN_FCT", "USDA", "custom", "recipe"] | None = None,
               status: Literal["pending", "approved", "rejected"] | None = None,
               is_deleted: bool = False, sort: Literal["name_asc", "name_desc", "updated_desc"] = "name_asc",
               page_size: int = Query(20, ge=1, le=100), offset: int = Query(0, ge=0, le=1_000_000)):
    return service.rpc(user.id, "foods.list", dict(q=q, category=category, source=source, status=status,
                       is_deleted=is_deleted, sort=sort, page_size=page_size, offset=offset))


@router.get("/foods/export")
def export(user: Annotated[CurrentUser, Depends(require_permission("foods.export"))],
           q: str = Query("", max_length=120), category: str | None = Query(None, max_length=120),
           source: Literal["VN_FCT", "USDA", "custom", "recipe"] | None = None,
           status: Literal["pending", "approved", "rejected"] | None = None, is_deleted: bool = False):
    result = service.rpc(user.id, "foods.export", dict(q=q, category=category, source=source,
                         status=status, is_deleted=is_deleted))
    if result["total"] > 1000:
        raise AppError(422, "EXPORT_TOO_LARGE", "Tối đa 1000 món; hãy thu hẹp bộ lọc")
    return Response(admin_import.export_csv(result["items"]), media_type="text/csv; charset=utf-8",
                    headers={"Content-Disposition": 'attachment; filename="foods.csv"'})


@router.post("/foods/import/preview")
def preview(user: Annotated[CurrentUser, Depends(require_permission("foods.import"))],
                  file: UploadFile = File(...)):
    raw = file.file.read(admin_import.MAX_BYTES + 1)
    rows = admin_import.read_rows(raw, file.filename or "")
    report, valid = admin_import.validate(rows,
        settings_service.get_float("food_kcal_warning_ratio", .2, 0, 2),
        settings_service.get_float("food_kcal_warning_abs", 30, 0, 920))
    resolved = service.rpc(user.id, "foods.preview", {"rows": valid}) if valid else []
    iterator = iter(resolved)
    for line in report:
        if line["errors"]:
            line["action"] = "error"
            continue
        row = next(iterator)
        line.update(action=row["action"], duplicates=row["duplicates"])
        if row.get("deleted"):
            line["warnings"].append("Món đang bị xóa mềm; nhập sẽ cập nhật nhưng không khôi phục món")
        if row.get("conflict"):
            line["errors"].append("Code hoặc tên không dấu đã thuộc món khác")
            line["action"] = "error"
        if row["duplicates"]:
            line["warnings"].append("Có món trùng hoặc gần giống; kiểm tra trước khi nhập")
    has_errors = any(r["errors"] for r in report)
    return {"rows": report, "can_commit": not has_errors,
            "preview_token": None if has_errors else service.sign_preview(user.id, resolved), "expires_in": 900}


@router.post("/foods/import/commit")
def commit(body: ImportCommit, user: Annotated[CurrentUser, Depends(require_permission("foods.import"))]):
    rows = service.verify_preview(user.id, body.preview_token)
    digest = hashlib.sha256(json.dumps(rows, sort_keys=True, ensure_ascii=False).encode()).hexdigest()
    return service.rpc(user.id, "foods.commit", {"rows": rows, "hash": digest,
                       "idempotency_key": str(body.idempotency_key)})


@router.post("/foods", status_code=201)
def create_food(body: FoodWrite, user: Annotated[CurrentUser, Depends(require_permission("foods.write"))]):
    return service.rpc(user.id, "foods.save", {"food": body.model_dump(mode="json")})


@router.get("/foods/{food_id}")
def food_detail(food_id: int, user: Annotated[CurrentUser, Depends(require_permission("foods.read"))]):
    return service.rpc(user.id, "foods.detail", {"id": food_id})


@router.put("/foods/{food_id}")
def update_food(food_id: int, body: FoodWrite,
                user: Annotated[CurrentUser, Depends(require_permission("foods.write"))]):
    return service.rpc(user.id, "foods.save", {"id": food_id, "food": body.model_dump(mode="json")})


@router.delete("/foods/{food_id}")
def delete_food(food_id: int, user: Annotated[CurrentUser, Depends(require_permission("foods.write"))]):
    return service.rpc(user.id, "foods.delete", {"id": food_id})


@router.post("/foods/{food_id}/restore")
def restore_food(food_id: int, user: Annotated[CurrentUser, Depends(require_permission("foods.write"))]):
    return service.rpc(user.id, "foods.restore", {"id": food_id})


@router.post("/foods/{food_id}/aliases")
def add_alias(food_id: int, body: AliasWrite,
              user: Annotated[CurrentUser, Depends(require_permission("foods.write"))]):
    return service.rpc(user.id, "aliases.add", {"id": food_id, **body.model_dump()})


@router.delete("/foods/{food_id}/aliases/{alias_id}")
def delete_alias(food_id: int, alias_id: int,
                 user: Annotated[CurrentUser, Depends(require_permission("foods.write"))]):
    return service.rpc(user.id, "aliases.delete", {"id": food_id, "alias_id": alias_id})


@router.post("/foods/{food_id}/image")
def upload_image(food_id: int, user: Annotated[CurrentUser, Depends(require_permission("foods.write"))],
                       file: UploadFile = File(...)):
    service.rpc(user.id, "foods.detail", {"id": food_id})
    raw = file.file.read(admin_import.MAX_BYTES + 1)
    if len(raw) > admin_import.MAX_BYTES:
        raise AppError(413, "IMAGE_TOO_LARGE", "Ảnh tối đa 2 MiB")
    image = normalize_image(raw, 1024)
    path = f"admin/{food_id}/{uuid.uuid4().hex}.jpg"
    bucket = get_admin_client().storage.from_("food-images")
    # Storage và PostgreSQL không có transaction chung: log ý định trước khi upload.
    service.audit_event(user.id, "food.image.upload.requested", "foods", str(food_id))
    try:
        bucket.upload(path, image.data, {"content-type": "image/jpeg", "upsert": "false"})
    except Exception as exc:
        raise AppError(503, "IMAGE_UPLOAD_FAILED", "Không tải được ảnh lên kho lưu trữ") from exc
    url = bucket.get_public_url(path)
    try:
        result = service.rpc(user.id, "foods.image", {"id": food_id, "image_url": url})
    except Exception:
        bucket.remove([path])
        raise
    return {**result, "image_url": url}


@router.get("/users")
def users_list(user: Annotated[CurrentUser, Depends(require_permission("users.read"))],
               q: str = Query("", max_length=120),
               role: Literal["user", "support", "content_admin", "super_admin"] | None = None,
               is_locked: bool | None = None, page_size: int = Query(20, ge=1, le=100),
               offset: int = Query(0, ge=0, le=1_000_000)):
    return service.rpc(user.id, "users.list", dict(q=q, role=role, is_locked=is_locked,
                       page_size=page_size, offset=offset))


@router.get("/users/{user_id}")
def user_detail(user_id: uuid.UUID, user: Annotated[CurrentUser, Depends(require_permission("users.read"))]):
    return service.rpc(user.id, "users.detail", {"id": str(user_id)})


@router.put("/users/{user_id}/lock")
def lock_user(user_id: uuid.UUID, body: LockWrite,
              user: Annotated[CurrentUser, Depends(require_permission("users.lock"))]):
    return service.rpc(user.id, "users.lock", {"id": str(user_id), **body.model_dump()})


@router.put("/users/{user_id}/role")
def role_user(user_id: uuid.UUID, body: RoleWrite,
              user: Annotated[CurrentUser, Depends(require_permission("users.role"))]):
    return service.rpc(user.id, "users.role", {"id": str(user_id), **body.model_dump()})


@router.post("/users/{user_id}/reset-password")
def reset_password(user_id: uuid.UUID, body: Reason,
                   user: Annotated[CurrentUser, Depends(require_permission("users.reset_password"))]):
    service.check_rate("admin-reset:" + str(user_id), 2, 3600)
    target = service.rpc(user.id, "users.reset.requested", {"id": str(user_id), "reason": body.reason})
    try:
        new_auth_client().auth.reset_password_for_email(target["email"])
    except AuthError:
        service.audit_event(user.id, "users.reset.failed", "profiles", str(user_id))
        raise AppError(503, "RESET_EMAIL_FAILED", "Không gửi được email đặt lại mật khẩu")
    service.audit_event(user.id, "users.reset.sent", "profiles", str(user_id))
    return {"ok": True}


@router.get("/audit-logs")
def audit_logs(user: Annotated[CurrentUser, Depends(require_permission("audit.read"))],
               actor_id: uuid.UUID | None = None, action: str | None = Query(None, max_length=120),
               entity: str | None = Query(None, max_length=120),
               from_: datetime | None = Query(None, alias="from"), to: datetime | None = None,
               page_size: int = Query(20, ge=1, le=100), offset: int = Query(0, ge=0, le=1_000_000)):
    if (from_ and from_.tzinfo is None) or (to and to.tzinfo is None) or (from_ and to and from_ >= to):
        raise AppError(422, "INVALID_RANGE", "Dùng thời gian có múi giờ, from < to")
    return service.rpc(user.id, "audit.list", {"actor_id": str(actor_id) if actor_id else None,
                       "action": action, "entity": entity, "from": from_.isoformat() if from_ else None,
                       "to": to.isoformat() if to else None, "page_size": page_size, "offset": offset})


@router.get("/stats/overview")
def overview(user: Annotated[CurrentUser, Depends(require_permission("stats.read"))],
             from_: date = Query(alias="from"), to: date = Query()):
    if to < from_ or (to - from_).days >= 366:
        raise AppError(422, "INVALID_RANGE", "Khoảng ngày tối đa 366 ngày, to >= from")
    zone = ZoneInfo("Asia/Ho_Chi_Minh")
    return service.rpc(user.id, "stats.overview", {
        "from": datetime.combine(from_, time.min, zone).isoformat(),
        "to": datetime.combine(to + timedelta(days=1), time.min, zone).isoformat()})
