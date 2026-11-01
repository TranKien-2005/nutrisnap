"""Hai loại kết nối tới Supabase:

1. admin client  - dùng khóa SECRET, BỎ QUA RLS. Chỉ dùng cho việc hệ thống / admin:
   đọc vai trò người dùng, ghi ai_requests, audit_logs, thao tác trang quản trị.
2. user client   - dùng khóa PUBLISHABLE + token của chính người dùng, nên RLS VẪN ÁP DỤNG.
   Dùng cho mọi thao tác trên dữ liệu cá nhân (bữa ăn, hồ sơ...). Dù code backend có lỗi
   quên lọc user_id, CSDL vẫn không trả dữ liệu của người khác (phòng thủ nhiều lớp).
"""
from functools import lru_cache
from typing import Callable, TypeVar

import httpx
from supabase import Client, ClientOptions, create_client

from app.core.config import get_settings

T = TypeVar("T")


def retry_stale_connection(call: Callable[[], T]) -> T:
    """Gọi lại MỘT lần khi Supabase đã đóng kết nối dùng chung lúc rảnh (Server disconnected).

    Chỉ dùng cho lệnh đọc hoặc bộ đếm tần suất: lệnh ghi dữ liệu có thể đã được xử lý nên không tự gửi lại.
    """
    try:
        return call()
    except httpx.RemoteProtocolError:
        return call()


@lru_cache
def get_admin_client() -> Client:
    s = get_settings()
    return create_client(
        s.supabase_url,
        s.supabase_secret_key.get_secret_value(),
        options=ClientOptions(auto_refresh_token=False, persist_session=False),
    )


def new_auth_client() -> Client:
    """Client mới (khóa publishable) cho các thao tác Auth: đăng ký, đăng nhập, làm mới token.

    Tạo mới mỗi lần vì client của supabase-py tự lưu phiên đăng nhập bên trong; dùng chung
    giữa nhiều người dùng sẽ lẫn phiên của nhau.
    """
    s = get_settings()
    return create_client(
        s.supabase_url,
        s.supabase_publishable_key.get_secret_value(),
        options=ClientOptions(auto_refresh_token=False, persist_session=False),
    )


def get_user_client(access_token: str) -> Client:
    """Tạo client mới cho từng request (mỗi request một token khác nhau)."""
    s = get_settings()
    client = create_client(
        s.supabase_url,
        s.supabase_publishable_key.get_secret_value(),
        options=ClientOptions(auto_refresh_token=False, persist_session=False),
    )
    client.postgrest.auth(access_token)   # PostgREST nhận JWT này -> auth.uid() = người dùng
    return client
