"""Điền số liệu dinh dưỡng cho các dòng nguồn USDA trong file CSV món ăn.

Đọc trực tiếp bộ dữ liệu chính thức USDA FoodData Central - SR Legacy (bản CSV, công khai):
    https://fdc.nal.usda.gov/download-datasets  ->  "SR Legacy" (April 2018), giải nén ra thư mục.
Chỉ xử lý dòng có source = USDA và source_ref dạng "USDA FDC <fdc_id>". Số liệu tính trên 100 g
phần ăn được. Không có số liệu nào được gõ tay: mọi con số đều lấy từ file của USDA.

Chạy (trong thư mục backend):
    .venv\\Scripts\\python scripts\\usda_fill.py ..\\data\\foods\\foods_vn.csv --sr-dir <thu_muc_SR_Legacy>
    (thêm --dry-run để chỉ xem, không ghi file)
"""
import argparse
import csv
import re
import sys
from pathlib import Path

# Mã chất dinh dưỡng trong FoodData Central -> cột trong foods
NUTRIENTS = {
    "1008": "kcal_100g",        # Energy (KCAL)
    "1003": "protein_100g",     # Protein (G)
    "1005": "carb_100g",        # Carbohydrate, by difference (G)
    "1004": "fat_100g",         # Total lipid (fat) (G)
    "1079": "fiber_100g",       # Fiber, total dietary (G)
    "1093": "sodium_mg_100g",   # Sodium, Na (MG)
}
REF_PATTERN = re.compile(r"^USDA FDC (\d+)")


def load_sr(sr_dir: Path, wanted: set[str]) -> tuple[dict, dict]:
    """Đọc mô tả món và giá trị dinh dưỡng của các fdc_id cần dùng."""
    descriptions = {}
    with open(sr_dir / "food.csv", encoding="utf-8") as f:
        for r in csv.DictReader(f):
            if r["fdc_id"] in wanted:
                descriptions[r["fdc_id"]] = r["description"]
    values: dict[str, dict[str, float]] = {i: {} for i in wanted}
    with open(sr_dir / "food_nutrient.csv", encoding="utf-8") as f:
        for r in csv.DictReader(f):
            if r["fdc_id"] in wanted and r["nutrient_id"] in NUTRIENTS:
                values[r["fdc_id"]][NUTRIENTS[r["nutrient_id"]]] = float(r["amount"])
    return descriptions, values


def main() -> int:
    sys.stdout.reconfigure(encoding="utf-8")
    p = argparse.ArgumentParser()
    p.add_argument("csv_path", type=Path)
    p.add_argument("--sr-dir", type=Path, required=True, help="Thư mục SR Legacy đã giải nén")
    p.add_argument("--dry-run", action="store_true")
    args = p.parse_args()

    with open(args.csv_path, encoding="utf-8-sig", newline="") as f:
        reader = csv.DictReader(f)
        columns = reader.fieldnames
        rows = list(reader)

    targets = {}
    for r in rows:
        m = REF_PATTERN.match(r.get("source_ref", ""))
        if r.get("source") == "USDA" and m:
            targets[r["code"]] = m.group(1)
    descriptions, values = load_sr(args.sr_dir, set(targets.values()))

    filled, problems = 0, []
    for r in rows:
        fdc = targets.get(r["code"])
        if not fdc:
            continue
        if fdc not in descriptions:
            problems.append(f"{r['code']}: không tìm thấy FDC {fdc} trong SR Legacy")
            continue
        v = values[fdc]
        missing = [c for c in ("kcal_100g", "protein_100g", "carb_100g", "fat_100g") if c not in v]
        if missing:
            problems.append(f"{r['code']}: FDC {fdc} thiếu {missing}")
            continue
        for col in NUTRIENTS.values():
            r[col] = f"{v[col]:g}" if col in v else ""
        r["source_ref"] = f"USDA FDC {fdc} (SR Legacy 2018): {descriptions[fdc]}"
        r["needs_verification"] = "false"
        filled += 1
        print(f"  {r['code']:<24} {v['kcal_100g']:>6g} kcal  P {v['protein_100g']:<5g} "
              f"C {v['carb_100g']:<5g} F {v['fat_100g']:<5g}  <- {descriptions[fdc]}")

    print(f"\nĐã điền {filled}/{len(targets)} dòng USDA.")
    for msg in problems:
        print("  LỖI:", msg)
    if not args.dry_run and filled:
        with open(args.csv_path, "w", encoding="utf-8-sig", newline="") as f:
            w = csv.DictWriter(f, fieldnames=columns)
            w.writeheader()
            w.writerows(rows)
        print(f"Đã ghi {args.csv_path}")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
