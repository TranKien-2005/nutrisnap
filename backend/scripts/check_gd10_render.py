"""Nghiệm thu GĐ10 trên backend thật (Render + Supabase production) qua API và UI app.

Dùng một tài khoản tạm tạo bằng luồng đăng ký thường, xóa bằng chính chức năng xóa tài khoản trong app.
Không cần khóa bí mật; không ghi mật khẩu/token/email vào báo cáo.
"""
import json
import os
from datetime import datetime, timezone
from pathlib import Path
import secrets
import shutil
import subprocess
import sys
import time
import uuid

import httpx

BACKEND = Path(__file__).resolve().parents[1]
ROOT = BACKEND.parent
sys.path.insert(0, str(BACKEND))
from scripts.check_gd9b_mfa_android import Device, PKG

BASE = "https://nutrisnap-api-7oc3.onrender.com"
APK = ROOT / "app/build/outputs/apk/debug/app-debug.apk"
REPORT = ROOT / "docs/eval/gd10_render_live.json"


def texts(d):
    return [n.get("text") for n in d.nodes() if n.get("text")]


def main():
    adb = shutil.which("adb") or os.path.expandvars(r"%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe")
    d = Device(adb)
    email = f"gd10-{uuid.uuid4().hex[:10]}@nutrisnap.test"
    password = "Gd10-" + secrets.token_hex(10) + "Aa1"
    report = {"stage": "GD10", "checked_at": datetime.now(timezone.utc).isoformat(), "backend": BASE,
              "environment": "Render + Supabase production; emulator Android", "steps": [], "passed": False}

    def ok(step, **extra):
        report["steps"].append({"step": step, "passed": True, **extra})
        print("OK", step, extra or "", flush=True)

    deleted = False
    client = httpx.Client(base_url=BASE, timeout=120)
    auth = None
    try:
        res = client.post("/auth/register", json={"email": email, "password": password, "accepted_terms": True, "display_name": "GD10 test"})
        assert res.status_code == 201, f"register {res.status_code}"
        res = client.post("/auth/login", json={"email": email, "password": password})
        if res.status_code != 200:
            report["blocked"] = f"login {res.status_code}: có thể project bật xác nhận email"
            raise AssertionError(report["blocked"])
        auth = {"Authorization": "Bearer " + res.json()["access_token"]}
        ok("register_login")
        assert client.put("/me", headers=auth, json={"gender": "male", "birth_date": "1995-01-01", "height_cm": 170, "weight_kg": 65,
                                                     "activity_level": "light"}).status_code == 200
        res = client.put("/me/goal", headers=auth, json={"goal_type": "maintain", "daily_kcal": 2000, "protein_g": 100, "carb_g": 250, "fat_g": 60})
        assert res.status_code == 200, f"goal {res.status_code}"
        res = client.get("/stats/streak", headers=auth)
        assert res.status_code == 200 and res.json()["logged_days"] == 0, f"streak {res.status_code}"
        res = client.post("/meals", headers=auth, json={"meal_type": "lunch", "items": [{"name": "Mon thu GD10", "grams": 100, "manual_kcal": 200}]})
        assert res.status_code == 201, f"meal {res.status_code}"
        streak = client.get("/stats/streak", headers=auth).json()
        assert streak["current_streak"] == 1 and next(b for b in streak["badges"] if b["id"] == "first_meal")["earned"]
        ok("api_streak_after_real_meal", current_streak=streak["current_streak"])
        notes = client.get("/notifications", headers=auth)
        assert notes.status_code == 200 and notes.json()["items"] == []
        ok("api_notifications_empty")
        export = client.get("/me/export", headers=auth)
        assert export.status_code == 200 and "Mon thu GD10" in export.text and "attachment" in export.headers["content-disposition"]
        assert export.json()["custom_foods"] == [], "file xuất lẫn món chung"
        ok("api_export_contains_meal_only_own_foods", bytes=len(export.content))

        subprocess.run([adb, "install", "-r", str(APK)], capture_output=True, check=True)
        d.sh("pm", "clear", PKG)
        d.sh("monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
        d.type_into("etEmail", email)
        d.type_into("etPassword", password)
        d.sh("input", "keyevent", "111")
        time.sleep(1)
        d.tap(d.wait(lambda: d.find("btnLogin"), 30, "btnLogin"))
        d.wait(lambda: d.find("nav_profile"), 180, "logged_in")
        ok("ui_login_render")
        d.tap(d.find("nav_profile"))
        d.tap(d.wait(lambda: d.find("btnMeBadges"), 60, "btnMeBadges"))
        d.wait(lambda: any("1" in t and ("streak" in t.lower() or "chuỗi" in t.lower()) for t in texts(d)), 120, "streak_text")
        assert any(t in ("Earned", "Đã đạt") for t in texts(d)), "không thấy huy hiệu đã đạt"
        ok("ui_badges_real_data", shown=[t for t in texts(d) if "streak" in t.lower() or "chuỗi" in t.lower()][:1])
        d.sh("input", "keyevent", "4")
        d.tap(d.wait(lambda: d.find("btnMeNotifications"), 30, "btnMeNotifications"))
        d.wait(lambda: any(t in ("No notifications yet", "Chưa có thông báo") for t in texts(d)), 120, "notifications_empty")
        ok("ui_notifications_real_data")
        d.sh("input", "keyevent", "4")
        d.tap(d.wait(lambda: d.find("btnMeSettings"), 30, "btnMeSettings"))
        d.tap(d.wait(lambda: d.find("chipThemeDark"), 30, "chipThemeDark"))
        time.sleep(3)
        assert "Night mode: yes" in d.sh("cmd", "uimode", "night", check=False) or d.find("chipThemeDark") is not None
        d.tap(d.wait(lambda: d.find("chipThemeSystem"), 30, "chipThemeSystem"))
        time.sleep(3)
        ok("ui_settings_theme_switch_no_crash")

        def delete_button():
            for _ in range(6):
                found = d.find("btnSettingsDelete")
                if found is not None:
                    return found
                d.sh("input", "swipe", "540", "1800", "540", "700", "300")
                time.sleep(1)
            raise TimeoutError("btnSettingsDelete")

        def submit(value):
            field = d.wait(lambda: next((n for n in d.nodes() if "EditText" in (n.get("class") or "")), None), 30, "password_field")
            d.tap(field)
            d.sh("input", "text", value)
            time.sleep(1)
            d.tap(next(n for n in d.nodes() if n.get("resource-id") == "android:id/button1"))

        d.tap(delete_button())
        submit("SaiMatKhau-1Aa")
        time.sleep(15)
        assert client.get("/me", headers=auth).status_code == 200, "sai mật khẩu mà tài khoản mất"
        ok("ui_delete_wrong_password_keeps_account")
        d.tap(delete_button())
        submit(password)
        d.wait(lambda: d.find("etEmail"), 120, "login_after_delete")
        again = client.post("/auth/login", json={"email": email, "password": password})
        assert again.status_code != 200, "tài khoản vẫn đăng nhập được"
        deleted = True
        ok("ui_delete_account_removes_login", login_status=again.status_code)
        report["passed"] = True
    except Exception as error:
        report["error"] = {"type": type(error).__name__, "message": str(error).replace(email, "<email>").replace(password, "<password>")[:300]}
        report["activity"] = d.top_activity().split("/")[-1]
        report["screen"] = [t.replace(email, "<email>") for t in texts(d)][:25]
        print("FAIL", report["error"], report["activity"], report["screen"], flush=True)
    finally:
        if auth and not deleted:
            res = client.request("DELETE", "/me", headers=auth, json={"password": password})
            report["cleanup_status"] = res.status_code
            print("cleanup", res.status_code, flush=True)
        d.sh("pm", "clear", PKG, check=False)
        d.sh("rm", "-f", "/sdcard/gd9b_ui.xml", check=False)
    REPORT.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print("passed", report["passed"], flush=True)
    return 0 if report["passed"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
