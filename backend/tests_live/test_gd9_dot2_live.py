"""Supabase thật sau migration 13. Chỉ chạy RUN_LIVE_TESTS=1, trên project test riêng; không gọi Gemini."""
import os
import uuid
from datetime import datetime, timedelta, timezone

import pytest

from app.core.config import get_settings
from app.core.errors import AppError
from app.core.supabase_client import get_admin_client, get_user_client
from app.services import admin_service as service
from tests_live.conftest import LiveUser

TEST_REF = "xlyfwvknsbxtdkyujfdc"
NOW = datetime.now(timezone.utc)
RANGE = {"from": (NOW - timedelta(days=1)).isoformat(), "to": (NOW + timedelta(days=1)).isoformat()}


@pytest.fixture(scope="module")
def db():
    assert os.environ.get("GD9_TEST_PROJECT_REF") == TEST_REF and TEST_REF in get_settings().supabase_url
    return get_admin_client()


@pytest.fixture(scope="module")
def root(db):
    return db.table("profiles").select("id").eq("role", "super_admin").eq("is_locked", False).limit(1).execute().data[0]["id"]


@pytest.fixture(scope="module")
def people(client, db, root):
    made = {}
    try:
        for role in ("user", "support", "content_admin"):
            made[role] = LiveUser(client, "dot2-" + role)
            if role != "user":
                service.rpc(root, "users.role", {"id": made[role].id, "role": role, "reason": "Fixture kiểm thử Đợt 2"})
        yield made
    finally:
        for person in made.values():
            person.cleanup()


def suggestion(db, owner, name=None):
    name = name or "Mon de xuat " + uuid.uuid4().hex[:10]
    return db.table("foods").insert({
        "name_vi": name, "category": "dot2-test", "kcal_100g": 100, "protein_100g": 5, "carb_100g": 10, "fat_100g": 4,
        "source": "custom", "owner_id": owner, "created_by": owner, "status": "pending",
        "suggested_at": NOW.isoformat()}).execute().data[0]


def public_food(db, name=None):
    code = "dot2-" + uuid.uuid4().hex[:10]
    return db.table("foods").insert({
        "code": code, "name_vi": name or code, "category": "dot2-test", "kcal_100g": 100, "protein_100g": 5, "carb_100g": 10,
        "fat_100g": 4, "source": "custom", "source_ref": "Kiểm thử Đợt 2"}).execute().data[0]


def remove_food(db, food_id):
    db.table("meal_items").delete().eq("food_id", food_id).execute()
    db.table("food_aliases").delete().eq("food_id", food_id).execute()
    db.table("foods").delete().eq("id", food_id).execute()


def approve_body(food, code):
    return {"id": food["id"], "code": code, "name_vi": food["name_vi"], "name_en": None, "category": "dot2-test",
            "food_kind": "dish", "kcal_100g": 120, "protein_100g": 5, "carb_100g": 10, "fat_100g": 4, "fiber_100g": None,
            "sodium_mg_100g": None, "default_serving_g": 100, "serving_label": None, "source": "custom",
            "source_ref": "Admin xác minh", "needs_verification": False, "ingredient_tags": ["peanut", "fish"]}


def notes(db, uid):
    return db.table("user_notifications").select("title,body").eq("user_id", uid).execute().data


def audit(db, entity_id, action):
    return db.table("audit_logs").select("before,after,actor_id").eq("entity_id", str(entity_id)).eq("action", action).execute().data


def test_a05_list_hides_owner_approve_notifies_and_audits(db, people):
    user, admin = people["user"], people["content_admin"]
    food = suggestion(db, user.id)
    try:
        items = service.rpc(admin.id, "suggestions.list", {"page_size": 100})["items"]
        row = next(i for i in items if i["id"] == food["id"])
        assert "owner_id" not in row and "created_by" not in row and row["duplicates"] == []
        code = "dot2-" + uuid.uuid4().hex[:10]
        service.rpc(admin.id, "suggestions.approve", approve_body(food, code))
        saved = db.table("foods").select("*").eq("id", food["id"]).execute().data[0]
        assert saved["owner_id"] is None and saved["status"] == "approved" and float(saved["kcal_100g"]) == 120
        assert saved["code"] == code and saved["reviewed_by"] == admin.id
        assert sorted(saved["ingredient_tags"]) == ["fish", "peanut"]
        assert any("đã được duyệt" in n["title"] for n in notes(db, user.id))
        assert audit(db, food["id"], "suggestions.approve")[0]["actor_id"] == admin.id
        with pytest.raises(AppError) as again:   # Duyệt lần hai không còn là đề xuất chờ.
            service.rpc(admin.id, "suggestions.approve", approve_body(food, code))
        assert again.value.status_code == 404
    finally:
        remove_food(db, food["id"])


def test_a05_reject_keeps_private_food_with_reason(db, people):
    user, admin = people["user"], people["content_admin"]
    food = suggestion(db, user.id)
    try:
        service.rpc(admin.id, "suggestions.reject", {"id": food["id"], "reason": "Số liệu chưa có nguồn"})
        saved = db.table("foods").select("*").eq("id", food["id"]).execute().data[0]
        assert saved["status"] == "rejected" and saved["reject_reason"] == "Số liệu chưa có nguồn"
        assert saved["owner_id"] == user.id
        assert any("Số liệu chưa có nguồn" in n["body"] for n in notes(db, user.id))
    finally:
        remove_food(db, food["id"])


def test_a05_merge_adds_alias_and_shows_duplicate(db, people):
    user, admin = people["user"], people["content_admin"]
    tag = uuid.uuid4().hex[:10]
    target = public_food(db, "Pho bo " + tag)
    food = suggestion(db, user.id, "Pho bo tai " + tag)
    try:
        items = service.rpc(admin.id, "suggestions.list", {"page_size": 100})["items"]
        duplicates = next(i for i in items if i["id"] == food["id"])["duplicates"]
        assert target["id"] in [d["id"] for d in duplicates]
        service.rpc(admin.id, "suggestions.merge", {"id": food["id"], "target_id": target["id"]})
        saved = db.table("foods").select("status,reject_reason,owner_id").eq("id", food["id"]).execute().data[0]
        assert saved["status"] == "rejected" and "Đã gộp" in saved["reject_reason"] and saved["owner_id"] == user.id
        aliases = db.table("food_aliases").select("alias").eq("food_id", target["id"]).execute().data
        assert food["name_vi"] in [a["alias"] for a in aliases]
    finally:
        remove_food(db, food["id"])
        remove_food(db, target["id"])


def test_a06_consent_controls_training_view_and_export(db, people):
    user, admin = people["user"], people["content_admin"]
    user_db = get_user_client(user.headers["Authorization"].split()[1])
    user_db.table("profiles").update({"share_images_for_training": True}).eq("id", user.id).execute()
    path = f"{user.id}/dot2/{uuid.uuid4().hex}.jpg"
    feedback = db.table("ai_feedback").insert({"user_id": user.id, "image_path": path, "ai_label": "Bun", "correct_label": "Pho",
                                               "can_use_for_training": True, "status": "pending"}).execute().data[0]
    fid = feedback["id"]
    try:
        row = next(i for i in service.rpc(admin.id, "feedback.list", {"status": "pending", "page_size": 100})["items"] if i["id"] == fid)
        assert row["has_image"] is True and "user_id" not in row and "image_path" not in row
        service.rpc(admin.id, "feedback.review", {"id": fid, "status": "accepted", "correct_label": "Pho bo", "in_training": True})
        assert service.rpc(admin.id, "feedback.image", {"id": fid})["path"] == path
        assert fid in [i["id"] for i in service.rpc(admin.id, "feedback.export")["items"]]
        assert audit(db, fid, "feedback.image") and audit(db, fid, "feedback.review")

        # Rút đồng ý bằng chính phiên người dùng: loại khỏi tập, chặn xem và xuất.
        user_db.table("profiles").update({"share_images_for_training": False}).eq("id", user.id).execute()
        saved = db.table("ai_feedback").select("*").eq("id", fid).execute().data[0]
        assert saved["in_training"] is False and saved["can_use_for_training"] is False
        with pytest.raises(AppError) as denied:
            service.rpc(admin.id, "feedback.image", {"id": fid})
        assert denied.value.status_code == 403
        assert fid not in [i["id"] for i in service.rpc(admin.id, "feedback.export")["items"]]
        with pytest.raises(AppError) as blocked:
            service.rpc(admin.id, "feedback.review", {"id": fid, "status": "accepted", "in_training": True})
        assert blocked.value.status_code == 409

        # Bật lại đồng ý không tự đưa phản hồi cũ vào lại.
        user_db.table("profiles").update({"share_images_for_training": True}).eq("id", user.id).execute()
        assert fid not in [i["id"] for i in service.rpc(admin.id, "feedback.export")["items"]]
    finally:
        db.table("ai_feedback").delete().eq("id", fid).execute()
        user_db.table("profiles").update({"share_images_for_training": False}).eq("id", user.id).execute()


def test_a08_only_reported_messages_without_identity(db, people, root):
    user = people["user"]
    marker = uuid.uuid4().hex
    rows = db.table("chat_messages").insert([
        {"user_id": user.id, "role": "assistant", "content": "bao cao " + marker, "is_reported": True, "report_reason": "Sai"},
        {"user_id": user.id, "role": "user", "content": "rieng tu " + marker, "is_reported": False, "report_reason": None}]).execute().data
    reported, private = rows[0]["id"], rows[1]["id"]
    try:
        items = service.rpc(root, "chat.reported", {"page_size": 100})["items"]
        ids = [i["id"] for i in items]
        assert reported in ids and private not in ids
        assert "user_id" not in next(i for i in items if i["id"] == reported)
        with pytest.raises(AppError) as missing:
            service.rpc(root, "chat.review", {"id": private})
        assert missing.value.status_code == 404
        service.rpc(root, "chat.review", {"id": reported})
        assert reported not in [i["id"] for i in service.rpc(root, "chat.reported", {"page_size": 100})["items"]]
        assert reported in [i["id"] for i in service.rpc(root, "chat.reported", {"page_size": 100, "include_reviewed": True})["items"]]
    finally:
        db.table("chat_messages").delete().in_("id", [reported, private]).execute()


def test_a08_a13_settings_versions_restore_and_audit(db, root):
    before = db.table("app_settings").select("value").eq("key", "chat_system_prompt").execute().data
    old_limit = db.table("app_settings").select("value").eq("key", "daily_chat_limit").execute().data[0]["value"]
    first, second = "Prompt A " + uuid.uuid4().hex, "Prompt B " + uuid.uuid4().hex
    seen = []
    try:
        service.rpc(root, "settings.save", {"key": "chat_system_prompt", "value": first})
        service.rpc(root, "settings.save", {"key": "chat_system_prompt", "value": second})
        versions = service.rpc(root, "prompts.list")["items"]
        seen = [v["id"] for v in versions if v["content"] in (first, second)]
        assert len(seen) == 2
        old = next(v["id"] for v in versions if v["content"] == first)
        service.rpc(root, "prompts.restore", {"id": old})
        assert db.table("app_settings").select("value").eq("key", "chat_system_prompt").execute().data[0]["value"] == first
        seen = [v["id"] for v in service.rpc(root, "prompts.list")["items"] if v["content"] in (first, second)]
        assert len(seen) == 3

        service.rpc(root, "settings.save", {"key": "daily_chat_limit", "value": old_limit})
        assert audit(db, "daily_chat_limit", "settings.save")
        with pytest.raises(AppError) as unknown:
            service.rpc(root, "settings.save", {"key": "gemini_model", "value": "x"})
        assert unknown.value.status_code == 422
    finally:
        if seen:
            db.table("admin_prompt_versions").delete().in_("id", seen).execute()
        if before:
            db.table("app_settings").update({"value": before[0]["value"]}).eq("key", "chat_system_prompt").execute()
        else:
            db.table("app_settings").delete().eq("key", "chat_system_prompt").execute()


def test_sql_rechecks_permissions(people):
    denied = [("support", "suggestions.list"), ("support", "feedback.list"), ("support", "settings.list"),
              ("content_admin", "settings.list"), ("content_admin", "chat.reported"), ("content_admin", "ai.usage"),
              ("content_admin", "reports.summary"), ("user", "suggestions.list"), ("user", "feedback.export")]
    for role, operation in denied:
        with pytest.raises(AppError) as error:
            service.rpc(people[role].id, operation, RANGE)
        assert error.value.status_code == 403, (role, operation)


def test_a07_a11_aggregates_exclude_private_foods(db, people, root):
    user = people["user"]
    marker = uuid.uuid4().hex[:10]
    common = public_food(db, "Mon chung " + marker)
    private = suggestion(db, user.id, "Mon rieng " + marker)
    requests = db.table("ai_requests").insert([
        {"user_id": user.id, "kind": "recognize", "status": "success", "latency_ms": 100, "model": "x"},
        {"user_id": user.id, "kind": "recognize", "status": "quota", "latency_ms": 900, "error": "dot2-" + marker, "model": "x"},
    ]).execute().data
    meal = db.table("meals").insert({"user_id": user.id, "meal_type": "lunch", "eaten_at": NOW.isoformat(), "source": "ai"}).execute().data[0]
    try:
        db.table("meal_items").insert([
            {"meal_id": meal["id"], "food_id": common["id"], "name_snapshot": "Mon chung", "ai_label": "Mon khac", "grams": 100},
            {"meal_id": meal["id"], "food_id": private["id"], "name_snapshot": "Rieng", "ai_label": "Rieng", "grams": 100},
        ]).execute()
        usage = service.rpc(root, "ai.usage", RANGE)
        recognize = next(k for k in usage["by_kind"] if k["kind"] == "recognize")
        assert recognize["quota"] >= 1 and recognize["success"] >= 1 and recognize["p95_ms"] >= 100
        assert any(e["code"] == "dot2-" + marker for e in usage["errors"])
        assert usage["edit"]["items"] >= 2 and usage["edit"]["edited"] >= 1
        report = service.rpc(root, "reports.summary", {**RANGE, "group": "week"})
        names = [f["name"] for f in report["top_foods"]]
        assert common["name_vi"] in names and private["name_vi"] not in names
        assert report["periods"] and "user_id" not in str(report)
    finally:
        db.table("meals").delete().eq("id", meal["id"]).execute()
        db.table("ai_requests").delete().in_("id", [r["id"] for r in requests]).execute()
        remove_food(db, common["id"])
        remove_food(db, private["id"])
