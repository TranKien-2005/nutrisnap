"""Đăng ký ứng dụng xác thực (TOTP) cho chính tài khoản quản trị, vì app chỉ có màn nhập mã, chưa có màn đăng ký.

Chỉ dùng publishable key và phiên của chủ tài khoản; không dùng secret key.
Mật khẩu và mã bí mật chỉ hiện trên máy này, không ghi ra file.
"""
import getpass
from pathlib import Path
import sys

from dotenv import dotenv_values
import httpx

BACKEND = Path(__file__).resolve().parents[1]


def fail(message):
    print("\nKhông thành công: " + message)
    raise SystemExit(1)


def error_text(res):
    try:
        body = res.json()
    except ValueError:
        return f"HTTP {res.status_code}"
    return f"HTTP {res.status_code}: {body.get('msg') or body.get('message') or body.get('error_description') or body.get('error') or ''}"


def main():
    sys.stdout.reconfigure(encoding="utf-8")
    env = dotenv_values(BACKEND / ".env")
    url, key = env.get("SUPABASE_URL"), env.get("SUPABASE_PUBLISHABLE_KEY")
    if not url or not key:
        fail("backend/.env thiếu SUPABASE_URL hoặc SUPABASE_PUBLISHABLE_KEY")
    print("Project Supabase:", url)

    email = input("Email super_admin: ").strip()
    password = getpass.getpass("Mật khẩu (không hiện khi gõ): ")
    client = httpx.Client(base_url=url.rstrip("/") + "/auth/v1", timeout=60, headers={"apikey": key})

    res = client.post("/token", params={"grant_type": "password"}, json={"email": email, "password": password})
    if res.status_code != 200:
        fail("đăng nhập lỗi, " + error_text(res))
    auth = {"Authorization": "Bearer " + res.json()["access_token"]}

    res = client.get("/user", headers=auth)
    if res.status_code != 200:
        fail("không đọc được tài khoản, " + error_text(res))
    factors = res.json().get("factors") or []
    if any(f.get("status") == "verified" for f in factors):
        fail("tài khoản đã có factor đang dùng. Hãy lấy mã từ ứng dụng cũ; nếu mất thiết bị, "
             "gỡ factor trong Supabase Dashboard (Authentication, mở người dùng này) rồi chạy lại.")
    for factor in factors:     # lần đăng ký trước chưa xác nhận xong
        res = client.delete("/factors/" + factor["id"], headers=auth)
        if res.status_code != 200:
            fail("không gỡ được factor chưa xác nhận, " + error_text(res))

    res = client.post("/factors", headers=auth, json={"factor_type": "totp", "friendly_name": "NutriSnap admin"})
    if res.status_code != 200:
        fail("không đăng ký được, " + error_text(res))
    factor = res.json()
    secret = factor["totp"]["secret"]

    print("\nTrong Google Authenticator: bấm dấu +, chọn 'Nhập khóa thiết lập', rồi điền:")
    print("  Tên tài khoản: NutriSnap admin")
    print("  Khóa:", " ".join(secret[i:i + 4] for i in range(0, len(secret), 4)))
    print("  Loại khóa: Theo thời gian")
    print("\nKhông chụp màn hình hay gửi khóa này cho ai.\n")

    for _ in range(3):
        code = input("Nhập mã 6 số đang hiện trong ứng dụng: ").strip().replace(" ", "")
        res = client.post(f"/factors/{factor['id']}/challenge", headers=auth)
        if res.status_code != 200:
            fail("không tạo được challenge, " + error_text(res))
        res = client.post(f"/factors/{factor['id']}/verify", headers=auth,
                          json={"challenge_id": res.json()["id"], "code": code})
        if res.status_code == 200:
            print("\nXong. Quay lại app, nhập mã 6 số đang hiện trong ứng dụng xác thực.")
            print("Lưu ý: mã vừa dùng không dùng lại được, hãy chờ mã mới (khoảng 30 giây).")
            return
        print("Mã chưa đúng, chờ mã mới rồi thử lại. (" + error_text(res) + ")")
    fail("nhập sai quá 3 lần. Chạy lại script để đăng ký lại.")


if __name__ == "__main__":
    main()
