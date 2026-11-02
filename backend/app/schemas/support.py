"""Dữ liệu vào của chức năng hỗ trợ (U20, A14)."""
from typing import Annotated, Literal

from pydantic import BaseModel, StringConstraints

Message = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=2000)]
TicketStatus = Literal["open", "in_progress", "done"]


class TicketCreate(BaseModel):
    # data_export / data_deletion đã có chức năng tự phục vụ ở màn Cài đặt (U21).
    type: Literal["bug", "feedback"]
    content: Annotated[str, StringConstraints(strip_whitespace=True, min_length=5, max_length=2000)]


class TicketMessage(BaseModel):
    content: Message


class TicketStatusWrite(BaseModel):
    status: TicketStatus
