"""Truy cập dữ liệu cho chatbot, thực đơn, nhận xét (GĐ8). Gom một chỗ để:
- route / service không gọi Supabase trực tiếp -> unit test thay bằng FakeAiRepo (tests/gd8_fakes.py),
  không cần CSDL, không tốn hạn mức Gemini;
- thấy rõ mỗi truy vấn dùng client nào:
  * USER client (token người dùng, RLS): mọi lần ĐỌC / XÓA dữ liệu của chính người đó;
  * ADMIN client (khóa secret, chỉ ở backend): GHI dữ liệu do backend sinh ra (tin nhắn chatbot, thực đơn,
    nhận xét, ai_requests) mà người dùng không được tự ghi, và đếm tổng lượt AI của cả hệ thống.
    Mọi lần ghi bằng admin client đều gắn user_id lấy từ token đã xác thực, không lấy từ dữ liệu app gửi lên.
"""
import logging
import time
from datetime import date, datetime, timezone

from app.api.deps import CurrentUser
from app.api.routes.stats import build_daily_stats, goal_for_day
from app.core.config import Settings
from app.core.supabase_client import get_admin_client, get_user_client
from app.services import meal_service as ms
from app.services import stats_service as ss
from app.services.daytime import day_bounds_utc, today_local

logger = logging.getLogger(__name__)

PROFILE_COLUMNS = "gender, birth_date, weight_kg, diet_type, allergies, health_flags"
GOAL_COLUMNS = "id, goal_type, daily_kcal, protein_g, carb_g, fat_g, water_ml, target_weight_kg"
FOOD_COLUMNS = ("id, name_vi, category, food_kind, kcal_100g, protein_100g, carb_100g, fat_100g, default_serving_g, "
                "serving_label, needs_verification, owner_id, is_deleted, ingredient_tags")
_public_foods_cache: tuple[list[dict], float] | None = None
PUBLIC_FOODS_TTL_S = 600


def _local_day_start_utc(settings: Settings) -> str:
    start, _ = day_bounds_utc(today_local(settings.app_timezone), settings.app_timezone)
    return start.isoformat()


class AiRepo:
    def __init__(self, user: CurrentUser, settings: Settings):
        self.user = user
        self.settings = settings
        self._db = None

    @property
    def db(self):
        if self._db is None:
            self._db = get_user_client(self.user.access_token)
        return self._db

    # Đồng ý và chống trùng: chỉ backend ghi, user_id lấy từ token đã xác thực.
    def get_consent(self):
        rows = (self.db.table("ai_consents").select("version,accepted_at,revoked_at")
                .eq("user_id", self.user.id).limit(1).execute().data)
        return rows[0] if rows else None

    def set_consent(self, version, accepted):
        admin = get_admin_client()
        now = datetime.now(timezone.utc).isoformat()
        if accepted:
            admin.table("ai_consents").upsert({"user_id": self.user.id, "version": version,
                "accepted_at": now, "revoked_at": None}).execute()
        else:
            admin.table("ai_consents").update({"revoked_at": now}).eq("user_id", self.user.id).execute()

    def claim_operation(self, client_id, kind, digest):
        return get_admin_client().rpc("claim_ai_operation", {"p_user_id": self.user.id,
            "p_client_id": client_id, "p_kind": kind, "p_hash": digest}).execute().data

    def finish_operation(self, client_id, status, response):
        get_admin_client().table("ai_operations").update({"status": status, "response": response}).eq(
            "user_id", self.user.id).eq("client_message_id", client_id).eq("status", "processing").execute()

    # ----- Hồ sơ, mục tiêu, số liệu (USER client) -----
    def profile(self) -> dict:
        rows = self.db.table("profiles").select(PROFILE_COLUMNS).eq("id", self.user.id).limit(1).execute().data
        return rows[0] if rows else {}

    def active_goal(self) -> dict | None:
        rows = (self.db.table("goals").select(GOAL_COLUMNS).eq("user_id", self.user.id).eq("is_active", True)
                .limit(1).execute().data)
        return rows[0] if rows else None

    def day_stats(self, day: date) -> dict:
        """Cùng cách tính với GET /stats/daily (một nguồn số liệu)."""
        tz = self.settings.app_timezone
        start, end = day_bounds_utc(day, tz)
        meals, _ = ms.meals_in_range(self.db, self.user.id, start, end, columns=ms.TOTAL_COLUMNS)
        goal = goal_for_day(self.db, self.user.id, end.isoformat())
        water = (self.db.table("water_logs").select("amount_ml").eq("user_id", self.user.id)
                 .gte("logged_at", start.isoformat()).lt("logged_at", end.isoformat()).execute().data or [])
        return build_daily_stats(day, tz, meals, goal, sum(int(w["amount_ml"]) for w in water))

    def weekly(self) -> dict:
        return ss.weekly_summary(self.db, self.settings.app_timezone)

    def range_summary(self, first: date, last: date) -> dict:
        tz = self.settings.app_timezone
        tol = ss.goal_tolerance_pct()
        days = [ss.day_out(r, tol) for r in ss.fetch_days(self.db, first, last, tz)]
        summary = ss.summarize(days, ss.fetch_top_foods(self.db, first, last, tz, 3), tol)
        summary["days"] = days
        return summary

    # ----- Món ăn: món chung (cache 10 phút, giống nhau cho mọi người) + món riêng của người gọi -----
    def foods(self) -> list[dict]:
        global _public_foods_cache
        if _public_foods_cache and time.monotonic() - _public_foods_cache[1] < PUBLIC_FOODS_TTL_S:
            public = _public_foods_cache[0]
        else:
            rows = (self.db.table("foods").select(FOOD_COLUMNS + ", food_aliases(alias)")
                    .is_("owner_id", "null").eq("is_deleted", False).limit(3000).execute().data or [])
            public = [_with_aliases(r) for r in rows]
            _public_foods_cache = (public, time.monotonic())
        own = (self.db.table("foods").select(FOOD_COLUMNS + ", food_aliases(alias)")
               .eq("owner_id", self.user.id).eq("is_deleted", False).limit(500).execute().data or [])
        return public + [_with_aliases(r) for r in own]

    # ----- Hạn mức -----
    def count_success_today(self, kind: str) -> int:
        res = (self.db.table("ai_requests").select("id", count="exact").eq("user_id", self.user.id)
               .eq("kind", kind).eq("status", "success").gte("created_at", _local_day_start_utc(self.settings))
               .limit(1).execute())
        return res.count or 0

    def count_system_today(self) -> int:
        """Tổng lượt gọi AI hôm nay của CẢ HỆ THỐNG (mọi người, mọi loại, cả lỗi vì vẫn tính vào RPD của Google)."""
        res = (get_admin_client().table("ai_requests").select("id", count="exact")
               .gte("created_at", _local_day_start_utc(self.settings)).limit(1).execute())
        return res.count or 0

    def log_ai(self, kind: str, model: str, status: str, latency_ms: int, error: str | None = None) -> int | None:
        try:
            res = get_admin_client().table("ai_requests").insert({
                "user_id": self.user.id, "kind": kind, "model": model, "status": status,
                "latency_ms": max(int(latency_ms), 0), "error": (error or None) and error[:500],
            }).execute()
            return res.data[0]["id"] if res.data else None
        except Exception:
            logger.exception("Không ghi được ai_requests")
            return None

    # ----- Chat -----
    def recent_messages(self, limit: int) -> list[dict]:
        """limit tin gần nhất, trả theo thứ tự CŨ -> MỚI."""
        if limit <= 0:
            return []
        rows = (self.db.table("chat_messages").select("id, role, content, created_at").eq("user_id", self.user.id)
                .order("id", desc=True).limit(limit).execute().data or [])
        return list(reversed(rows))

    def save_messages(self, rows: list[dict]) -> list[dict]:
        payload = [{**r, "user_id": self.user.id} for r in rows]
        return get_admin_client().table("chat_messages").insert(payload).execute().data or []

    def history_page(self, before_id: int | None, limit: int) -> list[dict]:
        q = (self.db.table("chat_messages").select("id, role, content, is_reported, flags, created_at")
             .eq("user_id", self.user.id).order("id", desc=True).limit(limit))
        if before_id:
            q = q.lt("id", before_id)
        return q.execute().data or []

    def delete_history(self) -> int:
        from app.core.errors import AppError
        result = get_admin_client().rpc("clear_ai_chat", {"p_user_id": self.user.id}).execute().data
        if result["processing"]:
            raise AppError(409, "REQUEST_IN_PROGRESS", "Có yêu cầu chat đang xử lý; hãy kiểm tra kết quả rồi xóa lịch sử.")
        return result["deleted"]

    def report_message(self, message_id: int, reason: str | None) -> dict | None:
        rows = (self.db.table("chat_messages").update({"is_reported": True, "report_reason": reason})
                .eq("id", message_id).eq("user_id", self.user.id).execute().data or [])
        return rows[0] if rows else None

    # ----- Thực đơn -----
    def find_cached_menu(self, request_hash: str) -> dict | None:
        rows = (self.db.table("menu_plans").select("*").eq("user_id", self.user.id).eq("request_hash", request_hash)
                .gte("created_at", _local_day_start_utc(self.settings)).order("created_at", desc=True)
                .limit(1).execute().data)
        return rows[0] if rows else None

    def insert_menu(self, row: dict) -> dict:
        return get_admin_client().table("menu_plans").insert({**row, "user_id": self.user.id}).execute().data[0]

    def get_menu(self, menu_id: int) -> dict | None:
        rows = self.db.table("menu_plans").select("*").eq("id", menu_id).eq("user_id", self.user.id).limit(1).execute().data
        return rows[0] if rows else None

    def update_menu(self, menu_id: int, changes: dict) -> dict:
        return (get_admin_client().table("menu_plans").update(changes).eq("id", menu_id)
                .eq("user_id", self.user.id).execute().data[0])

    def list_menus(self, limit: int) -> list[dict]:
        return (self.db.table("menu_plans").select("id, start_date, days_count, target, off_target, created_at, request")
                .eq("user_id", self.user.id).order("created_at", desc=True).limit(limit).execute().data or [])

    def delete_menu(self, menu_id: int) -> bool:
        rows = self.db.table("menu_plans").delete().eq("id", menu_id).eq("user_id", self.user.id).execute().data or []
        return bool(rows)

    def add_meal(self, meal_type: str, eaten_at: datetime, items: list) -> dict:
        """Thêm bữa vào nhật ký: số liệu TÍNH LẠI từ bảng foods (build_item_rows), như POST /meals."""
        item_rows = ms.build_item_rows(self.db, items)
        return ms.insert_meal(self.db, self.user.id, meal_type=meal_type, eaten_at=eaten_at,
                              item_rows=item_rows, source="manual", note="Từ thực đơn gợi ý")

    def meal_out(self, meal_id: int) -> dict:
        return ms.attach_image_urls([ms.load_meal(self.db, meal_id)], self.settings.signed_url_ttl_s)[0]

    # ----- Nhận xét -----
    def get_review(self, period: str, start: date) -> dict | None:
        rows = (self.db.table("ai_reviews").select("*").eq("user_id", self.user.id).eq("period", period)
                .eq("period_start", start.isoformat()).limit(1).execute().data)
        return rows[0] if rows else None

    def save_review(self, period: str, start: date, row: dict) -> dict:
        payload = {**row, "user_id": self.user.id, "period": period, "period_start": start.isoformat()}
        return (get_admin_client().table("ai_reviews").upsert(payload, on_conflict="user_id,period,period_start")
                .execute().data[0])


def _with_aliases(row: dict) -> dict:
    row = dict(row)
    row["aliases"] = [a["alias"] for a in row.pop("food_aliases", None) or []]
    return row


def now_utc() -> datetime:
    return datetime.now(timezone.utc)
