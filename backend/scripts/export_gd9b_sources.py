"""Gom đầy đủ source Đợt 1; chỉ đọc danh sách file cố định, không đọc .env."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
BASE = "app/src/main/java/com/example/nutrisnap/"
files = [
    *sorted(str(p.relative_to(ROOT)).replace("\\", "/") for folder in
            ("data/remote/admin", "viewmodel/admin", "ui/admin")
            for p in (ROOT / BASE / folder).glob("*.java")),
    *[BASE + p for p in ("ServiceLocator.java", "data/SessionManager.java", "data/remote/ApiClient.java",
                         "data/remote/TokenAuthenticator.java", "data/remote/IdempotentRetryInterceptor.java",
                         "data/repository/AuthRepository.java",
                         "data/model/AuthModels.java", "ui/main/MainShellActivity.java", "ui/profile/MeFragment.java")],
    "app/src/main/AndroidManifest.xml", "app/src/main/res/layout/activity_admin.xml",
    "app/src/main/res/layout/activity_admin_mfa.xml",
    "app/src/main/res/layout/fragment_me.xml", "app/src/main/res/values/admin.xml",
    "app/build.gradle.kts", "gradle/libs.versions.toml", "settings.gradle.kts",
    "app/src/test/java/com/example/nutrisnap/admin/AdminViewModelsTest.java",
    "app/src/test/java/com/example/nutrisnap/admin/AdminMfaViewModelTest.java",
    "app/src/test/java/com/example/nutrisnap/admin/AdminHttpRetryTest.java",
    "app/src/test/java/com/example/nutrisnap/admin/AdminJsonTest.java",
    "app/src/androidTest/java/com/example/nutrisnap/AdminScenariosTest.java",
    "app/src/androidTest/java/com/example/nutrisnap/AdminScreensTest.java",
    "app/src/androidTest/java/com/example/nutrisnap/AdminLiveAccountsTest.java",
    "backend/tests_live/test_gd9a_admin_live.py", "backend/scripts/check_gd9b_http.py",
    "backend/scripts/check_gd9b_mfa_android.py", "backend/scripts/refresh_gd9_test_token.py",
]
parts = ["# GĐ9B — Mã đầy đủ từng file Đợt 1\n\nSinh bằng `backend/scripts/export_gd9b_sources.py`. "
         "Hướng dẫn và giới hạn nghiệm thu: [GĐ9B](17_giai_doan_9b.md).\n"]
for name in files:
    suffix = Path(name).suffix
    language = {".java": "java", ".xml": "xml", ".py": "python", ".kts": "kotlin", ".toml": "toml"}.get(suffix, "text")
    parts.append(f"\n## {name}\n\n```{language}\n" + (ROOT / name).read_text(encoding="utf-8").rstrip() + "\n```\n")
(ROOT / "docs/gd9b_ma_nguon.md").write_text("".join(parts), encoding="utf-8")
print(f"Exported {len(files)} source files")
