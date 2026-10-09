"""Tạo / dọn DỮ LIỆU MẪU cho thống kê (GĐ7): 30–60 ngày bữa ăn, nước, cân nặng cho MỘT tài khoản test.

An toàn: chỉ chạy với email kết thúc bằng @nutrisnap.test (tài khoản test do script / test tạo), vì lệnh dọn
XÓA TOÀN BỘ bữa ăn, nước, cân nặng, mục tiêu của tài khoản đó.

Dữ liệu cố ý gồm:
- ngày KHÔNG ghi gì (mỗi ngày thứ 4 trong chu kỳ 7 ngày): kiểm tra không bị tính là 0 kcal
- ngày ghi 0 kcal (chỉ uống nước lọc): logged = true, kcal = 0
- ngày vượt mục tiêu (thêm bữa nặng)
- ĐỔI MỤC TIÊU giữa chừng: 2000 kcal (duy trì) -> 1700 kcal (giảm cân) từ trưa ngày giữa khoảng
- bữa quanh nửa đêm: 23:59 và 00:01 (giờ Việt Nam) ở hai ngày liền nhau
- cân nặng 2 ngày / lần, có 1 ngày ghi 2 lần
Số dinh dưỡng mỗi món tính từ bảng foods (số liệu / 100 g × gam), KHÔNG bịa.

Chạy (thư mục backend):
    .venv\\Scripts\\python scripts\\seed_stats_demo.py --email demo@nutrisnap.test --days 45
    .venv\\Scripts\\python scripts\\seed_stats_demo.py --email demo@nutrisnap.test --clean
    .venv\\Scripts\\python scripts\\seed_stats_demo.py --email demo@nutrisnap.test --create --days 45   # tạo luôn tài khoản
"""
import argparse
import random
import secrets
import sys
from datetime import date, datetime, time, timedelta
from pathlib import Path
from zoneinfo import ZoneInfo

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from app.core.supabase_client import get_admin_client  # noqa: E402
from app.services.food_matching import nutrition_for  # noqa: E402

TZ = ZoneInfo("Asia/Ho_Chi_Minh")
ALLOWED_DOMAIN = "@nutrisnap.test"
FOOD_CODES = ["pho-bo", "com-trang", "banh-mi-thit", "trung-chien", "ca-kho-to", "rau-muong-xao-toi",
              "com-tam-suon", "bun-cha", "chuoi", "ga-ran", "nuoc-loc"]
GOAL_OLD = {"goal_type": "maintain", "daily_kcal": 2000, "protein_g": 100, "carb_g": 250, "fat_g": 67, "water_ml": 2000}
GOAL_NEW = {"goal_type": "lose", "daily_kcal": 1700, "protein_g": 128, "carb_g": 170, "fat_g": 57, "water_ml": 2000,
            "pace_kg_per_week": 0.25, "target_weight_kg": 55}


def at(d: date, hh: int, mm: int) -> str:
    return datetime.combine(d, time(hh, mm), tzinfo=TZ).isoformat()


def find_user(db, email: str):
    if not email.endswith(ALLOWED_DOMAIN):
        raise SystemExit(f"Từ chối: chỉ chạy với tài khoản test {ALLOWED_DOMAIN}")
    for u in db.auth.admin.list_users():
        if u.email == email:
            return u
    return None


def clean(db, user_id: str) -> None:
    """Xóa toàn bộ dữ liệu theo dõi của tài khoản test (món trong bữa tự xóa theo CASCADE)."""
    for table in ("meals", "water_logs", "weight_logs", "goals"):
        db.table(table).delete().eq("user_id", user_id).execute()


def seed(db, user_id: str, days: int = 45, today: date | None = None, rnd_seed: int = 42) -> dict:
    if not 30 <= days <= 60:
        raise ValueError("days phải từ 30 đến 60")
    today = today or datetime.now(TZ).date()
    first = today - timedelta(days=days - 1)
    rnd = random.Random(rnd_seed)
    foods = {f["code"]: f for f in db.table("foods").select(
        "id, code, name_vi, kcal_100g, protein_100g, carb_100g, fat_100g, default_serving_g").in_("code", FOOD_CODES).execute().data}

    clean(db, user_id)
    db.table("profiles").update({"gender": "female", "birth_date": "2000-01-01", "height_cm": 160,
                                 "weight_kg": 58, "activity_level": "light"}).eq("id", user_id).execute()
    change_day = first + timedelta(days=days // 2)
    db.table("goals").insert([
        {**GOAL_OLD, "user_id": user_id, "is_active": False, "created_at": at(first - timedelta(days=1), 8, 0)},
        {**GOAL_NEW, "user_id": user_id, "is_active": True, "created_at": at(change_day, 12, 0)},
    ]).execute()

    def item(code: str, servings: float) -> dict:
        f = foods[code]
        grams = round(float(f["default_serving_g"]) * servings, 1)
        return {"food_id": f["id"], "name_snapshot": f["name_vi"], "grams": grams, "is_manual": False,
                **nutrition_for(f, grams)}

    plan: list[tuple[str, str, list[dict]]] = []      # (eaten_at, meal_type, items)
    water, weights = [], []
    skipped, zero_day, over_days = [], None, []
    midnight = (first + timedelta(days=10), first + timedelta(days=11))
    for i in range(days):
        d = first + timedelta(days=i)
        if i % 7 == 3 and d not in midnight:
            skipped.append(d)                                     # ngày KHÔNG ghi gì
            continue
        if i == 5:
            zero_day = d                                          # chỉ uống nước lọc: ghi 0 kcal
            plan.append((at(d, 9, 0), "snack", [item("nuoc-loc", 1.2)]))
        else:
            plan.append((at(d, 7, rnd.randint(0, 50)), "breakfast",
                         [item(rnd.choice(["pho-bo", "banh-mi-thit"]), rnd.choice([0.8, 1.0, 1.0]))]))
            plan.append((at(d, 12, rnd.randint(0, 40)), "lunch",
                         [item("com-trang", rnd.choice([1, 1.5, 2])), item(rnd.choice(["ca-kho-to", "trung-chien"]), 1),
                          item("rau-muong-xao-toi", 1)]))
            plan.append((at(d, 19, rnd.randint(0, 40)), "dinner",
                         [item(rnd.choice(["bun-cha", "com-tam-suon"]), rnd.choice([0.8, 1.0]))]))
            if i % 9 == 0:
                over_days.append(d)                               # bữa phụ nặng: vượt mục tiêu
                plan.append((at(d, 21, 30), "snack", [item("ga-ran", 3)]))
        if d == midnight[0]:
            plan.append((at(d, 23, 59), "snack", [item("chuoi", 1)]))
        if d == midnight[1]:
            plan.append((at(d, 0, 1), "snack", [item("chuoi", 2)]))
        for k in range(rnd.randint(4, 8)):
            water.append({"user_id": user_id, "amount_ml": 250, "logged_at": at(d, 8 + 2 * k, 15)})
        if i % 2 == 0:
            kg = round(58 - 2.0 * i / days + rnd.uniform(-0.3, 0.3), 1)
            weights.append({"user_id": user_id, "weight_kg": kg, "logged_at": at(d, 6, 30)})
            if i == 20:
                weights.append({"user_id": user_id, "weight_kg": round(kg + 0.6, 1), "logged_at": at(d, 21, 0)})

    meals = db.table("meals").insert([{"user_id": user_id, "meal_type": mt, "eaten_at": ts, "source": "manual"}
                                      for ts, mt, _ in plan]).execute().data
    items = [{**it, "meal_id": m["id"]} for m, (_, _, its) in zip(meals, plan) for it in its]
    for k in range(0, len(items), 200):
        db.table("meal_items").insert(items[k:k + 200]).execute()
    db.table("water_logs").insert(water).execute()
    db.table("weight_logs").insert(weights).execute()
    db.table("profiles").update({"weight_kg": weights[-1]["weight_kg"]}).eq("id", user_id).execute()
    return {"from": first.isoformat(), "to": today.isoformat(), "meals": len(meals), "items": len(items),
            "water_logs": len(water), "weight_logs": len(weights),
            "skipped_days": [d.isoformat() for d in skipped], "zero_kcal_day": zero_day.isoformat() if zero_day else None,
            "over_days": [d.isoformat() for d in over_days], "goal_change_day": change_day.isoformat(),
            "midnight_days": [d.isoformat() for d in midnight]}


def main() -> int:
    sys.stdout.reconfigure(encoding="utf-8")
    p = argparse.ArgumentParser()
    p.add_argument("--email", required=True)
    p.add_argument("--days", type=int, default=45)
    p.add_argument("--clean", action="store_true", help="Chỉ dọn dữ liệu mẫu")
    p.add_argument("--create", action="store_true", help="Tạo tài khoản test nếu chưa có")
    args = p.parse_args()
    db = get_admin_client()
    user = find_user(db, args.email)
    if user is None and args.create:
        pw = "Demo!" + secrets.token_urlsafe(10)
        user = db.auth.admin.create_user({"email": args.email, "password": pw, "email_confirm": True}).user
        print(f"Đã tạo {args.email}, mật khẩu: {pw}")
    if user is None:
        raise SystemExit("Không tìm thấy tài khoản (thêm --create để tạo)")
    if args.clean:
        clean(db, user.id)
        print("Đã dọn dữ liệu mẫu")
        return 0
    for k, v in seed(db, user.id, args.days).items():
        print(f"{k}: {v}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
