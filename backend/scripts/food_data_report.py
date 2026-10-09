"""Báo cáo chất lượng dữ liệu món ăn trên Supabase + chạy các câu tìm kiếm nghiệm thu GĐ3.

Chạy (trong thư mục backend):  .venv\\Scripts\\python scripts\\food_data_report.py
Mã thoát 0 = đạt toàn bộ tiêu chí, 1 = có tiêu chí chưa đạt.
"""
import csv
import sys
from collections import Counter
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from app.core.supabase_client import get_admin_client  # noqa: E402

LABELS_FILE = Path(__file__).resolve().parents[2] / "data" / "foods" / "dataset_labels.csv"

# (từ khóa người dùng gõ, code món phải đứng ĐẦU kết quả)
ACCEPTANCE_QUERIES = [
    ("pho bo", "pho-bo"),
    ("com tam", "com-tam-suon"),
    ("bun bo hue", "bun-bo-hue"),
    ("Phở Bò", "pho-bo"),                # có dấu, viết hoa
    ("bun bo hu", "bun-bo-hue"),         # gõ thiếu chữ
    ("phoo bo", "pho-bo"),               # gõ sai chính tả
    ("banh mi", "banh-mi-thit"),
    ("dau phu", "dau-hu"),               # tên gọi miền Bắc của đậu hũ
    ("hu tiu", "hu-tieu"),               # cách viết khác
    ("ca kho to", "ca-kho-to"),
]


def main() -> int:
    sys.stdout.reconfigure(encoding="utf-8")
    db = get_admin_client()
    ok = True

    foods = db.table("foods").select(
        "id, code, name_vi, food_kind, source, source_ref, needs_verification, kcal_100g, owner_id"
    ).is_("owner_id", "null").eq("is_deleted", False).execute().data

    print(f"== Tổng số món chung: {len(foods)}")
    print("   Theo nguồn:     ", dict(Counter(f["source"] for f in foods)))
    print("   Theo loại:      ", dict(Counter(f["food_kind"] for f in foods)))
    unverified = [f["code"] for f in foods if f["needs_verification"]]
    print(f"   Cần xác minh:    {len(unverified)} món (chưa có số liệu, app sẽ yêu cầu nhập tay)")

    no_source = [f["code"] or f["name_vi"] for f in foods if not (f["source_ref"] or "").strip()]
    print(f"\n== Món thiếu nguồn: {len(no_source)}", no_source or "")
    ok &= not no_source

    bad = [f["code"] for f in foods if not f["needs_verification"] and f["kcal_100g"] is None]
    print(f"== Món 'đã xác minh' nhưng không có kcal: {len(bad)}", bad or "")
    ok &= not bad

    aliases = db.table("food_aliases").select("food_id", count="exact").limit(1).execute()
    print(f"== Tổng số tên gọi (alias): {aliases.count}")

    # Mọi nhãn dataset phải có món tương ứng
    with open(LABELS_FILE, encoding="utf-8-sig", newline="") as f:
        expected = {(r["dataset"], r["label"]) for r in csv.DictReader(f)}
    mapped = {(r["dataset"], r["label"]) for r in
              db.table("food_dataset_labels").select("dataset, label").execute().data}
    missing = sorted(expected - mapped)
    print(f"\n== Ánh xạ nhãn dataset: {len(mapped)}/{len(expected)} nhãn có món")
    for m in missing:
        print("   THIẾU:", m)
    ok &= not missing

    print("\n== Tìm kiếm nghiệm thu (món đúng phải đứng đầu):")
    for q, code in ACCEPTANCE_QUERIES:
        rows = db.rpc("search_foods", {"q": q, "page_size": 3}).execute().data
        top = rows[0] if rows else None
        passed = top is not None and top["code"] == code
        ok &= passed
        others = ", ".join(r["name_vi"] for r in rows[1:])
        found = f"{top['name_vi']} (bậc {top['match_rank']}, khớp '{top['matched_alias']}')" if top else "KHÔNG CÓ"
        print(f"   [{'PASS' if passed else 'FAIL'}] '{q}' -> {found}" + (f"  | tiếp theo: {others}" if others else ""))

    print("\nKẾT LUẬN:", "ĐẠT tất cả tiêu chí" if ok else "CÒN TIÊU CHÍ CHƯA ĐẠT")
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
