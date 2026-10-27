"""Nghiệm thu GĐ9A: tách tiến trình offline/live, không coi test bị skip là đạt."""
import argparse
import hashlib
import importlib.util
import json
import os
import subprocess
import sys
from datetime import datetime, timezone
from email.utils import parsedate_to_datetime
from pathlib import Path
from urllib.parse import unquote, urlparse
from xml.etree import ElementTree as ET

BACKEND = Path(__file__).resolve().parents[1]
ROOT = BACKEND.parent
sys.path.insert(0, str(BACKEND))


def load_test_env(path: Path) -> None:
    """Chỉ nạp cấu hình backend/test; không cho file env thay biến chạy Python/shell."""
    from dotenv import dotenv_values

    allowed = {"APP_ENV", "LOG_LEVEL", "ADMIN_REQUIRE_MFA", "SUPABASE_URL",
               "SUPABASE_PUBLISHABLE_KEY", "SUPABASE_SECRET_KEY", "SUPABASE_JWT_SECRET",
               "GD9_TEST_PROJECT_REF", "GD9_SUPER_ADMIN_ACCESS_TOKEN",
               "GD9_SQL_TEST_DATABASE_URL", "RUN_LIVE_TESTS", "GD9_SQL_TESTS"}
    if not path.is_file():
        raise ValueError("Không tìm thấy file cấu hình test")
    for name, value in dotenv_values(path).items():
        if name in allowed and value is not None:
            os.environ[name] = value


def validate_sql_evidence(path: Path, supabase_url: str) -> dict:
    """Chỉ dùng kết quả SQL thật của cùng project và đúng phiên bản mã nguồn."""
    try:
        evidence = json.loads(path.read_text(encoding="utf-8"))
        hostname = urlparse(supabase_url).hostname or ""
        if hostname != evidence["project_ref"] + ".supabase.co":
            raise ValueError()
        if (evidence["status"] != "sql_checks_passed_api_pending"
                or evidence["sql_security_suite"]["passed"] is not True
                or any(evidence.get(name) is not True for name in
                       ("migration12_applied", "migration12_repeat", "restored"))
                or any(evidence["rollback"].get(name) is not True for name in
                       ("admin_rpc_removed", "session_guard_kept", "imports_kept"))
                or any(evidence["cleanup"].get(name) != 0 for name in
                       ("remaining_profiles", "remaining_foods", "remaining_audits"))):
            raise ValueError()
        for key, relative_path in (("migration_sha256", "supabase/12_gd9a_admin.sql"),
                                   ("sql_test_sha256", "supabase/tests/gd9a_admin_test.sql")):
            if evidence[key] != hashlib.sha256((ROOT / relative_path).read_bytes()).hexdigest():
                raise ValueError()
        checked_at = datetime.fromisoformat(evidence["checked_at"])
        age = (datetime.now(timezone.utc) - checked_at).total_seconds()
        if not 0 <= age <= 72 * 3600:
            raise ValueError()
    except (OSError, KeyError, TypeError, ValueError, AttributeError):
        raise ValueError("Bằng chứng SQL thiếu, quá 72 giờ, khác project hoặc không khớp mã nguồn") from None
    return {"verified": True, "project_ref": evidence["project_ref"],
            "checked_at": evidence["checked_at"], "migration_sha256": evidence["migration_sha256"],
            "sql_test_sha256": evidence["sql_test_sha256"], "execution": evidence["execution"]}


def sql_dsn_matches_project(dsn: str, project_ref: str) -> bool:
    """Không để DSN SQL trỏ production trong khi API URL trỏ project test."""
    try:
        parsed = urlparse(dsn)
        if not project_ref or parsed.scheme not in ("postgres", "postgresql"):
            return False
        hostname = parsed.hostname or ""
        return (hostname == f"db.{project_ref}.supabase.co"
                or (hostname.endswith(".pooler.supabase.com")
                    and unquote(parsed.username or "") == f"postgres.{project_ref}"))
    except ValueError:
        return False


def missing_live_requirements(sql_evidence: dict | None = None) -> list[str]:
    from pydantic import ValidationError
    from app.core.config import Settings

    missing = []
    try:
        settings = Settings(_env_file=BACKEND / ".env")
    except ValidationError as exc:
        # Chỉ xuất tên biến, không xuất input_value có thể chứa khóa bí mật.
        missing.extend(str(error["loc"][0]).upper() for error in exc.errors())
    else:
        if settings.supabase_url in ("https://your-project-ref.supabase.co", "https://test-project.supabase.co"):
            missing.append("SUPABASE_URL (cần project test thật)")
        for field in ("supabase_publishable_key", "supabase_secret_key"):
            value = getattr(settings, field).get_secret_value()
            if not value.strip() or value.startswith(("sb_publishable_xxx", "sb_secret_xxx")) or value in (
                    "sb_publishable_test", "sb_secret_test"):
                missing.append(field.upper())
        secret = settings.supabase_secret_key.get_secret_value()
        if secret and (secret.startswith("sb_publishable_")
                       or secret == settings.supabase_publishable_key.get_secret_value()):
            missing.append("SUPABASE_SECRET_KEY (cần secret/service_role, không dùng publishable key)")
        if settings.admin_require_mfa:
            missing.append("ADMIN_REQUIRE_MFA=false (chỉ tiến trình test RBAC)")
        expected_ref = os.environ.get("GD9_TEST_PROJECT_REF", "").strip()
        if not expected_ref or urlparse(settings.supabase_url).hostname != expected_ref + ".supabase.co":
            missing.append("GD9_TEST_PROJECT_REF (phải khớp project test trong SUPABASE_URL)")
        sql_dsn = os.environ.get("GD9_SQL_TEST_DATABASE_URL", "")
        if not sql_evidence and sql_dsn and not sql_dsn_matches_project(sql_dsn, expected_ref):
            missing.append("GD9_SQL_TEST_DATABASE_URL (DSN phải thuộc cùng project test)")
    for name in (("GD9_SUPER_ADMIN_ACCESS_TOKEN",) if sql_evidence else
                 ("GD9_SUPER_ADMIN_ACCESS_TOKEN", "GD9_SQL_TEST_DATABASE_URL")):
        if not os.environ.get(name, "").strip():
            missing.append(name)
    for name in (("RUN_LIVE_TESTS",) if sql_evidence else ("RUN_LIVE_TESTS", "GD9_SQL_TESTS")):
        if os.environ.get(name) != "1":
            missing.append(name + "=1")
    if not sql_evidence and importlib.util.find_spec("psycopg") is None:
        missing.append("driver psycopg[binary] (chỉ cần cho test SQL)")
    return sorted(set(missing))


def read_result(path: Path, returncode: int) -> dict:
    counts = {"tests": 0, "failures": 0, "errors": 0, "skipped": 0}
    try:
        root = ET.parse(path).getroot()
        suites = [root] if root.tag == "testsuite" else root.findall(".//testsuite")
        for suite in suites:
            for name in counts:
                counts[name] += int(suite.get(name, "0"))
    except (OSError, ValueError, ET.ParseError):
        return {"passed": False, "returncode": returncode, "reason": "Không đọc được kết quả JUnit"}
    passed = returncode == 0 and counts["tests"] > 0 and not any(
        counts[k] for k in ("failures", "errors", "skipped"))
    return {"passed": passed, "returncode": returncode, **counts}


def check_live_clock() -> dict:
    """Phát hiện lệch giờ trước khi tạo fixture; không nới kiểm tra JWT/TOTP."""
    import httpx
    from app.core.config import Settings

    settings = Settings()
    started = datetime.now(timezone.utc)
    response = httpx.get(settings.supabase_url + "/auth/v1/health", headers={
        "apikey": settings.supabase_publishable_key.get_secret_value(),
    }, timeout=15)
    response.raise_for_status()
    ended = datetime.now(timezone.utc)
    server = parsedate_to_datetime(response.headers["date"])
    if server.tzinfo is None:
        raise ValueError("Server không trả thời gian có múi giờ")
    midpoint = started + (ended - started) / 2
    skew = (server - midpoint).total_seconds()
    return {"passed": abs(skew) <= 10, "server_minus_local_seconds": round(skew, 2),
            "round_trip_seconds": round((ended - started).total_seconds(), 2)}


def run_suite(name: str, target: str, pytest_args: tuple[str, ...] = ()) -> dict:
    work = BACKEND / ".tools/gd9a_acceptance"
    work.mkdir(parents=True, exist_ok=True)
    junit = work / (name + ".xml")
    # Tên file riêng từng lần: không đọc nhầm báo cáo cũ nếu pytest lỗi trước collection.
    junit = junit.with_name(name + "-" + datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%S%f") + ".xml")
    outcome = subprocess.run(
        [sys.executable, "-m", "pytest", target, "-q", "--tb=short", "--junitxml=" + str(junit),
         "-o", "junit_logging=all", *pytest_args],
        cwd=BACKEND, capture_output=True, text=True, encoding="utf-8", errors="replace", check=False,
    )
    result = read_result(junit, outcome.returncode)
    # Không in stdout/stderr của test live: assertion có thể chứa token/tài khoản tạm.
    print(name + ": " + json.dumps(result, ensure_ascii=True), flush=True)
    return result


def main(argv=None) -> int:
    parser = argparse.ArgumentParser(description="Nghiem thu tu dong GD9A, khong in khoa bi mat")
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--offline", action="store_true", help="Chi chay test offline, bao phan live con thieu")
    mode.add_argument("--live", action="store_true", help="Chay offline va Supabase/SQL that")
    parser.add_argument("--test-project", action="store_true", help="Xac nhan dung project test rieng")
    parser.add_argument("--env-file", type=Path, help="File env test rieng, khong sua backend/.env")
    parser.add_argument("--sql-evidence", type=Path,
                        help="Bao cao SQL Editor that, cung project/code, trong 72 gio; thay DSN SQL")
    args = parser.parse_args(argv)
    setup_errors = []
    sql_evidence = None
    try:
        if args.env_file:
            load_test_env(args.env_file.resolve())
        if args.sql_evidence:
            if not args.live:
                raise ValueError("--sql-evidence chỉ dùng cùng --live")
            from app.core.config import Settings
            sql_evidence = validate_sql_evidence(args.sql_evidence.resolve(), Settings().supabase_url)
    except ValueError:
        # Chỉ dùng thông báo do helper tạo; không xuất lỗi validation chứa khóa cấu hình.
        setup_errors.append("Cấu hình test/bằng chứng SQL không hợp lệ")
    missing = (missing_live_requirements(sql_evidence) if args.sql_evidence else missing_live_requirements())
    missing.extend(setup_errors)
    if args.live and not args.test_project:
        missing.append("--test-project (SQL test tam thay vai tro roi rollback)")
    report = {"stage": "GD9A-dot-1", "checked_at": datetime.now(timezone.utc).isoformat(),
              "status": "pending_live", "missing_live_requirements": missing,
              "manual_checks_pending": ["MFA TOTP aal1/aal2", "Upload bucket food-images", "Email reset",
                                        "Migration 12 chay lai va rollback tren project test"]}
    if sql_evidence:
        report["sql_evidence"] = sql_evidence
        report["manual_checks_pending"].remove("Migration 12 chay lai va rollback tren project test")
    if args.live and not missing:
        try:
            report["clock"] = check_live_clock()
            if not report["clock"]["passed"]:
                missing.append("Đồng bộ đồng hồ hệ điều hành với giờ server (JWT/TOTP; sai lệch tối đa 10 giây)")
        except Exception:
            # Không xuất exception HTTP có thể chứa header cấu hình.
            missing.append("Không kiểm tra được giờ Supabase; kiểm tra mạng rồi chạy lại")
    if setup_errors or (args.live and missing):
        report["status"] = "blocked_configuration"
        code = 2
    else:
        offline = run_suite("offline", "tests")
        report["offline"] = offline
        code = 0 if offline["passed"] else 1
        if args.live and offline["passed"]:
            if sql_evidence:
                live = run_suite("live_api", "tests_live/test_gd9a_admin_live.py",
                                 ("-k", "not test_sql_last_admin_and_atomic_audit"))
            else:
                live = run_suite("live", "tests_live/test_gd9a_admin_live.py")
            report["live"] = live
            code = 0 if live["passed"] else 1
            report["status"] = "automated_checks_passed" if code == 0 else "live_checks_failed"
            if live["passed"]:
                # Các case này nằm trong file live, dùng Auth/Storage thật, không mock.
                report["live_checks"] = {"mfa_totp_aal1_aal2": True, "food_image_storage_exif": True}
                for check in ("MFA TOTP aal1/aal2", "Upload bucket food-images"):
                    report["manual_checks_pending"].remove(check)
        elif not offline["passed"]:
            report["status"] = "offline_checks_failed"
    report_name = "gd9a_offline_acceptance.json" if args.offline else "gd9a_acceptance.json"
    destination = ROOT / "docs/eval" / report_name
    destination.parent.mkdir(parents=True, exist_ok=True)
    destination.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print("Report: docs/eval/" + report_name + "; status=" + report["status"])
    for requirement in missing:
        print("Missing: " + requirement.encode("ascii", errors="backslashreplace").decode("ascii"))
    return code


if __name__ == "__main__":
    raise SystemExit(main())
