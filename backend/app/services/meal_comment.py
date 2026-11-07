"""Lời bình sau bữa (Phần 2): một câu ngắn Gemini viết kèm trong CÙNG lượt nhận diện ảnh (không tốn thêm lượt).

Lời bình chỉ để vui, nên lọc chặt: câu nào nói về calo, cân nặng, ăn kiêng, bệnh / thuốc, hoặc có từ phán xét
thì bỏ hẳn (trả None) thay vì cố sửa. Không bao giờ thưởng / chê theo lượng ăn (cùng nguyên tắc với huy hiệu GĐ10).
"""
import re

from app.core.text import normalize_text
from app.services.safety import judgmental_words

VOICES = {
    "friend": "Giọng lời bình: bạn thân, xưng \"mình\", gọi \"bạn\", vui vẻ tự nhiên.",
    "grandma": "Giọng lời bình: bà nội hiền hậu, xưng \"bà\", gọi \"cháu\", ấm áp.",
    "chef": "Giọng lời bình: đầu bếp sành ăn, nói gọn, khen món đúng điệu, mẹo ăn cho ngon.",
}
DEFAULT_VOICE = "friend"
MAX_CHARS = 160
MAX_DINERS = 12

# So trên chuỗi đã bỏ dấu, theo ranh giới từ (tránh "gay" khớp nhầm trong "ngay")
_BANNED = re.compile(
    r"\b(calo|calori|calories|kcal|kg|kilo|can nang|giam can|tang can|beo phi|beo len|map|gay di|an kieng|"
    r"nhin an|an it|an nhieu qua|an qua nhieu|thua can|vong eo|dang nguoi|bac si|benh|thuoc|detox|"
    r"tieu duong|huyet ap|cholesterol)\b"
)
_SPACES = re.compile(r"\s+")


def voice_line(voice: str | None) -> str:
    return VOICES.get(voice or DEFAULT_VOICE, VOICES[DEFAULT_VOICE])


def sanitize_comment(text: str | None) -> str | None:
    """Câu dùng được để hiện trên thẻ kết quả, hoặc None nếu rỗng / vi phạm."""
    if not text:
        return None
    t = _SPACES.sub(" ", text).strip().strip('"“”').strip()
    if not t:
        return None
    if len(t) > MAX_CHARS:                    # quá dài: cắt ở dấu câu gần nhất, không có thì bỏ
        cut = max(t.rfind(p, 0, MAX_CHARS) for p in ".!?")
        if cut < 20:
            return None
        t = t[:cut + 1]
    if judgmental_words(t) or _BANNED.search(normalize_text(t)):
        return None
    return t


def clamp_diners(value: float | None) -> int | None:
    """Số người ăn AI đoán theo số chén / bộ đũa: 1..12, không hợp lệ thì None (app hỏi người dùng)."""
    if value is None:
        return None
    try:
        n = round(float(value))
    except (TypeError, ValueError):
        return None
    return n if 1 <= n <= MAX_DINERS else None
