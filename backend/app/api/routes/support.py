"""U20: người dùng gửi yêu cầu hỗ trợ và trao đổi với admin. Đọc ghi bằng token người dùng nên RLS chỉ cho thấy yêu cầu của họ."""
from fastapi import APIRouter, Query

from app.api.deps import CurrentUserDep
from app.core.errors import AppError
from app.core.supabase_client import get_user_client
from app.schemas.support import TicketCreate, TicketMessage
from app.services import admin_service

router = APIRouter(prefix="/support", tags=["Hỗ trợ"])

TICKET_COLUMNS = "id, type, content, status, created_at, resolved_at"


def _ticket(db, ticket_id: int) -> dict:
    rows = db.table("support_tickets").select(TICKET_COLUMNS).eq("id", ticket_id).limit(1).execute().data
    if not rows:
        raise AppError(404, "NOT_FOUND", "Không tìm thấy yêu cầu hỗ trợ")
    return rows[0]


@router.get("/tickets", summary="Yêu cầu hỗ trợ của tôi")
def tickets(user: CurrentUserDep, limit: int = Query(50, ge=1, le=100), offset: int = Query(0, ge=0, le=100000)):
    rows = (get_user_client(user.access_token).table("support_tickets").select(TICKET_COLUMNS)
            .in_("type", ["bug", "feedback"]).order("created_at", desc=True)
            .range(offset, offset + limit - 1).execute().data)
    return {"items": rows}


@router.post("/tickets", status_code=201, summary="Tạo yêu cầu hỗ trợ")
def create_ticket(body: TicketCreate, user: CurrentUserDep):
    admin_service.check_rate("support-ticket:" + user.id, 5, 3600)
    rows = (get_user_client(user.access_token).table("support_tickets")
            .insert({"user_id": user.id, "type": body.type, "content": body.content}).execute().data)
    return rows[0]


@router.get("/tickets/{ticket_id}", summary="Chi tiết và các tin trao đổi")
def ticket_detail(ticket_id: int, user: CurrentUserDep):
    db = get_user_client(user.access_token)
    ticket = _ticket(db, ticket_id)
    messages = (db.table("support_messages").select("id, sender, content, created_at")
                .eq("ticket_id", ticket_id).order("created_at").order("id").execute().data)
    return {**ticket, "messages": messages}


@router.post("/tickets/{ticket_id}/messages", status_code=201, summary="Gửi thêm tin vào yêu cầu")
def send_message(ticket_id: int, body: TicketMessage, user: CurrentUserDep):
    admin_service.check_rate("support-message:" + user.id, 30, 3600)
    db = get_user_client(user.access_token)
    if _ticket(db, ticket_id)["status"] == "done":
        raise AppError(409, "TICKET_CLOSED", "Yêu cầu này đã đóng, hãy tạo yêu cầu mới")
    rows = (db.table("support_messages")
            .insert({"ticket_id": ticket_id, "sender": "user", "sender_id": user.id, "content": body.content}).execute().data)
    return rows[0]
