"""Dependency dùng chung cho các endpoint: lấy người dùng hiện tại, kiểm tra vai trò."""
import logging
from dataclasses import dataclass
from typing import Annotated

from fastapi import Depends, Request
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer

from app.core.config import Settings, get_settings
from app.core.errors import AppError, forbidden, unauthorized
from app.core.security import TokenClaims, verify_access_token
from app.core.supabase_client import get_admin_client, retry_stale_connection

logger = logging.getLogger(__name__)

# auto_error=False: tự trả lỗi theo định dạng thống nhất thay vì lỗi mặc định của FastAPI
bearer_scheme = HTTPBearer(auto_error=False, description="Access token của Supabase Auth")

ADMIN_ROLES = ("support", "content_admin", "super_admin")


@dataclass(frozen=True)
class CurrentUser:
    id: str
    email: str | None
    role: str               # vai trò trong app: user | support | content_admin | super_admin
    access_token: str       # dùng để tạo user client (RLS áp dụng)

    @property
    def is_admin(self) -> bool:
        return self.role in ADMIN_ROLES


def get_token_claims(
    credentials: Annotated[HTTPAuthorizationCredentials | None, Depends(bearer_scheme)],
    settings: Annotated[Settings, Depends(get_settings)],
) -> tuple[TokenClaims, str]:
    if credentials is None or credentials.scheme.lower() != "bearer":
        raise unauthorized("MISSING_TOKEN", "Thiếu header Authorization: Bearer <token>")
    return verify_access_token(credentials.credentials, settings), credentials.credentials


def load_profile(user_id: str) -> dict | None:
    """Đọc vai trò và trạng thái khóa từ bảng profiles (bằng admin client).

    Vai trò KHÔNG lấy từ JWT vì JWT có thể còn hạn tới 1 giờ sau khi admin
    đổi vai trò / khóa tài khoản; đọc từ CSDL thì có hiệu lực ngay.
    """
    res = retry_stale_connection(lambda: get_admin_client().table("profiles")
                                 .select("role, is_locked, locked_reason, sessions_revoked_before")
                                 .eq("id", user_id).limit(1).execute())
    return res.data[0] if res.data else None


def get_current_user(
    claims_and_token: Annotated[tuple[TokenClaims, str], Depends(get_token_claims)],
    request: Request,
) -> CurrentUser:
    claims, token = claims_and_token
    request.state.verified_user_id = claims.user_id
    try:
        profile = load_profile(claims.user_id)
    except Exception:
        logger.exception("Không đọc được profiles")
        raise AppError(503, "DATABASE_UNAVAILABLE", "Không kết nối được cơ sở dữ liệu")

    if profile is None:
        # Token hợp lệ nhưng không có profile: tài khoản đã bị xóa
        raise unauthorized("ACCOUNT_NOT_FOUND", "Tài khoản không tồn tại")
    if profile["is_locked"]:
        raise forbidden("ACCOUNT_LOCKED", f"Tài khoản đã bị khóa: {profile.get('locked_reason') or ''}".strip())

    if profile.get("sessions_revoked_before") or profile["role"] in ADMIN_ROLES:
        from app.services.admin_service import session_allowed
        if not session_allowed(claims.user_id, claims.session_id):
            raise unauthorized("SESSION_REVOKED", "Phiên đã bị thu hồi, vui lòng đăng nhập lại")

    return CurrentUser(id=claims.user_id, email=claims.email, role=profile["role"], access_token=token)


def require_roles(*roles: str):
    """Dùng: Depends(require_roles("super_admin")) - chỉ cho các vai trò được liệt kê."""
    allowed = roles or ADMIN_ROLES

    def checker(user: Annotated[CurrentUser, Depends(get_current_user)]) -> CurrentUser:
        if user.role not in allowed:
            raise forbidden("ADMIN_REQUIRED", "Chức năng này chỉ dành cho quản trị viên")
        return user

    return checker


# Viết tắt cho chữ ký endpoint
CurrentUserDep = Annotated[CurrentUser, Depends(get_current_user)]
AdminUserDep = Annotated[CurrentUser, Depends(require_roles(*ADMIN_ROLES))]
