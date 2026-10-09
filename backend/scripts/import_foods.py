"""Nhập danh sách món ăn từ CSV vào Supabase (bảng foods, food_aliases, food_dataset_labels).

Chạy nhiều lần an toàn (idempotent):
- foods: UPSERT theo cột code -> dòng đã có thì cập nhật, chưa có thì thêm, không tạo trùng.
- food_aliases: chèn bỏ qua trùng (food_id, alias_unaccent).
- food_dataset_labels: UPSERT theo (dataset, label).
Dòng lỗi bị bỏ qua và ghi vào báo cáo; dòng hợp lệ vẫn được nhập (dùng --strict để dừng hẳn).

Chạy (trong thư mục backend, đã có .env):
    .venv\\Scripts\\python scripts\\import_foods.py ..\\data\\foods\\foods_vn.csv --dry-run
    .venv\\Scripts\\python scripts\\import_foods.py ..\\data\\foods\\foods_vn.csv --labels ..\\data\\foods\\dataset_labels.csv
"""
import argparse
import csv
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from app.core.supabase_client import get_admin_client  # noqa: E402
from app.services.food_import import Issue, missing_columns, validate_rows  # noqa: E402

BATCH = 100


def read_csv(path: Path) -> tuple[list[str], list[dict]]:
    # utf-8-sig: đọc được file lưu từ Excel (có BOM ở đầu)
    with open(path, encoding="utf-8-sig", newline="") as f:
        reader = csv.DictReader(f)
        return reader.fieldnames or [], list(reader)


def write_report(path: Path, issues: list[Issue]) -> None:
    with open(path, "w", encoding="utf-8-sig", newline="") as f:
        w = csv.writer(f)
        w.writerow(["dong", "code", "muc_do", "noi_dung"])
        for i in issues:
            w.writerow([i.line, i.code, i.level, i.message])


def import_foods(client, valid_rows: list[dict]) -> dict[str, int]:
    """Upsert foods theo code, trả về {code: id}."""
    ids: dict[str, int] = {}
    foods = [r["food"] for r in valid_rows]
    for i in range(0, len(foods), BATCH):
        res = client.table("foods").upsert(foods[i:i + BATCH], on_conflict="code").execute()
        ids.update({row["code"]: row["id"] for row in res.data})
    return ids


def import_aliases(client, valid_rows: list[dict], ids: dict[str, int]) -> int:
    # Tên Việt / tên Anh đã được trigger tự thêm làm alias; ở đây thêm tên gọi khác trong CSV
    payload = [{"food_id": ids[r["food"]["code"]], "alias": a}
               for r in valid_rows for a in r["aliases"] if r["food"]["code"] in ids]
    for i in range(0, len(payload), BATCH):
        client.table("food_aliases").upsert(
            payload[i:i + BATCH], on_conflict="food_id,alias_unaccent", ignore_duplicates=True
        ).execute()
    return len(payload)


def import_labels(client, labels_path: Path) -> list[str]:
    """Upsert ánh xạ nhãn dataset -> food_id. Trả về danh sách nhãn chưa có món."""
    _, rows = read_csv(labels_path)
    all_codes = {r["code"]: r["id"] for r in
                 client.table("foods").select("id, code").not_.is_("code", "null").execute().data}
    payload, missing = [], []
    for r in rows:
        food_id = all_codes.get(r["food_code"].strip())
        if food_id is None:
            missing.append(f"{r['dataset']} / {r['label']} -> '{r['food_code']}' chưa có trong foods")
            continue
        payload.append({"dataset": r["dataset"].strip(), "label": r["label"].strip(),
                        "food_id": food_id, "note": r.get("note") or None})
    if payload:
        client.table("food_dataset_labels").upsert(payload, on_conflict="dataset,label").execute()
    return missing


def main() -> int:
    sys.stdout.reconfigure(encoding="utf-8")
    p = argparse.ArgumentParser(description="Nhập món ăn từ CSV vào Supabase")
    p.add_argument("csv_path", type=Path)
    p.add_argument("--labels", type=Path, help="File ánh xạ nhãn dataset (dataset_labels.csv)")
    p.add_argument("--dry-run", action="store_true", help="Chỉ kiểm tra, không ghi CSDL")
    p.add_argument("--strict", action="store_true", help="Có dòng lỗi thì không nhập gì cả")
    p.add_argument("--report", type=Path, default=Path("import_report.csv"))
    args = p.parse_args()

    header, rows = read_csv(args.csv_path)
    missing = missing_columns(header)
    if missing:
        print(f"File thiếu cột: {missing}. Dùng data/foods/foods_template.csv làm mẫu.")
        return 2

    result = validate_rows(rows)
    write_report(args.report, result.issues)
    print(f"Đọc {len(rows)} dòng: {len(result.valid_rows)} hợp lệ, {len(result.errors)} lỗi, "
          f"{len(result.issues) - len(result.errors)} cảnh báo. Báo cáo: {args.report}")
    for i in result.issues:
        print(f"  dòng {i.line:<4} {i.code:<24} {i.level:<5} {i.message}")

    if args.dry_run:
        print("--dry-run: không ghi CSDL.")
        return 1 if result.errors else 0
    if args.strict and result.errors:
        print("--strict: có dòng lỗi nên không nhập.")
        return 1

    client = get_admin_client()   # khóa secret từ biến môi trường, chỉ chạy ở máy dev / backend
    ids = import_foods(client, result.valid_rows)
    n_alias = import_aliases(client, result.valid_rows, ids)
    print(f"Đã upsert {len(ids)} món, xử lý {n_alias} tên gọi khác.")

    if args.labels:
        missing_labels = import_labels(client, args.labels)
        print("Ánh xạ nhãn dataset:", "đủ" if not missing_labels else f"thiếu {len(missing_labels)}")
        for m in missing_labels:
            print("  THIẾU:", m)
        if missing_labels:
            return 1
    return 1 if result.errors else 0


if __name__ == "__main__":
    sys.exit(main())
