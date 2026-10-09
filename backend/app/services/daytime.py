"""Ngày theo MÚI GIỜ NGƯỜI DÙNG (Asia/Ho_Chi_Minh) <-> khoảng thời gian UTC trong CSDL.

meals.eaten_at là timestamptz (lưu UTC). "Ngày 10/10" của người dùng Việt Nam là
[10/10 00:00 +07, 11/10 00:00 +07) = [09/10 17:00 UTC, 10/10 17:00 UTC).
Nếu lọc theo ngày UTC thì bữa ăn lúc 00:30 sáng 10/10 (= 17:30 UTC ngày 09/10) bị tính
nhầm sang ngày 09/10. Mọi endpoint theo ngày (GET /meals, /stats/daily) đều dùng hàm ở đây.
Khoảng là nửa mở [start, end): bữa đúng 00:00:00 thuộc ngày mới, 23:59:59 thuộc ngày cũ.
"""
from datetime import date, datetime, time, timedelta, timezone
from zoneinfo import ZoneInfo


def day_bounds_utc(day: date, tz_name: str) -> tuple[datetime, datetime]:
    """[0 giờ ngày `day`, 0 giờ ngày hôm sau) theo giờ địa phương, đổi sang UTC."""
    tz = ZoneInfo(tz_name)
    start = datetime.combine(day, time.min, tzinfo=tz)
    end = datetime.combine(day + timedelta(days=1), time.min, tzinfo=tz)
    return start.astimezone(timezone.utc), end.astimezone(timezone.utc)


def range_bounds_utc(first: date, last: date, tz_name: str) -> tuple[datetime, datetime]:
    """Từ 0 giờ ngày `first` tới hết ngày `last` (tính cả ngày last)."""
    return day_bounds_utc(first, tz_name)[0], day_bounds_utc(last, tz_name)[1]


def local_date(ts: datetime, tz_name: str) -> date:
    """Ngày địa phương của một thời điểm (dùng khi hiển thị / kiểm tra)."""
    if ts.tzinfo is None:
        ts = ts.replace(tzinfo=timezone.utc)
    return ts.astimezone(ZoneInfo(tz_name)).date()


def today_local(tz_name: str) -> date:
    return datetime.now(ZoneInfo(tz_name)).date()
