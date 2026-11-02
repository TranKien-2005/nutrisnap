"""GĐ9 Đợt 2: A05, A06, A07, A08, A11, A13. Route kiểm quyền, SQL kiểm lại trong admin_execute_dot2."""
import csv
import io
import logging
import zipfile
from datetime import date, datetime, time, timedelta
from typing import Annotated, Literal
from zoneinfo import ZoneInfo

from fastapi import APIRouter, Depends, Query
from fastapi.responses import Response

from app.api.admin_deps import admin_access, admin_request_rate, require_permission
from app.api.deps import CurrentUser
from app.core.config import get_settings
from app.core.errors import AppError
from app.schemas.admin import Reason
from app.schemas.admin_dot2 import (FeedbackReview, PromptPreview, SettingWrite, SuggestionApprove, SuggestionMerge,
                                    validate_setting)
from app.schemas.support import TicketMessage, TicketStatus, TicketStatusWrite
from app.services import admin_service as service, ai_usage, chat_service, safety
from app.services.admin_import import safe_cell
from app.services.image_service import normalize_image
from app.services.settings_service import invalidate_cache

logger = logging.getLogger(__name__)
router = APIRouter(prefix="/admin", tags=["Admin Đợt 2"],
                   dependencies=[Depends(admin_request_rate), Depends(admin_access)])
IMAGE_URL_TTL_S = 300


def _range(from_: date, to: date) -> dict:
    if to < from_ or (to - from_).days >= 366:
        raise AppError(422, "INVALID_RANGE", "Khoảng ngày tối đa 366 ngày, to >= from")
    zone = ZoneInfo("Asia/Ho_Chi_Minh")
    return {"from": datetime.combine(from_, time.min, zone).isoformat(),
            "to": datetime.combine(to + timedelta(days=1), time.min, zone).isoformat()}


# ---------- A05 ----------
@router.get("/suggestions")
def suggestions(user: Annotated[CurrentUser, Depends(require_permission("suggestions.review"))],
                page_size: int = Query(20, ge=1, le=100), offset: int = Query(0, ge=0, le=1_000_000)):
    return service.rpc(user.id, "suggestions.list", {"page_size": page_size, "offset": offset})


@router.post("/suggestions/{food_id}/approve")
def approve(food_id: int, body: SuggestionApprove,
            user: Annotated[CurrentUser, Depends(require_permission("suggestions.review"))]):
    return service.rpc(user.id, "suggestions.approve", {"id": food_id, **body.model_dump()})


@router.post("/suggestions/{food_id}/reject")
def reject(food_id: int, body: Reason, user: Annotated[CurrentUser, Depends(require_permission("suggestions.review"))]):
    return service.rpc(user.id, "suggestions.reject", {"id": food_id, "reason": body.reason})


@router.post("/suggestions/{food_id}/merge")
def merge(food_id: int, body: SuggestionMerge,
          user: Annotated[CurrentUser, Depends(require_permission("suggestions.review"))]):
    return service.rpc(user.id, "suggestions.merge", {"id": food_id, "target_id": body.target_id})


# ---------- A06 ----------
@router.get("/feedback")
def feedback(user: Annotated[CurrentUser, Depends(require_permission("feedback.review"))],
             status: Literal["pending", "accepted", "rejected"] | None = "pending",
             page_size: int = Query(20, ge=1, le=100), offset: int = Query(0, ge=0, le=1_000_000)):
    return service.rpc(user.id, "feedback.list", {"status": status, "page_size": page_size, "offset": offset})


@router.put("/feedback/{feedback_id}")
def review_feedback(feedback_id: int, body: FeedbackReview,
                    user: Annotated[CurrentUser, Depends(require_permission("feedback.review"))]):
    return service.rpc(user.id, "feedback.review", {"id": feedback_id, **body.model_dump()})


@router.get("/feedback/{feedback_id}/image")
def feedback_image(feedback_id: int, user: Annotated[CurrentUser, Depends(require_permission("feedback.review"))]):
    path = service.rpc(user.id, "feedback.image", {"id": feedback_id})["path"]
    url = ai_usage.signed_url(path, IMAGE_URL_TTL_S)
    if not url:
        raise AppError(503, "IMAGE_UNAVAILABLE", "Không tạo được liên kết ảnh")
    return {"url": url, "expires_in": IMAGE_URL_TTL_S}


@router.get("/feedback/export")
def export_training(user: Annotated[CurrentUser, Depends(require_permission("feedback.export"))]):
    """ZIP nhãn/<id>.jpg. Mã hóa lại ảnh để bỏ EXIF/GPS; tên file không chứa đường dẫn có user_id."""
    rows = service.rpc(user.id, "feedback.export")["items"]
    output = io.BytesIO()
    skipped = 0
    with zipfile.ZipFile(output, "w", zipfile.ZIP_STORED) as archive:
        for row in rows:
            label = "".join(c for c in row["label"] if c.isalnum() or c in " -_").strip() or "khac"
            try:
                raw = ai_usage.download_image(row["path"])
                archive.writestr(f"{label}/{row['id']}.jpg", normalize_image(raw, get_settings().image_max_side).data)
            except Exception as exc:
                skipped += 1
                logger.warning("Bỏ qua ảnh huấn luyện %s: %s", row["id"], type(exc).__name__)
    return Response(output.getvalue(), media_type="application/zip",
                    headers={"Content-Disposition": 'attachment; filename="training.zip"',
                             "X-Skipped-Images": str(skipped)})


# ---------- A07 ----------
@router.get("/ai-usage")
def ai_usage_report(user: Annotated[CurrentUser, Depends(require_permission("ai.read"))],
                    from_: date = Query(alias="from"), to: date = Query()):
    return service.rpc(user.id, "ai.usage", _range(from_, to))


# ---------- A08 ----------
@router.get("/chat/reported")
def chat_reported(user: Annotated[CurrentUser, Depends(require_permission("chat.reported"))],
                  include_reviewed: bool = False, page_size: int = Query(20, ge=1, le=100),
                  offset: int = Query(0, ge=0, le=1_000_000)):
    return service.rpc(user.id, "chat.reported", {"include_reviewed": include_reviewed,
                                                  "page_size": page_size, "offset": offset})


@router.post("/chat/reported/{message_id}/review")
def chat_review(message_id: int, user: Annotated[CurrentUser, Depends(require_permission("chat.reported"))]):
    return service.rpc(user.id, "chat.review", {"id": message_id})


@router.get("/prompts")
def prompts(user: Annotated[CurrentUser, Depends(require_permission("settings.write"))]):
    return service.rpc(user.id, "prompts.list")


@router.post("/prompts/preview")
def prompt_preview(body: PromptPreview, user: Annotated[CurrentUser, Depends(require_permission("settings.write"))]):
    """Xem prompt sẽ gửi cho AI, gồm SECURITY_FRAME cố định. Không lưu, không gọi AI."""
    return {"content": "\n\n".join(p for p in (body.content.strip(), chat_service.SECURITY_FRAME,
                                               safety.MODE_RULES.get(body.mode)) if p),
            "security_frame": chat_service.SECURITY_FRAME}


@router.post("/prompts/{version_id}/restore")
def prompt_restore(version_id: int, user: Annotated[CurrentUser, Depends(require_permission("settings.write"))]):
    return service.rpc(user.id, "prompts.restore", {"id": version_id})


# ---------- A13 ----------
@router.get("/settings")
def settings_list(user: Annotated[CurrentUser, Depends(require_permission("settings.write"))]):
    return service.rpc(user.id, "settings.list")


@router.put("/settings/{key}")
def settings_save(key: str, body: SettingWrite, user: Annotated[CurrentUser, Depends(require_permission("settings.write"))]):
    result = service.rpc(user.id, "settings.save", {"key": key, "value": validate_setting(key, body.value)})
    invalidate_cache()  # Worker này áp dụng ngay; worker khác nhận sau tối đa 60 giây.
    return result


# ---------- A14 ----------
@router.get("/tickets")
def tickets(user: Annotated[CurrentUser, Depends(require_permission("tickets.manage"))],
            status: TicketStatus | None = "open", page_size: int = Query(20, ge=1, le=100),
            offset: int = Query(0, ge=0, le=1_000_000)):
    return service.rpc(user.id, "tickets.list", {"status": status, "page_size": page_size, "offset": offset})


@router.get("/tickets/{ticket_id}")
def ticket_detail(ticket_id: int, user: Annotated[CurrentUser, Depends(require_permission("tickets.manage"))]):
    return service.rpc(user.id, "tickets.detail", {"id": ticket_id})


@router.post("/tickets/{ticket_id}/reply")
def ticket_reply(ticket_id: int, body: TicketMessage,
                 user: Annotated[CurrentUser, Depends(require_permission("tickets.manage"))]):
    return service.rpc(user.id, "tickets.reply", {"id": ticket_id, "content": body.content})


@router.put("/tickets/{ticket_id}/status")
def ticket_status(ticket_id: int, body: TicketStatusWrite,
                  user: Annotated[CurrentUser, Depends(require_permission("tickets.manage"))]):
    return service.rpc(user.id, "tickets.status", {"id": ticket_id, "status": body.status})


# ---------- A11 ----------
@router.get("/reports")
def reports(user: Annotated[CurrentUser, Depends(require_permission("reports.read"))],
            from_: date = Query(alias="from"), to: date = Query(), group: Literal["week", "month"] = "week"):
    return service.rpc(user.id, "reports.summary", {**_range(from_, to), "group": group})


@router.get("/reports/export")
def reports_export(user: Annotated[CurrentUser, Depends(require_permission("reports.read"))],
                   from_: date = Query(alias="from"), to: date = Query(), group: Literal["week", "month"] = "week"):
    data = service.rpc(user.id, "reports.summary", {**_range(from_, to), "group": group})
    output = io.StringIO(newline="")
    writer = csv.writer(output, lineterminator="\r\n")
    writer.writerow(["period", "new_users", "scans", "successful_scans"])
    for row in data["periods"]:
        writer.writerow([safe_cell(row[c]) for c in ("period", "new_users", "scans", "successful_scans")])
    writer.writerow([])
    writer.writerow(["top_food", "count"])
    for row in data["top_foods"]:
        writer.writerow([safe_cell(row["name"]), safe_cell(row["count"])])
    return Response("﻿" + output.getvalue(), media_type="text/csv; charset=utf-8",
                    headers={"Content-Disposition": 'attachment; filename="report.csv"'})
