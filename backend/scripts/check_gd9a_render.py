"""Kiểm tra bản triển khai GĐ9A; không nhận hoặc in token/khóa bí mật."""
import argparse
import json
from datetime import datetime, timezone
from pathlib import Path

import httpx

REQUIRED = {
    "/admin/login", "/admin/me", "/admin/foods", "/admin/foods/{food_id}",
    "/admin/foods/import/preview", "/admin/foods/import/commit",
    "/admin/users", "/admin/users/{user_id}/lock", "/admin/users/{user_id}/role",
    "/admin/audit-logs", "/admin/stats/overview",
}


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--base-url", default="https://nutrisnap-api-7oc3.onrender.com")
    args = parser.parse_args()
    base = args.base_url.rstrip("/")
    report = {"checked_at": datetime.now(timezone.utc).isoformat(), "base_url": base,
              "gd9a_contract_present": False, "verified": False}
    try:
        with httpx.Client(timeout=90, follow_redirects=False) as client:
            health = client.get(base + "/health")
            report["health_status"] = health.status_code
            schema = client.get(base + "/openapi.json")
            report["openapi_status"] = schema.status_code
            schema.raise_for_status()
            paths = schema.json()["paths"]
            report["admin_routes"] = sorted(p for p in paths if p.startswith("/admin/"))
            report["path_count"] = len(paths)
            report["missing_routes"] = sorted(REQUIRED - paths.keys())
            report["gd9a_contract_present"] = not report["missing_routes"]
            if report["gd9a_contract_present"]:
                # 401 phải đi qua handler audit thật; audit lỗi sẽ trả 503.
                denied = client.get(base + "/admin/me")
                report["missing_token_status"] = denied.status_code
                report["missing_token_code"] = denied.json().get("error", {}).get("code")
                report["verified"] = (health.status_code == 200 and denied.status_code == 401
                                      and report["missing_token_code"] == "MISSING_TOKEN")
    except (httpx.HTTPError, KeyError, ValueError) as error:
        report["error_type"] = type(error).__name__
    target = Path(__file__).resolve().parents[2] / "docs/eval/gd9a_render_contract.json"
    target.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"verified": report["verified"], "report": "docs/eval/gd9a_render_contract.json"}))
    return 0 if report["verified"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
