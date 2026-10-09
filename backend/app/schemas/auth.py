"""Dữ liệu vào / ra của API xác thực (/auth/*)."""
from pydantic import BaseModel, Field, field_validator

from app.core.validators import check_email, check_password


class RegisterRequest(BaseModel):
    email: str = Field(examples=["ban@example.com"])
    password: str = Field(examples=["MatKhau@123"])
    accepted_terms: bool = Field(description="Bắt buộc true (U01, BR02)")
    display_name: str | None = Field(None, max_length=50)

    _email = field_validator("email")(check_email)
    _password = field_validator("password")(check_password)

    @field_validator("accepted_terms")
    @classmethod
    def must_accept(cls, v: bool) -> bool:
        if not v:
            raise ValueError("Bạn cần đồng ý điều khoản và chính sách bảo mật")
        return v


class LoginRequest(BaseModel):
    email: str
    password: str = Field(min_length=1, max_length=128)

    _email = field_validator("email")(check_email)


class RefreshRequest(BaseModel):
    refresh_token: str = Field(min_length=1)


class ForgotPasswordRequest(BaseModel):
    email: str

    _email = field_validator("email")(check_email)


class ResetPasswordRequest(BaseModel):
    email: str
    code: str = Field(pattern=r"^\d{6,10}$", description="Mã trong email (6–10 chữ số, theo cài đặt Email OTP length của Supabase)")
    new_password: str

    _email = field_validator("email")(check_email)
    _password = field_validator("new_password")(check_password)


class ChangePasswordRequest(BaseModel):
    current_password: str = Field(min_length=1, max_length=128)
    new_password: str

    _password = field_validator("new_password")(check_password)


class AuthUser(BaseModel):
    id: str
    email: str | None


class TokenResponse(BaseModel):
    access_token: str
    refresh_token: str
    expires_in: int = Field(description="Số giây access token còn hiệu lực")
    token_type: str = "bearer"
    user: AuthUser
    profile_completed: bool = Field(description="false: app chuyển sang màn thiết lập hồ sơ (U03)")


class RegisterResponse(BaseModel):
    requires_email_confirmation: bool = Field(
        description="true: dự án bật xác nhận email, người dùng phải bấm link trong email rồi mới đăng nhập")
    session: TokenResponse | None = None


class MessageResponse(BaseModel):
    message: str
