"""Ảnh đại diện (U05): lưu trong bucket private avatars/<user_id>/, app xem qua signed URL."""
import io
import logging
import uuid

from PIL import Image, ImageOps

from app.core.config import get_settings
from app.core.supabase_client import get_admin_client
from app.services.image_service import JPEG_QUALITY, normalize_image

logger = logging.getLogger(__name__)

BUCKET = "avatars"
AVATAR_SIDE = 512


def prepare(raw: bytes) -> bytes:
    """Kiểm tra nội dung ảnh, xóa EXIF (normalize_image), rồi cắt vuông giữa ảnh."""
    normalized = normalize_image(raw, get_settings().image_max_side)
    with Image.open(io.BytesIO(normalized.data)) as img:
        square = ImageOps.fit(img, (AVATAR_SIDE, AVATAR_SIDE), Image.Resampling.LANCZOS)
        out = io.BytesIO()
        square.save(out, "JPEG", quality=JPEG_QUALITY, optimize=True)
        return out.getvalue()


def new_path(user_id: str) -> str:
    return f"{user_id}/{uuid.uuid4().hex}.jpg"


def belongs_to(user_id: str, path: str | None) -> bool:
    """Signed URL tạo bằng khóa secret nên không tin giá trị trong hồ sơ: chỉ nhận đúng tệp trong thư mục của người đó."""
    if not path:
        return False
    folder, _, name = path.partition("/")
    return folder == user_id and bool(name) and "/" not in name and ".." not in name


def upload(path: str, data: bytes) -> None:
    get_admin_client().storage.from_(BUCKET).upload(path, data, {"content-type": "image/jpeg", "upsert": "false"})


def remove(user_id: str, path: str | None) -> None:
    if not belongs_to(user_id, path):
        return
    try:
        get_admin_client().storage.from_(BUCKET).remove([path])
    except Exception as exc:
        logger.warning("Không xóa được ảnh đại diện: type=%s", type(exc).__name__)


def signed_url(user_id: str, path: str | None) -> str | None:
    if not belongs_to(user_id, path):
        return None
    try:
        res = get_admin_client().storage.from_(BUCKET).create_signed_url(path, get_settings().signed_url_ttl_s)
        return res.get("signedURL") or res.get("signedUrl") if isinstance(res, dict) else None
    except Exception as exc:
        logger.warning("Không tạo được link ảnh đại diện: type=%s", type(exc).__name__)
        return None
