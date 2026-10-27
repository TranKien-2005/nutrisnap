"""Kiểm thử TÍCH HỢP với Supabase thật (RLS, trigger, Storage): chạy app FastAPI thật với .env thật.

Tách khỏi tests/ vì tests/conftest.py đặt biến môi trường giả. Chỉ chạy khi đặt RUN_LIVE_TESTS=1:
    $env:RUN_LIVE_TESTS=1; .venv\\Scripts\\python -m pytest tests_live -v
Tạo 2 tài khoản tạm (@nutrisnap.test), xóa sạch (cả ảnh Storage) khi chạy xong.
"""
import os
import secrets
import uuid

import pytest

# Không đặt RUN_LIVE_TESTS=1 thì bỏ qua toàn bộ thư mục (không gọi Supabase thật ngoài ý muốn)
if os.environ.get("RUN_LIVE_TESTS") != "1":
    collect_ignore_glob = ["test_*.py"]

from fastapi.testclient import TestClient  # noqa: E402

from app.core.supabase_client import get_admin_client  # noqa: E402
if os.environ.get("RUN_LIVE_TESTS") == "1":
    from app.main import app  # noqa: E402

BUCKET = "meal-images"


class LiveUser:
    def __init__(self, client: TestClient, tag: str):
        self.email = f"gd6-{tag}-{uuid.uuid4().hex[:8]}@nutrisnap.test"
        self.password = "Gd6!" + secrets.token_urlsafe(12)
        admin = get_admin_client()
        self.id = admin.auth.admin.create_user(
            {"email": self.email, "password": self.password, "email_confirm": True}).user.id
        r = client.post("/auth/login", json={"email": self.email, "password": self.password})
        if r.status_code != 200:
            admin.auth.admin.delete_user(self.id)
            raise AssertionError(r.text)
        self.headers = {"Authorization": f"Bearer {r.json()['access_token']}"}

    def cleanup(self):
        admin = get_admin_client()
        st = admin.storage.from_(BUCKET)
        files = []
        for y in st.list(self.id) or []:
            for m in st.list(f"{self.id}/{y['name']}") or []:
                files += [f"{self.id}/{y['name']}/{m['name']}/{f['name']}"
                          for f in st.list(f"{self.id}/{y['name']}/{m['name']}") or []]
        if files:
            st.remove(files)
        admin.auth.admin.delete_user(self.id)   # profiles, meals, foods riêng... xóa theo ON DELETE CASCADE


@pytest.fixture(scope="session")
def client():
    return TestClient(app)


@pytest.fixture(scope="session")
def users(client):
    made = []
    try:
        made.append(LiveUser(client, "a"))
        made.append(LiveUser(client, "b"))
        yield made[0], made[1]
    finally:   # lỗi giữa chừng (ví dụ Supabase giới hạn đăng nhập) vẫn xóa tài khoản đã tạo
        for u in made:
            u.cleanup()
