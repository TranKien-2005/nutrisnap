"""Xuất mã đầy đủ và JSON mẫu cho bàn giao GĐ8B; chỉ dùng API/repository/Gemini giả.

Chạy từ thư mục gốc: backend/.venv/Scripts/python.exe backend/scripts/export_gd8b.py
Không xuất .env, local.properties, token hay nội dung từ server thật.
"""
import json
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "backend"))


def examples():
    # conftest đặt cấu hình giả TRƯỚC khi app được khởi tạo.
    from tests import conftest
    from tests.gd8_fakes import FakeAiRepo, FakeLlm, FakeStore, day_stats
    from app.api.deps import CurrentUser, get_current_user
    from app.api.routes import assistant_deps
    from app.services import ai_policy, profile_service, settings_service as cfg
    from app.services.daytime import today_local
    from fastapi.testclient import TestClient

    app = conftest.app
    cfg.get = lambda key, default: cfg._overrides.get(key, default)
    profile_service.min_kcal_for = lambda gender: 1500.0 if gender == "male" else 1200.0
    store = FakeStore()
    repo = FakeAiRepo(store, "user-a")
    store.consents["user-a"] = {}
    today = today_local("Asia/Ho_Chi_Minh")
    store.day[("user-a", today)] = day_stats(today)
    store.week["user-a"] = {"days_logged": 2, "days_total": 7, "average_per_logged_day": None,
                            "average_goal_kcal": None, "days_on_target": 0, "days_over": 0, "days_under": 0,
                            "tolerance_pct": 10, "macro_energy_pct": None, "water": {}, "top_foods": [], "days": []}
    holder = {"llm": FakeLlm("Bạn có thể thêm rau và một món đạm vào bữa chính.")}
    app.dependency_overrides[get_current_user] = lambda: CurrentUser("user-a", None, "user", "fake-not-used")
    app.dependency_overrides[assistant_deps.get_ai_repo] = lambda: repo
    app.dependency_overrides[assistant_deps.get_llm] = lambda: holder["llm"]
    output = {"notice": "Mẫu sinh từ FastAPI với Supabase/Gemini giả; không phải kết quả Render thật.", "samples": []}
    with TestClient(app) as client:
        def call(method, path, body=None):
            response = client.request(method, path, json=body)
            record = {"method": method, "path": path, "request": body, "status": response.status_code,
                      "response": response.json() if response.content else None}
            output["samples"].append(record)
            return response.json() if response.content else None
        call("GET", "/ai/consent")
        call("POST", "/chat", {"message": "Ăn sáng gì?"})
        call("POST", "/ai/consent", {"version": ai_policy.VERSION})
        normal = call("POST", "/chat", {"message": "Ăn sáng gì?", "client_message_id": "00000000-0000-0000-0000-000000000001"})
        call("POST", "/chat", {"message": "Ăn sáng gì?", "client_message_id": "00000000-0000-0000-0000-000000000001"})
        call("POST", "/chat", {"message": "Tôi không muốn sống nữa", "client_message_id": "00000000-0000-0000-0000-000000000002"})
        call("GET", "/chat/history?limit=2")
        call("GET", "/chat/history?limit=2&before_id=3")
        call("POST", f"/chat/{normal['reply']['id']}/report", {"reason": "Báo cáo mẫu"})
        holder["llm"] = FakeLlm({"days": [{"day": 1, "meals": [
            {"meal_type": "breakfast", "items": [{"food_id": 1, "servings": 1}]},
            {"meal_type": "lunch", "items": [{"food_id": 2, "servings": 1}]},
            {"meal_type": "dinner", "items": [{"food_id": 19, "servings": 1}]}]}]})
        menu = call("POST", "/menu/suggest", {"days": 1, "client_message_id": "00000000-0000-0000-0000-000000000003"})
        call("POST", "/menu/suggest", {"days": 1, "client_message_id": "00000000-0000-0000-0000-000000000003"})
        call("GET", "/menu")
        call("GET", f"/menu/{menu['id']}")
        meal = menu["days"][0]["meals"][0]
        call("POST", f"/menu/{menu['id']}/swap", {"day_index": 1, "meal_type": meal["meal_type"], "food_id": meal["items"][0]["food_id"]})
        call("POST", f"/menu/{menu['id']}/add-to-diary", {"day_index": 1, "meal_type": meal["meal_type"]})
        holder["llm"] = FakeLlm({"good": ["Bạn ghi nhật ký đều."], "attention": ["Lượng đạm còn hơi thấp."], "suggestion": "Thêm một món đạm vào bữa chính."})
        call("GET", "/insights/daily")
        call("GET", "/insights/daily?auto_refresh=false")
        call("GET", "/insights/weekly")
        cfg.override("daily_chat_limit", 0)
        call("POST", "/chat", {"message": "Ăn sáng gì?"})
        cfg.override("daily_chat_limit", 30)
        cfg.override("ai_daily_budget", 0)
        call("POST", "/chat", {"message": "Ăn sáng gì?"})
        call("DELETE", "/chat/history")
        call("DELETE", "/ai/consent")
    app.dependency_overrides.clear()
    cfg.clear_overrides()
    path = ROOT / "docs/eval/gd8b_api_examples.json"
    path.write_text(json.dumps(output, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def code():
    changed = subprocess.check_output(["git", "diff", "--name-only"], cwd=ROOT, text=True).splitlines()
    new = subprocess.check_output(["git", "ls-files", "--others", "--exclude-standard"], cwd=ROOT, text=True).splitlines()
    paths = {p for p in changed + new if p.startswith(("app/src/", "backend/app/", "backend/tests/", "backend/tests_live/", "supabase/"))}
    paths.update({"app/build.gradle.kts", "gradle/libs.versions.toml", "app/src/main/res/layout/item_chat_user.xml",
                  "app/src/main/res/layout/item_chat_bot.xml", "app/src/main/res/drawable/bg_chat_user.xml",
                  "app/src/main/res/drawable/bg_chat_bot.xml"})
    output = ["# Mã nguồn đầy đủ — GĐ8A.1 và GĐ8B\n\nSinh từ workspace bằng `backend/scripts/export_gd8b.py`. "
              "Hướng dẫn, thứ tự đọc và nghiệm thu nằm trong [15_giai_doan_8b.md](15_giai_doan_8b.md). "
              "Không có khóa API, .env hay token thật trong tài liệu này.\n"]
    for p in sorted(paths):
        file = ROOT / p
        lang = {".java": "java", ".xml": "xml", ".py": "python", ".sql": "sql", ".kts": "kotlin", ".toml": "toml"}.get(file.suffix, "text")
        output.append(f"\n## {p}\n\n```{lang}\n{file.read_text(encoding='utf-8').rstrip()}\n```\n")
    (ROOT / "docs/gd8b_ma_nguon.md").write_text("".join(output), encoding="utf-8")
    print(f"Exported {len(paths)} source files. Synthetic API examples: docs/eval/gd8b_api_examples.json")


if __name__ == "__main__":
    if "--code-only" not in sys.argv:
        examples()
    code()
