"""Làm mới GD9_SUPER_ADMIN_ACCESS_TOKEN cho project TEST bằng đăng nhập mật khẩu (nhập ẩn).

Chạy trong terminal của chính người dùng:
    .\\.venv\\Scripts\\python.exe scripts/refresh_gd9_test_token.py --env-file .env.gd9a-test
Chỉ lưu token khi: issuer là project test, tài khoản là super_admin chưa khóa trong profiles của project test.
Không in token/mật khẩu; token chỉ ghi vào file env bị Git bỏ qua.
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


def claims(jwt: str) -> dict:
    part = jwt.split(".")[1]
    return json.loads(base64.urlsafe_b64decode(part + "=" * (-len(part) % 4)))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--env-file", type=Path, required=True)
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
    if os.environ.get("GD9_TEST_PROJECT_REF") != TEST_REF or sb != f"https://{TEST_REF}.supabase.co":
        raise SystemExit("Chỉ dùng cho project test " + TEST_REF)

    email = input("Email super_admin của project TEST: ").strip()
    password = getpass.getpass("Mật khẩu (ẩn): ")
    response = httpx.post(f"{sb}/auth/v1/token?grant_type=password", timeout=60,
                          headers={"apikey": os.environ["SUPABASE_PUBLISHABLE_KEY"]},
                          json={"email": email, "password": password})
    password = None
    if response.status_code != 200:
        raise SystemExit(f"Đăng nhập thất bại (HTTP {response.status_code})")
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
