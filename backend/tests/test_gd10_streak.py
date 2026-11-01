"""Chuỗi ngày và huy hiệu (U22): logic thuần; hàm SQL thật ở tests_live/test_gd10_account_live.py."""
from datetime import date, timedelta
from unittest.mock import Mock

import uuid

from app.api.routes import stats as stats_route
from app.services import stats_service as ss
from tests.conftest import make_token

TODAY = date(2026, 11, 1)


def row(days_ago, meals=1, **extra):
    return {"day": (TODAY - timedelta(days=days_ago)).isoformat(), "meal_count": meals, **extra}


def badge(result, name):
    return next(b for b in result["badges"] if b["id"] == name)


def test_empty_history():
    result = ss.streak_summary([], TODAY)
    assert result["current_streak"] == 0 and result["longest_streak"] == 0
    assert not any(b["earned"] for b in result["badges"])


def test_today_not_logged_keeps_streak_but_gap_breaks_it():
    assert ss.streak_summary([row(1), row(2)], TODAY)["current_streak"] == 2
    assert ss.streak_summary([row(0), row(1)], TODAY)["current_streak"] == 2
    assert ss.streak_summary([row(2), row(3)], TODAY)["current_streak"] == 0


def test_zero_meal_rows_do_not_count():
    result = ss.streak_summary([row(0, meals=0), row(1, meals=0)], TODAY)
    assert result["logged_days"] == 0 and result["current_streak"] == 0


def test_longest_streak_survives_after_break():
    rows = [row(d) for d in range(10, 17)] + [row(0)]
    result = ss.streak_summary(rows, TODAY)
    assert result["current_streak"] == 1 and result["longest_streak"] == 7
    assert badge(result, "streak_7")["earned"] and not badge(result, "streak_30")["earned"]
    assert badge(result, "streak_30")["progress"] == 7


def test_protein_and_water_need_goal_and_reach_it():
    hit = [row(d, protein=100, goal_protein=80, water_ml=2000, goal_water_ml=2000) for d in range(7)]
    result = ss.streak_summary(hit, TODAY)
    assert badge(result, "protein_7")["earned"] and badge(result, "water_7")["earned"]
    miss = [row(d, protein=79, goal_protein=80, water_ml=100, goal_water_ml=2000) for d in range(7)]
    result = ss.streak_summary(miss, TODAY)
    assert badge(result, "protein_7")["progress"] == 0 and not badge(result, "water_7")["earned"]
    no_goal = [row(d, protein=100, goal_protein=None) for d in range(7)]
    assert badge(ss.streak_summary(no_goal, TODAY), "protein_7")["progress"] == 0


def test_no_badge_rewards_eating_less():
    names = {b["id"] for b in ss.streak_summary([], TODAY)["badges"]}
    assert not any("kcal" in n or "lose" in n or "under" in n for n in names)


def test_route_requires_login_and_uses_user_token(client, profiles, monkeypatch):
    assert client.get("/stats/streak").status_code == 401
    uid = str(uuid.uuid4())
    profiles[uid] = {"role": "user", "is_locked": False}
    token = make_token(uid)
    tokens = []
    monkeypatch.setattr(stats_route, "get_user_client", lambda t: tokens.append(t) or Mock())
    monkeypatch.setattr(stats_route.ss, "fetch_days", lambda db, first, last, tz: [])
    res = client.get("/stats/streak", headers={"Authorization": "Bearer " + token})
    assert res.status_code == 200 and res.json()["current_streak"] == 0 and tokens == [token]
