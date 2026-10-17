"""GĐ8A với Supabase THẬT (RLS, quyền theo cột, bảng menu_plans / ai_reviews), Gemini GIẢ (không tốn hạn mức).
Cần đã chạy supabase/09_gd8.sql. Chạy:  $env:RUN_LIVE_TESTS=1; .venv\\Scripts\\python -m pytest tests_live -v
"""
import importlib.util
import json
from datetime import datetime, timedelta
from pathlib import Path
from zoneinfo import ZoneInfo

import pytest
from postgrest.exceptions import APIError

from app.api.routes import assistant_deps
from app.core.config import get_settings
from app.core.supabase_client import get_admin_client, get_user_client
from app.services import food_tags as ft
from app.services.llm import LlmResult

TZ = ZoneInfo("Asia/Ho_Chi_Minh")
TODAY = datetime.now(TZ).date()
_spec = importlib.util.spec_from_file_location("seed", Path(__file__).resolve().parents[1] / "scripts" / "seed_stats_demo.py")
seed_mod = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(seed_mod)


class ScriptLlm:
    """Gemini giả: thực đơn chọn món ĐẦU danh sách ứng viên mà backend gửi; chat / nhận xét trả câu cố định."""
    model = "fake-gemini"

    def __init__(self):
        self.calls = 0

    def generate(self, *, system, input_text, max_output_tokens=800, temperature=0.4, json_schema=None):
        self.calls += 1
        data = json.loads(input_text.split("<<<DU_LIEU_BAT_DAU>>>")[1].split("<<<DU_LIEU_KET_THUC>>>")[0])
        if "ung_vien" in data:
            ids = [row[0] for row in data["ung_vien"]]
            meals = [{"meal_type": mt, "items": [{"food_id": ids[(i * 3 + k) % len(ids)], "servings": 1} for k in range(2)]
                      + [{"food_id": 987654321, "servings": 1}]}           # món lạ: backend phải loại
                     for i, mt in enumerate(data["cac_bua"])]
            text = json.dumps({"days": [{"day": d, "meals": meals} for d in range(1, data["so_ngay"] + 1)]})
        elif json_schema:
            text = json.dumps({"good": ["Bạn ghi nhật ký đều."], "attention": [], "suggestion": "Thêm rau vào bữa tối."})
        else:
            text = "Bạn có thể thêm trứng hoặc đậu hũ vào bữa tối."
        return LlmResult(text, self.model, 5, 1)


@pytest.fixture(scope="module")
def llm(client, users):
    # 8A.1: tài khoản test cũng phải đồng ý phiên bản AI từ server.
    for user in users:
        policy = client.get("/ai/consent", headers=user.headers).json()
        accepted = client.post("/ai/consent", json={"version": policy["required_version"]}, headers=user.headers)
        assert accepted.status_code == 200, accepted.text
    fake = ScriptLlm()
    client.app.dependency_overrides[assistant_deps.get_llm] = lambda: fake
    yield fake
    client.app.dependency_overrides.pop(assistant_deps.get_llm, None)


@pytest.fixture(scope="module")
def seeded(users):
    a, b = users
    seed_mod.seed(get_admin_client(), a.id, days=30, today=TODAY)     # hồ sơ + mục tiêu + 30 ngày bữa ăn cho A
    return a, b


def _token(user):
    return user.headers["Authorization"].split(" ", 1)[1]


def test_chat_history_rls_between_users(client, seeded, llm):
    a, b = seeded
    for q in ("Hôm nay mình ăn đủ đạm chưa?", "Tối nay ăn gì?"):
        r = client.post("/chat", json={"message": q}, headers=a.headers)
        assert r.status_code == 200, r.text
    a_msgs = client.get("/chat/history", headers=a.headers).json()["messages"]
    assert len(a_msgs) == 4
    assert client.get("/chat/history", headers=b.headers).json()["messages"] == []
    # B không báo cáo / đọc / xóa được tin của A (RLS), kể cả gọi THẲNG PostgREST bằng token của B
    assert client.post(f"/chat/{a_msgs[0]['id']}/report", json={}, headers=b.headers).status_code == 404
    b_db = get_user_client(_token(b))
    assert b_db.table("chat_messages").select("id").eq("id", a_msgs[0]["id"]).execute().data == []
    assert client.delete("/chat/history", headers=b.headers).status_code == 204
    admin = get_admin_client()
    assert len(admin.table("chat_messages").select("id").eq("user_id", a.id).execute().data) == 4
    # Người dùng không tự chèn "câu trả lời của chatbot" (không có quyền INSERT)
    with pytest.raises(APIError):
        b_db.table("chat_messages").insert({"user_id": b.id, "role": "assistant", "content": "giả mạo"}).execute()
    # A xóa sạch lịch sử của mình
    assert client.delete("/chat/history", headers=a.headers).status_code == 204
    assert admin.table("chat_messages").select("id").eq("user_id", a.id).execute().data == []


def test_menu_backend_numbers_allergy_rls_and_diary(client, seeded, llm):
    a, b = seeded
    r = client.put("/me", json={"allergies": ["tôm"]}, headers=a.headers)
    assert r.status_code == 200, r.text
    r = client.post("/menu/suggest", json={"days": 1, "meal_types": ["breakfast", "lunch", "dinner"], "refresh": True},
                    headers=a.headers)
    assert r.status_code == 200, r.text
    menu = r.json()
    items = [i for d in menu["days"] for m in d["meals"] for i in m["items"]]
    ids = {i["food_id"] for i in items}
    assert 987654321 not in ids and any("Đã loại" in w for w in menu["warnings"])
    foods = {f["id"]: f for f in get_admin_client().table("foods").select("id, name_vi, kcal_100g, ingredient_tags, owner_id")
             .in_("id", list(ids)).execute().data}
    assert set(foods) == ids                                                    # mọi món đều có trong foods
    for it in items:                                                            # số liệu do backend tính từ foods
        assert it["kcal"] == pytest.approx(round(float(foods[it["food_id"]]["kcal_100g"]) * it["grams"] / 100, 1))
        assert "shellfish" not in ft.food_tags(foods[it["food_id"]])            # không có món dị ứng tôm

    # RLS: B không mở / đổi / xóa được thực đơn của A, không sửa thẳng qua PostgREST
    assert client.get(f"/menu/{menu['id']}", headers=b.headers).status_code == 404
    assert client.delete(f"/menu/{menu['id']}", headers=b.headers).status_code == 404
    b_db = get_user_client(_token(b))
    assert b_db.table("menu_plans").select("id").eq("id", menu["id"]).execute().data == []
    a_db = get_user_client(_token(a))
    with pytest.raises(APIError):                                               # A cũng không tự sửa số liệu thực đơn
        a_db.table("menu_plans").update({"off_target": True}).eq("id", menu["id"]).execute()

    # Thêm bữa trưa vào nhật ký (chỉ khi gọi), số liệu tính lại từ foods
    lunch = next(m for m in menu["days"][0]["meals"] if m["meal_type"] == "lunch")
    r = client.post(f"/menu/{menu['id']}/add-to-diary", json={"day_index": 1, "meal_type": "lunch"}, headers=a.headers)
    assert r.status_code == 201, r.text
    assert r.json()["total_kcal"] == pytest.approx(lunch["totals"]["kcal"], abs=0.2)
    assert client.post(f"/menu/{menu['id']}/add-to-diary", json={"day_index": 1, "meal_type": "lunch"},
                       headers=a.headers).status_code == 409
    client.put("/me", json={"allergies": []}, headers=a.headers)


def test_insight_cached_and_private(client, seeded, llm):
    a, b = seeded
    y = TODAY - timedelta(days=1)
    before = llm.calls
    first = client.get("/insights/weekly", params={"week_start": str(y)}, headers=a.headers).json()
    if first["status"] == "insufficient_data":
        # Đầu tuần thường chưa đủ 4 ngày: kiểm tra cache/RLS bằng tuần đã kết thúc.
        y = TODAY - timedelta(days=7)
        first = client.get("/insights/weekly", params={"week_start": str(y)}, headers=a.headers).json()
    assert first["status"] == "ok", first.get("message")
    second = client.get("/insights/weekly", params={"week_start": str(y)}, headers=a.headers).json()
    assert second["cached"] is True and llm.calls == before + 1
    b_db = get_user_client(_token(b))
    assert b_db.table("ai_reviews").select("id").eq("user_id", a.id).execute().data == []


def test_ingredient_tags_constraint():
    admin = get_admin_client()
    row = admin.table("foods").select("id, ingredient_tags").is_("owner_id", "null").limit(1).execute().data[0]
    with pytest.raises(APIError):
        admin.table("foods").update({"ingredient_tags": ["khong-hop-le"]}).eq("id", row["id"]).execute()


def test_settings_defaults_present():
    keys = {r["key"] for r in get_admin_client().table("app_settings").select("key").execute().data}
    assert {"chat_history_turns", "menu_kcal_tolerance_pct", "ai_daily_budget", "crisis_support"} <= keys
    assert get_settings().gemini_model


def test_insight_follows_real_meal_changes(client, seeded, llm):
    """Thêm / sửa / xóa bữa qua /meals THẬT -> nhận xét ngày được tạo lại (khóa cache theo số liệu trong CSDL)."""
    from app.services import settings_service as cfg
    a, _ = seeded
    day = TODAY - timedelta(days=50)                                       # ngoài khoảng dữ liệu mẫu: ngày trống
    food = (get_admin_client().table("foods").select("id").is_("owner_id", "null").eq("is_deleted", False)
            .not_.is_("kcal_100g", "null").eq("needs_verification", False).limit(1).execute().data[0])

    def add(hour, grams):
        at = datetime(day.year, day.month, day.day, hour, 0, tzinfo=TZ).isoformat()
        r = client.post("/meals", json={"meal_type": "lunch", "eaten_at": at,
                                        "items": [{"food_id": food["id"], "grams": grams}]}, headers=a.headers)
        assert r.status_code == 201, r.text
        return r.json()

    def insight():
        r = client.get("/insights/daily", params={"date": str(day)}, headers=a.headers)
        assert r.status_code == 200, r.text
        return r.json()

    cfg.override("insight_min_refresh_minutes", 0)
    cfg.override("insight_refresh_limit", 10)
    try:
        m1, m2 = add(8, 200), add(12, 300)
        first = insight()
        assert first["status"] == "ok" and first["cached"] is False
        assert insight()["cached"] is True                                 # không đổi gì: không tạo lại
        m3 = add(19, 150)                                                  # THÊM
        r = insight()
        assert r["cached"] is False and r["data"]["so_bua"] == 3
        item = m3["items"][0]                                              # SỬA số gam
        u = client.put(f"/meals/{m3['id']}", json={"items": [{"id": item["id"], "food_id": food["id"], "grams": 400}]},
                       headers=a.headers)
        assert u.status_code == 200, u.text
        r2 = insight()
        assert r2["cached"] is False and r2["data"]["kcal"] > r["data"]["kcal"]
        assert client.delete(f"/meals/{m3['id']}", headers=a.headers).status_code == 204   # XÓA
        r3 = insight()
        assert r3["cached"] is False and r3["data"]["so_bua"] == 2 and r3["data"]["kcal"] == first["data"]["kcal"]
        assert client.delete(f"/meals/{m2['id']}", headers=a.headers).status_code == 204
        assert insight()["status"] == "insufficient_data"                 # còn 1 bữa: không trả nhận xét cũ
    finally:
        cfg.clear_overrides()
