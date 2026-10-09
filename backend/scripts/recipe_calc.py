"""Tính dinh dưỡng món chế biến từ công thức (data/foods/recipes.csv).

Nguyên tắc:
- Mỗi công thức là 1 khẩu phần; nguyên liệu ghi theo TRẠNG THÁI ĐÃ NẤU (bánh phở đã trụng,
  thịt đã chín, nước dùng...), nên tổng gam ≈ khối lượng phần ăn, không cần hệ số hao hụt.
- Nguyên liệu phải là món ĐÃ có số liệu (needs_verification = false) và không phải món tính
  từ công thức khác (tránh vòng lặp).
- Dinh dưỡng món / 100 g = tổng (giá trị nguyên liệu / 100 × gam) / tổng gam × 100.
- Chất xơ / natri: nguyên liệu nào USDA không ghi thì tính là 0 (thường là thịt, cá: xơ = 0).

Chạy (trong thư mục backend):
    .venv\\Scripts\\python scripts\\recipe_calc.py ..\\data\\foods\\foods_vn.csv ..\\data\\foods\\recipes.csv
    (thêm --dry-run để chỉ xem)
"""
import argparse
import csv
import sys
from collections import defaultdict
from pathlib import Path

NUTRIENTS = ["kcal_100g", "protein_100g", "carb_100g", "fat_100g", "fiber_100g", "sodium_mg_100g"]
SOURCE_REF = ("Tính từ công thức ƯỚC LƯỢNG (chưa cân thực tế) trong data/foods/recipes.csv; "
              "số liệu nguyên liệu: USDA FDC SR Legacy")


def num(v: str) -> float:
    return float(v) if (v or "").strip() else 0.0


def main() -> int:
    sys.stdout.reconfigure(encoding="utf-8")
    p = argparse.ArgumentParser()
    p.add_argument("foods_csv", type=Path)
    p.add_argument("recipes_csv", type=Path)
    p.add_argument("--dry-run", action="store_true")
    args = p.parse_args()

    with open(args.foods_csv, encoding="utf-8-sig", newline="") as f:
        reader = csv.DictReader(f)
        columns = reader.fieldnames
        foods = list(reader)
    by_code = {r["code"]: r for r in foods}

    recipes: dict[str, list[tuple[str, float]]] = defaultdict(list)
    with open(args.recipes_csv, encoding="utf-8-sig", newline="") as f:
        for r in csv.DictReader(f):
            recipes[r["dish_code"].strip()].append((r["ingredient_code"].strip(), float(r["grams"])))

    errors = []
    for dish, items in recipes.items():
        if dish not in by_code:
            errors.append(f"{dish}: món không có trong foods_vn.csv")
            continue
        for ing, grams in items:
            row = by_code.get(ing)
            if row is None:
                errors.append(f"{dish}: nguyên liệu '{ing}' không có trong foods_vn.csv")
            elif ing in recipes:
                errors.append(f"{dish}: nguyên liệu '{ing}' cũng là món tính từ công thức")
            elif row["source"] == "recipe" or row["needs_verification"] != "false":
                errors.append(f"{dish}: nguyên liệu '{ing}' chưa có số liệu đã xác minh")
            if grams <= 0:
                errors.append(f"{dish}: '{ing}' có số gam không hợp lệ ({grams})")
    if errors:
        for e in errors:
            print("LỖI:", e)
        return 1

    for dish, items in recipes.items():
        total_g = sum(g for _, g in items)
        totals = {n: sum(num(by_code[ing][n]) * g / 100 for ing, g in items) for n in NUTRIENTS}
        row = by_code[dish]
        for n in NUTRIENTS:
            row[n] = f"{totals[n] / total_g * 100:.1f}"
        row["default_serving_g"] = f"{total_g:g}"
        row["serving_note"] = (f"{row['serving_label']} ≈ {total_g:g} g theo công thức ước lượng "
                               f"(khoảng {totals['kcal_100g']:.0f} kcal / khẩu phần)")
        row["source"] = "recipe"
        row["source_ref"] = SOURCE_REF
        row["needs_verification"] = "false"
        print(f"  {dish:<22} {total_g:>5g} g/khẩu phần  {row['kcal_100g']:>6} kcal/100g  "
              f"→ {totals['kcal_100g']:>4.0f} kcal/khẩu phần  ({len(items)} nguyên liệu)")

    print(f"\nĐã tính {len(recipes)} món.")
    if not args.dry_run:
        with open(args.foods_csv, "w", encoding="utf-8-sig", newline="") as f:
            w = csv.DictWriter(f, fieldnames=columns)
            w.writeheader()
            w.writerows(foods)
        print(f"Đã ghi {args.foods_csv}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
