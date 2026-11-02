"""Kiểm thử offline chức năng hỗ trợ; quyền SQL thật ở supabase/tests/support_test.sql."""
import uuid
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import Mock

import pytest

from app.api.routes import support
from app.services import admin_service as service
from tests.conftest import make_token

SQL = (Path(__file__).resolve().parents[2] / "supabase/14_support.sql").read_text(encoding="utf-8")


def headers(profiles, role="user"):
    uid = str(uuid.uuid4())
    profiles[uid] = {"role": role, "is_locked": False}
    return uid, {"Authorization": "Bearer " + make_token(uid)}


class Query:
    def __init__(self, db, table):
        self.db, self.table_name = db, table
        self.payload = None

    def select(self, *a, **k): return self
    def eq(self, *a): return self
    def in_(self, *a): return self
    def order(self, *a, **k): return self
    def limit(self, *a): return self
    def range(self, *a): return self

    def insert(self, payload):
        self.payload = payload
        self.db.inserts.append((self.table_name, payload))
        return self

    def execute(self):
        if self.payload is not None:
            return SimpleNamespace(data=[{"id": 1, **self.payload}])
        return SimpleNamespace(data=self.db.rows.get(self.table_name, []))


class Db:
    def __init__(self, **rows):
        self.rows, self.inserts = rows, []

    def table(self, name):
        return Query(self, name)


@pytest.fixture
def db(monkeypatch):
    fake = Db()
    monkeypatch.setattr(support, "get_user_client", lambda token: fake)
    monkeypatch.setattr(service, "check_rate", Mock())
    return fake


def test_requires_login(client):
    assert client.get("/support/tickets").status_code == 401
    assert client.post("/support/tickets", json={"type": "bug", "content": "Lỗi chụp ảnh"}).status_code == 401


def test_create_ticket_sets_owner_from_token_and_trims(client, profiles, db):
    uid, auth = headers(profiles)
    res = client.post("/support/tickets", headers=auth, json={"type": "bug", "content": "  App bị lỗi khi chụp  ", "user_id": "khac"})
    assert res.status_code == 201
    assert db.inserts == [("support_tickets", {"user_id": uid, "type": "bug", "content": "App bị lỗi khi chụp"})]


@pytest.mark.parametrize("body", [
    {"type": "bug", "content": "  ab  "},
    {"type": "bug", "content": "x" * 2001},
    {"type": "data_deletion", "content": "Xóa dữ liệu của tôi"},
])
def test_create_ticket_rejects_invalid(client, profiles, db, body):
    _, auth = headers(profiles)
    assert client.post("/support/tickets", headers=auth, json=body).status_code == 422
    assert db.inserts == []


def test_create_ticket_is_rate_limited(client, profiles, db):
    uid, auth = headers(profiles)
    client.post("/support/tickets", headers=auth, json={"type": "feedback", "content": "Nên có thêm món"})
    service.check_rate.assert_called_once_with("support-ticket:" + uid, 5, 3600)


def test_detail_of_other_user_is_not_found(client, profiles, db):
    _, auth = headers(profiles)     # RLS không trả dòng nào
    assert client.get("/support/tickets/9", headers=auth).status_code == 404


def test_detail_contains_messages_in_thread(client, profiles, db):
    _, auth = headers(profiles)
    db.rows.update(support_tickets=[{"id": 9, "status": "open"}], support_messages=[{"id": 1, "sender": "admin", "content": "Chào bạn"}])
    body = client.get("/support/tickets/9", headers=auth).json()
    assert body["id"] == 9 and body["messages"][0]["sender"] == "admin"


def test_message_is_always_sent_as_user(client, profiles, db):
    uid, auth = headers(profiles)
    db.rows["support_tickets"] = [{"id": 9, "status": "in_progress"}]
    res = client.post("/support/tickets/9/messages", headers=auth, json={"content": "Cảm ơn", "sender": "admin"})
    assert res.status_code == 201
    assert db.inserts == [("support_messages", {"ticket_id": 9, "sender": "user", "sender_id": uid, "content": "Cảm ơn"})]


def test_cannot_message_closed_ticket(client, profiles, db):
    _, auth = headers(profiles)
    db.rows["support_tickets"] = [{"id": 9, "status": "done"}]
    res = client.post("/support/tickets/9/messages", headers=auth, json={"content": "Còn lỗi"})
    assert res.status_code == 409 and res.json()["error"]["code"] == "TICKET_CLOSED"
    assert db.inserts == []


@pytest.mark.parametrize("role,allowed", [("user", False), ("content_admin", False), ("support", True), ("super_admin", True)])
def test_admin_permission_matrix(client, profiles, monkeypatch, role, allowed):
    _, auth = headers(profiles, role)
    monkeypatch.setattr(service, "rpc", Mock(return_value={"items": [], "total": 0}))
    assert client.get("/admin/tickets", headers=auth).status_code == (200 if allowed else 403)
    assert client.get("/admin/tickets/1", headers=auth).status_code == (200 if allowed else 403)


def test_admin_reply_goes_through_sql_function(client, profiles, monkeypatch):
    uid, auth = headers(profiles, "support")
    rpc = Mock(return_value={"ok": True})
    monkeypatch.setattr(service, "rpc", rpc)
    assert client.post("/admin/tickets/5/reply", headers=auth, json={"content": " Đã sửa "}).status_code == 200
    rpc.assert_called_once_with(uid, "tickets.reply", {"id": 5, "content": "Đã sửa"})
    assert client.put("/admin/tickets/5/status", headers=auth, json={"status": "paused"}).status_code == 422


def test_ticket_operations_use_support_sql_function(monkeypatch):
    calls = []
    fake = Mock()
    fake.rpc = lambda name, params: calls.append(name) or Mock(execute=lambda: Mock(data={}))
    monkeypatch.setattr(service, "get_admin_client", lambda: fake)
    service.rpc("a", "tickets.list")
    assert calls == ["admin_execute_support"]


def test_permissions_in_python_match_sql():
    assert "tickets.manage" in service.PERMISSIONS["support"] and "tickets.manage" in service.PERMISSIONS["super_admin"]
    assert "tickets.manage" not in service.PERMISSIONS["content_admin"]
    assert SQL.count("'tickets.manage'") >= 2


def test_export_includes_support_messages():
    from app.api.routes.account import EXPORT_TABLES
    assert EXPORT_TABLES["support_messages"] == ("support_messages", "*")


def test_sql_user_cannot_impersonate_admin_and_log_omits_content():
    assert "sender = 'user' and sender_id = (select auth.uid())" in SQL
    assert "t.status <> 'done'" in SQL
    for call in SQL.split("admin_log_change(")[1:]:
        assert "content" not in call.split(";")[0]
