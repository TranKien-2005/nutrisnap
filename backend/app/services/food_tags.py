"""Thành phần dễ gây dị ứng / không hợp chế độ ăn của món (U16, U18).

Bảng foods không có danh sách nguyên liệu, nên thẻ thành phần (ingredient_tags) lấy từ 3 nguồn, gộp lại:
1. foods.ingredient_tags trong CSDL (09_gd8.sql): script scripts/tag_foods.py điền sẵn cho món chung,
   admin sửa ở GĐ9;
2. KNOWN_DISHES: thành phần THƯỜNG CÓ của món Việt mà tên không nói ra (bánh xèo có tôm, thịt; gỏi cuốn có
   tôm, chấm tương đậu phộng...);
3. quy tắc theo TÊN món (áp dụng được cho cả món riêng người dùng tự tạo và món mới thêm sau này).

Vì công thức mỗi nơi mỗi khác và nhận diện ảnh không biết hết thành phần, cảnh báo luôn ghi "có thể chứa",
không khẳng định tuyệt đối (U18). Món Việt nói chung hay nêm nước mắm (cá), mắm tôm / dầu hào (hải sản):
cảnh báo chung được thêm khi người dùng khai báo dị ứng cá / hải sản hoặc ăn chay.
"""
import re

from app.core.text import normalize_text

TAGS = ("meat", "poultry", "fish", "shellfish", "egg", "milk", "peanut", "tree_nut", "soy", "gluten", "sesame")
TAG_LABELS = {
    "meat": "thịt", "poultry": "thịt gia cầm", "fish": "cá", "shellfish": "hải sản (tôm, cua, mực, ốc...)",
    "egg": "trứng", "milk": "sữa", "peanut": "đậu phộng", "tree_nut": "các loại hạt (điều, hạnh nhân...)",
    "soy": "đậu nành", "gluten": "gluten (lúa mì)", "sesame": "mè (vừng)",
}

# ----- 2. Thành phần thường có của món Việt (khóa = tên đã bỏ dấu) -----
_M, _P, _F, _S, _E, _MI, _PN, _TN, _SO, _G, _SE = TAGS
KNOWN_DISHES: dict[str, set[str]] = {
    "banh mi thit": {_M, _G, _E}, "banh mi op la": {_E, _G}, "banh mi chao": {_E, _M, _G}, "banh bao": {_G, _M, _E},
    "banh xeo": {_S, _M}, "banh khot": {_S}, "banh can": {_E}, "banh beo": {_S}, "banh bot loc": {_S, _M},
    "banh cuon": {_M}, "banh gio": {_M}, "banh chung": {_M}, "banh tet": {_M}, "banh pia": {_G, _E},
    "banh trang nuong": {_E, _S}, "banh trang tron": {_E, _S, _PN}, "banh flan": {_E, _MI}, "banh u": {_M},
    "pho bo": {_M}, "pho cuon": {_M}, "pho ga": {_P}, "mi tom (mi goi)": {_G}, "mi trung luoc": {_G, _E},
    "bun thit nuong": {_M, _PN}, "bun cha": {_M}, "bun dau mam tom": {_SO, _S, _M}, "bun mam": {_F, _S, _M},
    "bun ca": {_F}, "bun moc": {_M}, "bun oc": {_S}, "hu tieu": {_M, _S}, "hu tieu nam vang": {_M, _S},
    "mi quang": {_M, _S, _PN, _E}, "cao lau": {_M, _G}, "banh canh": {_M}, "banh canh cua": {_S},
    "mien ga": {_P}, "mien luon": {_F}, "mi xao bo": {_M, _G}, "mi van than": {_G, _M, _S, _E},
    "bun rieu": {_S, _SO}, "bun bo hue": {_M, _S},
    "canh chua": {_F}, "canh cai thit bam": {_M}, "canh kho qua nhoi thit": {_M}, "sup cua": {_S, _E},
    "chao long": {_M}, "chao ga": {_P}, "chao thit bam": {_M}, "hoanh thanh nuoc": {_G, _M, _S}, "canh khoai mo": {_S},
    "com chien duong chau": {_E, _M, _S}, "com chien trung": {_E}, "com thit kho trung": {_M, _E},
    "com hen": {_S, _PN}, "xoi ga": {_P}, "xoi man": {_M, _E}, "com tam suon bi cha": {_M, _E}, "com tam suon": {_M},
    "com ga": {_P},
    "sua dau nanh": {_SO}, "tra sua tran chau": {_MI}, "sinh to bo": {_MI}, "sua tuoi nguyen kem": {_MI},
    "ca phe sua da": {_MI}, "bia": {_G},
    "ca kho to": {_F}, "ga ran": {_P, _G, _E}, "goi cuon": {_S, _M, _PN}, "ca ri ga": {_P}, "thit kho trung": {_M, _E},
    "dau hu sot ca chua": {_SO}, "cha gio": {_M, _S, _E}, "nem chua": {_M},
    "ha cao": {_S, _M, _G}, "tau hu nuoc duong": {_SO}, "bot chien": {_E}, "bap xao": {_MI, _S}, "goi ga": {_P, _PN},
    "mi xao hai san": {_E}, "mi xao rau": {_E}, "mi bo kho": {_E}, "bun bo nam bo": {_PN}, "bun thang": {_P, _M, _E},
    "pho tron": {_M, _PN}, "hu tieu xao": {_M, _S}, "hu tieu kho": {_M, _S}, "mien xao cua": {_E, _SO},
    "com chien hai san": {_E, _SO}, "com chien xuc xich": {_E, _SO}, "xoi thit kho": {_E},
    "xiu mai": {_M}, "hau nuong mo hanh": {_PN}, "lau thai": {_M, _S}, "goi du du": {_M, _S, _PN},
    "goi xoai": {_S, _PN}, "goi tom thit": {_PN}, "canh rau den": {_S}, "sup bi do": {_MI},
    "hamburger": {_M, _G, _E, _SE}, "pizza pho mai": {_G, _MI}, "banh donut": {_G, _E, _MI},
    "banh bong lan": {_G, _E, _MI}, "banh sung bo": {_G, _E, _MI}, "banh pancake": {_G, _E, _MI},
    "banh waffle": {_G, _E, _MI}, "banh quy socola": {_E, _MI}, "banh tieu": {_G, _SE},
    "banh mi cha lua": {_E}, "sandwich trung": {_MI}, "sandwich ga": {_E}, "vo banh hamburger": {_G, _SE},
    "socola den": {_MI, _SO}, "yen mach nau": {_G}, "tuong miso": {_SO}, "dau hao": {_S}, "tuong den": {_SO, _G},
    "khoai tay nghien": {_MI}, "thanh cua": {_F, _E}, "che thai": {_MI}, "bac xiu": {_MI}, "sinh to xoai": {_MI},
    "sinh to dau": {_MI}, "sinh to chuoi": {_MI},
}

# ----- 3. Quy tắc theo tên (chữ thường CÓ DẤU: "cá" khác "cà", "bơ (butter)" khác quả bơ) -----
_RULES = {
    "shellfish": r"\b(tôm|cua|ghẹ|mực|bạch tuộc|nghêu|ngao|sò|hến|ốc|hàu|tép|hải sản|chem chép|vẹm)\b",
    "fish": r"\b(cá|mắm|lươn)\b",
    "egg": r"\btrứng\b|\bhột (gà|vịt|cút)|ốp la|\bflan\b|mayonnaise",
    "milk": r"\bsữa\b(?! đậu| hạt| dừa)|phô mai|\(butter\)|\bbơ sữa|\bkem\b|sữa chua|yaourt",
    "peanut": r"đậu phộng|\blạc\b",
    "tree_nut": r"hạt điều|hạnh nhân|óc chó|hạt dẻ|mắc ca|macca",
    "soy": r"đậu nành|đậu hũ|đậu hủ|đậu phụ|tàu hũ|tào phớ|nước tương|xì dầu|\bchao\b",
    "gluten": r"bánh mì|bột mì|(?<!khoai )\bmì\b(?! quảng)|bánh bao|\bnui\b|bánh quy|sủi cảo|hoành thánh|vằn thắn|\bbia\b|há cảo|bánh pía",
    "sesame": r"\bmè\b|\bvừng\b",
    "poultry": r"\b(gà|vịt|ngan|chim|bồ câu|cút)\b",
    "meat": r"\b(thịt|heo|lợn|bò|sườn|giò|nem|dê|bê|lòng|bì|gân)\b|chả lụa|chả giò|xúc xích|lạp xưởng|pate|giăm bông|"
            r"dăm bông|xá xíu|ba chỉ|bao tử|phá lấu|mỡ heo",
}
_RULES_RE = {k: re.compile(v) for k, v in _RULES.items()}
# Bỏ các cụm làm nhầm trước khi áp quy tắc: "trứng gà" / "hột vịt" là trứng (không phải thịt gà, vịt), "rau chân vịt"
# là rau bina, "sữa bò" là sữa, "lòng trắng trứng" không phải lòng heo, "thịt gà" là gia cầm (không tính là thịt đỏ)
_NOT_POULTRY = re.compile(r"(trứng|hột) (gà|vịt lộn|vịt|cút)|chân vịt")
_NOT_MEAT = re.compile(r"sữa bò|bò húc|sừng bò|lòng (trắng|đỏ)|thịt (gà|vịt|ngan|chim|bồ câu|cút)")


def infer_tags(name: str, aliases: list[str] | None = None) -> set[str]:
    out: set[str] = set()
    for text in [name, *(aliases or [])]:
        lower = (text or "").lower()
        out |= KNOWN_DISHES.get(normalize_text(text), set())
        for tag, rx in _RULES_RE.items():
            probe = lower
            if tag == "poultry":
                probe = _NOT_POULTRY.sub(" ", probe)
            if tag == "meat":
                probe = _NOT_MEAT.sub(" ", probe)
                if _RULES_RE["poultry"].search(_NOT_POULTRY.sub(" ", lower)):   # "Gà luộc (thịt và da)": chữ "thịt" của gà
                    probe = re.sub(r"\bthịt\b", " ", probe)
            if rx.search(probe):
                out.add(tag)
    return out


def food_tags(food: dict) -> set[str]:
    """Thẻ cuối cùng của một món = thẻ trong CSDL ∪ món quen thuộc ∪ quy tắc theo tên."""
    stored = {t for t in (food.get("ingredient_tags") or []) if t in TAGS}
    return stored | infer_tags(food.get("name_vi") or "", food.get("aliases") or [])


# ----- Dị ứng người dùng khai báo (chữ tự do, ví dụ "tôm, đậu phộng, sữa") -> thẻ -----
_ALLERGY_MAP = [   # (mẫu trên chuỗi đã bỏ dấu, các thẻ)
    (r"hai san|seafood", {"shellfish", "fish"}),
    (r"\b(tom|cua|ghe|muc|oc|ngheu|ngao|so|hau|hen|tep|giap xac|shellfish|shrimp|crab|prawn)\b", {"shellfish"}),
    (r"\b(ca|fish|mam)\b", {"fish"}),
    (r"\b(trung|egg)", {"egg"}),
    (r"\b(sua|lactose|pho mai|bo sua|milk|dairy|cheese)\b", {"milk"}),
    (r"dau phong|\blac\b|peanut", {"peanut"}),
    (r"hat dieu|hanh nhan|oc cho|hat de|mac ca|macca|\bcac loai hat\b|\bhat\b|tree nut|\bnuts?\b", {"tree_nut"}),
    (r"dau nanh|dau hu|dau phu|dau hu|\bsoy", {"soy"}),
    (r"gluten|bot mi|lua mi|wheat|celiac", {"gluten"}),
    (r"\b(me|vung|sesame)\b", {"sesame"}),
]
_ALLERGY_RE = [(re.compile(p), tags) for p, tags in _ALLERGY_MAP]


def allergy_tags(allergies: list[str] | None) -> set[str]:
    out: set[str] = set()
    for a in allergies or []:
        plain = normalize_text(a)
        for rx, tags in _ALLERGY_RE:
            if rx.search(plain):
                out |= tags
    return out


def matches_free_text(food: dict, allergies: list[str] | None) -> list[str]:
    """Dị ứng KHÔNG thuộc nhóm có thẻ (ví dụ "dứa", "xoài"): so trực tiếp với tên / tên gọi khác của món."""
    names = [normalize_text(food.get("name_vi") or "")] + [normalize_text(a) for a in food.get("aliases") or []]
    hits = []
    for a in allergies or []:
        term = normalize_text(a)
        if len(term) >= 2 and any(re.search(rf"\b{re.escape(term)}\b", n) for n in names):
            hits.append(a.strip())
    return hits


# ----- Chế độ ăn (profiles.diet_type là chữ hiển thị: "Ăn chay có trứng sữa", "Thuần chay", "Ít tinh bột") -----
def diet_rules(diet_type: str | None) -> dict:
    """Trả {'exclude': thẻ phải loại, 'label': tên chế độ, 'prefer_low_carb': bool, 'vegetarian': bool}."""
    d = normalize_text(diet_type)
    if re.search(r"thuan chay|vegan", d):
        return {"exclude": {"meat", "poultry", "fish", "shellfish", "egg", "milk"}, "label": "thuần chay",
                "prefer_low_carb": False, "vegetarian": True}
    if re.search(r"\bchay\b|vegetarian", d):
        return {"exclude": {"meat", "poultry", "fish", "shellfish"}, "label": "ăn chay có trứng sữa",
                "prefer_low_carb": False, "vegetarian": True}
    if re.search(r"it tinh bot|low ?carb|keto", d):
        return {"exclude": set(), "label": "ít tinh bột", "prefer_low_carb": True, "vegetarian": False}
    return {"exclude": set(), "label": None, "prefer_low_carb": False, "vegetarian": False}


# Món có nước dùng / nêm mắm theo cách nấu phổ biến: KHÔNG hợp người ăn chay dù tên không có thịt cá
VEG_RISKY_CATEGORIES = {"Bún/Phở/Mì", "Canh/Súp", "Món mặn", "Cơm", "Bánh"}
_VEG_OK_NAME = re.compile(r"\bchay\b|cơm trắng|gạo lứt|xôi trắng|xôi xéo|bánh mì không|bánh mì sandwich|đậu hũ|"
                          r"bánh flan|bánh đúc|bánh ướt|bánh tráng nướng|bánh gạo", re.IGNORECASE)


def veg_suitable(food: dict, tags: set[str], exclude: set[str]) -> bool:
    if tags & exclude:
        return False
    if food.get("owner_id"):                      # món riêng của người dùng: người dùng tự biết công thức
        return True
    if food.get("category") in VEG_RISKY_CATEGORIES and not _VEG_OK_NAME.search(food.get("name_vi") or ""):
        return False
    return True


def general_notes(user_tags: set[str], vegetarian: bool) -> list[str]:
    notes = []
    if user_tags & {"fish", "shellfish"}:
        notes.append("Nhiều món Việt nêm nước mắm (cá), mắm tôm hoặc dầu hào (hải sản) dù tên món không ghi; "
                     "hãy hỏi kỹ người nấu hoặc tự nấu với gia vị thay thế.")
    if vegetarian:
        notes.append("Món chay vẫn có thể được nêm nước mắm; khi nấu hãy thay bằng nước tương hoặc muối.")
    return notes
