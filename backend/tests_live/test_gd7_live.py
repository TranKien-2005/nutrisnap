"""GĐ7A với Supabase thật: dữ liệu mẫu 40 ngày cho A (scripts/seed_stats_demo.py), đối chiếu thống kê với
số TÍNH TAY từ các dòng meals thô, RLS giữa A và B, nước, cân nặng, không tự đổi goals."""
import importlib.util
from collections import defaultdict
from datetime import datetime, timedelta
from pathlib import Path
from zoneinfo import ZoneInfo

import pytest

from app.core.supabase_client import get_admin_client

TZ = ZoneInfo("Asia/Ho_Chi_Minh")
_spec = importlib.util.spec_from_file_location("seed", Path(__file__).resolve().parents[1] / "scripts" / "seed_stats_demo.py")
seed_mod = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(seed_mod)

TODAY = datetime.now(TZ).date()


@pytest.fixture(scope="module")
def demo(users):
    a = users[0]
    info = seed_mod.seed(get_admin_client(), a.id, days=40, today=TODAY)
    # Số tính tay: cộng meals.total_* theo NGÀY GIỜ VIỆT NAM từ dòng thô (độc lập với hàm SQL)
    rows = get_admin_client().table("meals").select("eaten_at, total_kcal, total_protein, total_carb, total_fat") \
        .eq("user_id", a.id).execute().data
    by_day = defaultdict(lambda: {"kcal": 0.0, "protein": 0.0, "carb": 0.0, "fat": 0.0, "n": 0})
    for r in rows:
        d = datetime.fromisoformat(r["eaten_at"]).astimezone(TZ).date().isoformat()
        for k in ("kcal", "protein", "carb", "fat"):
            by_day[d][k] += float(r[f"total_{k}"])
        by_day[d]["n"] += 1
    return {**info, "by_day": by_day}


def get(client, user, path, **params):
    r = client.get(path, params=params, headers=user.headers)
    assert r.status_code == 200, r.text
    return r.json()


def test_range_matches_hand_totals_daily_and_meals(client, users, demo):
    a = users[0]
    rng = get(client, a, "/stats/range", **{"from": demo["from"], "to": demo["to"]})
    assert len(rng["days"]) == 40
    for d in rng["days"]:
        hand = demo["by_day"].get(d["date"])
        assert d["logged"] == (hand is not None)
        if hand:
            assert d["kcal"] == round(hand["kcal"], 1) and d["meal_count"] == hand["n"]
            assert d["protein"] == round(hand["protein"], 1)
    # Đối chiếu từng ngày với /stats/daily và /meals (một số ngày đại diện để không quá chậm)
    sample = demo["midnight_days"] + [demo["zero_kcal_day"], demo["goal_change_day"], demo["skipped_days"][0],
                                      demo["over_days"][0], demo["to"]]
    by_date = {d["date"]: d for d in rng["days"]}
    for day in sample:
        daily = get(client, a, "/stats/daily", date=day)
        meals = get(client, a, "/meals", date=day)
        assert by_date[day]["kcal"] == daily["consumed"]["kcal"] == meals["totals"]["kcal"]
        assert by_date[day]["meal_count"] == daily["meal_count"] == len(meals["meals"])


def test_not_logged_vs_zero_kcal_and_average(client, users, demo):
    a = users[0]
    rng = {d["date"]: d for d in get(client, a, "/stats/range", **{"from": demo["from"], "to": demo["to"]})["days"]}
    for d in demo["skipped_days"]:
        assert rng[d]["logged"] is False and rng[d]["status"] == "not_logged"
    z = rng[demo["zero_kcal_day"]]
    assert z["logged"] is True and z["kcal"] == 0          # ghi 0 kcal khác với không ghi
    s = get(client, a, "/stats/summary", **{"from": demo["from"], "to": demo["to"]})
    hand_days = len(demo["by_day"])
    hand_total = round(sum(v["kcal"] for v in demo["by_day"].values()), 1)
    assert s["days_logged"] == hand_days and s["days_not_logged"] == 40 - hand_days
    assert s["totals"]["kcal"] == hand_total
    assert s["average_per_logged_day"]["kcal"] == round(hand_total / hand_days, 1)   # chia cho ngày CÓ ghi
    assert round(sum(s["macro_energy_pct"].values()), 1) == 100.0
    assert s["top_foods"] and s["top_foods"][0]["times"] >= s["top_foods"][-1]["times"]
    assert s["days_on_target"] + s["days_over"] + s["days_under"] == s["days_with_goal"]
    assert s["days_over"] >= len(demo["over_days"]) - 1


def test_old_goal_kept_after_goal_change(client, users, demo):
    a = users[0]
    rng = get(client, a, "/stats/range", **{"from": demo["from"], "to": demo["to"]})["days"]
    change = demo["goal_change_day"]
    for d in rng:
        expected = 2000 if d["date"] < change else 1700      # ngày đổi: mục tiêu mới tạo lúc 12:00 -> áp dụng
        assert d["goal"]["kcal"] == expected, d["date"]


def test_midnight_meals_in_right_day(client, users, demo):
    a = users[0]
    d1, d2 = demo["midnight_days"]
    times1 = [datetime.fromisoformat(m["eaten_at"]).astimezone(TZ).strftime("%H:%M") for m in get(client, a, "/meals", date=d1)["meals"]]
    times2 = [datetime.fromisoformat(m["eaten_at"]).astimezone(TZ).strftime("%H:%M") for m in get(client, a, "/meals", date=d2)["meals"]]
    assert "23:59" in times1 and "23:59" not in times2
    assert "00:01" in times2 and "00:01" not in times1


def test_water_add_delete_limits(client, users):
    a = users[0]
    before = get(client, a, "/water")["total_ml"]
    r = client.post("/water", json={"amount_ml": 300}, headers=a.headers)
    assert r.status_code == 201 and r.json()["total_ml"] == before + 300
    new_id = max(e["id"] for e in r.json()["entries"])
    assert client.post("/water", json={"amount_ml": 0}, headers=a.headers).status_code == 422
    assert client.post("/water", json={"amount_ml": 2500}, headers=a.headers).status_code == 422
    assert client.delete(f"/water/{new_id}", headers=a.headers).status_code == 204
    assert get(client, a, "/water")["total_ml"] == before        # xóa lần ghi nhầm cập nhật đúng tổng
    rng = get(client, a, "/water/range")
    assert rng["days"][-1]["total_ml"] == before


def test_weight_never_changes_goals_and_recalculate_on_confirm(client, users, demo):
    a = users[0]
    admin = get_admin_client()
    goals_before = admin.table("goals").select("id, daily_kcal, is_active").eq("user_id", a.id).execute().data
    last = admin.table("weight_logs").select("weight_kg").eq("user_id", a.id).order("logged_at", desc=True).limit(1).execute().data[0]
    new_kg = round(float(last["weight_kg"]) - 0.4, 1)
    r = client.post("/weight", json={"weight_kg": new_kg}, headers=a.headers)
    assert r.status_code == 201, r.text
    body = r.json()
    assert body["profile_weight_updated"] is True and "should_recalculate" in body["goal_suggestion"]
    assert body["distance_to_target_kg"] == round(new_kg - 55, 1)
    goals_after = admin.table("goals").select("id, daily_kcal, is_active").eq("user_id", a.id).execute().data
    assert goals_after == goals_before                           # KHÔNG tự đổi goals
    prof = admin.table("profiles").select("weight_kg").eq("id", a.id).execute().data[0]
    assert float(prof["weight_kg"]) == new_kg

    # Ngoài khoảng / bất thường
    assert client.post("/weight", json={"weight_kg": 10}, headers=a.headers).status_code == 422
    assert client.post("/weight", json={"weight_kg": 400}, headers=a.headers).status_code == 422
    r = client.post("/weight", json={"weight_kg": new_kg + 5}, headers=a.headers)
    assert r.status_code == 409 and r.json()["error"]["code"] == "WEIGHT_UNUSUAL"
    r = client.post("/weight", json={"weight_kg": new_kg + 5, "confirm_unusual": True}, headers=a.headers)
    assert r.status_code == 201
    assert client.delete(f"/weight/{r.json()['entry']['id']}", headers=a.headers).status_code == 204
    prof = admin.table("profiles").select("weight_kg").eq("id", a.id).execute().data[0]
    assert float(prof["weight_kg"]) == new_kg                    # xóa lần mới nhất -> hồ sơ quay về lần trước

    # Người dùng xác nhận -> mới tính lại; mục tiêu của các ngày cũ vẫn giữ nguyên
    r = client.post("/me/goal/recalculate", headers=a.headers)
    assert r.status_code == 200, r.text
    assert len(admin.table("goals").select("id").eq("user_id", a.id).execute().data) == len(goals_before) + 1
    early = get(client, a, "/stats/range", **{"from": demo["from"], "to": demo["from"]})["days"][0]
    assert early["goal"]["kcal"] == 2000

    w = get(client, a, "/weight", **{"from": demo["from"], "to": demo["to"]})
    assert len(w["entries"]) > len(w["days"])                    # 1 ngày có 2 lần ghi: lưu cả 2, biểu đồ 1 điểm


def test_user_b_cannot_read_or_change_a(client, users, demo):
    a, b = users
    admin = get_admin_client()
    rng = get(client, b, "/stats/range", **{"from": demo["from"], "to": demo["to"]})
    assert all(not d["logged"] and d["water_ml"] == 0 for d in rng["days"])
    assert get(client, b, "/stats/summary", **{"from": demo["from"], "to": demo["to"]})["days_logged"] == 0
    assert get(client, b, "/water", date=demo["to"])["total_ml"] == 0
    assert get(client, b, "/weight", **{"from": demo["from"], "to": demo["to"]})["entries"] == []
    wid = admin.table("water_logs").select("id").eq("user_id", a.id).limit(1).execute().data[0]["id"]
    kid = admin.table("weight_logs").select("id").eq("user_id", a.id).limit(1).execute().data[0]["id"]
    assert client.delete(f"/water/{wid}", headers=b.headers).status_code == 404
    assert client.put(f"/weight/{kid}", json={"weight_kg": 70}, headers=b.headers).status_code == 404
    assert client.delete(f"/weight/{kid}", headers=b.headers).status_code == 404
    assert admin.table("water_logs").select("id").eq("id", wid).execute().data    # vẫn còn


def test_range_validation(client, users):
    a = users[0]
    today = TODAY
    assert client.get("/stats/range", params={"from": (today - timedelta(days=400)).isoformat()},
                      headers=a.headers).status_code == 422
    assert client.get("/stats/range", params={"from": today.isoformat(), "to": (today - timedelta(days=1)).isoformat()},
                      headers=a.headers).status_code == 422
    assert client.get("/stats/summary", params={"to": (today + timedelta(days=1)).isoformat()},
                      headers=a.headers).status_code == 422

