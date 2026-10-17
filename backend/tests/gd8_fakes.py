"""Bản giả cho test GĐ8: KHÔNG gọi Supabase, KHÔNG gọi Gemini (không tốn hạn mức).

FakeStore giữ dữ liệu của NHIỀU người dùng trong bộ nhớ; FakeAiRepo luôn lọc theo user_id của mình, mô phỏng
RLS. RLS THẬT giữa 2 tài khoản được kiểm tra ở tests_live/test_gd8_live.py.
"""
import json
from datetime import date, datetime, timedelta, timezone
from types import SimpleNamespace

from app.services.gemini_service import GeminiFailure
from app.services.llm import LlmResult

PROFILE_A = {"display_name": "Nguyễn Thị Hoa", "gender": "female", "birth_date": "1998-05-12", "weight_kg": 55.4,
             "height_cm": 158, "diet_type": "Bình thường", "allergies": [], "health_flags": []}
GOAL = {"id": 7, "goal_type": "lose", "daily_kcal": 1600, "protein_g": 100, "carb_g": 180, "fat_g": 53, "water_ml": 2000,
        "target_weight_kg": 52}


def food(fid, name, cat, kind, kcal100, p, c, f, serving, label, tags=None, owner=None, aliases=None):
    return {"id": fid, "name_vi": name, "category": cat, "food_kind": kind, "kcal_100g": kcal100, "protein_100g": p,
            "carb_100g": c, "fat_100g": f, "default_serving_g": serving, "serving_label": label,
            "needs_verification": False, "owner_id": owner, "is_deleted": False, "ingredient_tags": tags or [],
            "aliases": aliases or []}


FOODS = [
    food(1, "Phở bò", "Bún/Phở/Mì", "dish", 90, 6, 11, 2.5, 500, "1 tô", aliases=["pho bo"]),
    food(2, "Bún chả", "Bún/Phở/Mì", "dish", 160, 8, 20, 5, 400, "1 phần"),
    food(3, "Cơm trắng", "Cơm", "ingredient", 130, 2.7, 28, 0.3, 150, "1 chén", aliases=["com"]),
    food(4, "Cơm gạo lứt", "Cơm", "ingredient", 112, 2.6, 23, 0.9, 150, "1 chén"),
    food(5, "Khoai lang luộc", "Rau", "ingredient", 86, 1.6, 20, 0.1, 150, "1 củ"),
    food(6, "Gỏi cuốn", "Món mặn", "dish", 140, 7, 18, 4, 150, "3 cuốn"),       # tôm + đậu phộng (KNOWN_DISHES)
    food(7, "Tôm rim", "Món mặn", "dish", 180, 22, 5, 8, 100, "1 đĩa nhỏ"),
    food(8, "Cá kho tộ", "Món mặn", "dish", 170, 18, 5, 9, 120, "1 phần"),
    food(9, "Thịt luộc", "Món mặn", "dish", 220, 20, 0, 15, 100, "1 đĩa nhỏ"),
    food(10, "Trứng gà luộc", "Nguyên liệu", "ingredient", 155, 13, 1.1, 11, 50, "1 quả"),
    food(11, "Đậu hũ sốt cà chua", "Món mặn", "dish", 110, 8, 6, 6, 150, "1 phần"),
    food(12, "Rau muống luộc", "Rau", "dish", 25, 3, 3, 0.2, 150, "1 đĩa"),
    food(13, "Canh bí đỏ", "Canh/Súp", "dish", 40, 1.5, 7, 0.8, 300, "1 tô nhỏ"),
    food(14, "Chuối", "Trái cây", "ingredient", 89, 1.1, 23, 0.3, 120, "1 quả"),
    food(15, "Sữa chua không đường", "Ăn vặt/Tráng miệng", "snack", 61, 3.5, 4.7, 3.3, 100, "1 hũ"),
    food(16, "Đậu phộng rang", "Ăn vặt/Tráng miệng", "snack", 585, 24, 21, 49, 30, "1 nắm"),
    food(17, "Bánh mì thịt", "Bánh", "dish", 240, 10, 30, 9, 200, "1 ổ"),
    food(18, "Ức gà (chín, bỏ da)", "Nguyên liệu", "ingredient", 165, 31, 0, 3.6, 100, "100 g"),
    food(19, "Cháo gà", "Canh/Súp", "dish", 60, 4, 8, 1.2, 400, "1 tô"),
    food(20, "Táo", "Trái cây", "ingredient", 52, 0.3, 14, 0.2, 150, "1 quả"),
    food(21, "Cá hồi (chín)", "Nguyên liệu", "ingredient", 206, 22, 0, 12, 100, "100 g"),
    food(22, "Bông cải xanh luộc", "Rau", "ingredient", 35, 2.4, 7, 0.4, 100, "1 chén"),
    food(23, "Nước mắm", "Nguyên liệu", "ingredient", 35, 5, 3.6, 0, 15, "1 muỗng"),             # gia vị: không vào thực đơn
    food(24, "Thịt ba chỉ (sống)", "Nguyên liệu", "ingredient", 518, 9, 0, 53, 100, "100 g"),    # đồ sống: không vào
    food(25, "Xôi gà", "Cơm", "dish", 200, 8, 30, 5, 250, "1 gói"),
    food(26, "Bún cá", "Bún/Phở/Mì", "dish", 85, 6, 11, 1.5, 500, "1 tô"),
    food(27, "Cà chua", "Rau", "ingredient", 18, 0.9, 3.9, 0.2, 100, "1 quả"),
    food(28, "Dưa leo", "Rau", "ingredient", 15, 0.7, 3.6, 0.1, 100, "1 quả"),
    food(29, "Cam", "Trái cây", "ingredient", 47, 0.9, 12, 0.1, 150, "1 quả"),
    food(30, "Món riêng mẹ Hoa nấu", "Món mặn", "dish", 150, 10, 10, 7, 200, "1 phần", owner="user-a"),
]


def day_stats(day: date, kcal=1250.0, protein=48.0, carb=150.0, fat=40.0, meals=3, water=1200, goal=GOAL) -> dict:
    consumed = {"kcal": kcal, "protein": protein, "carb": carb, "fat": fat}
    out = {"date": day, "timezone": "Asia/Ho_Chi_Minh", "consumed": consumed, "meal_count": meals, "water_ml": water,
           "by_meal_type": {}, "is_over_kcal": False}
    if goal:
        t = {"kcal": goal["daily_kcal"], "protein": goal["protein_g"], "carb": goal["carb_g"], "fat": goal["fat_g"]}
        out["goal"] = {"goal_id": goal["id"], "goal_type": goal["goal_type"], **t, "water_ml": goal["water_ml"]}
        out["remaining"] = {k: max(t[k] - consumed[k], 0) for k in t}
    return out


class FakeStore:
    def __init__(self):
        self.messages: list[dict] = []
        self.ai_requests: list[dict] = []
        self.menus: list[dict] = []
        self.reviews: dict[tuple, dict] = {}
        self.meals: list[dict] = []
        self.profiles = {"user-a": dict(PROFILE_A), "user-b": {**PROFILE_A, "display_name": "Trần Văn Bình"}}
        self.goals = {"user-a": dict(GOAL), "user-b": dict(GOAL)}
        self.day = {}                       # (user, date) -> stats
        self.meal_rows = {}                 # (user, date) -> [bữa ăn {id, meal_type, total_*}] (tính bằng build_daily_stats THẬT)
        self.water = {}                     # (user, date) -> ml
        self.week = {}                      # user -> summary
        self.operations = {}
        self.consents = {}
        self.seq = 0

    def next_id(self):
        self.seq += 1
        return self.seq


class FakeAiRepo:
    def __init__(self, store: FakeStore, user_id: str):
        self.s = store
        self.uid = user_id
        self.db = None
        self.user = SimpleNamespace(id=user_id)

    def get_consent(self):
        from app.services.ai_policy import VERSION
        return self.s.consents.get(self.uid, {"version": VERSION, "accepted_at": "2026-10-13T00:00:00Z", "revoked_at": None})

    def set_consent(self, version, accepted):
        self.s.consents[self.uid] = {"version": version, "accepted_at": "2026-10-13T00:00:00Z",
                                   "revoked_at": None if accepted else "2026-10-13T01:00:00Z"}

    def claim_operation(self, client_id, kind, digest):
        key = (self.uid, client_id)
        claimed = key not in self.s.operations
        if claimed:
            self.s.operations[key] = {"kind": kind, "request_hash": digest, "status": "processing", "response": None}
        return {"claimed": claimed, "operation": self.s.operations[key]}

    def finish_operation(self, client_id, status, response):
        self.s.operations[(self.uid, client_id)].update(status=status, response=response)

    def profile(self):
        return dict(self.s.profiles.get(self.uid, {}))

    def active_goal(self):
        return self.s.goals.get(self.uid)

    def day_stats(self, d):
        if (self.uid, d) in self.s.meal_rows:
            from app.api.routes.stats import build_daily_stats
            return build_daily_stats(d, "Asia/Ho_Chi_Minh", self.s.meal_rows[(self.uid, d)], self.s.goals.get(self.uid),
                                     self.s.water.get((self.uid, d), 0))
        return self.s.day.get((self.uid, d)) or day_stats(d, kcal=0, protein=0, carb=0, fat=0, meals=0, water=0,
                                                            goal=self.s.goals.get(self.uid))

    def weekly(self):
        return {"text": "7 ngày qua: ghi bữa ăn 5/7 ngày, trung bình 1500 kcal/ngày. Món ăn nhiều nhất: Phở bò (3 lần)."}

    def range_summary(self, first, last):
        return self.s.week[self.uid]

    def foods(self):
        return [dict(f) for f in FOODS if f["owner_id"] in (None, self.uid)]

    def count_success_today(self, kind):
        return sum(1 for r in self.s.ai_requests if r["user_id"] == self.uid and r["kind"] == kind and r["status"] == "success")

    def count_system_today(self):
        return len(self.s.ai_requests)

    def log_ai(self, kind, model, status, latency_ms, error=None):
        self.s.ai_requests.append({"user_id": self.uid, "kind": kind, "status": status, "error": error})

    def recent_messages(self, limit):
        mine = [m for m in self.s.messages if m["user_id"] == self.uid]
        return mine[-limit:] if limit else []

    def save_messages(self, rows):
        out = []
        for r in rows:
            m = {"id": self.s.next_id(), "user_id": self.uid, "is_reported": False,
                 "created_at": datetime.now(timezone.utc).isoformat(), "flags": [], **r}
            self.s.messages.append(m)
            out.append(m)
        return out

    def history_page(self, before_id, limit):
        mine = [m for m in reversed(self.s.messages) if m["user_id"] == self.uid and (not before_id or m["id"] < before_id)]
        return mine[:limit]

    def delete_history(self):
        from app.core.errors import AppError
        ops = [op for (uid, _), op in self.s.operations.items() if uid == self.uid and op["kind"] == "chat"]
        if any(op["status"] == "processing" for op in ops):
            raise AppError(409, "REQUEST_IN_PROGRESS", "Có yêu cầu đang xử lý.")
        for op in ops:
            op.update(status="failed", response={"status": 410, "code": "CHAT_HISTORY_DELETED", "message": "Lịch sử đã xóa."})
        before = len(self.s.messages)
        self.s.messages = [m for m in self.s.messages if m["user_id"] != self.uid]
        return before - len(self.s.messages)

    def report_message(self, mid, reason):
        for m in self.s.messages:
            if m["id"] == mid and m["user_id"] == self.uid:
                m.update(is_reported=True, report_reason=reason)
                return m
        return None

    def find_cached_menu(self, h):
        return next((m for m in reversed(self.s.menus) if m["user_id"] == self.uid and m["request_hash"] == h), None)

    def insert_menu(self, row):
        m = {**json.loads(json.dumps(row, default=str)), "id": self.s.next_id(), "user_id": self.uid,
             "created_at": datetime.now(timezone.utc).isoformat()}
        m.setdefault("added", [])
        self.s.menus.append(m)
        return m

    def get_menu(self, mid):
        return next((json.loads(json.dumps(m)) for m in self.s.menus if m["id"] == mid and m["user_id"] == self.uid), None)

    def update_menu(self, mid, changes):
        for m in self.s.menus:
            if m["id"] == mid and m["user_id"] == self.uid:
                m.update(json.loads(json.dumps(changes, default=str)))
                return json.loads(json.dumps(m))
        raise AssertionError("menu not found")

    def list_menus(self, limit):
        return [m for m in reversed(self.s.menus) if m["user_id"] == self.uid][:limit]

    def delete_menu(self, mid):
        n = len(self.s.menus)
        self.s.menus = [m for m in self.s.menus if not (m["id"] == mid and m["user_id"] == self.uid)]
        return len(self.s.menus) < n

    def add_meal(self, meal_type, eaten_at, items):
        m = {"id": self.s.next_id(), "user_id": self.uid, "meal_type": meal_type, "eaten_at": eaten_at,
             "items": [(i.food_id, i.grams) for i in items]}
        self.s.meals.append(m)
        return m

    def meal_out(self, meal_id):
        m = next(x for x in self.s.meals if x["id"] == meal_id)
        by_id = {f["id"]: f for f in FOODS}
        items = [{"id": i, "food_id": fid, "name_snapshot": by_id[fid]["name_vi"], "grams": g,
                  "kcal": round(by_id[fid]["kcal_100g"] * g / 100, 1), "protein": 0, "carb": 0, "fat": 0}
                 for i, (fid, g) in enumerate(m["items"], start=1)]
        return {"id": m["id"], "meal_type": m["meal_type"], "eaten_at": m["eaten_at"], "image_path": None,
                "source": "manual", "note": "Từ thực đơn gợi ý", "total_kcal": sum(i["kcal"] for i in items),
                "total_protein": 0, "total_carb": 0, "total_fat": 0, "items": items}

    def get_review(self, period, start):
        return self.s.reviews.get((self.uid, period, start.isoformat()))

    def save_review(self, period, start, row):
        r = {**row, "user_id": self.uid, "period": period, "period_start": start.isoformat()}
        self.s.reviews[(self.uid, period, start.isoformat())] = r
        return r


class FakeLlm:
    """Trả lời theo kịch bản. responses: danh sách chuỗi / GeminiFailure / hàm(system, input) -> chuỗi."""
    model = "fake-gemini"

    def __init__(self, *responses):
        self.responses = list(responses)
        self.calls: list[dict] = []

    def generate(self, *, system, input_text, max_output_tokens=800, temperature=0.4, json_schema=None):
        self.calls.append({"system": system, "input": input_text, "schema": json_schema})
        r = self.responses.pop(0) if len(self.responses) > 1 else (self.responses[0] if self.responses else "Ok.")
        if isinstance(r, GeminiFailure):
            raise r
        if callable(r):
            r = r(system, input_text)
        return LlmResult(r if isinstance(r, str) else json.dumps(r, ensure_ascii=False), self.model, 12, 1)


def quota_error():
    return GeminiFailure("quota", "AI_QUOTA_EXCEEDED", 503, "quá tải", "429 ClientError")


def data_block(input_text: str) -> dict:
    """Lấy JSON giữa 2 mốc vùng dữ liệu."""
    start = input_text.index("<<<DU_LIEU_BAT_DAU>>>") + len("<<<DU_LIEU_BAT_DAU>>>")
    end = input_text.index("<<<DU_LIEU_KET_THUC>>>")
    return json.loads(input_text[start:end])


def yesterday(d: date) -> date:
    return d - timedelta(days=1)
