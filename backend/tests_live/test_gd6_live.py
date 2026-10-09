"""GĐ6A: kiểm thử với Supabase thật. Mỗi test tự tạo dữ liệu của nó trên 2 tài khoản tạm A, B."""
from datetime import date, datetime, timedelta
from zoneinfo import ZoneInfo

import pytest

from app.core.supabase_client import get_admin_client

TZ = ZoneInfo("Asia/Ho_Chi_Minh")
DAY = datetime.now(TZ).date() - timedelta(days=1)    # hôm qua: mọi giờ trong ngày đều ở quá khứ
NEXT = DAY + timedelta(days=1)


def at(d: date, hh: int, mm: int, ss: int = 0) -> str:
    return datetime(d.year, d.month, d.day, hh, mm, ss, tzinfo=TZ).isoformat()


def food_id(client, headers, q, name):
    r = client.get("/foods", params={"q": q, "page_size": 5}, headers=headers)
    return next(f["id"] for f in r.json()["items"] if f["name_vi"] == name)


@pytest.fixture(scope="module")
def ids(client, users):
    h = users[0].headers
    return {"pho": food_id(client, h, "pho bo", "Phở bò"), "mia": food_id(client, h, "nuoc mia", "Nước mía"),
            "com": food_id(client, h, "com trang", "Cơm trắng")}


def create(client, user, eaten_at, items, meal_type="lunch", **extra):
    r = client.post("/meals", json={"meal_type": meal_type, "eaten_at": eaten_at, "items": items, **extra},
                    headers=user.headers)
    assert r.status_code == 201, r.text
    return r.json()


def day_view(client, user, d):
    meals = client.get("/meals", params={"date": d.isoformat()}, headers=user.headers).json()
    stats = client.get("/stats/daily", params={"date": d.isoformat()}, headers=user.headers).json()
    return meals, stats


def assert_consistent(client, user, d):
    """Tổng /stats/daily == tổng các bữa của GET /meals cùng ngày == cộng tay từng món."""
    meals, stats = day_view(client, user, d)
    by_items = round(sum(i["kcal"] for m in meals["meals"] for i in m["items"]), 1)
    by_meals = round(sum(m["total_kcal"] for m in meals["meals"]), 1)
    assert stats["consumed"]["kcal"] == meals["totals"]["kcal"] == by_meals == by_items
    assert stats["consumed"]["protein"] == meals["totals"]["protein"]
    assert stats["meal_count"] == len(meals["meals"])
    return meals, stats


def test_daily_totals_match_meals_through_add_edit_delete_copy(client, users, ids):
    a = users[0]
    pho = create(client, a, at(DAY, 12, 0), [{"food_id": ids["pho"], "grams": 400}])
    create(client, a, at(DAY, 7, 0), [{"food_id": ids["com"], "grams": 150},
                                      {"food_id": ids["mia"], "grams": 300, "manual_kcal": 180, "manual_carb": 45}],
           meal_type="breakfast")
    _, s1 = assert_consistent(client, a, DAY)

    # Sửa số gam phở 400 -> 500: backend tính lại, tổng ngày cập nhật
    item = pho["items"][0]
    r = client.put(f"/meals/{pho['id']}", json={"items": [{"id": item["id"], "food_id": ids["pho"], "grams": 500}]},
                   headers=a.headers)
    assert r.status_code == 200, r.text
    assert r.json()["items"][0]["kcal"] == round(item["kcal"] / 400 * 500, 1)
    _, s2 = assert_consistent(client, a, DAY)
    assert s2["consumed"]["kcal"] == round(s1["consumed"]["kcal"] + item["kcal"] / 4, 1)

    # Sao chép bữa phở sang ngày hôm sau (NEXT) lúc 0 giờ: tổng hai ngày đều đúng
    r = client.post(f"/meals/{pho['id']}/copy", json={"eaten_at": at(NEXT, 0, 0)}, headers=a.headers)
    assert r.status_code == 201, r.text
    copy = r.json()
    assert copy["image_path"] is None and copy["source"] == "manual"
    assert_consistent(client, a, NEXT)
    assert_consistent(client, a, DAY)

    # Đổi giờ ăn sang ngày khác: bữa chuyển ngày, cả hai ngày vẫn khớp
    r = client.put(f"/meals/{copy['id']}", json={"eaten_at": at(DAY, 20, 0), "meal_type": "dinner"}, headers=a.headers)
    assert r.status_code == 200
    _, s_day = assert_consistent(client, a, DAY)
    _, s_next = assert_consistent(client, a, NEXT)
    assert s_day["by_meal_type"]["dinner"]["meal_count"] == 1 and s_next["meal_count"] == 0

    # Xóa bữa: tổng giảm đúng
    assert client.delete(f"/meals/{copy['id']}", headers=a.headers).status_code == 204
    _, s3 = assert_consistent(client, a, DAY)
    assert s3["consumed"]["kcal"] == s2["consumed"]["kcal"]


def test_midnight_meals_belong_to_correct_vietnam_day(client, users, ids):
    a = users[1]   # dùng B để không lẫn với test trên
    early = create(client, a, at(DAY, 0, 30), [{"food_id": ids["com"], "grams": 100}], meal_type="snack")
    late = create(client, a, at(DAY, 23, 59, 59), [{"food_id": ids["com"], "grams": 100}], meal_type="snack")
    meals, stats = day_view(client, a, DAY)
    got = {m["id"] for m in meals["meals"]}
    assert {early["id"], late["id"]} <= got
    prev, _ = day_view(client, a, DAY - timedelta(days=1))
    assert early["id"] not in {m["id"] for m in prev["meals"]}      # không lệch sang hôm trước do UTC
    nxt, _ = day_view(client, a, NEXT)
    assert late["id"] not in {m["id"] for m in nxt["meals"]}
    for m in (early, late):
        client.delete(f"/meals/{m['id']}", headers=a.headers)


def test_user_b_cannot_read_edit_delete_or_copy_meal_of_a(client, users, ids):
    a, b = users
    m = create(client, a, at(DAY, 9, 0), [{"food_id": ids["com"], "grams": 150}])
    url = f"/meals/{m['id']}"
    assert client.get(url, headers=b.headers).status_code == 404
    assert client.put(url, json={"meal_type": "snack"}, headers=b.headers).status_code == 404
    assert client.post(f"{url}/copy", json={"eaten_at": at(DAY, 10, 0)}, headers=b.headers).status_code == 404
    assert client.delete(url, headers=b.headers).status_code == 404
    b_day, _ = day_view(client, b, DAY)
    assert m["id"] not in {x["id"] for x in b_day["meals"]}
    # Bữa của A vẫn nguyên
    assert client.get(url, headers=a.headers).json()["meal_type"] == "lunch"
    client.delete(url, headers=a.headers)


def test_delete_meal_removes_image(client, users, ids):
    a = users[0]
    path = f"{a.id}/{DAY:%Y}/{DAY:%m}/gd6-live-test.jpg"
    st = get_admin_client().storage.from_("meal-images")
    st.upload(path, b"\xff\xd8\xff\xe0 fake jpeg for test", {"content-type": "image/jpeg", "upsert": "true"})
    m = create(client, a, at(DAY, 13, 0), [{"food_id": ids["com"], "grams": 150}], image_path=path)
    got = client.get(f"/meals/{m['id']}", headers=a.headers).json()
    assert got["image_url"] and "token=" in got["image_url"]       # signed URL có thời hạn
    assert client.delete(f"/meals/{m['id']}", headers=a.headers).status_code == 204
    names = [f["name"] for f in st.list(f"{a.id}/{DAY:%Y}/{DAY:%m}") or []]
    assert "gd6-live-test.jpg" not in names


def test_custom_food_private_and_suggestion_pending(client, users):
    a, b = users
    body = {"name_vi": "Bánh bông lan GĐ6 test", "serving_label": "1 miếng", "serving_g": 60,
            "kcal": 250, "protein": 4, "carb": 30, "fat": 12.5,
            "extra_servings": [{"label": "1 ổ nhỏ", "grams": 300}]}
    r = client.post("/foods/custom", json=body, headers=a.headers)
    assert r.status_code == 201, r.text
    food = r.json()["food"]
    assert food["kind"] == "custom" and food["status"] == "approved" and food["kcal_100g"] == 416.7
    assert [s["label"] for s in food["servings"]] == ["1 miếng", "1 ổ nhỏ", "100 g"]

    # A tìm thấy, B không thấy (cả tìm kiếm lẫn xem chi tiết, sửa, xóa)
    def names(user):
        return [f["name_vi"] for f in client.get("/foods", params={"q": "banh bong lan gd6"},
                                                 headers=user.headers).json()["items"]]
    assert "Bánh bông lan GĐ6 test" in names(a) and "Bánh bông lan GĐ6 test" not in names(b)
    assert client.get(f"/foods/{food['id']}", headers=b.headers).status_code == 404
    assert client.put(f"/foods/custom/{food['id']}", json=body, headers=b.headers).status_code == 404
    assert client.delete(f"/foods/custom/{food['id']}", headers=b.headers).status_code == 404
    # B không gắn được món riêng của A vào bữa của mình
    r = client.post("/meals", json={"meal_type": "snack", "eaten_at": at(DAY, 15, 0),
                                    "items": [{"food_id": food["id"], "grams": 60}]}, headers=b.headers)
    assert r.status_code == 422 and r.json()["error"]["code"] == "FOOD_NOT_FOUND"

    # Trùng tên với món đã có -> 409 kèm gợi ý dùng món sẵn có
    r = client.post("/foods/custom", json={**body, "name_vi": "Phở bò"}, headers=a.headers)
    assert r.status_code == 409 and r.json()["error"]["details"]["existing"][0]["name_vi"] == "Phở bò"

    # Đề xuất: trạng thái pending, hiện trong /foods/mine
    r = client.post("/foods/suggest", json={"from_food_id": food["id"], "source_ref": "Tự làm, cân bằng cân bếp"},
                    headers=a.headers)
    assert r.status_code == 201, r.text
    assert r.json()["food"]["status"] == "pending" and r.json()["food"]["kind"] == "suggestion"
    mine = client.get("/foods/mine", params={"kind": "suggestion"}, headers=a.headers).json()
    assert [f["status"] for f in mine if f["id"] == food["id"]] == ["pending"]
    assert client.get("/foods/mine", headers=b.headers).json() == []
    # Đề xuất món đã có trong CSDL chung -> 409
    r = client.post("/foods/suggest", json={"food": {**body, "name_vi": "Cơm trắng"}}, headers=a.headers)
    assert r.status_code == 409

    # Xóa mềm: không còn trong tìm kiếm của A
    assert client.delete(f"/foods/custom/{food['id']}", headers=a.headers).status_code == 204
    assert "Bánh bông lan GĐ6 test" not in names(a)


def test_custom_food_in_meal_keeps_history_after_edit(client, users):
    a = users[0]
    body = {"name_vi": "Chè đậu GĐ6 test", "serving_label": "1 ly", "serving_g": 200, "kcal": 300,
            "protein": 6, "carb": 60, "fat": 4}
    food = client.post("/foods/custom", json=body, headers=a.headers).json()["food"]
    m = create(client, a, at(DAY, 16, 0), [{"food_id": food["id"], "grams": 200}], meal_type="snack")
    assert m["items"][0]["kcal"] == 300.0
    # Sửa số liệu món gốc: bữa đã ghi KHÔNG đổi ngầm
    r = client.put(f"/foods/custom/{food['id']}", json={**body, "kcal": 400, "carb": 85}, headers=a.headers)
    assert r.status_code == 200, r.text
    got = client.get(f"/meals/{m['id']}", headers=a.headers).json()["items"][0]
    assert got["kcal"] == 300.0                       # số đã ghi giữ nguyên
    assert got["kcal_100g"] == 200.0                  # số liệu HIỆN TẠI để app xem trước khi sửa gam
    # Sửa món trong bữa mà không đổi gam -> vẫn giữ; đổi gam -> tính theo số liệu mới
    item = m["items"][0]
    keep = client.put(f"/meals/{m['id']}", json={"items": [{"id": item["id"], "food_id": food["id"], "grams": 200}]},
                      headers=a.headers).json()
    assert keep["items"][0]["kcal"] == 300.0
    redo = client.put(f"/meals/{m['id']}", json={"items": [{"id": keep["items"][0]["id"], "food_id": food["id"],
                                                             "grams": 100}]}, headers=a.headers).json()
    assert redo["items"][0]["kcal"] == 200.0          # 400 kcal / 200 g -> 100 g = 200 kcal
    client.delete(f"/meals/{m['id']}", headers=a.headers)


def test_range_listing_paginates(client, users, ids):
    a = users[1]
    made = [create(client, a, at(DAY, 8 + i, 0), [{"food_id": ids["com"], "grams": 100}])["id"] for i in range(3)]
    r = client.get("/meals", params={"from": DAY.isoformat(), "to": NEXT.isoformat(), "page_size": 2},
                   headers=a.headers).json()
    assert r["total"] >= 3 and len(r["meals"]) == 2 and r["has_more"]
    assert r["meals"][0]["eaten_at"] >= r["meals"][1]["eaten_at"]       # mới -> cũ
    assert client.get("/meals", params={"from": NEXT.isoformat(), "to": DAY.isoformat()},
                      headers=a.headers).status_code == 422
    for mid in made:
        client.delete(f"/meals/{mid}", headers=a.headers)
