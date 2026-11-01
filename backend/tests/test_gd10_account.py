"""Kiểm thử offline GĐ10; RLS và Storage thật ở tests_live/test_gd10_account_live.py."""
import uuid
from types import SimpleNamespace
from unittest.mock import Mock

from supabase_auth.errors import AuthApiError

from app.api.routes import account
from tests.conftest import make_token


def headers(profiles, role="user"):
    uid = str(uuid.uuid4())
    profiles[uid] = {"role": role, "is_locked": False}
    return uid, {"Authorization": "Bearer " + make_token(uid)}


def admin_db():
    db = Mock()
    db.storage.from_.return_value.list.return_value = []
    return db


def good_password(monkeypatch):
    auth = Mock()
    monkeypatch.setattr(account, "new_auth_client", lambda: auth)
    return auth


def test_delete_requires_auth_and_password(client, profiles):
    assert client.request("DELETE", "/me", json={"password": "x"}).status_code == 401
    _, auth = headers(profiles)
    assert client.request("DELETE", "/me", json={}, headers=auth).status_code == 422


def test_wrong_password_deletes_nothing(client, profiles, monkeypatch):
    _, auth = headers(profiles)
    fake = good_password(monkeypatch)
    fake.auth.sign_in_with_password.side_effect = AuthApiError("sai", 400, "invalid_credentials")
    db = admin_db()
    monkeypatch.setattr(account, "get_admin_client", lambda: db)
    res = client.request("DELETE", "/me", json={"password": "sai"}, headers=auth)
    assert res.status_code == 400 and res.json()["error"]["code"] == "WRONG_PASSWORD"
    db.auth.admin.delete_user.assert_not_called()
    db.storage.from_.assert_not_called()


def test_admin_cannot_self_delete_before_touching_images(client, profiles, monkeypatch):
    _, auth = headers(profiles, "super_admin")
    db = admin_db()
    monkeypatch.setattr(account, "get_admin_client", lambda: db)
    res = client.request("DELETE", "/me", json={"password": "x"}, headers=auth)
    assert res.status_code == 409 and res.json()["error"]["code"] == "ADMIN_ACCOUNT"
    db.storage.from_.assert_not_called()


def test_storage_failure_keeps_account(client, profiles, monkeypatch):
    _, auth = headers(profiles)
    good_password(monkeypatch)
    db = admin_db()
    db.storage.from_.return_value.list.side_effect = RuntimeError("storage")
    monkeypatch.setattr(account, "get_admin_client", lambda: db)
    assert client.request("DELETE", "/me", json={"password": "ok"}, headers=auth).status_code == 503
    db.auth.admin.delete_user.assert_not_called()


def test_delete_removes_nested_images_then_user(client, profiles, monkeypatch):
    uid, auth = headers(profiles)
    good_password(monkeypatch)
    db = admin_db()
    calls = []
    bucket = db.storage.from_.return_value
    tree = {uid: [{"name": "2026", "id": None}, {"name": "a.jpg", "id": "1"}], f"{uid}/2026": [{"name": "b.jpg", "id": "2"}]}
    bucket.list.side_effect = lambda folder, options: tree.get(folder, [])
    bucket.remove.side_effect = lambda paths: calls.append(("remove", tuple(paths)))
    db.auth.admin.delete_user.side_effect = lambda user_id: calls.append(("delete", user_id))
    monkeypatch.setattr(account, "get_admin_client", lambda: db)
    assert client.request("DELETE", "/me", json={"password": "ok"}, headers=auth).status_code == 200
    removed = {p for name, value in calls if name == "remove" for p in value}
    assert removed == {f"{uid}/a.jpg", f"{uid}/2026/b.jpg"}
    assert calls[-1] == ("delete", uid)


def test_export_uses_user_token_and_is_attachment(client, profiles, monkeypatch):
    uid, auth = headers(profiles)
    query = Mock()
    for method in ("table", "select", "order", "range", "eq"):
        getattr(query, method).return_value = query
    query.execute.return_value = SimpleNamespace(data=[{"id": 1, "ghi_chu": "Phở"}])
    tokens = []
    monkeypatch.setattr(account, "get_user_client", lambda token: tokens.append(token) or query)
    res = client.get("/me/export", headers=auth)
    assert res.status_code == 200 and "attachment" in res.headers["content-disposition"]
    body = res.json()
    assert body["user_id"] == uid and set(account.EXPORT_TABLES) <= set(body) and "Phở" in res.text
    assert tokens == [auth["Authorization"].split()[1]]
    query.eq.assert_called_once_with("owner_id", uid)  # Không xuất cả danh mục món chung.


def test_read_unknown_notification_404(client, profiles, monkeypatch):
    _, auth = headers(profiles)
    query = Mock()
    for method in ("table", "update", "eq"):
        getattr(query, method).return_value = query
    query.execute.return_value = SimpleNamespace(data=[])
    monkeypatch.setattr(account, "get_user_client", lambda token: query)
    assert client.post("/notifications/9/read", headers=auth).status_code == 404
