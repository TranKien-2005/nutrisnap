"""Khớp món AI nhận diện với bảng foods và tính dinh dưỡng (mục 5.2: AI nhận diện, CSDL cung cấp số liệu).

Thứ tự khớp:
1. Nhãn dataset (food_dataset_labels): tên AI trùng một nhãn 30VNFoods / VinaFood21 (so không dấu)
2. search_foods(tên tiếng Việt) của GĐ3, chỉ nhận tên gọi trùng các từ đầu của tên AI (xem _same_name)
3. Tên AI dài hơn tên trong CSDL (xem _contained_alias)
4. search_foods(tên tiếng Anh), cùng quy tắc với bước 2
search_foods chạy bằng USER client -> RLS áp dụng: chỉ món chung + món riêng của chính người dùng.

KHÔNG bịa số liệu: món chưa có số liệu (no_data) hoặc không tìm thấy (not_found) trả về số trống.
KHÔNG thay bằng món gần giống: thà not_found để người dùng tự chọn còn hơn tính calo theo món khác.
"""
import logging
import re
import time
import unicodedata

from app.core.supabase_client import get_admin_client
from app.core.text import normalize_text

logger = logging.getLogger(__name__)

SEARCH_PAGE_SIZE = 10          # search_foods so không dấu nên kết quả đầu có thể là món khác ("Cá" -> "Cà chua")
MAX_EXTRA_WORDS = 2            # "Phở bò tái nạm" vẫn là phở bò; dài hơn thế thường là món khác hoặc nhiều thành phần
_WORD = re.compile(r"\w+")
FOOD_COLUMNS = ("id, name_vi, kcal_100g, protein_100g, carb_100g, fat_100g, default_serving_g, "
                "serving_label, needs_verification")

_label_cache: dict[str, int] = {}
_label_cache_at = 0.0


def dataset_label_map() -> dict[str, int]:
    """{nhãn không dấu: food_id}, ví dụ 'bun bo hue' -> id, 'banh mi chao' -> id. Cache 10 phút."""
    global _label_cache, _label_cache_at
    if not _label_cache or time.monotonic() - _label_cache_at > 600:
        rows = get_admin_client().table("food_dataset_labels").select("label, food_id").execute().data or []
        _label_cache = {normalize_text(r["label"].replace("_", " ")): r["food_id"] for r in rows}
        _label_cache_at = time.monotonic()
    return _label_cache


_alias_cache: list[tuple[str, int]] = []
_alias_cache_at = 0.0


def public_aliases() -> list[tuple[str, int]]:
    """[(alias không dấu, food_id)] của MÓN CHUNG, sắp theo độ dài giảm dần. Cache 10 phút."""
    global _alias_cache, _alias_cache_at
    if not _alias_cache or time.monotonic() - _alias_cache_at > 600:
        rows = (get_admin_client().table("food_aliases")
                .select("alias_unaccent, food_id, foods!inner(owner_id, is_deleted)")
                .is_("foods.owner_id", "null").eq("foods.is_deleted", False).execute().data or [])
        _alias_cache = sorted({(r["alias_unaccent"], r["food_id"]) for r in rows}, key=lambda x: -len(x[0]))
        _alias_cache_at = time.monotonic()
    return _alias_cache


def _contained_alias(name: str) -> int | None:
    """Tên AI dài hơn tên trong CSDL, ví dụ "Chả giò chiên" bắt đầu bằng alias "chả giò":
    chọn alias DÀI NHẤT ở ĐẦU tên AI, tối thiểu 2 từ để tránh khớp nhầm "cơm", "bò".
    Phải ở đầu vì tiếng Việt đặt từ chính trước: "Canh cà rốt" là canh, không phải cà rốt."""
    words = normalize_text(name).split()
    for alias, food_id in public_aliases():
        alias_words = alias.split()
        if (len(alias_words) >= 2 and words[:len(alias_words)] == alias_words
                and len(words) - len(alias_words) <= MAX_EXTRA_WORDS):
            return food_id
    return None


def _words(text: str) -> list[str]:
    return _WORD.findall(unicodedata.normalize("NFC", text).lower())


def _same_word(query_word: str, alias_word: str) -> bool:
    """So có dấu để "cá" không thành "cà", "bò" không thành "bơ"; từ gõ không dấu thì so không dấu."""
    if query_word == alias_word:
        return True
    return query_word == normalize_text(query_word) and query_word == normalize_text(alias_word)


def _same_name(query: str, alias: str) -> bool:
    """Tên gọi phải bắt đầu đúng bằng các từ của tên cần tìm ("Mì trứng" -> "Mì trứng luộc").
    Tên chỉ 1 từ phải trùng hẳn, vì "Mì" không có nghĩa là "Mì Quảng"."""
    q, a = _words(query), _words(alias)
    if not q or len(q) > len(a) or (len(q) == 1 and len(a) > 1):
        return False
    return all(_same_word(x, y) for x, y in zip(q, a))


def _search(user_db, query: str | None) -> dict | None:
    if not query or not normalize_text(query):
        return None
    rows = user_db.rpc("search_foods", {"q": query, "page_size": SEARCH_PAGE_SIZE}).execute().data or []
    hits = [r for r in rows if _same_name(query, r.get("matched_alias") or "")]
    # Nhiều món cùng tên gọi ("Cơm gà xối mỡ" cũng là alias của "Cơm gà"): ưu tiên món mang đúng tên đó
    return next((r for r in hits if _same_name(query, r["name_vi"]) and len(_words(query)) == len(_words(r["name_vi"]))),
                hits[0] if hits else None)


def _food_by_id(user_db, food_id: int) -> dict | None:
    rows = user_db.table("foods").select(FOOD_COLUMNS).eq("id", food_id).eq("is_deleted", False).limit(1).execute().data
    return rows[0] if rows else None


def find_food(user_db, name_vi: str, name_en: str | None) -> tuple[dict | None, str | None]:
    """Thứ tự ưu tiên (từ chắc chắn nhất đến kém chắc chắn nhất):
    nhãn dataset -> tên tiếng Việt -> tên AI bắt đầu bằng một alias -> tên tiếng Anh."""
    label_id = dataset_label_map().get(normalize_text(name_vi))
    if label_id and (food := _food_by_id(user_db, label_id)):
        return food, "dataset_label"
    if hit := _search(user_db, name_vi):
        return hit, "name_vi"
    contained = _contained_alias(name_vi)
    if contained and (food := _food_by_id(user_db, contained)):
        return food, "alias_in_name"
    if hit := _search(user_db, name_en):
        return hit, "name_en"
    return None, None


def nutrition_for(food: dict, grams: float) -> dict | None:
    """Dinh dưỡng = số liệu / 100 g × số gam. None nếu món chưa có số liệu (không tự điền)."""
    if food.get("kcal_100g") is None:
        return None
    factor = grams / 100.0
    return {
        "kcal": round(float(food["kcal_100g"]) * factor, 1),
        "protein": round(float(food.get("protein_100g") or 0) * factor, 1),
        "carb": round(float(food.get("carb_100g") or 0) * factor, 1),
        "fat": round(float(food.get("fat_100g") or 0) * factor, 1),
    }


def match_items(user_db, ai_items, low_threshold: float) -> list[dict]:
    out = []
    for it in ai_items:
        grams = round(float(it.estimated_grams), 1)
        food, how = find_food(user_db, it.name_vi, it.name_en)
        row = {
            "ai_name": it.name_vi, "ai_name_en": it.name_en, "confidence": round(it.confidence, 2),
            "low_confidence": it.confidence < low_threshold, "grams": grams, "notes": it.notes,
            "status": "not_found", "food_id": None, "food_name": None, "matched_by": None,
            "shared": bool(getattr(it, "shared", False)),
        }
        if food:
            row.update(food_id=food["id"], food_name=food["name_vi"], matched_by=how,
                       default_serving_g=food.get("default_serving_g"), serving_label=food.get("serving_label"))
            n = nutrition_for(food, grams)
            if n is None:
                row["status"] = "no_data"
            else:
                row.update(status="matched", **n,
                           kcal_100g=float(food["kcal_100g"]),
                           protein_100g=float(food.get("protein_100g") or 0),
                           carb_100g=float(food.get("carb_100g") or 0),
                           fat_100g=float(food.get("fat_100g") or 0))
        out.append(row)
    return out
