"""Giới hạn lượt quét mỗi ngày (BR14), ghi nhật ký ai_requests (A07) và thao tác Storage cho ảnh bữa ăn."""
import logging
import uuid
from datetime import datetime, time, timezone
from zoneinfo import ZoneInfo

from app.core.config import Settings
from app.core.supabase_client import get_admin_client

logger = logging.getLogger(__name__)
BUCKET = "meal-images"


def local_now(settings: Settings) -> datetime:
    return datetime.now(ZoneInfo(settings.app_timezone))


def daily_scan_limit(settings: Settings) -> int:
    """Admin chỉnh trong app_settings (A13); không có thì dùng giá trị mặc định trong cấu hình."""
    try:
        row = get_admin_client().table("app_settings").select("value").eq("key", "daily_scan_limit").limit(1).execute()
        if row.data:
            return int(row.data[0]["value"])
    except Exception:
        logger.warning("Không đọc được app_settings.daily_scan_limit, dùng mặc định")
    return settings.default_daily_scan_limit


def scans_used_today(user_id: str, settings: Settings) -> int:
    """Đếm lượt nhận diện THÀNH CÔNG từ 0 giờ hôm nay (giờ Việt Nam).
    Lượt lỗi do phía AI (quá tải, timeout) không bị tính vào hạn mức của người dùng."""
    start_local = datetime.combine(local_now(settings).date(), time.min, tzinfo=ZoneInfo(settings.app_timezone))
    res = (get_admin_client().table("ai_requests").select("id", count="exact")
           .eq("user_id", user_id).eq("kind", "recognize").eq("status", "success")
           .gte("created_at", start_local.astimezone(timezone.utc).isoformat())
           .limit(1).execute())
    return res.count or 0


def log_ai_request(user_id: str, kind: str, model: str, status: str, latency_ms: int,
                   error: str | None = None) -> int | None:
    """Ghi 1 dòng ai_requests. KHÔNG lưu ảnh hay nội dung trả lời; lỗi ghi log không làm hỏng request."""
    try:
        res = get_admin_client().table("ai_requests").insert({
            "user_id": user_id, "kind": kind, "model": model, "status": status,
            "latency_ms": latency_ms, "error": (error or None) and error[:500],
        }).execute()
        return res.data[0]["id"] if res.data else None
    except Exception:
        logger.exception("Không ghi được ai_requests")
        return None


# ----- Storage -----
def new_image_path(user_id: str, settings: Settings) -> str:
    """meal-images/{user_id}/{yyyy}/{mm}/{uuid}.jpg (mục 4.3): thư mục đầu là user_id để RLS Storage áp dụng."""
    now = local_now(settings)
    return f"{user_id}/{now:%Y}/{now:%m}/{uuid.uuid4().hex}.jpg"


def upload_image(path: str, data: bytes) -> None:
    # Đường dẫn do server tự tạo từ user_id đã xác thực -> dùng khóa secret để tải lên là an toàn
    get_admin_client().storage.from_(BUCKET).upload(path, data, {"content-type": "image/jpeg", "upsert": "false"})


def download_image(path: str) -> bytes:
    return get_admin_client().storage.from_(BUCKET).download(path)


def remove_image(path: str) -> None:
    try:
        get_admin_client().storage.from_(BUCKET).remove([path])
    except Exception:
        logger.warning("Không xóa được ảnh tạm %s", path)


def signed_url(path: str, ttl_s: int) -> str | None:
    try:
        res = get_admin_client().storage.from_(BUCKET).create_signed_url(path, ttl_s)
        return res.get("signedURL") or res.get("signedUrl") if isinstance(res, dict) else None
    except Exception:
        logger.warning("Không tạo được signed URL")
        return None
