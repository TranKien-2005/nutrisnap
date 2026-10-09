"""Kiểm thử khung backend: /health, xác thực JWT, phân quyền admin, định dạng lỗi."""
import uuid

import jwt
from cryptography.hazmat.primitives.asymmetric import ec

from tests.conftest import make_token


def auth(token):
    return {"Authorization": f"Bearer {token}"}


# ---------- /health ----------
def test_health_ok(client):
    r = client.get("/health")
    assert r.status_code == 200
    assert r.json()["status"] == "ok"
    assert "X-Request-ID" in r.headers


def test_swagger_available(client):
    assert client.get("/docs").status_code == 200
    paths = client.get("/openapi.json").json()["paths"]
    assert {"/health", "/me", "/admin/ping"} <= set(paths)


# ---------- Xác thực ----------
def test_missing_token(client):
    r = client.get("/admin/ping")
    assert r.status_code == 401
    assert r.json()["error"]["code"] == "MISSING_TOKEN"


def test_expired_token_has_specific_code(client, profiles):
    r = client.get("/admin/ping", headers=auth(make_token(exp_in=-120)))
    assert r.status_code == 401
    assert r.json()["error"]["code"] == "TOKEN_EXPIRED"     # app dựa vào mã này để gọi refresh


def test_wrong_audience_rejected(client):
    r = client.get("/admin/ping", headers=auth(make_token(aud="other")))
    assert r.json()["error"]["code"] == "INVALID_TOKEN"


def test_wrong_issuer_rejected(client):
    r = client.get("/admin/ping", headers=auth(make_token(iss="https://evil.supabase.co/auth/v1")))
    assert r.json()["error"]["code"] == "INVALID_TOKEN"


def test_token_signed_by_other_key_rejected(client):
    other_key = ec.generate_private_key(ec.SECP256R1())
    r = client.get("/admin/ping", headers=auth(make_token(key=other_key)))
    assert r.status_code == 401


def test_alg_none_rejected(client):
    token = jwt.encode({"sub": "x", "aud": "authenticated"}, None, algorithm="none")
    r = client.get("/admin/ping", headers=auth(token))
    assert r.status_code == 401


def test_hs256_rejected_when_no_legacy_secret(client):
    token = make_token(key="guessed-secret", alg="HS256")
    assert client.get("/admin/ping", headers=auth(token)).status_code == 401


def test_anon_role_token_rejected(client):
    r = client.get("/admin/ping", headers=auth(make_token(role="anon")))
    assert r.status_code == 401


# ---------- Phân quyền ----------
def test_normal_user_cannot_call_admin(client, profiles):
    uid = str(uuid.uuid4())
    profiles[uid] = {"role": "user", "is_locked": False}
    r = client.get("/admin/ping", headers=auth(make_token(uid)))
    assert r.status_code == 403
    assert r.json()["error"]["code"] == "ADMIN_REQUIRED"


def test_admin_can_call_admin(client, profiles):
    uid = str(uuid.uuid4())
    profiles[uid] = {"role": "content_admin", "is_locked": False}
    r = client.get("/admin/ping", headers=auth(make_token(uid)))
    assert r.status_code == 200
    assert r.json()["role"] == "content_admin"


def test_content_admin_cannot_call_super_admin_endpoint(client, profiles):
    uid = str(uuid.uuid4())
    profiles[uid] = {"role": "content_admin", "is_locked": False}
    assert client.get("/admin/super-ping", headers=auth(make_token(uid))).status_code == 403


def test_locked_account_rejected(client, profiles):
    uid = str(uuid.uuid4())
    profiles[uid] = {"role": "super_admin", "is_locked": True, "locked_reason": "vi phạm"}
    r = client.get("/admin/ping", headers=auth(make_token(uid)))
    assert r.status_code == 403
    assert r.json()["error"]["code"] == "ACCOUNT_LOCKED"


def test_deleted_account_rejected(client, profiles):
    r = client.get("/admin/ping", headers=auth(make_token(str(uuid.uuid4()))))
    assert r.status_code == 401
    assert r.json()["error"]["code"] == "ACCOUNT_NOT_FOUND"


# ---------- Định dạng lỗi, CORS ----------
def test_not_found_uses_unified_format(client):
    body = client.get("/khong-ton-tai").json()
    assert body["error"]["code"] == "NOT_FOUND"
    assert body["error"]["request_id"]


def test_cors_allows_admin_origin_only(client):
    ok = client.options("/health", headers={"Origin": "http://localhost:5173",
                                            "Access-Control-Request-Method": "GET"})
    assert ok.headers.get("access-control-allow-origin") == "http://localhost:5173"
    bad = client.options("/health", headers={"Origin": "https://evil.example",
                                             "Access-Control-Request-Method": "GET"})
    assert "access-control-allow-origin" not in bad.headers
