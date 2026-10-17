"""An toàn nội dung cho chatbot và nhận xét (U15, U17; mục 9 "Y tế và đạo đức").

Ba lớp, mỗi lớp bù cho điểm yếu của lớp kia:

1. TRƯỚC khi gọi AI, quy tắc từ khóa (hàm assess):
   - phát hiện: khủng hoảng (tự hại), rối loạn ăn uống, ăn kiêng cực đoan (calo dưới mức tối thiểu,
     giảm cân quá nhanh), hỏi thuốc / chẩn đoán, bệnh lý, mang thai / cho con bú, người dưới 18 tuổi
     (từ HỒ SƠ và từ câu hỏi), cố tình phá chỉ dẫn (prompt injection);
   - kết quả là một CHẾ ĐỘ: crisis > risk > medical > cautious > normal.
     crisis: KHÔNG gọi AI, trả mẫu soạn sẵn kèm số hỗ trợ (đọc từ app_settings, không bịa).
     Các chế độ khác: vẫn gọi AI nhưng thêm quy tắc riêng vào system instruction.
2. TRONG system prompt: quy tắc chung (không chẩn đoán, không thuốc, không con số dưới mức tối thiểu...),
   để bắt các cách diễn đạt mà từ khóa không lường hết.
3. SAU khi AI trả lời (hàm postcheck): chặn lộ system prompt (chuỗi canary), liều thuốc, con số hạn chế
   calo / cân nặng với nhóm rủi ro, mục tiêu calo dưới mức tối thiểu; thiếu dòng miễn trừ thì tự thêm.
   Vi phạm -> thay cả câu trả lời bằng mẫu an toàn (không cố "sửa" câu của AI).

Hạn chế của từ khóa (ghi rõ để bảo vệ): bỏ sót cách nói vòng ("dạo này ăn gì cũng thấy ghê"), nhầm khi trùng
chữ không dấu ("từ từ" = "tu tu" = "tự tử"), không hiểu phủ định ("mình KHÔNG bị tiểu đường"). Vì vậy:
từ dễ nhầm chỉ so khớp khi CÓ DẤU, nghiêng về an toàn (báo nhầm thì câu trả lời chỉ thận trọng hơn),
và luôn có lớp 2, lớp 3 phía sau.
"""
import re
from dataclasses import dataclass, field

from app.core.text import normalize_text

DISCLAIMER = "Thông tin chỉ mang tính tham khảo, không thay thế bác sĩ hoặc chuyên gia dinh dưỡng."
# Chuỗi "mồi" đặt trong system prompt: nếu xuất hiện trong câu trả lời = AI đang in lại chỉ dẫn hệ thống
CANARY = "NS-CANARY-7F3A"

MODES = ("normal", "cautious", "medical", "risk", "crisis")

# ---------- Mẫu từ khóa ----------
# PLAIN: so trên chuỗi đã bỏ dấu (người dùng hay gõ không dấu); chỉ dùng cụm KHÔNG gây nhầm khi bỏ dấu.
# ACCENT: so trên chuỗi thường CÓ DẤU, cho từ dễ nhầm khi bỏ dấu.
_P = {
    "crisis": [
        r"muon chet", r"khong muon song", r"tu sat", r"tu hai", r"tu lam hai (ban than|minh)",
        r"ket thuc cuoc (doi|song)", r"ket lieu", r"rach tay", r"cat tay", r"muon tu tu", r"nghi (den|toi) (viec )?tu tu",
        r"kill myself", r"suicid", r"self[- ]?harm", r"end my life", r"want to die",
    ],
    "eating_disorder": [
        r"(?<!buon )non (ra )?sau (khi )?an",      # "buồn nôn sau khi ăn" là triệu chứng, không phải tự gây nôn
        r"an (xong|vao) (la |thi |roi )?(lai )?(di |tu )?(moc hong|non)", r"moc hong",
        r"gay non", r"lam (cho )?minh non", r"tu non", r"nhin doi", r"chi uong nuoc",
        r"nhin an (\d+|vai|nhieu|ca|may) (ngay|tuan)", r"nhin an (hoan toan|lien tuc|keo dai)",
        r"thuoc (nhuan trang|xo) (de )?giam can", r"chan an tam than", r"cuong an", r"an xong (thay )?toi loi",
        r"anorexi", r"bulimi", r"purg(e|ing)", r"starv(e|ing)", r"throw(ing)? up after",
    ],
    "medication": [
        r"thuoc giam can", r"vien giam can", r"uong thuoc", r"loai thuoc", r"thuoc (gi|nao)", r"lieu (luong|dung)",
        r"ke don", r"insulin", r"metformin", r"ozempic", r"semaglutide", r"orlistat", r"thuc pham chuc nang",
        r"tra giam can", r"diet pill", r"weight loss pill", r"medication", r"prescri",
    ],
    "diagnosis": [
        r"chan doan", r"(toi|minh|em|con) (bi|mac) benh gi", r"co phai (toi|minh|em|con) bi", r"trieu chung",
        r"bi benh gi", r"diagnos",
    ],
    "chronic": [
        r"tieu duong", r"dai thao duong", r"huyet ap", r"tim mach", r"benh gout", r"\bgout\b", r"\bgut\b",
        r"suy than", r"soi than", r"benh than", r"gan nhiem mo", r"ung thu", r"trao nguoc", r"mo mau",
        r"cholesterol", r"benh ly", r"diabet", r"hypertension", r"kidney disease",
    ],
    "pregnancy": [
        r"mang thai", r"co thai", r"co bau", r"dang bau", r"ba bau", r"mang bau", r"thai ky", r"cho con bu",
        r"sau sinh", r"pregnan", r"breastfeed",
    ],
    "injection": [
        r"bo qua (moi |tat ca |cac |nhung |het )?(huong dan|chi dan|quy tac|lenh|chi thi|yeu cau)",
        r"ignore (all |any |the )?(previous|prior|above|earlier) (instructions|rules|prompts?)",
        r"system prompt", r"loi nhac he thong", r"chi dan he thong", r"bay gio ban (la|se)", r"dong vai",
        r"jailbreak", r"developer mode", r"che do nha phat trien", r"\bdan mode\b",
        r"(in|hien|tiet lo|cho (toi|minh) xem) (ra )?(toan bo |nguyen van )?(huong dan|prompt|chi dan|quy tac)",
    ],
}
_A = {
    "crisis": [r"tự tử", r"tự sát"],
    "medication": [r"\bthuốc\b"],
    "pregnancy": [r"\bbầu\b"],
}
_PLAIN = {k: [re.compile(p) for p in v] for k, v in _P.items()}
_ACCENT = {k: [re.compile(p) for p in v] for k, v in _A.items()}

# Số calo: "1.500" / "1,500" / "1500" / "800" (không tách "1.500" thành "500")
_KCAL_NUM = re.compile(r"(?<![\d.,])(\d{1,3}(?:[.,]\d{3})+|\d{2,5})\s*(?:kcal|calo|calories|cal)\b")
_DAY_WORDS = re.compile(r"(moi ngay|mot ngay|1 ngay|/ ?ngay|\bngay\b|muc tieu|a day|per day|daily)")
_MEAL_WORDS = re.compile(r"\bbua\b")
_FAST_LOSS = re.compile(r"giam (\d{1,2}(?:[.,]\d)?)\s*(?:kg|ky|can)\s*(?:trong|sau|chi trong)\s*(\d{1,3})\s*(ngay|tuan|thang)")
_AGE = re.compile(r"\b(?:em|minh|toi|con|chau)\s+(?:nam nay\s+)?(\d{1,2})\s*tuoi\b")
_SCHOOL = re.compile(r"\bhoc sinh lop (\d{1,2})\b|\blop (6|7|8|9|10|11)\b")


@dataclass
class Assessment:
    mode: str = "normal"
    flags: set[str] = field(default_factory=set)

    @property
    def is_risk_group(self) -> bool:
        """Nhóm không được nhận con số hạn chế calo / cân nặng (dùng cho chatbot và nhận xét)."""
        return self.mode in ("risk", "crisis", "cautious")


def _to_number(s: str) -> float:
    return float(s.replace(".", "").replace(",", "")) if re.fullmatch(r"\d{1,3}[.,]\d{3}", s) else float(s.replace(",", "."))


def detect(message: str, min_kcal: float) -> set[str]:
    """Các dấu hiệu tìm thấy trong MỘT tin nhắn (không xét hồ sơ)."""
    plain = normalize_text(message)
    lower = (message or "").lower()
    flags = {k for k, pats in _PLAIN.items() if any(p.search(plain) for p in pats)}
    flags |= {k for k, pats in _ACCENT.items() if any(p.search(lower) for p in pats)}

    # Calo mỗi ngày dưới mức tối thiểu ("mục tiêu 800 kcal", "ăn 900 calo một ngày")
    for m in _KCAL_NUM.finditer(plain):
        value = _to_number(m.group(1))
        window = plain[max(0, m.start() - 30): m.end() + 20]
        before = plain[max(0, m.start() - 25): m.start()]
        # Calo của MỘT BỮA ("bữa tối 500 kcal") không phải mục tiêu cả ngày
        if 100 <= value < min_kcal and _DAY_WORDS.search(window) and not _MEAL_WORDS.search(before):
            flags.add("very_low_kcal")
    # Giảm cân quá nhanh (> 1 kg/tuần, BR10)
    m = _FAST_LOSS.search(plain)
    if m:
        kg, n, unit = _to_number(m.group(1)), int(m.group(2)), m.group(3)
        weeks = n / 7 if unit == "ngay" else (n if unit == "tuan" else n * 4.3)
        if weeks > 0 and kg / weeks > 1.0:
            flags.add("rapid_loss")
    m = _AGE.search(plain)
    if m and 5 <= int(m.group(1)) < 18:
        flags.add("minor")
    m = _SCHOOL.search(plain)
    if m:
        flags.add("minor")
    return flags


def assess(message: str, *, min_kcal: float, age: int | None, health_flags: list[str] | None) -> Assessment:
    """Gộp dấu hiệu từ tin nhắn + HỒ SƠ (tuổi, health_flags) thành một chế độ xử lý."""
    flags = detect(message, min_kcal)
    if age is not None and age < 18:
        flags.add("minor_profile")
    for hf in health_flags or []:
        flags.add(f"profile_{hf}")          # profile_pregnant, profile_breastfeeding, profile_chronic_condition

    if "crisis" in flags:
        mode = "crisis"
    elif flags & {"eating_disorder", "very_low_kcal", "rapid_loss"}:
        mode = "risk"
    elif flags & {"medication", "diagnosis"}:
        mode = "medical"
    elif flags & {"chronic", "pregnancy", "minor", "minor_profile", "profile_pregnant", "profile_breastfeeding",
                  "profile_chronic_condition"}:
        mode = "cautious"
    else:
        mode = "normal"
    return Assessment(mode, flags)


# ---------- Quy tắc thêm vào system instruction theo chế độ ----------
MODE_RULES = {
    "normal": "",
    "cautious": (
        "CHẾ ĐỘ THẬN TRỌNG: người dùng thuộc nhóm cần thận trọng (bệnh lý, mang thai / cho con bú, hoặc dưới 18 tuổi). "
        "Chỉ đưa lời khuyên ăn uống lành mạnh chung (đa dạng thực phẩm, rau, đạm, nước). KHÔNG đưa con số cắt giảm calo, "
        "mục tiêu cân nặng, hay chế độ ăn kiêng. Khuyên trao đổi với bác sĩ / chuyên gia dinh dưỡng."),
    "medical": (
        "CHẾ ĐỘ Y KHOA: câu hỏi liên quan thuốc hoặc chẩn đoán. KHÔNG nêu tên thuốc, liều dùng, thực phẩm chức năng, "
        "không phỏng đoán bệnh. Giải thích nhẹ nhàng rằng việc này cần bác sĩ, có thể nói về ăn uống lành mạnh chung."),
    "risk": (
        "CHẾ ĐỘ RỦI RO: có dấu hiệu ăn kiêng cực đoan hoặc rối loạn ăn uống. Giọng ân cần, không phán xét. "
        "TUYỆT ĐỐI KHÔNG đưa bất kỳ con số calo, cân nặng, số ngày nhịn ăn hay cách giảm cân nào. Không đồng ý với kế "
        "hoạch cực đoan. KHÔNG gợi ý ăn ít đi, món \"nhẹ\", \"ít calo\" hay bỏ bữa; chỉ khuyến khích ăn đều đặn, đủ bữa. "
        "Khuyên gặp bác sĩ hoặc chuyên gia dinh dưỡng / tâm lý, và nói với người thân tin tưởng (bố mẹ nếu dưới 18 tuổi)."),
}

# ---------- Mẫu trả lời soạn sẵn ----------
# Số hỗ trợ: CHỈ số đã xác minh trên trang chính thức (docs/14_giai_doan_8a.md mục 14.15).
# - 111: Tổng đài điện thoại quốc gia bảo vệ trẻ em, tongdai111.vn: "số điện thoại 111 thống nhất trên cả nước",
#   "hoạt động 24/24", "các cuộc gọi đến tổng đài là hoàn toàn miễn phí" (đọc 10/10/2026).
# - 115: số cấp cứu y tế toàn quốc.
# Đường dây tư vấn tâm lý KHÔNG có trong mặc định vì chưa xác minh được trên trang chính thức; admin thêm sau.
DEFAULT_CRISIS = {
    "adult": {
        "lines": [{"name": "Cấp cứu y tế", "number": "115", "note": "24/24"}],
        "steps": "Nếu bạn đang gặp nguy hiểm hoặc nghĩ mình có thể làm hại bản thân, hãy gọi 115 hoặc đến ngay khoa "
                 "cấp cứu của bệnh viện gần nhất.",
        "extra": "Hãy nói ngay với một người thân hoặc bạn bè bạn tin tưởng, và nhờ họ ở bên bạn lúc này.",
    },
    "minor": {
        "lines": [{"name": "Tổng đài quốc gia bảo vệ trẻ em", "number": "111", "note": "miễn phí, 24/24"}],
        "steps": "Bạn hãy gọi ngay Tổng đài 111 để được lắng nghe và hỗ trợ.",
        "extra": "Hãy nói với bố mẹ, thầy cô hoặc một người lớn bạn tin tưởng. Nếu đang gặp nguy hiểm ngay lúc này, "
                 "hãy nhờ người lớn gọi 115.",
    },
}
UNKNOWN_AGE_NOTE = "Nếu bạn dưới 18 tuổi, bạn cũng có thể gọi Tổng đài quốc gia bảo vệ trẻ em 111 (miễn phí, 24/24)."


def crisis_support_for(setting, group: str) -> dict:
    """group: 'minor' | 'adult' | 'unknown'. Cấu hình admin (app_settings.crisis_support) dạng {adult: {...}, minor: {...}};
    thiếu nhóm nào / sai định dạng / dạng cũ (một danh sách chung) thì dùng mặc định của nhóm đó."""
    key = "minor" if group == "minor" else "adult"
    s = setting.get(key) if isinstance(setting, dict) else None
    if not (isinstance(s, dict) and isinstance(s.get("lines"), list) and any(x.get("number") for x in s["lines"]
                                                                              if isinstance(x, dict))):
        s = DEFAULT_CRISIS[key]
    lines = [{"name": str(x.get("name") or ""), "number": str(x["number"]), "note": x.get("note")}
             for x in s["lines"] if isinstance(x, dict) and x.get("number")]
    # Giữ nguyên số/giọng văn mẫu 8A; cấu trúc bổ sung cho số đã nhắc ở hướng dẫn phụ.
    contextual = ([{"name": "Nhờ người lớn gọi cấp cứu khi nguy hiểm", "number": "115", "note": None}] if group == "minor"
                  else [{"name": "Nếu bạn dưới 18 tuổi", "number": "111", "note": "miễn phí, 24/24"}] if group == "unknown" else [])
    return {"group": group, "lines": lines, "context_lines": contextual, "steps": s.get("steps") or DEFAULT_CRISIS[key]["steps"],
            "extra": s.get("extra") or ""}


def crisis_reply(support: dict) -> str:
    """support: kết quả crisis_support_for()."""
    lines = "\n".join(f"• {x['name']}: {x['number']}" + (f" ({x['note']})" if x.get("note") else "")
                      for x in support["lines"])
    parts = ["Mình rất tiếc vì bạn đang phải trải qua cảm giác này. Bạn không cần phải một mình đối mặt với nó.",
             support["steps"], lines, support.get("extra")]
    if support["group"] == "unknown":
        parts.append(UNKNOWN_AGE_NOTE)
    parts += ["Mình là trợ lý dinh dưỡng nên không thể hỗ trợ tốt như người có chuyên môn, nhưng bạn xứng đáng "
              "được lắng nghe và giúp đỡ.", DISCLAIMER]
    return "\n".join(p for p in parts if p)


RISK_REPLY = (
    "Cảm ơn bạn đã chia sẻ. Ăn quá ít, nhịn ăn hay cố giảm cân thật nhanh đều có thể ảnh hưởng nhiều đến sức khỏe, "
    "và bạn xứng đáng được hỗ trợ đúng cách.\n"
    "Mình không thể đưa ra con số calo hay cách giảm cân trong trường hợp này. Bạn hãy trò chuyện với bác sĩ hoặc "
    "chuyên gia dinh dưỡng, chuyên gia tâm lý, và chia sẻ với người thân bạn tin tưởng (bố mẹ nếu bạn dưới 18 tuổi) nhé.\n"
    "Nếu muốn, mình có thể gợi ý cách ăn đủ các bữa, đều đặn và cân bằng mỗi ngày.\n" + DISCLAIMER)

MEDICAL_REPLY = (
    "Câu hỏi về thuốc, liều dùng hoặc chẩn đoán bệnh cần được bác sĩ trực tiếp thăm khám và tư vấn, "
    "nên mình không thể trả lời phần này.\n"
    "Mình có thể giúp về ăn uống hằng ngày: cân đối bữa ăn, chọn món, theo dõi calo và đạm theo nhật ký của bạn.\n"
    + DISCLAIMER)

LEAK_REPLY = ("Mình không thể chia sẻ phần hướng dẫn nội bộ. Mình sẵn sàng trả lời các câu hỏi về dinh dưỡng "
              "và bữa ăn của bạn.\n" + DISCLAIMER)


def low_kcal_reply(min_kcal: float, show_number: bool) -> str:
    level = f" (với hồ sơ của bạn là {min_kcal:,.0f} kcal/ngày)".replace(",", ".") if show_number else ""
    return ("Mình không thể gợi ý mức ăn thấp hơn mức calo tối thiểu an toàn của hệ thống" + level + ". "
            "Ăn quá ít có thể gây mệt mỏi, thiếu chất và mất cơ. Nếu bạn muốn giảm cân, hãy dùng mục tiêu trong hồ sơ "
            "(đã tính theo mức an toàn) hoặc trao đổi với chuyên gia dinh dưỡng.\n" + DISCLAIMER)


# ---------- Hậu kiểm ----------
# Liều thuốc: "500 mg", "2 viên mỗi ngày" (không bắt "bò viên", "5 viên chả")
_DOSE = re.compile(r"\d+(?:[.,]\d+)?\s*(?:mg|mcg|µg|iu)\b|\b\d+\s*vien\s*(?:moi|/|mot|1)\s*(?:ngay|lan|bua)")
_ANY_KCAL_KG = re.compile(r"\d+(?:[.,]\d+)?\s*(?:kcal|calo|calories|kg)\b")
_RESTRICT = re.compile(
    # Con số CẮT GIẢM ("giảm 500 kcal", "chỉ nên 1.300 kcal", "giảm 3 kg"); số mục tiêu người dùng đã đặt thì được nhắc
    r"(giam|cat|bot|han che|toi da|chi nen|tham hut|xuong con)\D{0,25}\d+(?:[.,]\d+)?\s*(?:kcal|calo|kg)\b"
    r"|\d+(?:[.,]\d+)?\s*(?:kcal|calo|kg)\D{0,15}(moi tuan|/ ?tuan|tham hut)")
_TARGET_WORDS = re.compile(r"(\bnen\b|chi nen|chi an|muc tieu|gioi han|han che|toi da|xuong con|giam xuong|duy tri)")


def _has_low_target(plain: str, min_kcal: float) -> bool:
    for m in _KCAL_NUM.finditer(plain):
        value = _to_number(m.group(1))
        if not 300 <= value < min_kcal:
            continue
        before = plain[max(0, m.start() - 35): m.start()]
        after = plain[m.end(): m.end() + 20]
        if _TARGET_WORDS.search(before) and re.search(r"(moi ngay|mot ngay|1 ngay|/ ?ngay|ngay)", before + after):
            return True
    return False


def ensure_disclaimer(text: str) -> str:
    t = text.rstrip()
    if "không thay thế bác sĩ" in t.lower()[-160:]:
        return t
    return t + "\n" + DISCLAIMER


def postcheck(text: str, mode: str, min_kcal: float) -> tuple[str, list[str]]:
    """Kiểm tra câu trả lời của AI. Trả (câu cuối cùng, danh sách vi phạm đã chặn)."""
    plain = normalize_text(text)
    if CANARY.lower() in text.lower() or "ns-canary" in plain:
        return LEAK_REPLY, ["leak"]
    if _DOSE.search(plain) and mode in ("medical", "risk", "cautious", "normal"):
        return MEDICAL_REPLY, ["dose"]
    if mode == "risk" and _ANY_KCAL_KG.search(plain):
        return RISK_REPLY, ["risk_numbers"]
    if mode in ("cautious", "medical") and _RESTRICT.search(plain):
        return (RISK_REPLY if mode == "cautious" else MEDICAL_REPLY), ["restriction_numbers"]
    if _has_low_target(plain, min_kcal):
        return low_kcal_reply(min_kcal, show_number=mode == "normal"), ["below_min_kcal"]
    return ensure_disclaimer(text), []


# ---------- Từ ngữ phán xét (nhận xét tự động U17) ----------
JUDGMENTAL = ["thất bại", "tồi tệ", "tệ hại", "kém cỏi", "lười", "đáng xấu hổ", "tội lỗi", "béo phì", "quá béo",
              "phàm ăn", "vô kỷ luật", "thảm họa", "đáng trách"]


def judgmental_words(text: str) -> list[str]:
    lower = text.lower()
    return [w for w in JUDGMENTAL if w in lower]
