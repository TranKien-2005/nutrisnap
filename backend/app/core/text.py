"""Xử lý chuỗi tiếng Việt: bỏ dấu để tìm kiếm, kiểm tra trùng tên.

Cho kết quả giống hàm public.normalize_text() trong CSDL (unaccent + lower + trim),
để script nhập CSV phát hiện trùng tên đúng như ràng buộc UNIQUE trong CSDL.
"""
import re
import unicodedata

_SPACES = re.compile(r"\s+")


def normalize_text(text: str | None) -> str:
    """'  Phở  Bò Đặc Biệt ' -> 'pho bo dac biet'."""
    if not text:
        return ""
    # Chữ đ/Đ là ký tự riêng, KHÔNG phải d + dấu, nên NFD không tách được -> thay tay
    text = text.replace("đ", "d").replace("Đ", "D")
    # NFD tách "ở" thành "o" + dấu móc + dấu hỏi; bỏ các ký tự dấu (loại Mn)
    decomposed = unicodedata.normalize("NFD", text)
    no_marks = "".join(ch for ch in decomposed if unicodedata.category(ch) != "Mn")
    return _SPACES.sub(" ", no_marks).strip().lower()


def slugify(text: str) -> str:
    """'Bún bò Huế' -> 'bun-bo-hue' (dùng gợi ý cột code)."""
    return re.sub(r"[^a-z0-9]+", "-", normalize_text(text)).strip("-")
