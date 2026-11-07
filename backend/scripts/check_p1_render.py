"""Kiểm thử Phần 1 (khung chụp ở tab Hôm nay) trên backend thật (Render + Supabase production) qua UI app.

Dùng một tài khoản tạm tạo bằng luồng đăng ký thường, xóa bằng DELETE /me khi xong (kể cả khi lỗi giữa chừng).
Không cần khóa bí mật; không ghi email / mật khẩu / token vào báo cáo.

Chạy (trong thư mục backend, máy ảo đang mở, đã build app-debug.apk):
    .venv\\Scripts\\python scripts\\check_p1_render.py --photo D:\\anh\\pho.jpg
"""
import argparse
import json
import os
import re
import secrets
import shutil
import subprocess
import sys
import time
import uuid
from datetime import datetime, timezone
from pathlib import Path

import httpx

BACKEND = Path(__file__).resolve().parents[1]
ROOT = BACKEND.parent
sys.path.insert(0, str(BACKEND))
from scripts.check_gd9b_mfa_android import Device, PKG  # noqa: E402

BASE = "https://nutrisnap-api-7oc3.onrender.com"
APK = ROOT / "app/build/outputs/apk/debug/app-debug.apk"
REPORT = ROOT / "docs/eval/p1_render_live.json"
SHOTS = ROOT / "docs/images/p1"
DEVICE_PHOTO = "/sdcard/Pictures/p1_test_food.jpg"
ALLOW = "com.android.permissioncontroller:id/permission_allow_foreground_only_button"


def visible(d, rid):
    return d.find(rid) is not None


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--photo", type=Path, required=True, help="Ảnh món ăn thật để chọn từ thư viện")
    args = parser.parse_args()
    adb = shutil.which("adb") or os.path.expandvars(r"%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe")
    d = Device(adb)
    SHOTS.mkdir(parents=True, exist_ok=True)
    email = f"p1-{uuid.uuid4().hex[:10]}@nutrisnap.test"
    password = "P1-" + secrets.token_hex(10) + "Aa1"
    report = {"stage": "Phan 1 - khung chup", "checked_at": datetime.now(timezone.utc).isoformat(), "backend": BASE,
              "environment": "Render + Supabase production; emulator Android (Pixel 8, camera virtualscene)",
              "steps": [], "passed": False}

    def ok(step, **extra):
        report["steps"].append({"step": step, "passed": True, **extra})
        print("OK", step, extra or "", flush=True)

    def shot(name):
        with open(SHOTS / f"{name}.png", "wb") as f:
            f.write(subprocess.run([adb, "exec-out", "screencap", "-p"], capture_output=True, check=True).stdout)

    def text_of(rid):
        n = d.find(rid)
        return n.get("text") if n is not None else None

    client = httpx.Client(base_url=BASE, timeout=180)
    auth = None
    try:
        res = client.post("/auth/register", json={"email": email, "password": password, "accepted_terms": True,
                                                  "display_name": "P1 test"})
        assert res.status_code == 201, f"register {res.status_code}"
        res = client.post("/auth/login", json={"email": email, "password": password})
        assert res.status_code == 200, f"login {res.status_code}"
        auth = {"Authorization": "Bearer " + res.json()["access_token"]}
        assert client.put("/me", headers=auth, json={"gender": "male", "birth_date": "1995-01-01", "height_cm": 170,
                                                     "weight_kg": 65, "activity_level": "light"}).status_code == 200
        assert client.put("/me/goal", headers=auth, json={"goal_type": "maintain", "daily_kcal": 2000, "protein_g": 100,
                                                          "carb_g": 250, "fat_g": 60}).status_code == 200
        version = client.get("/ai/consent", headers=auth).json()["required_version"]
        assert client.post("/ai/consent", headers=auth, json={"version": version}).json()["accepted"]
        ok("api_account_goal_consent")

        subprocess.run([adb, "install", "-r", str(APK)], capture_output=True, check=True)
        d.sh("pm", "clear", PKG)                     # quyền camera về "chưa cấp"
        subprocess.run([adb, "push", str(args.photo), DEVICE_PHOTO], capture_output=True, check=True)
        d.sh("am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE", "-d", "file://" + DEVICE_PHOTO, check=False)
        d.sh("monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
        d.type_into("etEmail", email)
        d.type_into("etPassword", password)
        d.tap(d.wait(lambda: d.find("btnLogin"), 30, "login_button"))
        d.wait(lambda: d.find("btnSnapEnable"), 180, "snap_panel_off")
        tabs = [rid for rid in ("nav_home", "nav_diary", "nav_stats", "nav_profile") if visible(d, rid)]
        assert tabs == ["nav_home", "nav_diary", "nav_profile"], f"tabs {tabs}"
        ok("home_opens_with_snap_panel_and_3_tabs", tabs=tabs)
        shot("01_chua_cap_quyen")

        d.tap(d.find("btnSnapEnable"))
        allow = d.wait(lambda: next((n for n in d.nodes() if n.get("resource-id") == ALLOW), None), 30, "permission_dialog")
        d.tap(allow)
        d.wait(lambda: d.find("btnSnapShutter") is not None and d.find("btnSnapEnable") is None, 30, "camera_on")
        time.sleep(3)
        cam = d.sh("dumpsys", "media.camera", check=False)
        ok("permission_granted_camera_live", camera_client_open=("Client PID" in cam or "PID:" in cam))
        shot("02_camera_truc_tiep")

        # Tab khác: camera phải tắt (WindowManager ghi "Camera N is closed for package")
        subprocess.run([adb, "logcat", "-c"], check=False)
        d.tap(d.wait(lambda: d.find("nav_diary"), 10, "tab_diary"))
        closed = d.wait(lambda: "is closed for package: " + PKG in subprocess.run(
            [adb, "logcat", "-d", "-s", "WindowManager"], capture_output=True, text=True, errors="replace").stdout or None, 20, "camera_closed")
        d.tap(d.wait(lambda: d.find("nav_home"), 10, "tab_home"))
        ok("other_tab_releases_camera", closed=bool(closed))

        # Chụp bằng camera ảo (cảnh phòng, không phải đồ ăn): luồng chụp -> nhận diện -> báo không thấy món
        shutter = d.wait(lambda: next((n for n in d.nodes() if n.get("resource-id") == f"{PKG}:id/btnSnapShutter"
                                       and n.get("enabled") == "true"), None), 30, "shutter_ready")
        subprocess.run([adb, "logcat", "-c"], check=False)
        d.tap(shutter)
        time.sleep(2)
        shot("03_dang_nhan_dien")                  # vạch quét chạy liên tục nên uiautomator chờ mãi: đọc log thay vì đọc UI
        def recognized():
            log = subprocess.run([adb, "logcat", "-d", "-s", "okhttp.OkHttpClient"], capture_output=True, text=True,
                                 errors="replace").stdout
            m = re.search(r"<-- (\d{3}) \S+/ai/recognize \((\d+)ms", log)
            return (int(m.group(1)), int(m.group(2))) if m else None
        status, ms = d.wait(recognized, 240, "recognize_request")
        time.sleep(2)
        outcome = d.wait(lambda: ("result" if d.find("cardSnapResult") else "error" if d.find("cardSnapError")
                                  else "not_food" if d.find("btnSnapShutter") and not d.find("layoutSnapLoading") else None),
                         240, "camera_outcome")
        shot("04_ket_qua_camera_ao")
        if outcome == "result":
            d.tap(d.find("btnSnapRetake"))
        elif outcome == "error":
            report["camera_error"] = text_of("tvSnapError")
            d.tap(d.find("btnSnapErrorRetake"))
        ok("camera_capture_recognize", http=status, ms=ms, outcome=outcome)
        d.wait(lambda: d.find("btnSnapShutter"), 30, "camera_again")

        # Chọn ảnh món thật từ thư viện -> thẻ kết quả
        d.tap(d.find("btnSnapGallery"))
        time.sleep(4)
        photo = d.wait(lambda: next((n for n in d.nodes() if "Photo" in (n.get("content-desc") or "")
                                     or "Ảnh" in (n.get("content-desc") or "")), None), 30, "picker_photo")
        d.tap(photo)
        d.wait(lambda: d.find("cardSnapResult") or d.find("cardSnapError"), 240, "gallery_result")
        assert d.find("cardSnapResult"), "gallery error: " + str(text_of("tvSnapError"))
        time.sleep(1)
        items = [n.get("text") for n in d.nodes() if n.get("resource-id") == f"{PKG}:id/tvSnapFoodName"]
        kcal, action = text_of("tvSnapKcal"), text_of("btnSnapSave")
        quick = visible(d, "btnSnapEdit")          # nút Sửa chỉ có khi được lưu nhanh
        ok("gallery_result_card", kcal=kcal, items=items, primary=action, quick_save=quick)
        shot("05_the_ket_qua")

        # Xoay màn hình khi thẻ đang hiện: thẻ còn nguyên
        d.sh("settings", "put", "system", "accelerometer_rotation", "0")
        d.sh("settings", "put", "system", "user_rotation", "1")
        time.sleep(4)
        d.sh("settings", "put", "system", "user_rotation", "0")
        time.sleep(4)
        d.wait(lambda: d.find("cardSnapResult"), 20, "card_after_rotation")
        assert text_of("tvSnapKcal") == kcal
        ok("result_survives_rotation")

        if quick:
            d.tap(d.find("btnSnapSave"))
            saved = d.wait(lambda: d.find("snackbar_text"), 60, "saved_snackbar")
            ok("quick_save", snackbar=saved.get("text"))
            time.sleep(1)
            shot("06_da_luu")
            today = client.get("/meals", headers=auth, params={"date": datetime.now().strftime("%Y-%m-%d")}).json()
            assert today["total"] == 1, f"meals {today['total']}"
            meal = today["meals"][0]
            ok("api_meal_saved", source=meal["source"], has_image=bool(meal["image_path"]), items=len(meal["items"]),
               kcal=meal["total_kcal"])
            d.tap(d.wait(lambda: d.find("snackbar_action"), 10, "undo"))
            time.sleep(4)
            left = d.wait(lambda: client.get("/meals", headers=auth, params={"date": datetime.now().strftime("%Y-%m-%d")}).json()["total"] == 0 or None, 60, "undo_api")
            assert left
            ok("undo_deletes_meal")
        else:
            d.tap(d.find("btnSnapSave"))             # "Hoàn tất": món thiếu số liệu -> màn chỉnh sửa
            d.wait(lambda: "RecognizeResultActivity" in d.top_activity(), 30, "editor")
            shot("06_man_chinh_sua")
            ok("missing_data_opens_editor")
            d.sh("input", "keyevent", "KEYCODE_BACK")
            time.sleep(2)
            discard = next((n for n in d.nodes() if n.get("resource-id") == "android:id/button1"), None)
            if discard is not None:
                d.tap(discard)

        # Thống kê chuyển vào tab Hồ sơ
        d.tap(d.wait(lambda: d.find("nav_profile"), 20, "tab_profile"))
        d.tap(d.wait(lambda: d.find("btnMeStats"), 20, "me_stats"))
        d.wait(lambda: "StatsActivity" in d.top_activity(), 20, "stats_screen")
        time.sleep(3)
        shot("07_thong_ke_tu_ho_so")
        ok("stats_from_profile")
        d.sh("input", "keyevent", "KEYCODE_BACK")
        report["passed"] = True
    except Exception as error:  # ghi lỗi (đã che thông tin tài khoản) rồi vẫn dọn tài khoản
        report["error"] = {"type": type(error).__name__,
                           "message": str(error).replace(email, "<email>").replace(password, "<password>")[:300]}
        print("FAIL", report["error"], flush=True)
        try:
            shot("loi")
        except Exception:
            pass
    finally:
        d.sh("settings", "put", "system", "user_rotation", "0", check=False)
        d.sh("rm", "-f", DEVICE_PHOTO, check=False)
        if auth:
            res = client.request("DELETE", "/me", headers=auth, json={"password": password})
            report["cleanup_delete_account"] = res.status_code
        REPORT.write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
        print("REPORT", REPORT, "passed =", report["passed"], flush=True)
    return 0 if report["passed"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
