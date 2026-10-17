"""Chatbot tư vấn dinh dưỡng (U15). Logic ở app/services/chat_service.py; an toàn ở app/services/safety.py."""
from typing import Annotated

from fastapi import APIRouter, Path, Query, Response, status

from app.api.deps import CurrentUserDep
from app.api.routes.assistant_deps import ConsentDep, EXEMPT_ROLES, LlmDep, RepoDep, SettingsDep
from app.core.errors import AppError
from app.schemas.assistant import ChatHistory, ChatIn, ChatMessageOut, ChatReply, ReportIn
from app.services import assistant_contract, idempotency
from app.services import chat_service
from app.services import settings_service as cfg

router = APIRouter(prefix="/chat", tags=["Chatbot"])


@router.post("", response_model=ChatReply, summary="Gửi tin nhắn cho trợ lý dinh dưỡng (U15)")
def send(body: ChatIn, user: CurrentUserDep, repo: RepoDep, llm: LlmDep, settings: SettingsDep, consent: ConsentDep):
    def work():
        turn, saved, limit, used = chat_service.answer(repo, llm, settings, body.message, exempt=user.role in EXEMPT_ROLES)
        return ChatReply(user_message=ChatMessageOut(**assistant_contract.message_out(saved["user"])),
                         reply=ChatMessageOut(**assistant_contract.message_out(saved["assistant"])),
                         safety_mode=turn.mode, used_ai=turn.used_ai, limit=limit, remaining=max(0, limit-used),
                         support=turn.support)
    return idempotency.execute(repo, "chat", body.client_message_id, {"message": body.message}, work)



@router.get("/history", response_model=ChatHistory, summary="Lịch sử chat (mới nhất trước, phân trang theo before_id)")
def history(repo: RepoDep,
            before_id: Annotated[int | None, Query(ge=1, description="Lấy các tin cũ hơn tin này")] = None,
            limit: Annotated[int, Query(ge=1, le=100)] = 30):
    rows = repo.history_page(before_id, limit + 1)
    page = rows[:limit]
    day_limit, used = chat_service.chat_limits(repo)
    return ChatHistory(messages=[ChatMessageOut(**assistant_contract.message_out(r)) for r in page], has_more=len(rows) > limit,
                       next_before_id=page[-1]["id"] if len(rows) > limit else None,
                       limit=day_limit, remaining=max(0, day_limit - used),
                       enabled=cfg.get_bool("chatbot_enabled", True), max_chars=assistant_contract.max_chars())


@router.delete("/history", status_code=status.HTTP_204_NO_CONTENT, summary="Xóa toàn bộ lịch sử chat của mình")
def clear(repo: RepoDep):
    repo.delete_history()
    return Response(status_code=status.HTTP_204_NO_CONTENT)


@router.post("/{message_id}/report", response_model=ChatMessageOut, summary="Báo cáo một tin nhắn (admin xem ở A08)")
def report(body: ReportIn, repo: RepoDep, message_id: Annotated[int, Path(ge=1)]):
    row = repo.report_message(message_id, (body.reason or "").strip() or None)
    if row is None:   # không có HOẶC của người khác (RLS ẩn) -> cùng một lỗi
        raise AppError(404, "MESSAGE_NOT_FOUND", "Không tìm thấy tin nhắn")
    return ChatMessageOut(**assistant_contract.message_out(row))
