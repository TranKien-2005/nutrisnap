"""Làm mới GD9_SUPER_ADMIN_ACCESS_TOKEN cho project TEST bằng đăng nhập mật khẩu (nhập ẩn).

Chạy trong terminal của chính người dùng:
    .\\.venv\\Scripts\\python.exe scripts/refresh_gd9_test_token.py --env-file .env.gd9a-test
    # Chỉ kiểm tra tài khoản (tồn tại, đã xác nhận email, vai trò) trên project test:
    .\\.venv\\Scripts\\python.exe scripts/refresh_gd9_test_token.py --env-file .env.gd9a-test --check
    # Quên mật khẩu tài khoản TEST: đặt mật khẩu mới (nhập ẩn hai lần), chỉ super_admin của project test:
    .\\.venv\\Scripts\\python.exe scripts/refresh_gd9_test_token.py --env-file .env.gd9a-test --set-password
Chỉ lưu token khi: issuer là project test, tài khoản là super_admin chưa khóa trong profiles của project test.
Không in token/mật khẩu/toàn bộ response; token chỉ ghi vào file env bị Git bỏ qua.
Mật khẩu production không được giả định dùng được trên test: hai project có Auth riêng.
"""
import argparse
import base64
from datetime import datetime
import getpass
import json
import os
from pathlib import Path
import re
import subprocess
import sys

BACKEND = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(BACKEND))
from scripts.accept_gd9a import load_test_env

TEST_REF = "xlyfwvknsbxtdkyujfdc"
PROD_REF = "rlxveokuxybxexhglyto"


def claims(jwt: str) -> dict:
    part = jwt.split(".")[1]
    return json.loads(base64.urlsafe_b64decode(part + "=" * (-len(part) % 4)))


def safe_auth_error(response) -> str:
    """Chỉ lấy mã lỗi và thông báo ngắn của Supabase Auth, không in body đầy đủ."""
    try:
        body = response.json()
    except ValueError:
        body = {}
    code = body.get("error_code") or body.get("error") or "unknown"
    msg = str(body.get("msg") or body.get("error_description") or body.get("message") or "")
    msg = re.sub(r"[^\w\s.,:;()'/-]", "", msg)[:160]
    return f"HTTP {response.status_code}, error_code={code}" + (f", message={msg}" if msg else "")


def find_account(email: str) -> dict | None:
    """Tra tài khoản Auth + profiles trên project test bằng secret key của project test."""
    from app.core.supabase_client import get_admin_client
    admin = get_admin_client()
    target = email.strip().lower()
    page = 1
    while True:
        users = admin.auth.admin.list_users(page=page, per_page=200)
        for u in users:
            if (u.email or "").lower() == target:
                profile = (admin.table("profiles").select("role,is_locked")
                           .eq("id", u.id).limit(1).execute().data)
                return {"id": u.id, "confirmed": bool(u.email_confirmed_at or u.confirmed_at),
                        "banned": bool(getattr(u, "banned_until", None)),
                        "role": profile[0]["role"] if profile else None,
                        "is_locked": profile[0]["is_locked"] if profile else None}
        if len(users) < 200:
            return None
        page += 1


def describe(account: dict | None) -> str:
    if account is None:
        return "Không có tài khoản Auth với email này trên project TEST " + TEST_REF
    return (f"Tài khoản tồn tại trên project TEST: email đã xác nhận={account['confirmed']}, "
            f"bị cấm đăng nhập={account['banned']}, role={account['role']}, is_locked={account['is_locked']}")


def usable_super_admin(account: dict | None) -> bool:
    return bool(account and account["confirmed"] and not account["banned"]
                and account["role"] == "super_admin" and account["is_locked"] is False)


def set_password(email: str) -> None:
    from app.core.supabase_client import get_admin_client
    account = find_account(email)
    print(describe(account))
    if not usable_super_admin(account):
        raise SystemExit("Chỉ đặt lại mật khẩu cho super_admin đang hoạt động, đã xác nhận email trên project test")
    first = getpass.getpass("Mật khẩu mới cho tài khoản TEST (ẩn): ")
    second = getpass.getpass("Nhập lại (ẩn): ")
    if first != second:
        raise SystemExit("Hai lần nhập không khớp; không thay đổi gì")
    try:
        get_admin_client().auth.admin.update_user_by_id(account["id"], {"password": first})
    except Exception as exc:  # noqa: BLE001 - chỉ in loại lỗi, không in dữ liệu nhập
        raise SystemExit(f"Supabase từ chối đổi mật khẩu ({type(exc).__name__}: "
                         f"{str(getattr(exc, 'code', '') or '')} {str(exc)[:160]})")
    first = second = None
    print("Đã đặt mật khẩu mới cho tài khoản trên project TEST. Chạy lại script không kèm --set-password để lấy token.")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--env-file", type=Path, required=True)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--check", action="store_true", help="Chỉ kiểm tra tài khoản trên project test")
    mode.add_argument("--set-password", action="store_true", help="Đặt mật khẩu mới cho super_admin của project test")
    args = parser.parse_args()
    env_file = args.env_file.resolve()
    ignored = subprocess.run(["git", "check-ignore", "-q", str(env_file)], cwd=BACKEND).returncode == 0
    if not ignored:
        raise SystemExit("File env phải bị Git bỏ qua")
    load_test_env(env_file)
    from app.core.config import get_settings
    from app.core.supabase_client import get_admin_client
    import httpx

    sb = get_settings().supabase_url
    if os.environ.get("GD9_TEST_PROJECT_REF") != TEST_REF or sb != f"https://{TEST_REF}.supabase.co" or PROD_REF in sb:
        raise SystemExit("Chỉ dùng cho project test " + TEST_REF)

    email = input("Email super_admin của project TEST: ").strip()
    if args.check:
        print(describe(find_account(email)))
        return
    if args.set_password:
        set_password(email)
        return

    password = getpass.getpass("Mật khẩu của tài khoản trên project TEST (ẩn): ")
    response = httpx.post(f"{sb}/auth/v1/token?grant_type=password", timeout=60,
                          headers={"apikey": os.environ["SUPABASE_PUBLISHABLE_KEY"]},
                          json={"email": email, "password": password})
    password = None
    if response.status_code != 200:
        print("Đăng nhập thất bại: " + safe_auth_error(response))
        print(describe(find_account(email)))
        print("Nếu tài khoản đúng nhưng không nhớ mật khẩu TEST (khác production), chạy lại với --set-password.")
        raise SystemExit(1)
    token = response.json()["access_token"]
    c = claims(token)
    if c.get("iss") != f"{sb}/auth/v1":
        raise SystemExit("Token không thuộc project test; không lưu")
    profile = (get_admin_client().table("profiles").select("role,is_locked")
               .eq("id", c["sub"]).limit(1).execute().data)
    if not profile or profile[0]["role"] != "super_admin" or profile[0]["is_locked"]:
        raise SystemExit("Tài khoản không phải super_admin đang hoạt động trên project test; không lưu")

    text = env_file.read_text(encoding="utf-8")
    line = "GD9_SUPER_ADMIN_ACCESS_TOKEN=" + token
    if re.search(r"^GD9_SUPER_ADMIN_ACCESS_TOKEN=.*$", text, flags=re.M):
        text = re.sub(r"^GD9_SUPER_ADMIN_ACCESS_TOKEN=.*$", lambda _: line, text, flags=re.M)
    else:
        text = text.rstrip("\n") + "\n" + line + "\n"
    env_file.write_text(text, encoding="utf-8")
    print(f"Đã lưu token project test (super_admin, aal={c.get('aal')}), "
          f"hết hạn lúc {datetime.fromtimestamp(c['exp']).strftime('%H:%M')}.")


if __name__ == "__main__":
    main()
