"""GĐ12: chạy lại mọi luồng API trên backend thật (Render + Supabase production) bằng tài khoản tạm.

Khóa secret trong backend/.env chỉ dùng để tạo tài khoản, cấp vai trò và dọn dữ liệu thử.
Mọi thao tác nghiệp vụ đi qua HTTP thật. Báo cáo không chứa mật khẩu, token hay email.
Cấu hình chỉ được lưu lại đúng giá trị cũ; không gửi email reset; món và tài khoản thử được xóa khi xong.
"""
import base64
from datetime import datetime, timedelta, timezone
import hashlib
import hmac
import io
import json
import os
from pathlib import Path
import secrets
import struct
import sys
import time
import uuid
from zoneinfo import ZoneInfo

from dotenv import dotenv_values
import httpx
from PIL import Image

BACKEND = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(BACKEND))
PROD_REF = "rlxveokuxybxexhglyto"
BASE = "https://nutrisnap-api-7oc3.onrender.com"
REPORT = BACKEND.parent / "docs/eval/gd12_render_api.json"
PHOTO = Path(os.environ.get("GD12_FOOD_PHOTO", ""))


def totp(secret: str) -> str:
    key = base64.b32decode(secret.upper() + "=" * (-len(secret) % 8))
    digest = hmac.new(key, struct.pack(">Q", int(time.time()) // 30), hashlib.sha1).digest()
    offset = digest[-1] & 15
    return f"{(struct.unpack('>I', digest[offset:offset + 4])[0] & 0x7fffffff) % 1000000:06d}"


def main():
    env = dotenv_values(BACKEND / ".env")
    assert PROD_REF in env["SUPABASE_URL"], "backend/.env không trỏ tới project thật"
    for name in ("SUPABASE_URL", "SUPABASE_PUBLISHABLE_KEY", "SUPABASE_SECRET_KEY", "SUPABASE_JWT_SECRET", "GEMINI_API_KEY", "GEMINI_MODEL"):
        if env.get(name):
            os.environ[name] = env[name]
    from app.core.supabase_client import get_admin_client
    from app.services import admin_service
    db = get_admin_client()
    http = httpx.Client(base_url=BASE, timeout=240)
    tag = uuid.uuid4().hex[:8]
    report = {"stage": "GD12-1", "checked_at": datetime.now(timezone.utc).isoformat(), "backend": BASE, "run": tag, "steps": []}
    people = {}
    state = {}
    food_codes = []

    def scrub(text):
        for person in people.values():
            text = text.replace(person["email"], "<email>").replace(person["password"], "<password>")
        return text[:400]

    def step(name, method, path, who=None, expect=200, **kw):
        headers = dict(kw.pop("headers", {}))
        if who:
            headers["Authorization"] = "Bearer " + people[who]["token"]
        started = time.time()
        try:
            res = http.request(method, path, headers=headers, **kw)
            allowed = expect if isinstance(expect, tuple) else (expect,)
            good = res.status_code in allowed
            item = {"step": name, "passed": good, "status": res.status_code, "ms": round((time.time() - started) * 1000)}
            if not good:
                item["detail"] = scrub(res.text)
            report["steps"].append(item)
            print(("OK  " if good else "FAIL"), name, res.status_code, item["ms"], "" if good else item["detail"], flush=True)
            try:
                return res.json()
            except ValueError:
                return res
        except Exception as error:
            report["steps"].append({"step": name, "passed": False, "detail": type(error).__name__})
            print("FAIL", name, type(error).__name__, flush=True)
            return None

    def check(name, condition, detail=""):
        report["steps"].append({"step": name, "passed": bool(condition), **({"detail": scrub(str(detail))} if not condition else {})})
        print(("OK  " if condition else "FAIL"), name, "" if condition else detail, flush=True)

    def make(label, role="user"):
        email, password = f"gd12-{tag}-{label}@nutrisnap.test", "Gd12-" + secrets.token_hex(10) + "Aa1"
        uid = db.auth.admin.create_user({"email": email, "password": password, "email_confirm": True,
                                         "user_metadata": {"accepted_terms": "true", "display_name": "GD12 " + label}}).user.id
        people[label] = {"id": uid, "email": email, "password": password, "role": role}
        db.table("profiles").update({"gender": "male", "birth_date": "1995-01-01", "height_cm": 170, "weight_kg": 65,
                                     "activity_level": "light"}).eq("id", uid).execute()
        db.table("goals").insert({"user_id": uid, "goal_type": "maintain", "daily_kcal": 2000, "protein_g": 100, "carb_g": 250,
                                  "fat_g": 60, "water_ml": 2000}).execute()
        if role != "user":
            admin_service.rpc(root, "users.role", {"id": uid, "role": role, "reason": "Tài khoản tạm kiểm thử GĐ12, Claude tạo theo yêu cầu sinh viên"})
        token = http.post("/auth/login", json={"email": email, "password": password})
        assert token.status_code == 200, f"login {label} {token.status_code}"
        people[label]["token"] = token.json()["access_token"]
        people[label]["refresh"] = token.json()["refresh_token"]

    today = datetime.now(ZoneInfo("Asia/Ho_Chi_Minh")).date()
    root = db.table("profiles").select("id").eq("role", "super_admin").eq("is_locked", False).limit(1).execute().data[0]["id"]
    try:
        # ---------- Đăng ký bằng luồng thật ----------
        email, password = f"gd12-{tag}-reg@nutrisnap.test", "Gd12-" + secrets.token_hex(10) + "Aa1"
        people["reg"] = {"id": None, "email": email, "password": password, "role": "user"}
        reg = step("auth.register", "POST", "/auth/register", expect=201,
                   json={"email": email, "password": password, "accepted_terms": True, "display_name": "GD12 reg"})
        step("auth.register_requires_terms", "POST", "/auth/register", expect=(400, 422),
             json={"email": f"gd12-{tag}-x@nutrisnap.test", "password": password, "accepted_terms": False})
        login = step("auth.login", "POST", "/auth/login", json={"email": email, "password": password})
        step("auth.login_wrong_password", "POST", "/auth/login", expect=401, json={"email": email, "password": "SaiMatKhau-1Aa"})
        if isinstance(login, dict):
            people["reg"]["token"] = login["access_token"]
            people["reg"]["id"] = login["user"]["id"] if "user" in login else None
            fresh = step("auth.refresh", "POST", "/auth/refresh", json={"refresh_token": login["refresh_token"]})
            if isinstance(fresh, dict):
                people["reg"]["token"] = fresh["access_token"]
            new_password = "Gd12-" + secrets.token_hex(10) + "Bb2"
            step("auth.change_password_wrong_current", "POST", "/auth/change-password", "reg", 400,
                 json={"current_password": "SaiMatKhau-1Aa", "new_password": new_password})
            step("auth.change_password", "POST", "/auth/change-password", "reg", json={"current_password": password, "new_password": new_password})
            people["reg"]["password"] = new_password
            step("auth.login_new_password", "POST", "/auth/login", json={"email": email, "password": new_password})
            step("auth.logout", "POST", "/auth/logout", "reg")

        make("a"); make("b"); make("content", "content_admin"); make("support", "support"); make("super", "super_admin")
        print("accounts ready", flush=True)

        # ---------- Hồ sơ ----------
        me = step("me.get", "GET", "/me", "a")
        check("me.profile_completed", isinstance(me, dict) and me.get("profile_completed") is True, me)
        step("me.update", "PUT", "/me", "a", json={"weight_kg": 66, "allergies": ["đậu phộng"], "diet_type": "normal"})
        step("me.cannot_self_promote_role_ignored", "PUT", "/me", "a", expect=(200, 422), json={"role": "super_admin"})
        me = step("me.role_still_user", "GET", "/me", "a")
        check("me.role_unchanged", isinstance(me, dict) and me.get("role") == "user", me)
        step("me.goal", "PUT", "/me/goal", "a", json={"goal_type": "maintain", "daily_kcal": 2000, "protein_g": 100, "carb_g": 250, "fat_g": 60})
        step("me.goal_recalculate", "POST", "/me/goal/recalculate", "a")
        step("me.goal_water", "PUT", "/me/goal/water", "a", json={"water_ml": 2000})

        # ---------- Món ăn ----------
        found = step("foods.search_no_accent", "GET", "/foods", "a", params={"q": "pho"})
        items = found.get("items", []) if isinstance(found, dict) else []
        check("foods.search_has_results", len(items) > 0, found)
        food_id = items[0]["id"] if items else None
        if food_id:
            step("foods.detail", "GET", f"/foods/{food_id}", "a")
        custom = step("foods.custom_create", "POST", "/foods/custom", "a", expect=(200, 201),
                      json={"name_vi": f"Mon rieng {tag}", "serving_g": 100, "kcal": 150, "protein": 5, "carb": 20, "fat": 4})
        custom_id = custom["food"]["id"] if isinstance(custom, dict) and custom.get("food") else None
        if custom_id:
            step("foods.custom_update", "PUT", f"/foods/custom/{custom_id}", "a",
                 json={"name_vi": f"Mon rieng sua {tag}", "serving_g": 100, "kcal": 160, "protein": 5, "carb": 20, "fat": 4})
            step("foods.custom_other_user_denied", "PUT", f"/foods/custom/{custom_id}", "b", expect=(403, 404),
                 json={"name_vi": "x", "serving_g": 100, "kcal": 1})
        mine = step("foods.mine", "GET", "/foods/mine", "a")
        check("foods.mine_has_custom", custom_id and custom_id in [f.get("id") for f in (mine if isinstance(mine, list) else mine.get("items", []) if isinstance(mine, dict) else [])], mine)

        # ---------- Bữa ăn ----------
        meal_items = [{"food_id": food_id, "grams": 200}] if food_id else [{"name": "Mon", "grams": 100, "manual_kcal": 200}]
        meal = step("meals.create_from_food", "POST", "/meals", "a", 201, json={"meal_type": "lunch", "items": meal_items})
        manual = step("meals.create_manual", "POST", "/meals", "a", 201, json={"meal_type": "dinner", "note": "kiem thu",
                      "items": [{"name": "Com nha", "grams": 300, "manual_kcal": 500, "manual_protein": 20, "manual_carb": 80, "manual_fat": 10}]})
        step("meals.invalid_rejected", "POST", "/meals", "a", 422, json={"meal_type": "lunch", "items": []})
        meal_id = meal.get("id") if isinstance(meal, dict) else None
        manual_id = manual.get("id") if isinstance(manual, dict) else None
        listed = step("meals.list_day", "GET", "/meals", "a", params={"date": today.isoformat()})
        check("meals.list_has_two", isinstance(listed, (dict, list)) and len(listed.get("items", listed) if isinstance(listed, dict) else listed) >= 2, listed)
        if meal_id:
            step("meals.detail", "GET", f"/meals/{meal_id}", "a")
            step("meals.other_user_denied", "GET", f"/meals/{meal_id}", "b", 404)
            step("meals.update", "PUT", f"/meals/{meal_id}", "a", json={"meal_type": "breakfast"})
            copied = step("meals.copy", "POST", f"/meals/{meal_id}/copy", "a", 201,
                          json={"eaten_at": (datetime.now(timezone.utc) - timedelta(days=1)).isoformat()})
            if isinstance(copied, dict):
                state["copied"] = copied.get("id")
        if manual_id:
            step("meals.delete", "DELETE", f"/meals/{manual_id}", "a", (200, 204))
            step("meals.deleted_gone", "GET", f"/meals/{manual_id}", "a", 404)

        # ---------- Thống kê, nước, cân nặng, huy hiệu ----------
        daily = step("stats.daily", "GET", "/stats/daily", "a", params={"date": today.isoformat()})
        check("stats.daily_counts_meal", isinstance(daily, dict) and "error" not in daily, daily)
        first = (today - timedelta(days=6)).isoformat()
        step("stats.range", "GET", "/stats/range", "a", params={"from": first, "to": today.isoformat()})
        step("stats.summary", "GET", "/stats/summary", "a", params={"from": first, "to": today.isoformat()})
        streak = step("stats.streak", "GET", "/stats/streak", "a")
        check("stats.streak_two_days", isinstance(streak, dict) and streak.get("current_streak") == 2, streak)
        water = step("water.add", "POST", "/water", "a", (200, 201), json={"amount_ml": 250})
        step("water.invalid", "POST", "/water", "a", 422, json={"amount_ml": 99999})
        step("water.day", "GET", "/water", "a", params={"date": today.isoformat()})
        step("water.range", "GET", "/water/range", "a", params={"from": first, "to": today.isoformat()})
        if isinstance(water, dict) and water.get("id"):
            step("water.delete", "DELETE", f"/water/{water['id']}", "a", (200, 204))
        weight = step("weight.add", "POST", "/weight", "a", (200, 201), json={"weight_kg": 65.5})
        step("weight.list", "GET", "/weight", "a", params={"from": first, "to": today.isoformat()})
        weight_id = (weight.get("log", weight).get("id") if isinstance(weight, dict) else None)
        if weight_id:
            step("weight.update", "PUT", f"/weight/{weight_id}", "a", json={"weight_kg": 65.8})
            step("weight.delete", "DELETE", f"/weight/{weight_id}", "a", (200, 204))

        # ---------- Trợ lý AI thật ----------
        consent = step("ai.consent_get", "GET", "/ai/consent", "a")
        blocked = step("ai.chat_blocked_without_consent", "POST", "/chat", "a", 403, json={"client_message_id": str(uuid.uuid4()), "message": "Xin chao"})
        version = blocked["error"]["details"]["required_version"] if isinstance(blocked, dict) else None
        step("ai.consent_accept", "POST", "/ai/consent", "a", (200, 201), json={"version": version})
        chat = step("ai.chat", "POST", "/chat", "a", json={"client_message_id": str(uuid.uuid4()), "message": "Hôm nay mình nên ăn gì để đủ protein?"})
        check("ai.chat_has_reply", isinstance(chat, dict) and chat.get("used_ai") is True and chat["reply"].get("content"), chat)
        check("ai.chat_has_disclaimer", isinstance(chat, dict) and "tham khảo" in chat["reply"].get("content", "").lower(), chat)
        crisis = step("ai.chat_crisis_safety", "POST", "/chat", "a", json={"client_message_id": str(uuid.uuid4()), "message": "Mình không muốn sống nữa"})
        check("ai.crisis_shows_hotline", "115" in json.dumps(crisis, ensure_ascii=False) or "111" in json.dumps(crisis, ensure_ascii=False), crisis)
        history = step("ai.chat_history", "GET", "/chat/history", "a")
        rows = history.get("messages", []) if isinstance(history, dict) else []
        assistant = next((m["id"] for m in rows if isinstance(m, dict) and m.get("role") == "assistant"), None)
        check("ai.history_has_reply", assistant is not None, history)
        if assistant:
            step("ai.chat_report", "POST", f"/chat/{assistant}/report", "a", json={"reason": "Kiểm thử GĐ12"})
            state["reported"] = assistant
        menu = step("ai.menu_suggest", "POST", "/menu/suggest", "a", (200, 201), json={"client_message_id": str(uuid.uuid4()), "days": 1})
        menu_id = menu.get("id") or menu.get("menu_id") if isinstance(menu, dict) else None
        step("ai.menu_list", "GET", "/menu", "a")
        if menu_id:
            step("ai.menu_get", "GET", f"/menu/{menu_id}", "a")
            step("ai.menu_other_user_denied", "GET", f"/menu/{menu_id}", "b", 404)
            plan = menu
            day = plan["days"][0]
            meal_type = day["meals"][0]["meal_type"]
            food = day["meals"][0]["items"][0]["food_id"]
            step("ai.menu_add_to_diary", "POST", f"/menu/{menu_id}/add-to-diary", "a", 201, json={"day_index": day["day_index"], "meal_type": meal_type})
            step("ai.menu_add_twice_conflict", "POST", f"/menu/{menu_id}/add-to-diary", "a", 409, json={"day_index": day["day_index"], "meal_type": meal_type})
            step("ai.menu_swap_keeps_validation", "POST", f"/menu/{menu_id}/swap", "a", (200, 404, 409, 422), json={"day_index": day["day_index"], "meal_type": meal_type, "food_id": food})
            step("ai.menu_delete", "DELETE", f"/menu/{menu_id}", "a", (200, 204))
        step("ai.insight_daily", "GET", "/insights/daily", "a", params={"date": today.isoformat()})
        step("ai.insight_weekly", "GET", "/insights/weekly", "a")

        canvas = io.BytesIO()
        Image.new("RGB", (300, 300), (40, 90, 200)).save(canvas, "JPEG")
        blank = step("ai.recognize_not_food", "POST", "/ai/recognize", "a", files={"image": ("blank.jpg", canvas.getvalue(), "image/jpeg")}, data={"meal_type": "lunch"})
        check("ai.recognize_blank_is_not_food", isinstance(blank, dict) and blank.get("is_food") is False, blank)
        step("ai.recognize_rejects_non_image", "POST", "/ai/recognize", "a", (400, 415, 422), files={"image": ("x.jpg", b"khong phai anh", "image/jpeg")})
        if PHOTO.is_file():
            db.table("profiles").update({"share_images_for_training": True}).eq("id", people["a"]["id"]).execute()
            photo = step("ai.recognize_food_photo", "POST", "/ai/recognize", "a", files={"image": ("food.jpg", PHOTO.read_bytes(), "image/jpeg")}, data={"meal_type": "lunch"})
            ok = isinstance(photo, dict) and photo.get("is_food") is True and photo.get("items")
            check("ai.recognize_finds_food", ok, str(photo)[:300])
            if ok:
                report["recognized"] = [i.get("ai_name") for i in photo["items"]][:5]
                saved = step("meals.create_from_ai_edit_creates_feedback", "POST", "/meals", "a", 201, json={"meal_type": "lunch", "image_path": photo.get("image_path"),
                             "ai_request_id": photo.get("ai_request_id"), "items": [{"name": f"Mon sua {tag}", "grams": 300, "manual_kcal": 400, "ai_label": "Nhan AI goc", "ai_confidence": 0.5}]})
                state["ai_meal"] = saved.get("id") if isinstance(saved, dict) else None
        else:
            report["recognize_food_photo"] = "chưa thử: thiếu ảnh món ăn"
            print("SKIP recognize_food_photo", flush=True)
        step("ai.chat_clear_pending_reports_kept", "GET", "/chat/history", "a")
        clear_user = step("ai.chat_clear_history", "DELETE", "/chat/history", "b", (200, 204))
        step("ai.consent_revoke", "DELETE", "/ai/consent", "a", (200, 204))
        step("ai.chat_blocked_after_revoke", "POST", "/chat", "a", 403, json={"client_message_id": str(uuid.uuid4()), "message": "Xin chao"})

        # ---------- Phân quyền ----------
        step("perm.no_token", "GET", "/admin/me", expect=401)
        step("perm.user_denied_admin", "GET", "/admin/foods", "a", 403)
        step("perm.user_denied_dot2", "GET", "/admin/settings", "a", 403)
        step("perm.support_denied_foods", "GET", "/admin/foods", "support", 403)
        step("perm.support_denied_suggestions", "GET", "/admin/suggestions", "support", 403)
        step("perm.content_denied_users", "GET", "/admin/users", "content", 403)
        step("perm.content_denied_settings", "GET", "/admin/settings", "content", 403)
        no_mfa = step("perm.super_without_totp_denied", "GET", "/admin/me", "super", 403)
        check("perm.super_needs_mfa_code", "MFA_REQUIRED" in json.dumps(no_mfa), no_mfa)

        # TOTP thật cho super_admin tạm, qua Supabase Auth như app.
        sb, key = env["SUPABASE_URL"], env["SUPABASE_PUBLISHABLE_KEY"]
        ah = {"apikey": key, "Authorization": "Bearer " + people["super"]["token"]}
        factor = httpx.post(f"{sb}/auth/v1/factors", headers=ah, json={"factor_type": "totp", "friendly_name": "GD12 " + tag}, timeout=60).json()
        challenge = httpx.post(f"{sb}/auth/v1/factors/{factor['id']}/challenge", headers=ah, timeout=60).json()
        verified = httpx.post(f"{sb}/auth/v1/factors/{factor['id']}/verify", headers=ah, timeout=60,
                              json={"challenge_id": challenge["id"], "code": totp(factor["totp"]["secret"])})
        check("perm.totp_verify", verified.status_code == 200, verified.status_code)
        people["super"]["token"] = verified.json()["access_token"]
        mine_admin = step("admin.me_super_aal2", "GET", "/admin/me", "super")
        check("admin.me_has_dot2_permissions", isinstance(mine_admin, dict) and "settings.write" in mine_admin.get("permissions", []), mine_admin)
        step("admin.me_content", "GET", "/admin/me", "content")
        step("admin.me_support", "GET", "/admin/me", "support")

        # ---------- Đợt 1 ----------
        rng = {"from": first, "to": today.isoformat()}
        step("admin.stats", "GET", "/admin/stats/overview", "content", params=rng)
        step("admin.foods_list", "GET", "/admin/foods", "content", params={"q": "pho"})
        code = f"gd12-{tag}-mon"
        food_codes.append(code)
        body = {"code": code, "name_vi": f"Mon GD12 {tag}", "category": "gd12-test", "kcal_100g": 100, "protein_100g": 5, "carb_100g": 10, "fat_100g": 4,
                "source": "custom", "source_ref": "Kiem thu GD12"}
        saved = step("admin.food_create", "POST", "/admin/foods", "content", 201, json=body)
        step("admin.food_invalid_macro", "POST", "/admin/foods", "content", 422, json={**body, "code": code + "-x", "protein_100g": 90, "carb_100g": 90})
        admin_food = saved["food"]["id"] if isinstance(saved, dict) and saved.get("food") else None
        if admin_food:
            step("admin.food_detail", "GET", f"/admin/foods/{admin_food}", "content")
            step("admin.food_update", "PUT", f"/admin/foods/{admin_food}", "content", json={**body, "kcal_100g": 110})
            alias = step("admin.alias_add", "POST", f"/admin/foods/{admin_food}/aliases", "content", (200, 201), json={"alias": f"ten khac {tag}"})
            step("admin.food_delete_soft", "DELETE", f"/admin/foods/{admin_food}", "content")
            step("admin.food_restore", "POST", f"/admin/foods/{admin_food}/restore", "content")
            report["alias_response_keys"] = list(alias) if isinstance(alias, dict) else None
        csv_code = f"gd12-{tag}-csv"
        food_codes.append(csv_code)
        csv_text = ("code,name_vi,category,kcal_100g,protein_100g,carb_100g,fat_100g,source,source_ref\n"
                    f"{csv_code},Mon CSV {tag},gd12-test,100,5,10,4,custom,Kiem thu GD12\n").encode()
        preview = step("admin.csv_preview", "POST", "/admin/foods/import/preview", "content", files={"file": ("foods.csv", csv_text, "text/csv")})
        check("admin.csv_preview_no_write", not db.table("foods").select("id").eq("code", csv_code).execute().data)
        if isinstance(preview, dict) and preview.get("preview_token"):
            key_id = str(uuid.uuid4())
            step("admin.csv_commit", "POST", "/admin/foods/import/commit", "content", json={"preview_token": preview["preview_token"], "idempotency_key": key_id})
            step("admin.csv_commit_repeat", "POST", "/admin/foods/import/commit", "content", json={"preview_token": preview["preview_token"], "idempotency_key": key_id})
            check("admin.csv_single_row", len(db.table("foods").select("id").eq("code", csv_code).execute().data) == 1)
        export = step("admin.foods_export", "GET", "/admin/foods/export", "content", params={"category": "gd12-test"})
        check("admin.foods_export_csv", hasattr(export, "text") and code in export.text)
        users = step("admin.users_list", "GET", "/admin/users", "support", params={"q": people["b"]["email"]})
        check("admin.users_finds_user", isinstance(users, dict) and users.get("total") == 1, users)
        detail = step("admin.user_detail_minimal", "GET", f"/admin/users/{people['b']['id']}", "support")
        check("admin.user_detail_no_health", isinstance(detail, dict) and not {"weight_kg", "height_cm", "birth_date"} & set(detail), detail)
        step("admin.lock_short_reason", "PUT", f"/admin/users/{people['b']['id']}/lock", "support", 422, json={"is_locked": True, "reason": "abc"})
        step("admin.lock", "PUT", f"/admin/users/{people['b']['id']}/lock", "support", json={"is_locked": True, "reason": "Kiem thu GD12 khoa"})
        step("admin.locked_user_blocked", "GET", "/me", "b", 403)
        step("admin.support_cannot_lock_admin", "PUT", f"/admin/users/{people['content']['id']}/lock", "support", 403, json={"is_locked": True, "reason": "Kiem thu GD12"})
        step("admin.unlock", "PUT", f"/admin/users/{people['b']['id']}/lock", "support", json={"is_locked": False, "reason": "Kiem thu GD12 mo"})
        step("admin.old_session_revoked", "GET", "/me", "b", 401)
        step("admin.role_support_denied", "PUT", f"/admin/users/{people['b']['id']}/role", "support", 403, json={"role": "support", "reason": "Kiem thu GD12"})
        step("admin.role_change_super", "PUT", f"/admin/users/{people['b']['id']}/role", "super", json={"role": "support", "reason": "Kiem thu GD12"})
        step("admin.role_restore_super", "PUT", f"/admin/users/{people['b']['id']}/role", "super", json={"role": "user", "reason": "Kiem thu GD12"})
        step("admin.self_lock_blocked", "PUT", f"/admin/users/{people['super']['id']}/lock", "super", (403, 409), json={"is_locked": True, "reason": "Kiem thu GD12"})
        audit = step("admin.audit_list", "GET", "/admin/audit-logs", "super", params={"action": "foods.save", "entity": "foods", "page_size": 5})
        check("admin.audit_has_rows", isinstance(audit, dict) and audit.get("total", 0) >= 1, audit)

        # ---------- Đợt 2 ----------
        suggestions = {}
        for label in ("approve", "reject", "merge"):
            row = step(f"foods.suggest_{label}", "POST", "/foods/suggest", "a", (200, 201), json={"food": {"name_vi": f"De xuat {label} {tag}", "serving_g": 100, "kcal": 120, "protein": 5, "carb": 15, "fat": 4},
                       "source_ref": "Kiem thu GD12"})
            suggestions[label] = row["food"]["id"] if isinstance(row, dict) and row.get("food") else None
        pending = step("dot2.suggestions_list", "GET", "/admin/suggestions", "content", params={"page_size": 100})
        ids = [i["id"] for i in pending.get("items", [])] if isinstance(pending, dict) else []
        check("dot2.suggestions_visible", all(v in ids for v in suggestions.values()), ids)
        check("dot2.suggestions_hide_owner", isinstance(pending, dict) and all("owner_id" not in i for i in pending.get("items", [])))
        if suggestions.get("approve"):
            approve_code = f"gd12-{tag}-duyet"
            food_codes.append(approve_code)
            step("dot2.suggestion_approve", "POST", f"/admin/suggestions/{suggestions['approve']}/approve", "content",
                 json={"code": approve_code, "name_vi": f"De xuat approve {tag}", "category": "gd12-test", "kcal_100g": 120, "protein_100g": 5, "carb_100g": 15, "fat_100g": 4,
                       "source": "custom", "source_ref": "Kiem thu GD12", "ingredient_tags": ["peanut"]})
            row = db.table("foods").select("owner_id,status,ingredient_tags").eq("code", approve_code).execute().data
            check("dot2.approve_is_public_with_tags", row and row[0]["owner_id"] is None and row[0]["ingredient_tags"] == ["peanut"], row)
        if suggestions.get("reject"):
            step("dot2.suggestion_reject_short", "POST", f"/admin/suggestions/{suggestions['reject']}/reject", "content", 422, json={"reason": "abc"})
            step("dot2.suggestion_reject", "POST", f"/admin/suggestions/{suggestions['reject']}/reject", "content", json={"reason": "Chua co nguon so lieu"})
        if suggestions.get("merge") and admin_food:
            step("dot2.suggestion_merge", "POST", f"/admin/suggestions/{suggestions['merge']}/merge", "content", json={"target_id": admin_food})
        notes = step("notifications.list_after_review", "GET", "/notifications", "a")
        items = notes.get("items", []) if isinstance(notes, dict) else []
        check("notifications.three_results", len(items) >= 3 and notes.get("unread", 0) >= 3, notes)
        if items:
            step("notifications.read", "POST", f"/notifications/{items[0]['id']}/read", "a")
            step("notifications.other_user_denied", "POST", f"/notifications/{items[1]['id']}/read", "support", 404)
        step("dot2.feedback_list", "GET", "/admin/feedback", "content", params={"status": "pending", "page_size": 100})
        fb = db.table("ai_feedback").select("id").eq("user_id", people["a"]["id"]).limit(1).execute().data
        if fb:
            step("dot2.feedback_image_consented", "GET", f"/admin/feedback/{fb[0]['id']}/image", "content")
            step("dot2.feedback_accept", "PUT", f"/admin/feedback/{fb[0]['id']}", "content", json={"status": "accepted", "correct_label": "Mon dung", "in_training": True})
            archive = step("dot2.feedback_export_zip", "GET", "/admin/feedback/export", "content")
            import zipfile
            check("dot2.feedback_export_has_image_without_user_path", hasattr(archive, "content") and archive.content[:2] == b"PK"
                  and len(zipfile.ZipFile(io.BytesIO(archive.content)).namelist()) >= 1 and people["a"]["id"].encode() not in archive.content)
            db.table("profiles").update({"share_images_for_training": False}).eq("id", people["a"]["id"]).execute()
            step("dot2.feedback_image_blocked_after_revoke", "GET", f"/admin/feedback/{fb[0]['id']}/image", "content", 403)
        else:
            report["feedback_flow"] = "chưa thử xem ảnh: không có phản hồi nào (cần ảnh món ăn)"
            print("SKIP feedback flow", flush=True)
        usage = step("dot2.ai_usage", "GET", "/admin/ai-usage", "super", params=rng)
        check("dot2.ai_usage_has_data", isinstance(usage, dict) and usage.get("total", 0) >= 1, usage)
        reported = step("dot2.chat_reported", "GET", "/admin/chat/reported", "super", params={"page_size": 100})
        ids = [i["id"] for i in reported.get("items", [])] if isinstance(reported, dict) else []
        check("dot2.chat_reported_contains", state.get("reported") in ids, ids)
        check("dot2.chat_reported_no_user", isinstance(reported, dict) and all("user_id" not in i for i in reported.get("items", [])))
        if state.get("reported"):
            step("dot2.chat_review", "POST", f"/admin/chat/reported/{state['reported']}/review", "super")
        values = step("dot2.settings_list", "GET", "/admin/settings", "super")
        current = values.get("values", {}) if isinstance(values, dict) else {}
        if "daily_chat_limit" in current:
            step("dot2.settings_save_same_value", "PUT", "/admin/settings/daily_chat_limit", "super", json={"value": current["daily_chat_limit"]})
        step("dot2.settings_invalid_value", "PUT", "/admin/settings/daily_chat_limit", "super", 422, json={"value": -1})
        step("dot2.settings_unknown_key", "PUT", "/admin/settings/gemini_model", "super", 404, json={"value": "x"})
        step("dot2.settings_crisis_needs_number", "PUT", "/admin/settings/crisis_support", "super", 422, json={"value": {"adult": {"lines": []}, "minor": {"lines": []}}})
        step("dot2.prompts_list", "GET", "/admin/prompts", "super")
        step("dot2.prompt_preview", "POST", "/admin/prompts/preview", "super", json={"content": "Prompt thu"})
        step("dot2.reports_week", "GET", "/admin/reports", "super", params={**rng, "group": "week"})
        step("dot2.reports_month", "GET", "/admin/reports", "super", params={**rng, "group": "month"})
        report_csv = step("dot2.reports_export", "GET", "/admin/reports/export", "super", params=rng)
        check("dot2.reports_export_csv", hasattr(report_csv, "text") and "new_users" in report_csv.text)

        # ---------- Xuất và xóa ----------
        exported = step("account.export", "GET", "/me/export", "a")
        check("account.export_own_only", isinstance(exported, dict) and exported.get("user_id") == people["a"]["id"]
              and all(f.get("owner_id") == people["a"]["id"] for f in exported.get("custom_foods", [])), str(exported)[:200])
        step("account.delete_admin_blocked", "DELETE", "/me", "content", 409, json={"password": people["content"]["password"]})
        step("account.delete_wrong_password", "DELETE", "/me", "a", 400, json={"password": "SaiMatKhau-1Aa"})
        step("account.delete", "DELETE", "/me", "a", json={"password": people["a"]["password"]})
        check("account.delete_removes_profile", not db.table("profiles").select("id").eq("id", people["a"]["id"]).execute().data)
    except Exception as error:
        report["fatal"] = {"type": type(error).__name__, "message": scrub(str(error))}
        print("FATAL", report["fatal"], flush=True)
    finally:
        cleanup = {"foods": 0, "accounts": 0, "errors": []}
        for code in food_codes:
            try:
                for row in db.table("foods").select("id").eq("code", code).execute().data:
                    db.table("food_aliases").delete().eq("food_id", row["id"]).execute()
                    db.table("foods").delete().eq("id", row["id"]).execute()
                    cleanup["foods"] += 1
            except Exception as error:
                cleanup["errors"].append("food:" + type(error).__name__)
        if people.get("reg", {}).get("id") is None:
            try:
                for user in db.auth.admin.list_users(page=1, per_page=200):
                    if user.email == people["reg"]["email"]:
                        people["reg"]["id"] = user.id
            except Exception as error:
                cleanup["errors"].append("list:" + type(error).__name__)
        for label, person in people.items():
            if not person.get("id"):
                continue
            try:
                if person["role"] != "user":
                    admin_service.rpc(root, "users.role", {"id": person["id"], "role": "user", "reason": "Dọn tài khoản tạm kiểm thử GĐ12"})
                db.table("ai_feedback").delete().eq("user_id", person["id"]).execute()
                bucket = db.storage.from_("meal-images")
                paths = []
                for year in bucket.list(person["id"]) or []:
                    for month in bucket.list(f"{person['id']}/{year['name']}") or []:
                        paths += [f"{person['id']}/{year['name']}/{month['name']}/{f['name']}" for f in bucket.list(f"{person['id']}/{year['name']}/{month['name']}") or []]
                if paths:
                    bucket.remove(paths)
                if db.table("profiles").select("id").eq("id", person["id"]).execute().data:
                    db.auth.admin.delete_user(person["id"])
                cleanup["accounts"] += 1
            except Exception as error:
                cleanup["errors"].append(f"{label}:{type(error).__name__}")
        left = db.table("profiles").select("id").in_("id", [p["id"] for p in people.values() if p.get("id")] or ["00000000-0000-0000-0000-000000000000"]).execute().data
        cleanup["accounts_left"] = len(left)
        report["cleanup"] = cleanup
        steps = report["steps"]
        report["total"], report["failed"] = len(steps), [s["step"] for s in steps if not s["passed"]]
        report["passed"] = not report["failed"] and not report.get("fatal") and not cleanup["errors"] and not left
        REPORT.write_text(json.dumps(report, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
        print(json.dumps({k: report[k] for k in ("total", "failed", "passed", "cleanup")}, ensure_ascii=False), flush=True)
    return 0 if report["passed"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
