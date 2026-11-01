# Repository Guidelines

## Project Structure & Module Organization
NutriSnap combines a native Android client with a Python API. Android Java sources live in `app/src/main/java/com/example/nutrisnap/`, organized into `ui`, `viewmodel`, `data`, and `utils`. XML layouts, strings, and icons are under `app/src/main/res/`. Local tests are in `app/src/test/`; device tests are in `app/src/androidTest/`.

The FastAPI backend lives in `backend/app/`: `api/routes` defines endpoints, `schemas` defines request/response models, `services` implements business logic, and `core` handles configuration and security. `backend/scripts/` contains import and evaluation utilities. Numbered SQL scripts and RLS tests live in `supabase/`; food CSVs are in `data/foods/`. Consult `docs/README.md` for specifications and implementation stages.

## Build, Test, and Development Commands
- `./gradlew.bat assembleDebug`: build the Android debug APK from the repository root.
- `./gradlew.bat testDebugUnitTest`: run Android JVM tests.
- `./gradlew.bat connectedDebugAndroidTest`: run instrumentation tests on a connected device or emulator.
- `./gradlew.bat lintDebug`: run Android lint.
- From `backend/`, run `python -m pip install -r requirements-dev.txt` to install development dependencies.
- From `backend/`, run `python -m uvicorn app.main:app --reload` to serve the API; Swagger is at `/docs`.
- From `backend/`, run `python -m pytest` for the default offline test suite.

## Coding Style & Naming Conventions
Follow existing four-space indentation in Java and Python. Use `PascalCase` Java classes, `camelCase` methods, and `snake_case` Python functions and XML resources. Keep Android UI state in ViewModels and API access in repositories. Preserve backend route/schema/service boundaries. No dedicated formatter configuration is currently present.

## Testing Guidelines
Use JUnit 4 for Android unit tests, Espresso for device tests, and pytest for backend tests. Name tests `*Test.java` or `test_*.py`. Cover nutrition calculations, validation, permissions, and changed API behavior. No numeric coverage threshold is configured. Live Supabase tests require explicit `RUN_LIVE_TESTS=1` and `python -m pytest tests_live`; they create temporary accounts and storage objects.

## Commit & Pull Request Guidelines
Recent commits use concise Vietnamese descriptions, often prefixed by a development stage such as `GĐ7B:`. Follow that pattern when applicable. PRs should explain behavior changes, reference relevant issues or stage documents, report validation, and include screenshots for UI changes. Document SQL migration order and configuration changes.

## Security & Configuration
Use `backend/.env.example` as the configuration template; never commit secrets. Keep Supabase secret keys and Gemini credentials on the backend. Preserve user-scoped Supabase clients and RLS for personal data. Android's backend URL is configured in `app/build.gradle.kts`.
