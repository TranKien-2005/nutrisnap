"""Gọi Gemini nhận diện món ăn (mục 5.2, 5.5 của tài liệu kế hoạch).

Dựa trên tài liệu chính thức (đọc ngày 09/10/2026):
- SDK `google-genai`, API `client.interactions.create` (ai.google.dev/gemini-api/docs/image-understanding)
- Ảnh gửi dạng {"type": "image", "data": base64, "mime_type": "image/jpeg"}, tổng request < 20 MB
- Ép JSON theo schema: response_format = {"type": "text", "mime_type": "application/json", "schema": ...}
  (ai.google.dev/gemini-api/docs/structured-output)
- Hạn mức gói free tính theo DỰ ÁN, xem tại aistudio.google.com/rate-limit; vượt hạn mức trả 429
  (ai.google.dev/gemini-api/docs/rate-limits)

Riêng tư: chỉ gửi ẢNH + PROMPT cố định, không gửi tên, email, user_id hay bất kỳ thông tin định danh nào.
"""
import base64
import logging
import random
import time
from dataclasses import dataclass, field

from pydantic import BaseModel, Field, ValidationError

from app.core.config import Settings
from app.core.errors import AppError
from app.services.meal_comment import voice_line

logger = logging.getLogger(__name__)

# Prompt mục 5.2 (bổ sung: tên món theo cách gọi phổ biến ở Việt Nam để dễ khớp bảng foods).
# Phần 2 (07/11/2026): ước lượng phần NHÌN THẤY, lấy chén / đũa / đĩa làm thước đo, đánh dấu món dùng chung,
# đoán số người ăn, và một câu lời bình (giọng nói ghép thêm ở cuối, xem meal_comment.VOICES).
PROMPT = """Bạn là hệ thống nhận diện món ăn cho ứng dụng dinh dưỡng.
Phân tích ảnh và trả về JSON đúng cấu trúc đã cho, không thêm chữ nào khác.
Quy tắc:
- Tách từng món riêng nếu có nhiều món trên đĩa / bàn (ví dụ cơm tấm và chén canh là 2 món).
- name_vi: tên món bằng tiếng Việt theo cách gọi phổ biến (ví dụ "Phở bò", "Cơm tấm sườn", "Bánh mì thịt").
- Món có tên phổ biến thì giữ 1 mục. Món tự nấu, không có tên phổ biến thì mỗi thành phần nhìn thấy là 1 mục riêng,
  không gộp vào một tên dài (ví dụ tô mì trứng nấu nước xương heo với cà rốt là 3 mục: "Mì trứng", "Nước xương heo", "Cà rốt").
- estimated_grams: khối lượng (gam) của PHẦN NHÌN THẤY trong ảnh, không dùng khẩu phần chuẩn; món nước có tên phổ biến thì tính cả nước dùng.
- Ước lượng kích thước bằng vật quen thuộc trong ảnh: chén cơm Việt Nam miệng khoảng 11–12 cm, đôi đũa dài khoảng 24 cm,
  muỗng canh khoảng 14 cm, đĩa ăn cơm khoảng 20–24 cm, tô phở khoảng 18–20 cm.
- shared: true nếu món đặt chung giữa mâm / bàn cho nhiều người gắp (đĩa rau, nồi canh, đĩa thịt, lẩu);
  false nếu là phần riêng của một người (chén cơm, tô phở, đĩa cơm tấm, ly nước).
- diners: số người ăn ước lượng theo số chén / bát riêng và bộ đũa nhìn thấy; chỉ có một phần riêng thì 1; không đoán được thì bỏ trống.
- confidence: từ 0 đến 1; không chắc thì hạ confidence, không bịa món.
- comment: MỘT câu tiếng Việt (tối đa 25 từ) nhận xét vui, cụ thể về bữa ăn trong ảnh (món gì, cách ăn, vùng miền, có rau...).
  Không nhắc calo, cân nặng, giảm cân, ăn ít / ăn nhiều, không chê, không khuyên về bệnh hay thuốc.
- Nếu ảnh không phải đồ ăn / đồ uống: is_food = false, items rỗng, không có comment."""


class AiItem(BaseModel):
    name_vi: str = Field(min_length=1, max_length=120)
    name_en: str | None = Field(None, max_length=120)
    estimated_grams: float = Field(gt=0, le=3000)
    confidence: float = Field(ge=0, le=1)
    notes: str | None = Field(None, max_length=300)
    shared: bool = False                     # món dùng chung giữa mâm (Phần 2)


class AiResult(BaseModel):
    is_food: bool
    items: list[AiItem] = Field(default_factory=list, max_length=15)
    # Không giới hạn cứng ở đây (sai một trường phụ không được làm hỏng cả lượt nhận diện): lọc ở meal_comment
    comment: str | None = None
    diners: float | None = None


# JSON Schema gửi cho Gemini (ép đúng cấu trúc ngay từ phía mô hình)
RESPONSE_SCHEMA = {
    "type": "object",
    "properties": {
        "is_food": {"type": "boolean"},
        "items": {
            "type": "array",
            "items": {
                "type": "object",
                "properties": {
                    "name_vi": {"type": "string"},
                    "name_en": {"type": "string"},
                    "estimated_grams": {"type": "number"},
                    "confidence": {"type": "number"},
                    "notes": {"type": "string"},
                    "shared": {"type": "boolean"},
                },
                "required": ["name_vi", "estimated_grams", "confidence"],
            },
        },
        "diners": {"type": "integer"},
        "comment": {"type": "string"},
    },
    "required": ["is_food", "items"],
}


@dataclass
class RecognitionOutcome:
    result: AiResult
    model: str
    attempts: int
    latency_ms: int


@dataclass
class GeminiFailure(Exception):
    """Lỗi đã phân loại để ghi ai_requests và trả về app."""
    status: str            # 'quota' | 'error'  (khớp CHECK của ai_requests.status)
    code: str              # mã lỗi trả cho app
    http_status: int
    message: str
    detail: str = ""       # ghi vào ai_requests.error (không chứa khóa, không chứa ảnh)
    latency_ms: int = 0
    attempts: int = 0
    extra: dict = field(default_factory=dict)

    def to_app_error(self) -> AppError:
        return AppError(self.http_status, self.code, self.message)


class GeminiRecognizer:
    """Bọc client Gemini. Tách thành lớp để test thay bằng bản giả (dependency override)."""

    def __init__(self, settings: Settings, client=None):
        self.settings = settings
        self._client = client

    @property
    def client(self):
        if self._client is None:
            if self.settings.gemini_api_key is None:
                raise GeminiFailure("error", "AI_NOT_CONFIGURED", 503,
                                    "Chức năng nhận diện chưa được cấu hình", "GEMINI_API_KEY trống")
            from google import genai
            self._client = genai.Client(api_key=self.settings.gemini_api_key.get_secret_value())
        return self._client

    def recognize(self, jpeg: bytes, voice: str | None = None) -> RecognitionOutcome:
        s = self.settings
        started = time.monotonic()
        request_input = [
            {"type": "text", "text": PROMPT + "\n" + voice_line(voice)},
            {"type": "image", "data": base64.b64encode(jpeg).decode("ascii"), "mime_type": "image/jpeg"},
        ]
        attempt, bad_json_retried = 0, False
        last: GeminiFailure | None = None

        while attempt < s.gemini_max_attempts:
            attempt += 1
            remaining = s.gemini_total_budget_s - (time.monotonic() - started)
            if remaining <= 2:
                break
            try:
                resp = self.client.interactions.create(
                    model=s.gemini_model,
                    input=request_input,
                    response_format={"type": "text", "mime_type": "application/json", "schema": RESPONSE_SCHEMA},
                    timeout=min(s.gemini_timeout_s, remaining),
                )
                text = getattr(resp, "output_text", None) or ""
                try:
                    result = AiResult.model_validate_json(text)
                except ValidationError as exc:
                    # JSON hỏng / sai cấu trúc: thử lại đúng 1 lần (không tính vào lượt retry vì quá tải)
                    logger.warning("Gemini trả JSON không hợp lệ (lần %s): %s", attempt, exc.errors()[:2])
                    last = GeminiFailure("error", "AI_BAD_RESPONSE", 502,
                                         "AI trả kết quả không đọc được, vui lòng thử lại",
                                         f"invalid_json: {str(exc)[:200]}")
                    if bad_json_retried:
                        break
                    bad_json_retried = True
                    attempt -= 1
                    continue
                if not result.is_food:
                    result.items = []
                    result.comment = None
                return RecognitionOutcome(result, s.gemini_model, attempt, _ms(started))
            except GeminiFailure:
                raise
            except Exception as exc:  # lỗi của SDK (HTTP status) hoặc mạng
                last, retryable = _classify(exc)
                logger.warning("Gọi Gemini lỗi (lần %s/%s): %s", attempt, s.gemini_max_attempts, last.detail)
                if not retryable:
                    break
                # Độ trễ tăng dần + ngẫu nhiên (1 s, 2 s, 4 s...) để không dồn dập khi bị giới hạn
                delay = min(2 ** (attempt - 1), 8) + random.uniform(0, 0.5)
                if time.monotonic() - started + delay >= s.gemini_total_budget_s:
                    break
                time.sleep(delay)

        failure = last or GeminiFailure("error", "AI_TIMEOUT", 504, "AI phản hồi quá lâu, vui lòng thử lại",
                                        "budget_exceeded")
        failure.latency_ms, failure.attempts = _ms(started), attempt
        raise failure


def _classify(exc: Exception) -> tuple[GeminiFailure, bool]:
    """Phân loại lỗi: (lỗi, có nên thử lại không). Không đưa nội dung request vào chi tiết lỗi."""
    status = getattr(exc, "status_code", None)
    name = type(exc).__name__
    text = str(exc)
    if status == 429 or "RESOURCE_EXHAUSTED" in text:
        return GeminiFailure("quota", "AI_QUOTA_EXCEEDED", 503,
                             "Hệ thống AI đang quá tải, vui lòng thử lại sau ít phút hoặc nhập món thủ công",
                             f"429 {name}"), True
    if isinstance(status, int) and status >= 500:
        return GeminiFailure("error", "AI_UNAVAILABLE", 503,
                             "Dịch vụ AI tạm thời gián đoạn, vui lòng thử lại", f"{status} {name}"), True
    if status is None and ("Timeout" in name or "Connection" in name or isinstance(exc, (TimeoutError, OSError))):
        return GeminiFailure("error", "AI_TIMEOUT", 504, "AI phản hồi quá lâu, vui lòng thử lại", name), True
    if status in (401, 403):
        return GeminiFailure("error", "AI_NOT_CONFIGURED", 503, "Chức năng nhận diện đang bảo trì",
                             f"{status} {name} (khóa API sai / bị thu hồi)"), False
    if status == 404:
        return GeminiFailure("error", "AI_NOT_CONFIGURED", 503, "Chức năng nhận diện đang bảo trì",
                             f"404 {name} (tên mô hình GEMINI_MODEL không còn dùng được)"), False
    return GeminiFailure("error", "AI_ERROR", 502, "Nhận diện thất bại, vui lòng thử lại",
                         f"{status} {name}: {text[:150]}"), False


def _ms(started: float) -> int:
    return int((time.monotonic() - started) * 1000)
