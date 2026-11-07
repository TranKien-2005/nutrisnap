"""GĐ12: bấm thật trên app nối Render + Supabase production, gồm cả 6 màn quản trị Đợt 2 với TOTP tự sinh.

Dùng super_admin và user tạm; khóa secret trong backend/.env chỉ để tạo, cấp vai trò, dọn dữ liệu.
Cuối lượt đọc logcat để phát hiện crash của app. Báo cáo không chứa mật khẩu, token, email.
"""
import json
import os
from datetime import datetime, timezone
from pathlib import Path
import re
import secrets
import shutil
import subprocess
import sys
import time
import uuid

from dotenv import dotenv_values
import httpx

BACKEND = Path(__file__).resolve().parents[1]
ROOT = BACKEND.parent
sys.path.insert(0, str(BACKEND))
from scripts.check_gd12_render import BASE, PROD_REF, totp
from scripts.check_gd9b_mfa_android import Device as BaseDevice, PKG

APK = ROOT / "app/build/outputs/apk/debug/app-debug.apk"
REPORT = ROOT / "docs/eval/gd12_render_ui.json"
PHOTO = Path(os.environ.get("GD12_FOOD_PHOTO", ""))
ERROR_WORDS = ("Kết nối bị gián đoạn", "Không kết nối được", "Không thực hiện được", "isn't responding", "has stopped", "Không tải được")


class Device(BaseDevice):
    def nodes(self):
        self.sh("rm", "-f", "/sdcard/gd9b_ui.xml", check=False)
        return super().nodes()

    def texts(self):
        return [n.get("text") for n in self.nodes() if n.get("text")]

    def any_text(self, *values):
        for n in self.nodes():
            if any(v in (n.get("text") or "") for v in values):
                return n
        return None

    def exact(self, value):
        return next((n for n in self.nodes() if n.get("text") == value), None)

    def raw(self, rid):
        return next((n for n in self.nodes() if n.get("resource-id") == rid), None)

    def swipe(self, up=True):
        pair = ("1700", "800") if up else ("800", "1700")
        self.sh("input", "swipe", "540", pair[0], "540", pair[1], "300")
        time.sleep(1)

    def seek(self, finder, label, turns=8):
        for _ in range(turns):
            found = finder()
            if found is not None:
                return found
            self.swipe()
        raise TimeoutError("seek:" + label)

    def back(self):
        self.sh("input", "keyevent", "4")
        time.sleep(2)

    def type_text(self, node, value):
        assert re.fullmatch(r"[A-Za-z0-9.\- ]+", value)
        self.tap(node)
        time.sleep(.5)
        self.sh("input", "text", "'" + value.replace(" ", "%s") + "'")
        time.sleep(1)

    def hide_keyboard(self):
        if "mInputShown=true" in self.sh("dumpsys", "input_method", check=False):
            self.sh("input", "keyevent", "111")
            time.sleep(.5)


def first(*nodes):
    """Phần tử XML không có con có giá trị False, nên không dùng `or` để chọn node."""
    return next((n for n in nodes if n is not None), None)


def main():
    env = dotenv_values(BACKEND / ".env")
    assert PROD_REF in env["SUPABASE_URL"]
    for name in ("SUPABASE_URL", "SUPABASE_PUBLISHABLE_KEY", "SUPABASE_SECRET_KEY", "SUPABASE_JWT_SECRET", "GEMINI_API_KEY", "GEMINI_MODEL"):
        if env.get(name):
            os.environ[name] = env[name]
    from app.core.supabase_client import get_admin_client
    from app.services import admin_service
    db = get_admin_client()
    adb = shutil.which("adb") or os.path.expandvars(r"%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe")
    d = Device(adb)
    http = httpx.Client(base_url=BASE, timeout=240)
    tag = uuid.uuid4().hex[:8]
    people, foods = {}, []
    report = {"stage": "GD12-1-UI", "checked_at": datetime.now(timezone.utc).isoformat(), "backend": BASE, "run": tag,
              "environment": "APK trỏ Render trên emulator Android " + d.sh("getprop", "ro.build.version.release").strip(), "steps": []}
    root = db.table("profiles").select("id").eq("role", "super_admin").eq("is_locked", False).limit(1).execute().data[0]["id"]

    def scrub(text):
        for p in people.values():
            text = str(text).replace(p["email"], "<email>").replace(p["password"], "<password>")
        return str(text)[:300]

    def run(name, action):
        """Mỗi bước độc lập: lỗi được ghi kèm màn hình rồi tiếp tục bước sau."""
        try:
            extra = action() or {}
            shown = d.texts()
            bad = [t for t in shown if any(w in t for w in ERROR_WORDS)]
            if bad:
                raise AssertionError("màn hình báo lỗi: " + scrub(bad[0]))
            report["steps"].append({"step": name, "passed": True, **extra})
            print("OK  ", name, extra or "", flush=True)
        except Exception as error:
            item = {"step": name, "passed": False, "error": f"{type(error).__name__}: {scrub(error)}",
                    "activity": d.top_activity().split("/")[-1], "screen": [scrub(t) for t in d.texts()][:18]}
            report["steps"].append(item)
            print("FAIL", name, item["error"], item["activity"], item["screen"], flush=True)

    def make(label, role="user"):
        email, password = f"gd12-{tag}-{label}@nutrisnap.test", "Gd12-" + secrets.token_hex(10) + "Aa1"
        uid = db.auth.admin.create_user({"email": email, "password": password, "email_confirm": True,
                                         "user_metadata": {"accepted_terms": "true", "display_name": "GD12 " + label}}).user.id
        people[label] = {"id": uid, "email": email, "password": password, "role": role}
        db.table("profiles").update({"gender": "male", "birth_date": "1995-01-01", "height_cm": 170, "weight_kg": 65, "activity_level": "light"}).eq("id", uid).execute()
        db.table("goals").insert({"user_id": uid, "goal_type": "maintain", "daily_kcal": 2000, "protein_g": 100, "carb_g": 250, "fat_g": 60, "water_ml": 2000}).execute()
        if role != "user":
            admin_service.rpc(root, "users.role", {"id": uid, "role": role, "reason": "Tài khoản tạm kiểm thử GĐ12, Claude tạo theo yêu cầu sinh viên"})
        res = http.post("/auth/login", json={"email": email, "password": password})
        assert res.status_code == 200, f"login {res.status_code}"
        people[label]["token"] = res.json()["access_token"]

    def auth(label):
        return {"Authorization": "Bearer " + people[label]["token"]}

    def open_app(label):
        d.sh("pm", "clear", PKG)
        d.sh("monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
        d.type_into("etEmail", people[label]["email"])
        d.type_into("etPassword", people[label]["password"])
        d.hide_keyboard()
        d.tap(d.wait(lambda: d.find("btnLogin"), 30, "btnLogin"))
        d.wait(lambda: d.find("nav_profile"), 180, "logged_in")

    def me_button(rid):
        d.tap(d.wait(lambda: d.find("nav_profile"), 30, "nav_profile"))
        time.sleep(1)
        d.tap(d.seek(lambda: d.find(rid), rid))

    def after_screen():
        d.back()
        d.wait(lambda: d.find("nav_profile"), 30, "back_main")

    try:
        subprocess.run([adb, "install", "-r", str(APK)], capture_output=True, check=True)
        subprocess.run([adb, "logcat", "-c"], capture_output=True, check=False)
        make("user"); make("super", "super_admin")
        print("accounts ready", flush=True)
        # Dữ liệu thật cho người dùng.
        marker = f"Mon GD12 {tag}"
        res = http.post("/meals", headers=auth("user"), json={"meal_type": "lunch", "items": [{"name": marker, "grams": 200, "manual_kcal": 400, "manual_protein": 20, "manual_carb": 50, "manual_fat": 10}]})
        assert res.status_code == 201
        version = http.post("/chat", headers=auth("user"), json={"message": "Xin chao"}).json()["error"]["details"]["required_version"]
        for label, kcal in (("duyet", 120), ("tuchoi", 130)):
            res = http.post("/foods/suggest", headers=auth("user"), json={"food": {"name_vi": f"De xuat {label} {tag}", "serving_g": 100, "kcal": kcal, "protein": 5, "carb": 15, "fat": 4}, "source_ref": "GD12"})
            assert res.status_code == 201
        # Phản hồi nhận diện có ảnh thật, để thử nút Xem ảnh.
        db.table("profiles").update({"share_images_for_training": True}).eq("id", people["user"]["id"]).execute()
        if PHOTO.is_file():
            http.post("/ai/consent", headers=auth("user"), json={"version": version})
            photo = http.post("/ai/recognize", headers=auth("user"), files={"image": ("food.jpg", PHOTO.read_bytes(), "image/jpeg")}, data={"meal_type": "lunch"}).json()
            if photo.get("is_food"):
                http.post("/meals", headers=auth("user"), json={"meal_type": "dinner", "image_path": photo["image_path"], "ai_request_id": photo["ai_request_id"],
                          "items": [{"name": f"Mon sua {tag}", "grams": 300, "manual_kcal": 400, "ai_label": f"NhanAI{tag}", "ai_confidence": .5}]})
            http.delete("/ai/consent", headers=auth("user"))

        # ---------- Người dùng ----------
        run("user.login", lambda: open_app("user"))
        def home():
            d.tap(d.find("nav_home")); d.wait(lambda: d.find("tvGreeting"), 60, "home")
            assert d.seek(lambda: d.any_text("GD12", marker), "home_content", 3) is not None
        run("user.home", home)
        def diary():
            d.tap(d.find("nav_diary")); d.wait(lambda: d.any_text(marker, "400"), 60, "diary_meal")
        run("user.diary_shows_meal", diary)
        def stats():
            me_button("btnMeStats"); time.sleep(5)      # Phần 1: Thống kê mở từ tab Hồ sơ, không còn tab riêng
            assert "StatsActivity" in d.top_activity()
        run("user.stats", stats)
        for rid, name in (("btnMeWater", "water"), ("btnMeWeight", "weight"), ("btnMeFoods", "my_foods"), ("btnMeBadges", "badges"), ("btnMeNotifications", "notifications"), ("btnMeSettings", "settings"), ("btnMeProfile", "profile")):
            def open_screen(rid=rid):
                me_button(rid); time.sleep(5)
                assert PKG in d.top_activity()
            run("user." + name, open_screen)
            after_screen()
        def assistant():
            me_button("btnMeAi")
            d.tap(d.wait(lambda: first(d.find("btnAiConsent"), d.find("btnConsentAccept")), 60, "ai_gate"))
            time.sleep(4)
            agree = d.wait(lambda: d.raw("android:id/button1"), 60, "policy_dialog")
            d.tap(agree)
            time.sleep(6)
            consent = http.get("/ai/consent", headers=auth("user")).json()
            assert consent.get("accepted") is True, "chưa ghi nhận đồng ý"
        run("user.ai_consent_accept_ui", assistant)
        def chat():
            field = d.wait(lambda: next((n for n in d.nodes() if "EditText" in (n.get("class") or "")), None), 30, "chat_input")
            d.type_text(field, "Toi nen an gi de du protein")
            d.hide_keyboard()
            send = d.wait(lambda: first(d.exact("Send"), d.exact("Gửi"), next((n for n in d.nodes() if (n.get("content-desc") or "") in ("Send", "Gửi")), None)), 30, "send")
            d.tap(send)
            def replied():
                rows = http.get("/chat/history", headers=auth("user")).json().get("messages", [])
                return next((m for m in rows if m.get("role") == "assistant"), None)
            answer = d.wait(replied, 120, "chat_reply")
            head = answer["content"][:25]
            d.wait(lambda: d.any_text(head), 30, "reply_on_screen")
            return {"reply_chars": len(answer["content"])}
        run("user.chat_real_gemini_ui", chat)
        d.back(); d.sh("monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1"); time.sleep(3)

        # ---------- Quản trị với TOTP ----------
        sb, key = env["SUPABASE_URL"], env["SUPABASE_PUBLISHABLE_KEY"]
        factor = httpx.post(f"{sb}/auth/v1/factors", headers={"apikey": key, **auth("super")}, json={"factor_type": "totp", "friendly_name": "GD12 " + tag}, timeout=60).json()
        secret = factor["totp"]["secret"]
        challenge = httpx.post(f"{sb}/auth/v1/factors/{factor['id']}/challenge", headers={"apikey": key, **auth("super")}, timeout=60).json()
        verify = httpx.post(f"{sb}/auth/v1/factors/{factor['id']}/verify", headers={"apikey": key, **auth("super")}, timeout=60, json={"challenge_id": challenge["id"], "code": totp(secret)})
        assert verify.status_code == 200, "enroll"
        time.sleep(31)  # Supabase không nhận lại cùng mã trong một chu kỳ.

        def admin_login():
            open_app("super")
            me_button("btnMeAdmin")
            d.wait(lambda: (n := d.find("mfaVerify")) is not None and n.get("enabled") == "true", 90, "mfa_ready")
            d.type_into("mfaCode", totp(secret))
            d.tap(d.find("mfaVerify"))
            d.wait(lambda: d.exact("Tổng quan"), 120, "admin_dashboard")
            assert "AdminActivity" in d.top_activity()
        run("admin.totp_login", admin_login)
        def tabs():
            shown = [t for t in ("Tổng quan", "Món ăn", "Người dùng", "Nhật ký", "Thêm") if d.exact(t) is not None]
            assert len(shown) == 5, shown
            return {"tabs": shown}
        run("admin.five_tabs", tabs)
        for label in ("Món ăn", "Người dùng", "Nhật ký", "Tổng quan"):
            def tab(label=label):
                d.tap(d.wait(lambda: d.exact(label), 30, label)); time.sleep(5)
                assert "AdminActivity" in d.top_activity()
            run("admin.tab_" + label, tab)

        def more(section):
            d.tap(d.wait(lambda: d.exact("Thêm"), 30, "more_tab")); time.sleep(1)
            d.tap(d.wait(lambda: d.exact(section), 30, section))
            time.sleep(5)
            assert "AdminSectionActivity" in d.top_activity()

        def leave():
            d.back()
            d.wait(lambda: "AdminActivity" in d.top_activity(), 30, "back_admin")

        def field_after(label):
            nodes = d.nodes()
            return next(n for n in nodes if "EditText" in (n.get("class") or "") and label in (n.get("hint") or "") + (n.get("text") or ""))

        # A05: duyệt có nhãn dị ứng, từ chối cần lý do.
        approve_code = f"gd12-{tag}-ui"
        foods.append(approve_code)
        def reject():
            more("Duyệt món đề xuất")
            target = d.seek(lambda: d.any_text(f"De xuat tuchoi {tag}"), "suggestion")
            buttons = [n for n in d.nodes() if n.get("text") == "Từ chối"]
            below = [b for b in buttons if int(re.findall(r"\d+", b.get("bounds"))[1]) > int(re.findall(r"\d+", target.get("bounds"))[1])]
            d.tap(below[0])
            box = d.wait(lambda: next((n for n in d.nodes() if "EditText" in (n.get("class") or "")), None), 30, "reason")
            d.type_text(box, "Chua co nguon so lieu")
            d.hide_keyboard()
            d.tap(d.raw("android:id/button1"))
            d.wait(lambda: db.table("foods").select("status").eq("name_vi", f"De xuat tuchoi {tag}").execute().data[0]["status"] == "rejected", 60, "rejected_db")
        run("dot2.suggestion_reject_ui", reject)
        def approve():
            time.sleep(3)
            target = d.seek(lambda: d.any_text(f"De xuat duyet {tag}"), "suggestion")
            buttons = [n for n in d.nodes() if n.get("text") == "Duyệt"]
            below = [b for b in buttons if int(re.findall(r"\d+", b.get("bounds"))[1]) > int(re.findall(r"\d+", target.get("bounds"))[1])]
            d.tap(below[0])
            time.sleep(2)
            d.type_text(d.wait(lambda: field_after("Mã món"), 30, "code"), approve_code)
            d.hide_keyboard()
            d.seek(lambda: d.raw("android:id/button1"), "ok", 2)
            for label, value in (("Nhóm món", "gd12-test"), ("Protein", ""), ("Nguồn tham chiếu", "Admin xac minh")):
                if not value:
                    continue
                node = d.seek(lambda: next((n for n in d.nodes() if "EditText" in (n.get("class") or "") and label in (n.get("hint") or "")), None), label, 4)
                if not (node.get("text") or "") or node.get("text") == node.get("hint"):
                    d.type_text(node, value)
                    d.hide_keyboard()
            check = d.seek(lambda: next((n for n in d.nodes() if n.get("text") in ("Đậu phộng", "Peanut")), None), "tag", 5)
            d.tap(check)
            d.tap(d.raw("android:id/button1"))
            def saved():
                rows = db.table("foods").select("owner_id,ingredient_tags,code").eq("code", approve_code).execute().data
                return rows[0] if rows else None
            row = d.wait(saved, 60, "approved_db")
            assert row["owner_id"] is None and row["ingredient_tags"] == ["peanut"], row
        run("dot2.suggestion_approve_with_allergen_ui", approve)
        leave()
        run("user.notification_received", lambda: {"unread": http.get("/notifications", headers=auth("user")).json()["unread"]})

        def feedback():
            more("Phản hồi nhận diện")
            target = d.seek(lambda: d.any_text(f"NhanAI{tag}"), "feedback")
            assert target is not None
            d.tap(d.seek(lambda: d.exact("Xem ảnh"), "image_button", 3))
            time.sleep(6)
            assert d.raw("android:id/button1") is not None, "không mở được ảnh"
            d.tap(d.raw("android:id/button1"))
            time.sleep(1)
            target = d.seek(lambda: d.any_text(f"NhanAI{tag}"), "feedback")
            buttons = [n for n in d.nodes() if n.get("text") == "Nhận"]
            d.tap(buttons[0])
            box = d.wait(lambda: next((n for n in d.nodes() if "EditText" in (n.get("class") or "")), None), 30, "label")
            assert box is not None
            d.tap(d.raw("android:id/button1"))
            time.sleep(4)
        if PHOTO.is_file():
            run("dot2.feedback_view_image_accept_ui", feedback)
            leave()
        def usage():
            more("Giám sát AI")
            d.wait(lambda: d.any_text("Lượt gọi AI", "Nhận diện ảnh"), 60, "usage_content")
        run("dot2.ai_usage_ui", usage)
        leave()
        def reported():
            more("Tin nhắn bị báo cáo")
            d.wait(lambda: d.any_text("Chỉ hiển thị tin đã bị báo cáo"), 30, "reported_header")
        run("dot2.chat_reported_ui", reported)
        leave()
        def settings():
            more("Cấu hình và chatbot")
            d.wait(lambda: d.any_text("Tin nhắn mỗi người"), 60, "settings_rows")
            d.tap(d.any_text("Tin nhắn mỗi người"))
            box = d.wait(lambda: next((n for n in d.nodes() if "EditText" in (n.get("class") or "")), None), 30, "setting_field")
            assert box is not None
            d.tap(d.raw("android:id/button2"))  # Hủy: không đổi cấu hình thật.
            time.sleep(1)
        run("dot2.settings_open_cancel_ui", settings)
        leave()
        def reports():
            more("Báo cáo")
            d.wait(lambda: d.any_text("Chất lượng AI", "Tỷ lệ chỉnh sửa"), 60, "report_content")
            d.tap(d.wait(lambda: d.any_text("Xuất CSV"), 30, "export_button"))
            d.wait(lambda: "documentsui" in d.top_activity().lower(), 30, "saf_opened")
            time.sleep(3)
            save = d.wait(lambda: first(d.exact("SAVE"), d.exact("Save"), d.exact("LƯU"), d.exact("Lưu")), 30, "save_button")
            d.tap(save)
            time.sleep(2)
            confirm = d.raw("android:id/button1")
            if confirm is not None:
                d.tap(confirm)
            d.wait(lambda: PKG in d.top_activity(), 30, "back_from_saf")
            time.sleep(6)
            files = d.sh("ls", "-la", "/sdcard/Download", check=False)
            line = next((l for l in files.splitlines() if "report" in l), "")
            assert line and int(line.split()[4]) > 10, "file báo cáo trống: " + line
            return {"file_bytes": int(line.split()[4])}
        run("dot2.report_export_saved_ui", reports)
        leave()
    except Exception as error:
        report["fatal"] = {"type": type(error).__name__, "message": scrub(error)}
        print("FATAL", report["fatal"], flush=True)
    finally:
        crash = subprocess.run([adb, "logcat", "-d", "-b", "crash"], capture_output=True, text=True, encoding="utf-8", errors="replace").stdout
        crashes = [l for l in crash.splitlines() if PKG in l or "FATAL EXCEPTION" in l]
        report["app_crashes"] = [scrub(l)[:200] for l in crashes][:10]
        cleanup = {"foods": 0, "accounts": 0, "errors": []}
        for code in foods:
            try:
                for row in db.table("foods").select("id").eq("code", code).execute().data:
                    db.table("food_aliases").delete().eq("food_id", row["id"]).execute()
                    db.table("foods").delete().eq("id", row["id"]).execute()
                    cleanup["foods"] += 1
            except Exception as error:
                cleanup["errors"].append("food:" + type(error).__name__)
        for label, person in people.items():
            try:
                if person["role"] != "user":
                    admin_service.rpc(root, "users.role", {"id": person["id"], "role": "user", "reason": "Dọn tài khoản tạm kiểm thử GĐ12"})
                db.table("ai_feedback").delete().eq("user_id", person["id"]).execute()
                db.table("support_tickets").delete().eq("user_id", person["id"]).execute()
                bucket = db.storage.from_("meal-images")
                paths = []
                for year in bucket.list(person["id"]) or []:
                    for month in bucket.list(f"{person['id']}/{year['name']}") or []:
                        paths += [f"{person['id']}/{year['name']}/{month['name']}/{f['name']}" for f in bucket.list(f"{person['id']}/{year['name']}/{month['name']}") or []]
                if paths:
                    bucket.remove(paths)
                db.auth.admin.delete_user(person["id"])
                cleanup["accounts"] += 1
            except Exception as error:
                cleanup["errors"].append(f"{label}:{type(error).__name__}")
        d.sh("pm", "clear", PKG, check=False)
        d.sh("rm", "-f", "/sdcard/gd9b_ui.xml", "/sdcard/Download/report.csv", check=False)
        ids = [p["id"] for p in people.values()]
        left = db.table("profiles").select("id").in_("id", ids).execute().data if ids else []
        cleanup["accounts_left"] = len(left)
        report["cleanup"] = cleanup
        steps = report["steps"]
        report["total"], report["failed"] = len(steps), [s["step"] for s in steps if not s["passed"]]
        report["passed"] = not report["failed"] and not report.get("fatal") and not crashes and not cleanup["errors"] and not left
        REPORT.write_text(json.dumps(report, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
        print(json.dumps({k: report[k] for k in ("total", "failed", "passed", "app_crashes", "cleanup")}, ensure_ascii=False), flush=True)
    return 0 if report["passed"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
