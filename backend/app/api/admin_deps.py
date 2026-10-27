"""Dependency bắt buộc cho từng quyền admin."""
from typing import Annotated

from fastapi import Depends, Request

from app.api.deps import CurrentUser, get_current_user, get_token_claims
from app.core.config import get_settings
from app.core.errors import forbidden
from app.services import admin_service as service


def admin_request_rate(request: Request):
    ip = request.client.host if request.client else "unknown"
    service.check_rate("admin-request-ip:" + ip, 240, 60)


def admin_access(request: Request, user: Annotated[CurrentUser, Depends(get_current_user)],
                 claims_and_token=Depends(get_token_claims)) -> CurrentUser:
    service.check_rate("admin:" + user.id, 120, 60)
    if user.role not in ("support", "content_admin", "super_admin"):
        raise forbidden("ADMIN_REQUIRED", "Chức năng chỉ dành cho quản trị viên")
    claims, _ = claims_and_token
    if (user.role == "super_admin" and get_settings().admin_require_mfa
            and claims.raw.get("aal") != "aal2"):
        raise forbidden("MFA_REQUIRED", "Cần xác thực TOTP trước khi quản trị")
    return user


def require_permission(permission: str):
    def checker(user: Annotated[CurrentUser, Depends(admin_access)]) -> CurrentUser:
        if permission not in service.PERMISSIONS.get(user.role, ()):
            raise forbidden("PERMISSION_DENIED", "Bạn không có quyền thực hiện thao tác này")
        return user
    return checker
