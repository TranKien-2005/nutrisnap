"""Chặn nghiệm thu xanh giả khi pytest bị skip hoặc thiếu cấu hình live."""
import json
import hashlib
from datetime import datetime, timedelta, timezone
from unittest.mock import Mock

import pytest

from scripts import accept_gd9a as acceptance


@pytest.mark.parametrize("returncode,tests,skipped,failures,passed", [
    (0, 9, 0, 0, True), (0, 9, 9, 0, False), (0, 9, 1, 0, False),
    (0, 0, 0, 0, False), (1, 9, 0, 1, False), (5, 0, 0, 0, False),
])
def test_skipped_or_empty_suite_is_not_accepted(tmp_path, returncode, tests, skipped, failures, passed):
    path = tmp_path / "junit.xml"
    path.write_text(f'<testsuites><testsuite tests="{tests}" skipped="{skipped}" '
                    f'failures="{failures}" errors="0"/></testsuites>', encoding="utf-8")
    assert acceptance.read_result(path, returncode)["passed"] is passed


def test_missing_live_setup_never_starts_tests(tmp_path, monkeypatch):
    monkeypatch.setattr(acceptance, "ROOT", tmp_path)
    monkeypatch.setattr(acceptance, "missing_live_requirements", lambda: ["SUPABASE_URL"])
    run = Mock(side_effect=AssertionError("Không được tạo tài khoản khi chưa sẵn sàng"))
    monkeypatch.setattr(acceptance, "run_suite", run)
    assert acceptance.main(["--live", "--test-project"]) == 2
    run.assert_not_called()
    report = json.loads((tmp_path / "docs/eval/gd9a_acceptance.json").read_text(encoding="utf-8"))
    assert report["status"] == "blocked_configuration"
    assert "live" not in report


def test_live_requires_test_project_confirmation(tmp_path, monkeypatch):
    monkeypatch.setattr(acceptance, "ROOT", tmp_path)
    monkeypatch.setattr(acceptance, "missing_live_requirements", lambda: [])
    run = Mock(side_effect=AssertionError("Chưa xác nhận project test"))
    monkeypatch.setattr(acceptance, "run_suite", run)
    assert acceptance.main(["--live"]) == 2
    run.assert_not_called()


@pytest.fixture
def sql_evidence(tmp_path, monkeypatch):
    monkeypatch.setattr(acceptance, "ROOT", tmp_path)
    values = {}
    for key, relative in (("migration_sha256", "supabase/12_gd9a_admin.sql"),
                          ("sql_test_sha256", "supabase/tests/gd9a_admin_test.sql")):
        source = tmp_path / relative
        source.parent.mkdir(parents=True, exist_ok=True)
        source.write_text("select 1;", encoding="utf-8")
        values[key] = hashlib.sha256(source.read_bytes()).hexdigest()
    evidence = {**values, "status": "sql_checks_passed_api_pending", "project_ref": "test-project",
                "checked_at": (datetime.now(timezone.utc) - timedelta(minutes=1)).isoformat(),
                "execution": "Supabase SQL Editor", "migration12_applied": True,
                "migration12_repeat": True, "restored": True, "sql_security_suite": {"passed": True},
                "rollback": {"admin_rpc_removed": True, "session_guard_kept": True, "imports_kept": True},
                "cleanup": {"remaining_profiles": 0, "remaining_foods": 0, "remaining_audits": 0}}
    path = tmp_path / "sql-evidence.json"
    path.write_text(json.dumps(evidence), encoding="utf-8")
    return path, evidence


def test_sql_editor_evidence_requires_same_project_and_unchanged_code(sql_evidence):
    path, _ = sql_evidence
    assert acceptance.validate_sql_evidence(path, "https://test-project.supabase.co")["verified"] is True
    with pytest.raises(ValueError):
        acceptance.validate_sql_evidence(path, "https://production.supabase.co")
    (acceptance.ROOT / "supabase/12_gd9a_admin.sql").write_text("select 2;", encoding="utf-8")
    with pytest.raises(ValueError):
        acceptance.validate_sql_evidence(path, "https://test-project.supabase.co")


@pytest.mark.parametrize("change", ["failed", "stale", "future", "missing_hash", "leftover_fixture"])
def test_invalid_sql_evidence_is_rejected(sql_evidence, change):
    path, evidence = sql_evidence
    if change == "failed":
        evidence["sql_security_suite"]["passed"] = False
    elif change == "stale":
        evidence["checked_at"] = (datetime.now(timezone.utc) - timedelta(hours=73)).isoformat()
    elif change == "future":
        evidence["checked_at"] = (datetime.now(timezone.utc) + timedelta(hours=1)).isoformat()
    elif change == "missing_hash":
        evidence.pop("sql_test_sha256")
    else:
        evidence["cleanup"]["remaining_profiles"] = 1
    path.write_text(json.dumps(evidence), encoding="utf-8")
    with pytest.raises(ValueError):
        acceptance.validate_sql_evidence(path, "https://test-project.supabase.co")


def test_verified_sql_evidence_still_runs_real_api_suite(sql_evidence, monkeypatch):
    path, _ = sql_evidence
    monkeypatch.setattr(acceptance, "missing_live_requirements", lambda _evidence: [])
    monkeypatch.setattr(acceptance, "check_live_clock", lambda: {"passed": True})
    run = Mock(return_value={"passed": True, "tests": 8, "skipped": 0})
    monkeypatch.setattr(acceptance, "run_suite", run)
    assert acceptance.main(["--live", "--test-project", "--sql-evidence", str(path)]) == 0
    assert run.call_count == 2
    assert run.call_args.args == ("live_api", "tests_live/test_gd9a_admin_live.py",
                                  ("-k", "not test_sql_last_admin_and_atomic_audit"))
    report = json.loads((acceptance.ROOT / "docs/eval/gd9a_acceptance.json").read_text(encoding="utf-8"))
    assert report["sql_evidence"]["verified"] is True


def test_invalid_sql_evidence_never_starts_live_tests(sql_evidence, monkeypatch):
    path, evidence = sql_evidence
    evidence["project_ref"] = "production"
    path.write_text(json.dumps(evidence), encoding="utf-8")
    monkeypatch.setattr(acceptance, "missing_live_requirements", lambda _evidence: [])
    run = Mock(side_effect=AssertionError("Không được gọi Supabase khi evidence sai project"))
    monkeypatch.setattr(acceptance, "run_suite", run)
    assert acceptance.main(["--live", "--test-project", "--sql-evidence", str(path)]) == 2
    run.assert_not_called()


def test_test_env_cannot_set_python_or_shell_variables(tmp_path, monkeypatch):
    path = tmp_path / "test.env"
    path.write_text("SUPABASE_URL=https://test.supabase.co\nPYTHONPATH=untrusted\n", encoding="utf-8")
    monkeypatch.delenv("PYTHONPATH", raising=False)
    monkeypatch.setenv("SUPABASE_URL", "old")
    acceptance.load_test_env(path)
    import os
    assert os.environ["SUPABASE_URL"] == "https://test.supabase.co"
    assert "PYTHONPATH" not in os.environ


@pytest.mark.parametrize("dsn,allowed", [
    ("postgresql://postgres:placeholder@db.testref.supabase.co:5432/postgres", True),
    ("postgresql://postgres.testref:placeholder@aws-1-ap-southeast-1.pooler.supabase.com:5432/postgres", True),
    ("postgresql://postgres:placeholder@db.production.supabase.co:5432/postgres", False),
    ("postgresql://postgres.production:placeholder@aws-1-ap-southeast-1.pooler.supabase.com:5432/postgres", False),
    ("postgresql://postgres:placeholder@localhost/postgres", False),
])
def test_sql_dsn_must_belong_to_the_same_test_project(dsn, allowed):
    assert acceptance.sql_dsn_matches_project(dsn, "testref") is allowed


def test_publishable_key_in_secret_field_blocks_live_setup(monkeypatch):
    monkeypatch.setenv("SUPABASE_PUBLISHABLE_KEY", "sb_publishable_fixture_value")
    monkeypatch.setenv("SUPABASE_SECRET_KEY", "sb_publishable_fixture_value")
    missing = acceptance.missing_live_requirements()
    assert "SUPABASE_SECRET_KEY (cần secret/service_role, không dùng publishable key)" in missing


def test_clock_skew_blocks_live_before_creating_fixtures(tmp_path, monkeypatch):
    monkeypatch.setattr(acceptance, "ROOT", tmp_path)
    monkeypatch.setattr(acceptance, "missing_live_requirements", lambda: [])
    monkeypatch.setattr(acceptance, "check_live_clock", lambda: {
        "passed": False, "server_minus_local_seconds": 61})
    run = Mock()
    monkeypatch.setattr(acceptance, "run_suite", run)
    assert acceptance.main(["--live", "--test-project"]) == 2
    run.assert_not_called()
    report = json.loads((tmp_path / "docs/eval/gd9a_acceptance.json").read_text(encoding="utf-8"))
    assert report["status"] == "blocked_configuration"
    assert report["clock"]["passed"] is False
