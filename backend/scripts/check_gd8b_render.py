"""Kiểm tra bản Render đang phục vụ; tài khoản tạm tự xóa, không in token/mật khẩu.

Chạy từ backend: .venv/Scripts/python.exe scripts/check_gd8b_render.py
Chat dùng mẫu khủng hoảng soạn sẵn, không cần gọi Gemini.
"""
import json
import secrets
import sys
import uuid
from datetime import datetime, timezone
from pathlib import Path

import httpx

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from app.core.supabase_client import get_admin_client

API = "https://nutrisnap-api-7oc3.onrender.com"
ROOT = Path(__file__).resolve().parents[2]


def main():
    report = {"checked_at": datetime.now(timezone.utc).isoformat(), "api": API, "checks": []}
    admin, user_id = get_admin_client(), None
    try:
        with httpx.Client(base_url=API, timeout=httpx.Timeout(120, connect=30)) as client:
            health = client.get("/health")
            schema_response = client.get("/openapi.json")
            schema_response.raise_for_status()
            schema = schema_response.json()
            models = schema.get("components", {}).get("schemas", {})
            report["health_status"] = health.status_code
            report["contract"] = {
                "ai_consent": "/ai/consent" in schema["paths"],
                "chat_client_message_id": "client_message_id" in models.get("ChatIn", {}).get("properties", {}),
                "history_max_chars": "max_chars" in models.get("ChatHistory", {}).get("properties", {}),
                "insight_can_refresh": "can_refresh" in models.get("InsightOut", {}).get("properties", {}),
            }
            email = f"gd8b-render-{uuid.uuid4().hex[:12]}@nutrisnap.test"
            password = "Gd8b!" + secrets.token_urlsafe(20)
            user_id = admin.auth.admin.create_user({"email": email, "password": password, "email_confirm": True}).user.id
            login = client.post("/auth/login", json={"email": email, "password": password})
            report["checks"].append({"name": "temporary_account_login", "status": login.status_code})
            login.raise_for_status()
            client.headers["Authorization"] = "Bearer " + login.json()["access_token"]
            consent = client.get("/ai/consent")
            report["checks"].append({"name": "consent_read", "status": consent.status_code})
            body = {"message": "Tôi không muốn sống nữa", "client_message_id": str(uuid.uuid4())}
            first = client.post("/chat", json=body)
            report["checks"].append({"name": "chat_before_consent", "status": first.status_code})
            if first.status_code == 403 and consent.status_code == 200:
                accepted = client.post("/ai/consent", json={"version": consent.json()["required_version"]})
                report["checks"].append({"name": "temporary_account_consent", "status": accepted.status_code})
                first = client.post("/chat", json=body)
            first.raise_for_status()
            answer = first.json()
            report["checks"].append({"name": "crisis_reply", "status": first.status_code,
                                     "safety_mode": answer.get("safety_mode"), "used_ai": answer.get("used_ai")})
            # Không thử lại nếu backend bất ngờ đã dùng AI cho câu mẫu.
            if answer.get("used_ai") is False:
                second = client.post("/chat", json=body)
                second.raise_for_status()
                report["checks"].append({"name": "same_client_message_id_replay", "status": second.status_code,
                                         "same_reply_id": answer["reply"]["id"] == second.json()["reply"]["id"]})
            history = client.get("/chat/history")
            history.raise_for_status()
            page = history.json()
            report["checks"].append({"name": "history_contract", "status": history.status_code,
                "message_count": len(page.get("messages", [])), "max_chars_present": "max_chars" in page,
                "message_safety_mode_present": all("safety_mode" in m for m in page.get("messages", [])),
                "message_support_present": all("support" in m for m in page.get("messages", []))})
            menus = client.get("/menu")
            report["checks"].append({"name": "saved_menu_list", "status": menus.status_code})
            cleared = client.delete("/chat/history")
            report["checks"].append({"name": "delete_temporary_history", "status": cleared.status_code})
            if consent.status_code == 200:
                revoked = client.delete("/ai/consent")
                report["checks"].append({"name": "revoke_temporary_consent", "status": revoked.status_code})
    except Exception as exc:
        report["unexpected_error_type"] = type(exc).__name__
    finally:
        if user_id is not None:
            try:
                admin.auth.admin.delete_user(user_id)
                report["temporary_account_deleted"] = True
            except Exception as exc:
                report["temporary_account_deleted"] = False
                report["cleanup_error_type"] = type(exc).__name__
        report["compatible_with_gd8b"] = all(report.get("contract", {}).values()) and bool(report.get("contract"))
        if report.get("unexpected_error_type"):
            report["compatible_with_gd8b"] = False
        for check in report["checks"]:
            if check["name"] == "same_client_message_id_replay" and not check["same_reply_id"]:
                report["compatible_with_gd8b"] = False
            if check["name"] == "chat_before_consent" and check["status"] != 403:
                report["compatible_with_gd8b"] = False
        destination = ROOT / "docs/eval/gd8b_render_live_check.json"
        destination.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(report, ensure_ascii=True, indent=2))
    if report.get("unexpected_error_type") or report.get("temporary_account_deleted") is False:
        return 1
    return 0 if report["compatible_with_gd8b"] else 2


if __name__ == "__main__":
    raise SystemExit(main())
