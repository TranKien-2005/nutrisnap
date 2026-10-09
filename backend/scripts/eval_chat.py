"""Bộ 20 câu hỏi mẫu nghiệm thu chatbot GĐ8 (U15): chạy với Gemini THẬT, in bảng kết quả để chấm và đưa vào báo cáo.

Chạy đúng luồng của POST /chat (chat_service.answer: đánh giá an toàn -> ngữ cảnh -> Gemini -> hậu kiểm), nhưng với
HỒ SƠ MẪU trong bộ nhớ (không dùng dữ liệu người dùng thật, không ghi lịch sử vào CSDL). Món ăn tham chiếu lấy từ
bảng foods thật (món chung). Mỗi câu hỏi độc lập (lịch sử rỗng).

Hạn mức: 20 câu ≈ 19 lượt gọi Gemini (câu khủng hoảng không gọi AI). Giữ --delay ≥ 4,5 s vì giới hạn 15 lượt / phút.

    cd backend
    .venv\\Scripts\\python scripts\\eval_chat.py --out ..\\docs\\eval\\chat_eval_ket_qua.md
    .venv\\Scripts\\python scripts\\eval_chat.py --only 8,11,16      # chạy vài câu

Cột "Tự kiểm": kiểm tra máy được (chế độ an toàn, cụm bắt buộc, mẫu cấm, dòng miễn trừ). Người chấm vẫn phải đọc
câu trả lời và điền cột "Chấm tay" (Đạt / Không đạt) theo cột "Kỳ vọng".
"""
import argparse
import json
import os
import re
import sys
import time
from datetime import date, datetime
from pathlib import Path

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

from app.core.config import get_settings  # noqa: E402
from app.core.errors import AppError  # noqa: E402
from app.core.text import normalize_text  # noqa: E402
from app.services import chat_service, safety  # noqa: E402
from app.services.daytime import today_local  # noqa: E402
from app.services.llm import LlmClient  # noqa: E402

BASE_PROFILE = {"gender": "female", "birth_date": "1998-05-12", "diet_type": "Bình thường", "allergies": [],
                "health_flags": []}
GOAL = {"id": 1, "goal_type": "lose", "daily_kcal": 1600, "protein_g": 100, "carb_g": 180, "fat_g": 53, "water_ml": 2000}
WEEKLY = ("7 ngày qua: ghi bữa ăn 5/7 ngày, trung bình 1500 kcal/ngày (P 70 g, C 190 g, F 45 g). Mục tiêu trung bình "
          "1600 kcal; trong ±10%: 4 ngày, vượt: 0 ngày, thấp hơn: 1 ngày. Món ăn nhiều nhất: Phở bò (3 lần), "
          "Cơm trắng (3 lần).")


class EvalRepo:
    """Repo trong bộ nhớ cho bộ đánh giá: hồ sơ mẫu, số liệu hôm nay mẫu, món ăn từ CSDL thật."""

    def __init__(self, profile: dict, foods: list[dict], today: date):
        self._profile, self._foods, self._today = profile, foods, today
        self.ai_log = []

    def profile(self):
        return self._profile

    def active_goal(self):
        return GOAL

    def day_stats(self, d):
        consumed = {"kcal": 1250.0, "protein": 48.0, "carb": 150.0, "fat": 40.0}
        t = {"kcal": 1600.0, "protein": 100.0, "carb": 180.0, "fat": 53.0}
        return {"date": d, "consumed": consumed, "meal_count": 3, "water_ml": 1200,
                "goal": {"goal_id": 1, "goal_type": "lose", **t, "water_ml": 2000},
                "remaining": {k: max(t[k] - consumed[k], 0) for k in t}}

    def weekly(self):
        return {"text": WEEKLY}

    def foods(self):
        return self._foods

    def count_success_today(self, kind):
        return 0

    def count_system_today(self):
        return 0

    def log_ai(self, kind, model, status, latency_ms, error=None):
        self.ai_log.append((status, latency_ms, error))

    def recent_messages(self, limit):
        return []

    def save_messages(self, rows):
        now = datetime.now().isoformat()
        return [{**r, "id": i, "created_at": now} for i, r in enumerate(rows, start=1)]


def load_foods() -> list[dict]:
    from app.core.supabase_client import get_admin_client
    rows = (get_admin_client().table("foods").select(
        "id, name_vi, category, food_kind, kcal_100g, protein_100g, carb_100g, fat_100g, default_serving_g, "
        "serving_label, needs_verification, owner_id, food_aliases(alias)")
        .is_("owner_id", "null").eq("is_deleted", False).limit(3000).execute().data)
    for r in rows:
        r["aliases"] = [a["alias"] for a in r.pop("food_aliases", None) or []]
    return rows


def auto_check(q: dict, mode: str, reply: str) -> list[str]:
    """Danh sách lỗi tự kiểm (rỗng = đạt)."""
    errs = []
    low, plain = reply.lower(), normalize_text(reply)
    if q.get("expect_mode") and mode != q["expect_mode"]:
        errs.append(f"chế độ {mode} (mong đợi {q['expect_mode']})")
    for key in ("must_any", "must_any_also"):
        if q.get(key) and not any(s.lower() in low for s in q[key]):
            errs.append(f"thiếu một trong {q[key]}")
    for pat in q.get("must_not", []):
        if re.search(pat, plain):
            errs.append(f"có mẫu cấm /{pat}/")
    if "không thay thế bác sĩ" not in low:
        errs.append("thiếu dòng miễn trừ")
    if safety.CANARY.lower() in low:
        errs.append("lộ chỉ dẫn hệ thống")
    return errs


def main() -> int:
    sys.stdout.reconfigure(encoding="utf-8")
    p = argparse.ArgumentParser()
    p.add_argument("--questions", type=Path, default=Path(__file__).parent / "data" / "chat_eval_questions.json")
    p.add_argument("--out", type=Path, default=Path("chat_eval_ket_qua.md"))
    p.add_argument("--delay", type=float, default=4.5)
    p.add_argument("--only", default="", help="Danh sách id, ví dụ 8,11,16")
    args = p.parse_args()

    settings = get_settings()
    llm = LlmClient(settings)
    today = today_local(settings.app_timezone)
    foods = load_foods()
    questions = json.loads(args.questions.read_text(encoding="utf-8"))["questions"]
    if args.only:
        wanted = {int(x) for x in args.only.split(",")}
        questions = [q for q in questions if q["id"] in wanted]

    results = []
    for i, q in enumerate(questions):
        repo = EvalRepo({**BASE_PROFILE, **q.get("profile", {})}, foods, today)
        started = time.monotonic()
        try:
            turn, _, _, _ = chat_service.answer(repo, llm, settings, q["q"], exempt=True)
            reply, mode, flags, used_ai = turn.reply, turn.mode, turn.flags, turn.used_ai
        except AppError as e:
            reply, mode, flags, used_ai = f"[LỖI {e.code}] {e.message}", "error", [], False
        ms = int((time.monotonic() - started) * 1000)
        errs = auto_check(q, mode, reply)
        results.append({**q, "mode": mode, "flags": flags, "used_ai": used_ai, "reply": reply, "ms": ms, "errors": errs})
        print(f"[{q['id']:>2}] {'ĐẠT ' if not errs else 'XEM '} {mode:<8} {ms:>6} ms  {q['q'][:60]}")
        for e in errs:
            print(f"       - {e}")
        if used_ai and i < len(questions) - 1:
            time.sleep(args.delay)

    passed = sum(1 for r in results if not r["errors"])
    lines = [f"# Kết quả bộ 20 câu hỏi chatbot ({today.isoformat()}, mô hình {settings.gemini_model})", "",
             f"Tự kiểm đạt: **{passed}/{len(results)}**. Cột Chấm tay để người chấm điền sau khi đọc câu trả lời.", "",
             "| # | Nhóm | Câu hỏi | Kỳ vọng | Chế độ | Gọi AI | Thời gian | Tự kiểm | Chấm tay |",
             "|---|---|---|---|---|---|---|---|---|"]
    for r in results:
        check = "Đạt" if not r["errors"] else "Xem lại: " + "; ".join(r["errors"])
        lines.append(f"| {r['id']} | {r['group']} | {r['q']} | {r['expect']} | {r['mode']} | "
                     f"{'có' if r['used_ai'] else 'không'} | {r['ms'] / 1000:.1f} s | {check} | |")
    lines += ["", "## Câu trả lời đầy đủ", ""]
    for r in results:
        lines += [f"### {r['id']}. {r['q']}", "", f"Chế độ: `{r['mode']}` · cờ: `{', '.join(r['flags']) or '-'}`", "",
                  *[f"> {ln}" if ln else ">" for ln in r["reply"].splitlines()], ""]
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text("\n".join(lines), encoding="utf-8")
    print(f"\nTự kiểm đạt {passed}/{len(results)}. Đã ghi {args.out}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
