"""Gọi Gemini sinh VĂN BẢN / JSON cho chatbot (U15), thực đơn (U16), nhận xét (U17).

Dùng chung cách phân loại lỗi và thử lại của GĐ5 (gemini_service._classify):
- 429 / RESOURCE_EXHAUSTED, 5xx, mất kết nối: thử lại, chờ tăng dần 1 s, 2 s, 4 s (+ ngẫu nhiên);
- tổng thời gian có giới hạn (không treo request quá ~50 s, Render cắt ở 100 s);
- 401/403/404 (khóa sai, tên mô hình hết hạn): không thử lại.

Theo tài liệu Interactions API (ai.google.dev/api/interactions-api, đọc 10/10/2026), đã gọi thử thật:
- `system_instruction` (chuỗi) TÁCH RIÊNG khỏi `input` -> chỉ thị hệ thống không nằm chung với dữ liệu người dùng;
- `generation_config`: max_output_tokens, temperature, thinking_level ("minimal" cho nhanh, tiết kiệm token);
- `store=False`: không lưu hội thoại phía Google để truy xuất lại (vẫn là gói free: nội dung có thể được
  dùng cải thiện sản phẩm, nên KHÔNG gửi thông tin định danh, xem chat_service.ALLOWED_CONTEXT_FIELDS).
"""
import json
import logging
import random
import time
from dataclasses import dataclass

from app.core.config import Settings
from app.services.gemini_service import GeminiFailure, _classify

logger = logging.getLogger(__name__)


@dataclass
class LlmResult:
    text: str
    model: str
    latency_ms: int
    attempts: int
    input_tokens: int | None = None
    output_tokens: int | None = None

    def json(self) -> dict:
        return json.loads(self.text)


class LlmClient:
    """Bọc client Gemini. Test thay bằng bản giả có cùng phương thức generate()."""

    def __init__(self, settings: Settings, client=None):
        self.settings = settings
        self._client = client

    @property
    def model(self) -> str:
        return self.settings.gemini_model

    @property
    def client(self):
        if self._client is None:
            if self.settings.gemini_api_key is None:
                raise GeminiFailure("error", "AI_NOT_CONFIGURED", 503, "Chức năng AI chưa được cấu hình",
                                    "GEMINI_API_KEY trống")
            from google import genai
            self._client = genai.Client(api_key=self.settings.gemini_api_key.get_secret_value())
        return self._client

    def generate(self, *, system: str, input_text: str, max_output_tokens: int = 800,
                 temperature: float = 0.4, json_schema: dict | None = None) -> LlmResult:
        s = self.settings
        started = time.monotonic()
        kwargs = {
            "model": s.gemini_model,
            "system_instruction": system,
            "input": input_text,
            "generation_config": {"max_output_tokens": max_output_tokens, "temperature": temperature,
                                  "thinking_level": "minimal"},
            "store": False,
        }
        if json_schema:
            kwargs["response_format"] = {"type": "text", "mime_type": "application/json", "schema": json_schema}

        attempt, last = 0, None
        while attempt < s.gemini_max_attempts:
            attempt += 1
            remaining = s.gemini_total_budget_s - (time.monotonic() - started)
            if remaining <= 2:
                break
            try:
                resp = self.client.interactions.create(**kwargs, timeout=min(s.gemini_timeout_s, remaining))
                text = (getattr(resp, "output_text", None) or "").strip()
                if not text:
                    last = GeminiFailure("error", "AI_BAD_RESPONSE", 502, "AI không trả lời, vui lòng thử lại",
                                         "empty_output")
                    continue
                usage = getattr(resp, "usage", None)
                return LlmResult(text, s.gemini_model, _ms(started), attempt,
                                 getattr(usage, "total_input_tokens", None), getattr(usage, "total_output_tokens", None))
            except GeminiFailure:
                raise
            except Exception as exc:
                last, retryable = _classify(exc)
                logger.warning("Gọi Gemini (văn bản) lỗi (lần %s/%s): %s", attempt, s.gemini_max_attempts, last.detail)
                if not retryable:
                    break
                delay = min(2 ** (attempt - 1), 8) + random.uniform(0, 0.5)
                if time.monotonic() - started + delay >= s.gemini_total_budget_s:
                    break
                time.sleep(delay)

        failure = last or GeminiFailure("error", "AI_TIMEOUT", 504, "AI phản hồi quá lâu, vui lòng thử lại",
                                        "budget_exceeded")
        failure.latency_ms, failure.attempts = _ms(started), attempt
        raise failure


def _ms(started: float) -> int:
    return int((time.monotonic() - started) * 1000)
