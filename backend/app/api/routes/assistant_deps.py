"""Dependency dùng chung cho chat / menu / insights: test thay bằng bản giả qua app.dependency_overrides."""
from functools import lru_cache
from typing import Annotated

from fastapi import Depends

from app.api.deps import CurrentUserDep
from app.core.config import Settings, get_settings
from app.services.ai_repo import AiRepo
from app.services.llm import LlmClient


@lru_cache
def get_llm() -> LlmClient:
    return LlmClient(get_settings())


def get_ai_repo(user: CurrentUserDep, settings: Annotated[Settings, Depends(get_settings)]) -> AiRepo:
    return AiRepo(user, settings)


LlmDep = Annotated[LlmClient, Depends(get_llm)]
RepoDep = Annotated[AiRepo, Depends(get_ai_repo)]
SettingsDep = Annotated[Settings, Depends(get_settings)]
EXEMPT_ROLES = {"support", "content_admin", "super_admin"}     # admin chạy bộ đánh giá không bị giới hạn lượt


def require_ai_consent(repo: RepoDep):
    from app.services import ai_policy
    from app.core.errors import AppError
    row = repo.get_consent() or {}
    if row.get("version") != ai_policy.VERSION or not row.get("accepted_at") or row.get("revoked_at"):
        raise AppError(403, "AI_CONSENT_REQUIRED", "Vui lòng đọc và đồng ý chính sách AI trước khi sử dụng.",
                       {"required_version": ai_policy.VERSION})


ConsentDep = Annotated[None, Depends(require_ai_consent)]
