"""Nghiệm thu thao tác trong app Android: điều khiển UI thật qua adb/uiautomator.

Môi trường: emulator + FastAPI loopback (ADMIN_REQUIRE_MFA=false chỉ trong tiến trình con) + Supabase test.
Không gọi Render/production. Không ghi mật khẩu/token/email vào báo cáo. Mọi tài khoản, món và file CSV
là dữ liệu tổng hợp, được xóa khi xong; audit giữ nguyên theo quy tắc 9A.
"""
import argparse
import hashlib
from datetime import datetime, timezone
import json
import os
from pathlib import Path
import re
import secrets
import shutil
import socket
import subprocess
import sys
import tempfile
import time
import traceback
import uuid

BACKEND = Path(__file__).resolve().parents[1]
ROOT = BACKEND.parent
sys.path.insert(0, str(BACKEND))
from scripts.accept_gd9a import load_test_env
from scripts.check_gd9b_mfa_android import Device as BaseDevice, PKG, _health

ADMIN_MENU = {"super_admin": ["Tổng quan", "Món ăn", "Người dùng", "Nhật ký"],
              "content_admin": ["Tổng quan", "Món ăn"], "support": ["Tổng quan", "Người dùng"]}
ACCOUNTS = (("admin_1", "super_admin"), ("admin_2", "content_admin"), ("admin_3", "support"),
            ("user_1", "user"), ("user_2", "user"))
EMAIL = re.compile(r"^gd9b-app-[0-9a-f]{10}@nutrisnap\.test$")
DEVICE_DIR = "/sdcard/Download"
CSV_HEAD = "code,name_vi,category,food_kind,kcal_100g,protein_100g,carb_100g,fat_100g,source,source_ref\n"


REQUIRED_PHASES = ("matrix", "foods", "csv", "users", "audit", "permission", "session")
# Mã quyết định hành vi được kiểm: đổi các file này thì bằng chứng cũ không còn áp dụng.
SOURCE_PATHS = ("app/src/main", "app/build.gradle.kts", "backend/app", "supabase", "backend/scripts/check_gd9b_app_live.py")


def source_state():
    """Commit + danh sách file lệch HEAD + SHA-256 nội dung hiện tại (gồm file chưa commit)."""
    def git(*a):
        return subprocess.run(["git", *a], cwd=ROOT, capture_output=True, text=True, encoding="utf-8").stdout
    digest = hashlib.sha256()
    for name in sorted(git("ls-files", "-co", "--exclude-standard", "--", *SOURCE_PATHS).splitlines()):
        path = ROOT / name
        if path.is_file():
            digest.update(name.encode() + b"\0" + path.read_bytes() + b"\0")
    return {"head": git("rev-parse", "--short", "HEAD").strip(),
            "dirty_files": git("status", "--short", "--", *SOURCE_PATHS).splitlines(),
            "sha256": digest.hexdigest()}


def summarize(report):
    """passed chỉ đúng khi đủ mọi phase bắt buộc; lượt chạy một phần là incomplete, không phải đạt."""
    done = {p["phase"]: p["passed"] for p in report["phases"]}
    report["selected_phases_passed"] = bool(done) and all(done.values()) and not report.get("fatal")
    report["missing_phases"] = [p for p in REQUIRED_PHASES if p not in done]
    failed = report.get("fatal") or not all(done.values())
    report["acceptance"] = "failed" if failed else "incomplete" if report["missing_phases"] else "passed"
    report["passed"] = report["acceptance"] == "passed" and not report.get("cleanup_failed")


def scrub(value):
    value = re.sub(r"Gd9b[0-9a-f]{24}Aa1", "<password>", str(value))
    return re.sub(r"[\w.+-]+@[\w.-]+", "<email>", re.sub(r"eyJ[\w.-]+", "<jwt>", str(value)))[:300]


class Device(BaseDevice):
    def nodes(self):
        # Xóa file cũ: dump lỗi (màn hình chưa idle) không được trả về cây của màn trước.
        self.sh("rm", "-f", "/sdcard/gd9b_ui.xml", check=False)
        return super().nodes()

    def find_any(self, text=None, desc=None, raw_id=None, exact=False):
        for n in self.nodes():
            if raw_id and n.get("resource-id") == raw_id:
                return n
            if text and (n.get("text") == text if exact else text in (n.get("text") or "")):
                return n
            if desc and desc in (n.get("content-desc") or ""):
                return n
        return None

    def texts(self):
        return [n.get("text") for n in self.nodes() if n.get("text")]

    def swipe(self, up=True):
        pair = ("1500", "700") if up else ("700", "1500")
        self.sh("input", "swipe", "540", pair[0], "540", pair[1], "300")
        time.sleep(.8)

    def seek(self, turns=10, **query):
        """Tìm node, cuộn xuống nếu chưa thấy. Chỉ node trên màn hình mới có trong cây uiautomator."""
        for _ in range(turns):
            found = self.find_any(**query)
            if found is not None:
                return found
            self.swipe()
        raise TimeoutError("seek:" + scrub(next(iter(query.values()))))

    def top(self, turns=4):
        for _ in range(turns):
            self.swipe(up=False)

    def wait_for(self, seconds=90, **query):
        return self.wait(lambda: self.find_any(**query), seconds, "wait:" + scrub(next(iter(query.values()))))

    def press(self, **query):
        self.tap(self.wait_for(30, **query))

    def hide_keyboard(self):
        if "mInputShown=true" in self.sh("dumpsys", "input_method", check=False):
            self.sh("input", "keyevent", "111")
            time.sleep(.5)

    def enter(self, node, value):
        """Gõ vào ô đã thấy; adb chỉ gõ được ASCII. Dấu cách qua %s, nội dung trong nháy đơn."""
        assert value.isascii() and "'" not in value
        self.tap(node)
        time.sleep(.4)
        self.sh("input", "keyevent", "KEYCODE_MOVE_END")
        length = len(node.get("text") or "")
        if length and node.get("hint") != node.get("text"):
            self.sh("input", "keyevent", *["KEYCODE_DEL"] * (length + 1))
        self.sh("input", "text", "'" + value.replace(" ", "%s") + "'")
        time.sleep(.5)

    def field(self, label):
        def match():
            for n in self.nodes():
                if "EditText" in (n.get("class") or "") and (label in (n.get("hint") or "") or label in (n.get("text") or "")):
                    return n
            return None
        # Ô cần tìm có thể đã trôi lên trên sau khi đóng bàn phím, nên cuộn cả hai chiều.
        for up in (True, False):
            for _ in range(10):
                found = match()
                if found is not None:
                    return found
                self.swipe(up=up)
        raise TimeoutError("field:" + scrub(label))

    def fill(self, label, value):
        self.enter(self.field(label), value)
        self.hide_keyboard()

    def secure_window(self):
        out = self.sh("dumpsys", "window", "windows", check=False)
        for block in out.split("Window #"):
            if "mCurrentFocus" not in block and PKG in block and "AdminActivity" in block:
                return "SECURE" in block
        return None


class Run:
    def __init__(self, device, report):
        self.d = device
        self.report = report
        self.current = None

    def ok(self, name, **extra):
        self.report["steps"].append({"run_id": self.report["run_id"], "phase": self.current, "step": name, "passed": True, **extra})

    def phase(self, name, action):
        started = time.time()
        self.current = name
        try:
            action()
            self.report["phases"].append({"run_id": self.report["run_id"], "phase": name, "passed": True, "seconds": round(time.time() - started)})
        except Exception as error:
            where = " > ".join(f"{f.name}:{f.lineno}" for f in traceback.extract_tb(error.__traceback__)
                               if f.filename.endswith("check_gd9b_app_live.py"))
            self.report["phases"].append({
                "run_id": self.report["run_id"], "phase": name, "passed": False, "error_type": type(error).__name__, "error": scrub(error), "at": where,
                "top_activity": self.d.top_activity().split("/")[-1],
                "screen_texts": sorted({scrub(t) for t in self.d.texts() if "@" not in t})[:30]})


def write_csvs(folder: Path, tag: str):
    good = lambda code, name, kcal=165: f"{code},{name},gd9b-test,dish,{kcal},10,20,5,custom,GD9B\n"
    files = {
        f"gd9b_{tag}_ok.csv": CSV_HEAD + good(f"gd9b-app-{tag}-a", f"Csv A {tag}")
            + good(f"gd9b-app-{tag}-b", f"Csv B {tag}", 500) + good(f"gd9b-app-{tag}-c", f"<i>Csv C {tag}</i>"),
        f"gd9b_{tag}_cancel.csv": CSV_HEAD + good(f"gd9b-app-{tag}-x", f"Csv huy {tag}"),
        f"gd9b_{tag}_retry.csv": CSV_HEAD + good(f"gd9b-app-{tag}-r", f"Csv retry {tag}"),
        f"gd9b_{tag}_nocol.csv": "code,name_vi\n" + f"gd9b-app-{tag}-n,Thieu cot {tag}\n",
        f"gd9b_{tag}_dup.csv": CSV_HEAD + good(f"gd9b-app-{tag}-d", f"Trung 1 {tag}") + good(f"gd9b-app-{tag}-d", f"Trung 2 {tag}"),
        f"gd9b_{tag}_rows.csv": CSV_HEAD + "".join(good(f"gd9b-app-{tag}-m{i}", f"Nhieu {tag} {i}") for i in range(1001)),
        f"gd9b_{tag}_big.csv": CSV_HEAD + good(f"gd9b-app-{tag}-z", "Z" * 100) + "#" * (2 * 1024 * 1024 + 10) + "\n",
    }
    for name, content in files.items():
        (folder / name).write_text(content, encoding="utf-8", newline="")
    return files


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--env-file", type=Path, required=True)
    parser.add_argument("--skip-build", action="store_true")
    parser.add_argument("--idle", action="store_true", help="Chờ thật 10 phút để thử khóa không hoạt động")
    parser.add_argument("--only", default="", help="Các phase, phân cách bằng dấu phẩy")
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
    d = Device(adb)
    db = get_admin_client()
    source = source_state()
    report = {"stage": "GD9B-dot-1", "check": "Thao tác quản trị trong app qua UI thật",
              "checked_at": datetime.now(timezone.utc).isoformat(), "source": source,
              "environment": "Emulator Android " + d.sh("getprop", "ro.build.version.release").strip()
                             + " + FastAPI loopback (ADMIN_REQUIRE_MFA=false) + Supabase test; không phải production/thiết bị thật",
              "phases": [], "steps": [], "passed": False}
    tag = uuid.uuid4().hex[:6]
    report["run_id"] = tag
    run = Run(d, report)
    food_code = f"gd9b-app-{tag}"
    people, process, port = {}, None, None
    csv_dir = Path(tempfile.mkdtemp(prefix="gd9b_csv_"))
    pushed = []
    rotation_before = []

    def rpc_role(label, role):
        admin_service.rpc(people["root"], "users.role", {"id": people[label]["id"], "role": role,
                                                        "reason": "Fixture nghiệm thu app GĐ9B"})

    def reverse():
        subprocess.run([adb, "reverse", "tcp:8000", f"tcp:{port}"], capture_output=True, check=True)

    def fresh(label):
        d.sh("pm", "clear", PKG)
        d.sh("monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
        login(label)

    def login(label):
        d.type_into("etEmail", people[label]["email"])
        d.type_into("etPassword", people[label]["password"])
        d.hide_keyboard()
        d.press(raw_id=f"{PKG}:id/btnLogin")
        d.wait(lambda: d.find("nav_profile"), 120, "logged_in")

    def open_admin():
        d.press(raw_id=f"{PKG}:id/nav_profile")
        d.tap(d.wait(lambda: d.find("btnMeAdmin"), 60, "btnMeAdmin"))
        d.wait(lambda: d.find_any(text="Tổng quan", exact=True), 90, "admin_opened")
        assert "AdminActivity" in d.top_activity()

    def logout():
        d.press(raw_id=f"{PKG}:id/nav_profile")
        d.press(raw_id=f"{PKG}:id/btnMeProfile")
        d.tap(d.seek(raw_id=f"{PKG}:id/btnLogout"))
        d.press(raw_id="android:id/button1")
        d.wait(lambda: d.find("etEmail"), 60, "login_after_logout")

    def nav(label):
        d.hide_keyboard()
        for n in d.nodes():
            if n.get("text") == label and int(re.findall(r"\d+", n.get("bounds"))[1]) > 1500:
                d.tap(n)
                time.sleep(1.5)
                return
        raise TimeoutError("nav:" + label)

    def search(value):
        node = d.wait(lambda: d.find("adminSearch"), 30, "adminSearch")
        d.enter(node, value)
        d.sh("input", "keyevent", "66")
        time.sleep(2.5)

    def audit_rows(entity_id=None, action=None, since=None):
        q = db.table("audit_logs").select("action,entity,entity_id,before,after,actor_id,created_at")
        if entity_id is not None:
            q = q.eq("entity_id", str(entity_id))
        if action:
            q = q.eq("action", action)
        if since:
            q = q.gte("created_at", since)
        return q.order("created_at").limit(200).execute().data

    def food_row(code=food_code):
        rows = db.table("foods").select("*").eq("code", code).execute().data
        return rows[0] if rows else None

    # ---------- 1. Ma trận 5 tài khoản: đăng nhập, menu, đăng xuất thật giữa các tài khoản ----------
    def matrix():
        d.sh("pm", "clear", PKG)
        d.sh("monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
        for label, role in ACCOUNTS:
            login(label)
            d.press(raw_id=f"{PKG}:id/nav_profile")
            time.sleep(4)
            if role == "user":
                d.wait(lambda: d.find("btnMeProfile"), 30, "me")
                assert d.find("btnMeAdmin") is None, label + " thấy mục Quản trị"
                d.seek(raw_id=f"{PKG}:id/btnMeAiSettings")
                assert d.find("btnMeAdmin") is None, label + " thấy mục Quản trị sau khi cuộn"
                d.top()
                run.ok("matrix_" + label, role=role, admin_entry=False)
            else:
                open_admin()
                d.wait(lambda: d.find_any(text="Tổng người dùng"), 90, "dashboard")
                shown = [t for t in ("Tổng quan", "Món ăn", "Người dùng", "Nhật ký")
                         if any(n.get("text") == t and int(re.findall(r"\d+", n.get("bounds"))[1]) > 1500 for n in d.nodes())]
                assert shown == ADMIN_MENU[role], f"{label} menu {shown}"
                secure = d.secure_window()
                d.press(text="30 ngày")
                d.wait(lambda: d.find_any(text="30 ngày qua"), 60, "dashboard_30")
                run.ok("matrix_" + label, role=role, admin_entry=True, menu=shown, flag_secure=secure)
                d.sh("input", "keyevent", "4")
                d.wait(lambda: d.find("nav_profile"), 30, "back_main")
            logout()
            assert d.find_any(text="Tổng người dùng") is None

    # ---------- 2. Món, alias, xóa mềm, khôi phục (content_admin) ----------
    def foods():
        fresh("admin_2")
        open_admin()
        nav("Món ăn")
        d.wait(lambda: d.find_any(text="Thêm món"), 60, "foods_list")
        search("pho")
        d.wait(lambda: d.find_any(text="kết quả") or d.find_any(text="Không có"), 60, "search_pho")
        run.ok("food_search_ascii", result=next((t for t in d.texts() if "kết quả" in t), "rỗng"))
        d.press(text="Thêm món")
        d.wait(lambda: d.find_any(text="Thêm món mới"), 60, "editor")
        name = f"<b>Mon thu {tag}</b>"
        d.fill("Tên món tiếng Việt", name)
        d.fill("Mã món", food_code)
        d.fill("Nhóm món", "gd9b-test")
        # Xoay giữ draft
        rotation_before.append(d.sh("settings", "get", "system", "accelerometer_rotation").strip())
        d.sh("settings", "put", "system", "accelerometer_rotation", "0")
        d.sh("settings", "put", "system", "user_rotation", "1")
        time.sleep(3)
        d.top()
        kept = any(name in t for t in d.texts())
        d.sh("settings", "put", "system", "user_rotation", "0")
        time.sleep(3)
        d.top()
        assert kept and any(name in t for t in d.texts()), "mất draft khi xoay"
        run.ok("food_draft_survives_rotation")
        # Tổng macro vượt 100,5 bị chặn trước khi gửi
        d.fill("Năng lượng", "500")
        d.fill("Protein", "60")
        d.fill("Carb", "60")
        d.fill("Chất béo", "5")
        d.fill("Nguồn tham chiếu", "GD9B")
        d.press(raw_id=f"{PKG}:id/adminSave")
        time.sleep(2)
        assert food_row() is None, "macro sai vẫn ghi"
        run.ok("food_macro_over_limit_blocked_no_write")
        d.fill("Protein", "10")
        d.fill("Carb", "20")
        d.press(raw_id=f"{PKG}:id/adminSave")
        d.wait(lambda: d.find_any(text="Đã lưu"), 60, "saved_dialog")
        assert any("Kcal" in t for t in d.texts()), "thiếu cảnh báo kcal của server"
        d.press(raw_id="android:id/button1")
        row = food_row()
        assert row and row["name_vi"] == name and float(row["kcal_100g"]) == 500
        run.ok("food_create_kcal_warning_literal_html", db_name_literal=True)
        food_id = row["id"]
        d.wait(lambda: d.find_any(text="Chỉnh sửa món"), 30, "edit_mode")
        d.top(6)
        assert any(t == name for t in d.texts()), "tên HTML không hiện nguyên chữ"
        run.ok("food_html_shown_as_text")
        # Alias
        alias = f"alias {tag}"
        d.fill("Alias mới", alias)
        d.tap(d.seek(text="Thêm", exact=True))
        def alias_exists():
            # Trigger luôn thêm alias theo tên món, nên chỉ xét đúng alias vừa tạo.
            rows = db.table("food_aliases").select("alias").eq("food_id", food_id).execute().data
            return any(a["alias"] == alias for a in rows)
        d.wait(alias_exists, 60, "alias_added")
        d.seek(desc="Xóa alias: " + alias)
        d.press(desc="Xóa alias: " + alias)
        d.wait_for(30, raw_id="android:id/button1")
        d.press(raw_id="android:id/button2")
        time.sleep(1)
        assert alias_exists(), "Hủy vẫn xóa alias"
        d.press(desc="Xóa alias: " + alias)
        d.press(raw_id="android:id/button1")
        d.wait(lambda: not alias_exists(), 60, "alias_deleted")
        run.ok("alias_add_cancel_delete")
        # Xóa mềm / khôi phục
        d.tap(d.seek(text="Xóa mềm món"))
        d.press(raw_id="android:id/button1")
        d.wait(lambda: food_row()["is_deleted"] is True, 60, "soft_deleted")
        time.sleep(2)
        d.sh("input", "keyevent", "4")
        d.wait(lambda: d.find_any(text="Thêm món"), 60, "list_after_delete")
        search(f"mon thu {tag}")  # Backend tìm theo tên/alias, không tìm theo mã món.
        # Ô tìm kiếm cũng chứa mã món, nên chỉ xét các dòng kết quả.
        row_id = f"{PKG}:id/adminRowSubtitle"
        assert d.find_any(raw_id=row_id) is None, "món đã xóa vẫn ở danh sách đang dùng"
        d.press(raw_id=f"{PKG}:id/adminFilterToggle")
        d.tap(d.seek(text="Món đã xóa mềm"))
        d.tap(d.seek(raw_id=f"{PKG}:id/adminFilterApply"))
        row = d.wait(lambda: d.find_any(raw_id=row_id), 60, "found_in_deleted_filter")
        assert food_code in row.get("text"), "dòng lọc đã xóa không phải món đang thử"
        d.tap(row)
        d.tap(d.wait(lambda: d.seek(text="Khôi phục món"), 60, "restore_button"))
        d.press(raw_id="android:id/button1")
        d.wait(lambda: food_row()["is_deleted"] is False, 60, "restored")
        run.ok("food_soft_delete_filter_restore")
        actions = [r["action"] for r in audit_rows(entity_id=food_id)]
        for needed in ("foods.save", "foods.delete", "foods.restore"):
            assert needed in actions, "thiếu audit " + needed
        alias_audit = [r for r in audit_rows(since=report["checked_at"]) if r["action"].startswith("aliases.")]
        assert {"aliases.add", "aliases.delete"} <= {r["action"] for r in alias_audit}
        with_diff = [r for r in audit_rows(entity_id=food_id) if r["action"] == "foods.delete"]
        assert with_diff and with_diff[0]["before"]["is_deleted"] is False and with_diff[0]["after"]["is_deleted"] is True
        run.ok("food_audit_before_after", actions=sorted(set(actions)), actor_matches=with_diff[0]["actor_id"] == people["admin_2"]["id"])

    # ---------- 3. CSV thật qua trình chọn file hệ thống (SAF) ----------
    def pick(name):
        d.wait(lambda: d.find_any(text="Nhập CSV"), 30, "csv_button")
        d.press(text="Nhập CSV")
        d.wait(lambda: "documentsui" in d.top_activity().lower() or "picker" in d.top_activity().lower(), 30, "saf_opened")
        time.sleep(2)
        if d.find_any(text=name) is None:
            # Ngăn kéo còn trượt thì tọa độ đọc được đã lệch, cú bấm chỉ đóng ngăn kéo: chờ lâu hơn và thử lại.
            for attempt in range(3):
                d.press(desc="Show roots")
                time.sleep(3)
                d.press(text="Downloads")
                time.sleep(3)
                if d.find_any(text="Files in Downloads") is not None:
                    break
            else:
                raise TimeoutError("saf_downloads")
        d.tap(d.seek(text=name, turns=6))
        d.wait(lambda: PKG in d.top_activity(), 30, "saf_returned")

    def csv_flow():
        files = write_csvs(csv_dir, tag)
        for name in files:
            subprocess.run([adb, "push", str(csv_dir / name), f"{DEVICE_DIR}/{name}"], capture_output=True, check=True)
            pushed.append(name)
        # adb push không báo MediaStore, trình chọn file sẽ không thấy file nếu chưa quét lại.
        d.sh("content", "call", "--uri", "content://media", "--method", "scan_volume", "--arg", "external_primary", check=False)
        time.sleep(3)
        fresh("admin_2")
        open_admin()
        nav("Món ăn")
        # Quá 2 MiB: app chặn trước khi gửi
        pick(f"gd9b_{tag}_big.csv")
        d.wait(lambda: d.find_any(text="vượt 2 MiB"), 60, "too_large")
        run.ok("csv_over_2mib_rejected_on_device")
        d.press(text="Đóng xem trước")
        # Quá 1000 dòng: server từ chối
        pick(f"gd9b_{tag}_rows.csv")
        d.wait(lambda: d.find_any(text="không hợp lệ") or d.find_any(text="1000"), 90, "too_many_rows")
        assert food_row(f"gd9b-app-{tag}-m0") is None
        run.ok("csv_over_1000_rows_rejected")
        d.press(text="Đóng xem trước")
        # Thiếu cột, trùng mã: lỗi theo dòng, không cho nhập
        pick(f"gd9b_{tag}_nocol.csv")
        d.wait(lambda: d.find_any(text="Lỗi: 1"), 60, "missing_col_error")
        assert d.seek(text="Có dòng lỗi") is not None
        d.tap(d.seek(text="Hủy xem trước"))
        d.top()
        pick(f"gd9b_{tag}_dup.csv")
        d.wait(lambda: d.find_any(text="Lỗi: "), 60, "dup_error")
        assert any("Trùng" in t for t in d.texts()) or d.seek(text="Trùng")
        assert food_row(f"gd9b-app-{tag}-d") is None
        d.tap(d.seek(text="Hủy xem trước"))
        d.top()
        run.ok("csv_missing_column_and_duplicate_row_errors")
        # Hủy không ghi
        pick(f"gd9b_{tag}_cancel.csv")
        d.wait(lambda: d.find_any(text="Thêm mới: 1"), 60, "cancel_preview")
        assert food_row(f"gd9b-app-{tag}-x") is None, "preview đã ghi dữ liệu"
        d.tap(d.seek(text="Hủy xem trước"))
        time.sleep(1)
        assert food_row(f"gd9b-app-{tag}-x") is None
        d.top()
        run.ok("csv_preview_and_cancel_do_not_write")
        # Hợp lệ: cảnh báo kcal, ký tự HTML, lọc rồi nhập toàn bộ
        pick(f"gd9b_{tag}_ok.csv")
        d.wait(lambda: d.find_any(text="Thêm mới: 3"), 60, "ok_preview")
        assert d.find_any(text="Cảnh báo: 1") is not None
        d.tap(d.seek(text="Cảnh báo (1)"))
        time.sleep(2)
        confirm = d.seek(text="Nhập 3 dòng")
        d.tap(confirm)
        assert d.wait_for(30, text="3 dòng đã xem trước") is not None
        d.press(raw_id="android:id/button1")
        d.wait(lambda: all(food_row(f"gd9b-app-{tag}-{c}") for c in "abc"), 90, "committed_all_including_filtered")
        assert food_row(f"gd9b-app-{tag}-c")["name_vi"] == f"<i>Csv C {tag}</i>"
        since_commit = [r for r in audit_rows(since=report["checked_at"]) if r["action"] == "foods.commit"]
        assert len(since_commit) >= 3
        run.ok("csv_commit_all_rows_despite_filter_audited", audit_rows=len(since_commit))
        # Mất mạng lúc nhập rồi thử lại: không ghi trùng. Cắt adb reverse tương đương backend không tới được.
        time.sleep(2)
        d.top()
        pick(f"gd9b_{tag}_retry.csv")
        d.wait(lambda: d.find_any(text="Thêm mới: 1"), 60, "retry_preview")
        subprocess.run([adb, "reverse", "--remove", "tcp:8000"], capture_output=True, check=False)
        d.tap(d.seek(text="Nhập 1 dòng"))
        d.press(raw_id="android:id/button1")
        time.sleep(8)
        assert food_row(f"gd9b-app-{tag}-r") is None
        reverse()
        d.tap(d.seek(text="Nhập 1 dòng"))
        d.press(raw_id="android:id/button1")
        d.wait(lambda: food_row(f"gd9b-app-{tag}-r"), 90, "commit_after_retry")
        rows = db.table("foods").select("id").eq("code", f"gd9b-app-{tag}-r").execute().data
        assert len(rows) == 1
        run.ok("csv_commit_network_cut_then_retry_single_row")

    # ---------- 4. Người dùng ----------
    def open_user(label):
        d.wait(lambda: d.find("adminSearch"), 60, "users_list")
        search(people[label]["email"])
        # Bấm theo tên hiển thị: ô tìm kiếm cũng đang chứa email nên tìm theo email sẽ trúng ô đó.
        d.tap(d.wait(lambda: d.find_any(text="GD9B " + label, exact=True), 60, "user_row"))
        d.wait(lambda: d.find_any(text="Mã người dùng"), 60, "user_detail")

    def profile_of(label):
        return db.table("profiles").select("role,is_locked").eq("id", people[label]["id"]).execute().data[0]

    def users():
        fresh("admin_3")
        open_admin()
        nav("Người dùng")
        open_user("user_1")
        labels = [t for t in d.texts() if t in ("Mã người dùng", "Email", "Vai trò", "Trạng thái", "Ngày tạo")]
        assert len(labels) >= 4
        assert not any(k in " ".join(d.texts()) for k in ("Cân nặng", "Chiều cao", "Ngày sinh"))
        assert d.seek(text="Khóa tài khoản", turns=3) is not None
        assert d.find_any(text="Đổi vai trò") is None, "support thấy đổi vai trò"
        run.ok("user_detail_minimal_fields_support_no_role_change")
        # Lý do quá ngắn bị chặn, DB không đổi
        d.press(text="Khóa tài khoản")
        reason = d.wait(lambda: d.field("Lý do bắt buộc"), 30, "reason_field")
        d.enter(reason, "abc")
        d.press(raw_id="android:id/button1")
        d.wait(lambda: d.find_any(text="Nhập lý do 5"), 20, "reason_error")
        assert profile_of("user_1")["is_locked"] is False
        d.enter(d.field("abc"), "de kiem thu GD9B")
        d.press(raw_id="android:id/button1")
        d.wait(lambda: profile_of("user_1")["is_locked"] is True, 60, "locked")
        with httpx.Client(timeout=60, base_url=f"http://127.0.0.1:{port}") as client:
            denied = client.post("/auth/login", json={"email": people["user_1"]["email"], "password": people["user_1"]["password"]})
            status = denied.status_code
            if status == 200:
                probe = client.get("/me", headers={"Authorization": "Bearer " + denied.json()["access_token"]})
                status = probe.status_code
        assert status in (401, 403), f"tài khoản khóa vẫn dùng được: {status}"
        # Thao tác ghi thành công thì app đóng chi tiết, về danh sách.
        open_user("user_1")
        d.tap(d.wait(lambda: d.seek(text="Mở khóa tài khoản", turns=3), 30, "unlock_btn"))
        d.enter(d.wait(lambda: d.field("Lý do bắt buộc"), 30, "unlock_reason"), "mo khoa kiem thu GD9B")
        d.press(raw_id="android:id/button1")
        d.wait(lambda: profile_of("user_1")["is_locked"] is False, 60, "unlocked")
        locks = [r for r in audit_rows(entity_id=people["user_1"]["id"]) if r["action"] == "users.lock"]
        assert len(locks) >= 2
        run.ok("user_lock_unlock_reason_required_login_blocked", blocked_status=status, audit_rows=len(locks))
        # Support không xử lý admin
        open_user("admin_1")
        assert d.seek(text="chỉ được xem", turns=3) is not None
        assert d.find_any(text="Khóa tài khoản") is None
        run.ok("support_cannot_act_on_admin_ui")
        # super_admin: đổi vai trò có lý do, tự khóa bị chặn
        fresh("admin_1")
        open_admin()
        nav("Người dùng")
        open_user("user_2")
        d.tap(d.seek(text="Đổi vai trò"))
        d.press(text="Hỗ trợ")
        d.enter(d.wait(lambda: d.field("Lý do bắt buộc"), 30, "role_reason"), "doi vai tro kiem thu")
        d.press(raw_id="android:id/button1")
        d.wait(lambda: profile_of("user_2")["role"] == "support", 60, "role_changed")
        rpc_role("user_2", "user")
        roles = [r for r in audit_rows(entity_id=people["user_2"]["id"]) if r["action"] == "users.role"]
        assert roles and roles[-1]["before"]["role"] != roles[-1]["after"]["role"]
        run.ok("super_admin_role_change_with_reason_audited")
        open_user("admin_1")
        d.tap(d.seek(text="Khóa tài khoản", turns=3))
        d.enter(d.wait(lambda: d.field("Lý do bắt buộc"), 30, "self_reason"), "thu tu khoa GD9B")
        d.press(raw_id="android:id/button1")
        time.sleep(5)
        assert profile_of("admin_1")["is_locked"] is False, "tự khóa được"
        after = d.top_activity().split("/")[-1]
        run.ok("self_lock_blocked_by_server", activity_after=after, stayed_in_admin="AdminActivity" in after)

    # ---------- 5. Audit trong app ----------
    def audit_ui():
        fresh("admin_1")
        open_admin()
        nav("Nhật ký")
        search("foods.delete")
        d.wait(lambda: d.find_any(text="foods.delete"), 60, "audit_filtered")
        assert not any(t in ("Sửa", "Xóa") for t in d.texts()), "audit có nút sửa/xóa"
        d.press(text="Xem thay đổi")
        d.wait(lambda: d.find_any(text="is_deleted") or d.seek(text="is_deleted"), 30, "diff_open")
        run.ok("audit_ui_filter_diff_read_only")
        d.top()
        field = d.wait(lambda: d.find("adminFilterToggle"), 30, "filter_toggle")
        d.tap(field)
        d.fill("Đối tượng", "foods")
        d.fill("Từ thời điểm", "2026-10-01T00:00:00+07:00")
        d.tap(d.seek(raw_id=f"{PKG}:id/adminFilterApply"))
        d.wait(lambda: d.find_any(text="kết quả"), 60, "audit_entity_filter")
        run.ok("audit_ui_entity_time_filter", result=next((t for t in d.texts() if "kết quả" in t), ""))

    # ---------- 6. Đổi quyền khi app đang chạy ----------
    def permission_change():
        # Foreground: thao tác kế tiếp nhận 403 và về phần người dùng
        fresh("admin_3")
        open_admin()
        nav("Người dùng")
        d.wait(lambda: d.find("adminSearch"), 30, "users_ready")
        rpc_role("admin_3", "user")
        nav("Tổng quan")
        d.wait(lambda: "AdminActivity" not in d.top_activity() or d.find_any(text="Đăng nhập"), 60, "fg_403_exit")
        where = d.top_activity().split("/")[-1]
        assert d.find_any(text="Tổng người dùng") is None
        run.ok("role_revoked_foreground_exits_admin", activity=where)
        rpc_role("admin_3", "support")
        # Nền: trở lại phải kiểm tra lại /admin/me, không hiện quyền cũ
        fresh("admin_2")
        open_admin()
        d.sh("input", "keyevent", "KEYCODE_HOME")
        time.sleep(2)
        rpc_role("admin_2", "user")
        d.sh("monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
        d.wait(lambda: "AdminActivity" not in d.top_activity(), 60, "bg_exit")
        assert d.find_any(text="Tổng người dùng") is None
        run.ok("role_revoked_background_resume_exits_admin", activity=d.top_activity().split("/")[-1])
        rpc_role("admin_2", "content_admin")
        # Nâng từ user lên admin khi đang mở app
        fresh("user_1")
        d.press(raw_id=f"{PKG}:id/nav_profile")
        time.sleep(3)
        assert d.find("btnMeAdmin") is None
        rpc_role("user_1", "support")
        d.sh("input", "keyevent", "KEYCODE_HOME")
        time.sleep(1)
        d.sh("monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
        time.sleep(6)
        visible = d.find("btnMeAdmin") is not None
        login_needed = d.find("etEmail") is not None
        rpc_role("user_1", "user")
        run.ok("role_granted_while_running", admin_entry_after_resume=visible, login_required=login_needed)

    # ---------- 7. Phiên: process death, Recents, chụp màn hình, không hoạt động (emulator) ----------
    def session():
        fresh("admin_1")
        open_admin()
        d.wait(lambda: d.find_any(text="Tổng người dùng"), 60, "dash")
        shot = subprocess.run([adb, "exec-out", "screencap", "-p"], capture_output=True, check=False).stdout
        secure = d.secure_window()
        # Không lưu ảnh; so kích thước để phân biệt màn đen (FLAG_SECURE) với nội dung thật.
        run.ok("flag_secure_screencap_emulator", flag_secure=secure, screencap_bytes=len(shot))
        d.sh("input", "keyevent", "KEYCODE_APP_SWITCH")
        time.sleep(2)
        recents = subprocess.run([adb, "exec-out", "screencap", "-p"], capture_output=True, check=False).stdout
        run.ok("recents_captured_size_only", screencap_bytes=len(recents))
        d.sh("input", "keyevent", "KEYCODE_HOME")
        time.sleep(2)
        d.sh("am", "kill", PKG)
        time.sleep(1)
        d.sh("monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
        time.sleep(4)
        if d.find("etEmail") is None:
            d.press(raw_id=f"{PKG}:id/nav_profile")
            d.tap(d.wait(lambda: d.find("btnMeAdmin"), 60, "btnMeAdmin_after_kill"))
            d.wait(lambda: d.find("etEmail"), 60, "login_required_after_process_death")
        assert d.find_any(text="Tổng người dùng") is None
        run.ok("process_death_requires_login_for_admin")
        if args.idle:
            fresh("admin_3")
            open_admin()
            d.wait(lambda: d.find_any(text="Tổng người dùng"), 60, "dash_idle")
            time.sleep(10 * 60 + 15)
            d.wait(lambda: d.find("etEmail"), 30, "login_after_idle")
            run.ok("idle_10_minutes_real_wait_requires_login")

    try:
        actor = (db.table("profiles").select("id").eq("role", "super_admin").eq("is_locked", False)
                 .limit(1).execute().data[0]["id"])
        people["root"] = actor
        for label, role in ACCOUNTS:
            email = f"gd9b-app-{uuid.uuid4().hex[:10]}@nutrisnap.test"
            password = "Gd9b" + secrets.token_hex(12) + "Aa1"
            uid = db.auth.admin.create_user({"email": email, "password": password, "email_confirm": True,
                                             "user_metadata": {"accepted_terms": "true"}}).user.id
            people[label] = {"id": uid, "email": email, "password": password}
            db.table("profiles").update({"display_name": "GD9B " + label, "gender": "male", "birth_date": "1990-01-01",
                                         "height_cm": 170, "weight_kg": 65, "activity_level": "light"}).eq("id", uid).execute()
            db.table("goals").insert({"user_id": uid, "goal_type": "maintain", "daily_kcal": 2000}).execute()
            if role != "user":
                rpc_role(label, role)
        with socket.socket() as sock:
            sock.bind(("127.0.0.1", 0))
            port = sock.getsockname()[1]
        (BACKEND / ".tools").mkdir(exist_ok=True)
        api_log = open(BACKEND / ".tools/gd9b_app_api.log", "w", encoding="utf-8")
        process = subprocess.Popen([sys.executable, "-m", "uvicorn", "app.main:app", "--host", "127.0.0.1", "--port", str(port)],
                                   cwd=BACKEND, env={**os.environ, "ADMIN_REQUIRE_MFA": "false", "PYTHONUNBUFFERED": "1"},
                                   stdout=api_log, stderr=api_log, creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0))
        with httpx.Client(timeout=30) as client:
            d.wait(lambda: _health(client, f"http://127.0.0.1:{port}"), 60, "local_api")
        if not args.skip_build:
            build = subprocess.run(["cmd.exe", "/c", str(ROOT / "gradlew.bat"), "assembleDebug",
                                    "-PnutrisnapDebugBaseUrl=http://127.0.0.1:8000/", "--console=plain"],
                                   cwd=ROOT, capture_output=True, text=True, encoding="utf-8", errors="replace", timeout=900,
                                   env={**os.environ, "ORG_GRADLE_PROJECT_nutrisnapDebugSupabaseUrl": settings.supabase_url,
                                        "ORG_GRADLE_PROJECT_nutrisnapDebugSupabasePublishableKey": publishable})
            assert build.returncode == 0, "build_failed"
        report["apk_built_this_run"] = not args.skip_build
        report["apk_sha256"] = hashlib.sha256((ROOT / "app/build/outputs/apk/debug/app-debug.apk").read_bytes()).hexdigest()
        subprocess.run([adb, "install", "-r", str(ROOT / "app/build/outputs/apk/debug/app-debug.apk")], capture_output=True, check=True)
        reverse()
        phases = {"matrix": matrix, "foods": foods, "csv": csv_flow, "users": users, "audit": audit_ui,
                  "permission": permission_change, "session": session}
        wanted = [p for p in args.only.split(",") if p] or list(phases)
        for name in wanted:
            run.phase(name, phases[name])
    except Exception as error:
        report["fatal"] = {"type": type(error).__name__, "error": scrub(error)}
    finally:
        d.sh("settings", "put", "system", "user_rotation", "0", check=False)
        if rotation_before and rotation_before[0] in ("0", "1"):
            d.sh("settings", "put", "system", "accelerometer_rotation", rotation_before[0], check=False)
        d.sh("pm", "clear", PKG, check=False)
        d.sh("rm", "-f", "/sdcard/gd9b_ui.xml", *[f"{DEVICE_DIR}/{n}" for n in pushed], check=False)
        subprocess.run([adb, "reverse", "--remove", "tcp:8000"], capture_output=True, check=False)
        shutil.rmtree(csv_dir, ignore_errors=True)
        if process:
            process.terminate()
            process.wait(timeout=15)
        # Chỉ dọn fixture của lượt này: mã món mang run_id, tài khoản theo id đã tạo; không quét theo tiền tố chung.
        cleanup = {"run_id": tag, "foods": 0, "accounts": 0}
        prefix = f"gd9b-app-{tag}"
        try:
            for row in db.table("foods").select("id").like("code", prefix + "%").execute().data:
                db.table("food_aliases").delete().eq("food_id", row["id"]).execute()
                db.table("foods").delete().eq("id", row["id"]).execute()
                cleanup["foods"] += 1
            cleanup["foods_left"] = len(db.table("foods").select("id").like("code", prefix + "%").execute().data)
        except Exception as error:
            cleanup["foods_error"] = type(error).__name__
        for label, _ in ACCOUNTS:
            if label in people:
                try:
                    db.auth.admin.delete_user(people[label]["id"])
                    cleanup["accounts"] += 1
                except Exception as error:
                    cleanup["accounts_error"] = type(error).__name__
        report["cleanup"] = cleanup
        report["cleanup_failed"] = bool(cleanup.get("foods_error") or cleanup.get("accounts_error") or cleanup.get("foods_left"))
    target = ROOT / "docs/eval/gd9b_app_live.json"
    if args.only and target.exists():
        # Gộp với phase cũ chỉ khi cùng SHA-256 mã nguồn; giữ riêng thời điểm, môi trường, cleanup của từng lượt.
        old = json.loads(target.read_text(encoding="utf-8"))
        if old.get("source", {}).get("sha256") == source["sha256"]:
            rerun = {p["phase"] for p in report["phases"]}
            kept = {p.get("run_id") for p in old["phases"] if p["phase"] not in rerun}
            report["runs"] = [r for r in old.get("runs", []) if r["run_id"] in kept]
            report["phases"] = [p for p in old["phases"] if p["phase"] not in rerun] + report["phases"]
            report["steps"] = [x for x in old["steps"] if x.get("phase") not in rerun] + report["steps"]
    this_run = {k: report.get(k) for k in ("run_id", "checked_at", "environment", "cleanup", "cleanup_failed",
                                           "apk_built_this_run", "apk_sha256", "fatal")}
    report.setdefault("runs", []).append(this_run)
    report["cleanup_failed"] = any(r.get("cleanup_failed") for r in report["runs"])
    summarize(report)
    target.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"acceptance": report["acceptance"], "selected_phases_passed": report["selected_phases_passed"],
                      "missing": report["missing_phases"], "phases": [(p["phase"], p["passed"]) for p in report["phases"]],
                      "cleanup_failed": report["cleanup_failed"], "fatal": report.get("fatal")}, ensure_ascii=False))
    return 0 if report["passed"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
