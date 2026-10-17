"""RPC/RLS thật sau migration 11; Gemini giả. Chỉ chạy khi RUN_LIVE_TESTS=1."""
import uuid
from concurrent.futures import ThreadPoolExecutor
from threading import Event
import pytest
from postgrest.exceptions import APIError
from app.api.routes import assistant_deps
from app.core.supabase_client import get_admin_client, get_user_client
from tests_live.test_gd8_live import ScriptLlm


@pytest.fixture
def live_ai(client, users):
    old = client.app.dependency_overrides.get(assistant_deps.get_llm)
    fake = ScriptLlm()
    client.app.dependency_overrides[assistant_deps.get_llm] = lambda: fake
    for user in users:
        policy = client.get("/ai/consent", headers=user.headers).json()
        assert client.post("/ai/consent", json={"version": policy["required_version"]}, headers=user.headers).status_code == 200
    yield fake
    if old is None:
        client.app.dependency_overrides.pop(assistant_deps.get_llm, None)
    else:
        client.app.dependency_overrides[assistant_deps.get_llm] = old


def test_rpc_replay_and_user_cannot_claim_or_edit_consent(client, users, live_ai):
    a, b = users
    body = {"message": "Ăn sáng gì?", "client_message_id": str(uuid.uuid4())}
    first = client.post("/chat", json=body, headers=a.headers)
    assert first.status_code == 200, first.text
    count = live_ai.calls
    again = client.post("/chat", json=body, headers=a.headers)
    assert again.json() == first.json() and live_ai.calls == count
    assert client.post("/chat", json=body, headers=b.headers).status_code == 200
    b_db = get_user_client(b.headers["Authorization"].split(" ", 1)[1])
    assert b_db.table("ai_consents").select("user_id").eq("user_id", a.id).execute().data == []
    with pytest.raises(APIError):
        b_db.table("ai_consents").upsert({"user_id": b.id, "version": "forged"}).execute()
    with pytest.raises(APIError):
        b_db.rpc("claim_ai_operation", {"p_user_id": a.id, "p_client_id": str(uuid.uuid4()),
                                       "p_kind": "chat", "p_hash": "forged"}).execute()
    assert client.delete("/chat/history", headers=a.headers).status_code == 204
    assert client.post("/chat", json=body, headers=a.headers).status_code == 410
    stored = get_admin_client().table("ai_operations").select("response").eq("user_id", a.id).execute().data
    assert not any("user_message" in str(r["response"]) for r in stored)


def test_concurrent_same_id_calls_ai_once(client, users, live_ai):
    a, _ = users
    entered, release = Event(), Event()
    original = live_ai.generate
    def slow(**kwargs):
        entered.set()
        assert release.wait(20), "Test không giải phóng Gemini giả"
        return original(**kwargs)
    live_ai.generate = slow
    body = {"message": "Gợi ý bữa sáng", "client_message_id": str(uuid.uuid4())}
    with ThreadPoolExecutor(max_workers=2) as pool:
        first = pool.submit(client.post, "/chat", json=body, headers=a.headers)
        try:
            assert entered.wait(15)
            second = client.post("/chat", json=body, headers=a.headers)
            assert second.status_code == 409 and second.json()["error"]["code"] == "REQUEST_IN_PROGRESS"
            assert client.delete("/chat/history", headers=a.headers).status_code == 409
        finally:
            release.set()
        result = first.result(timeout=20)
    assert result.status_code == 200, result.text
    assert live_ai.calls == 1
    assert client.post("/chat", json=body, headers=a.headers).json() == result.json()


def test_revocation_blocks_gemini_endpoints_but_keeps_reads(client, users, live_ai):
    a, b = users
    revoked = client.delete("/ai/consent", headers=a.headers)
    assert revoked.status_code == 200
    assert revoked.json()["accepted"] is False and revoked.json()["revoked_at"]
    for path, body in (("/chat", {"message": "Ăn sáng gì?"}), ("/menu/suggest", {"days": 1})):
        response = client.post(path, json=body, headers=a.headers)
        assert response.status_code == 403 and response.json()["error"]["code"] == "AI_CONSENT_REQUIRED"
    for path in ("/insights/daily", "/insights/weekly"):
        assert client.get(path, headers=a.headers).status_code == 403
    image = client.post("/ai/recognize", headers=a.headers, files={"image": ("test.jpg", b"test", "image/jpeg")})
    assert image.status_code == 403 and image.json()["error"]["code"] == "AI_CONSENT_REQUIRED"
    assert live_ai.calls == 0
    assert client.get("/chat/history", headers=a.headers).status_code == 200
    assert client.get("/menu", headers=a.headers).status_code == 200
    assert client.get("/ai/consent", headers=b.headers).json()["accepted"] is True
