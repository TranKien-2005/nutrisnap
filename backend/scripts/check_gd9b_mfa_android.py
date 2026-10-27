"""Nghiệm thu TOTP super_admin trong app Android trên project test riêng.

Tạo một super_admin tạm có TOTP, build APK debug nối FastAPI loopback (ADMIN_REQUIRE_MFA=true chỉ trong
tiến trình con) và Supabase test, rồi điều khiển giao diện thật qua adb/uiautomator:
đăng nhập -> Hồ sơ -> Quản trị -> mã sai -> Lấy mã mới -> mã đúng -> AdminActivity (/admin/me 200).
Không in hay ghi mật khẩu/token/khóa TOTP. Không gọi Render/production. Xóa tài khoản và dữ liệu app khi xong.
"""
import argparse
import base64
from datetime import datetime, timezone
import hashlib
import hmac
import json
import os
from pathlib import Path
import re
import secrets
import shutil
import socket
import struct
import subprocess
import sys
import time
import uuid
import xml.etree.ElementTree as ET

BACKEND = Path(__file__).resolve().parents[1]
ROOT = BACKEND.parent
sys.path.insert(0, str(BACKEND))
from scripts.accept_gd9a import load_test_env

PKG = "com.example.nutrisnap"


def totp(secret: str, step: int) -> str:
    key = base64.b32decode(secret + "=" * (-len(secret) % 8), casefold=True)
    digest = hmac.new(key, struct.pack(">Q", step), hashlib.sha1).digest()
    offset = digest[-1] & 15
    return f"{(struct.unpack('>I', digest[offset:offset + 4])[0] & 0x7fffffff) % 1000000:06d}"


class Device:
    def __init__(self, adb: str):
        self.adb = adb

    def sh(self, *args, check=True):
        return subprocess.run([self.adb, "shell", *args], capture_output=True, text=True,
                              encoding="utf-8", errors="replace", check=check).stdout

    def nodes(self):
        self.sh("uiautomator", "dump", "/sdcard/gd9b_ui.xml", check=False)
        raw = self.sh("cat", "/sdcard/gd9b_ui.xml", check=False)
        try:
            return list(ET.fromstring(raw[raw.index("<?xml"):]).iter("node"))
        except (ValueError, ET.ParseError):
            return []

    def find(self, rid=None, text=None):
        for n in self.nodes():
            if rid and n.get("resource-id") == f"{PKG}:id/{rid}":
                return n
            if text and text in (n.get("text") or ""):
                return n
        return None

    def wait(self, predicate, seconds=90, label="ui"):
        deadline = time.time() + seconds
        while time.time() < deadline:
            found = predicate()
            if found is not None and found is not False:
                return found
            time.sleep(1)
        raise TimeoutError(label)

    def tap(self, node):
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
        self.sh("input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))

    def type_into(self, rid, value):
        # Giá trị chỉ gồm chữ/số/@/./-, không cần escape shell. Gõ lại nếu bàn phím làm mất ký tự.
        assert re.fullmatch(r"[A-Za-z0-9@.\-]+", value)
        for _ in range(3):
            node = self.wait(lambda: self.find(rid), label=rid)
            self.tap(node)
            self.sh("input", "keyevent", "KEYCODE_MOVE_END")
            self.sh("input", "keyevent", *["KEYCODE_DEL"] * (len(node.get("text") or "") + 2))
            self.sh("input", "text", value)
            time.sleep(1)
            typed = self.find(rid).get("text") or ""
            if typed == value or (node.get("password") == "true" and len(typed) == len(value)):
                return
        raise AssertionError("typing_failed:" + rid)

    def top_activity(self):
        out = self.sh("dumpsys", "activity", "activities", check=False)
        match = re.search(r"topResumedActivity=.*? (\S+/\S+)", out) or re.search(r"mResumedActivity: .*? (\S+/\S+)", out)
        return match.group(1) if match else ""


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--env-file", type=Path, required=True)
    parser.add_argument("--skip-build", action="store_true")
    parser.add_argument("--access-log", action="store_true", help="Ghi method/path/status vào .tools để chẩn đoán")
    args = parser.parse_args()
    load_test_env(args.env_file.resolve())
    from app.core.config import get_settings
    from app.core.supabase_client import get_admin_client
    from app.services import admin_service
    import httpx

    settings = get_settings()
    test_ref = os.environ.get("GD9_TEST_PROJECT_REF")
    if test_ref != "xlyfwvknsbxtdkyujfdc" or settings.supabase_url != f"https://{test_ref}.supabase.co":
        raise ValueError("Only the authorized test project is allowed")
    publishable = os.environ["SUPABASE_PUBLISHABLE_KEY"]
    adb = shutil.which("adb") or str(Path("D:/AndroidSDK/platform-tools/adb.exe"))
    device = Device(adb)
    db = get_admin_client()
    report = {"stage": "GD9B-dot-1", "check": "TOTP super_admin trong app Android",
              "checked_at": datetime.now(timezone.utc).isoformat(),
              "environment": "Emulator + FastAPI loopback (ADMIN_REQUIRE_MFA=true) + Supabase test",
              "steps": [], "passed": False}
    uid = None
    process = None

    def step(name, **extra):
        report["steps"].append({"step": name, "passed": True, **extra})

    try:
        email = f"gd9b-mfa-{uuid.uuid4().hex[:10]}@nutrisnap.test"
        password = "Gd9b" + secrets.token_hex(12) + "Aa1"
        uid = db.auth.admin.create_user({"email": email, "password": password, "email_confirm": True,
                                         "user_metadata": {"accepted_terms": "true"}}).user.id
        # Hồ sơ tổng hợp đủ trường để app vào thẳng MainShell, không qua màn thiết lập hồ sơ.
        db.table("profiles").update({"display_name": "GD9B MFA", "gender": "male", "birth_date": "1990-01-01",
                                     "height_cm": 170, "weight_kg": 65, "activity_level": "light"}).eq("id", uid).execute()
        db.table("goals").insert({"user_id": uid, "goal_type": "maintain", "daily_kcal": 2000}).execute()
        # Trigger chỉ cho đổi vai trò qua RPC có actor; dùng một super_admin sẵn có của project test.
        actor = (db.table("profiles").select("id").eq("role", "super_admin").eq("is_locked", False)
                 .neq("id", uid).limit(1).execute().data[0]["id"])
        admin_service.rpc(actor, "users.role", {"id": uid, "role": "super_admin",
                                                "reason": "Fixture nghiệm thu TOTP Android GĐ9B"})
        sb = settings.supabase_url
        with httpx.Client(timeout=90) as client:
            h = {"apikey": publishable}
            session = client.post(f"{sb}/auth/v1/token?grant_type=password", headers=h,
                                  json={"email": email, "password": password}).json()
            ah = {**h, "Authorization": "Bearer " + session["access_token"]}
            factor = client.post(f"{sb}/auth/v1/factors", headers=ah,
                                 json={"factor_type": "totp", "friendly_name": "GD9B Android"}).json()
            secret = factor["totp"]["secret"]
            challenge = client.post(f"{sb}/auth/v1/factors/{factor['id']}/challenge", headers=ah).json()
            enrolled_step = int(time.time()) // 30
            assert client.post(f"{sb}/auth/v1/factors/{factor['id']}/verify", headers=ah,
                               json={"challenge_id": challenge["id"],
                                     "code": totp(secret, enrolled_step)}).status_code == 200
            # Đăng xuất phiên dùng để đăng ký; app phải tự đăng nhập bằng mật khẩu.
            client.post(f"{sb}/auth/v1/logout", headers=ah)
            step("fixture_super_admin_totp_enrolled")

            with socket.socket() as sock:
                sock.bind(("127.0.0.1", 0))
                port = sock.getsockname()[1]
            base = f"http://127.0.0.1:{port}"
            (BACKEND / ".tools").mkdir(exist_ok=True)
            api_log = open(BACKEND / ".tools/gd9b_mfa_api.log", "w", encoding="utf-8")
            process = subprocess.Popen([sys.executable, "-m", "uvicorn", "app.main:app", "--host", "127.0.0.1",
                                        "--port", str(port), *([] if args.access_log else ["--no-access-log"])], cwd=BACKEND,
                                       env={**os.environ, "ADMIN_REQUIRE_MFA": "true", "PYTHONUNBUFFERED": "1"},
                                       stdout=api_log, stderr=api_log,
                                       creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0))
            device.wait(lambda: _health(client, base), 60, "local_api")

        if not args.skip_build:
            build = subprocess.run(["cmd.exe", "/c", str(ROOT / "gradlew.bat"), "assembleDebug",
                                    "-PnutrisnapDebugBaseUrl=http://127.0.0.1:8000/", "--console=plain"],
                                   cwd=ROOT, capture_output=True, text=True, encoding="utf-8", errors="replace",
                                   timeout=900, env={**os.environ,
                                       "ORG_GRADLE_PROJECT_nutrisnapDebugSupabaseUrl": sb,
                                       "ORG_GRADLE_PROJECT_nutrisnapDebugSupabasePublishableKey": publishable})
            if build.returncode:
                (BACKEND / ".tools").mkdir(exist_ok=True)
                (BACKEND / ".tools/gd9b_mfa_build.log").write_text(build.stdout + build.stderr, encoding="utf-8")
            assert build.returncode == 0, "build_failed"
        subprocess.run([adb, "install", "-r", str(ROOT / "app/build/outputs/apk/debug/app-debug.apk")],
                       capture_output=True, check=True)
        subprocess.run([adb, "reverse", "tcp:8000", f"tcp:{port}"], capture_output=True, check=True)
        device.sh("pm", "clear", PKG)
        subprocess.run([adb, "logcat", "-c"], capture_output=True, check=False)
        device.sh("monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
        step("apk_test_build_installed")

        device.type_into("etEmail", email)
        device.type_into("etPassword", password)
        device.sh("input", "keyevent", "111")   # đóng bàn phím
        device.tap(device.wait(lambda: device.find("btnLogin"), label="btnLogin"))
        device.tap(device.wait(lambda: device.find("nav_profile"), 120, "logged_in"))
        step("password_login_aal1")

        admin_item = device.wait(lambda: device.find("btnMeAdmin"), 120, "admin_item_for_mfa_required")
        device.tap(admin_item)
        device.wait(lambda: (n := device.find("mfaVerify")) is not None and n.get("enabled") == "true",
                    90, "mfa_ready")
        assert "AdminMfaActivity" in device.top_activity()
        assert device.find(text="Nhật ký hệ thống") is None
        step("profile_admin_opens_totp_screen_without_admin_data")

        current = int(time.time()) // 30
        wrong = next(c for c in ("000000", "111111", "222222")
                     if c not in {totp(secret, current + d) for d in (-1, 0, 1)})
        device.type_into("mfaCode", wrong)
        device.tap(device.find("mfaVerify"))
        msg = device.wait(lambda: device.find(text="Mã không đúng"), 60, "wrong_code_message")
        assert msg is not None and "AdminMfaActivity" in device.top_activity()
        assert not (device.find("mfaCode").get("text") or "").isdigit()
        step("wrong_code_rejected_and_cleared")

        device.tap(device.wait(lambda: (n := device.find("mfaResend")) is not None and n.get("enabled") == "true"
                               and n, 60, "resend_enabled"))
        device.wait(lambda: device.find(text="Đã tạo phiên xác thực mới"), 60, "new_challenge")
        step("new_challenge_created")

        # Không dùng lại mã của khung thời gian lúc đăng ký.
        while int(time.time()) // 30 == enrolled_step or 30 - time.time() % 30 < 8:
            time.sleep(1)
        device.type_into("mfaCode", totp(secret, int(time.time()) // 30))
        device.tap(device.find("mfaVerify"))
        # adminContent (LinearLayout) bị uiautomator lược; menu chỉ dựng sau khi /admin/me trả 200.
        device.wait(lambda: device.find(text="Nhật ký hệ thống"), 120, "admin_menu_after_aal2")
        assert "AdminActivity" in device.top_activity()
        labels = [n.get("text") for n in device.nodes()
                  if n.get("text") in ("Tổng quan", "Món ăn", "Người dùng", "Nhật ký hệ thống")]
        step("correct_code_aal2_admin_me_200", admin_menu=sorted(set(labels)))
        report["passed"] = True
    except Exception as error:
        report["error_type"] = type(error).__name__
        report["error_at"] = str(error)[:80] if isinstance(error, (TimeoutError, AssertionError)) else None
        report["top_activity"] = device.top_activity().split("/")[-1]
        # Chỉ thông báo trên màn (không chứa bí mật) để chẩn đoán.
        report["screen_messages"] = [n.get("text") for n in device.nodes()
                                     if n.get("resource-id", "").endswith(("/tvError", "/mfaMessage", "/tvNotice", "/adminGuardStatus"))
                                     and n.get("text")]
        # Chữ đang hiển thị (gồm hộp thoại) trừ email fixture; logcat lỗi đã che chuỗi dạng JWT.
        report["screen_texts"] = sorted({n.get("text") for n in device.nodes()
                                         if n.get("text") and "@" not in n.get("text")
                                         and "EditText" not in (n.get("class") or "")})[:40]   # không lấy ô nhập
        log = subprocess.run([adb, "logcat", "-d", "-v", "brief", "*:W"], capture_output=True, text=True,
                             encoding="utf-8", errors="replace").stdout
        report["app_log_warnings"] = [re.sub(r"eyJ[\w.-]+", "<jwt>", line)[:200] for line in log.splitlines()
                                      if any(k in line for k in ("nutrisnap", "AndroidRuntime", "okhttp"))][-15:]
    finally:
        device.sh("pm", "clear", PKG, check=False)   # không để phiên test trên emulator
        device.sh("rm", "-f", "/sdcard/gd9b_ui.xml", check=False)
        subprocess.run([adb, "reverse", "--remove", "tcp:8000"], capture_output=True, check=False)
        if process:
            process.terminate()
            process.wait(timeout=15)
        if uid:
            try:
                db.auth.admin.delete_user(uid)
                report["fixture_deleted"] = True
            except Exception:
                report["fixture_deleted"] = False
                report["passed"] = False
    target = ROOT / "docs/eval/gd9b_mfa_android_test.json"
    target.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"passed": report["passed"], "report": "docs/eval/" + target.name}))
    return 0 if report["passed"] else 1


def _health(client, base):
    try:
        return client.get(base + "/health").status_code == 200 or None
    except Exception:
        return None


if __name__ == "__main__":
    raise SystemExit(main())
