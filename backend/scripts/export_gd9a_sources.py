"""Gom mã GĐ9A để sinh viên đọc/in; file gốc vẫn là nguồn chuẩn."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
FILES = [
    "supabase/12_gd9a_admin.sql", "supabase/12_gd9a_admin_rollback.sql",
    "backend/app/schemas/admin.py", "backend/app/services/admin_service.py",
    "backend/app/services/admin_import.py", "backend/app/api/admin_deps.py",
    "backend/app/api/routes/admin.py", "backend/app/core/admin_body_limit.py",
    "backend/app/api/deps.py", "backend/app/api/routes/auth.py", "backend/app/core/errors.py",
    "backend/app/main.py", "backend/app/core/config.py", "backend/.env.example",
    "backend/tests/test_gd9a_admin.py", "backend/tests/conftest.py",
    "backend/tests_live/test_gd9a_admin_live.py", "backend/tests_live/conftest.py",
    "supabase/tests/gd9a_admin_test.sql", "backend/scripts/export_gd9a_sources.py",
    "backend/scripts/accept_gd9a.py", "backend/tests/test_gd9a_acceptance.py",
    "backend/scripts/check_gd9a_render.py",
]


def main():
    parts = ["# Mã đầy đủ GĐ9A — Đợt 1\n\n"
             "Sinh từ `backend/scripts/export_gd9a_sources.py`. "
             "Xem [hướng dẫn và trạng thái nghiệm thu](16_giai_doan_9a.md).\n"]
    for relative in FILES:
        path = ROOT / relative
        language = "python" if path.suffix == ".py" else "sql" if path.suffix == ".sql" else "text"
        parts.append(f"\n## `{relative}`\n\n````{language}\n{path.read_text(encoding='utf-8').rstrip()}\n````\n")
    destination = ROOT / "docs/gd9a_ma_nguon.md"
    destination.write_text("\n".join(parts), encoding="utf-8")
    print(f"Exported {len(FILES)} files -> {destination.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
