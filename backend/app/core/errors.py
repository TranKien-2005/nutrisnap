"""Định dạng lỗi thống nhất cho toàn bộ API.

Mọi lỗi đều trả về cùng một dạng JSON, để app Android chỉ cần một chỗ xử lý:
    {"error": {"code": "TOKEN_EXPIRED", "message": "...", "request_id": "..."}}
App dựa vào "code" (ổn định) để quyết định hành vi, ví dụ TOKEN_EXPIRED thì gọi /auth/refresh.
"""
import logging

from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from starlette.exceptions import HTTPException as StarletteHTTPException
from starlette.concurrency import run_in_threadpool

from app.core.logging import request_id_ctx

logger = logging.getLogger(__name__)


class AppError(Exception):
    """Lỗi nghiệp vụ có chủ đích; raise ở bất kỳ đâu trong code."""

    def __init__(self, status_code: int, code: str, message: str, details=None):
        self.status_code = status_code
        self.code = code
        self.message = message
        self.details = details


# Các lỗi hay dùng
def unauthorized(code: str = "UNAUTHORIZED", message: str = "Bạn cần đăng nhập") -> AppError:
    return AppError(401, code, message)


def forbidden(code: str = "FORBIDDEN", message: str = "Bạn không có quyền thực hiện thao tác này") -> AppError:
    return AppError(403, code, message)


def _body(code: str, message: str, details=None) -> dict:
    err = {"code": code, "message": message, "request_id": request_id_ctx.get()}
    if details is not None:
        err["details"] = details
    return {"error": err}


_HTTP_CODES = {400: "BAD_REQUEST", 401: "UNAUTHORIZED", 403: "FORBIDDEN", 404: "NOT_FOUND",
               405: "METHOD_NOT_ALLOWED", 409: "CONFLICT", 413: "PAYLOAD_TOO_LARGE",
               429: "RATE_LIMITED"}


def register_exception_handlers(app: FastAPI) -> None:
    @app.exception_handler(AppError)
    async def handle_app_error(request: Request, exc: AppError):
        if (request.url.path.startswith("/admin/") and exc.status_code in (401, 403)
                and not getattr(exc, "audit_recorded", False)):
            from app.services.admin_service import audit_event
            try:
                await run_in_threadpool(audit_event, getattr(request.state, "verified_user_id", None),
                                        "permission.denied", exc.code)
            except Exception:
                return JSONResponse(_body("AUDIT_UNAVAILABLE", "Không ghi được nhật ký bảo mật"), 503)
        headers = {"WWW-Authenticate": "Bearer"} if exc.status_code == 401 else None
        return JSONResponse(_body(exc.code, exc.message, exc.details), exc.status_code, headers=headers)

    @app.exception_handler(StarletteHTTPException)
    async def handle_http_error(request: Request, exc: StarletteHTTPException):
        code = _HTTP_CODES.get(exc.status_code, "HTTP_ERROR")
        return JSONResponse(_body(code, str(exc.detail)), exc.status_code)

    @app.exception_handler(RequestValidationError)
    async def handle_validation_error(request: Request, exc: RequestValidationError):
        # Chỉ trả vị trí và thông báo lỗi, không trả lại dữ liệu người dùng gửi lên
        details = [{"field": ".".join(str(p) for p in e["loc"]), "message": e["msg"]} for e in exc.errors()]
        return JSONResponse(_body("VALIDATION_ERROR", "Dữ liệu gửi lên không hợp lệ", details), 422)

    @app.exception_handler(Exception)
    async def handle_unexpected(request: Request, exc: Exception):
        # Lỗi không lường trước: log đầy đủ ở server, client chỉ nhận thông báo chung
        logger.exception("Lỗi không xử lý được: %s %s", request.method, request.url.path)
        return JSONResponse(_body("INTERNAL_ERROR", "Máy chủ gặp sự cố, vui lòng thử lại sau"), 500)
