"""Cộng đồng phía người dùng: gọi community_user() bằng TOKEN NGƯỜI DÙNG (auth.uid() trong SQL quyết định danh tính),
lưu ảnh vào bucket private community-images và trả signed URL ngắn hạn cho app.
"""
import logging
import uuid
from datetime import datetime
from zoneinfo import ZoneInfo

import httpx
from postgrest.exceptions import APIError

from app.core.config import get_settings
from app.core.errors import AppError
from app.core.supabase_client import get_admin_client, get_user_client
from app.services import ai_usage, avatar_service
from app.services.community_moderation import BUCKET, remove_images
from app.services.image_service import normalize_image

logger = logging.getLogger(__name__)

MAX_IMAGES = 4
MAX_IMAGE_BYTES = 5 * 1024 * 1024
IMAGE_SIDE = 1280
URL_TTL_S = 3600
MEAL_LABELS = {"breakfast": "Bữa sáng", "lunch": "Bữa trưa", "dinner": "Bữa tối", "snack": "Bữa phụ"}


def call(token: str, op: str, payload: dict | None = None):
    try:
        data = get_user_client(token).rpc("community_user", {"p_op": op, "p_payload": payload or {}}).execute().data
    except APIError as exc:
        logger.warning("community_user lỗi: op=%s sqlstate=%s", op, exc.code)
        if exc.code in ("22P02", "22023", "22007", "22008"):
            raise AppError(422, "INVALID_DATA", "Dữ liệu không hợp lệ") from exc
        if exc.code == "23514":
            raise AppError(422, "INVALID_DATA", "Nội dung vượt giới hạn cho phép") from exc
        raise AppError(503, "COMMUNITY_UNAVAILABLE", "Cộng đồng tạm thời không phản hồi, vui lòng thử lại") from exc
    except httpx.HTTPError as exc:
        raise AppError(503, "COMMUNITY_UNAVAILABLE", "Không kết nối được cơ sở dữ liệu") from exc
    if isinstance(data, dict) and data.get("error"):
        e = data["error"]
        raise AppError(e["status"], e["code"], e["message"])
    return data


# ---------- Ảnh ----------
def owns(user_id: str, path: str) -> bool:
    folder, _, name = (path or "").partition("/")
    return folder == user_id and bool(name) and "/" not in name and ".." not in name


def store_image(user_id: str, raw: bytes) -> tuple[str, bytes]:
    """Kiểm tra định dạng bằng nội dung, xoay đúng chiều, thu nhỏ, mã hóa lại JPEG (xóa EXIF/GPS) rồi lưu."""
    if len(raw) > MAX_IMAGE_BYTES:
        raise AppError(413, "IMAGE_TOO_LARGE", "Mỗi ảnh tối đa 5 MB")
    data = normalize_image(raw, IMAGE_SIDE).data
    path = f"{user_id}/{uuid.uuid4().hex}.jpg"
    try:
        get_admin_client().storage.from_(BUCKET).upload(path, data, {"content-type": "image/jpeg", "upsert": "false"})
    except Exception as exc:
        raise AppError(503, "STORAGE_UNAVAILABLE", "Không lưu được ảnh, vui lòng thử lại") from exc
    return path, data


def copy_meal_photo(user_id: str, meal_path: str) -> tuple[str, bytes]:
    raw = ai_usage.download_image(meal_path)
    return store_image(user_id, raw)


def _sign(bucket: str, paths: list[str]) -> dict[str, str]:
    paths = sorted({p for p in paths if p})
    if not paths:
        return {}
    try:
        rows = get_admin_client().storage.from_(bucket).create_signed_urls(paths, URL_TTL_S)
        return {r["path"]: r["signedURL"] for r in rows if r.get("signedURL") and not r.get("error")}
    except Exception as exc:
        logger.warning("Không ký được URL ảnh %s: %s", bucket, type(exc).__name__)
        return {}


def decorate(items: list[dict]) -> list[dict]:
    """Thay đường dẫn ảnh bằng {path, url}. Ảnh đại diện chỉ ký khi nằm đúng thư mục của tác giả."""
    images, avatars = [], []
    for it in items:
        images += it.get("images") or []
        images += (it.get("edit") or {}).get("images") or []
        if avatar_service.belongs_to(it.get("author_id") or "", it.get("author_avatar")):
            avatars.append(it["author_avatar"])
    img_urls, avatar_urls = _sign(BUCKET, images), _sign(avatar_service.BUCKET, avatars)
    for it in items:
        it["images"] = [{"path": p, "url": img_urls.get(p)} for p in it.get("images") or []]
        if it.get("edit"):
            it["edit"]["images"] = [{"path": p, "url": img_urls.get(p)} for p in it["edit"].get("images") or []]
        it["author_avatar"] = avatar_urls.get(it.get("author_avatar") or "")
    return items


def avatar_url(user_id: str, path: str | None) -> str | None:
    if not avatar_service.belongs_to(user_id, path):
        return None
    return _sign(avatar_service.BUCKET, [path]).get(path)


def sign_admin(paths: list[str]) -> dict[str, str]:
    return _sign(BUCKET, paths)


# ---------- Chia sẻ bữa ăn ----------
def meal_snapshot(token: str, user_id: str, meal_id: int, fields: set[str]) -> tuple[dict, str | None]:
    """Đọc bữa bằng token người dùng (RLS: chỉ bữa của chính họ) và chỉ giữ các thông tin người dùng chọn.
    Bản chụp lưu vào bài lúc đăng; sửa nhật ký sau đó không làm bài đổi theo."""
    rows = (get_user_client(token).table("meals")
            .select("id, meal_type, eaten_at, image_path, total_kcal, total_protein, total_carb, total_fat, "
                    "meal_items(id, name_snapshot, grams, kcal)")
            .eq("id", meal_id).limit(1).execute().data)
    if not rows:
        raise AppError(404, "MEAL_NOT_FOUND", "Không tìm thấy bữa ăn trong nhật ký của bạn")
    m = rows[0]
    eaten = datetime.fromisoformat(m["eaten_at"].replace("Z", "+00:00")).astimezone(ZoneInfo("Asia/Ho_Chi_Minh"))
    snap: dict = {"meal_type": m["meal_type"], "label": MEAL_LABELS.get(m["meal_type"], "Bữa ăn"),
                  "date": eaten.date().isoformat()}
    items = sorted(m.get("meal_items") or [], key=lambda i: i["id"])
    if "items" in fields:
        snap["items"] = [{"name": i["name_snapshot"], **({"grams": float(i["grams"])} if "grams" in fields else {})}
                         for i in items[:15]]
    if "kcal" in fields:
        snap["kcal"] = round(float(m["total_kcal"]))
    if "macros" in fields:
        snap.update(protein=round(float(m["total_protein"]), 1), carb=round(float(m["total_carb"]), 1),
                    fat=round(float(m["total_fat"]), 1))
    photo = m.get("image_path") if "photo" in fields and owns_meal_path(user_id, m.get("image_path")) else None
    return snap, photo


def owns_meal_path(user_id: str, path: str | None) -> bool:
    return bool(path) and path.split("/", 1)[0] == user_id and ".." not in path


def meal_photo_url(path: str | None) -> str | None:
    return ai_usage.signed_url(path, 600) if path else None


def cleanup(paths: list[str]) -> None:
    remove_images(paths)

