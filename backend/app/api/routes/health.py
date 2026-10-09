"""Kiểm tra sức khỏe dịch vụ: Render dùng /health để biết app đã sẵn sàng."""
import logging
import time
from datetime import datetime, timezone
from typing import Annotated

from fastapi import APIRouter, Depends, Query
from fastapi.responses import JSONResponse

from app.core.config import Settings, get_settings
from app.core.supabase_client import get_admin_client

router = APIRouter(tags=["Health"])
logger = logging.getLogger(__name__)


@router.get("/health", summary="Kiểm tra dịch vụ còn sống")
def health(
    settings: Annotated[Settings, Depends(get_settings)],
    deep: Annotated[bool, Query(description="true: kiểm tra thêm kết nối CSDL Supabase")] = False,
):
    body = {
        "status": "ok",
        "service": settings.app_name,
        "version": settings.app_version,
        "env": settings.app_env,
        "time": datetime.now(timezone.utc).isoformat(),
    }
    if not deep:
        return body

    # Kiểm tra sâu: đọc 1 dòng app_settings. Gọi định kỳ cũng giúp dự án Supabase
    # gói free không bị tạm dừng vì "không hoạt động".
    started = time.perf_counter()
    try:
        get_admin_client().table("app_settings").select("key").limit(1).execute()
        body["database"] = {"status": "ok", "latency_ms": round((time.perf_counter() - started) * 1000)}
        # Tên mô hình AI đang dùng (không phải bí mật) + đã có khóa hay chưa (không lộ giá trị khóa)
        body["ai"] = {"model": settings.gemini_model, "key_configured": settings.gemini_api_key is not None}
        return body
    except Exception as exc:
        logger.warning("Health check CSDL lỗi: %s", exc)
        body["status"] = "degraded"
        body["database"] = {"status": "error"}
        return JSONResponse(body, status_code=503)
