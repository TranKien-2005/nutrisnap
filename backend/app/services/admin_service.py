"""RPC admin: phân quyền lại trong SQL, ghi dữ liệu và audit cùng transaction."""
import hashlib
import hmac
import json
import logging
import time
from base64 import urlsafe_b64decode, urlsafe_b64encode

import httpx
from postgrest.exceptions import APIError

from app.core.config import get_settings
from app.core.errors import AppError
from app.core.logging import request_id_ctx
from app.core.supabase_client import get_admin_client, retry_stale_connection

logger = logging.getLogger(__name__)

PERMISSIONS = {
    "user": (),
    "support": ("admin.me", "stats.read", "users.read", "users.lock", "users.reset_password", "tickets.manage",
                "community.read", "community.moderate", "community.reports", "community.restrict"),
    "content_admin": ("admin.me", "stats.read", "foods.read", "foods.write", "foods.import", "foods.export",
                      "suggestions.review", "feedback.review", "feedback.export",
                      "community.read", "community.moderate", "community.review", "community.topics", "community.ai"),
    "super_admin": ("admin.me", "stats.read", "users.read", "users.lock", "users.reset_password",
                    "users.role", "foods.read", "foods.write", "foods.import", "foods.export", "audit.read",
                    "suggestions.review", "feedback.review", "feedback.export", "ai.read", "chat.reported",
                    "settings.write", "reports.read", "tickets.manage",
                    "community.read", "community.moderate", "community.reports", "community.restrict",
                    "community.review", "community.topics", "community.ai", "community.appeals"),
}
# Thao tác Đợt 2 đi qua hàm SQL riêng (13_gd9_dot2.sql), không sửa admin_execute của Đợt 1.
DOT2_GROUPS = {"suggestions", "feedback", "ai", "chat", "settings", "prompts", "reports"}


def _sql_function(operation: str) -> str:
    group = operation.split(".")[0]
    if group == "tickets":      # 14_support.sql
        return "admin_execute_support"
    if group == "community":    # 15_community.sql
        return "admin_execute_community"
    return "admin_execute_dot2" if group in DOT2_GROUPS else "admin_execute"


def rpc(actor_id: str, operation: str, payload: dict | None = None):
    try:
        function = _sql_function(operation)
        result = get_admin_client().rpc(function, {
            "p_actor": actor_id, "p_operation": operation, "p_payload": payload or {},
            "p_request_id": request_id_ctx.get()[:128],
        }).execute().data
    except APIError as exc:
        logger.warning("Admin RPC thất bại: operation=%s sqlstate=%s", operation, exc.code)
        if exc.code == "P0002":
            raise AppError(404, "NOT_FOUND", "Không tìm thấy dữ liệu yêu cầu") from exc
        # 23514 chỉ là từ chối bảo mật khi đụng last super_admin/tự khóa; với món ăn đó là dữ liệu sai.
        if exc.code == "42501" or (exc.code == "23514" and operation in ("users.lock", "users.role")):
            audit_event(actor_id, "admin.operation.denied", operation)
        if exc.code == "23514" and operation in ("users.lock", "users.role"):
            raise AppError(409, "PROTECTED_ADMIN", "Không thể hạ vai trò hoặc khóa super_admin cuối cùng") from exc
        if exc.code in ("23505", "40001", "PT409"):
            raise AppError(409, "ADMIN_CONFLICT", "Dữ liệu đã thay đổi hoặc bị trùng; hãy tải lại") from exc
        if exc.code in ("23514", "22023", "22P02", "23502"):
            raise AppError(422, "ADMIN_INVALID_DATA", "Dữ liệu không hợp lệ") from exc
        raise AppError(503, "ADMIN_DATABASE_UNAVAILABLE", "Không thực hiện được giao dịch admin") from exc
    except httpx.HTTPError as exc:
        logger.warning("Kết nối admin RPC thất bại: operation=%s type=%s", operation, type(exc).__name__)
        raise AppError(503, "ADMIN_DATABASE_UNAVAILABLE", "Không kết nối được cơ sở dữ liệu admin") from exc
    if isinstance(result, dict) and result.get("error"):
        error = result["error"]
        exc = AppError(error["status"], error["code"], error["message"])
        exc.audit_recorded = True
        raise exc
    return result


def session_allowed(user_id: str, session_id: str | None) -> bool:
    try:
        return bool(retry_stale_connection(lambda: get_admin_client().rpc("admin_session_allowed", {
            "p_user": user_id, "p_session": session_id,
        }).execute()).data)
    except (APIError, httpx.HTTPError) as exc:
        logger.warning("Kiểm tra phiên admin thất bại: type=%s sqlstate=%s",
                       type(exc).__name__, getattr(exc, "code", "-"))
        raise AppError(503, "AUTH_DATABASE_UNAVAILABLE", "Không kiểm tra được trạng thái phiên") from exc


def audit_event(actor_id: str | None, action: str, entity: str = "admin", entity_id: str | None = None):
    # Không bỏ qua lỗi audit: thao tác nhạy cảm phải dừng nếu không lưu được log.
    try:
        get_admin_client().rpc("admin_record_event", {
            "p_actor": actor_id, "p_action": action, "p_entity": entity,
            "p_entity_id": entity_id, "p_request_id": request_id_ctx.get()[:128],
        }).execute()
    except (APIError, httpx.HTTPError) as exc:
        logger.warning("Ghi audit admin thất bại: type=%s sqlstate=%s",
                       type(exc).__name__, getattr(exc, "code", "-"))
        raise AppError(503, "AUDIT_UNAVAILABLE", "Không ghi được nhật ký bảo mật") from exc


def check_rate(key: str, limit: int, seconds: int):
    digest = hashlib.sha256(key.encode()).hexdigest()
    try:
        allowed = retry_stale_connection(lambda: get_admin_client().rpc("admin_rate_limit", {
            "p_key": digest, "p_limit": limit, "p_seconds": seconds,
        }).execute()).data
    except (APIError, httpx.HTTPError) as exc:
        logger.warning("Kiểm tra tần suất admin thất bại: type=%s sqlstate=%s",
                       type(exc).__name__, getattr(exc, "code", "-"))
        raise AppError(503, "RATE_LIMIT_UNAVAILABLE", "Không kiểm tra được giới hạn tần suất") from exc
    if not allowed:
        raise AppError(429, "ADMIN_RATE_LIMITED", "Thao tác quá nhanh, vui lòng thử lại sau")


def _signing_key() -> bytes:
    secret = get_settings().supabase_secret_key.get_secret_value().encode()
    return hmac.digest(secret, b"nutrisnap-admin-import-v1", "sha256")


def sign_preview(actor_id: str, rows: list[dict]) -> str:
    body = json.dumps({"actor": actor_id, "expires": int(time.time()) + 900, "rows": rows},
                      ensure_ascii=False, separators=(",", ":"), allow_nan=False).encode()
    data = urlsafe_b64encode(body).decode()
    return data + "." + hmac.new(_signing_key(), data.encode(), "sha256").hexdigest()


def verify_preview(actor_id: str, token: str) -> list[dict]:
    try:
        data, signature = token.rsplit(".", 1)
        expected = hmac.new(_signing_key(), data.encode(), "sha256").hexdigest()
        if not hmac.compare_digest(expected, signature):
            raise ValueError()
        payload = json.loads(urlsafe_b64decode(data))
        if payload["actor"] != actor_id or payload["expires"] < time.time():
            raise ValueError()
        return payload["rows"]
    except (ValueError, KeyError, TypeError, UnicodeError):
        raise AppError(422, "INVALID_PREVIEW", "Bản xem trước không hợp lệ hoặc hết hạn sau 15 phút")
