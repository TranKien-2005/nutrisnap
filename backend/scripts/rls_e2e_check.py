"""Kiểm thử RLS đầu-cuối trên dự án Supabase THẬT.

Tạo 2 tài khoản thử A, B (qua Admin API), đăng nhập thật bằng khóa publishable như
một kẻ tấn công có token hợp lệ, rồi gọi thẳng REST API + Storage API của Supabase
(không qua backend) để chứng minh A không đọc / sửa / xóa được dữ liệu và ảnh của B.
Cuối cùng xóa sạch 2 tài khoản thử.

Chạy (trong thư mục backend, đã có file .env):
    .venv\\Scripts\\python scripts\\rls_e2e_check.py
    .venv\\Scripts\\python scripts\\rls_e2e_check.py --backend-url https://nutrisnap-api.onrender.com
Mã thoát 0 = tất cả PASS, 1 = có FAIL.
"""
import argparse
import secrets
import sys
from datetime import datetime, timezone
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))   # để import được app.*

import httpx  # noqa: E402
from supabase import Client, ClientOptions, create_client  # noqa: E402

from app.core.config import get_settings  # noqa: E402

results: list[tuple[str, bool, str]] = []
FAKE_JPEG = b"\xff\xd8\xff\xe0" + b"\x00" * 64 + b"\xff\xd9"


def check(name: str, passed: bool, detail: str = "") -> None:
    results.append((name, passed, detail))


def must_fail(name: str, action) -> None:
    """Thao tác PHẢI bị từ chối. Thành công nhưng không trả dữ liệu cũng tính là bị chặn."""
    try:
        res = action()
        data = getattr(res, "data", res)
        check(name, not data, f"không lỗi, dữ liệu trả về: {data!r}"[:120])
    except Exception as exc:  # APIError / StorageApiError...
        check(name, True, f"bị từ chối: {str(exc)[:90]}")


def new_client(key: str) -> Client:
    s = get_settings()
    return create_client(s.supabase_url, key,
                         options=ClientOptions(auto_refresh_token=False, persist_session=False))


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--backend-url", help="Thử thêm backend đã deploy (ví dụ Render)")
    args = parser.parse_args()
    sys.stdout.reconfigure(encoding="utf-8")   # in tiếng Việt không lỗi trên console Windows

    s = get_settings()
    admin = new_client(s.supabase_secret_key.get_secret_value())
    tag = secrets.token_hex(4)
    # Đủ chữ thường, chữ hoa, số, ký tự đặc biệt: qua được mọi mức "Password requirements"
    password = secrets.token_urlsafe(16) + "Aa1!"
    users: dict[str, str] = {}
    folder = datetime.now(timezone.utc).strftime("%Y/%m")

    try:
        # ---------- Chuẩn bị: tạo 2 tài khoản đã xác nhận email ----------
        for name in ("a", "b"):
            res = admin.auth.admin.create_user({
                "email": f"rls-{name}-{tag}@example.com", "password": password,
                "email_confirm": True, "user_metadata": {"accepted_terms": "true"},
            })
            users[name] = res.user.id

        def login(name: str) -> tuple[Client, str]:
            c = new_client(s.supabase_publishable_key.get_secret_value())
            session = c.auth.sign_in_with_password(
                {"email": f"rls-{name}-{tag}@example.com", "password": password}).session
            c.postgrest.auth(session.access_token)
            return c, session.access_token

        a, a_token = login("a")
        b, _ = login("b")
        a_id, b_id = users["a"], users["b"]

        check("Trigger tự tạo profiles cho tài khoản mới",
              len(admin.table("profiles").select("id").in_("id", [a_id, b_id]).execute().data) == 2)

        # ---------- B tạo dữ liệu của mình (thao tác hợp lệ) ----------
        b_path = f"{b_id}/{folder}/{tag}.jpg"
        b.storage.from_("meal-images").upload(b_path, FAKE_JPEG, {"content-type": "image/jpeg"})
        b_meal = b.table("meals").insert({
            "user_id": b_id, "meal_type": "lunch", "source": "ai",
            "eaten_at": datetime.now(timezone.utc).isoformat(), "image_path": b_path,
        }).execute().data[0]
        b.table("meal_items").insert({"meal_id": b_meal["id"], "name_snapshot": "Cơm tấm",
                                      "grams": 350, "kcal": 600}).execute()
        b.table("water_logs").insert({"user_id": b_id, "amount_ml": 500}).execute()
        check("B tạo được bữa ăn, ảnh của mình; tổng kcal do trigger tính = 600",
              b.table("meals").select("total_kcal").eq("id", b_meal["id"]).execute().data[0]["total_kcal"] == 600)

        # ---------- A tấn công dữ liệu của B qua REST API ----------
        check("A không đọc được profile của B",
              a.table("profiles").select("id").eq("id", b_id).execute().data == [])
        check("A không đọc được bữa ăn của B",
              a.table("meals").select("*").eq("user_id", b_id).execute().data == [])
        check("A không đọc được món trong bữa của B",
              a.table("meal_items").select("*").eq("meal_id", b_meal["id"]).execute().data == [])
        check("A không đọc được nước uống của B",
              a.table("water_logs").select("*").execute().data == [])
        must_fail("A không sửa được bữa ăn của B",
                  lambda: a.table("meals").update({"note": "hack"}).eq("id", b_meal["id"]).execute())
        must_fail("A không xóa được bữa ăn của B",
                  lambda: a.table("meals").delete().eq("id", b_meal["id"]).execute())
        check("Bữa ăn của B vẫn nguyên vẹn sau khi A thử sửa / xóa",
              b.table("meals").select("note").eq("id", b_meal["id"]).execute().data == [{"note": None}])
        must_fail("A không tạo được bữa ăn đứng tên B",
                  lambda: a.table("meals").insert({"user_id": b_id, "meal_type": "dinner", "source": "manual",
                                                   "eaten_at": datetime.now(timezone.utc).isoformat()}).execute())
        must_fail("A không chèn được món vào bữa của B",
                  lambda: a.table("meal_items").insert({"meal_id": b_meal["id"], "name_snapshot": "x",
                                                        "grams": 1}).execute())
        must_fail("A không gắn ảnh của B vào bữa ăn của mình",
                  lambda: a.table("meals").insert({"user_id": a_id, "meal_type": "lunch", "source": "ai",
                                                   "eaten_at": datetime.now(timezone.utc).isoformat(),
                                                   "image_path": b_path}).execute())
        must_fail("A không tự nâng quyền thành super_admin",
                  lambda: a.table("profiles").update({"role": "super_admin"}).eq("id", a_id).execute())
        must_fail("A không đọc được audit_logs",
                  lambda: a.table("audit_logs").select("*").execute())

        # ---------- A tấn công ảnh của B qua Storage API ----------
        must_fail("A không tải được ảnh của B",
                  lambda: a.storage.from_("meal-images").download(b_path))
        must_fail("A không tạo được signed URL cho ảnh của B",
                  lambda: a.storage.from_("meal-images").create_signed_url(b_path, 60))
        must_fail("A không liệt kê được thư mục của B",
                  lambda: a.storage.from_("meal-images").list(f"{b_id}/{folder}"))
        must_fail("A không upload được vào thư mục của B",
                  lambda: a.storage.from_("meal-images").upload(f"{b_id}/{folder}/hack.jpg", FAKE_JPEG,
                                                                {"content-type": "image/jpeg"}))
        must_fail("A không xóa được ảnh của B",
                  lambda: a.storage.from_("meal-images").remove([b_path]))
        check("Ảnh của B vẫn còn sau khi A thử xóa",
              len(b.storage.from_("meal-images").download(b_path)) > 0)
        must_fail("Storage từ chối file không phải ảnh (allowed_mime_types)",
                  lambda: a.storage.from_("meal-images").upload(f"{a_id}/{folder}/x.html", b"<html>",
                                                                {"content-type": "text/html"}))

        # ---------- Món riêng (GĐ3): chỉ chủ sở hữu tìm thấy ----------
        secret_name = f"Món bí mật {tag}"
        b_food = b.table("foods").insert({
            "name_vi": secret_name, "kcal_100g": 100, "source": "custom", "status": "approved",
            "owner_id": b_id, "created_by": b_id,
        }).execute().data[0]
        check("B tìm thấy món riêng của mình",
              any(r["id"] == b_food["id"] for r in b.rpc("search_foods", {"q": secret_name}).execute().data))
        check("A KHÔNG tìm thấy món riêng của B (search_foods)",
              not any(r["id"] == b_food["id"] for r in a.rpc("search_foods", {"q": secret_name}).execute().data))
        check("A vẫn tìm thấy món chung 'pho bo'",
              any(r["code"] == "pho-bo" for r in a.rpc("search_foods", {"q": "pho bo"}).execute().data))
        must_fail("A không tự gắn code / food_kind cho món riêng (cột dành cho món chung)",
                  lambda: a.table("foods").insert({"name_vi": f"x {tag}", "kcal_100g": 1, "source": "custom",
                                                   "owner_id": a_id, "created_by": a_id, "code": f"x-{tag}"}).execute())

        # ---------- (tùy chọn) Backend đã deploy ----------
        if args.backend_url:
            base = args.backend_url.rstrip("/")
            with httpx.Client(timeout=60) as http:   # Render free có thể mất ~1 phút để "thức dậy"
                h = http.get(f"{base}/health")
                check("Backend /health trả 200", h.status_code == 200, h.text[:80])
                me = http.get(f"{base}/me", headers={"Authorization": f"Bearer {a_token}"})
                check("Backend /me trả đúng hồ sơ của A",
                      me.status_code == 200 and me.json()["id"] == a_id, me.text[:80])
                adm = http.get(f"{base}/admin/ping", headers={"Authorization": f"Bearer {a_token}"})
                check("Backend /admin/ping từ chối người dùng thường (403)", adm.status_code == 403, adm.text[:80])
                auth_a = {"Authorization": f"Bearer {a_token}"}
                s = http.get(f"{base}/foods", params={"q": "bun bo hue"}, headers=auth_a)
                check("Backend /foods?q=bun bo hue: Bún bò Huế đứng đầu",
                      s.status_code == 200 and s.json()["items"][0]["code"] == "bun-bo-hue", s.text[:80])
                s = http.get(f"{base}/foods", params={"q": secret_name}, headers=auth_a)
                check("Backend /foods không trả món riêng của B cho A",
                      s.status_code == 200 and all(i["id"] != b_food["id"] for i in s.json()["items"]), s.text[:80])
                d = http.get(f"{base}/foods/{b_food['id']}", headers=auth_a)
                check("Backend /foods/{id} món riêng của B trả 404 cho A", d.status_code == 404, d.text[:80])
                anon = http.get(f"{base}/me")
                check("Backend /me không có token trả 401", anon.status_code == 401, anon.text[:80])
    finally:
        # ---------- Dọn dẹp: xóa ảnh (qua Storage API) rồi xóa tài khoản (cascade dữ liệu) ----------
        for uid in users.values():
            try:
                files = admin.storage.from_("meal-images").list(f"{uid}/{folder}")
                if files:
                    admin.storage.from_("meal-images").remove([f"{uid}/{folder}/{f['name']}" for f in files])
                admin.auth.admin.delete_user(uid)
            except Exception as exc:
                print(f"! Không dọn được tài khoản thử {uid}: {exc}")

    width = max(len(r[0]) for r in results)
    for i, (name, passed, detail) in enumerate(results, 1):
        print(f"{i:2}. [{'PASS' if passed else 'FAIL'}] {name.ljust(width)}  {detail}")
    failed = sum(not r[1] for r in results)
    print(f"\nKết quả: {len(results) - failed}/{len(results)} PASS")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
