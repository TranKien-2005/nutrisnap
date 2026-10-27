"""API xác thực (U01, U02): app chỉ nói chuyện với backend, không giữ khóa Supabase nào.

Backend gọi Supabase Auth bằng khóa publishable và trả token của Supabase cho app.
Mọi lỗi được đổi sang mã lỗi ổn định (INVALID_CREDENTIALS, EMAIL_TAKEN...) để app hiển thị
thông báo tiếng Việt phù hợp.
"""
import logging

from fastapi import APIRouter, Request, status
from supabase_auth.errors import AuthApiError, AuthError

from app.api.deps import CurrentUserDep, load_profile
from app.core.errors import AppError
from app.core.supabase_client import get_admin_client, new_auth_client
from app.schemas.auth import (AuthUser, ChangePasswordRequest, ForgotPasswordRequest, LoginRequest,
                              MessageResponse, RefreshRequest, RegisterRequest, RegisterResponse,
                              ResetPasswordRequest, TokenResponse)
from app.services.profile_service import profile_completed_for

router = APIRouter(prefix="/auth", tags=["Xác thực"])
logger = logging.getLogger(__name__)

# Mã lỗi Supabase Auth -> (HTTP status, mã lỗi của app, thông báo)
_AUTH_ERRORS = {
    "invalid_credentials": (401, "INVALID_CREDENTIALS", "Email hoặc mật khẩu không đúng"),
    "user_already_exists": (409, "EMAIL_TAKEN", "Email đã được sử dụng"),
    "email_exists": (409, "EMAIL_TAKEN", "Email đã được sử dụng"),
    "weak_password": (422, "WEAK_PASSWORD", "Mật khẩu chưa đủ mạnh"),
    "email_not_confirmed": (403, "EMAIL_NOT_CONFIRMED", "Bạn cần xác nhận email trước khi đăng nhập"),
    "user_banned": (403, "ACCOUNT_LOCKED", "Tài khoản đã bị khóa"),
    "over_request_rate_limit": (429, "RATE_LIMITED", "Thao tác quá nhiều lần, vui lòng thử lại sau ít phút"),
    "over_email_send_rate_limit": (429, "RATE_LIMITED", "Đã gửi quá nhiều email, vui lòng thử lại sau ít phút"),
    "otp_expired": (400, "INVALID_CODE", "Mã xác nhận không đúng hoặc đã hết hạn"),
    "same_password": (422, "SAME_PASSWORD", "Mật khẩu mới phải khác mật khẩu cũ"),
    "session_not_found": (401, "REFRESH_INVALID", "Phiên đăng nhập đã hết hạn"),
    "refresh_token_not_found": (401, "REFRESH_INVALID", "Phiên đăng nhập đã hết hạn"),
    "refresh_token_already_used": (401, "REFRESH_INVALID", "Phiên đăng nhập đã hết hạn"),
    "signup_disabled": (403, "SIGNUP_DISABLED", "Hệ thống tạm dừng đăng ký"),
}


def _to_app_error(exc: AuthError, default_code: str = "AUTH_ERROR") -> AppError:
    code = getattr(exc, "code", None)
    if code in _AUTH_ERRORS:
        http, app_code, msg = _AUTH_ERRORS[code]
        return AppError(http, app_code, msg)
    status_code = getattr(exc, "status", None) or 400
    if status_code == 429:
        return AppError(429, "RATE_LIMITED", "Thao tác quá nhiều lần, vui lòng thử lại sau ít phút")
    if status_code >= 500:
        logger.warning("Supabase Auth lỗi %s: %s", status_code, code)
        return AppError(503, "AUTH_UNAVAILABLE", "Dịch vụ đăng nhập đang gặp sự cố, vui lòng thử lại sau")
    logger.info("Supabase Auth từ chối: code=%s status=%s", code, status_code)
    return AppError(400, default_code, "Không thực hiện được yêu cầu")


def _token_response(session, user) -> TokenResponse:
    return TokenResponse(
        access_token=session.access_token,
        refresh_token=session.refresh_token,
        expires_in=session.expires_in or 3600,
        user=AuthUser(id=user.id, email=user.email),
        profile_completed=profile_completed_for(user.id),
    )


def _ensure_not_locked(user_id: str, access_token: str | None = None) -> None:
    profile = load_profile(user_id)
    if profile and profile.get("is_locked"):
        reason = profile.get("locked_reason") or ""
        raise AppError(403, "ACCOUNT_LOCKED", f"Tài khoản đã bị khóa: {reason}".strip())
    if profile and profile.get("sessions_revoked_before"):
        from app.core.config import get_settings
        from app.core.security import verify_access_token
        from app.services.admin_service import session_allowed
        claims = verify_access_token(access_token, get_settings()) if access_token else None
        if not claims or not session_allowed(user_id, claims.session_id):
            raise AppError(401, "SESSION_REVOKED", "Phiên đã bị thu hồi, vui lòng đăng nhập lại")


@router.post("/register", response_model=RegisterResponse, status_code=status.HTTP_201_CREATED,
             summary="Đăng ký tài khoản (U01)")
def register(body: RegisterRequest):
    # Trigger on_auth_user_created đọc các giá trị này để tạo profiles (01_schema.sql).
    # Không gửi display_name rỗng: để trigger tự lấy phần trước @ của email làm tên mặc định.
    metadata = {"accepted_terms": "true"}
    if body.display_name and body.display_name.strip():
        metadata["display_name"] = body.display_name.strip()
    try:
        res = new_auth_client().auth.sign_up({
            "email": body.email,
            "password": body.password,
            "options": {"data": metadata},
        })
    except AuthApiError as exc:
        raise _to_app_error(exc, "REGISTER_FAILED")

    if res.session is None:
        # Dự án bật "Confirm email": Supabase không trả phiên, người dùng phải bấm link trong email.
        # (Khi bật xác nhận email, Supabase cố ý không báo "email đã tồn tại" để chống dò email.)
        return RegisterResponse(requires_email_confirmation=True)
    return RegisterResponse(requires_email_confirmation=False, session=_token_response(res.session, res.user))


@router.post("/login", response_model=TokenResponse, summary="Đăng nhập (U02)")
def login(body: LoginRequest, request: Request):
    # Bảo vệ cả đường đăng nhập chung, tránh đi vòng giới hạn /admin/login.
    from app.services.admin_service import check_rate
    check_rate("auth-login-ip:" + (request.client.host if request.client else "unknown"), 30, 300)
    check_rate("auth-login-email:" + body.email.lower(), 10, 300)
    try:
        res = new_auth_client().auth.sign_in_with_password({"email": body.email, "password": body.password})
    except AuthApiError as exc:
        raise _to_app_error(exc, "LOGIN_FAILED")
    _ensure_not_locked(res.user.id, res.session.access_token)
    return _token_response(res.session, res.user)


@router.post("/refresh", response_model=TokenResponse, summary="Làm mới access token")
def refresh(body: RefreshRequest):
    try:
        res = new_auth_client().auth.refresh_session(body.refresh_token)
    except AuthApiError as exc:
        err = _to_app_error(exc, "REFRESH_INVALID")
        if err.status_code < 500 and err.code != "RATE_LIMITED":
            err = AppError(401, "REFRESH_INVALID", "Phiên đăng nhập đã hết hạn")
        raise err
    except AuthError:
        raise AppError(401, "REFRESH_INVALID", "Phiên đăng nhập đã hết hạn")
    _ensure_not_locked(res.user.id, res.session.access_token)
    return _token_response(res.session, res.user)


@router.post("/forgot", response_model=MessageResponse, summary="Gửi mã đặt lại mật khẩu qua email")
def forgot_password(body: ForgotPasswordRequest):
    try:
        new_auth_client().auth.reset_password_for_email(body.email)
    except AuthApiError as exc:
        err = _to_app_error(exc)
        if err.code == "RATE_LIMITED" or err.status_code >= 500:
            raise err
        # Lỗi khác (ví dụ email không tồn tại): vẫn trả thông báo chung, không tiết lộ email có tài khoản hay không
    return MessageResponse(message="Nếu email đã đăng ký, bạn sẽ nhận được mã xác nhận để đặt lại mật khẩu")


@router.post("/reset", response_model=MessageResponse, summary="Đặt lại mật khẩu bằng mã trong email")
def reset_password(body: ResetPasswordRequest):
    try:
        res = new_auth_client().auth.verify_otp({"email": body.email, "token": body.code, "type": "recovery"})
    except AuthApiError as exc:
        err = _to_app_error(exc, "INVALID_CODE")
        if err.status_code < 500 and err.code != "RATE_LIMITED":
            err = AppError(400, "INVALID_CODE", "Mã xác nhận không đúng hoặc đã hết hạn")
        raise err
    try:
        get_admin_client().auth.admin.update_user_by_id(res.user.id, {"password": body.new_password})
    except AuthApiError as exc:
        raise _to_app_error(exc, "RESET_FAILED")
    return MessageResponse(message="Đã đặt lại mật khẩu, vui lòng đăng nhập bằng mật khẩu mới")


@router.post("/logout", response_model=MessageResponse, summary="Đăng xuất (thu hồi refresh token)")
def logout(user: CurrentUserDep):
    try:
        # Thu hồi mọi refresh token của phiên này; access token còn hạn sẽ tự hết hạn (tối đa 1 giờ)
        get_admin_client().auth.admin.sign_out(user.access_token, "local")
    except AuthError as exc:
        logger.info("Không thu hồi được phiên khi đăng xuất: %s", getattr(exc, "code", exc))
    return MessageResponse(message="Đã đăng xuất")


@router.post("/change-password", response_model=MessageResponse, summary="Đổi mật khẩu (U05)")
def change_password(body: ChangePasswordRequest, user: CurrentUserDep):
    if not user.email:
        raise AppError(400, "NO_EMAIL", "Tài khoản không có email")
    try:
        # Xác minh mật khẩu hiện tại bằng cách đăng nhập lại
        new_auth_client().auth.sign_in_with_password({"email": user.email, "password": body.current_password})
    except AuthApiError as exc:
        err = _to_app_error(exc)
        if err.code == "INVALID_CREDENTIALS":
            raise AppError(400, "WRONG_PASSWORD", "Mật khẩu hiện tại không đúng")
        raise err
    if body.current_password == body.new_password:
        raise AppError(422, "SAME_PASSWORD", "Mật khẩu mới phải khác mật khẩu cũ")
    try:
        get_admin_client().auth.admin.update_user_by_id(user.id, {"password": body.new_password})
    except AuthApiError as exc:
        raise _to_app_error(exc, "CHANGE_PASSWORD_FAILED")
    return MessageResponse(message="Đã đổi mật khẩu")
