"""Kiểm thử /auth/* và /me với Supabase giả lập."""
import uuid
from types import SimpleNamespace

import pytest
from supabase_auth.errors import AuthApiError

from app.api.routes import auth as auth_route
from app.api.routes import me as me_route
from app.core.validators import password_problems
from tests.conftest import make_token

GOOD_PW = "MatKhau@123"


def session(uid="u1"):
    return SimpleNamespace(access_token="acc", refresh_token="ref", expires_in=3600)


def user(uid="u1", email="a@test.local"):
    return SimpleNamespace(id=uid, email=email)


class FakeAuth:
    """Giả lập client.auth của supabase-py. Gán raise_on[tên hàm] = lỗi để mô phỏng thất bại."""

    def __init__(self):
        self.calls = []
        self.raise_on = {}
        self.no_session = False
        self.admin = SimpleNamespace(update_user_by_id=self._update, sign_out=self._sign_out)

    def _maybe_raise(self, name):
        if name in self.raise_on:
            raise self.raise_on[name]

    def sign_up(self, creds):
        self.calls.append(("sign_up", creds)); self._maybe_raise("sign_up")
        return SimpleNamespace(session=None if self.no_session else session(), user=user())

    def sign_in_with_password(self, creds):
        self.calls.append(("sign_in", creds)); self._maybe_raise("sign_in")
        return SimpleNamespace(session=session(), user=user())

    def refresh_session(self, token):
        self.calls.append(("refresh", token)); self._maybe_raise("refresh")
        return SimpleNamespace(session=session(), user=user())

    def reset_password_for_email(self, email):
        self.calls.append(("forgot", email)); self._maybe_raise("forgot")

    def verify_otp(self, params):
        self.calls.append(("verify", params)); self._maybe_raise("verify")
        return SimpleNamespace(session=session(), user=user())

    def _update(self, uid, attrs):
        self.calls.append(("update_user", uid, attrs)); self._maybe_raise("update_user")

    def _sign_out(self, jwt, scope):
        self.calls.append(("admin_sign_out", scope))


def api_error(code, status=400):
    return AuthApiError("msg", status, code)


@pytest.fixture
def fake_auth(monkeypatch):
    fa = FakeAuth()
    client = SimpleNamespace(auth=fa)
    monkeypatch.setattr(auth_route, "new_auth_client", lambda: client)
    monkeypatch.setattr(auth_route, "get_admin_client", lambda: client)
    monkeypatch.setattr(auth_route, "profile_completed_for", lambda uid: False)
    monkeypatch.setattr(auth_route, "load_profile", lambda uid: {"role": "user", "is_locked": False})
    return fa


# ---------- Mật khẩu ----------
@pytest.mark.parametrize("pw, ok", [
    ("MatKhau@123", True), ("matkhau@123", False), ("MATKHAU@123", False),
    ("MatKhau@abc", False), ("MatKhau123", False), ("Mk@1", False),
])
def test_password_policy(pw, ok):
    assert (password_problems(pw) == []) is ok


# ---------- Đăng ký ----------
def test_register_success_returns_tokens(client, fake_auth):
    r = client.post("/auth/register", json={"email": " A@Test.Local ", "password": GOOD_PW, "accepted_terms": True})
    assert r.status_code == 201
    body = r.json()
    assert body["requires_email_confirmation"] is False
    assert body["session"]["access_token"] == "acc" and body["session"]["profile_completed"] is False
    creds = fake_auth.calls[0][1]
    assert creds["email"] == "a@test.local"                         # chuẩn hóa email
    assert creds["options"]["data"]["accepted_terms"] == "true"    # trigger đọc để lưu consent


def test_register_requires_email_confirmation(client, fake_auth):
    fake_auth.no_session = True
    body = client.post("/auth/register", json={"email": "a@b.vn", "password": GOOD_PW, "accepted_terms": True}).json()
    assert body == {"requires_email_confirmation": True, "session": None}


@pytest.mark.parametrize("payload, field", [
    ({"email": "khong-hop-le", "password": GOOD_PW, "accepted_terms": True}, "email"),
    ({"email": "a@b.vn", "password": "yeu", "accepted_terms": True}, "password"),
    ({"email": "a@b.vn", "password": GOOD_PW, "accepted_terms": False}, "accepted_terms"),
])
def test_register_validation(client, fake_auth, payload, field):
    r = client.post("/auth/register", json=payload)
    assert r.status_code == 422
    assert field in r.json()["error"]["details"][0]["field"]
    assert fake_auth.calls == []                                   # không gọi Supabase khi dữ liệu sai


def test_register_email_taken(client, fake_auth):
    fake_auth.raise_on["sign_up"] = api_error("user_already_exists", 422)
    r = client.post("/auth/register", json={"email": "a@b.vn", "password": GOOD_PW, "accepted_terms": True})
    assert r.status_code == 409 and r.json()["error"]["code"] == "EMAIL_TAKEN"


# ---------- Đăng nhập ----------
def test_login_success(client, fake_auth):
    r = client.post("/auth/login", json={"email": "a@b.vn", "password": "bat-ky"})
    assert r.status_code == 200 and r.json()["refresh_token"] == "ref"


def test_login_wrong_password(client, fake_auth):
    fake_auth.raise_on["sign_in"] = api_error("invalid_credentials")
    r = client.post("/auth/login", json={"email": "a@b.vn", "password": "sai"})
    assert r.status_code == 401
    assert r.json()["error"] == {**r.json()["error"], "code": "INVALID_CREDENTIALS",
                                 "message": "Email hoặc mật khẩu không đúng"}


def test_login_rate_limited(client, fake_auth):
    fake_auth.raise_on["sign_in"] = api_error("over_request_rate_limit", 429)
    assert client.post("/auth/login", json={"email": "a@b.vn", "password": "x"}).json()["error"]["code"] == "RATE_LIMITED"


def test_login_locked_account(client, fake_auth, monkeypatch):
    monkeypatch.setattr(auth_route, "load_profile", lambda uid: {"is_locked": True, "locked_reason": "spam"})
    r = client.post("/auth/login", json={"email": "a@b.vn", "password": "x"})
    assert r.status_code == 403 and r.json()["error"]["code"] == "ACCOUNT_LOCKED"


def test_login_supabase_down(client, fake_auth):
    fake_auth.raise_on["sign_in"] = api_error("unexpected_failure", 500)
    assert client.post("/auth/login", json={"email": "a@b.vn", "password": "x"}).status_code == 503


# ---------- Refresh ----------
def test_refresh_ok_and_invalid(client, fake_auth):
    assert client.post("/auth/refresh", json={"refresh_token": "r"}).status_code == 200
    fake_auth.raise_on["refresh"] = api_error("refresh_token_not_found")
    r = client.post("/auth/refresh", json={"refresh_token": "r"})
    assert r.status_code == 401 and r.json()["error"]["code"] == "REFRESH_INVALID"


# ---------- Quên / đặt lại mật khẩu ----------
def test_forgot_does_not_reveal_unknown_email(client, fake_auth):
    fake_auth.raise_on["forgot"] = api_error("user_not_found")
    r = client.post("/auth/forgot", json={"email": "khongco@b.vn"})
    assert r.status_code == 200 and "Nếu email đã đăng ký" in r.json()["message"]


def test_reset_with_valid_code_updates_password(client, fake_auth):
    r = client.post("/auth/reset", json={"email": "a@b.vn", "code": "123456", "new_password": GOOD_PW})
    assert r.status_code == 200
    assert ("update_user", "u1", {"password": GOOD_PW}) in fake_auth.calls


def test_reset_with_bad_code(client, fake_auth):
    fake_auth.raise_on["verify"] = api_error("otp_expired", 403)
    r = client.post("/auth/reset", json={"email": "a@b.vn", "code": "000000", "new_password": GOOD_PW})
    assert r.status_code == 400 and r.json()["error"]["code"] == "INVALID_CODE"
    assert client.post("/auth/reset", json={"email": "a@b.vn", "code": "12ab", "new_password": GOOD_PW}).status_code == 422


# ---------- Cần đăng nhập ----------
@pytest.fixture
def user_headers(profiles):
    uid = str(uuid.uuid4())
    profiles[uid] = {"role": "user", "is_locked": False}
    return uid, {"Authorization": f"Bearer {make_token(uid)}"}


def test_change_password(client, fake_auth, user_headers):
    uid, headers = user_headers
    r = client.post("/auth/change-password", json={"current_password": "Cu@12345", "new_password": GOOD_PW},
                    headers=headers)
    assert r.status_code == 200 and ("update_user", uid, {"password": GOOD_PW}) in fake_auth.calls


def test_change_password_wrong_current(client, fake_auth, user_headers):
    fake_auth.raise_on["sign_in"] = api_error("invalid_credentials")
    r = client.post("/auth/change-password", json={"current_password": "sai", "new_password": GOOD_PW},
                    headers=user_headers[1])
    assert r.status_code == 400 and r.json()["error"]["code"] == "WRONG_PASSWORD"


def test_logout_requires_login_and_revokes(client, fake_auth, user_headers):
    assert client.post("/auth/logout").status_code == 401
    assert client.post("/auth/logout", headers=user_headers[1]).status_code == 200
    assert ("admin_sign_out", "local") in fake_auth.calls


# ---------- /me ----------
class FakeTable:
    def __init__(self, store, name):
        self.store, self.name, self.op, self.payload = store, name, "select", None

    def select(self, *a, **k): self.op = "select"; return self
    def update(self, data): self.op, self.payload = "update", data; return self
    def insert(self, data): self.op, self.payload = "insert", data; return self
    def eq(self, *a): return self
    def limit(self, *a): return self

    def execute(self):
        rows = self.store[self.name]
        if self.op == "update":
            self.store.setdefault("updates", []).append((self.name, self.payload))
            if self.name == "goals":
                for g in rows:
                    g.update(self.payload)
                return SimpleNamespace(data=rows)
            rows[0].update(self.payload)
            return SimpleNamespace(data=rows)
        if self.op == "insert":
            rows.append({"id": len(rows) + 1, **self.payload})
            return SimpleNamespace(data=[rows[-1]])
        if self.name == "goals":
            return SimpleNamespace(data=[g for g in rows if g.get("is_active")])
        return SimpleNamespace(data=rows)


@pytest.fixture
def fake_me_db(monkeypatch):
    store = {"profiles": [{"display_name": "A", "gender": "male", "birth_date": "2001-03-15", "height_cm": 170,
                           "weight_kg": 65, "activity_level": "moderate", "allergies": [], "health_flags": []}],
             "goals": []}
    db = SimpleNamespace(table=lambda name: FakeTable(store, name))
    monkeypatch.setattr(me_route, "get_user_client", lambda token: db)
    monkeypatch.setattr(me_route, "min_kcal_for", lambda gender: 1500.0)
    return store


GOAL = {"goal_type": "lose", "target_weight_kg": 60, "pace_kg_per_week": 0.5, "bmr": 1592.5, "tdee": 2468.4,
        "daily_kcal": 1918, "protein_g": 144, "carb_g": 192, "fat_g": 64, "water_ml": 2300}


def test_me_not_completed_until_goal_set(client, user_headers, fake_me_db):
    body = client.get("/me", headers=user_headers[1]).json()
    assert body["profile_completed"] is False and body["goal"] is None
    r = client.put("/me/goal", json=GOAL, headers=user_headers[1])
    assert r.status_code == 200
    assert r.json()["profile_completed"] is True and r.json()["goal"]["daily_kcal"] == 1918


def test_set_goal_keeps_history(client, user_headers, fake_me_db):
    client.put("/me/goal", json=GOAL, headers=user_headers[1])
    client.put("/me/goal", json={**GOAL, "goal_type": "maintain", "daily_kcal": 2468}, headers=user_headers[1])
    goals = fake_me_db["goals"]
    assert len(goals) == 2 and [g["is_active"] for g in goals] == [False, True]


def test_update_me_only_sends_given_fields(client, user_headers, fake_me_db):
    r = client.put("/me", json={"weight_kg": 64.5}, headers=user_headers[1])
    assert r.status_code == 200 and r.json()["profile"]["weight_kg"] == 64.5
    assert fake_me_db["updates"] == [("profiles", {"weight_kg": 64.5})]


@pytest.mark.parametrize("payload", [{"height_cm": 90}, {"weight_kg": 400}, {"birth_date": "2020-01-01"},
                                     {"activity_level": "lazy"}, {"health_flags": ["sick"]}])
def test_update_me_validation(client, user_headers, fake_me_db, payload):
    assert client.put("/me", json=payload, headers=user_headers[1]).status_code == 422


def test_goal_safety_rules(client, user_headers, fake_me_db):
    h = user_headers[1]
    r = client.put("/me/goal", json={**GOAL, "daily_kcal": 1200}, headers=h)
    assert r.status_code == 422 and r.json()["error"]["code"] == "KCAL_TOO_LOW"
    r = client.put("/me/goal", json={**GOAL, "target_weight_kg": 70}, headers=h)
    assert r.status_code == 422                                     # giảm cân mà mục tiêu > hiện tại
    fake_me_db["profiles"][0]["health_flags"] = ["pregnant"]
    r = client.put("/me/goal", json=GOAL, headers=h)
    assert r.status_code == 422 and r.json()["error"]["code"] == "GOAL_NOT_ALLOWED"
    fake_me_db["profiles"][0].update(health_flags=[], birth_date="2012-01-01")
    assert client.put("/me/goal", json=GOAL, headers=h).json()["error"]["code"] == "GOAL_NOT_ALLOWED"


def test_register_without_name_lets_trigger_use_email_prefix(client, fake_auth):
    client.post("/auth/register", json={"email": "an@b.vn", "password": GOOD_PW, "accepted_terms": True})
    data = fake_auth.calls[0][1]["options"]["data"]
    assert "display_name" not in data            # không gửi chuỗi rỗng
    client.post("/auth/register", json={"email": "an@b.vn", "password": GOOD_PW, "accepted_terms": True,
                                        "display_name": "  Minh "})
    assert fake_auth.calls[1][1]["options"]["data"]["display_name"] == "Minh"
