"""Phần 2: prompt thước đo chén / đũa, món dùng chung + số người ăn, lời bình sau bữa (lọc chặt)."""
import json

import pytest

from app.services.gemini_service import AiItem, AiResult
from app.services.meal_comment import VOICES, clamp_diners, sanitize_comment
from tests.test_ai_recognition import (  # noqa: F401  (fixture dùng chung)
    FakeRecognizer, accepted_ai_consent, clear_overrides, env, make_image, no_label_cache, no_sleep, outcome, post_image,
    recognizer,
    use_recognizer,
)


# ---------- Lọc lời bình ----------
@pytest.mark.parametrize("text", [
    "Bún chả mà thêm đĩa rau sống là chuẩn Hà Nội rồi đó!",
    "Cháu ăn phở nhớ vắt chút chanh cho thơm nhé.",
])
def test_friendly_comment_kept(text):
    assert sanitize_comment(text) == text


@pytest.mark.parametrize("text", [
    "Bữa này khoảng 650 calo, hợp lý đấy!",
    "Món này giúp bạn giảm cân hiệu quả.",
    "Cẩn thận tăng cân nha bạn.",
    "Ăn kiểu này dễ béo phì lắm.",
    "Bạn thật lười nấu ăn.",                    # từ phán xét
    "Người tiểu đường nên hạn chế món này.",     # khuyên về bệnh
    "Nhìn đĩa cơm này là thấy 2 kg rồi.",
])
def test_comment_about_body_food_amount_or_health_dropped(text):
    assert sanitize_comment(text) is None


def test_comment_trimmed_quotes_and_long_text_cut_at_sentence():
    assert sanitize_comment('  "Cơm tấm sườn nướng thơm lừng!"  ') == "Cơm tấm sườn nướng thơm lừng!"
    long = "Cơm tấm sườn bì chả đầy đủ, thêm chén nước mắm chua ngọt là đúng điệu Sài Gòn. " * 4
    cut = sanitize_comment(long)
    assert cut is not None and len(cut) <= 160 and cut.endswith(".")
    assert sanitize_comment("a" * 400) is None   # không có chỗ cắt hợp lý -> bỏ
    assert sanitize_comment(None) is None and sanitize_comment("   ") is None


def test_word_boundary_does_not_drop_innocent_words():
    assert sanitize_comment("Ngày nào cũng có canh chua thì vui ghê.") is not None   # "ngay" không phải "gay"


@pytest.mark.parametrize("raw, expected", [(None, None), (0, None), (1, 1), (3.4, 3), (12, 12), (13, None), ("x", None)])
def test_clamp_diners(raw, expected):
    assert clamp_diners(raw) == expected


# ---------- Prompt và kết quả Gemini ----------
GOOD = json.dumps({"is_food": True, "diners": 3, "comment": "Mâm cơm nhà đủ canh đủ rau, nhìn là thấy ấm!",
                   "items": [{"name_vi": "Cơm trắng", "estimated_grams": 150, "confidence": 0.9, "shared": False},
                             {"name_vi": "Canh chua", "estimated_grams": 900, "confidence": 0.8, "shared": True}]})


def test_prompt_has_scale_references_and_voice_in_single_text_part():
    r, calls = recognizer([GOOD, GOOD])
    out = r.recognize(make_image(), voice="grandma")
    texts = [p["text"] for p in calls.calls[0]["input"] if p["type"] == "text"]
    assert len(texts) == 1
    assert "PHẦN NHÌN THẤY" in texts[0] and "đôi đũa" in texts[0] and "chén cơm" in texts[0]
    assert VOICES["grandma"] in texts[0]
    assert out.result.diners == 3 and out.result.items[1].shared is True and out.result.comment
    r.recognize(make_image())                                    # không chọn giọng: bạn thân
    assert VOICES["friend"] in calls.calls[1]["input"][0]["text"]


def test_not_food_clears_comment():
    r, _ = recognizer([json.dumps({"is_food": False, "items": [], "comment": "Đây là cái ghế."})])
    out = r.recognize(make_image())
    assert out.result.comment is None and out.result.items == []


def test_old_style_response_without_new_fields_still_valid():
    r, _ = recognizer([json.dumps({"is_food": True, "items": [{"name_vi": "Phở bò", "estimated_grams": 550,
                                                                "confidence": 0.93}]})])
    out = r.recognize(make_image())
    assert out.result.comment is None and out.result.diners is None and out.result.items[0].shared is False


# ---------- POST /ai/recognize ----------
def test_recognize_returns_comment_diners_and_shared(client, env):
    fake = use_recognizer(client, FakeRecognizer(outcome(
        AiItem(name_vi="Phở bò", estimated_grams=550, confidence=0.93, shared=False),
        AiItem(name_vi="Nước mía", estimated_grams=600, confidence=0.8, shared=True))))
    fake.outcome.result.comment = "Phở nóng kèm ly nước mía mát, sáng nay đúng chuẩn!"
    fake.outcome.result.diners = 2
    r = client.post("/ai/recognize", headers=env["headers"], data={"meal_type": "lunch", "voice": "chef"},
                    files={"image": ("pho.jpg", make_image(), "image/jpeg")})
    assert r.status_code == 200, r.text
    body = r.json()
    assert body["comment"].startswith("Phở nóng") and body["diners_hint"] == 2
    assert [i["shared"] for i in body["items"]] == [False, True]
    assert fake.voice == "chef"


def test_recognize_drops_bad_comment_and_bad_diners(client, env):
    fake = use_recognizer(client, FakeRecognizer(outcome(AiItem(name_vi="Phở bò", estimated_grams=550, confidence=0.9))))
    fake.outcome.result.comment = "Tô này 600 kcal, ăn ít thôi."
    fake.outcome.result.diners = 40
    body = post_image(client, env).json()
    assert body["comment"] is None and body["diners_hint"] is None
    assert fake.voice is None


def test_recognize_rejects_unknown_voice(client, env):
    use_recognizer(client, FakeRecognizer(outcome(AiItem(name_vi="Phở bò", estimated_grams=550, confidence=0.9))))
    r = client.post("/ai/recognize", headers=env["headers"], data={"voice": "robot"},
                    files={"image": ("pho.jpg", make_image(), "image/jpeg")})
    assert r.status_code == 422


def test_result_model_accepts_shared_default_false():
    assert AiResult(is_food=True, items=[AiItem(name_vi="Cơm", estimated_grams=150, confidence=0.9)]).items[0].shared is False
