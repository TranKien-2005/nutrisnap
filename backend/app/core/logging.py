"""Cấu hình logging: một dòng / sự kiện, kèm request_id để lần theo một request."""
import logging
import re
import sys
from contextvars import ContextVar

# request_id của request đang xử lý (mỗi request một giá trị, an toàn khi chạy song song)
request_id_ctx: ContextVar[str] = ContextVar("request_id", default="-")

# Che token / khóa nếu lỡ bị đưa vào log (Bearer eyJ..., sb_secret_..., sb_publishable_...)
_SECRET_PATTERN = re.compile(r"(Bearer\s+)[\w\-.]+|(sb_(?:secret|publishable)_)\w+|(eyJ[\w\-]+\.[\w\-]+\.)[\w\-]+")


def _redact(text: str) -> str:
    return _SECRET_PATTERN.sub(lambda m: (m.group(1) or m.group(2) or m.group(3) or "") + "***", text)


class RequestContextFilter(logging.Filter):
    def filter(self, record: logging.LogRecord) -> bool:
        record.request_id = request_id_ctx.get()
        record.msg = _redact(str(record.msg))
        return True


def setup_logging(level: str = "INFO") -> None:
    # Console Windows mặc định không phải UTF-8 -> log tiếng Việt bị lỗi mã hóa
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    handler = logging.StreamHandler(sys.stdout)
    handler.addFilter(RequestContextFilter())
    handler.setFormatter(logging.Formatter(
        "%(asctime)s %(levelname)s [%(request_id)s] %(name)s: %(message)s"
    ))
    root = logging.getLogger()
    root.handlers = [handler]
    root.setLevel(level.upper())
    # Tắt log truy cập mặc định của uvicorn, vì middleware đã log mỗi request
    logging.getLogger("uvicorn.access").disabled = True
    # httpx log cả URL request tới Supabase ở mức INFO, hạ xuống WARNING cho gọn
    logging.getLogger("httpx").setLevel(logging.WARNING)
