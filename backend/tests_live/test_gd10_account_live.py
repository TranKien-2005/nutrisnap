"""Supabase thật cho GĐ10: RLS thông báo, xuất dữ liệu, xóa tài khoản kèm ảnh. Chỉ chạy trên project test."""
import os
from datetime import datetime, timedelta, timezone
from zoneinfo import ZoneInfo

from app.core.config import get_settings
from app.core.supabase_client import get_admin_client
from tests_live.conftest import LiveUser

TEST_REF = "xlyfwvknsbxtdkyujfdc"
BUCKET = "meal-images"


def require_test_project():
    assert os.environ.get("GD9_TEST_PROJECT_REF") == TEST_REF and TEST_REF in get_settings().supabase_url


def test_notifications_are_private_and_mark_read(client):
    require_test_project()
    db = get_admin_client()
    owner, other = LiveUser(client, "gd10-a"), LiveUser(client, "gd10-b")
    try:
        row = db.table("user_notifications").insert({"user_id": owner.id, "title": "T", "body": "B"}).execute().data[0]
        mine = client.get("/notifications", headers=owner.headers).json()
        assert [i["id"] for i in mine["items"]] == [row["id"]] and mine["unread"] == 1
        theirs = client.get("/notifications", headers=other.headers).json()
        assert theirs["items"] == [] and theirs["unread"] == 0
        assert client.post(f"/notifications/{row['id']}/read", headers=other.headers).status_code == 404
        assert client.post(f"/notifications/{row['id']}/read", headers=owner.headers).status_code == 200
        assert client.get("/notifications", headers=owner.headers).json()["unread"] == 0
    finally:
        owner.cleanup(); other.cleanup()


def test_export_contains_only_own_data(client):
    require_test_project()
    db = get_admin_client()
    owner, other = LiveUser(client, "gd10-c"), LiveUser(client, "gd10-d")
    try:
        for person, note in ((owner, "cua toi"), (other, "cua nguoi khac")):
            db.table("chat_messages").insert({"user_id": person.id, "role": "user", "content": note}).execute()
        res = client.get("/me/export", headers=owner.headers)
        assert res.status_code == 200, res.text
        assert "cua toi" in res.text and "cua nguoi khac" not in res.text
        assert res.json()["profile"][0]["id"] == owner.id
    finally:
        owner.cleanup(); other.cleanup()


def test_delete_needs_password_and_removes_images_and_data(client):
    require_test_project()
    db = get_admin_client()
    person = LiveUser(client, "gd10-e")
    deleted = False
    try:
        path = f"{person.id}/2026/11/gd10.jpg"
        db.storage.from_(BUCKET).upload(path, b"\xff\xd8\xff\xd9", {"content-type": "image/jpeg"})
        db.table("chat_messages").insert({"user_id": person.id, "role": "user", "content": "x"}).execute()
        db.table("support_tickets").insert({"user_id": person.id, "type": "bug", "content": "noi dung rieng"}).execute()
        wrong = client.request("DELETE", "/me", json={"password": "SaiMatKhau1!"}, headers=person.headers)
        assert wrong.status_code == 400
        assert db.table("profiles").select("id").eq("id", person.id).execute().data
        assert db.storage.from_(BUCKET).list(f"{person.id}/2026/11")
        res = client.request("DELETE", "/me", json={"password": person.password}, headers=person.headers)
        assert res.status_code == 200, res.text
        deleted = True
        assert not db.storage.from_(BUCKET).list(f"{person.id}/2026/11")
        assert not db.table("profiles").select("id").eq("id", person.id).execute().data
        assert not db.table("chat_messages").select("id").eq("user_id", person.id).execute().data
        assert not db.table("support_tickets").select("id").eq("content", "noi dung rieng").execute().data
        again = client.post("/auth/login", json={"email": person.email, "password": person.password})
        assert again.status_code != 200
    finally:
        if not deleted:
            person.cleanup()


def test_streak_counts_only_own_meals_in_vietnam_time(client):
    require_test_project()
    db = get_admin_client()
    owner, other = LiveUser(client, "gd10-f"), LiveUser(client, "gd10-g")
    try:
        # 17:30 UTC hôm qua đã là 00:30 hôm nay theo giờ Việt Nam.
        now = datetime.now(ZoneInfo("Asia/Ho_Chi_Minh"))
        today_start = now.replace(hour=0, minute=30, second=0, microsecond=0)
        rows = [today_start.astimezone(timezone.utc), (today_start - timedelta(days=1)).astimezone(timezone.utc)]
        for eaten in rows:
            db.table("meals").insert({"user_id": owner.id, "meal_type": "lunch", "eaten_at": eaten.isoformat(), "source": "manual"}).execute()
        mine = client.get("/stats/streak", headers=owner.headers).json()
        assert mine["current_streak"] == 2 and mine["logged_days"] == 2
        assert next(b for b in mine["badges"] if b["id"] == "first_meal")["earned"]
        assert client.get("/stats/streak", headers=other.headers).json()["logged_days"] == 0
    finally:
        owner.cleanup(); other.cleanup()
