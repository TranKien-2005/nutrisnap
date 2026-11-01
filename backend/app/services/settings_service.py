"""Đọc app_settings (admin chỉnh ở GĐ9: A08, A13) có cache ngắn và GIÁ TRỊ MẶC ĐỊNH trong code.

- Bảng trống / thiếu khóa / lỗi CSDL -> dùng mặc định (chatbot vẫn chạy, không 500).
- Cache 60 giây: admin tắt chatbot thì tối đa 1 phút sau có hiệu lực, mà không phải đọc CSDL mỗi tin nhắn.
- Test thay giá trị bằng override() (không cần CSDL).
"""
import logging
import time
from typing import Any

from app.core.supabase_client import get_admin_client

logger = logging.getLogger(__name__)
CACHE_S = 60
_cache: dict[str, tuple[Any, float]] = {}
_overrides: dict[str, Any] = {}


def get(key: str, default: Any) -> Any:
    if key in _overrides:
        return _overrides[key]
    hit = _cache.get(key)
    if hit and time.monotonic() - hit[1] < CACHE_S:
        return hit[0]
    value = default
    try:
        row = get_admin_client().table("app_settings").select("value").eq("key", key).limit(1).execute()
        if row.data and row.data[0]["value"] is not None:
            value = row.data[0]["value"]
    except Exception:
        logger.warning("Không đọc được app_settings.%s, dùng mặc định", key)
    _cache[key] = (value, time.monotonic())
    return value


def get_int(key: str, default: int, lo: int | None = None, hi: int | None = None) -> int:
    """Số nguyên, kẹp trong [lo, hi] để admin lỡ nhập sai (âm, quá lớn) không làm hỏng hệ thống."""
    try:
        v = int(get(key, default))
    except (TypeError, ValueError):
        v = default
    if lo is not None:
        v = max(lo, v)
    if hi is not None:
        v = min(hi, v)
    return v


def get_float(key: str, default: float, lo: float | None = None, hi: float | None = None) -> float:
    try:
        v = float(get(key, default))
    except (TypeError, ValueError):
        v = default
    if lo is not None:
        v = max(lo, v)
    if hi is not None:
        v = min(hi, v)
    return v


def get_bool(key: str, default: bool) -> bool:
    v = get(key, default)
    if isinstance(v, str):
        return v.strip().lower() in ("true", "1", "yes", "on")
    return bool(v)


def get_text(key: str, default: str) -> str:
    v = get(key, default)
    return v.strip() if isinstance(v, str) and v.strip() else default


def get_list(key: str, default: list) -> list:
    v = get(key, default)
    return v if isinstance(v, list) and v else default


def invalidate_cache() -> None:
    _cache.clear()


# ----- Dùng trong test -----
def override(key: str, value: Any) -> None:
    _overrides[key] = value


def clear_overrides() -> None:
    _overrides.clear()
    _cache.clear()
