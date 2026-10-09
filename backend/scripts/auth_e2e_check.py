"""Kiểm thử luồng tài khoản (GĐ4) qua API backend thật + Supabase thật.

Đăng ký -> đăng nhập -> GET/PUT /me -> PUT /me/goal -> refresh -> đổi mật khẩu -> đăng nhập lại
-> đăng xuất. Tự xóa tài khoản thử khi xong. KHÔNG thử /auth/forgot (sẽ gửi email thật).

Chạy (trong thư mục backend):
    .venv\\Scripts\\python scripts\\auth_e2e_check.py --backend-url http://localhost:8000
    .venv\\Scripts\\python scripts\\auth_e2e_check.py --backend-url https://nutrisnap-api-7oc3.onrender.com
"""
import argparse
import secrets
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import httpx  # noqa: E402

from app.core.supabase_client import get_admin_client  # noqa: E402

results: list[tuple[str, bool, str]] = []


def check(name, passed, detail=""):
    results.append((name, bool(passed), str(detail)[:100]))


def main() -> int:
    sys.stdout.reconfigure(encoding="utf-8")
    p = argparse.ArgumentParser()
    p.add_argument("--backend-url", required=True)
    base = p.parse_args().backend_url.rstrip("/")

    tag = secrets.token_hex(4)
    email = f"gd4-{tag}@example.com"
    pw1, pw2 = f"Thu@{tag}A1", f"Moi@{tag}B2"
    admin = get_admin_client()
    user_id = None

    with httpx.Client(base_url=base, timeout=90) as http:
        try:
            r = http.post("/auth/register", json={"email": email, "password": "yeu", "accepted_terms": True})
            check("Đăng ký với mật khẩu yếu bị từ chối (422)", r.status_code == 422, r.text)

            r = http.post("/auth/register", json={"email": email, "password": pw1, "accepted_terms": True,
                                                  "display_name": "Nguoi thu GD4"})
            check("Đăng ký tài khoản mới (201)", r.status_code == 201, r.text)
            body = r.json()
            if body.get("requires_email_confirmation"):
                # Dự án đang bật xác nhận email: xác nhận hộ bằng Admin API để thử tiếp
                uid = next(u.id for u in admin.auth.admin.list_users() if u.email == email)
                admin.auth.admin.update_user_by_id(uid, {"email_confirm": True})
                check("(Dự án bật xác nhận email -> đã xác nhận hộ để thử tiếp)", True)

            r = http.post("/auth/register", json={"email": email, "password": pw1, "accepted_terms": True})
            check("Đăng ký lại cùng email: 409 EMAIL_TAKEN (hoặc 201 nếu bật xác nhận email)",
                  r.status_code == 409 or (r.status_code == 201 and body.get("requires_email_confirmation")), r.text)

            r = http.post("/auth/login", json={"email": email, "password": "Sai@12345"})
            check("Đăng nhập sai mật khẩu: 401 INVALID_CREDENTIALS",
                  r.status_code == 401 and r.json()["error"]["code"] == "INVALID_CREDENTIALS", r.text)

            r = http.post("/auth/login", json={"email": email.upper(), "password": pw1})
            check("Đăng nhập đúng (email viết hoa vẫn được)", r.status_code == 200, r.text)
            tok = r.json()
            user_id = tok["user"]["id"]
            check("Tài khoản mới: profile_completed = false", tok["profile_completed"] is False)
            h = {"Authorization": f"Bearer {tok['access_token']}"}

            me = http.get("/me", headers=h).json()
            check("GET /me: trigger đã tạo hồ sơ với display_name", me["profile"]["display_name"] == "Nguoi thu GD4", me)

            r = http.put("/me", headers=h, json={"gender": "male", "birth_date": "2001-03-15", "height_cm": 170,
                                                 "weight_kg": 65, "activity_level": "moderate",
                                                 "diet_type": "Bình thường", "allergies": ["tôm"]})
            check("PUT /me lưu hồ sơ", r.status_code == 200 and r.json()["profile"]["height_cm"] == 170, r.text)

            r = http.put("/me", headers=h, json={"role": "super_admin"})
            check("PUT /me không đổi được role (trường lạ bị bỏ qua)",
                  r.status_code == 200 and r.json()["role"] == "user", r.text)

            goal = {"goal_type": "lose", "target_weight_kg": 60, "pace_kg_per_week": 0.5, "bmr": 1592.5,
                    "tdee": 2468.4, "daily_kcal": 1918, "protein_g": 144, "carb_g": 192, "fat_g": 64, "water_ml": 2300}
            r = http.put("/me/goal", headers=h, json={**goal, "daily_kcal": 1000})
            check("PUT /me/goal dưới mức calo tối thiểu bị chặn", r.status_code == 422, r.text)
            r = http.put("/me/goal", headers=h, json=goal)
            check("PUT /me/goal lưu mục tiêu, profile_completed = true",
                  r.status_code == 200 and r.json()["profile_completed"] is True, r.text)
            r = http.put("/me/goal", headers=h, json={**goal, "goal_type": "maintain", "daily_kcal": 2468})
            n_goals = len(admin.table("goals").select("id").eq("user_id", user_id).execute().data)
            check("Đổi mục tiêu: giữ lịch sử (2 bản ghi, 1 đang dùng)",
                  r.json()["goal"]["goal_type"] == "maintain" and n_goals == 2, n_goals)

            r = http.post("/auth/refresh", json={"refresh_token": tok["refresh_token"]})
            check("Làm mới token", r.status_code == 200, r.text)
            tok = r.json()
            h = {"Authorization": f"Bearer {tok['access_token']}"}
            check("Token mới dùng được", http.get("/me", headers=h).status_code == 200)

            r = http.post("/auth/change-password", headers=h, json={"current_password": "Sai@12345", "new_password": pw2})
            check("Đổi mật khẩu với mật khẩu cũ sai: WRONG_PASSWORD",
                  r.status_code == 400 and r.json()["error"]["code"] == "WRONG_PASSWORD", r.text)
            r = http.post("/auth/change-password", headers=h, json={"current_password": pw1, "new_password": pw2})
            check("Đổi mật khẩu", r.status_code == 200, r.text)
            check("Mật khẩu cũ không đăng nhập được nữa",
                  http.post("/auth/login", json={"email": email, "password": pw1}).status_code == 401)
            r = http.post("/auth/login", json={"email": email, "password": pw2})
            check("Đăng nhập bằng mật khẩu mới, hồ sơ vẫn còn (profile_completed = true)",
                  r.status_code == 200 and r.json()["profile_completed"] is True, r.text)
            tok = r.json()
            h = {"Authorization": f"Bearer {tok['access_token']}"}

            check("Đăng xuất", http.post("/auth/logout", headers=h).status_code == 200)
            r = http.post("/auth/refresh", json={"refresh_token": tok["refresh_token"]})
            check("Sau đăng xuất, refresh token cũ bị thu hồi (401)", r.status_code == 401, r.text)
        finally:
            if user_id is None:
                found = [u.id for u in admin.auth.admin.list_users() if u.email == email]
                user_id = found[0] if found else None
            if user_id:
                admin.auth.admin.delete_user(user_id)

    for i, (name, ok, detail) in enumerate(results, 1):
        print(f"{i:2}. [{'PASS' if ok else 'FAIL'}] {name}" + ("" if ok else f"  -> {detail}"))
    failed = sum(not r[1] for r in results)
    print(f"\nKết quả: {len(results) - failed}/{len(results)} PASS")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
