"""Cấu hình đọc từ biến môi trường (hoặc file .env khi chạy trên máy).

Mọi khóa bí mật dùng SecretStr: khi in / log object Settings sẽ hiện '**********'
thay vì giá trị thật.
"""
from functools import lru_cache
from typing import Literal

from pydantic import SecretStr, field_validator
from pydantic_settings import BaseSettings, NoDecode, SettingsConfigDict
from typing_extensions import Annotated


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", env_file_encoding="utf-8", extra="ignore")

    app_name: str = "NutriSnap API"
    app_version: str = "0.1.0"
    app_env: Literal["local", "staging", "production"] = "local"
    log_level: str = "INFO"
    admin_require_mfa: bool = False  # Bật sau khi super_admin đã đăng ký TOTP.

    # --- Supabase ---
    supabase_url: str                       # https://<project-ref>.supabase.co
    supabase_publishable_key: SecretStr     # sb_publishable_... (hoặc anon key kiểu cũ)
    supabase_secret_key: SecretStr          # sb_secret_... (hoặc service_role kiểu cũ) - CHỈ ở backend
    # Chỉ cần với dự án còn dùng JWT secret HS256 kiểu cũ; dự án mới dùng JWKS nên để trống
    supabase_jwt_secret: SecretStr | None = None
    jwt_audience: str = "authenticated"

    # --- Gemini (dùng từ GĐ5) ---
    gemini_api_key: SecretStr | None = None
    gemini_model: str = "gemini-3.5-flash-lite"   # đổi mô hình chỉ cần đổi biến môi trường GEMINI_MODEL
    gemini_timeout_s: float = 25.0                # thời gian chờ tối đa cho 1 lần gọi Gemini
    gemini_max_attempts: int = 3                  # số lần thử khi gặp 429 / 5xx / mất kết nối
    gemini_total_budget_s: float = 50.0           # tổng thời gian tối đa cho cả các lần thử (giữ request < 60 s)

    # --- Nhận diện ảnh (U06) ---
    max_upload_mb: float = 8.0                    # ảnh gốc tối đa (app đã nén về ~1024 px, thường < 500 KB)
    image_max_side: int = 1024                    # cạnh dài sau khi thu nhỏ (mục 4.3)
    low_confidence_threshold: float = 0.6         # BR13: dưới ngưỡng -> app tô vàng
    default_daily_scan_limit: int = 20            # BR14, ghi đè bằng app_settings.daily_scan_limit
    signed_url_ttl_s: int = 3600                  # thời hạn link xem ảnh private
    app_timezone: str = "Asia/Ho_Chi_Minh"        # múi giờ người dùng: "hôm nay", ngày của bữa ăn

    # --- Nhật ký, món tự tạo (GĐ6) ---
    meals_range_max_days: int = 92                # GET /meals?from=&to=: khoảng tối đa (1 quý)
    custom_food_daily_limit: int = 20             # số món riêng tạo mới / người / ngày
    custom_food_total_limit: int = 300            # tổng số món riêng đang dùng / người
    suggest_daily_limit: int = 5                  # số đề xuất món / người / ngày

    # --- Thống kê (GĐ7) ---
    stats_range_max_days: int = 366               # /stats/range, /stats/summary, /water/range, /weight: tối đa 1 năm

    # --- CORS: danh sách origin của web admin, cách nhau bằng dấu phẩy ---
    # App Android không bị CORS chặn (CORS chỉ áp dụng cho trình duyệt).
    cors_origins: Annotated[list[str], NoDecode] = []

    @field_validator("supabase_jwt_secret", "gemini_api_key", mode="before")
    @classmethod
    def empty_to_none(cls, v):
        # "SUPABASE_JWT_SECRET=" (để trống trong .env) nghĩa là KHÔNG dùng, không phải secret rỗng
        return None if isinstance(v, str) and not v.strip() else v

    @field_validator("supabase_url")
    @classmethod
    def strip_trailing_slash(cls, v: str) -> str:
        return v.rstrip("/")

    @field_validator("cors_origins", mode="before")
    @classmethod
    def split_origins(cls, v):
        if isinstance(v, str):
            return [o.strip() for o in v.split(",") if o.strip()]
        return v

    @property
    def jwt_issuer(self) -> str:
        return f"{self.supabase_url}/auth/v1"

    @property
    def jwks_url(self) -> str:
        return f"{self.supabase_url}/auth/v1/.well-known/jwks.json"

    @property
    def is_production(self) -> bool:
        return self.app_env == "production"


@lru_cache
def get_settings() -> Settings:
    """Đọc cấu hình một lần, dùng lại cho mọi request."""
    return Settings()
