"""Supabase thật sau migration 12. Chỉ chạy RUN_LIVE_TESTS=1, trên project test riêng."""
import os
import uuid
import base64
import hashlib
import hmac
import io
import struct
import time
from datetime import datetime, timedelta
from pathlib import Path
from urllib.parse import urlparse
from zoneinfo import ZoneInfo

import pytest
from postgrest.exceptions import APIError
from PIL import Image

from app.core.supabase_client import get_admin_client, get_user_client, new_auth_client
from app.core.config import get_settings
from app.services.admin_import import export_csv
from tests_live.conftest import LiveUser


@pytest.fixture(scope="module")
def admin_accounts(client):
    if get_settings().admin_require_mfa:
        pytest.skip("Test RBAC tạo super_admin tạm aal1: dùng ADMIN_REQUIRE_MFA=false trên project test; thử MFA riêng")
    token = os.environ.get("GD9_SUPER_ADMIN_ACCESS_TOKEN")
    if not token:
        pytest.skip("Cần GD9_SUPER_ADMIN_ACCESS_TOKEN của super_admin trên project test")
    root = {"Authorization": "Bearer " + token}
    response = client.get("/admin/me", headers=root)
    assert response.status_code == 200 and response.json()["role"] == "super_admin", response.text
    accounts = {}
    try:
        for role in ("user", "user_b", "support", "content_admin", "super_admin"):
            person = LiveUser(client, "gd9-" + role)
            accounts[role] = person
            if role not in ("user", "user_b"):
                response = client.put(f"/admin/users/{person.id}/role", headers=root,
                                      json={"role": role, "reason": "Tạo fixture kiểm thử GĐ9"})
                assert response.status_code == 200, response.text
        yield accounts, root
    finally:
        for person in accounts.values():
            person.cleanup()


def test_real_role_matrix(client, admin_accounts):
    accounts, _ = admin_accounts
    for role, person in accounts.items():
        for path, allowed in [("/admin/users", {"support", "super_admin"}),
                              ("/admin/foods", {"content_admin", "super_admin"}),
                              ("/admin/audit-logs", {"super_admin"})]:
            response = client.get(path, headers=person.headers)
            assert response.status_code == (200 if role in allowed else 403), (role, path, response.text)


def test_real_all_admin_routes_deny_user_and_missing_token_is_audited(client, admin_accounts):
    accounts, root = admin_accounts
    response = client.get("/admin/me")
    assert response.status_code == 401
    denied = client.get("/admin/audit-logs", headers=root,
                        params={"action": "permission.denied", "entity": "MISSING_TOKEN"})
    assert denied.status_code == 200 and denied.json()["total"] > 0
    for route in client.app.routes:
        path = getattr(route, "path", "")
        if not path.startswith("/admin/") or path == "/admin/login":
            continue
        path = (path.replace("{food_id}", "1").replace("{alias_id}", "1")
                .replace("{user_id}", accounts["user"].id))
        for method in getattr(route, "methods", set()) - {"HEAD", "OPTIONS"}:
            response = client.request(method, path, headers=accounts["user"].headers)
            assert response.status_code == 403, (method, path, response.status_code)
            second = client.request(method, path, headers=accounts["user_b"].headers)
            assert second.status_code == 403, (method, path, second.status_code)
    response = client.post("/admin/login", json={"email": accounts["user"].email,
                                                "password": accounts["user"].password})
    assert response.status_code == 403


def test_real_role_change_rechecks_existing_jwt(client, admin_accounts):
    accounts, root = admin_accounts
    actor = accounts["support"]
    try:
        response = client.put(f"/admin/users/{actor.id}/role", headers=root,
                              json={"role": "content_admin", "reason": "Thử hiệu lực role trên JWT cũ"})
        assert response.status_code == 200
        assert client.get("/admin/users", headers=actor.headers).status_code == 403
        response = client.get("/admin/foods", headers=actor.headers)
        assert response.status_code == 200, response.text
    finally:
        response = client.put(f"/admin/users/{actor.id}/role", headers=root,
                              json={"role": "support", "reason": "Khôi phục vai trò fixture sau test"})
        assert response.status_code == 200, response.text


@pytest.mark.parametrize("user_key", ["user", "user_b"])
def test_real_postgrest_cannot_elevate_or_call_admin_rpc(client, admin_accounts, user_key):
    accounts, _ = admin_accounts
    person = accounts[user_key]
    db = get_user_client(person.headers["Authorization"].split(" ", 1)[1])
    for payload in ({"role": "super_admin"}, {"is_locked": True, "locked_reason": "forged reason"},
                    {"sessions_revoked_before": None}):
        with pytest.raises(APIError):
            db.table("profiles").update(payload).eq("id", person.id).execute()
    with pytest.raises(APIError):
        db.rpc("admin_execute", {"p_actor": accounts["super_admin"].id, "p_operation": "users.list",
                                 "p_payload": {}, "p_request_id": "forged"}).execute()
    assert client.put("/me", headers=person.headers, json={"role": "super_admin"}).status_code in (200, 422)
    role = get_admin_client().table("profiles").select("role").eq("id", person.id).execute().data[0]["role"]
    assert role == "user"


def test_real_minimal_user_view_and_audit(client, admin_accounts):
    accounts, root = admin_accounts
    person = accounts["user"]
    response = client.get(f"/admin/users/{person.id}", headers=accounts["support"].headers)
    assert response.status_code == 200, response.text
    assert set(response.json()) == {"id", "display_name", "email", "role", "is_locked", "created_at"}
    assert client.get("/admin/users", headers=accounts["content_admin"].headers).status_code == 403
    logs = client.get("/admin/audit-logs", headers=root,
                      params={"actor_id": accounts["support"].id, "action": "users.detail"}).json()
    assert any(log["entity_id"] == person.id for log in logs["items"])
    denied = client.get("/admin/audit-logs", headers=root,
                        params={"actor_id": accounts["content_admin"].id, "action": "permission.denied"}).json()
    assert denied["total"] > 0


def test_real_locked_and_old_refreshed_session_stays_revoked(client, admin_accounts):
    accounts, root = admin_accounts
    target = LiveUser(client, "gd9-lock")
    try:
        session = new_auth_client().auth.sign_in_with_password({"email": target.email, "password": target.password}).session
        token = target.headers["Authorization"].split(" ", 1)[1]
        old_db = get_user_client(token)
        response = client.put(f"/admin/users/{target.id}/lock", headers=root,
                              json={"is_locked": True, "reason": "Khóa để kiểm thử thu hồi phiên"})
        assert response.status_code == 200, response.text
        assert client.get("/me", headers=target.headers).status_code == 403
        assert old_db.table("profiles").select("id").execute().data == []
        # GoTrue có thể cấp JWT mới, nhưng cùng session gốc đã bị NutriSnap thu hồi.
        refreshed = new_auth_client().auth.refresh_session(session.refresh_token).session
        refreshed_headers = {"Authorization": "Bearer " + refreshed.access_token}
        assert client.get("/me", headers=refreshed_headers).status_code == 403
        assert client.put(f"/admin/users/{target.id}/lock", headers=root,
                          json={"is_locked": False, "reason": "Mở khóa sau kiểm thử"}).status_code == 200
        response = client.get("/me", headers=target.headers)
        assert response.status_code == 401 and response.json()["error"]["code"] == "SESSION_REVOKED"
        assert old_db.table("profiles").select("id").execute().data == []
        assert client.get("/me", headers=refreshed_headers).status_code == 401
        response = client.post("/auth/refresh", json={"refresh_token": refreshed.refresh_token})
        assert response.status_code == 401 and response.json()["error"]["code"] == "SESSION_REVOKED"
        # Đăng nhập mới tạo session có created_at mới, được dùng bình thường.
        response = client.post("/auth/login", json={"email": target.email, "password": target.password})
        assert response.status_code == 200, response.text
        new_headers = {"Authorization": "Bearer " + response.json()["access_token"]}
        assert client.get("/me", headers=new_headers).status_code == 200
    finally:
        target.cleanup()


def test_real_no_self_lock_or_support_role_change(client, admin_accounts):
    accounts, _ = admin_accounts
    admin = accounts["super_admin"]
    assert client.put(f"/admin/users/{admin.id}/lock", headers=admin.headers,
                      json={"is_locked": True, "reason": "Thử tự khóa chính mình"}).status_code == 403
    assert client.put(f"/admin/users/{accounts['user'].id}/role", headers=accounts["support"].headers,
                      json={"role": "super_admin", "reason": "Thử thay vai trò trái phép"}).status_code == 403
    assert client.put(f"/admin/users/{admin.id}/lock", headers=accounts["support"].headers,
                      json={"is_locked": True, "reason": "Thử khóa admin trái phép"}).status_code == 403
    assert client.post(f"/admin/users/{admin.id}/reset-password", headers=accounts["support"].headers,
                       json={"reason": "Thử reset admin trái phép"}).status_code == 403


def fixture_food():
    suffix = uuid.uuid4().hex[:12]
    return {"code": "gd9-live-" + suffix, "name_vi": "GD9 món " + suffix, "category": "gd9-test",
            "kcal_100g": 100, "protein_100g": 5, "carb_100g": 10, "fat_100g": 4,
            "source": "custom", "source_ref": "Nguồn kiểm thử GĐ9", "default_serving_g": 100}


def test_real_food_filters_aliases_soft_delete_restore_and_audit(client, admin_accounts):
    accounts, root = admin_accounts
    actor = accounts["content_admin"]
    row = fixture_food()
    row["name_vi"] = "Phở nghiệm thu " + row["code"]
    fid = None
    try:
        response = client.post("/admin/foods", headers=actor.headers, json=row)
        assert response.status_code == 201, response.text
        fid = response.json()["food"]["id"]
        alias = "Bún kiểm thử " + uuid.uuid4().hex[:12]
        response = client.post(f"/admin/foods/{fid}/aliases", headers=actor.headers, json={"alias": alias})
        assert response.status_code == 200, response.text
        detail = client.get(f"/admin/foods/{fid}", headers=actor.headers).json()
        alias_id = next(a["id"] for a in detail["aliases"] if a["alias"] == alias)
        # Tìm không dấu, lọc và phân trang phải qua SQL thật.
        from app.core.text import normalize_text
        filters = {"q": normalize_text(alias), "category": row["category"], "status": "approved", "page_size": 1}
        result = client.get("/admin/foods", headers=actor.headers, params=filters).json()
        assert result["total"] == 1 and result["items"][0]["id"] == fid
        assert client.get("/admin/foods", headers=actor.headers, params=filters | {"offset": 1}).json()["items"] == []
        assert client.delete(f"/admin/foods/{fid}", headers=actor.headers).status_code == 200
        assert client.get("/admin/foods", headers=actor.headers, params=filters).json()["total"] == 0
        assert client.get("/admin/foods", headers=actor.headers,
                          params=filters | {"is_deleted": True}).json()["total"] == 1
        assert client.post(f"/admin/foods/{fid}/restore", headers=actor.headers).status_code == 200
        assert client.delete(f"/admin/foods/{fid}/aliases/{alias_id}", headers=actor.headers).status_code == 200
        assert client.get("/admin/foods", headers=actor.headers, params=filters).json()["total"] == 0
        logs = client.get("/admin/audit-logs", headers=root,
                          params={"actor_id": actor.id, "page_size": 100}).json()["items"]
        actions = {log["action"] for log in logs}
        assert {"foods.save", "foods.delete", "foods.restore", "aliases.add", "aliases.delete"} <= actions
    finally:
        if fid:
            get_admin_client().table("foods").delete().eq("id", fid).execute()


def test_real_stale_preview_rejected_without_overwriting_new_data(client, admin_accounts):
    accounts, _ = admin_accounts
    auth = accounts["content_admin"].headers
    row = fixture_food()
    fid = None
    try:
        created = client.post("/admin/foods", headers=auth, json=row)
        assert created.status_code == 201, created.text
        fid = created.json()["food"]["id"]
        preview = client.post("/admin/foods/import/preview", headers=auth,
                              files={"file": ("foods.csv", export_csv([row]).encode("utf-8"), "text/csv")})
        assert preview.status_code == 200 and preview.json()["can_commit"], preview.text
        changed = row | {"kcal_100g": 200}
        assert client.put(f"/admin/foods/{fid}", headers=auth, json=changed).status_code == 200
        committed = client.post("/admin/foods/import/commit", headers=auth, json={
            "preview_token": preview.json()["preview_token"], "idempotency_key": str(uuid.uuid4())})
        assert committed.status_code == 409, committed.text
        saved = client.get(f"/admin/foods/{fid}", headers=auth)
        assert saved.status_code == 200 and saved.json()["kcal_100g"] == 200
    finally:
        if fid:
            get_admin_client().table("foods").delete().eq("id", fid).execute()


def test_real_dashboard_server_aggregates_and_minimal_user_pagination(client, admin_accounts):
    accounts, _ = admin_accounts
    today = datetime.now(ZoneInfo("Asia/Ho_Chi_Minh")).date()
    for role in ("support", "content_admin", "super_admin"):
        response = client.get("/admin/stats/overview", headers=accounts[role].headers,
                              params={"from": (today - timedelta(days=6)).isoformat(), "to": today.isoformat()})
        assert response.status_code == 200, response.text
        data = response.json()
        assert data["total_users"] >= 5 and len(data["daily"]) == 7
        assert data["new_users"] == sum(day["new_users"] for day in data["daily"])
        assert data["scans"] == sum(day["scans"] for day in data["daily"])
        assert data["successful_scans"] == sum(day["successful_scans"] for day in data["daily"])
        if data["scans"] == 0:
            assert data["success_rate"] is None
        assert "top_foods" in data and "ai_today" in data
        assert not {"email", "display_name", "chat", "weight_kg"}.intersection(data)
    person = accounts["user"]
    response = client.get("/admin/users", headers=accounts["support"].headers,
                          params={"q": person.email, "role": "user", "is_locked": False, "page_size": 1})
    assert response.status_code == 200, response.text
    data = response.json()
    assert data["total"] == 1 and data["items"][0]["id"] == person.id
    assert set(data["items"][0]) == {"id", "display_name", "email", "role", "is_locked", "created_at"}


def test_real_preview_idempotent_commit_and_immutable_audit(client, admin_accounts):
    accounts, root = admin_accounts
    auth = accounts["content_admin"].headers
    row = fixture_food()
    db = get_admin_client()
    try:
        text = export_csv([row]).encode("utf-8")
        preview = client.post("/admin/foods/import/preview", headers=auth,
                              files={"file": ("foods.csv", text, "text/csv")})
        assert preview.status_code == 200, preview.text
        assert preview.json()["can_commit"], preview.text
        assert db.table("foods").select("id").eq("code", row["code"]).execute().data == []
        payload = {"preview_token": preview.json()["preview_token"], "idempotency_key": str(uuid.uuid4())}
        first = client.post("/admin/foods/import/commit", headers=auth, json=payload)
        second = client.post("/admin/foods/import/commit", headers=auth, json=payload)
        assert first.status_code == second.status_code == 200, (first.text, second.text)
        assert first.json() == second.json() == {"processed": 1}
        changed_preview = client.post("/admin/foods/import/preview", headers=auth,
            files={"file": ("foods.csv", export_csv([row | {"kcal_100g": 101}]).encode("utf-8"), "text/csv")})
        assert changed_preview.status_code == 200 and changed_preview.json()["can_commit"]
        conflict = client.post("/admin/foods/import/commit", headers=auth,
            json=payload | {"preview_token": changed_preview.json()["preview_token"]})
        assert conflict.status_code == 409, conflict.text
        assert db.table("foods").select("kcal_100g").eq("code", row["code"]).execute().data[0]["kcal_100g"] == 100
        foods = db.table("foods").select("id").eq("code", row["code"]).execute().data
        assert len(foods) == 1
        logs = client.get("/admin/audit-logs", headers=root, params={"actor_id": accounts["content_admin"].id,
                          "entity": "foods", "action": "foods.commit"}).json()["items"]
        log = next(x for x in logs if x["entity_id"] == str(foods[0]["id"]))
        assert log["request_id"] and log["before"] is None and log["after"]["code"] == row["code"]
        assert not {"owner_id", "created_by", "reviewed_by"}.intersection(log["after"])
        with pytest.raises(APIError):
            db.table("audit_logs").update({"actor_id": None}).eq("id", log["id"]).execute()
        with pytest.raises(APIError):
            db.table("audit_logs").delete().eq("id", log["id"]).execute()
    finally:
        # Chỉ xóa fixture có code UUID riêng; audit tương ứng được giữ nguyên.
        db.table("foods").delete().eq("code", row["code"]).execute()


def test_real_food_update_preserves_meal_snapshot(client, admin_accounts):
    accounts, _ = admin_accounts
    auth = accounts["content_admin"].headers
    row = fixture_food()
    fid = mid = None
    try:
        response = client.post("/admin/foods", headers=auth, json=row)
        assert response.status_code == 201, response.text
        fid = response.json()["food"]["id"]
        meal = client.post("/meals", headers=accounts["user"].headers,
                           json={"meal_type": "lunch", "items": [{"food_id": fid, "grams": 100}]})
        assert meal.status_code == 201, meal.text
        mid = meal.json()["id"]
        old = meal.json()["items"][0]
        assert client.put(f"/admin/foods/{fid}", headers=auth,
                          json=row | {"name_vi": row["name_vi"] + " mới", "kcal_100g": 200}).status_code == 200
        saved = get_admin_client().table("meal_items").select("name_snapshot,kcal,protein,carb,fat") \
            .eq("meal_id", mid).execute().data[0]
        assert saved == {k: old[k] for k in saved}
    finally:
        if mid:
            client.delete(f"/meals/{mid}", headers=accounts["user"].headers)
        if fid:
            get_admin_client().table("foods").delete().eq("id", fid).execute()


def test_real_food_image_upload_strips_exif_and_invalid_image_leaves_no_object(client, admin_accounts):
    accounts, root = admin_accounts
    actor = accounts["content_admin"]
    db = get_admin_client()
    bucket = db.storage.from_("food-images")
    fid = None
    try:
        response = client.post("/admin/foods", headers=actor.headers, json=fixture_food())
        assert response.status_code == 201
        fid = response.json()["food"]["id"]
        prefix = f"admin/{fid}"
        response = client.post(f"/admin/foods/{fid}/image", headers=actor.headers,
                               files={"file": ("fake.jpg", b"not-an-image", "image/jpeg")})
        assert response.status_code == 415
        assert bucket.list(prefix) == []
        image = Image.new("RGB", (48, 32), "green")
        exif = Image.Exif()
        exif[270] = "GD9 EXIF fixture must be removed"
        raw = io.BytesIO()
        image.save(raw, "JPEG", exif=exif)
        response = client.post(f"/admin/foods/{fid}/image", headers=actor.headers,
                               files={"file": ("fixture.jpg", raw.getvalue(), "image/jpeg")})
        assert response.status_code == 200, response.text
        url = response.json()["image_url"]
        key = urlparse(url).path.split("/food-images/", 1)[1]
        assert key.startswith(prefix + "/")
        with Image.open(io.BytesIO(bucket.download(key))) as saved:
            assert saved.format == "JPEG" and saved.getexif() == {}
        food = db.table("foods").select("image_url").eq("id", fid).execute().data[0]
        assert food["image_url"] == url
        for action in ("food.image.upload.requested", "foods.image"):
            logs = client.get("/admin/audit-logs", headers=root,
                              params={"actor_id": actor.id, "action": action, "entity": "foods"})
            assert logs.status_code == 200, logs.text
            assert any(log["entity_id"] == str(fid) for log in logs.json()["items"])
    finally:
        if fid:
            # Chỉ dọn prefix của món fixture vừa tạo; không đụng dữ liệu món khác.
            files = bucket.list(f"admin/{fid}") or []
            if files:
                bucket.remove([f"admin/{fid}/{item['name']}" for item in files])
            db.table("foods").delete().eq("id", fid).execute()


def test_real_super_admin_totp_aal1_denied_aal2_allowed(client, admin_accounts, monkeypatch):
    _, root = admin_accounts
    person = LiveUser(client, "gd9-mfa")
    try:
        response = client.put(f"/admin/users/{person.id}/role", headers=root,
                              json={"role": "super_admin", "reason": "Tạo fixture thử TOTP thật"})
        assert response.status_code == 200
        auth = new_auth_client()
        session = auth.auth.sign_in_with_password({"email": person.email, "password": person.password}).session
        with monkeypatch.context() as patch:
            # Chỉ bật trong tiến trình test, không sửa setting Supabase/Render.
            patch.setattr(get_settings(), "admin_require_mfa", True)
            response = client.get("/admin/me", headers={"Authorization": "Bearer " + session.access_token})
            assert response.status_code == 403 and response.json()["error"]["code"] == "MFA_REQUIRED"
            factor = auth.auth.mfa.enroll({"factor_type": "totp", "friendly_name": "GD9 acceptance fixture"})
            secret = factor.totp.secret
            key = base64.b32decode(secret + "=" * (-len(secret) % 8), casefold=True)
            digest = hmac.new(key, struct.pack(">Q", int(time.time()) // 30), hashlib.sha1).digest()
            offset = digest[-1] & 15
            code = f"{(struct.unpack('>I', digest[offset:offset + 4])[0] & 0x7fffffff) % 1000000:06d}"
            verified = auth.auth.mfa.challenge_and_verify({"factor_id": factor.id, "code": code})
            response = client.get("/admin/me", headers={"Authorization": "Bearer " + verified.access_token})
            assert response.status_code == 200 and response.json()["role"] == "super_admin"
    finally:
        person.cleanup()


def test_real_no_read_path_for_unreported_chat(client, admin_accounts):
    accounts, _ = admin_accounts
    other = accounts["user"].id
    for path in (f"/admin/users/{other}/chat", f"/admin/users/{other}/meals", "/admin/chat"):
        assert client.get(path, headers=accounts["super_admin"].headers).status_code == 404
    assert get_user_client(accounts["support"].headers["Authorization"].split(" ", 1)[1]) \
        .table("chat_messages").select("id").eq("user_id", other).execute().data == []


def test_sql_last_admin_and_atomic_audit():
    # Test này tạm hạ các super_admin khác TRONG transaction rồi ROLLBACK; chỉ project test riêng.
    if os.environ.get("GD9_SQL_TESTS") != "1" or not os.environ.get("GD9_SQL_TEST_DATABASE_URL"):
        pytest.skip("Cần GD9_SQL_TESTS=1 và DSN của project test riêng để test trigger cuối cùng")
    psycopg = pytest.importorskip("psycopg")
    sql = (Path(__file__).resolve().parents[2] / "supabase/tests/gd9a_admin_test.sql").read_text(encoding="utf-8")
    with psycopg.connect(os.environ["GD9_SQL_TEST_DATABASE_URL"], autocommit=True) as connection:
        connection.execute(sql, prepare=False)
