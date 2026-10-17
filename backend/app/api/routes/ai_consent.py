"""Đồng ý được ghi bởi backend, không cho client tự sửa timestamp."""
from fastapi import APIRouter
from pydantic import BaseModel
from app.api.routes.assistant_deps import RepoDep
from app.core.errors import AppError
from app.services import ai_policy

router = APIRouter(prefix="/ai/consent", tags=["Đồng ý AI"])


class ConsentIn(BaseModel):
    version: str


def consent_out(repo):
    row = repo.get_consent() or {}
    return {**row, "accepted": row.get("version") == ai_policy.VERSION and bool(row.get("accepted_at"))
            and not row.get("revoked_at"), "required_version": ai_policy.VERSION, "policy_text": ai_policy.TEXT}


@router.get("")
def get(repo: RepoDep):
    return consent_out(repo)


@router.post("")
def accept(body: ConsentIn, repo: RepoDep):
    if body.version != ai_policy.VERSION:
        raise AppError(409, "AI_POLICY_CHANGED", "Chính sách đã cập nhật, vui lòng đọc và đồng ý phiên bản mới.")
    repo.set_consent(body.version, True)
    return consent_out(repo)


@router.delete("")
def revoke(repo: RepoDep):
    repo.set_consent(ai_policy.VERSION, False)
    return consent_out(repo)
