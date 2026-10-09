"""Kiểm tra và chuẩn hóa ảnh tải lên (U06, BR15).

- Nhận diện định dạng bằng NỘI DUNG file (Pillow đọc chữ ký đầu file), không tin phần mở rộng
  hay Content-Type do client gửi: file .jpg thực chất là .exe sẽ bị từ chối.
- Chỉ nhận JPEG / PNG / WebP; chặn "bom giải nén" (ảnh khai báo kích thước khổng lồ).
- Xoay đúng chiều theo EXIF, thu nhỏ cạnh dài <= 1024 px, mã hóa lại JPEG 80%.
  Mã hóa lại cũng XÓA TOÀN BỘ EXIF (gồm tọa độ GPS, tên máy) -> không lộ vị trí người dùng.
Xử lý nhẹ (vài chục ms với ảnh 1024 px), phù hợp máy chủ Render gói free.
"""
import io
from dataclasses import dataclass

from PIL import Image, ImageOps, UnidentifiedImageError

from app.core.errors import AppError

ALLOWED_FORMATS = {"JPEG", "PNG", "WEBP"}
MAX_PIXELS = 40_000_000           # ~ ảnh 8000 x 5000; lớn hơn coi là bất thường
JPEG_QUALITY = 80

Image.MAX_IMAGE_PIXELS = MAX_PIXELS   # Pillow tự cảnh báo / chặn bom giải nén


@dataclass(frozen=True)
class NormalizedImage:
    data: bytes          # JPEG đã chuẩn hóa
    width: int
    height: int
    original_format: str


def normalize_image(raw: bytes, max_side: int) -> NormalizedImage:
    if not raw:
        raise AppError(422, "INVALID_IMAGE", "Không nhận được ảnh")
    try:
        with Image.open(io.BytesIO(raw)) as probe:
            fmt = probe.format
            probe.verify()                       # phát hiện file hỏng / bị cắt
        if fmt not in ALLOWED_FORMATS:
            raise AppError(415, "UNSUPPORTED_IMAGE", "Chỉ hỗ trợ ảnh JPEG, PNG hoặc WebP")
        with Image.open(io.BytesIO(raw)) as img:  # verify() làm ảnh không dùng được nữa -> mở lại
            if img.width * img.height > MAX_PIXELS:
                raise AppError(422, "INVALID_IMAGE", "Ảnh có kích thước quá lớn")
            img = ImageOps.exif_transpose(img)    # ảnh chụp dọc từ điện thoại không bị xoay ngang
            if img.mode not in ("RGB", "L"):
                img = img.convert("RGB")          # PNG trong suốt / WebP RGBA -> RGB cho JPEG
            img.thumbnail((max_side, max_side), Image.Resampling.LANCZOS)
            out = io.BytesIO()
            img.save(out, "JPEG", quality=JPEG_QUALITY, optimize=True)   # không truyền exif -> EXIF bị bỏ
            return NormalizedImage(out.getvalue(), img.width, img.height, fmt)
    except AppError:
        raise
    except (UnidentifiedImageError, Image.DecompressionBombError, OSError, ValueError):
        raise AppError(415, "UNSUPPORTED_IMAGE", "File không phải ảnh hợp lệ (chỉ nhận JPEG, PNG, WebP)")
