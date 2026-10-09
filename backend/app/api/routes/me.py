"""Endpoint mẫu cho người dùng đã đăng nhập (đầy đủ GET/PUT /me làm ở GĐ4).

Đọc hồ sơ bằng USER client (token của người dùng) -> RLS áp dụng: dù truyền id nào,
CSDL cũng chỉ trả hồ sơ của chính người gọi.
"""
from fastapi import APIRouter

from app.api.deps import CurrentUserDep
from app.core.errors import AppError
from app.core.supabase_client import get_user_client

router = APIRouter(prefix="/me", tags=["Hồ sơ"])


@router.get("", summary="Thông tin người dùng hiện tại")
def get_me(user: CurrentUserDep):
    res = get_user_client(user.access_token).table("profiles").select("*").limit(1).execute()
    if not res.data:
        raise AppError(404, "PROFILE_NOT_FOUND", "Chưa có hồ sơ")
    return {"id": user.id, "email": user.email, "role": user.role, "profile": res.data[0]}
