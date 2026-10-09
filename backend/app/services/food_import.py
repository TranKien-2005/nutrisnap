"""Kiểm tra và chuẩn bị dữ liệu món ăn từ CSV trước khi nhập vào bảng foods.

Tách riêng khỏi script để: (1) viết unit test được mà không cần CSDL,
(2) dùng lại cho chức năng nhập CSV của web admin (A04) ở GĐ9.
"""
import re
from dataclasses import dataclass, field

from app.core.text import normalize_text

COLUMNS = ["code", "name_vi", "name_en", "category", "food_kind",
           "kcal_100g", "protein_100g", "carb_100g", "fat_100g", "fiber_100g", "sodium_mg_100g",
           "default_serving_g", "serving_label", "serving_note",
           "source", "source_ref", "needs_verification", "aliases", "note"]
REQUIRED_TEXT = ["code", "name_vi", "category", "food_kind", "source", "source_ref", "needs_verification"]
FOOD_KINDS = {"dish", "ingredient", "drink", "snack"}
SOURCES = {"VN_FCT", "USDA", "custom", "recipe"}   # recipe: tính từ công thức (recipes.csv)
CODE_RE = re.compile(r"^[a-z0-9]+(-[a-z0-9]+)*$")

# Giới hạn hợp lý (trên 100 g), giống CHECK trong CSDL
RANGES = {"kcal_100g": (0, 920), "protein_100g": (0, 100), "carb_100g": (0, 100),
          "fat_100g": (0, 100), "fiber_100g": (0, 100), "sodium_mg_100g": (0, 50000),
          "default_serving_g": (0.1, 5000)}
MACROS = ["kcal_100g", "protein_100g", "carb_100g", "fat_100g"]

# Ngưỡng lệch kcal so với 4P + 4C + 9F: 20% hoặc 20 kcal (lấy số lớn hơn, vì món ít kcal
# như rau thì lệch vài kcal đã thành phần trăm lớn). Ghi "[kcal-ok]" trong cột note để
# xác nhận đã đối chiếu nguồn (ví dụ đồ uống có cồn: 7 kcal/g cồn không nằm trong công thức).
KCAL_TOLERANCE_RATIO = 0.20
KCAL_TOLERANCE_ABS = 20.0
KCAL_OK_MARK = "[kcal-ok]"


@dataclass
class Issue:
    line: int            # số dòng trong file CSV (dòng 1 là tiêu đề)
    code: str
    level: str           # ERROR: bỏ qua dòng | WARN: vẫn nhập
    message: str


@dataclass
class ValidationResult:
    valid_rows: list[dict] = field(default_factory=list)   # dữ liệu đã làm sạch, sẵn sàng upsert
    issues: list[Issue] = field(default_factory=list)

    @property
    def errors(self) -> list[Issue]:
        return [i for i in self.issues if i.level == "ERROR"]


def expected_kcal(p: float, c: float, f: float, fiber: float | None) -> float:
    """Ước tính kcal từ macro (hệ số Atwater). Chất xơ ~2 kcal/g thay vì 4."""
    if fiber is not None and 0 <= fiber <= c:
        return 4 * p + 4 * (c - fiber) + 2 * fiber + 9 * f
    return 4 * p + 4 * c + 9 * f


def missing_columns(header: list[str] | None) -> list[str]:
    return [c for c in COLUMNS if c not in (header or [])]


def _parse_number(raw: str | None) -> float | None:
    raw = (raw or "").strip().replace(",", ".")   # chấp nhận "12,5" kiểu Excel tiếng Việt
    if raw == "":
        return None
    return float(raw)


def validate_rows(rows: list[dict]) -> ValidationResult:
    result = ValidationResult()
    seen_codes: dict[str, int] = {}
    seen_names: dict[str, int] = {}

    for idx, raw in enumerate(rows, start=2):
        row = {k: (v or "").strip() for k, v in raw.items() if k is not None}
        code = row.get("code", "")
        errors: list[str] = []
        warnings: list[str] = []

        for col in REQUIRED_TEXT:
            if not row.get(col):
                errors.append(f"thiếu giá trị cột '{col}'")
        if code and not CODE_RE.match(code):
            errors.append("code chỉ gồm a-z, 0-9 và dấu '-' (ví dụ: bun-bo-hue)")
        if code in seen_codes:
            errors.append(f"trùng code với dòng {seen_codes[code]}")
        name_key = normalize_text(row.get("name_vi"))
        if name_key and name_key in seen_names:
            errors.append(f"trùng tên (không dấu) với dòng {seen_names[name_key]}")
        if row.get("food_kind") and row["food_kind"] not in FOOD_KINDS:
            errors.append(f"food_kind phải là một trong {sorted(FOOD_KINDS)}")
        if row.get("source") and row["source"] not in SOURCES:
            errors.append(f"source phải là một trong {sorted(SOURCES)}")

        verify_raw = row.get("needs_verification", "").lower()
        if verify_raw not in ("true", "false", ""):
            errors.append("needs_verification phải là true hoặc false")
        needs_verification = verify_raw == "true"

        numbers: dict[str, float | None] = {}
        for col, (lo, hi) in RANGES.items():
            try:
                value = _parse_number(row.get(col))
            except ValueError:
                errors.append(f"'{col}' không phải số: {row.get(col)!r}")
                continue
            if value is not None and value < 0:
                errors.append(f"'{col}' bị âm: {value}")
            elif value is not None and not (lo <= value <= hi):
                errors.append(f"'{col}' ngoài khoảng hợp lý {lo}-{hi}: {value}")
            numbers[col] = value

        if not needs_verification:
            missing = [c for c in MACROS if numbers.get(c) is None]
            if missing:
                errors.append(f"needs_verification=false nhưng thiếu số liệu {missing}")
            if row.get("source_ref", "").upper().startswith("CẦN XÁC MINH"):
                errors.append("needs_verification=false nhưng source_ref vẫn ghi 'CẦN XÁC MINH'")

        if all(numbers.get(c) is not None for c in MACROS):
            kcal = numbers["kcal_100g"]
            est = expected_kcal(numbers["protein_100g"], numbers["carb_100g"], numbers["fat_100g"],
                                numbers.get("fiber_100g"))
            diff = abs(kcal - est)
            if diff > max(KCAL_TOLERANCE_RATIO * kcal, KCAL_TOLERANCE_ABS):
                msg = f"kcal {kcal:g} lệch {diff:.0f} kcal so với 4P+4C+9F ≈ {est:.0f}"
                if KCAL_OK_MARK in row.get("note", ""):
                    warnings.append(msg + " (đã xác nhận [kcal-ok])")
                else:
                    errors.append(msg + f" - kiểm tra lại nguồn hoặc ghi '{KCAL_OK_MARK}' vào note")
        elif needs_verification and any(numbers.get(c) is not None for c in MACROS):
            warnings.append("có một phần số liệu nhưng vẫn đánh dấu cần xác minh")

        for msg in errors:
            result.issues.append(Issue(idx, code, "ERROR", msg))
        for msg in warnings:
            result.issues.append(Issue(idx, code, "WARN", msg))

        if code:
            seen_codes.setdefault(code, idx)
        if name_key:
            seen_names.setdefault(name_key, idx)
        if errors:
            continue

        aliases = [a.strip() for a in row.get("aliases", "").split("|") if a.strip()]
        result.valid_rows.append({
            "food": {
                "code": code,
                "name_vi": row["name_vi"],
                "name_en": row.get("name_en") or None,
                "category": row["category"],
                "food_kind": row["food_kind"],
                **{c: numbers.get(c) for c in RANGES},
                "serving_label": row.get("serving_label") or None,
                "source": row["source"],
                "source_ref": row["source_ref"],
                "needs_verification": needs_verification,
                # Món chung do hệ thống nhập: đã duyệt, không có chủ sở hữu
                "owner_id": None,
                "status": "approved",
                "is_deleted": False,
            },
            "aliases": aliases,
        })
    return result
