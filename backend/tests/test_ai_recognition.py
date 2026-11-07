"""Kiểm thử GĐ5 backend: xử lý ảnh, gọi Gemini (giả lập), khớp món, /ai/recognize, /meals."""
import io
import json
import uuid
from types import SimpleNamespace

import pytest
from PIL import Image

from app.api.routes import ai as ai_route
from app.api.routes import meals as meals_route
from app.core.config import get_settings
from app.services import food_matching, gemini_service
from app.services.gemini_service import AiItem, AiResult, GeminiFailure, GeminiRecognizer, RecognitionOutcome
from app.services.image_service import normalize_image
from tests.conftest import make_token


def make_image(fmt="JPEG", size=(1600, 1200), color=(200, 120, 40), exif=None) -> bytes:
    buf = io.BytesIO()
    img = Image.new("RGB", size, color)
    kwargs = {"exif": exif} if exif else {}
    img.save(buf, fmt, **kwargs)
    return buf.getvalue()


# =========================== Xử lý ảnh ===========================
@pytest.mark.parametrize("fmt", ["JPEG", "PNG", "WEBP"])
def test_image_formats_accepted_and_resized(fmt):
    out = normalize_image(make_image(fmt), 1024)
    assert max(out.width, out.height) == 1024 and out.original_format == fmt
    assert Image.open(io.BytesIO(out.data)).format == "JPEG"


def test_image_exif_removed():
    exif = Image.Exif()
    exif[0x010F] = "Hang may anh"      # Make
    exif[0x8825] = {2: (10.0, 46.0, 0.0)}  # GPSInfo
    out = normalize_image(make_image(exif=exif.tobytes()), 1024)
    assert not Image.open(io.BytesIO(out.data)).getexif()


@pytest.mark.parametrize("raw", [b"day khong phai anh", make_image("GIF"), b"\xff\xd8\xff\xe0" + b"0" * 50])
def test_image_rejects_non_images_and_unsupported_formats(raw):
    with pytest.raises(Exception) as e:
        normalize_image(raw, 1024)
    assert getattr(e.value, "status_code", None) in (415, 422)


# =========================== Gemini (giả lập) ===========================
class ApiErr(Exception):
    def __init__(self, status):
        super().__init__(f"HTTP {status}")
        self.status_code = status


class FakeInteractions:
    def __init__(self, script):
        self.script = list(script)    # mỗi phần tử: chuỗi JSON trả về, hoặc Exception để ném
        self.calls = []

    def create(self, **kwargs):
        self.calls.append(kwargs)
        step = self.script.pop(0)
        if isinstance(step, Exception):
            raise step
        return SimpleNamespace(output_text=step)


def recognizer(script):
    fake = SimpleNamespace(interactions=FakeInteractions(script))
    return GeminiRecognizer(get_settings(), client=fake), fake.interactions


GOOD = json.dumps({"is_food": True, "items": [{"name_vi": "Phở bò", "estimated_grams": 550, "confidence": 0.93}]})


@pytest.fixture(autouse=True)
def no_sleep(monkeypatch):
    monkeypatch.setattr(gemini_service.time, "sleep", lambda s: None)


def test_gemini_valid_and_request_has_no_personal_data():
    r, calls = recognizer([GOOD])
    out = r.recognize(make_image())
    assert out.result.items[0].name_vi == "Phở bò" and out.attempts == 1
    sent = calls.calls[0]
    texts = [p.get("text", "") for p in sent["input"] if p["type"] == "text"]
    assert len(texts) == 1 and "@" not in texts[0]                    # chỉ có prompt cố định
    assert sent["response_format"]["mime_type"] == "application/json"  # ép JSON


def test_gemini_not_food_returns_empty_items():
    r, _ = recognizer([json.dumps({"is_food": False, "items": [{"name_vi": "x", "estimated_grams": 1, "confidence": 0.1}]})])
    out = r.recognize(make_image())
    assert out.result.is_food is False and out.result.items == []


def test_gemini_bad_json_retried_once_then_ok():
    r, calls = recognizer(["{khong phai json", GOOD])
    assert r.recognize(make_image()).result.is_food and len(calls.calls) == 2


def test_gemini_bad_json_twice_fails_clearly():
    r, _ = recognizer(["{hong", '{"items": "sai cau truc"}'])
    with pytest.raises(GeminiFailure) as e:
        r.recognize(make_image())
    assert e.value.code == "AI_BAD_RESPONSE" and e.value.status == "error"


def test_gemini_quota_retries_with_backoff_then_quota_failure():
    r, calls = recognizer([ApiErr(429), ApiErr(429), ApiErr(429)])
    with pytest.raises(GeminiFailure) as e:
        r.recognize(make_image())
    assert e.value.status == "quota" and e.value.code == "AI_QUOTA_EXCEEDED" and len(calls.calls) == 3


def test_gemini_5xx_then_success():
    r, _ = recognizer([ApiErr(503), GOOD])
    assert r.recognize(make_image()).attempts == 2


def test_gemini_wrong_model_not_retried():
    r, calls = recognizer([ApiErr(404), GOOD])
    with pytest.raises(GeminiFailure) as e:
        r.recognize(make_image())
    assert e.value.code == "AI_NOT_CONFIGURED" and len(calls.calls) == 1


# =========================== Khớp món ===========================
FOODS = {
    1: {"id": 1, "name_vi": "Phở bò", "kcal_100g": 78, "protein_100g": 5, "carb_100g": 9, "fat_100g": 2,
        "default_serving_g": 563, "serving_label": "1 tô", "needs_verification": False},
    2: {"id": 2, "name_vi": "Nước mía", "kcal_100g": None, "protein_100g": None, "carb_100g": None,
        "fat_100g": None, "default_serving_g": 300, "serving_label": "1 ly", "needs_verification": True},
    3: {"id": 3, "name_vi": "Chả giò", "kcal_100g": 332, "protein_100g": 12, "carb_100g": 18, "fat_100g": 23,
        "default_serving_g": 100, "serving_label": "3 cuốn", "needs_verification": False},
    4: {"id": 4, "name_vi": "Gà rán", "kcal_100g": 273, "protein_100g": 22, "carb_100g": 9, "fat_100g": 16,
        "default_serving_g": 150, "serving_label": "1 miếng", "needs_verification": False},
}


class FakeQuery:
    def __init__(self, db, table):
        self.db, self.table, self.filters, self.op, self.payload = db, table, {}, "select", None

    def select(self, *a, **k): return self
    def eq(self, col, val): self.filters[col] = val; return self
    def in_(self, col, vals): self.filters[col] = list(vals); return self
    def limit(self, n): return self
    def insert(self, data): self.op, self.payload = "insert", data; return self
    def delete(self): self.op = "delete"; return self

    def execute(self):
        return SimpleNamespace(data=self.db.handle(self), count=None)


class FakeDB:
    def __init__(self, search_hits=None, share=False):
        self.search_hits = search_hits or {}
        self.share = share
        self.meals, self.items, self.inserts = {}, [], []

    def rpc(self, name, params):
        hit = self.search_hits.get(params["q"])
        return SimpleNamespace(execute=lambda: SimpleNamespace(data=[hit] if hit else []))

    def table(self, name):
        return FakeQuery(self, name)

    def handle(self, q):
        if q.table == "foods":
            ids = q.filters.get("id")
            ids = ids if isinstance(ids, list) else [ids]
            return [FOODS[i] for i in ids if i in FOODS]
        if q.table == "profiles":
            return [{"share_images_for_training": self.share}]
        if q.table == "meals" and q.op == "insert":
            mid = len(self.meals) + 1
            self.meals[mid] = {**q.payload, "id": mid}
            return [self.meals[mid]]
        if q.table == "meals" and q.op == "delete":
            self.meals.pop(q.filters["id"], None)
            return []
        if q.table == "meal_items" and q.op == "insert":
            for i, r in enumerate(q.payload):
                self.items.append({**r, "id": len(self.items) + 1})
            return q.payload
        if q.table == "meals":
            m = dict(self.meals[q.filters["id"]])
            its = [i for i in self.items if i["meal_id"] == m["id"]]
            for k in ("kcal", "protein", "carb", "fat"):
                m[f"total_{k}"] = round(sum(i[k] for i in its), 1)     # giống trigger recalc_meal_totals
            m["meal_items"] = its
            return [m]
        return []


def hit(food_id, rank=1, score=1.0, alias=None):
    return {**FOODS[food_id], "match_rank": rank, "score": score, "matched_alias": alias or FOODS[food_id]["name_vi"]}


@pytest.fixture(autouse=True)
def no_label_cache(monkeypatch):
    monkeypatch.setattr(food_matching, "dataset_label_map", lambda: {"pho": 1})
    monkeypatch.setattr(food_matching, "public_aliases", lambda: [("ga chien gion", 4), ("cha gio", 3), ("pho bo", 1)])


def test_match_statuses_matched_no_data_not_found():
    db = FakeDB({"Phở bò": hit(1), "Nước mía": hit(2)})
    items = [AiItem(name_vi="Phở bò", estimated_grams=500, confidence=0.9),
             AiItem(name_vi="Nước mía", estimated_grams=300, confidence=0.8),
             AiItem(name_vi="Món lạ chưa từng thấy", estimated_grams=100, confidence=0.4)]
    out = food_matching.match_items(db, items, 0.6)
    assert [o["status"] for o in out] == ["matched", "no_data", "not_found"]
    assert out[0]["kcal"] == 390.0 and out[0]["protein"] == 25.0      # 78 / 100 × 500
    assert out[1].get("kcal") is None and out[2].get("kcal") is None    # KHÔNG tự điền số
    assert out[0]["kcal_100g"] == 78.0 and out[1].get("kcal_100g") is None   # app tính lại khi sửa số gam
    assert out[2]["low_confidence"] is True and out[0]["low_confidence"] is False


def test_match_by_dataset_label_and_reject_weak_fuzzy():
    db = FakeDB({"Bun gi do": hit(1, rank=4, score=0.2)})
    assert food_matching.find_food(db, "Phở", None)[1] == "dataset_label"
    assert food_matching.find_food(db, "Bun gi do", None) == (None, None)


def test_match_ai_name_longer_than_alias():
    """Lỗi thật phát hiện khi chạy đánh giá: AI trả "Chả giò chiên", tìm kiếm gần giống lại ra "Gà rán"."""
    db = FakeDB({"Chả giò chiên": hit(4, rank=4, score=0.5)})
    food, how = food_matching.find_food(db, "Chả giò chiên", None)
    assert food["name_vi"] == "Chả giò" and how == "alias_in_name"


def test_contained_alias_requires_two_words():
    assert food_matching._contained_alias("Bò") is None          # không khớp nhầm theo 1 từ


def test_contained_alias_must_lead_and_not_swallow_other_components():
    """Lỗi thật: tên AI gộp nhiều thành phần chỉ còn lại "Cà rốt luộc"."""
    assert food_matching._contained_alias("Canh chả giò") is None
    assert food_matching._contained_alias("Chả giò chiên giòn") == 3
    assert food_matching._contained_alias("Chả giò nước xương heo cà rốt") is None


@pytest.mark.parametrize("query, alias, expected", [
    ("Mì trứng", "Mì trứng luộc", True),
    ("Phở bò", "phở bò", True),
    ("pho bo", "Phở bò", True),             # gõ không dấu vẫn khớp
    ("Mì", "Mì Quảng", False),              # 1 từ phải trùng hẳn
    ("Mì", "mì", True),
    ("Mì nước", "Nước mía", False),         # lỗi thật: gần giống theo trigram
    ("Xương heo", "cháo lòng heo", False),
    ("Bò", "Bơ", False),                    # khác dấu là khác món
    ("Cá kho", "Cà kho", False),
    ("Trứng luộc", "Mì trứng luộc", False), # không khớp giữa tên
    ("Mì trứng luộc nước", "Mì trứng luộc", False),
])
def test_same_name(query, alias, expected):
    assert food_matching._same_name(query, alias) is expected


def test_find_food_skips_wrong_accent_hit_and_finds_next():
    """search_foods so không dấu nên kết quả đầu có thể sai dấu: phải xét tiếp các kết quả sau."""
    class Db(FakeDB):
        def rpc(self, name, params):
            rows = [hit(4, rank=1, alias="Bơ"), hit(1, rank=1, alias="Bò")]
            return SimpleNamespace(execute=lambda: SimpleNamespace(data=rows))
    food, how = food_matching.find_food(Db(), "Bò", None)
    assert food["id"] == 1 and how == "name_vi"


def test_find_food_prefers_food_named_exactly_over_alias_of_other_food():
    class Db(FakeDB):
        def rpc(self, name, params):
            rows = [hit(1, rank=1, alias="Chả giò"), hit(3, rank=1, alias="Chả giò")]
            return SimpleNamespace(execute=lambda: SimpleNamespace(data=rows))
    assert food_matching.find_food(Db(), "Chả giò", None)[0]["id"] == 3


def test_find_food_never_substitutes_a_similar_food():
    db = FakeDB({"Mì nước": hit(2, rank=4, score=0.88), "Noodle soup": hit(1, rank=4, score=0.6)})
    assert food_matching.find_food(db, "Mì nước", "Noodle soup") == (None, None)


def test_food_data_covers_home_cooked_noodle_components():
    import csv
    from pathlib import Path
    path = Path(__file__).resolve().parents[2] / "data" / "foods" / "foods_vn.csv"
    with open(path, encoding="utf-8-sig", newline="") as f:
        rows = {r["code"]: r for r in csv.DictReader(f)}
    assert "mì trứng" in rows["mi-trung-luoc"]["aliases"].split("|")
    assert "nước xương heo" in rows["nuoc-dung-xuong-heo"]["aliases"].split("|")
    assert rows["nuoc-dung-xuong-heo"]["needs_verification"] == "true"     # số liệu mượn phải được đánh dấu


# =========================== POST /ai/recognize ===========================
class FakeRecognizer:
    def __init__(self, outcome=None, failure=None):
        self.outcome, self.failure, self.called = outcome, failure, 0

    def recognize(self, jpeg, voice=None):
        self.called += 1
        self.voice = voice
        if self.failure:
            raise self.failure
        return self.outcome


@pytest.fixture
def env(monkeypatch, profiles):
    """Giả lập Storage, ai_requests, hạn mức; trả về dict để test đọc lại."""
    state = {"uploaded": [], "removed": [], "logged": [], "used": 0, "limit": 20,
             "db": FakeDB({"Phở bò": hit(1), "Nước mía": hit(2)})}
    au = ai_route.ai_usage
    monkeypatch.setattr(au, "upload_image", lambda p, d: state["uploaded"].append(p))
    monkeypatch.setattr(au, "remove_image", lambda p: state["removed"].append(p))
    monkeypatch.setattr(au, "signed_url", lambda p, t: f"https://signed/{p}")
    monkeypatch.setattr(au, "daily_scan_limit", lambda s: state["limit"])
    monkeypatch.setattr(au, "scans_used_today", lambda u, s: state["used"])
    monkeypatch.setattr(au, "log_ai_request",
                        lambda *a, **k: state["logged"].append(a) or len(state["logged"]))
    monkeypatch.setattr(ai_route, "get_user_client", lambda token: state["db"])
    uid = str(uuid.uuid4())
    profiles[uid] = {"role": "user", "is_locked": False}
    state["uid"], state["headers"] = uid, {"Authorization": f"Bearer {make_token(uid)}"}
    return state


def use_recognizer(client, fake):
    client.app.dependency_overrides[ai_route.get_recognizer] = lambda: fake
    return fake


@pytest.fixture(autouse=True)
def clear_overrides(client):
    yield
    client.app.dependency_overrides.clear()


def outcome(*items, is_food=True):
    return RecognitionOutcome(AiResult(is_food=is_food, items=list(items)), "gemini-test", 1, 1234)


def post_image(client, env, data=None, meal_type="lunch"):
    return client.post("/ai/recognize", headers=env["headers"], data={"meal_type": meal_type},
                       files={"image": ("pho.jpg", data or make_image(), "image/jpeg")})


def test_recognize_valid_image(client, env):
    use_recognizer(client, FakeRecognizer(outcome(
        AiItem(name_vi="Phở bò", estimated_grams=550, confidence=0.93),
        AiItem(name_vi="Nước mía", estimated_grams=300, confidence=0.5))))
    r = post_image(client, env)
    assert r.status_code == 200, r.text
    body = r.json()
    assert body["is_food"] and body["meal_type"] == "lunch"
    assert body["image_path"].startswith(env["uid"] + "/") and body["image_path"].endswith(".jpg")
    assert body["image_url"].startswith("https://signed/")
    assert [i["status"] for i in body["items"]] == ["matched", "no_data"]
    assert body["total_kcal"] == 429.0 and body["has_unresolved"] is True   # chỉ cộng món matched
    assert body["items"][1]["low_confidence"] is True and body["items"][1]["kcal"] is None
    assert body["items"][0]["kcal_100g"] == 78.0 and body["items"][1]["kcal_100g"] is None
    assert env["logged"][0][3] == "success" and body["scans_left_today"] == 19


def test_recognize_not_food(client, env):
    use_recognizer(client, FakeRecognizer(outcome(is_food=False)))
    body = post_image(client, env).json()
    assert body["is_food"] is False and body["items"] == [] and body["image_path"] is None
    assert env["removed"] == env["uploaded"]          # không giữ ảnh không phải đồ ăn


def test_recognize_bad_json_failure(client, env):
    use_recognizer(client, FakeRecognizer(failure=GeminiFailure("error", "AI_BAD_RESPONSE", 502, "AI trả kết quả không đọc được", "invalid_json")))
    r = post_image(client, env)
    assert r.status_code == 502 and r.json()["error"]["code"] == "AI_BAD_RESPONSE"
    assert env["logged"][0][3] == "error" and env["removed"] == env["uploaded"]


def test_recognize_quota_exhausted(client, env):
    use_recognizer(client, FakeRecognizer(failure=GeminiFailure("quota", "AI_QUOTA_EXCEEDED", 503, "Hệ thống AI đang quá tải", "429")))
    r = post_image(client, env)
    assert r.status_code == 503 and "quá tải" in r.json()["error"]["message"]
    assert env["logged"][0][3] == "quota"


def test_recognize_daily_limit(client, env):
    fake = use_recognizer(client, FakeRecognizer(outcome()))
    env["used"] = 20
    r = post_image(client, env)
    assert r.status_code == 429 and r.json()["error"]["code"] == "SCAN_LIMIT_REACHED"
    assert "nhập món thủ công" in r.json()["error"]["message"]
    assert fake.called == 0 and env["uploaded"] == []    # không tốn lượt gọi AI, không lưu ảnh


def test_recognize_admin_exempt_from_limit(client, env, profiles):
    profiles[env["uid"]]["role"] = "super_admin"
    use_recognizer(client, FakeRecognizer(outcome(is_food=False)))
    env["used"] = 999
    assert post_image(client, env).status_code == 200


def test_recognize_rejects_wrong_format(client, env):
    fake = use_recognizer(client, FakeRecognizer(outcome()))
    r = client.post("/ai/recognize", headers=env["headers"],
                    files={"image": ("virus.jpg", b"MZ\x90\x00 day la file exe", "image/jpeg")})
    assert r.status_code == 415 and fake.called == 0


def test_recognize_requires_login(client):
    assert client.post("/ai/recognize", files={"image": ("a.jpg", make_image(), "image/jpeg")}).status_code == 401


def test_default_meal_type_by_hour():
    assert [ai_route.default_meal_type(h) for h in (7, 12, 15, 19, 22)] == \
           ["breakfast", "lunch", "snack", "dinner", "snack"]


# =========================== POST /meals ===========================
@pytest.fixture
def meal_env(monkeypatch, profiles):
    db = FakeDB(share=True)
    feedback = []
    monkeypatch.setattr(meals_route, "get_user_client", lambda token: db)
    monkeypatch.setattr(meals_route, "get_admin_client",
                        lambda: SimpleNamespace(table=lambda n: SimpleNamespace(
                            insert=lambda rows: SimpleNamespace(execute=lambda: feedback.extend(rows)))))
    uid = str(uuid.uuid4())
    profiles[uid] = {"role": "user", "is_locked": False}
    return SimpleNamespace(db=db, feedback=feedback, uid=uid, headers={"Authorization": f"Bearer {make_token(uid)}"})


def test_meal_recomputes_nutrition_from_db(client, meal_env):
    r = client.post("/meals", headers=meal_env.headers, json={
        "meal_type": "lunch", "image_path": f"{meal_env.uid}/2026/10/a.jpg", "ai_request_id": 5,
        "items": [{"food_id": 1, "grams": 400, "ai_label": "Phở bò", "ai_confidence": 0.9,
                   "manual_kcal": 5000}]})   # số app gửi bị bỏ qua vì món có food_id và có số liệu
    assert r.status_code == 201, r.text
    body = r.json()
    assert body["items"][0]["kcal"] == 312.0 and body["total_kcal"] == 312.0   # 78 / 100 × 400
    assert body["source"] == "ai" and body["feedback_created"] == 0              # tên không đổi


def test_meal_no_data_food_requires_manual(client, meal_env):
    r = client.post("/meals", headers=meal_env.headers, json={"meal_type": "snack", "items": [{"food_id": 2, "grams": 300}]})
    assert r.status_code == 422 and r.json()["error"]["code"] == "FOOD_NO_DATA"
    r = client.post("/meals", headers=meal_env.headers,
                    json={"meal_type": "snack", "items": [{"food_id": 2, "grams": 300, "manual_kcal": 180}]})
    assert r.status_code == 201 and r.json()["total_kcal"] == 180.0


def test_meal_manual_item_and_validation(client, meal_env):
    r = client.post("/meals", headers=meal_env.headers, json={"meal_type": "dinner",
                    "items": [{"name": "Bánh nhà làm", "grams": 120, "manual_kcal": 350, "manual_protein": 6}]})
    assert r.status_code == 201 and r.json()["source"] == "manual"
    r = client.post("/meals", headers=meal_env.headers, json={"meal_type": "dinner", "items": [{"grams": 120}]})
    assert r.status_code == 422


def test_meal_rejects_other_users_image(client, meal_env):
    r = client.post("/meals", headers=meal_env.headers, json={"meal_type": "lunch",
                    "image_path": "nguoi-khac/2026/10/x.jpg", "items": [{"food_id": 1, "grams": 100}]})
    assert r.status_code == 403


def test_meal_feedback_when_renamed_and_sharing_on(client, meal_env):
    r = client.post("/meals", headers=meal_env.headers, json={"meal_type": "lunch", "ai_request_id": 7,
                    "image_path": f"{meal_env.uid}/2026/10/b.jpg",
                    "items": [{"food_id": 1, "grams": 500, "ai_label": "Bún bò Huế"}]})
    assert r.json()["feedback_created"] == 1
    fb = meal_env.feedback[0]
    assert fb["ai_label"] == "Bún bò Huế" and fb["correct_label"] == "Phở bò" and fb["status"] == "pending"


def test_meal_no_feedback_when_sharing_off(client, meal_env):
    meal_env.db.share = False
    r = client.post("/meals", headers=meal_env.headers, json={"meal_type": "lunch",
                    "items": [{"food_id": 1, "grams": 500, "ai_label": "Bún bò Huế"}]})
    assert r.json()["feedback_created"] == 0 and meal_env.feedback == []


@pytest.fixture(autouse=True)
def accepted_ai_consent(client):
    # Bộ test nhận diện cũ tập trung ảnh/hạn mức. Test đồng ý riêng ở test_gd8a1.py.
    from app.api.routes.assistant_deps import require_ai_consent
    client.app.dependency_overrides[require_ai_consent] = lambda: None
    yield
    client.app.dependency_overrides.pop(require_ai_consent, None)
