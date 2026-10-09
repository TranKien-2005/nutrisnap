"""Điền foods.ingredient_tags (thành phần dễ dị ứng / không hợp chế độ ăn) cho MÓN CHUNG theo quy tắc trong
app/services/food_tags.py (tên món + món Việt quen thuộc). Chạy SAU supabase/09_gd8.sql.

    .venv\\Scripts\\python scripts\\tag_foods.py            # xem trước, không ghi gì
    .venv\\Scripts\\python scripts\\tag_foods.py --apply    # ghi vào CSDL (chỉ món chưa có thẻ)
    .venv\\Scripts\\python scripts\\tag_foods.py --apply --overwrite   # ghi đè cả thẻ đã có (cẩn thận: mất chỉnh sửa của admin)

Không đụng món riêng của người dùng (owner_id khác null): món riêng được suy thẻ lúc chạy theo tên.
"""
import argparse
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

from app.core.supabase_client import get_admin_client  # noqa: E402
from app.services.food_tags import TAG_LABELS, infer_tags  # noqa: E402


def main() -> int:
    sys.stdout.reconfigure(encoding="utf-8")
    p = argparse.ArgumentParser()
    p.add_argument("--apply", action="store_true")
    p.add_argument("--overwrite", action="store_true")
    args = p.parse_args()
    db = get_admin_client()
    rows = (db.table("foods").select("id, name_vi, category, ingredient_tags, food_aliases(alias)")
            .is_("owner_id", "null").eq("is_deleted", False).order("category").limit(5000).execute().data)
    changes = []
    for r in rows:
        aliases = [a["alias"] for a in r.get("food_aliases") or []]
        tags = sorted(infer_tags(r["name_vi"], aliases))
        current = sorted(r.get("ingredient_tags") or [])
        if tags != current and (args.overwrite or not current):
            changes.append((r, tags))
        print(f"{r['id']:>5} {r['name_vi'][:40]:<40} {', '.join(TAG_LABELS[t] for t in tags) or '-'}"
              + ("" if tags == current else ("   (đổi)" if (args.overwrite or not current) else "   (giữ thẻ admin)")))
    print(f"\n{len(rows)} món chung, {len(changes)} món sẽ được ghi thẻ.")
    if not args.apply:
        print("Chưa ghi gì. Thêm --apply để ghi.")
        return 0
    for r, tags in changes:
        db.table("foods").update({"ingredient_tags": tags}).eq("id", r["id"]).execute()
    print(f"Đã ghi {len(changes)} món.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
