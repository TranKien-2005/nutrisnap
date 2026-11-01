"""Supabase đóng kết nối dùng chung lúc rảnh: lệnh đọc được gọi lại một lần, không trả 503 oan."""
import httpx
import pytest

from app.core.supabase_client import retry_stale_connection


def _flaky(failures):
    calls = []

    def call():
        calls.append(1)
        if len(calls) <= failures:
            raise httpx.RemoteProtocolError("Server disconnected")
        return "ok"
    return call, calls


def test_retries_once_after_server_disconnected():
    call, calls = _flaky(1)
    assert retry_stale_connection(call) == "ok"
    assert len(calls) == 2


def test_second_disconnect_is_raised_not_looped():
    call, calls = _flaky(2)
    with pytest.raises(httpx.RemoteProtocolError):
        retry_stale_connection(call)
    assert len(calls) == 2


def test_other_errors_are_not_retried():
    calls = []

    def call():
        calls.append(1)
        raise httpx.ReadTimeout("timeout")
    with pytest.raises(httpx.ReadTimeout):
        retry_stale_connection(call)
    assert len(calls) == 1
