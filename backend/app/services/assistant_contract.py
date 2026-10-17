"""Chuyển dữ liệu nội bộ thành hợp đồng công khai; không xuất flags."""
from app.services import settings_service as cfg, safety


def message_out(row):
    flags = row.get("flags") or []
    mode = next((f[5:] for f in flags if f.startswith("mode:")), "normal")
    group = next((f.split(":", 1)[1] for f in flags if f.startswith("crisis_group:")), "unknown")
    if group not in {"minor", "adult", "unknown"}:
        group = "unknown"
    support = safety.crisis_support_for(cfg.get("crisis_support", None), group) if mode == "crisis" else None
    return {**{k: v for k, v in row.items() if k != "flags"}, "safety_mode": mode, "support": support}


def max_chars():
    return cfg.get_int("chat_max_chars", 1000, 50, 4000)
