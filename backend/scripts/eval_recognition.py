"""Đánh giá độ chính xác nhận diện trên bộ ảnh thật (số liệu cho chương Đánh giá của báo cáo).

Đầu vào:
- Thư mục ảnh món Việt
- File nhãn CSV có cột: filename, expected  (expected = code món trong foods, ví dụ pho-bo; hoặc not_food)
Gọi POST /ai/recognize cho từng ảnh, xuất CSV và in tỷ lệ đúng.

Cách tính:
- top-1 đúng: món có độ tin cậy cao nhất khớp đúng code mong đợi (ảnh not_food: đúng khi is_food = false)
- có trong kết quả: một trong các món AI trả về khớp đúng code (với ảnh có nhiều món trên đĩa)

Nên dùng tài khoản admin (không bị giới hạn lượt quét / ngày). Giữ --delay để không vượt hạn mức
mỗi phút của Gemini gói free.

Chạy (trong thư mục backend):
    .venv\\Scripts\\python scripts\\eval_recognition.py --images D:\\anh --labels D:\\anh\\labels.csv ^
        --backend-url https://nutrisnap-api-7oc3.onrender.com --email admin@... --password ... --out ketqua.csv
"""
import argparse
import csv
import mimetypes
import statistics
import sys
import time
from pathlib import Path

import httpx


def main() -> int:
    sys.stdout.reconfigure(encoding="utf-8")
    p = argparse.ArgumentParser()
    p.add_argument("--images", type=Path, required=True)
    p.add_argument("--labels", type=Path, required=True)
    p.add_argument("--backend-url", required=True)
    p.add_argument("--email", required=True)
    p.add_argument("--password", required=True)
    p.add_argument("--out", type=Path, default=Path("eval_results.csv"))
    p.add_argument("--delay", type=float, default=4.0, help="Giây chờ giữa 2 ảnh")
    args = p.parse_args()

    base = args.backend_url.rstrip("/")
    with open(args.labels, encoding="utf-8-sig", newline="") as f:
        labels = [r for r in csv.DictReader(f) if r.get("filename")]

    with httpx.Client(base_url=base, timeout=120) as http:
        login = http.post("/auth/login", json={"email": args.email, "password": args.password})
        login.raise_for_status()
        headers = {"Authorization": f"Bearer {login.json()['access_token']}"}
        code_cache: dict[int, str] = {}

        def code_of(food_id):
            if food_id is None:
                return None
            if food_id not in code_cache:
                r = http.get(f"/foods/{food_id}", headers=headers)
                code_cache[food_id] = r.json().get("code") if r.status_code == 200 else None
            return code_cache[food_id]

        rows = []
        for i, lab in enumerate(labels, 1):
            path = args.images / lab["filename"]
            expected = lab["expected"].strip()
            mime = mimetypes.guess_type(path.name)[0] or "image/jpeg"
            t0 = time.perf_counter()
            r = http.post("/ai/recognize", headers=headers, data={"meal_type": "lunch"},
                          files={"image": (path.name, path.read_bytes(), mime)})
            latency = int((time.perf_counter() - t0) * 1000)
            row = {"file": lab["filename"], "expected": expected, "http": r.status_code, "latency_ms": latency,
                   "is_food": "", "ai_label": "", "ai_food_code": "", "status": "", "confidence": "",
                   "top1_correct": 0, "any_correct": 0, "all_items": "", "error": ""}
            if r.status_code == 200:
                body = r.json()
                items = sorted(body["items"], key=lambda x: x["confidence"], reverse=True)
                codes = [code_of(x["food_id"]) for x in items]
                row["is_food"] = body["is_food"]
                row["all_items"] = " | ".join(f"{x['ai_name']} ({x['confidence']:.2f}, {x['status']})" for x in items)
                if items:
                    top = items[0]
                    row.update(ai_label=top["ai_name"], ai_food_code=codes[0] or "", status=top["status"],
                               confidence=top["confidence"])
                if expected == "not_food":
                    row["top1_correct"] = row["any_correct"] = int(not body["is_food"])
                else:
                    row["top1_correct"] = int(bool(codes) and codes[0] == expected)
                    row["any_correct"] = int(expected in codes)
            else:
                row["error"] = r.json().get("error", {}).get("code", r.text[:80])
            rows.append(row)
            mark = "ĐÚNG" if row["top1_correct"] else "SAI "
            print(f"{i:3}/{len(labels)} [{mark}] {lab['filename']:<22} mong đợi={expected:<16} "
                  f"AI={row['ai_label'] or row['error'] or ('không phải đồ ăn' if row['is_food'] is False else '')} "
                  f"({row['confidence']}) {latency} ms")
            if i < len(labels):
                time.sleep(args.delay)

    with open(args.out, "w", encoding="utf-8-sig", newline="") as f:
        w = csv.DictWriter(f, fieldnames=list(rows[0].keys()))
        w.writeheader()
        w.writerows(rows)

    ok = [r for r in rows if r["http"] == 200]
    n = len(rows)
    print(f"\nTổng {n} ảnh, gọi thành công {len(ok)}")
    print(f"Top-1 đúng:          {sum(r['top1_correct'] for r in rows)}/{n} = {sum(r['top1_correct'] for r in rows) / n:.1%}")
    print(f"Có trong kết quả:    {sum(r['any_correct'] for r in rows)}/{n} = {sum(r['any_correct'] for r in rows) / n:.1%}")
    if ok:
        lat = [r["latency_ms"] for r in ok]
        print(f"Độ trễ (ms):         trung bình {statistics.mean(lat):.0f}, trung vị {statistics.median(lat):.0f}, lớn nhất {max(lat)}")
    print(f"Đã ghi {args.out}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
