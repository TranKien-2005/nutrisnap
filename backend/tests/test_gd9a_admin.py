"""Kiểm thử offline admin; quyền SQL/RLS thật ở tests_live và supabase/tests/."""
import io
import json
import time
import uuid
import zipfile
from unittest.mock import Mock

import pytest
from pydantic import ValidationError

from app.core.errors import AppError
from app.main import app
from app.schemas.admin import FoodWrite
from app.services import admin_import as imp, admin_service as service
from tests.conftest import make_token


def food(**changes):
    return dict(code="gd9-pho-bo", name_vi="Phở bò", category="Món nước", kcal_100g=100,
                protein_100g=5, carb_100g=10, fat_100g=4, source="VN_FCT",
                source_ref="Bảng thành phần thực phẩm VN 2007, tr. 45", **changes)


def headers(profiles, role):
    uid = str(uuid.uuid4())
    profiles[uid] = {"role": role, "is_locked": False}
    return uid, {"Authorization": "Bearer " + make_token(uid)}


@pytest.mark.parametrize("role,route,status", [
    ("support", "/admin/foods", 403), ("support", "/admin/users", 200),
    ("content_admin", "/admin/foods", 200), ("content_admin", "/admin/users", 403),
    ("support", "/admin/audit-logs", 403), ("content_admin", "/admin/audit-logs", 403),
    ("super_admin", "/admin/audit-logs", 200), ("super_admin", "/admin/users", 200),
])
def test_permission_matrix(client, profiles, monkeypatch, role, route, status):
    _, auth = headers(profiles, role)
    mock = Mock(return_value={"items": [], "total": 0})
    monkeypatch.setattr(service, "rpc", mock)
    assert client.get(route, headers=auth).status_code == status
    assert mock.call_count == (1 if status == 200 else 0)


def test_all_admin_operations_deny_regular_user(client, profiles, monkeypatch):
    _, auth = headers(profiles, "user")
    mock = Mock(side_effect=AssertionError("Không được gọi SQL khi đã thiếu quyền"))
    monkeypatch.setattr(service, "rpc", mock)
    for path, operations in app.openapi()["paths"].items():
        if not path.startswith("/admin/") or path == "/admin/login":
            continue
        path = path.replace("{food_id}", "1").replace("{alias_id}", "1").replace("{user_id}", str(uuid.uuid4()))
        for method in operations:
            if method not in ("get", "post", "put", "delete", "patch"):
                continue
            response = client.request(method, path, headers=auth)
            assert response.status_code == 403, (method, path, response.text)


def test_role_changes_use_database_on_next_request(client, profiles, monkeypatch):
    uid, auth = headers(profiles, "content_admin")
    monkeypatch.setattr(service, "rpc", lambda *a: {"items": []})
    assert client.get("/admin/foods", headers=auth).status_code == 200
    profiles[uid]["role"] = "user"
    assert client.get("/admin/foods", headers=auth).status_code == 403


def test_me_permissions_and_role(client, profiles, monkeypatch):
    _, auth = headers(profiles, "support")
    monkeypatch.setattr(service, "rpc", lambda *a: {"role": "support"})
    body = client.get("/admin/me", headers=auth).json()
    assert "users.read" in body["permissions"]
    assert "foods.write" not in body["permissions"]
    assert "users.role" not in body["permissions"]


def test_super_admin_can_require_aal2(client, profiles, monkeypatch):
    from app.core.config import get_settings
    _, auth = headers(profiles, "super_admin")
    monkeypatch.setattr(get_settings(), "admin_require_mfa", True)
    assert client.get("/admin/me", headers=auth).json()["error"]["code"] == "MFA_REQUIRED"


def test_permission_denial_records_actor(client, profiles, monkeypatch):
    uid, auth = headers(profiles, "content_admin")
    audit = Mock()
    monkeypatch.setattr(service, "audit_event", audit)
    assert client.get("/admin/users", headers=auth).status_code == 403
    assert audit.call_args.args[:2] == (uid, "permission.denied")


def test_audit_failure_does_not_expose_user_data(client, profiles, monkeypatch):
    _, auth = headers(profiles, "content_admin")
    def fail(*args):
        raise AppError(503, "AUDIT_UNAVAILABLE", "Không ghi được audit")
    monkeypatch.setattr(service, "audit_event", fail)
    assert client.get("/admin/users", headers=auth).status_code == 503


def test_revoked_session_is_denied_after_unlock(client, profiles, monkeypatch):
    uid, auth = headers(profiles, "user")
    profiles[uid]["sessions_revoked_before"] = "2026-10-19T00:00:00Z"
    monkeypatch.setattr(service, "session_allowed", lambda *a: False)
    response = client.get("/me", headers=auth)
    assert response.status_code == 401
    assert response.json()["error"]["code"] == "SESSION_REVOKED"


def test_signed_out_admin_session_is_denied(client, profiles, monkeypatch):
    _, auth = headers(profiles, "super_admin")
    monkeypatch.setattr(service, "session_allowed", lambda *a: False)
    response = client.get("/admin/me", headers=auth)
    assert response.status_code == 401 and response.json()["error"]["code"] == "SESSION_REVOKED"


def test_common_login_cannot_bypass_admin_rate_limit(client, monkeypatch):
    calls = []
    def rate(key, limit, seconds):
        calls.append(key)
        if key.startswith("auth-login-email:"):
            raise AppError(429, "ADMIN_RATE_LIMITED", "Too many attempts")
    monkeypatch.setattr(service, "check_rate", rate)
    response = client.post("/auth/login", json={"email": "admin@example.test", "password": "wrong"})
    assert response.status_code == 429
    assert len(calls) == 2


def test_admin_body_size_checked_for_chunked_request(client):
    # Không dựa vào Content-Length do client cung cấp.
    response = client.post("/admin/foods/import/preview", content=(b"x" * 1024 * 1024 for _ in range(9)))
    assert response.status_code == 413 and response.json()["error"]["code"] == "ADMIN_BODY_TOO_LARGE"


def test_food_image_rejects_fake_mime(client, profiles, monkeypatch):
    _, auth = headers(profiles, "content_admin")
    monkeypatch.setattr(service, "rpc", lambda *a: {"id": 1})
    response = client.post("/admin/foods/1/image", headers=auth,
                           files={"file": ("fake.png", b"MZ-not-an-image", "image/png")})
    assert response.status_code == 415


def test_food_image_compensates_when_sql_audit_fails(client, profiles, monkeypatch):
    from PIL import Image
    from app.api.routes import admin
    _, auth = headers(profiles, "content_admin")
    raw = io.BytesIO()
    Image.new("RGB", (8, 8), "red").save(raw, "PNG")
    bucket = Mock()
    bucket.get_public_url.return_value = "https://example.test/food.jpg"
    db = Mock()
    db.storage.from_.return_value = bucket
    monkeypatch.setattr(admin, "get_admin_client", lambda: db)
    def fail(actor, operation, payload):
        if operation == "foods.image":
            raise AppError(503, "AUDIT_UNAVAILABLE", "Audit failed")
        return {"id": 1}
    monkeypatch.setattr(service, "rpc", fail)
    response = client.post("/admin/foods/1/image", headers=auth,
                           files={"file": ("image.png", raw.getvalue(), "image/png")})
    assert response.status_code == 503
    path, data, metadata = bucket.upload.call_args.args
    assert path.startswith("admin/1/") and data.startswith(b"\xff\xd8")
    assert metadata["content-type"] == "image/jpeg"
    bucket.remove.assert_called_once_with([path])


def test_csv_roundtrip_keeps_allergen_tags_and_aliases():
    row = FoodWrite.model_validate(food() | {"ingredient_tags": ["milk", "soy"], "aliases": ["pho", "pho bo"]})
    encoded = imp.export_csv([row.model_dump(mode="json")]).encode("utf-8")
    report, valid = imp.validate(imp.read_rows(encoded, "foods.csv"), .2, 30)
    assert not report[0]["errors"]
    assert valid[0]["ingredient_tags"] == ["milk", "soy"]
    assert valid[0]["aliases"] == ["pho", "pho bo"]


@pytest.mark.parametrize("changes", [
    {"kcal_100g": -1}, {"protein_100g": float("nan")}, {"fat_100g": float("inf")},
    {"source_ref": " "}, {"source": ""}, {"owner_id": str(uuid.uuid4())},
    {"role": "super_admin"}, {"protein_100g": 80, "carb_100g": 80},
    {"aliases": [" "]}, {"default_serving_g": 0}, {"ingredient_tags": ["unknown"]},
])
def test_food_validation(changes):
    with pytest.raises(ValidationError):
        FoodWrite.model_validate(food() | changes)


def test_calorie_mismatch_warns_without_blocking():
    rows, valid = imp.validate([food() | {"kcal_100g": 900}], .2, 30)
    assert valid and not rows[0]["errors"] and rows[0]["warnings"]
    rows, _ = imp.validate([food() | {"kcal_100g": 900}], 2, 920)
    assert not rows[0]["warnings"]


def test_import_reports_row_numbers_and_duplicates():
    report, valid = imp.validate([food(), food(), food() | {"code": "bad", "kcal_100g": -1}], .2, 30)
    assert len(valid) == 1
    assert report[1]["line"] == 3 and report[1]["errors"]
    assert report[2]["line"] == 4 and report[2]["errors"]


@pytest.mark.parametrize("cell", ["=1+1", "+cmd", "-1+1", "@SUM(A1)", " \t=2", "\r\n@cmd", "\ufeff=2"])
def test_csv_injection(cell):
    assert imp.safe_cell(cell).startswith("'")
    assert "'" + cell in imp.export_csv([food() | {"name_vi": cell}])


def test_csv_reader_size_encoding_and_header():
    for raw, filename in [(b"a,a\n1,2", "x.csv"), (b"\xff", "x.csv"), (b"a\n", "x.csv"),
                          (b"a\n1,2", "x.csv"), (b"a\n1", "x.xls")]:
        with pytest.raises(AppError):
            imp.read_rows(raw, filename)
    with pytest.raises(AppError) as exc:
        imp.read_rows(b"x" * (imp.MAX_BYTES + 1), "x.csv")
    assert exc.value.status_code == 413
    with pytest.raises(AppError):
        imp.read_rows(b"name_vi\n" + b"x\n" * 1001, "x.csv")


def xlsx_xml(sheet):
    output = io.BytesIO()
    with zipfile.ZipFile(output, "w") as archive:
        archive.writestr("xl/worksheets/sheet1.xml", sheet)
    return output.getvalue()


def test_xlsx_values_and_formula_rejection():
    xml = '<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>' \
          '<row><c r="A1" t="inlineStr"><is><t>name_vi</t></is></c></row>' \
          '<row><c r="A2" t="inlineStr"><is><t>Phở bò</t></is></c></row></sheetData></worksheet>'
    assert imp.read_rows(xlsx_xml(xml), "x.xlsx") == [{"name_vi": "Phở bò"}]
    with pytest.raises(AppError):
        imp.read_rows(xlsx_xml(xml.replace('<c r="A2" t="inlineStr">', '<c r="A2"><f>1+1</f>')), "x.xlsx")


def test_preview_signature_actor_tamper_and_expiry(monkeypatch):
    token = service.sign_preview("admin-a", [{"food": food()}])
    assert service.verify_preview("admin-a", token)[0]["food"]["name_vi"] == "Phở bò"
    for actor, candidate in [("admin-b", token), ("admin-a", token[:-1] + "z"), ("admin-a", "broken")]:
        with pytest.raises(AppError):
            service.verify_preview(actor, candidate)
    now = time.time()
    monkeypatch.setattr(service.time, "time", lambda: now + 1000)
    with pytest.raises(AppError):
        service.verify_preview("admin-a", token)


def test_preview_api_never_calls_mutating_rpc(client, profiles, monkeypatch):
    _, auth = headers(profiles, "content_admin")
    data = FoodWrite.model_validate(food()).model_dump(mode="json")
    text = imp.export_csv([data])
    calls = []
    def fake(actor, operation, payload):
        calls.append(operation)
        assert operation == "foods.preview"
        return [{"food": data, "action": "add", "expected_updated_at": None, "duplicates": [], "conflict": False}]
    monkeypatch.setattr(service, "rpc", fake)
    monkeypatch.setattr("app.api.routes.admin.settings_service.get_float", lambda key, default, *a: default)
    response = client.post("/admin/foods/import/preview", headers=auth,
                           files={"file": ("foods.csv", text.encode("utf-8"), "text/csv")})
    assert response.status_code == 200, response.text
    assert response.json()["can_commit"] and calls == ["foods.preview"]


def test_commit_requires_untampered_preview_and_keeps_key(client, profiles, monkeypatch):
    uid, auth = headers(profiles, "content_admin")
    key = str(uuid.uuid4())
    calls = []
    monkeypatch.setattr(service, "rpc", lambda actor, op, data: calls.append((op, data)) or {"processed": 1})
    token = service.sign_preview(uid, [{"food": food()}])
    for _ in range(2):
        assert client.post("/admin/foods/import/commit", headers=auth,
                           json={"idempotency_key": key, "preview_token": token}).status_code == 200
    assert calls[0] == calls[1]
    assert calls[0][1]["idempotency_key"] == key
    assert client.post("/admin/foods/import/commit", headers=auth,
                       json={"idempotency_key": key, "preview_token": token + "x"}).status_code == 422
    assert len(calls) == 2


def test_no_admin_route_to_read_chat_or_private_images():
    paths = [p for p in app.openapi()["paths"] if p.startswith("/admin/")]
    # Đợt 2 chỉ mở tin đã bị báo cáo và ảnh phản hồi có đồng ý; vẫn không có route đọc bữa ăn hay hội thoại thường.
    assert not any("meal" in p for p in paths)
    assert {p for p in paths if "chat" in p} == {"/admin/chat/reported", "/admin/chat/reported/{message_id}/review"}
    assert {p for p in paths if "feedback" in p} == {"/admin/feedback", "/admin/feedback/{feedback_id}",
                                                     "/admin/feedback/{feedback_id}/image", "/admin/feedback/export"}


def test_admin_stats_date_boundaries(client, profiles, monkeypatch):
    _, auth = headers(profiles, "support")
    calls = []
    monkeypatch.setattr(service, "rpc", lambda actor, op, data: calls.append(data) or {})
    assert client.get("/admin/stats/overview?from=2026-10-01&to=2026-10-02", headers=auth).status_code == 200
    assert calls[0] == {"from": "2026-10-01T00:00:00+07:00", "to": "2026-10-03T00:00:00+07:00"}
    assert client.get("/admin/stats/overview?from=2026-10-03&to=2026-10-02", headers=auth).status_code == 422


def test_rate_limiter_passes_hash_to_database(monkeypatch):
    db = Mock()
    db.rpc.return_value.execute.return_value.data = False
    monkeypatch.setattr(service, "get_admin_client", lambda: db)
    with pytest.raises(AppError) as exc:
        service.check_rate("admin-login-email:private@example.test", 5, 300)
    assert exc.value.status_code == 429
    assert "private" not in json.dumps(db.rpc.call_args.kwargs)
    assert len(db.rpc.call_args.args[1]["p_key"]) == 64


def test_missing_food_exception_returns_404_without_exposing_database_details(monkeypatch):
    from postgrest.exceptions import APIError
    db = Mock()
    db.rpc.return_value.execute.side_effect = APIError({"code": "P0002", "message": "private database detail"})
    monkeypatch.setattr(service, "get_admin_client", lambda: db)
    with pytest.raises(AppError) as caught:
        service.rpc(str(uuid.uuid4()), "foods.save", {"id": 99})
    assert caught.value.status_code == 404
    assert caught.value.code == "NOT_FOUND"
    assert "private" not in caught.value.message


def test_business_conflict_returns_409_without_retry_or_database_details(monkeypatch):
    from postgrest.exceptions import APIError
    db = Mock()
    db.rpc.return_value.execute.side_effect = APIError({"code": "PT409", "message": "private database detail"})
    monkeypatch.setattr(service, "get_admin_client", lambda: db)
    with pytest.raises(AppError) as caught:
        service.rpc(str(uuid.uuid4()), "foods.commit", {})
    assert caught.value.status_code == 409
    assert caught.value.code == "ADMIN_CONFLICT"
    assert "private" not in caught.value.message
    assert db.rpc.return_value.execute.call_count == 1


def test_failed_admin_login_is_audited_once(client, monkeypatch):
    from app.api.routes import admin
    events = []
    monkeypatch.setattr(service, "audit_event", lambda *a, **kw: events.append(a[1]))
    def reject(body, request):
        raise AppError(401, "INVALID_CREDENTIALS", "Sai email hoặc mật khẩu")
    monkeypatch.setattr(admin, "user_login", reject)
    response = client.post("/admin/login", json={"email": "admin@example.test", "password": "sai-mat-khau"})
    assert response.status_code == 401
    assert events == ["admin.login.failed"]


def test_food_check_violation_is_invalid_data_not_permission_denial(monkeypatch):
    from postgrest.exceptions import APIError
    db = Mock()
    db.rpc.return_value.execute.side_effect = APIError({"code": "23514", "message": "check"})
    events = []
    monkeypatch.setattr(service, "get_admin_client", lambda: db)
    monkeypatch.setattr(service, "audit_event", lambda *a, **kw: events.append(a))
    with pytest.raises(AppError) as caught:
        service.rpc(str(uuid.uuid4()), "foods.save", {})
    assert caught.value.status_code == 422 and events == []
    with pytest.raises(AppError) as caught:
        service.rpc("actor", "users.role", {})
    assert caught.value.code == "PROTECTED_ADMIN" and events == [("actor", "admin.operation.denied", "users.role")]


def test_preview_warns_when_import_updates_soft_deleted_food(client, profiles, monkeypatch):
    _, auth = headers(profiles, "content_admin")
    data = FoodWrite.model_validate(food()).model_dump(mode="json")
    monkeypatch.setattr(service, "rpc", lambda actor, op, payload: [{
        "food": data, "action": "update", "expected_updated_at": "2026-10-01T00:00:00+00:00",
        "deleted": True, "duplicates": [], "conflict": False}])
    monkeypatch.setattr("app.api.routes.admin.settings_service.get_float", lambda key, default, *a: default)
    response = client.post("/admin/foods/import/preview", headers=auth,
                           files={"file": ("foods.csv", imp.export_csv([data]).encode("utf-8"), "text/csv")})
    row = response.json()["rows"][0]
    assert row["action"] == "update" and any("xóa mềm" in w for w in row["warnings"])
    assert response.json()["can_commit"]


def test_food_image_storage_failure_returns_503_without_linking(client, profiles, monkeypatch):
    from PIL import Image
    from app.api.routes import admin
    _, auth = headers(profiles, "content_admin")
    raw = io.BytesIO()
    Image.new("RGB", (8, 8), "red").save(raw, "PNG")
    db = Mock()
    db.storage.from_.return_value.upload.side_effect = RuntimeError("storage down")
    monkeypatch.setattr(admin, "get_admin_client", lambda: db)
    calls = []
    monkeypatch.setattr(service, "rpc", lambda actor, op, payload: calls.append(op) or {"id": 1})
    response = client.post("/admin/foods/1/image", headers=auth,
                           files={"file": ("image.png", raw.getvalue(), "image/png")})
    assert response.status_code == 503 and response.json()["error"]["code"] == "IMAGE_UPLOAD_FAILED"
    assert calls == ["foods.detail"]


def test_reset_password_sends_reason_to_audited_rpc(client, profiles, monkeypatch):
    from app.api.routes import admin
    _, auth = headers(profiles, "support")
    calls = []
    monkeypatch.setattr(service, "rpc", lambda actor, op, payload: calls.append((op, payload)) or {"email": "u@example.test"})
    monkeypatch.setattr(admin, "new_auth_client", lambda: Mock())
    target = str(uuid.uuid4())
    response = client.post(f"/admin/users/{target}/reset-password", headers=auth,
                           json={"reason": "Người dùng yêu cầu qua hỗ trợ"})
    assert response.status_code == 200
    assert calls == [("users.reset.requested", {"id": target, "reason": "Người dùng yêu cầu qua hỗ trợ"})]
