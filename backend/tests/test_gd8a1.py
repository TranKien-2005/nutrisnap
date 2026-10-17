"""8A.1: hợp đồng, đồng ý, gửi lại; Gemini giả, không đọc dữ liệu thật."""
import uuid
import pytest
from tests.test_gd8_assistant import api, store, no_db_settings, H, TODAY
from tests.gd8_fakes import FakeAiRepo, FakeLlm, quota_error
from app.services import ai_policy, idempotency
from app.core.errors import AppError


def test_history_has_mode_support_no_flags_and_dynamic_max_chars(api):
    from app.services import settings_service as cfg
    cfg.override("chat_max_chars", 600)
    r = api.post("/chat", json={"message": "Tôi không muốn sống nữa"}, headers=H())
    assert r.status_code == 200
    cfg.override("crisis_support", {"adult": {"lines": [{"name": "Cấp cứu", "number": "115", "note": "mới"}]}})
    out = api.get("/chat/history", headers=H()).json()
    assert out["max_chars"] == 600
    m = out["messages"][0]
    assert m["safety_mode"] == "crisis" and m["flags"] == []
    assert m["support"]["lines"][0]["note"] == "mới"


def test_chat_retry_exact_result_once_and_conflict(api):
    body = {"message": "Ăn sáng gì?", "client_message_id": str(uuid.uuid4())}
    a = api.post("/chat", json=body, headers=H())
    b = api.post("/chat", json=body, headers=H())
    assert a.status_code == b.status_code == 200 and a.json() == b.json()
    assert len(api.holder["llm"].calls) == 1 and len(api.store.messages) == 2
    c = api.post("/chat", json={**body, "message": "khác"}, headers=H())
    assert c.status_code == 409 and c.json()["error"]["code"] == "CLIENT_MESSAGE_ID_CONFLICT"
    assert api.post("/chat", json=body, headers=H("user-b")).status_code == 200
    assert len(api.holder["llm"].calls) == 2


def test_pending_never_reexecutes(api):
    repo = FakeAiRepo(api.store, "user-a")
    key = uuid.uuid4()
    def reenter():
        with pytest.raises(AppError) as err:
            idempotency.execute(repo, "chat", key, {"message": "a"}, lambda: pytest.fail("gọi lại"))
        assert err.value.code == "REQUEST_IN_PROGRESS"
        return {"saved": 1}
    assert idempotency.execute(repo, "chat", key, {"message": "a"}, reenter) == {"saved": 1}


def test_menu_retry_does_not_call_ai(api):
    api.holder["llm"] = FakeLlm({"days": [{"day_index": 1, "meals": [
        {"meal_type": "breakfast", "items": [{"food_id": 1, "servings": 1}]},
        {"meal_type": "lunch", "items": [{"food_id": 2, "servings": 1}]},
        {"meal_type": "dinner", "items": [{"food_id": 19, "servings": 1}]}]}]})
    body = {"days": 1, "client_message_id": str(uuid.uuid4())}
    a = api.post("/menu/suggest", json=body, headers=H())
    assert a.status_code == 200, a.text
    count = len(api.holder["llm"].calls)
    b = api.post("/menu/suggest", json=body, headers=H())
    assert a.json() == b.json() and len(api.holder["llm"].calls) == count


def test_consent_revoke_blocks_all_ai_and_preserves_history(api):
    api.store.consents["user-a"] = {}
    assert not api.get("/ai/consent", headers=H()).json()["accepted"]
    for path, body in (("/chat", {"message": "hello"}), ("/menu/suggest", {"days": 1})):
        assert api.post(path, json=body, headers=H()).json()["error"]["code"] == "AI_CONSENT_REQUIRED"
    assert api.get("/insights/daily", headers=H()).status_code == 403
    assert api.post("/ai/consent", json={"version": "old"}, headers=H()).status_code == 409
    accepted = api.post("/ai/consent", json={"version": ai_policy.VERSION}, headers=H()).json()
    assert accepted["accepted"] and accepted["accepted_at"]
    assert api.post("/chat", json={"message": "hello"}, headers=H()).status_code == 200
    assert not api.delete("/ai/consent", headers=H()).json()["accepted"]
    assert api.post("/chat", json={"message": "hello"}, headers=H()).status_code == 403
    assert len(api.get("/chat/history", headers=H()).json()["messages"]) == 2
    assert api.holder["llm"].calls and len(api.holder["llm"].calls) == 1


def test_definitive_failure_replay_no_charge(api):
    api.holder["llm"] = FakeLlm(quota_error())
    body = {"message": "hello", "client_message_id": str(uuid.uuid4())}
    a = api.post("/chat", json=body, headers=H())
    b = api.post("/chat", json=body, headers=H())
    assert a.status_code == b.status_code == 503
    assert len(api.holder["llm"].calls) == 1 and not api.store.messages


def test_insight_existing_remaining_kept_no_unnecessary_alias(api):
    out = api.get("/insights/daily", headers=H()).json()
    assert "refresh_remaining" in out and "refreshes_left" not in out
    assert out["can_refresh"] is False


def test_deleted_history_cannot_be_replayed(api):
    body = {"message": "Ăn sáng gì?", "client_message_id": str(uuid.uuid4())}
    assert api.post("/chat", json=body, headers=H()).status_code == 200
    assert api.delete("/chat/history", headers=H()).status_code == 204
    assert api.get("/chat/history", headers=H()).json()["messages"] == []
    assert api.post("/chat", json=body, headers=H()).status_code == 410
    assert len(api.holder["llm"].calls) == 1
    assert all("user_message" not in str(op["response"]) for op in api.store.operations.values())


def test_revoke_blocks_recognition_before_image_sent(api):
    api.store.consents["user-a"] = {}
    r = api.post("/ai/recognize", headers=H(), files={"image": ("a.jpg", b"not an image", "image/jpeg")})
    assert r.status_code == 403 and r.json()["error"]["code"] == "AI_CONSENT_REQUIRED"


def test_contextual_support_is_structured_without_changing_primary_lines(api):
    from app.services import safety
    assert [x["number"] for x in safety.crisis_support_for(None, "minor")["context_lines"]] == ["115"]
    assert [x["number"] for x in safety.crisis_support_for(None, "unknown")["context_lines"]] == ["111"]


def test_real_repo_uses_authenticated_user_for_claim_and_consent(monkeypatch):
    from app.services.ai_repo import AiRepo
    from app.services import ai_repo
    from app.core.config import get_settings
    from app.api.deps import CurrentUser
    from types import SimpleNamespace
    calls = []
    class Db:
        def rpc(self, name, body):
            calls.append((name, body))
            return SimpleNamespace(execute=lambda: SimpleNamespace(data={"claimed": True}))
    monkeypatch.setattr(ai_repo, "get_admin_client", lambda: Db())
    repo = AiRepo(CurrentUser("trusted-user", None, "user", "token"), get_settings())
    assert repo.claim_operation("uuid", "chat", "hash")["claimed"]
    assert calls[0][1]["p_user_id"] == "trusted-user"


def test_check_only_reports_refresh_permission_without_calling_ai(api):
    from app.services import settings_service as cfg
    from tests.gd8_fakes import day_stats
    cfg.override("insight_min_refresh_minutes", 0)
    a = api.get("/insights/daily", headers=H())
    assert a.status_code == 200
    count = len(api.holder["llm"].calls)
    api.store.day[("user-a", TODAY)] = day_stats(TODAY, kcal=1600)
    b = api.get("/insights/daily?auto_refresh=false", headers=H()).json()
    assert b["stale"] and b["can_refresh"] and b["refresh_remaining"] > 0
    assert len(api.holder["llm"].calls) == count
    cfg.override("ai_daily_budget", 0)
    assert not api.get("/insights/daily?auto_refresh=false", headers=H()).json()["can_refresh"]
