"""Khung router /admin: mọi endpoint ở đây bắt buộc vai trò admin (kiểm tra ở backend,
không chỉ ẩn nút trên giao diện). Các chức năng A01-A14 thêm vào từ GĐ9."""
from typing import Annotated

from fastapi import APIRouter, Depends

from app.api.deps import ADMIN_ROLES, CurrentUser, require_roles

# dependencies ở cấp router: áp dụng cho TẤT CẢ endpoint bên dưới, không thể quên
router = APIRouter(prefix="/admin", tags=["Admin"], dependencies=[Depends(require_roles(*ADMIN_ROLES))])


@router.get("/ping", summary="Kiểm tra quyền admin")
def admin_ping(user: Annotated[CurrentUser, Depends(require_roles(*ADMIN_ROLES))]):
    return {"ok": True, "admin_id": user.id, "role": user.role}


@router.get("/super-ping", summary="Kiểm tra quyền super_admin")
def super_admin_ping(user: Annotated[CurrentUser, Depends(require_roles("super_admin"))]):
    return {"ok": True, "admin_id": user.id, "role": user.role}
