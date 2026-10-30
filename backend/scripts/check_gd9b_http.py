"""Nghiệm thu HTTP/curl với 5 tài khoản tổng hợp trên project test riêng.

Không nhận mật khẩu/token qua CLI, không ghi chúng vào báo cáo. Tự khởi động
FastAPI trên loopback; không gọi hoặc thay đổi Render/production.
"""
import argparse
from datetime import datetime, timedelta, timezone
import json
import os
import re
from pathlib import Path
import secrets
import shutil
import socket
import subprocess
import sys
import time
import uuid
from zoneinfo import ZoneInfo

BACKEND = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(BACKEND))
from scripts.accept_gd9a import load_test_env


def curl_status(curl, url, token, method="GET"):
    # Header qua stdin, không xuất hiện trong process arguments hoặc output.
    config = (f'url = "{url}"\nrequest = "{method}"\n'
              f'header = "Authorization: Bearer {token}"\n'
              'silent\noutput = "NUL"\nwrite-out = "%{http_code}"\nmax-time = 90\n')
    result = subprocess.run([curl, "--config", "-"], input=config, text=True,
                            capture_output=True, check=False)
    if result.returncode:
        raise RuntimeError("curl_failed")
    return int(result.stdout)


def expect(step, actual, expected):
    """Lỗi chỉ mang tên bước và mã HTTP, không mang token/body."""
    if actual != expected:
        raise CheckFailed(f"{step}: HTTP {actual}, expected {expected}")


class CheckFailed(Exception):
    pass


RETRY_LIMIT = 4
FIXTURE_EMAIL = re.compile(r"^gd9b-[0-9a-f]{12}@nutrisnap\.test$")


def stable(call, report, status_of=lambda value: value):
    """Thử lại có giới hạn khi mạng tới Supabase lỗi tạm thời: lỗi kết nối, 401 (JWKS chậm), 5xx.
    Không thử lại 2xx/403/4xx khác; hết lượt vẫn trả kết quả cuối để kiểm tra đánh đỏ."""
    import httpx
    for attempt in range(RETRY_LIMIT):
        last = attempt == RETRY_LIMIT - 1
        try:
            value = call()
        except (httpx.TransportError, RuntimeError):
            if last:
                raise
        else:
            status = status_of(value)
            if last or not (status == 401 or status >= 500):
                return value
        report["transient_retries"] = report.get("transient_retries", 0) + 1
        time.sleep(3)


def sweep_fixtures(db, report):
    """Xóa cả fixture mồ côi khi create_user timeout sau khi đã tạo; chỉ khớp email fixture tổng hợp."""
    page = 1
    while True:
        users = db.auth.admin.list_users(page=page, per_page=200)
        for user in users:
            if FIXTURE_EMAIL.match(user.email or ""):
                db.auth.admin.delete_user(user.id)
                report["orphans_removed"] = report.get("orphans_removed", 0) + 1
        if len(users) < 200:
            return
        page += 1


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--env-file", type=Path, required=True)
    parser.add_argument("--android-tests", action="store_true", help="Thử 5 phiên thật trên emulator đang kết nối")
    args = parser.parse_args()
    load_test_env(args.env_file.resolve())
    from app.core.config import get_settings
    from app.core.supabase_client import get_admin_client
    import httpx

    settings = get_settings()
    test_ref = os.environ.get("GD9_TEST_PROJECT_REF")
    if (test_ref != "xlyfwvknsbxtdkyujfdc"
            or settings.supabase_url != f"https://{test_ref}.supabase.co"):
        raise ValueError("Only the authorized test project is allowed")
    curl = shutil.which("curl.exe") or shutil.which("curl")
    if not curl:
        raise RuntimeError("curl_not_installed")
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        port = sock.getsockname()[1]
    base = f"http://127.0.0.1:{port}"
    process = subprocess.Popen([sys.executable, "-m", "uvicorn", "app.main:app", "--host", "127.0.0.1",
                                "--port", str(port), "--no-access-log"], cwd=BACKEND,
                               stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
                               creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0))
    report = {"stage": "GD9B-dot-1", "checked_at": datetime.now(timezone.utc).isoformat(),
              "transport": "curl over HTTP to local FastAPI + real Supabase test", "accounts": [], "passed": False}
    made = []
    android_sessions = []
    adb = None
    fixture_path = BACKEND / ".tools/gd9b_sessions.json"
    device_fixture = "/data/local/tmp/nutrisnap-gd9b-test-sessions.json"
    db = get_admin_client()
    try:
        with httpx.Client(timeout=90) as client:
            for _ in range(60):
                try:
                    if client.get(base + "/health").status_code == 200:
                        break
                except httpx.HTTPError:
                    pass
                time.sleep(.5)
            else:
                raise RuntimeError("local_api_not_ready")
            root = {"Authorization": "Bearer " + os.environ["GD9_SUPER_ADMIN_ACCESS_TOKEN"]}
            root_me = stable(lambda: client.get(base + "/admin/me", headers=root), report, lambda r: r.status_code)
            if root_me.status_code != 200:
                report["root_error_code"] = str(root_me.json().get("code") or root_me.json().get("error"))[:60]
            expect("root /admin/me", root_me.status_code, 200)
            paths = client.get(base + "/openapi.json").json()["paths"]
            today = datetime.now(ZoneInfo("Asia/Ho_Chi_Minh")).date()
            for label, role in (("admin_1", "super_admin"), ("admin_2", "content_admin"),
                                ("admin_3", "support"), ("user_1", "user"), ("user_2", "user")):
                email = f"gd9b-{uuid.uuid4().hex[:12]}@nutrisnap.test"
                password = "Gd9b!" + secrets.token_urlsafe(24)
                person = stable(lambda: db.auth.admin.create_user({"email": email, "password": password,
                    "email_confirm": True, "user_metadata": {"accepted_terms": "true"}}), report, lambda _: 200).user
                made.append(person.id)
                if role != "user":
                    changed = stable(lambda: client.put(base + f"/admin/users/{person.id}/role", headers=root,
                        json={"role": role, "reason": "Tạo fixture kiểm thử HTTP GĐ9B"}), report, lambda r: r.status_code)
                    expect(f"{label} set role", changed.status_code, 200)
                login = stable(lambda: client.post(base + "/auth/login", json={"email": email, "password": password}), report, lambda r: r.status_code)
                expect(f"{label} login", login.status_code, 200)
                token = login.json()["access_token"]
                android_sessions.append({"label": label, "role": role, "session": login.json()})
                checks = []
                for path, allowed in (("/admin/me", {"super_admin", "content_admin", "support"}),
                                      ("/admin/users", {"super_admin", "support"}),
                                      ("/admin/foods", {"super_admin", "content_admin"}),
                                      ("/admin/audit-logs", {"super_admin"}),
                                      ("/admin/stats/overview?from=" + str(today-timedelta(days=6)) + "&to=" + str(today),
                                       {"super_admin", "content_admin", "support"})):
                    status = stable(lambda: curl_status(curl, base+path, token), report)
                    expected = 200 if role in allowed else 403
                    checks.append({"path": path.split("?")[0], "status": status, "expected": expected})
                    expect(f"{label} GET {path.split('?')[0]}", status, expected)
                if role == "user":
                    for path, operations in paths.items():
                        if not path.startswith("/admin/") or path == "/admin/login":
                            continue
                        concrete = path.replace("{food_id}", "1").replace("{alias_id}", "1").replace("{user_id}", person.id)
                        for method in operations:
                            if method not in {"get", "post", "put", "delete", "patch"}:
                                continue
                            status = stable(lambda: curl_status(curl, base+concrete, token, method.upper()), report)
                            checks.append({"path": path, "method": method.upper(), "status": status, "expected": 403})
                            expect(f"{label} {method.upper()} {path}", status, 403)
                report["accounts"].append({"account": label, "role": role, "checks": checks, "passed": True})
            if args.android_tests:
                adb = shutil.which("adb") or str(Path("D:/AndroidSDK/platform-tools/adb.exe"))
                fixture_path.parent.mkdir(exist_ok=True)
                fixture_path.write_text(json.dumps(android_sessions), encoding="utf-8")
                for command in ([adb, "reverse", "tcp:8000", f"tcp:{port}"],
                                [adb, "push", str(fixture_path), device_fixture]):
                    subprocess.run(command, capture_output=True, check=True)
                outcome = subprocess.run(["cmd.exe", "/c", str(BACKEND.parent / "gradlew.bat"), "connectedDebugAndroidTest",
                    "-PnutrisnapDebugBaseUrl=http://127.0.0.1:8000/",
                    "-Pandroid.testInstrumentationRunnerArguments.class=com.example.nutrisnap.AdminLiveAccountsTest",
                    "-Pandroid.testInstrumentationRunnerArguments.gd9bLive=true", "--console=plain", "--max-workers=2", "--no-parallel"],
                    cwd=BACKEND.parent, capture_output=True, text=True, encoding="utf-8", errors="replace", timeout=900,
                    env={**os.environ, "ORG_GRADLE_PROJECT_nutrisnapDebugSupabaseUrl": settings.supabase_url,
                         "ORG_GRADLE_PROJECT_nutrisnapDebugSupabasePublishableKey": os.environ["SUPABASE_PUBLISHABLE_KEY"]})
                (BACKEND / ".tools/gd9b_android_live.log").write_text(outcome.stdout + outcome.stderr, encoding="utf-8")
                report["android_live_accounts"] = {"passed": outcome.returncode == 0, "accounts": 5,
                    "class": "com.example.nutrisnap.AdminLiveAccountsTest"}
                assert outcome.returncode == 0
            report["passed"] = True
    except Exception as error:
        report["error_type"] = type(error).__name__
        if isinstance(error, CheckFailed):
            report["failed_step"] = str(error)
    finally:
        if fixture_path.exists():
            fixture_path.unlink()
        if adb:
            subprocess.run([adb, "shell", "rm", "-f", device_fixture], capture_output=True, check=False)
            subprocess.run([adb, "reverse", "--remove", "tcp:8000"], capture_output=True, check=False)
        for user_id in reversed(made):
            try:
                db.auth.admin.delete_user(user_id)
            except Exception:
                report["cleanup_failed"] = True
                report["passed"] = False
        try:
            stable(lambda: sweep_fixtures(db, report), report, lambda _: 200)
        except Exception:
            report["cleanup_failed"] = True
            report["passed"] = False
        process.terminate()
        process.wait(timeout=15)
    name = "gd9b_http_android_live.json" if args.android_tests else "gd9b_http.json"
    target = BACKEND.parent / "docs/eval" / name
    target.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"passed": report["passed"], "accounts_checked": len(report["accounts"]),
                      "report": "docs/eval/" + name}))
    return 0 if report["passed"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
