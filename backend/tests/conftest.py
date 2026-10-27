"""Cấu hình chung cho test: biến môi trường giả, khóa ký JWT giả lập Supabase."""
import os
import time
import uuid

import jwt
import pytest
from cryptography.hazmat.primitives.asymmetric import ec

# Đặt biến môi trường TRƯỚC khi import app (Settings đọc lúc khởi tạo)
os.environ.update({
    "APP_ENV": "local",
    "SUPABASE_URL": "https://test-project.supabase.co",
    "SUPABASE_PUBLISHABLE_KEY": "sb_publishable_test",
    "SUPABASE_SECRET_KEY": "sb_secret_test",
    "SUPABASE_JWT_SECRET": "",
    "CORS_ORIGINS": "http://localhost:5173",
})

from fastapi.testclient import TestClient  # noqa: E402

from app.api import deps  # noqa: E402
from app.core import security  # noqa: E402
from app.main import app  # noqa: E402

ISSUER = "https://test-project.supabase.co/auth/v1"
KID = "test-key-1"
PRIVATE_KEY = ec.generate_private_key(ec.SECP256R1())   # cặp khóa ES256 giống Supabase


class FakeJWKClient:
    """Thay PyJWKClient: trả khóa công khai của cặp khóa test thay vì gọi mạng."""

    def get_signing_key_from_jwt(self, token):
        if jwt.get_unverified_header(token).get("kid") != KID:
            raise jwt.PyJWKClientError("Unable to find a signing key that matches")
        return type("Key", (), {"key": PRIVATE_KEY.public_key()})()


def make_token(sub=None, *, exp_in=3600, aud="authenticated", iss=ISSUER, role="authenticated",
               key=PRIVATE_KEY, kid=KID, alg="ES256"):
    now = int(time.time())
    payload = {"sub": sub or str(uuid.uuid4()), "aud": aud, "iss": iss, "role": role,
               "email": "a@test.local", "iat": now, "exp": now + exp_in}
    return jwt.encode(payload, key, algorithm=alg, headers={"kid": kid})


@pytest.fixture
def profiles(monkeypatch):
    """Giả lập bảng profiles: dict user_id -> {role, is_locked, locked_reason}."""
    data: dict[str, dict] = {}
    monkeypatch.setattr(deps, "load_profile", lambda uid: data.get(uid))
    return data


@pytest.fixture
def client(monkeypatch):
    # IO admin được thay riêng; test Supabase thật nằm trong tests_live/.
    from app.services import admin_service
    monkeypatch.setattr(admin_service, "audit_event", lambda *a, **kw: None)
    monkeypatch.setattr(admin_service, "check_rate", lambda *a, **kw: None)
    monkeypatch.setattr(admin_service, "session_allowed", lambda *a, **kw: True)
    monkeypatch.setattr(security, "_jwks_client", lambda url: FakeJWKClient())
    return TestClient(app)
